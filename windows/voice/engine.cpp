// C boundary between the Zig-built desktop and the MSVC-built CPU recognizer.
// Only the caller owns the input samples, result storage and cancellation token.
#define NOMINMAX
#include "audio_frames.h"
#include <windows.h>
#include <wincrypt.h>
#include "whisper.h"
#include "small_model.h"
#include <algorithm>
#include <cmath>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <memory>
#include <string>
#include <thread>
#include <vector>

#define API extern "C" __declspec(dllexport)
// Check the bytes we actually pass to whisper.cpp. Never parse an unverified
// user-installed model or let a same-name file silently change recognition.
static bool verifiedModel(const std::vector<char>& bytes, bool useSmallModel) {
    if (useSmallModel && bytes.size() != SpeechModel::smallBytes) return false;
    const char* expected = useSmallModel ? SpeechModel::smallSha256 :
        "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898";
    HCRYPTPROV prov = 0;
    HCRYPTHASH hash = 0;
    BYTE digest[32]{};
    DWORD len = sizeof digest;
    const bool ok = CryptAcquireContextW(&prov, nullptr, nullptr, PROV_RSA_AES, CRYPT_VERIFYCONTEXT) &&
        CryptCreateHash(prov, CALG_SHA_256, 0, 0, &hash) &&
        CryptHashData(hash, reinterpret_cast<const BYTE*>(bytes.data()), DWORD(bytes.size()), 0) &&
        CryptGetHashParam(hash, HP_HASHVAL, digest, &len, 0) && len == sizeof digest;
    if (hash) CryptDestroyHash(hash);
    if (prov) CryptReleaseContext(prov, 0);
    if (!ok) return false;
    constexpr char hex[] = "0123456789abcdef";
    for (size_t i = 0; i < sizeof digest; ++i) {
        if (hex[digest[i] >> 4] != expected[2*i] ||
            hex[digest[i] & 15] != expected[2*i+1]) return false;
    }
    return true;
}
static whisper_context* openModel(const wchar_t* path, bool useSmallModel) noexcept {
    try {
        std::unique_ptr<FILE, decltype(&fclose)> file(_wfopen(path, L"rb"), fclose);
        if (!file || fseek(file.get(), 0, SEEK_END)) return nullptr;
        const long bytes = ftell(file.get());
        if (bytes <= 0 || (useSmallModel ? bytes != long(SpeechModel::smallBytes) : bytes > 64000000) ||
            fseek(file.get(), 0, SEEK_SET)) return nullptr;
        std::vector<char> model(bytes);
        if (fread(model.data(), 1, bytes, file.get()) != size_t(bytes)) return nullptr;
        if (!verifiedModel(model, useSmallModel)) return nullptr;
        auto options = whisper_context_default_params();
        options.use_gpu = false;
        return whisper_init_from_buffer_with_params(model.data(), model.size(), options);
    } catch (...) { return nullptr; }
}
API whisper_context* sky_open(const wchar_t* path) noexcept { return openModel(path, false); }
API whisper_context* sky_open_small(const wchar_t* path) noexcept { return openModel(path, true); }
API void sky_close(whisper_context* ctx) { whisper_free(ctx); }

