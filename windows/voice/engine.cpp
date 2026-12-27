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
API int sky_decode(whisper_context* ctx, const short* samples, int n, const char* language,
                   char* result, int capacity, bool (*cancel)(void*), void* turn) noexcept {
    if (!ctx || !samples || !result || n < 1600 || n > 240000 || capacity < 2) return -1;
    result[0] = 0;
    try {
        std::vector<float> pcm(n);
        const float scale=VoiceCapture::inputScale(samples,n);
        if(!scale)return 0;
        for(int i=0;i<n;i++)pcm[i]=std::clamp(samples[i]*scale,-1.f,1.f);

        auto p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        p.n_threads = std::clamp(std::thread::hardware_concurrency(), 1u, 4u);
        // Most commands fit in a few seconds. Skip the trailing silence in
        // Whisper's 30-second encoder window on short clips.
        // Smaller encoder windows lost both short wake phrases in replay.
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
        auto decode = [&]() -> int {
            if (whisper_full(ctx, p, pcm.data(), n)) return -1;
            if (whisper_full_n_segments(ctx) != 1) return 0;
            const float noise = whisper_full_get_segment_no_speech_prob(ctx, 0);
            if (!std::isfinite(noise) || noise > .6f) return 0;
            const char* output = whisper_full_get_segment_text(ctx, 0);
            if (!output || !*output || strlen(output) >= size_t(capacity)) return 0;
            int tokens = 0;
            double total = 0;
            for (int i = 0; i < whisper_full_n_tokens(ctx, 0); ++i) {
                if (whisper_full_get_token_id(ctx, 0, i) >= whisper_token_eot(ctx)) continue;
                const float prob = whisper_full_get_token_p(ctx, 0, i);
                if (!std::isfinite(prob)) return 0;
                total += prob;
                tokens++;
            }
            if (!tokens || tokens >= p.max_tokens) return 0;
            memcpy(result, output, strlen(output) + 1);
            return noise < .25f && total / tokens >= .70 ? 2 : 1;
        };
        int state = decode();
        if (state < 0 || state == 2 || n > 96000 || (cancel && cancel(turn))) return state;
        // Retry weak Indic speech with script-specific vocabulary. The first
        // pass stays unbiased. Prompted text alone can never trigger an action.
        const bool hindi = language && !strcmp(language, "hi");
        const bool telugu = language && !strcmp(language, "te");
        if (!p.initial_prompt && !hindi && !telugu) return state;
        // Recheck English without the initial vocabulary.
        // The second pass must independently clear the confidence threshold
        // and agree with the first, ignoring case and sentence punctuation.
        const std::string draft(result);
        auto normalized = [](std::string s) {
            while (!s.empty() && strchr(" .?!",s.back())) s.pop_back();
            s.erase(0,s.find_first_not_of(' '));
            for (auto &c : s) c = char(std::tolower((unsigned char)c));
            return s;
        };
        p.initial_prompt = hindi ? "स्क्रीन, फ़ाइल, ऊपर, नीचे, स्क्रॉल, टैब, खोज, समय, आवाज़।" :
            telugu ? "స్క్రీన్, ఫైల్, పైన, కిందకి, స్క్రోల్, ట్యాబ్, శోధన, సమయం, వాయిస్." : nullptr;
        // Keep the short audio context on the second pass. Supply silence
        // at the tail to help with clipped final consonants.
        pcm.resize(pcm.size()+4800,0.f);
        n += 4800;
        const int retry = decode();
        // A previously empty decode can recover text as an editable draft
        // only. Never execute a command identified by the fallback alone.
        if (!state) return retry > 0 ? 1 : 0;
        if (retry == 2 && normalized(result) == normalized(draft)) return 2;
        // A stronger alternate in the selected script is a draft only.
        if ((hindi || telugu) && retry > 0) {
            auto inScript = [hindi](const char* text) {
                wchar_t decoded[4096];
                const int count = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, text, -1, decoded, 4096);
                const int block = hindi ? 0x0900 : 0x0c00;
                for (int i = 0; i < count; ++i)
                    if (decoded[i] >= block && decoded[i] < block + 128) return true;
                return false;
            };
            if (inScript(result) && (retry == 2 || !inScript(draft.c_str()))) return 1;
        }
        memcpy(result, draft.c_str(), draft.size()+1);
        return 1;
    } catch (...) { return -1; }
}
