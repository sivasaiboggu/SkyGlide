// Loaded only for an active microphone session. Never search PATH or the
// current directory for the decoder. Portable builds can use Windows speech.
#include "voice/small_model.h"
#include <future>
#include "voice/audio_frames.h"
namespace LocalVoice {
wstring path(const wchar_t* name){
 wchar_t exe[32768]{};
 DWORD n=GetModuleFileNameW(nullptr,exe,32768);
 if(!n||n>=32768)return {};
 wstring file(exe,n);
 auto pos=file.rfind(L'\\');
 return pos==wstring::npos?wstring{}:file.substr(0,pos+1)+name;
}
wstring modelFolder();
wstring basePath(){
 return path(L"ggml-base-q5_1.bin");
}
bool installed(){
 // The packaged MSVC backend targets AVX2. Windows speech remains
 // available on machines that cannot execute those instructions.
 return IsProcessorFeaturePresent(PF_AVX2_INSTRUCTIONS_AVAILABLE)&&
        GetFileAttributesW(path(L"SkyVoice.dll").c_str())!=INVALID_FILE_ATTRIBUTES&&
        GetFileAttributesW(basePath().c_str())!=INVALID_FILE_ATTRIBUTES;
}
// Optional weights live outside the app, in the current user's model folder.
// Reading availability never creates a directory, downloads or opens a mic.
wstring modelFolder(){
 PWSTR data=nullptr;
 if(FAILED(SHGetKnownFolderPath(FOLDERID_LocalAppData,0,nullptr,&data)))return {};
 wstring dir=wstring(data)+L"\\SkyGlide\\models";CoTaskMemFree(data);
 return dir;
}
wstring smallPath(){
 auto dir=modelFolder();
 return dir.empty()?wstring{}:dir+L"\\"+SpeechModel::smallFile;
}
bool smallAvailable(){
 WIN32_FILE_ATTRIBUTE_DATA f{};
 auto file=smallPath();
 return !file.empty()&&GetFileAttributesExW(file.c_str(),GetFileExInfoStandard,&f)&&
   !(f.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY)&&!f.nFileSizeHigh&&f.nFileSizeLow==SpeechModel::smallBytes;
}
bool showModelFolder(){
 auto dir=modelFolder();
 if(dir.empty())return false;
 auto result=SHCreateDirectoryExW(nullptr,dir.c_str(),nullptr);
 if(result!=ERROR_SUCCESS&&result!=ERROR_ALREADY_EXISTS&&result!=ERROR_FILE_EXISTS)return false;
 return (INT_PTR)ShellExecuteW(bar,L"explore",dir.c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32;
}
struct Decoder {
 using Decode=int(*)(void*,const short*,int,const char*,char*,int,bool(*)(void*),void*);
 using Open=void*(*)(const wchar_t*);
 using Close=void(*)(void*);
 HMODULE library=nullptr;
 void* ctx=nullptr;
 Decode decode=nullptr,partial=nullptr;
 bool automaticLanguage=false;
 Close close=nullptr;
 mutex exclusive;
 atomic<int> revision{0};
 // Pack the revision with the pause so a stale worker cannot extend
 // or shorten the next utterance even if it finishes after cancellation.
 atomic<unsigned long long> suggestion{0};
 int pauseHint(){
  auto value=suggestion.load();
  return (value>>8)==unsigned(revision.load())?int(value&255):0;
 }
 int generation;
 promise<void> loaded;
 shared_future<void> ready=loaded.get_future().share();
 explicit Decoder(int id):generation(id){}
 void load(bool small){
  if(!installed()||(small&&!smallAvailable()))return;
  library=LoadLibraryExW(path(L"SkyVoice.dll").c_str(),nullptr,
                      LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);
  if(!library)return;
  auto open=(Open)GetProcAddress(library,small?"sky_open_small":"sky_open");
  decode=(Decode)GetProcAddress(library,"sky_decode");
  partial=(Decode)GetProcAddress(library,"sky_preview");
  close=(Close)GetProcAddress(library,"sky_close");
  if(open&&decode&&close)ctx=open((small?smallPath():basePath()).c_str());
 }
 ~Decoder(){if(ctx)close(ctx);if(library)FreeLibrary(library);}
 struct Turn{Decoder* owner;int version;};
 static bool stale(void* arg){
  auto t=static_cast<Turn*>(arg);
  return t->owner->generation!=micEpoch||t->version!=t->owner->revision;
 }
 void transcribe(string& pcm,const string& language,int version,bool preview,VoiceAnchor anchor,future<bool> verdict){
  Turn turn{this,version};
  // Never block the capture callback on model I/O or an earlier decode.
  if(preview&&ready.wait_for(chrono::milliseconds(0))!=future_status::ready)return;
  ready.wait();
  if(!ctx||stale(&turn))return;
  unique_lock<mutex> guard(exclusive);
  if(stale(&turn))return;
  char text[4096]{};
  const auto recognize=preview&&partial?partial:decode;
  int state=recognize(ctx,(const short*)pcm.data(),int(pcm.size()/2),language.c_str(),
                   text,sizeof text,stale,&turn);
  // Whisper normally uses the Windows locale. Only after a weak short
  // final, try its local language detector once, without a vocabulary hint.
  // Never dispatch the second hypothesis. Discard all free-form guesses.
  if(!stale(&turn)&&VoiceCapture::tryLanguageDetection(automaticLanguage,preview,state,pcm.size()/2)){
   auto first=VoiceCapture::shortcutText(wide(text));
   if(first.empty()){
    char candidate[4096]{};
    int retry=decode(ctx,(const short*)pcm.data(),int(pcm.size()/2),"auto",candidate,sizeof candidate,stale,&turn);
    if(retry==2&&!stale(&turn)){
     auto action=VoiceCapture::shortcutText(wide(candidate));
     if(VoiceCapture::publicSuggestion(action)){
      auto safe=utf(action);
      SecureZeroMemory(text,sizeof text);
      memcpy(text,safe.data(),safe.size());
     }
    }
    SecureZeroMemory(candidate,sizeof candidate);
   }
  }
  guard.unlock();
  // Decoding may overlap the last part of a pause. Only the capture
  // thread can commit a final transcript, after checking the entire clip.
  if(verdict.valid()&&!stale(&turn)){
   if(state>0&&language=="en")
    suggestion=(static_cast<unsigned long long>(version)<<8)|VoiceCapture::pauseFrames(text,state==2);
   try {
    if(verdict.wait_for(chrono::seconds(4))!=future_status::ready||!verdict.get()){
     SecureZeroMemory(text,sizeof text);return;
    }
   } catch(const future_error&){SecureZeroMemory(text,sizeof text);return;}
  }
  if(!stale(&turn)){
   if(preview){if(state==2)post("partial",text,generation,anchor);}
   else if(state<0)post("micError","Local speech failed. In Settings, choose Windows speech and retry.",generation);
   else post(state==2?"heard":state==1?"uncertain":"unclear",text,generation,anchor);
  }
  SecureZeroMemory(text,sizeof text);
 }
};
// A final result preempts
// its preview. New speech cancels unfinished work instead of queuing actions.
void dispatchClip(shared_ptr<Decoder> engine,string pcm,string language,bool preview,VoiceAnchor anchor={},future<bool> verdict={}){
 int version=++engine->revision;
 thread([engine,pcm=std::move(pcm),language,version,preview,anchor,verdict=std::move(verdict)]() mutable {
  engine->transcribe(pcm,language,version,preview,anchor,std::move(verdict));
  SecureZeroMemory(pcm.data(),pcm.size());
 }).detach();
}
}