// -1 failed, 0 no usable speech, 1 draft, 2 recognized. Confidence heuristics
// only downgrade an utterance. They never authorize a desktop action.
static int transcribe(bool preview, whisper_context* ctx, const short* samples, int n, const char* language,
                   char* result, int capacity, bool (*cancel)(void*), void* turn) noexcept {
    if (!ctx || !samples || !result || n < 1600 || n > 240000 || capacity < 2) return -1;
    result[0] = 0;
    try {
        std::vector<float> pcm(n);
        const float scale=VoiceCapture::inputScale(samples,n);
        if(!scale)return 0;
        for(int i=0;i<n;i++)pcm[i]=std::clamp(samples[i]*scale,-1.f,1.f);

        const bool indic = language && (!strcmp(language, "hi") || !strcmp(language, "te"));
        auto p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        // A full worker team on a small CPU can starve the capture callback
        // and WebView. Respect process affinity in constrained sessions.
        DWORD_PTR available = 0, system = 0;
        unsigned cores = 0;
        if (GetProcessAffinityMask(GetCurrentProcess(), &available, &system)) {
            while (available) { available &= available - 1; ++cores; }
        }
        if (!cores) cores = std::thread::hardware_concurrency();
        const unsigned workers = cores >= 4 ? cores - 1 : cores;
        p.n_threads = std::clamp(workers, 1u, preview ? 2u : 4u);
        // Most commands fit in a few seconds. Skip the trailing silence in
        // Whisper's 30-second encoder window on short clips.
        if (n <= 96000) p.audio_ctx = 512;
        p.language = language;
        // Static vocabulary only. No previous request or private title enters
        // the next turn. Keep dictation open and the confidence gate intact.
        if (language && !strcmp(language, "en"))
            p.initial_prompt = "SkyGlide, Calculator, Notepad, Outlook, Search, snap right, snap left, new tab, close tab, timer, scroll down.";
        p.no_context = true;
        p.no_timestamps = true;
        p.single_segment = true;
        p.suppress_nst = true;
        p.print_progress = p.print_realtime = p.print_timestamps = p.print_special = false;
        p.temperature_inc = 0;
        p.greedy.best_of = 1;
        // Bound decoder loops on short audio. Never execute a truncated prefix.
        p.max_tokens = std::clamp(12 + n / 1600, 24, 162);
        p.abort_callback = cancel;
        p.abort_callback_user_data = turn;
        int lexicalCount=0;
        double lexicalTotal=0;
        float noSpeech=1;
        auto decode = [&]() -> int {
            lexicalCount=0;lexicalTotal=0;noSpeech=1;
            if (whisper_full(ctx, p, pcm.data(), n)) return -1;
            if (whisper_full_n_segments(ctx) != 1) return 0;
            const float noise = whisper_full_get_segment_no_speech_prob(ctx, 0);
            if (!std::isfinite(noise) || noise > .6f) return 0;
            const char* output = whisper_full_get_segment_text(ctx, 0);
            if (!output || !*output || strlen(output) >= size_t(capacity)) return 0;
            // Decoder confidence includes punctuation. Require lexical
            // evidence in the actual output before exposing a hypothesis.
            wchar_t letters[4096];
            WORD classes[4096];
            const int length = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, output, -1, letters, 4096);
            if (length <= 1 || !GetStringTypeW(CT_CTYPE1, letters, length, classes) ||
                std::none_of(classes, classes + length, [](WORD kind) { return kind & (C1_ALPHA | C1_DIGIT); }))
                return 0;
            noSpeech=noise;
            const bool greeting = VoiceCapture::standaloneWake(output)!=0;
            int tokens = 0;
            double total = 0;
            for (int i = 0; i < whisper_full_n_tokens(ctx, 0); ++i) {
                if (whisper_full_get_token_id(ctx, 0, i) >= whisper_token_eot(ctx)) continue;
                const float prob = whisper_full_get_token_p(ctx, 0, i);
                if (!std::isfinite(prob)) return 0;
                if(greeting){
                    const char* word=whisper_full_get_token_text(ctx,0,i);
                    if(word&&strpbrk(word,"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ")){
                        lexicalTotal+=prob;
                        ++lexicalCount;
                    }
                }
                total += prob;
                tokens++;
            }
            if (!tokens || tokens >= p.max_tokens) return 0;
            memcpy(result, output, strlen(output) + 1);
            return noise < .25f && total / tokens >= .70 ? 2 : 1;
        };
        auto normalized = [](std::string s) {
            while (!s.empty() && strchr(" .?!",s.back())) s.pop_back();
            s.erase(0,s.find_first_not_of(' '));
            for (auto &c : s) c = char(std::tolower((unsigned char)c));
            return s;
        };
        // A shorter context lost agreement on filtered speech with pre-roll.
        // Keep the validated first pass independent of any wake vocabulary.
        const bool quick = p.initial_prompt && n <= 40000;
        if (quick) p.audio_ctx = preview && n<=28800 ? 192 : 320;
        int state = decode();
        if (cancel && cancel(turn)) { result[0] = 0; return -1; }
        // A preview is disposable. Do not make a final wait for retries
        // on an earlier, incomplete phrase.
        if (preview) return state;
        // An empty short Indic decode can be an endpoint alignment miss.
        // Retry with a different audio window, without a vocabulary prompt.
        // Only a whole navigation phrase is eligible for an editable hint.
        if (indic && state == 0 && n >= 6400 && n <= 48000) {
            pcm.insert(pcm.begin(), 3200, 0.f);
            pcm.resize(pcm.size() + 6400, 0.f);
            n = static_cast<int>(pcm.size());
            p.audio_ctx = 448;
            const int retry = decode();
            if (retry < 0 || (cancel && cancel(turn))) { result[0] = 0; return -1; }
            if (retry > 0 && VoiceCapture::navigationDraft(result)) return 1;
            result[0] = 0;
            return 0;
        }
        // Hindi/Telugu have no English vocabulary prompt. Recheck an
        // uncertain short turn with more context and trailing silence.
        // Never promote a different transcript or execute a silent retry.
        if (indic && state == 1 && n <= 96000) {
            const std::string first(result);
            // Bound the second encoder pass for short clips. The full
            // 30-second context caused a multi-second stall on laptop CPUs.
            // Only the retry uses vocabulary hints. Require independent
            // agreement with the unbiased pass before accepting any action.
            p.audio_ctx = n <= 40000 ? 384 : 640;
            p.initial_prompt = !strcmp(language, "hi")
                ? "स्काईग्लाइड। क्रोम खोलो। नीचे स्क्रॉल करो। ऊपर स्क्रॉल करो। नीचे scroll करो। ऊपर scroll करो। वापस जाओ। रुको।"
                : "స్కైగ్లైడ్. క్రోమ్ తెరువు. కిందకి స్క్రోల్ చేయి. పైకి స్క్రోల్ చేయి. Scroll down చేయి. Scroll up చేయి. వెనక్కి వెళ్ళు. ఆపు.";
            pcm.resize(pcm.size() + 4800, 0.f);
            n += 4800;
            const int second = decode();
            if (second < 0 || (cancel && cancel(turn))) { result[0] = 0; return -1; }
            const bool agrees = second == 2 && normalized(first) == normalized(result);
            // A useful second reading used to be discarded. Surface only a
            // complete public direction, never dictation or a new action.
            const auto original = normalized(first);
            const bool stopping = original.find("stop") != std::string::npos ||
                original.find("cancel") != std::string::npos || original.find("रुक") != std::string::npos ||
                original.find("ఆప") != std::string::npos;
            if (!agrees && !stopping && second > 0 && !VoiceCapture::navigationDraft(first) &&
                VoiceCapture::navigationDraft(result)) return 1;
            memcpy(result, first.c_str(), first.size() + 1);
            return agrees ? 2 : 1;
        }
        if (state < 0 || state == 2 || !p.initial_prompt || n > 96000) return state;
        if (quick) {
            const std::string fast(result);
            // Spend the extra prompt only on uncertain short English clips.
            // A new phrase that disagrees with the first pass stays a draft.
            p.initial_prompt = "Hey Sky Glide, hey Glide, show grid, open Calculator, open Notepad, snap left, snap right, scroll down, stop listening.";
            p.audio_ctx = 512;
            result[0] = 0;
            int full = decode();
            if (full < 0 || (cancel && cancel(turn))) { result[0] = 0; return -1; }
            if (!full) {
                memcpy(result, fast.c_str(), fast.size()+1);
                return state;
            }
            const int wake = VoiceCapture::standaloneWake(result);
            if (wake) {
                // The first decoder may hear a homophone. Require two passes
                // agreeing on the entire name and one with strong evidence.
                // A third pass can only confirm feedback, never add a suffix.
                const std::string name(result);
                const bool strong = full == 2 || VoiceCapture::wakeEvidence(wake,wake,lexicalTotal,lexicalCount,noSpeech);
                if (strong && wake == VoiceCapture::standaloneWake(fast)) return 2;
                p.initial_prompt = "Hey Glide. Hey Sky Glide. Hello. Wait. Stop. Good morning.";
                p.audio_ctx = 384;
                result[0] = 0;
                const int check = decode();
                if (check < 0 || (cancel && cancel(turn))) { result[0] = 0; return -1; }
                const int second = VoiceCapture::standaloneWake(result);
                const bool confirmed = second == wake && (strong || check == 2 ||
                    VoiceCapture::wakeEvidence(wake,second,lexicalTotal,lexicalCount,noSpeech));
                memcpy(result,name.c_str(),name.size()+1);
                return confirmed ? 2 : 1;
            }
            if (!state || normalized(fast) != normalized(result)) return 1;
            if (full == 2) return 2;
        }
        const std::string draft(result);
        // One independent check without vocabulary bias. Supply silence
        // at the tail to help with clipped final consonants.
        p.initial_prompt = nullptr;
        pcm.resize(pcm.size()+4800,0.f);
        n += 4800;
        const int retry = decode();
        if (retry < 0 || (cancel && cancel(turn))) { result[0] = 0; return -1; }
        // A previously empty decode can recover text as an editable draft
        // only. Never execute a command identified by the fallback alone.
        if (!state) return retry > 0 ? 1 : 0;
        if (retry == 2 && normalized(result) == normalized(draft)) return 2;
        memcpy(result, draft.c_str(), draft.size()+1);
        return 1;
    } catch (...) { return -1; }
}

API int sky_decode(whisper_context* ctx, const short* samples, int n, const char* language,
                   char* result, int capacity, bool (*cancel)(void*), void* turn) noexcept {
    return transcribe(false,ctx,samples,n,language,result,capacity,cancel,turn);
}

API int sky_preview(whisper_context* ctx, const short* samples, int n, const char* language,
                    char* result, int capacity, bool (*cancel)(void*), void* turn) noexcept {
    return transcribe(true,ctx,samples,n,language,result,capacity,cancel,turn);
}
