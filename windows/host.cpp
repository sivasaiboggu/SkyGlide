// SkyGlide, native Windows bridge. Only the embedded document receives the session capability.
#define UNICODE
#define _UNICODE
#define NOMINMAX
#undef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#include <winsock2.h>
#include <wtsapi32.h>
#include <windows.h>
#include <appmodel.h>
#include <mutex>
#include <sstream>
#include <map>
#include <cctype>
#include <initguid.h>
#include <mmdeviceapi.h>
#include <d3d11.h>
#include <dxgi1_2.h>
#include <functiondiscoverykeys_devpkey.h>
#include <audioclient.h>
#include <uiautomation.h>
#include <sapi.h>
#include <shlobj.h>
#include <shlguid.h>
#include <cmath>
#include <gdiplus.h>
#include <winhttp.h>
#include <wincrypt.h>
#include <wincred.h>
#include "endpoints.h"
#include <shellapi.h>
#include <dwmapi.h>
#include <string>
#include <vector>
#include <algorithm>
#include <atomic>
#include <thread>
#include <memory>
#include "document.h"
#include "voice/shortcuts.h"
using namespace std;
using View=void*;
using Callback=void(*)(const char*,const char*,void*);
View (*createView)(int,void*);
HWND (*getWindow)(View);
int (*bindView)(View,const char*,Callback,void*);
int (*html)(View,const char*);
int (*reply)(View,const char*,int,const char*);
int (*run)(View);
int (*destroyView)(View);
int (*eval)(View,const char*);
int (*dispatch)(View,void(*)(View,void*),void*);
View web;
HWND bar,target,marker;
WNDPROC oldproc;
string token;
int checkEpoch=-1; // Accessed only on the WebView thread.
atomic<int> epoch{1},micEpoch{0},releasedMic{-1};
bool holdingVoice=false;
atomic<int> localShortcutsEpoch{-1};
atomic<unsigned> voiceFocusEpoch{0};
struct VoiceAnchor { HWND window=nullptr;unsigned focus=0;int revocation=-1; };
bool listening=false,locked=false;
ISpVoice* voice;
IUIAutomation* ua;
IUIAutomationElement* proposedField;
DWORD lastEsc,armedAt;
bool armed=false;
#include "task_motion.h"
TaskMotion taskMotion;
string guardId;
RECT area;
HWND bound;
int ticket=0,visionTicket=-1,completedTicket=-1;
int cursorDuration=0;
ULONGLONG visionExpiry=0;
template<class T> struct Com{
 T* p=nullptr;
 T* operator->(){return p;}
 ~Com(){if(p)p->Release();}
};
string utf(wstring a){
 int n=WideCharToMultiByte(CP_UTF8,0,a.data(),a.size(),0,0,0,0);
 string b(n,0); if(n)WideCharToMultiByte(CP_UTF8,0,a.data(),a.size(),b.data(),n,0,0);return b;
}
wstring wide(string a){
 int n=MultiByteToWideChar(CP_UTF8,0,a.data(),a.size(),0,0);
 wstring b(n,0);if(n)MultiByteToWideChar(CP_UTF8,0,a.data(),a.size(),b.data(),n);return b;
}
string quote(string a){
 string s="\"";for(unsigned char c:a){
 if(c=='"'||c=='\\')s+='\\';
 if(c>=32)s+=c;else if(c=='\n')s+="\\n";else s+=' ';
 }return s+"\"";
}
string decode(string a){
 string out;for(size_t i=0;i<a.size();i++){
 if(a[i]=='%'&&i+2<a.size()){out+=char(strtol(a.substr(i+1,2).c_str(),0,16));i+=2;}
 else out+=a[i];
 }return out;
}
vector<string> unpack(string req){
 // One percent-encoded argument per field, joined with literal pipes.
 vector<string> v;
 if(req.size()<4||req.substr(0,2)!="[\"")return v;
 string a=req.substr(2,req.size()-4)+"|";size_t prev=0;
 for(size_t i=0;i<a.size();i++)if(a[i]=='|'){v.push_back(decode(a.substr(prev,i-prev)));prev=i+1;}
 v.resize(12);return v;
}
void event(string name,string payload=""){
 string s="window.signal?.("+quote(name)+","+quote(payload)+")";eval(web,s.c_str());
}
void halt();
bool interruption(const string& transcript){
 // Match only an initial stop phrase. Dictation such as "type wait" is literal.
 wstring words=wide(transcript);
 auto start=words.find_first_not_of(L" \t");
 if(start==wstring::npos)return false;
 words.erase(0,start);
 if(words.empty()||words.size()>800)return false;
 CharLowerBuffW(words.data(),DWORD(words.size()));
 for(wstring wake:{L"hey skyglide",L"hey sky glide",L"skyglide",L"sky glide",L"hey glide"}){
  if(words.size()>wake.size()&&words.rfind(wake,0)==0&&wcschr(L" ,.!?",words[wake.size()])){
   words.erase(0,words.find_first_not_of(L" ,.!?",wake.size()));break;
  }
 }
 if(words.rfind(L"wait for ",0)==0||words.rfind(L"wait until ",0)==0)return false;
 for(wstring prefix:{L"please stop",L"सुनना बंद करो",L"ఆపండి",L"sunna band karo",L"aapu",L"వినడం ఆపు",L"रुक जाओ",L"बंद करो",L"stop",L"wait",L"cancel",L"hold on",L"pause now",L"ruko",L"aagu",L"रुको",L"ఆగు",L"ఆపు"}){
  if(words.compare(0,prefix.size(),prefix)==0&&
     (words.size()==prefix.size()||wcschr(L" ,.!?।",words[prefix.size()])))return true;
 }
 return false;
}
bool compactLevel(int);
bool previewPacket(const string& pcm);
void post(string name,string payload,int id,VoiceAnchor anchor={}){
 struct Msg{string a,b;int generation;VoiceAnchor anchor;};
 dispatch(web,[](View,void* x){
  unique_ptr<Msg> m((Msg*)x);
  if(m->generation!=micEpoch||locked)return;
  if(m->a=="geminiPCM"){
   if(!previewPacket(m->b)){
    halt();
    event("micError","Voice interrupted. Keep the target window active and repeat the full request.");
   }
   SecureZeroMemory(m->b.data(),m->b.size());
   return;
  }
  if(m->generation==localShortcutsEpoch&&(m->a=="partial"||m->a=="heard"||m->a=="uncertain")){
   auto command=VoiceCapture::shortcutText(wide(m->b));
   if(command.empty()){
    if(m->a=="partial")return;
    m->a="unclear";m->b.clear();
   }else m->b=utf(command);
  }
  // Never send diagnostic speech through the command or interruption paths.
  const bool embeddedUncertain=m->a=="embeddedUncertain";
  if(m->generation==checkEpoch){event(embeddedUncertain?"check:uncertain":"check:"+m->a,m->b);return;}
  // A local transcript that crossed a focus change or Stop cannot start
  // or use the short standby window. Preserve ordinary interruption handling.
  bool lost=false;
  if(embeddedUncertain||((m->a=="heard"||m->a=="uncertain")&&m->anchor.revocation>=0)){
   auto a=m->anchor;
   lost=!a.window||a.window!=GetForegroundWindow()||a.focus!=voiceFocusEpoch||a.revocation!=epoch;
   if(lost&&embeddedUncertain)m->a="uncertain";
  }
  // The compact meter lives in this process. Avoid a WebView round trip
  // for every level sample. Keep the first onset event for Tools timing.
  static int onset=-1;
  if(m->a=="soundStart")onset=m->generation;
  if(m->a=="level"&&compactLevel(atoi(m->b.c_str()))){
   if(onset==m->generation){event("meterOnset");onset=-1;}
   return;
  }
  // Purge native audio and revoke any armed input before the WebView round trip.
  if(m->a=="draft"&&interruption(m->b))m->a="partial";
  // Never let a provisional correction revoke its own final transcript.
  if((m->a=="partial"||m->a=="heard")&&interruption(m->b)){
   auto words=wide(m->b);CharLowerBuffW(words.data(),DWORD(words.size()));
   if(words.find(L"wait")==words.find_first_not_of(L" \t")&&words.find(L"wait")!=wstring::npos){event(lost?"uncertain":m->a,m->b);return;}
  }
  if((m->a=="partial"||m->a=="heard"||m->a=="uncertain"||embeddedUncertain)&&interruption(m->b))halt();
  if(lost){
   event("voiceAnchorLost");
   if(m->a=="heard"||m->a=="uncertain"){event("draftChanged",m->b);return;}
  }
  event(m->a,m->b);
 },new Msg{name,payload,id,anchor});
}
// Keep free dictation active for open questions. A separate grammar gives
// the recognizer the exact vocabulary of short, frequently confused commands.
// Only an installed SAPI recognizer enumerated on this PC can be selected.
// Enumerate again on the microphone thread rather than persisting COM pointers.
string speechProfiles(const string& selected="",ISpRecognizer* rec=nullptr){
 Com<ISpObjectTokenCategory> cat;
 Com<IEnumSpObjectTokens> entries;
 string json="[";
 if(SUCCEEDED(CoCreateInstance(CLSID_SpObjectTokenCategory,nullptr,CLSCTX_INPROC_SERVER,
     IID_ISpObjectTokenCategory,(void**)&cat.p))&&SUCCEEDED(cat->SetId(SPCAT_RECOGNIZERS,FALSE))&&
    SUCCEEDED(cat->EnumTokens(nullptr,nullptr,&entries.p))&&entries.p){
  for(;;){
   Com<ISpObjectToken> token;ULONG count=0;
   if(entries->Next(1,&token.p,&count)!=S_OK||!count||!token.p)break;
   LPWSTR key=nullptr,name=nullptr;
   if(FAILED(token->GetId(&key))||!key)continue;
   string id=utf(key);CoTaskMemFree(key);
   if(rec){
    if(id==selected&&SUCCEEDED(rec->SetRecognizer(token.p)))return "selected";
    continue;
   }
   if(FAILED(token->GetStringValue(nullptr,&name))||!name)continue;
   if(json.size()>1)json+=",";
   json+="["+quote(id)+","+quote(utf(name))+"]";
   CoTaskMemFree(name);
  }
 }
 return json+"]";
}
bool commandGrammar(ISpRecoContext* ctx,Com<ISpRecoGrammar>& grammar){
 SPSTATEHANDLE root{};
 if(FAILED(ctx->CreateGrammar(2,&grammar.p))||
    FAILED(grammar->GetRule(L"Navigation",1,SPRAF_TopLevel|SPRAF_Dynamic,TRUE,&root)))return false;
 // Only the first clause may carry a wake prefix. A name by itself
 // cannot authorize a later clause or lift standby.
 SPSTATEHANDLE join{},clause{},prefixed{};
 if(FAILED(grammar->CreateNewState(root,&join))||
    FAILED(grammar->CreateNewState(root,&clause))||
    FAILED(grammar->CreateNewState(root,&prefixed))||
    FAILED(grammar->AddWordTransition(join,clause,L"then",L" ",SPWT_LEXICAL,1.f,nullptr))||
    FAILED(grammar->AddWordTransition(join,clause,L"and then",L" ",SPWT_LEXICAL,1.f,nullptr))||
    FAILED(grammar->AddWordTransition(root,nullptr,L"go to sleep",L" ",SPWT_LEXICAL,1.f,nullptr))||
    FAILED(grammar->AddWordTransition(prefixed,nullptr,L"wake up",L" ",SPWT_LEXICAL,1.f,nullptr)))return false;
 for(auto name:{L"hey glide",L"hey sky glide"}){
  if(FAILED(grammar->AddWordTransition(root,nullptr,name,L" ",SPWT_LEXICAL,1.f,nullptr))||
     FAILED(grammar->AddWordTransition(root,prefixed,name,L" ",SPWT_LEXICAL,1.f,nullptr)))return false;
 }
 for(auto state:{root,clause,prefixed})for(auto phrase:VoiceCapture::shortcuts){
  if(FAILED(grammar->AddWordTransition(state,nullptr,phrase,L" ",SPWT_LEXICAL,1.f,nullptr))||
     FAILED(grammar->AddWordTransition(state,join,phrase,L" ",SPWT_LEXICAL,1.f,nullptr)))return false;
 }
 return SUCCEEDED(grammar->Commit(0))&&SUCCEEDED(grammar->SetRuleState(L"Navigation",nullptr,SPRS_ACTIVE));
}
// Keep the speech input and the device shown in Settings on the same WinMM index.
string inputName(UINT index){
 WAVEINCAPSW caps{};
 if(waveInGetDevCapsW(index,&caps,sizeof caps)!=MMSYSERR_NOERROR)return {};
 return utf(caps.szPname);
}
wstring endpointID(UINT index);
string recordingInputs(){
 string result="[";
 for(UINT i=0,n=waveInGetNumDevs();i<n;i++){
  string name=inputName(i);
  if(name.empty())continue;
  if(result.size()>1)result+=",";
  auto endpoint=endpointID(i);
  result+="["+(endpoint.empty()?to_string(i):quote(utf(endpoint)))+","+quote(name)+"]";
 }
 return result+"]";
}
UINT preferredInput(){
 DWORD index=WAVE_MAPPER,flags=0;
 // DRVM_MAPPER_PREFERRED_GET (DRVM_MAPPER + 21).
 if(waveInMessage((HWAVEIN)(UINT_PTR)WAVE_MAPPER,0x2015,(DWORD_PTR)&index,(DWORD_PTR)&flags)==MMSYSERR_NOERROR
    &&index<waveInGetNumDevs())return index;
 return WAVE_MAPPER;
}
// Resolve the Windows recording default to the same WinMM endpoint SAPI opens.
// The mapper alone can miss a default change when both devices stay plugged in.
wstring endpointID(UINT index){
 DWORD n=0;
 auto h=(HWAVEIN)(UINT_PTR)index;
 if(waveInMessage(h,0x0812,(DWORD_PTR)&n,0)||n<2||n>32768)return {};
 vector<wchar_t> id(n/2+1);
 if(waveInMessage(h,0x0811,(DWORD_PTR)id.data(),n))return {};
 return id.data();
}
UINT defaultInput(){
 Com<IMMDeviceEnumerator> api;Com<IMMDevice> mic;
 LPWSTR id=nullptr;
 if(SUCCEEDED(CoCreateInstance(CLSID_MMDeviceEnumerator,nullptr,CLSCTX_INPROC_SERVER,
     IID_IMMDeviceEnumerator,(void**)&api.p))&&
    SUCCEEDED(api->GetDefaultAudioEndpoint(eCapture,eConsole,&mic.p))&&
    SUCCEEDED(mic->GetId(&id))&&id){
  wstring key(id);CoTaskMemFree(id);
  for(UINT i=0,n=waveInGetNumDevs();i<n;i++)if(endpointID(i)==key)return i;
 }
 return preferredInput();
}
void testLevel(int id,UINT device,bool playback,bool sampleTest,string route="");
// SAPI audio input tokens already bind a device. Setting their ID a second
// time can return SPERR_ALREADY_INITIALIZED (0x80045002). Select by identity
// before calling SetInput. A pinned device may never fall back to another mic.
HRESULT bindRecordingInput(ISpRecognizer* rec, UINT device){
 auto matches=[&](ISpMMSysAudio* audio){
  UINT current=0;
  return audio && SUCCEEDED(audio->GetDeviceId(&current)) &&
    (current==device);
 };
 Com<ISpObjectTokenCategory> category;
 Com<IEnumSpObjectTokens> entries;
 if(SUCCEEDED(CoCreateInstance(CLSID_SpObjectTokenCategory,nullptr,CLSCTX_INPROC_SERVER,
    IID_ISpObjectTokenCategory,(void**)&category.p)) &&
    SUCCEEDED(category->SetId(SPCAT_AUDIOIN,FALSE)) &&
    SUCCEEDED(category->EnumTokens(nullptr,nullptr,&entries.p)) && entries.p){
  for(;;){
   Com<ISpObjectToken> token; ULONG count=0;
   if(entries->Next(1,&token.p,&count)!=S_OK||!count||!token.p)break;
   Com<ISpMMSysAudio> audio;
   if(SUCCEEDED(token->CreateInstance(nullptr,CLSCTX_INPROC_SERVER,IID_ISpMMSysAudio,(void**)&audio.p))
      && matches(audio.p))return rec->SetInput(audio.p,TRUE);
  }
 }
 // Some drivers only expose the standard multimedia capture object.
 Com<ISpMMSysAudio> audio;
 HRESULT hr=CoCreateInstance(CLSID_SpMMAudioIn,nullptr,CLSCTX_INPROC_SERVER,
     IID_ISpMMSysAudio,(void**)&audio.p);
 if(FAILED(hr))return hr;
 if(!matches(audio.p)){
  hr=audio->SetDeviceId(device);
  if(FAILED(hr)&&!matches(audio.p))return hr;
 }
 return rec->SetInput(audio.p,TRUE);
}
void streamCapture(int id,const string& endpoint,const string& profile);
void localCapture(int id,bool diagnostic,const string& endpoint,const string& profile,UINT pinned,const string& name);
bool useLocalCapture();
void mic(int id,bool diagnostic,string selection,bool continuous,string engine,string profile,bool shortcutsOnly){
 // A rapid stop/start must not compete with the previous recognizer for the input.
 static mutex audioLock;
 unique_lock<mutex> lock(audioLock);
 if(id!=micEpoch)return;
 if(FAILED(CoInitializeEx(nullptr,COINIT_MULTITHREADED))){
  post("micError","Could not initialize Windows speech. Restart SkyGlide.",id);return;
 }
 struct Apartment{~Apartment(){CoUninitialize();}} apartment;
 if(diagnostic&&engine=="playback"){testLevel(id,WAVE_MAPPER,true,false,selection);return;}
 // A WASAPI endpoint is an opaque ID. WinMM indices and shortened names
 // are only needed for SAPI and genuinely legacy devices.
 string selectedId;
 if(!selection.empty()&&selection.front()=='{'&&selection.find("}:")!=string::npos)
  selectedId=selection.substr(0,selection.find("}:")+1);
 if(!selectedId.empty()){
  if(diagnostic&&(engine=="meter"||engine=="sample")){
   testLevel(id,WAVE_MAPPER,false,engine=="sample",selectedId);return;
  }
  if(engine=="realtime"&&!diagnostic){streamCapture(id,selectedId,profile);return;}
  if((profile.empty()||VoiceCapture::localProfile(profile))&&useLocalCapture()){
   if(shortcutsOnly)localShortcutsEpoch=id;
   localCapture(id,diagnostic,selectedId,profile,WAVE_MAPPER,"");return;
  }
 }
 UINT device=defaultInput();
 // A modern WASAPI endpoint can exist even when the legacy mapper is empty.
 if(!waveInGetNumDevs()&&(!selection.empty()||(engine!="realtime"&&engine!="meter"&&engine!="sample"&&!useLocalCapture()))){post("micRetry","No input. Connect a microphone or check Windows Sound.",id);return;}
 if(!selection.empty()){
  // Endpoint identity survives device renumbering and duplicate headset names.
  // A legacy index/name is accepted only if the name is unique.
  device=WAVE_MAPPER;
  int names=0;
  for(UINT i=0,n=waveInGetNumDevs();i<n;i++){
   auto name=inputName(i);
   if(name.empty())continue;
   auto endpoint=endpointID(i);
   if(!endpoint.empty()&&(selectedId==utf(endpoint)||selection==utf(endpoint)+":"+name)){device=i;names=1;break;}
   if(selection==to_string(i)+":"+name)device=i;
   if(selection.substr(selection.find(':')+1)==name)names++;
  }
  if(device==WAVE_MAPPER||names!=1){
   post("micRetry","Selected microphone unavailable. Reconnect it or choose Automatic.",id);return;
  }
 }
 if(diagnostic&&(engine=="meter"||engine=="sample")){testLevel(id,selection.empty()?WAVE_MAPPER:device,false,engine=="sample");return;}
 const auto endpoint=endpointID(device);
 if(engine=="realtime"&&!diagnostic){
  if(!selection.empty()&&endpoint.empty()){post("micError","Select an available microphone.",id);return;}
  streamCapture(id,selection.empty()?"":utf(endpoint),profile);return;
 }
 const bool localProfile=VoiceCapture::localProfile(profile);
 if(localProfile&&!useLocalCapture()){
  post("micError","On-device speech is unavailable. Check the installer or choose a Windows speech profile.",id);return;
 }
 if((localProfile||profile.empty())&&useLocalCapture()){
  // Legacy headset drivers may expose only a WinMM index. Never substitute
  // the mapper or require a Windows speech language for those devices.
  bool legacy=!selection.empty()&&endpoint.empty();
  if(shortcutsOnly)localShortcutsEpoch=id;
  localCapture(id,diagnostic,selection.empty()?"":utf(endpoint),profile,
               legacy?device:WAVE_MAPPER,legacy?selection.substr(selection.find(':')+1):"");return;
 }
 string failure;
 {
 Com<ISpRecognizer> rec;Com<ISpRecoContext> ctx;Com<ISpRecoGrammar> grammar,commands;

 HRESULT hr=S_OK;
 auto step=[&](HRESULT code,const char* stage){
  if(SUCCEEDED(code))return true;
  hr=code;
  char hex[16];snprintf(hex,sizeof hex,"0x%08lX",(unsigned long)code);
  failure=string(stage)+" ("+hex+"). ";
  return false;
 };
 const ULONGLONG events=SPFEI(SPEI_END_SR_STREAM)|SPFEI(SPEI_FALSE_RECOGNITION)|SPFEI(SPEI_RECOGNITION)|
  SPFEI(SPEI_HYPOTHESIS)|SPFEI(SPEI_SOUND_START)|SPFEI(SPEI_SOUND_END);
 bool ok=step(CoCreateInstance(CLSID_SpInprocRecognizer,0,CLSCTX_INPROC_SERVER,IID_ISpRecognizer,(void**)&rec.p),"Speech engine unavailable")&&
  step(profile.empty()?rec->SetRecognizer(nullptr):speechProfiles(profile,rec.p)=="selected"?S_OK:E_FAIL,
       "Speech profile unavailable. Choose Windows default or another speech language")&&
  step(bindRecordingInput(rec.p,device),"Could not connect this microphone")&&
  step(rec->CreateRecoContext(&ctx.p),"Speech context unavailable")&&
  step(ctx->SetNotifyWin32Event(),"Speech notifications unavailable")&&id==micEpoch;
 if(ok){
  const auto levels=events|SPFEI(SPEI_SR_AUDIO_LEVEL);
  if(FAILED(ctx->SetInterest(levels,levels)))ok=step(ctx->SetInterest(events,events),"Speech events unavailable");
 }
 bool dictation=ok&&!shortcutsOnly&&SUCCEEDED(ctx->CreateGrammar(1,&grammar.p))&&
  SUCCEEDED(grammar->LoadDictation(nullptr,SPLO_STATIC))&&SUCCEEDED(grammar->SetDictationState(SPRS_ACTIVE));
 bool shortcuts=ok&&shortcutsOnly&&commandGrammar(ctx.p,commands);
 if(ok&&!dictation&&!shortcuts){ok=false;failure="Speech profile unavailable. Choose Windows default or another speech language. ";}
 if(ok)ok=id==micEpoch&&step(rec->SetRecoState(SPRST_ACTIVE_ALWAYS),"Speech input could not start");
 if(!ok&&hr==HRESULT(0x80045002L)){
  post("micError","Windows already bound another input. Choose Automatic in Settings or reconnect the selected device.",id);
  failure.clear();
 }
 if(!ok&&hr==E_ACCESSDENIED){
  post("micError","Windows denied access. Open Access and allow microphone use for desktop apps.",id);
  failure.clear();
 }
 // Endpointing remains with the installed speech engine. Unsupported properties
 // leave the recognizer's own silence timeouts intact.
 if(ok){
  rec->SetPropertyNum(L"ResponseSpeed",650);
  rec->SetPropertyNum(L"ComplexResponseSpeed",1100);
 }
 const auto started=GetTickCount64();
 auto checked=started,lastProgress=started;
 ULONGLONG position=0;
 bool ready=false;
 VoiceAnchor onset{};
 auto notifyReady=[&](){
  if(ready)return;
  ready=true;
  string name=inputName(device);
  post("micReady",dictation?(name.empty()?"Listening…":"Listening · "+name):"Short commands only. Try Open Calculator.",id);
 };
 while(ok&&id==micEpoch){
 const auto now=GetTickCount64();
 if(now-checked>=500){
  checked=now;
  if((selection.empty()&&device!=defaultInput())||endpointID(device)!=endpoint||
     (!selection.empty()&&endpoint.empty()&&selection!=to_string(device)+":"+inputName(device))){
   post("routeChanged","",id);break;
  }
  // Silent PCM advances these counters. Never end a session just for being quiet.
  SPRECOGNIZERSTATUS status{};
  HRESULT state=rec->GetStatus(&status);
  if(state==E_ACCESSDENIED){post("micError","Windows denied microphone access. Allow desktop apps in Access.",id);break;}
  if(SUCCEEDED(state)){
   auto cursor=max(status.AudioStatus.CurDevicePos,status.ullRecognitionStreamPos);
   if(cursor!=position){position=cursor;lastProgress=now;notifyReady();}
   if(now-lastProgress>6500){
    post("micRetry","No audio from Windows. Check microphone access and the input device.",id);break;
   }
  }
 }
 if(!continuous&&GetTickCount64()-started>=30000){post("timeout","",id);break;}
 HRESULT wake=ctx->WaitForNotifyEvent(80);
 if(FAILED(wake)){post("micRetry","Windows lost the microphone.",id);break;}
 if(wake!=S_OK)continue;
 SPEVENT e{};ULONG count=0;
 while(id==micEpoch&&ctx->GetEvents(1,&e,&count)==S_OK&&count){
 if(e.eEventId==SPEI_END_SR_STREAM){
  if(HRESULT(e.lParam)==E_ACCESSDENIED)post("micError","Windows denied microphone access. Allow desktop apps in Access.",id);
  else post("micRetry","Windows ended the speech stream.",id);
  ok=false;break;
 }
 lastProgress=GetTickCount64();notifyReady();
 if(e.eEventId==SPEI_SOUND_END){post("soundEnd","",id);continue;}
 if(e.eEventId==SPEI_SOUND_START){
  onset={GetForegroundWindow(),voiceFocusEpoch.load(),epoch.load()};
  post("soundStart","",id);continue;
 }
 if(e.eEventId==SPEI_SR_AUDIO_LEVEL){post("level",to_string(e.wParam),id);continue;}
 auto r=(ISpRecoResult*)e.lParam;LPWSTR words=nullptr;
 if(e.eEventId==SPEI_FALSE_RECOGNITION){
  // A rejected phrase is an editable suggestion only. Never dispatch it.
  if(r&&SUCCEEDED(r->GetText(0,SP_GETWHOLEPHRASE,TRUE,&words,nullptr))&&words){
   post("rejected",utf(words),id);CoTaskMemFree(words);
  }else post("unclear","",id);
  onset={};if(r)r->Release();continue;
 }
 if(r&&SUCCEEDED(r->GetText(0,SP_GETWHOLEPHRASE,TRUE,&words,nullptr))&&words){
 bool low=true;
 if(e.eEventId==SPEI_RECOGNITION){
  SPPHRASE* phrase=nullptr;
  if(SUCCEEDED(r->GetPhrase(&phrase))&&phrase){
   const auto& rule=phrase->Rule;
   low=rule.Confidence<0||!phrase->pElements||!rule.ulCountOfElements||rule.ulCountOfElements>128;
   for(ULONG i=0;!low&&i<rule.ulCountOfElements;i++){
    if(phrase->pElements[rule.ulFirstElement+i].ActualConfidence<0)low=true;
   }
   CoTaskMemFree(phrase);
  }
 }
 post(e.eEventId==SPEI_HYPOTHESIS?"partial":low?"uncertain":"heard",utf(words),id,onset);CoTaskMemFree(words);}
 if(e.eEventId==SPEI_RECOGNITION)onset={};
 if(r)r->Release();
 }}
 }
 if(!failure.empty()&&id==micEpoch)
  post(failure.find("microphone")!=string::npos||failure.find("device")!=string::npos?"micRetry":"speechUnavailable",
       failure+"Check Windows microphone access and installed speech languages.",id);
}
string b64(BYTE* p,DWORD n){
 DWORD len=0;auto flags=CRYPT_STRING_BASE64|CRYPT_STRING_NOCRLF;
 CryptBinaryToStringA(p,n,flags,nullptr,&len);string s(len,0);
 CryptBinaryToStringA(p,n,flags,s.data(),&len);s.resize(len);return s;
}
bool valid(HWND h){
 DWORD pid=0;GetWindowThreadProcessId(h,&pid);
 return h&&pid&&pid!=GetCurrentProcessId()&&IsWindowVisible(h)&&!IsIconic(h)&&h!=GetDesktopWindow()&&h!=GetShellWindow();
}
bool region(HWND h,RECT& r){
 if(!valid(h))return false;RECT rect;
 if(FAILED(DwmGetWindowAttribute(h,DWMWA_EXTENDED_FRAME_BOUNDS,&rect,sizeof rect))&&!GetWindowRect(h,&rect))return false;
 RECT d={GetSystemMetrics(SM_XVIRTUALSCREEN),GetSystemMetrics(SM_YVIRTUALSCREEN),0,0};
 d.right=d.left+GetSystemMetrics(SM_CXVIRTUALSCREEN);d.bottom=d.top+GetSystemMetrics(SM_CYVIRTUALSCREEN);
 return IntersectRect(&r,&rect,&d)&&r.right-r.left>20&&r.bottom-r.top>20;
}
string title(HWND h){wchar_t t[200]={};GetWindowTextW(h,t,200);return utf(t);}
bool focus(){
 if(!valid(target))return false;
 if(GetForegroundWindow()==bar)SetForegroundWindow(target);
 return GetForegroundWindow()==target;
}
bool protectedFocus(){
 if(!ua)return true;
 Com<IUIAutomationElement> el;BOOL pw=TRUE;
 if(FAILED(ua->GetFocusedElement(&el.p))||!el.p)return true;
 return FAILED(el->get_CurrentIsPassword(&pw))||pw;
}
#include "frame.h"
string capture(RECT r,const vector<RECT>& masks,const vector<RECT>* allowed=nullptr,int longSide=1440){
 using namespace Gdiplus;
 int w=r.right-r.left,h=r.bottom-r.top;
 double scale=min(1.,double(longSide)/max(w,h));int x=max(1,int(w*scale)),y=max(1,int(h*scale));
 Bitmap bmp(x,y,PixelFormat24bppRGB);
 {Graphics g(&bmp);
 if(!DesktopFrame::draw(g,r,x,y)){
 HDC dest=g.GetHDC(),src=GetDC(0);
 SetStretchBltMode(dest,HALFTONE);SetBrushOrgEx(dest,0,0,nullptr);
 bool ok=StretchBlt(dest,0,0,x,y,src,r.left,r.top,w,h,SRCCOPY);
 ReleaseDC(0,src);g.ReleaseHDC(dest);if(!ok)return "";
 }
 SolidBrush privacy(Color(21,29,41));
 if(allowed){
  Region outside(Rect(0,0,x,y));
  if(outside.GetLastStatus()!=Ok)return "";
  for(auto a:*allowed){
   int left=int((a.left-r.left)*scale)+3,top=int((a.top-r.top)*scale)+3;
   int width=int((a.right-a.left)*scale)-6,height=int((a.bottom-a.top)*scale)-6;
   if(width>0&&height>0&&outside.Exclude(Rect(left,top,width,height))!=Ok)return "";
  }
  if(g.FillRegion(&privacy,&outside)!=Ok)return "";
 }
 for(auto m:masks){
 RECT clipped{};
 if(!IntersectRect(&clipped,&m,&r))continue;
 int left=int((clipped.left-r.left)*scale),top=int((clipped.top-r.top)*scale);
 if(g.FillRectangle(&privacy,left-3,top-3,int((clipped.right-clipped.left)*scale)+7,
     int((clipped.bottom-clipped.top)*scale)+7)!=Ok)return "";
 }
 }
 Com<IStream> stream;CLSID jpg={0x557cf401,0x1a04,0x11d3,{0x9a,0x73,0,0,0xf8,0x1e,0xf3,0x2e}};
 ULONG quality=75;
 EncoderParameters options{};
 options.Count=1;
 options.Parameter[0].Guid={0x1d5be4b5,0xfa4a,0x452d,{0x9c,0xdd,0x5d,0xb3,0x51,0x05,0xe7,0xeb}};
 options.Parameter[0].Type=EncoderParameterValueTypeLong;
 options.Parameter[0].NumberOfValues=1;options.Parameter[0].Value=&quality;
 if(FAILED(CreateStreamOnHGlobal(0,TRUE,&stream.p))||bmp.Save(stream.p,&jpg,longSide==1280?&options:nullptr)!=Ok)return "";
 HGLOBAL mem;STATSTG st{};stream->Stat(&st,STATFLAG_NONAME);
 if(FAILED(GetHGlobalFromStream(stream.p,&mem)))return "";
 auto data=(BYTE*)GlobalLock(mem);auto out=b64(data,st.cbSize.LowPart);GlobalUnlock(mem);return out;
}
vector<POINT> badges;
bool hotkeys[4]{};
// Acquire the replacement first. A conflict must leave the working key intact.
int shortcutId=0;
string shortcutName="off";
bool bindShortcut(const string& name){
 if(name==shortcutName)return true;
 UINT mods=MOD_CONTROL|MOD_NOREPEAT,key=VK_SPACE;
 if(name=="shiftG"){mods|=MOD_SHIFT;key='G';}
 else if(name=="altG"){mods|=MOD_ALT;key='G';}
 else if(name=="altSpace")mods|=MOD_ALT;
 else if(name!="space"&&name!="off")return false;
 int next=name=="off"?0:shortcutId==6?7:6;
 if(next&&!RegisterHotKey(bar,next,mods,key))return false;
 if(shortcutId&&!UnregisterHotKey(bar,shortcutId)){
  if(next)UnregisterHotKey(bar,next);
  return false;
 }
 shortcutId=next;shortcutName=name;return true;
}
string controls(HWND h,bool buttons=false,bool fields=false,bool guide=false,IUIAutomationElement* document=nullptr,const RECT* desktop=nullptr){
 if(buttons)badges.clear();
 if(!ua)return "[]";
 Com<IUIAutomationElement> root;Com<IUIAutomationCondition> cond;Com<IUIAutomationElementArray> list;
 // Fetch the required UIA properties in one pass across process boundaries.
 Com<IUIAutomationCacheRequest> cache;
 if(FAILED(ua->CreateCacheRequest(&cache.p))||!cache.p)return "[]";
 for(auto prop:{UIA_NamePropertyId,UIA_BoundingRectanglePropertyId,UIA_IsPasswordPropertyId,UIA_ControlTypePropertyId,UIA_IsEnabledPropertyId})
 if(FAILED(cache->AddProperty(prop)))return "[]";
 VARIANT v{};v.vt=VT_BOOL;v.boolVal=VARIANT_FALSE;
 // For semantic browser tasks enumerate just the embedded page, not the
 // tab strip, address bar, extensions or duplicate renderer surfaces.
 if(document){document->AddRef();root.p=document;}
 else if(FAILED(ua->ElementFromHandle(h,&root.p)))return "[]";
 // Exclude protected fields in the UIA query before requesting cached
 // names. Recheck the flag on the returned snapshot below as well.
 Com<IUIAutomationCondition> visible,publicOnly;
 if(!root.p||
 FAILED(ua->CreatePropertyCondition(UIA_IsOffscreenPropertyId,v,&visible.p))||!visible.p||
 FAILED(ua->CreatePropertyCondition(UIA_IsPasswordPropertyId,v,&publicOnly.p))||!publicOnly.p||
 FAILED(ua->CreateAndCondition(visible.p,publicOnly.p,&cond.p))||!cond.p||
 FAILED(root->FindAllBuildCache(TreeScope_Descendants,cond.p,cache.p,&list.p))||!list.p)return "[]";
 int n=0;
 if(FAILED(list->get_Length(&n))||((guide||fields)&&n>400))return "null";
 string s="[";
 for(int i=0;i<min(n,400);++i){
 Com<IUIAutomationElement> el;BOOL secret=TRUE;RECT r{};BSTR name=nullptr;
 if(FAILED(list->GetElement(i,&el.p))||!el.p||FAILED(el->get_CachedIsPassword(&secret))||secret||
 FAILED(el->get_CachedBoundingRectangle(&r))||r.right<=r.left||r.bottom<=r.top)continue;
 int x=(r.left+r.right)/2,y=(r.top+r.bottom)/2;
 const char* role="";
 if(document&&!fields){
  // Do not export edit values or static document text as controls.
  CONTROLTYPEID type{};BOOL enabled=FALSE;
  if(FAILED(el->get_CachedControlType(&type))||FAILED(el->get_CachedIsEnabled(&enabled))||!enabled||
     GetAncestor(WindowFromPoint({x,y}),GA_ROOT)!=h)continue;
  switch(type){
   case UIA_HyperlinkControlTypeId:role="link";break;
   case UIA_ButtonControlTypeId:role="button";break;
   case UIA_MenuItemControlTypeId:role="menu item";break;
   case UIA_TabItemControlTypeId:role="tab";break;
   case UIA_CheckBoxControlTypeId:role="checkbox";break;
   case UIA_RadioButtonControlTypeId:role="radio";break;
   case UIA_ListItemControlTypeId:role="list item";break;
   case UIA_ComboBoxControlTypeId:role="combo box";break;
   default:continue;
  }
 }
 if(guide){
  CONTROLTYPEID type{};BOOL enabled=FALSE;
  if(FAILED(el->get_CachedControlType(&type))||type==UIA_EditControlTypeId||
     (desktop&&type==UIA_TextControlTypeId)||
     FAILED(el->get_CachedIsEnabled(&enabled))||!enabled||GetAncestor(WindowFromPoint({x,y}),GA_ROOT)!=h)continue;
 }
 if(fields){
  CONTROLTYPEID type{};BOOL enabled=FALSE;
  if(FAILED(el->get_CachedControlType(&type))||type!=UIA_EditControlTypeId||
     FAILED(el->get_CachedIsEnabled(&enabled))||!enabled)continue;
 }
 if(buttons){
 CONTROLTYPEID type{};BOOL enabled=FALSE;
 if(FAILED(el->get_CachedControlType(&type))||
 (type!=UIA_ButtonControlTypeId&&type!=UIA_HyperlinkControlTypeId&&type!=UIA_MenuItemControlTypeId&&
 type!=UIA_TabItemControlTypeId&&type!=UIA_CheckBoxControlTypeId&&type!=UIA_RadioButtonControlTypeId&&
 type!=UIA_ListItemControlTypeId&&type!=UIA_ComboBoxControlTypeId)||
 FAILED(el->get_CachedIsEnabled(&enabled))||!enabled||GetAncestor(WindowFromPoint({x,y}),GA_ROOT)!=h)continue;
 }
 if(!PtInRect(desktop?desktop:&area,{x,y})||FAILED(el->get_CachedName(&name))||!name)continue;
 string label=utf(name);SysFreeString(name);if(label.empty()||label.size()>100)continue;
 if(buttons){
 POINT p{x-area.left,y-area.top};
 if(any_of(badges.begin(),badges.end(),[&](POINT a){return abs(a.x-p.x)<40&&abs(a.y-p.y)<32;}))continue;
 if(badges.size()>=60)break;
 badges.push_back(p);
 }
 if(s.size()>1)s+=",";
 if(desktop){
  s+="["+quote(label)+","+to_string(MulDiv(x-desktop->left,1000,desktop->right-desktop->left-1))+","+
     to_string(MulDiv(y-desktop->top,1000,desktop->bottom-desktop->top-1))+"]";
  continue;
 }
 s+="["+quote(label)+","+to_string((x-area.left)*1000/(area.right-area.left))+","+to_string((y-area.top)*1000/(area.bottom-area.top))+(document?","+quote(role):"")+"]";
 }return s+"]";
}
POINT xy(int x,int y){
 return {area.left+(area.right-area.left)*x/1000,area.top+(area.bottom-area.top)*y/1000};
}
bool reduced=false;
#include "companion.h"
#include "desktop.h"
void mark(POINT,string,string,int,bool);
namespace Freehand {void clear();}
namespace Ink {void clear();bool active();}
#include "observation.h"
void mark(POINT p,string style,string label,int duration,bool click=false){
 ping=GetTickCount();markPoint=p;ripple=click;
 flightMs=reduced||click?0:clamp(cursorDuration?cursorDuration:duration,100,400);
 shape=style;caption=wide(label).substr(0,60);
 departure=p;
 if(flightMs)GetCursorPos(&departure);
 animateMarker();
 if(!reduced)SetTimer(bar,3,16,nullptr);
 SetTimer(bar,2,click?550:4500,nullptr);
}
bool speechPreview=false;
void unmark(){Freehand::clear();namedPreview=speechPreview=false;Ink::clear();KillTimer(bar,3);hideGrid();ShowWindow(marker,SW_HIDE);KillTimer(bar,2);}
string boundTitle;
DWORD boundPid=0;
vector<COLORREF> pixels;
vector<COLORREF> sample(POINT p){
 // Read from the compositor only once per check.
 vector<COLORREF> values;HDC screen=GetDC(nullptr);
 if(!screen)return values;
 HDC mem=CreateCompatibleDC(screen);
 BITMAPINFO format{};
 auto& h=format.bmiHeader;
 h.biSize=sizeof h;h.biWidth=31;h.biHeight=-21;h.biPlanes=1;h.biBitCount=32;h.biCompression=BI_RGB;
 void* bits=nullptr;
 HBITMAP bmp=CreateDIBSection(screen,&format,DIB_RGB_COLORS,&bits,nullptr,0);
 auto old=mem&&bmp?SelectObject(mem,bmp):nullptr;
 // Flush GDI before reading the DIB directly. Retain the same 35 RGB
 // samples for target verification, ignoring the unused high byte.
 if(old&&bits&&BitBlt(mem,0,0,31,21,screen,p.x-15,p.y-10,SRCCOPY)&&GdiFlush()){
  const auto data=static_cast<const DWORD*>(bits);
  values.reserve(35);
  for(int i=0;i<31;i+=5)for(int j=0;j<21;j+=5)values.push_back(data[j*31+i]&0xffffff);
 }
 if(old)SelectObject(mem,old);
 if(bmp)DeleteObject(bmp);
 if(mem)DeleteDC(mem);
 ReleaseDC(nullptr,screen);
 return values;
}
bool same(){
 RECT r;return bound==target&&region(bound,r)&&EqualRect(&r,&area)&&title(bound)==boundTitle;
}
bool hit(POINT p){return GetAncestor(WindowFromPoint(p),GA_ROOT)==bound;}
// A drag never comes from the model. Validate a single drawing surface
// and both endpoints, then issue a short, indivisible button-down/up batch.
struct PaintStroke {
 int view=-1;
 POINT start{},end{};
 vector<COLORREF> from,to;
} stroke;
bool paintSurface(POINT start,POINT end){
 if(!ua||!appMatches(bound,"paint")||!hit(start)||!hit(end))return false;
 Com<IUIAutomationElement> first,last;
 BOOL sameElement=FALSE,password=TRUE,enabled=FALSE;
 CONTROLTYPEID type{};
 RECT bounds{};
 if(FAILED(ua->ElementFromPoint(start,&first.p))||!first.p||
    FAILED(ua->ElementFromPoint(end,&last.p))||!last.p||
    FAILED(ua->CompareElements(first.p,last.p,&sameElement))||!sameElement||
    FAILED(first->get_CurrentIsPassword(&password))||password||
    FAILED(first->get_CurrentIsEnabled(&enabled))||!enabled||
    FAILED(first->get_CurrentControlType(&type))||
    FAILED(first->get_CurrentBoundingRectangle(&bounds))||
    !PtInRect(&bounds,start)||!PtInRect(&bounds,end))return false;
 if(type!=UIA_PaneControlTypeId&&type!=UIA_DocumentControlTypeId&&type!=UIA_CustomControlTypeId&&type!=UIA_ImageControlTypeId)return false;
 for(int i=1;i<16;i++){
  POINT q{start.x+(end.x-start.x)*i/16,start.y+(end.y-start.y)*i/16};
  if(!hit(q))return false;
 }
 return true;
}
bool sendStroke(POINT start,POINT end){
 int left=GetSystemMetrics(SM_XVIRTUALSCREEN),top=GetSystemMetrics(SM_YVIRTUALSCREEN);
 int width=GetSystemMetrics(SM_CXVIRTUALSCREEN),height=GetSystemMetrics(SM_CYVIRTUALSCREEN);
 if(width<2||height<2)return false;
 INPUT batch[19]{};
 for(auto& in:batch)in.type=INPUT_MOUSE;
 for(int i=0;i<=16;i++){
  auto& m=batch[i?i+1:0].mi;
  m.dwFlags=MOUSEEVENTF_MOVE|MOUSEEVENTF_ABSOLUTE|MOUSEEVENTF_VIRTUALDESK|MOUSEEVENTF_MOVE_NOCOALESCE;
  m.dx=LONG((start.x-left+(end.x-start.x)*i/16)*65535LL/(width-1));
  m.dy=LONG((start.y-top+(end.y-start.y)*i/16)*65535LL/(height-1));
 }
 batch[1].mi.dwFlags=MOUSEEVENTF_LEFTDOWN;
 batch[18].mi.dwFlags=MOUSEEVENTF_LEFTUP;
 for(int key:{VK_LBUTTON,VK_RBUTTON,VK_MBUTTON,VK_CONTROL,VK_MENU,VK_SHIFT,VK_LWIN,VK_RWIN})
  if(GetAsyncKeyState(key)<0)return false;
 LASTINPUTINFO info{sizeof info};
 if(!same()||GetForegroundWindow()!=bound||!GetLastInputInfo(&info)||info.dwTime!=armedAt)return false;
 UINT sent=SendInput(19,batch,sizeof(INPUT));
 if(sent>=2&&sent<19)SendInput(1,&batch[18],sizeof(INPUT));
 return sent==19;
}
// Ctrl+W can close an entire document elsewhere. Only target known browser windows.
bool browserWindow(HWND w){
 auto path=executable(w);
 auto base=path.substr(path.find_last_of(L"\\/")+1);
 for(auto app:{L"chrome.exe",L"msedge.exe",L"firefox.exe",L"brave.exe",L"vivaldi.exe",L"opera.exe",L"comet.exe"})
  if(!_wcsicmp(base.c_str(),app))return true;
 return false;
}
bool keyInput(string arg){
 if(arg=="shift tab")return shortcut({VK_SHIFT,VK_TAB});
 if(arg=="close tab")return browserWindow(bound)&&shortcut({VK_CONTROL,'W'});
 if(arg=="reopen tab")return browserWindow(bound)&&shortcut({VK_CONTROL,VK_SHIFT,'T'});
 if(arg=="next tab")return shortcut({VK_CONTROL,VK_TAB});
 if(arg=="previous tab")return shortcut({VK_CONTROL,VK_SHIFT,VK_TAB});
 if(arg=="go back")return shortcut({VK_MENU,VK_LEFT});
 if(arg=="go forward")return shortcut({VK_MENU,VK_RIGHT});
 if(arg=="next desktop")return shortcut({VK_LWIN,VK_CONTROL,VK_RIGHT});
 if(arg=="previous desktop")return shortcut({VK_LWIN,VK_CONTROL,VK_LEFT});
 if(arg=="large icons")return shortcut({VK_CONTROL,VK_SHIFT,'2'});
 if(arg=="details view")return shortcut({VK_CONTROL,VK_SHIFT,'6'});
 if(arg=="zoom in")return shortcut({VK_CONTROL,VK_OEM_PLUS});
 if(arg=="zoom out")return shortcut({VK_CONTROL,VK_OEM_MINUS});
 if(arg=="reset zoom")return shortcut({VK_CONTROL,'0'});
 if(arg=="full screen")return shortcut({VK_F11});
 if(arg=="refresh")return shortcut({VK_F5});
 if(arg=="home")return shortcut({VK_HOME});
 if(arg=="end")return shortcut({VK_END});
 static const vector<pair<string,WORD>> keys={{"enter",VK_RETURN},{"tab",VK_TAB},{"up",VK_UP},{"down",VK_DOWN},{"left",VK_LEFT},{"right",VK_RIGHT},{"escape",VK_ESCAPE},{"space",VK_SPACE},{"backspace",VK_BACK},{"page up",VK_PRIOR},{"page down",VK_NEXT},{"find",'F'},{"new tab",'T'},{"address bar",'L'},{"select all",'A'},{"undo",'Z'},{"copy",'C'},{"paste",'V'}};
 for(auto [name,k]:keys)if(arg==name){
 vector<INPUT> a;auto push=[&](WORD vk,DWORD f){INPUT v{};v.type=INPUT_KEYBOARD;v.ki.wVk=vk;v.ki.dwFlags=f;a.push_back(v);};
 bool ctrl=k>='A'&&k<='Z';if(ctrl)push(VK_CONTROL,0);push(k,0);push(k,KEYEVENTF_KEYUP);if(ctrl)push(VK_CONTROL,KEYEVENTF_KEYUP);
 return SendInput(a.size(),a.data(),sizeof(INPUT))==a.size();}
 return false;
}
bool sendText(wstring t){
 if(t.empty()||t.size()>500||any_of(t.begin(),t.end(),[](auto c){return c<32;}))return false;
 vector<INPUT> a;for(wchar_t c:t){INPUT v{};v.type=INPUT_KEYBOARD;v.ki.wScan=c;v.ki.dwFlags=KEYEVENTF_UNICODE;
 a.push_back(v);v.ki.dwFlags|=KEYEVENTF_KEYUP;a.push_back(v);}
 return SendInput(a.size(),a.data(),sizeof(INPUT))==a.size();
}
#include "installed_apps.h"
#include "calculator.h"
#include "site_target.h"
// Web destinations are constant. Never interpolate a transcript into a URL.
static const map<string,wstring> webApps={
 {"youtube",L"https://www.youtube.com/"},{"gmail",L"https://mail.google.com/"},
 {"google",L"https://www.google.com/"},{"github",L"https://github.com/"},
 {"chatgpt",L"https://chatgpt.com/"},{"google maps",L"https://maps.google.com/"},
 {"google drive",L"https://drive.google.com/"},{"linkedin",L"https://www.linkedin.com/"},
 {"instagram",L"https://www.instagram.com/"},{"netflix",L"https://www.netflix.com/"},
 {"google docs",L"https://docs.google.com/"},{"google meet",L"https://meet.google.com/"},
 {"whatsapp web",L"https://web.whatsapp.com/"},{"reddit",L"https://www.reddit.com/"},
 {"slack",L"https://app.slack.com/client/"},{"notion",L"https://www.notion.so/"},
 {"figma",L"https://www.figma.com/"},{"teams web",L"https://teams.microsoft.com/"},
 {"twitch",L"https://www.twitch.tv/"},{"x",L"https://x.com/"}
};
#include "browser.h"
bool launch(string name){
 auto site=webApps.find(name);
 if(site!=webApps.end())return (INT_PTR)ShellExecuteW(bar,L"open",site->second.c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32;
 static const map<string,string> aliases={
  {"edge","Microsoft Edge"},{"word","Word"},{"excel","Excel"},{"powerpoint","PowerPoint"},
  {"firefox","Firefox"},{"brave","Brave"},{"spotify","Spotify"},{"whatsapp","WhatsApp"},
  {"teams","Microsoft Teams"},{"outlook","Outlook (new)"},{"comet","Comet"},{"postman","Postman"},
  {"antigravity","Antigravity"},{"zoom","Zoom Workplace"},{"discord","Discord"}
 };
 auto it=aliases.find(name);
 if(it!=aliases.end())return installedApp(it->second)||(it->second!=name&&installedApp(name));
 if(name=="chrome"||name=="vs code"||name=="terminal")return openTool(name);
 wstring path;wchar_t sys[MAX_PATH];GetSystemDirectory(sys,MAX_PATH);
 if(name=="notepad"||name=="calculator"||name=="paint")path=wstring(sys)+L"\\"+(name=="notepad"?L"notepad.exe":name=="paint"?L"mspaint.exe":L"calc.exe");
 else if(name=="sound settings")path=L"ms-settings:sound";
 else if(name=="display settings")path=L"ms-settings:display";
 else if(name=="clock")path=L"ms-clock:";
 else if(name=="calendar")path=L"outlookcal:";
 else if(name=="snipping tool")path=L"ms-screenclip:";
 else if(name=="settings")path=L"ms-settings:";
 else if(name=="browser")path=L"https://www.google.com/";
 else if(name=="explorer") {GetWindowsDirectory(sys,MAX_PATH);path=wstring(sys)+L"\\explorer.exe";}
 else return openFolder(name);
 return (INT_PTR)ShellExecuteW(bar,L"open",path.c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32;
}
struct Handle{HINTERNET h{};~Handle(){if(h)WinHttpCloseHandle(h);}};
// A reachability check, never authentication. Do not send audio or follow redirects.
bool liquidReady(){
 Handle sess{WinHttpOpen(L"SkyGlide/0.12",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
 if(!sess.h||!WinHttpSetTimeouts(sess.h,1500,1500,1500,1500))return false;
 Handle conn{WinHttpConnect(sess.h,L"127.0.0.1",8765,0)};
 if(!conn.h)return false;
 Handle req{WinHttpOpenRequest(conn.h,L"GET",L"/",nullptr,nullptr,nullptr,0)};
 DWORD policy=WINHTTP_OPTION_REDIRECT_POLICY_NEVER,code=0,len=sizeof code;
 if(!req.h||!WinHttpSetOption(req.h,WINHTTP_OPTION_REDIRECT_POLICY,&policy,sizeof policy)||
    !WinHttpSendRequest(req.h,nullptr,0,nullptr,0,0,0)||!WinHttpReceiveResponse(req.h,nullptr)||
    !WinHttpQueryHeaders(req.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&code,&len,nullptr)||code!=200)return false;
 string pageText;char buf[2048];DWORD n;
 for(int i=0;i<8;i++){
  if(!WinHttpReadData(req.h,buf,sizeof buf,&n)||!n)break;
  pageText.append(buf,n);
  if(pageText.find("<title>LiquidLilly</title>")!=string::npos&&pageText.find("/call.js")!=string::npos)return true;
 }
 return false;
}
// Only text conversations publish partial output. Never stream action JSON.
void postChat(int gen,string payload){
 struct Chunk{int generation;string data;};
 dispatch(web,[](View,void* x){
  unique_ptr<Chunk> c((Chunk*)x);
  if(c->generation==epoch)event("chatChunk",c->data);
 },new Chunk{gen,std::move(payload)});
}
string http(bool local,string key,string body,int gen,bool speech=false,string stream="",bool gemini=false,string provider=""){
 bool studio=provider=="studio";
 auto target=Endpoints::chat(speech?"cloud":local?"local":provider);
 if(!target||(!speech&&gemini!=(provider=="gemini")))return "Unknown model endpoint.";
 bool loopback=target.local;
 if(!loopback&&(key.empty()||key.find_first_of("\r\n")!=string::npos))return "Enter an API key in Preferences.";
 Handle session{WinHttpOpen(L"SkyGlide/0.12",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
 if(!session.h)return "Network unavailable.";
 WinHttpSetTimeouts(session.h,6000,6000,12000,60000);
 Handle conn{WinHttpConnect(session.h,wide(target.host).c_str(),target.port,0)};
 auto path=wide(target.base+(local?"/chat":speech?"/audio/speech":"/chat/completions"));
 Handle req{WinHttpOpenRequest(conn.h,L"POST",path.c_str(),nullptr,nullptr,nullptr,loopback?0:WINHTTP_FLAG_SECURE)};
 DWORD policy=WINHTTP_OPTION_REDIRECT_POLICY_NEVER;
 if(!req.h||!WinHttpSetOption(req.h,WINHTTP_OPTION_REDIRECT_POLICY,&policy,sizeof policy))return "Provider connection unavailable.";
 wstring headers=L"Content-Type: application/json\r\n";
 if(!loopback)headers+=L"Authorization: Bearer "+wide(key)+L"\r\n";
 if(gen!=epoch||!req.h||!WinHttpSendRequest(req.h,headers.c_str(),-1,body.data(),body.size(),body.size(),0)||!WinHttpReceiveResponse(req.h,0))
 return studio?"Start LM Studio on port 1234.":local?"Start Ollama on port 11434.":"Check your internet connection.";
 DWORD status=0,len=sizeof status;
 WinHttpQueryHeaders(req.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&status,&len,nullptr);
 if(status!=200)return "Provider returned HTTP "+to_string(status)+". Check the model, key and quota.";
 string result;DWORD n;char buf[8192];
 size_t emitted=0,complete=0;ULONGLONG last=0;
 while(gen==epoch){
 if(!WinHttpReadData(req.h,buf,sizeof buf,&n))return "Provider response interrupted.";
 if(!n)break;
 if(result.size()+n>(speech?12000000u:1000000u))return "Provider response too large.";
 result.append(buf,n);
 if(!stream.empty()){
  // Delimit on the wire to avoid splitting UTF-8 across WebView messages.
  for(size_t i=result.size()-n;i<result.size();i++)if(result[i]=='\n')complete=i+1;
  auto now=GetTickCount64();
  if(complete>emitted&&(!last||now-last>=40)){
   postChat(gen,stream+"|"+result.substr(emitted,complete-emitted));
   emitted=complete;last=now;
  }
 }
 }
 return gen==epoch?result:"Stopped";
}
void halt();
#include "local_voice.h"
#include "speech.h"
#include "playback.h"
void streamCapture(int id,const string& endpoint,const string& profile){
 Speech::listen(id,"",false,false,endpoint,false,WAVE_MAPPER,false,false,true,false,"",profile=="gemini"||profile=="geminiTurn",profile=="geminiTurn");
}
bool useLocalCapture(){
 return LocalVoice::installed();
}
void localCapture(int id,bool diagnostic,const string& endpoint,const string& profile,UINT pinned,const string& name){
 wchar_t locale[LOCALE_NAME_MAX_LENGTH]{};
 GetUserDefaultLocaleName(locale,LOCALE_NAME_MAX_LENGTH);
 string language=!_wcsnicmp(locale,L"te",2)?"te":!_wcsnicmp(locale,L"hi",2)?"hi":"en";
 if(!profile.empty())language=profile.substr(6,2);
 const bool small=profile.empty()
   ? (language=="hi"||language=="te")&&LocalVoice::smallAvailable()
   : profile.size()>8&&profile.substr(8)==":small";
 Speech::listen(id,language,true,diagnostic,endpoint,small,pinned,false,false,false,false,name,false,false,profile.empty()&&small);
}
void testLevel(int id,UINT device,bool playback,bool sampleTest,string route){
 auto source=!route.empty()?wide(route):(playback||device==WAVE_MAPPER)?wstring{}:endpointID(device);
 Speech::listen(id,"",false,true,utf(source),false,source.empty()?device:WAVE_MAPPER,true,playback,false,sampleTest,source.empty()&&device!=WAVE_MAPPER?inputName(device):"");
}
#include "dock.h"
#include "settings.h"
#include "phone.h"
#include "ink.h"
#include "freehand.h"
#include "sketch_preview.h"
#include "captions.h"
#include "reading.h"
#include "price_guide.h"
// Reveal the already-sized WebView by clipping its region. Resizing the
// WebView on every animation frame would trigger repeated browser layouts.
struct Reveal { int width,height,radius,from; ULONGLONG start; } reveal{};
bool floatingLogo=false;
void clipBar(int w,int h,int radius){
 // The transparent area around the movable logo belongs to the underlying app.
 int dpi=GetDpiForWindow(bar);
 int top=floatingLogo?MulDiv(76,dpi,96):0;
 HRGN region=CreateRoundRectRgn(0,top,w+1,h+1,radius,radius);
 if(region&&floatingLogo){
  int d=MulDiv(68,dpi,96),x=(w-d)/2;
  HRGN logo=CreateEllipticRgn(x,0,x+d+1,d+1);
  if(logo){CombineRgn(region,region,logo,RGN_OR);DeleteObject(logo);}
 }
 if(region&&!SetWindowRgn(bar,region,TRUE))DeleteObject(region);
}
void revealFrame(){
 double t=min(1.,(GetTickCount64()-reveal.start)/165.);
 double remaining=(1-t)*(1-t)*(1-t);
 int h=reveal.height-int((reveal.height-reveal.from)*remaining);
 clipBar(reveal.width,h,reveal.radius);
 if(t>=1){KillTimer(bar,6);reveal.start=0;}
}
bool opening=false;
int panelWidth=410;
bool sheet=false,inlineBar=false;
BOOL CALLBACK collectDisplay(HMONITOR screen,HDC,LPRECT,LPARAM data){
 auto& entries=*reinterpret_cast<vector<MONITORINFO>*>(data);
 MONITORINFO mi{sizeof mi};
 if(GetMonitorInfo(screen,&mi)&&!IsRectEmpty(&mi.rcWork))entries.push_back(mi);
 return TRUE;
}
#include "display_geometry.h"
bool moveBar(bool back){
 vector<MONITORINFO> displays;
 if(!EnumDisplayMonitors(nullptr,nullptr,collectDisplay,reinterpret_cast<LPARAM>(&displays))||displays.size()<2)return false;
 sort(displays.begin(),displays.end(),[](const auto& a,const auto& b){
  return a.rcWork.left==b.rcWork.left?a.rcWork.top<b.rcWork.top:a.rcWork.left<b.rcWork.left;
 });
 MONITORINFO current{sizeof current};
 if(!GetMonitorInfo(MonitorFromWindow(bar,MONITOR_DEFAULTTONEAREST),&current))return false;
 for(size_t i=0;i<displays.size();i++){
  if(!EqualRect(&current.rcMonitor,&displays[i].rcMonitor))continue;
  RECT desk=displays[(i+(back?displays.size()-1:1))%displays.size()].rcWork;
  RECT w{};if(!GetWindowRect(bar,&w))return false;
  return SetWindowPos(bar,HWND_TOPMOST,(desk.left+desk.right-(w.right-w.left))/2,desk.top+12,0,0,SWP_NOSIZE|SWP_NOACTIVATE)!=FALSE;
 }
 return false;
}
struct SheetSize{int width=0,height=0;} setupSize,settingsSize;
SheetSize* userSize=nullptr;
POINT dragStart{};
RECT dragRect{};
bool sizing=false;
// Remember a physical anchor only after an explicit drag. Recover off-screen
// positions after monitor removal, and keep transient sheets independent.
constexpr auto placementKey=L"Software\\SkyGlide";
void rememberComposer(){
 RECT r{};
 if(sheet||compactNative||!GetWindowRect(bar,&r))return;
 POINT center{(r.left+r.right)/2,(r.top+r.bottom)/2};
 RegSetKeyValueW(HKEY_CURRENT_USER,placementKey,L"ComposerCenter",REG_BINARY,&center,sizeof center);
}
void positionComposer(RECT& desk,int w,int h,int& x,int& y,double k){
 POINT p{};DWORD size=sizeof p;
 if(RegGetValueW(HKEY_CURRENT_USER,placementKey,L"ComposerCenter",RRF_RT_REG_BINARY,nullptr,&p,&size)==ERROR_SUCCESS&&size==sizeof p){
  MONITORINFO mi{sizeof mi};
  if(GetMonitorInfo(MonitorFromPoint(p,MONITOR_DEFAULTTONULL),&mi)){
   desk=mi.rcWork;x=p.x-w/2;y=p.y-h/2;return;
  }
 }
 x=(desk.left+desk.right-w)/2;y=desk.bottom-h-int(18*k);
}
void resizeBar(int height){
 if(compactNative)height=dockHeight;
 RECT r{},desk;GetWindowRect(bar,&r);
 MONITORINFO mi{sizeof mi};GetMonitorInfo(MonitorFromWindow(bar,MONITOR_DEFAULTTONEAREST),&mi);desk=mi.rcWork;
 double k=GetDpiForWindow(bar)/96.;
 int w=min(int((compactNative?dockWidth:panelWidth)*k),int(desk.right-desk.left)),h=min(int(height*k+0.9),int(desk.bottom-desk.top));
 int x=height==0?(desk.left+desk.right-w)/2:r.left,y=height==0?desk.top+12:r.top;
 if(!height)h=int(352*k+0.9);
 else if(w!=r.right-r.left)x=(r.left+r.right-w)/2;
 if(height&&!sheet&&!compactNative)positionComposer(desk,w,h,x,y,k);
 x=max(int(desk.left),min(x,int(desk.right)-w));y=max(int(desk.top),min(y,int(desk.bottom)-h));
 bool previousLogo=floatingLogo;
 floatingLogo=!inlineBar&&!sheet&&!compactNative&&height>=142&&h>=MulDiv(142,GetDpiForWindow(bar),96);
 int radius=floatingLogo&&height==142?int(66*k):(compactNative||height<=66)?h:int(38*k);
 bool expand=opening&&!compactNative&&height>66;
 if(previousLogo==floatingLogo&&!opening&&!compactNative&&height&&w==r.right-r.left&&h==r.bottom-r.top&&x==r.left&&y==r.top)return;
 KillTimer(bar,6);reveal.start=0;
 SetWindowPos(bar,sheet?HWND_NOTOPMOST:HWND_TOPMOST,x,y,w,h,SWP_NOACTIVATE|SWP_SHOWWINDOW);
 if(expand&&!reduced&&SetTimer(bar,6,16,nullptr)){
   reveal={w,h,radius,min(h,int((floatingLogo?142:66)*k)),GetTickCount64()};revealFrame();
 }else clipBar(w,h,radius);
 if(expand||compactNative)opening=false;
 if(dock)placeDock();
}
#include "invoke.h"
#include "background.h"
#include "notepad.h"
#include "local_plan.h"
#include "bundled_plan.h"
#include "nyx_bridge.h"
void releaseField(){forgetInvoke();if(proposedField){proposedField->Release();proposedField=nullptr;}}
// Register only while a task is pending. Do not retain key codes, text or positions.
bool guarding=false,takenOver=false;
bool guardTask(bool start){
 if(start==guarding)return true;
 POINT pos{};
 if(start&&!GetCursorPos(&pos))return false;
 DWORD flags=start?RIDEV_INPUTSINK:RIDEV_REMOVE;
 HWND window=start?bar:nullptr;
 RAWINPUTDEVICE devices[]={{1,2,flags,window},{1,6,flags,window}};
 if(!RegisterRawInputDevices(devices,2,sizeof(RAWINPUTDEVICE)))return false;
 if(start)taskMotion.start(pos.x,pos.y);
 guarding=start;
 return true;
}
// Allow only an empty writable UIA edit with a recognized, low-risk name.
// Re-read all properties on the same element immediately before SetValue.
bool emptyField(IUIAutomationElement* field,Com<IUIAutomationValuePattern>& pattern,const string& expected){
 BOOL flag=TRUE;CONTROLTYPEID type{};BSTR name=nullptr,value=nullptr;
 if(!field||FAILED(field->get_CurrentControlType(&type))||type!=UIA_EditControlTypeId||
    FAILED(field->get_CurrentIsPassword(&flag))||flag||
    FAILED(field->get_CurrentIsEnabled(&flag))||!flag||
    FAILED(field->get_CurrentHasKeyboardFocus(&flag))||!flag||
    FAILED(field->get_CurrentIsOffscreen(&flag))||flag||
    FAILED(field->get_CurrentName(&name))||!name)return false;
 wstring label(name,SysStringLen(name));SysFreeString(name);
 CharLowerBuffW(label.data(),DWORD(label.size()));
 if(!draftLabel(label)||(!expected.empty()&&utf(label)!=expected))return false;
 if(FAILED(field->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&pattern.p))||
    !pattern.p||FAILED(pattern->get_CurrentIsReadOnly(&flag))||flag||
    FAILED(pattern->get_CurrentValue(&value)))return false;
 bool empty=SysStringLen(value)==0;SysFreeString(value);return empty;
}
// Chromium posts the renderer edit asynchronously. Poll only the same
// focused provider. Never retry SetValue, and reject a conflicting value.
bool verifyFieldValue(IUIAutomationElement* expected,IUIAutomationValuePattern* pattern,const wstring& words){
 if(!expected||!pattern||words.empty())return false;
 for(int i=0;i<8;i++){
  if(i)Sleep(16);
  Com<IUIAutomationElement> current;
  BOOL equal=FALSE,secret=TRUE;
  if(!Browser::unchanged()||FAILED(ua->GetFocusedElement(&current.p))||!current.p||
     FAILED(ua->CompareElements(current.p,expected,&equal))||!equal||
     FAILED(current->get_CurrentIsPassword(&secret))||secret)return false;
  BSTR actual=nullptr;
  HRESULT status=pattern->get_CurrentValue(&actual);
  bool empty=!SysStringLen(actual);
  bool exact=actual&&words==wstring(actual,SysStringLen(actual));
  SysFreeString(actual);
  if(FAILED(status))return false;
  if(!empty)return exact&&Browser::unchanged();
 }
 return false;
}
string speakingTurn;
bool speakingGemini=false;
#include "player.h"
#include "tools.h"
#include "desktop_frames.h"
#include "gemini_preview.h"
bool previewPacket(const string& pcm){
 auto stream=GeminiPreview::active;
 return stream&&(GeminiPreview::voice&&GetForegroundWindow()==bound&&pcm.size()==1708&&stream->send(pcm));
}
void halt(){
 GeminiPreview::stop();
 DesktopFrames::clear();
 Speech::renderSession=-1;
 Player::stop();
 guardTask(false);stroke={};
 revokeLiveVoice();
 speakingGemini=false;speakingTurn.clear();Background::pending={};Notepad::clear();
 armed=false;visionTicket=-1;liveTicket=0;releaseField();
 ++Playback::generation;++epoch;PlaySoundW(nullptr,nullptr,0);bound=nullptr;ticket++;unmark();if(voice)voice->Speak(nullptr,SPF_PURGEBEFORESPEAK|SPF_ASYNC,nullptr);
}
void bridge(const char* id,const char* raw,void*){
 auto a=unpack(raw);if(a.empty()||token!=a[0]){reply(web,id,1,"\"Denied\"");return;}
 auto done=[&](string result){reply(web,id,0,result.c_str());};
 auto bad=[&](string reason){reply(web,id,1,quote(reason).c_str());};
 string op=a[1];string arg=a[2];
 if(op!="gemini"&&op!="desktopFrames"&&op!="sketch"&&op!="freehand"&&op!="notes"&&op!="shortcut"&&op!="preview"&&op!="moveBar"&&op!="ink"&&op!="savedNote"&&op!="workspace"&&op!="link"&&op!="replaySample"&&op!="phone"&&op!="lockPC"&&op!="preferences"&&op!="chat"&&op!="config"&&op!="liquidReady"&&op!="liquidCall"&&op!="nyxReady"&&op!="lowestPrice"&&op!="calcDisplay"&&op!="appNames"&&op!="taskGuard"&&op!="speechSmallAvailable"&&op!="embeddedSpeech"&&op!="destination"&&op!="browserTabs"&&op!="browserResults"&&op!="ready"&&op!="timer"&&op!="launched"&&op!="placed"&&op!="emptyNote"&&op!="writeEmptyNote"&&op!="speechProfiles"&&op!="onboarding"&&op!="speechSettings"&&op!="maintenance"&&op!="releases"&&op!="downloads"&&op!="caption"&&op!="resize"&&op!="size"&&op!="init"&&op!="personal"&&op!="savePersonal"&&op!="micSettings"&&op!="recordingOutputs"&&op!="recordingInputs"&&op!="inputs"&&op!="mic"&&op!="drag"&&op!="quit"&&op!="hide"&&op!="stop"&&op!="look"&&op!="mark"&&op!="arm"&&op!="act"&&op!="say"&&op!="windows"){
  bad("Unavailable in this edition.");return;
 }
 if(locked&&op!="stop"&&op!="dock"&&op!="size"&&op!="quit"&&op!="config"&&op!="init"&&!(op=="mic"&&arg=="off")){
 bad("Windows is locked.");return;
 }
 // An external audio-only peer can never call this embedded bridge. Pause all
 // local command/capture paths while a Live invitation or call is open.
 if(LiveVoice::active && op!="stop" && op!="quit" && op!="size" && op!="drag" && op!="dock" && op!="meter" && op!="config" && !(op=="mic"&&arg=="off")){
  bad("End Live voice first, or use Stop.");return;
 }
 if(op=="gemini"){GeminiPreview::handle(id,a);return;}
 const bool taskSpeech=op=="say"&&a[4]=="gemini"&&GeminiPreview::task&&
     GeminiPreview::Action::spent&&!GeminiPreview::Action::pending&&!GeminiPreview::active&&
     !listening&&arg.size()<=800&&GeminiPreview::current();
 if(GeminiPreview::viewId>=0&&!taskSpeech&&op!="stop"&&op!="size"&&op!="drag"&&op!="hide"&&op!="quit"&&
    op!="taskGuard"&&!(op=="caption"&&arg=="clear")&&!(op=="mic"&&arg=="off")){
  bad("Finish the Gemini preview first.");return;
 }
 if(op=="openLiveVoice"){
  if(providerKey("cloud").empty()){bad("Select OpenAI and save a project API key in Settings first. Offline voice does not need one.");return;}
  endWatch();halt();++micEpoch;checkEpoch=-1;listening=false;meter={};
  done(launchSettings(true)?"true":"false");return;
 }
 if(op=="speechSettings"||op=="releases"||op=="downloads"){
  wstring dest=op=="speechSettings"?L"ms-settings:speech":L"https://github.com/sivasaiboggu/SkyGlide/releases";
  if(op=="downloads"){
   PWSTR root=nullptr;
   if(FAILED(SHGetKnownFolderPath(FOLDERID_LocalAppData,0,nullptr,&root))){bad("Cannot open updates folder.");return;}
   dest=wstring(root)+L"\\SkyGlide\\Updates";CoTaskMemFree(root);
  }
  if((INT_PTR)ShellExecuteW(bar,L"open",dest.c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32)done("true");
  else bad("Could not open the requested page.");
  return;
 }
 if(op=="link"){
  using namespace BundledPlan;
  if(arg=="disconnect"){disconnect();done("true");return;}
  if(arg=="pair"){
   if(armed||watch.hwnd||dockTalk||!IsWindowVisible(bar)){bad("Show the bar and finish the current task first.");return;}
   disconnect();
   auto peer=make_shared<Link>();
   BundledPlan::link=peer;
   thread([peer](){
    auto exe=LocalVoice::path(L"SkyAccount.exe");
    exchangeWithWorker(exe,L"\""+exe+L"\" --pair","",-1,2048,905000,nullptr,false,peer);
    notifyLink(peer,"closed");
   }).detach();
   done("true");return;
  }
  auto peer=BundledPlan::link;
  if(!peer||peer->closed||!IsWindowVisible(bar)){bad("Open a new paired session.");return;}
  if(arg=="open"){
   if(armed||watch.hwnd||dockTalk||(a[3]!="notepad"&&a[3]!="paint"&&a[3]!="calculator")){
    bad("Cannot open this request.");return;
   }
   done(::launch(a[3])?"true":"false");return;
  }
  if(!peer->send(arg)){bad("Pairing busy. Try again.");return;}
  done("true");return;
 }
 if(op=="phone"){
  if(arg.empty()||arg.size()>48||watch.hwnd||dockTalk||armed){bad("Finish sharing or the current request first.");return;}
  thread([seq=string(id),arg,gen=int(epoch)](){
   auto exe=LocalVoice::path(L"SkyAccount.exe");
   auto output=BundledPlan::exchangeWithWorker(exe,L"\""+exe+L"\"","{\"Action\":\"phone\",\"Text\":"+quote(arg)+"}",gen,1024,95000,nullptr,true);
   if(output.empty())reply(web,seq.c_str(),1,quote("Phone handoff interrupted.").c_str());
   else reply(web,seq.c_str(),0,output.c_str());
  }).detach();return;
 }
 if(op=="savedNote"){
  auto name=a[3];
  if(name.size()<5||name.size()>52||!isalnum((unsigned char)name[0])||
     _stricmp(name.c_str()+name.size()-4,".txt")||
     name.substr(0,name.size()-4).find_first_not_of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 _-")!=string::npos){
   done("false");return;
  }
  if(arg=="open"){
   PWSTR base=nullptr;wchar_t sys[MAX_PATH]{};
   if(!GetSystemDirectoryW(sys,MAX_PATH)||FAILED(SHGetKnownFolderPath(FOLDERID_Profile,0,nullptr,&base))){done("false");return;}
   auto folder=wstring(base)+L"\\SkyGlide Notes";CoTaskMemFree(base);
   auto file=folder+L"\\"+wide(name);
   auto flags=GetFileAttributesW(file.c_str());
   if((GetFileAttributesW(folder.c_str())&FILE_ATTRIBUTE_REPARSE_POINT)||
      (flags&(FILE_ATTRIBUTE_DIRECTORY|FILE_ATTRIBUTE_REPARSE_POINT))){done("false");return;}
   auto app=wstring(sys)+L"\\notepad.exe";
   done((INT_PTR)ShellExecuteW(bar,L"open",app.c_str(),(L"\""+file+L"\"").c_str(),nullptr,SW_SHOWNORMAL)>32?"true":"false");return;
  }
  HWND active=GetForegroundWindow();
  DWORD caret=0;DWORD_PTR count=0,read=0;Com<IUIAutomationElement> field;
  if(arg!="check"||!active||!Notepad::officialApp(active)||title(active).rfind(name+" ",0)!=0){done("false");return;}
  HWND edit=Notepad::documentEditor(active,field,caret);
  auto expected=wide(a[4]);
  if(!edit||expected.size()>800||!Notepad::length(edit,count)||count!=expected.size()){done("false");return;}
  wchar_t sample[802]{};
  bool ok=SendMessageTimeoutW(edit,WM_GETTEXT,802,(LPARAM)sample,SMTO_ABORTIFHUNG|SMTO_BLOCK,150,&read)&&
   read==count&&expected==sample&&active==GetForegroundWindow();
  SecureZeroMemory(sample,sizeof sample);
  done(ok?"true":"false");return;
 }
 if(op=="workspace"){
  if(arg.empty()||arg.size()>3200||arg.find_first_of("\n\r")!=string::npos||!IsWindowVisible(bar)){
   bad("Show SkyGlide and review one short text file at a time.");return;
  }
  thread([seq=string(id),arg,gen=int(epoch)](){
   auto exe=LocalVoice::path(L"SkyNotes.exe");
   auto result=BundledPlan::exchangeWithWorker(exe,L"\""+exe+L"\"",arg,gen,1024,12000);
   if(result.empty()||epoch!=gen)reply(web,seq.c_str(),1,quote("File action interrupted or missing. Check SkyGlide Notes and use the full installer.").c_str());
   else reply(web,seq.c_str(),0,result.c_str());
  }).detach();return;
 }
 if(op=="maintenance"){
  if(arg!="updates"&&arg!="stageUpdate"){bad("Unknown request.");return;}
  thread([seq=string(id),arg](){
   auto exe=LocalVoice::path(L"SkyAccount.exe");
   auto output=BundledPlan::exchangeWithWorker(exe,L"\""+exe+L"\"","{\"Action\":"+quote(arg)+"}",-1,2048,210000);
   if(output.empty())reply(web,seq.c_str(),1,quote("Maintenance service unavailable.").c_str());
   else reply(web,seq.c_str(),0,output.c_str());
  }).detach();return;
 }
 if(op=="preferences"){done(launchSettings()?"true":"false");return;}
 if(op=="tour"){
 DWORD flag=0,n=sizeof flag;
 auto status=RegGetValueW(HKEY_CURRENT_USER,reg,L"Tour",RRF_RT_REG_DWORD,nullptr,&flag,&n);
 done(quote(status||!flag?"new":"done"));return;
 }
 if(op=="tourDone"){
 DWORD flag=1;RegSetKeyValueW(HKEY_CURRENT_USER,reg,L"Tour",REG_DWORD,&flag,sizeof flag);
 done("true");return;
 }
 if(op=="liquidReady"){
  thread([seq=string(id)](){reply(web,seq.c_str(),0,liquidReady()?"true":"false");}).detach();return;
 }
 if(op=="liquidCall"){
  // Settings-only handoff. No caller-controlled URLs, audio, or tokens.
  if(listening){bad("Stop the SkyGlide microphone before starting a call.");return;}
  if((INT_PTR)ShellExecuteW(bar,L"open",L"http://127.0.0.1:8765/",nullptr,nullptr,SW_SHOWNORMAL)>32)done("true");
  else bad("Could not open the default browser.");
  return;
 }
 if(op=="nyxReady"){done(NyxBridge::directory().empty()?"false":"true");return;}
 if(op=="lowestPrice"){PriceGuide::start(id);return;}
 if(op=="downloads"){
 thread([seq=string(id),gen=int(epoch)](){
 string result=downloads();
 reply(web,seq.c_str(),0,gen==epoch?result.c_str():"null");
 }).detach();return;
 }
 if(op=="pointed"){
 done(quote(focus()&&!sensitiveApp(target)&&!protectedFocus()?pointedControl():""));return;
 }
 if(op=="phones"){
 string list="[";
 for(auto& entry:bonded()){
 if(list.size()>1)list+=",";
 list+="["+quote(entry.first)+","+quote(entry.second)+"]";
 }
 done(list+"]");return;
 }
 if(op=="receiveDraft"||op=="reviewMove"||op=="sendReply"){
 string request;
 if(op=="reviewMove"){
  if(!armed||a[5]!=to_string(ticket)||!same()||a[3].size()!=32||
     a[3].find_first_not_of("0123456789abcdef")!=string::npos||
     (a[4]!="snap left"&&a[4]!="snap right"&&a[4]!="maximize"&&a[4]!="center")){
   bad("Window review unavailable.");return;
  }
  request=a[3]+"|"+a[4];
 }
 if(op=="sendReply"){
  if(a[3].empty()||a[3].size()>2400){bad("Select a short reply.");return;}
  request=a[3];
 }
 thread([seq=string(id),address=arg,gen=int(epoch),request,handoff=op=="sendReply"](){
 auto draft=exchangePhone(address,gen,request,handoff);
 reply(web,seq.c_str(),0,quote(gen==epoch?draft:"").c_str());
 }).detach();return;
 }
 if(op=="personal"){done(quote(personal()));return;}
 if(op=="savePersonal"){done(savePersonal(arg)?"true":"false");return;}
 if(op=="config"){done(configJSON());return;}
 if(op=="dock"){
 bool next=dock && arg=="1";
 dockStatus=wide(a[3]);dockMessage=wide(a[4]);Ink::follow=a[8]!="off";
 if(dockBusy&&a[5]=="0")Ink::celebrate=GetTickCount();
 Ink::avatar=a[9].empty()?"plane":a[9];
 dockBusy=a[5]=="1";dockWatch=!a[7].empty();dockLive=a[7]=="live";dockTalk=a[7]=="talk";dockRead=a[7]=="read";reduced=a[6]=="1";if(reduced){meter={};KillTimer(bar,3);}
 if(compactNative!=next){
 compactNative=next;opening=!next;
 if(next)resizeBar(66);else {ShowWindow(dock,SW_HIDE);event("layout");}
 }
 if(next){startMeter();InvalidateRect(dock,nullptr,FALSE);}
 done("true");return;
 }
 if(op=="meter"){compactLevel(atoi(arg.c_str()));done("true");return;}
 if(op=="piper"){
  if(arg.empty()||arg.size()>6000){bad("Invalid speech request");return;}
  thread([seq=string(id),message=arg,gen=int(epoch)](){
   string wave=Speech::request(false,"{\"text\":"+quote(message)+"}",gen);
   bool ok=Speech::play(wave,gen);
   reply(web,seq.c_str(),0,ok?"true":"false");
  }).detach();return;
 }
 if(op=="voice"){
 thread([seq=string(id),key=providerKey("cloud"),body=a[3],gen=int(epoch)](){
 string wave=http(false,key,body,gen,true);
 bool ok=Speech::play(wave,gen);
 reply(web,seq.c_str(),0,ok?"true":"false");
 }).detach();return;
 }
 if(dockTalk&&(op=="act"||op=="look"||op=="arm"||op=="ask"||(op=="watch"&&arg!="off"))){
  bad("End the local conversation first.");return;
 }
 if(op=="bundledPlanner"){done(BundledPlan::installed()?"\"qwen2.5\"":"false");return;}
 if(op=="bundledPlan"){
  if(dockTalk||!LocalPlan::valid(arg)||a[3].size()!=1||a[3][0]<'1'||a[3][0]>'4'){
   bad("Invalid offline navigation request.");return;
  }
  thread([seq=string(id),request=arg,clauses=a[3][0]-'0',gen=int(epoch)](){
   auto result=BundledPlan::classify(request,clauses,gen);
   const bool ok=gen==epoch&&!result.empty();
   reply(web,seq.c_str(),ok?0:1,quote(ok?result:"The bundled planner could not draft that request. Try a shorter command.").c_str());
  }).detach();return;
 }
 if(op=="localPlan"){
  const string preset=a[3],body=LocalPlan::body(arg,preset);
  if(dockTalk||body.empty()){bad("Invalid local navigation request or preset.");return;}
  thread([seq=string(id),preset,body,gen=int(epoch)](){
    auto result=http(true,"",body,gen);
    bool ok=gen==epoch&&result.size()<=16384&&result.find_first_not_of(" \t\r\n")!=string::npos&&result[result.find_first_not_of(" \t\r\n")]=='{';
    reply(web,seq.c_str(),ok?0:1,quote(ok?result:"Local planner unavailable. Check that Ollama is running with "+string(LocalPlan::tag(preset))+" installed, or use the built-in commands.").c_str());
  }).detach();return;
 }
 if(op=="ask"||op=="chat"){
 if(dockTalk){
  if(!listening||(arg!="local"&&arg!="studio")){bad("Choose a local server.");return;}
  speakingTurn=a[5];
 }
 {
 lock_guard<mutex> lock(prefsMutex);
 if(prefs.provider!=arg||a[4].size()>(op=="chat"?32000u:8000000u)){bad("Check your conversation settings.");return;}
 }
 if(!Endpoints::chat(arg)){bad("Choose a provider.");return;}
 if(op=="ask"&&liveTicket&&(watch.version!=liveTicket||watch.provider!=arg||
    !approved(watch)||watch.hwnd!=bound||GetForegroundWindow()!=bound||protectedFocus())){
  bad("Screen help ended. Select the window again.");return;
 }
 if(op=="ask"&&(visionTicket!=ticket||a[5]!=to_string(ticket)||GetTickCount64()>=visionExpiry||!same())){
 bad("This snapshot expired. Ask again.");return;}
 visionTicket=-1;
 string credential=providerKey(arg);
 if(hosted(arg)&&(a[3]!="@windows"||credential.empty())){
 bad("Reconnect the selected provider in Settings.");return;}
 thread([seq=string(id),local=arg=="local",key=credential,provider=arg,gemini=arg=="gemini",body=a[4],gen=int(epoch),stream=op=="chat"?a[5]:string{}](){
 string result=http(local,key,body,gen,false,stream,gemini,provider);
 auto first=result.find_first_not_of(" \t\r\n");
 bool ok=first!=string::npos&&(result[first]=='{'||(!stream.empty()&&(result[first]==':'||result.compare(first,5,"data:")==0)));
 reply(web,seq.c_str(),ok?0:1,quote(result).c_str());
 }).detach();return;
 }
 if(op=="watch"){
 endWatch();
 if(arg=="off"){unmark();done("true");return;}
 if(!focus()||!appWindow(target)||title(target)!=a[3]||a[4]!=to_string((uintptr_t)target)||
    protectedFocus()||title(target).find("SkyGlide settings")!=string::npos){
 bad("Target changed or protected. Select a window again.");return;}
 auto path=executable(target);
 if(path.empty()){bad("Cannot identify this application.");return;}
 if(arg!="live"&&arg!="on"&&arg!="read"){bad("Choose a watch mode.");return;}
 if(arg=="live"){
  lock_guard<mutex> lock(prefsMutex);
  if(prefs.provider!=a[5]||(!hosted(a[5])&&a[5]!="local"&&a[5]!="studio")){bad("Choose a model first.");return;}
 }
 watch={target,processId(target),path,GetTickCount64()+300000,watch.version,arg=="live"?a[5]:""};
 if(arg=="read"){
  if(a[3].empty()||sensitiveApp(target)){endWatch();bad("Choose a readable application.");return;}
  unmark();watch.follow=true;watch.pinnedTitle=a[3];
 }
 if(arg=="live"&&a[6]=="changes"&&!a[3].empty()){
  if(!a[7].empty()&&a[7]!="left"&&a[7]!="right"&&a[7]!="top"){endWatch();bad("Invalid privacy mask.");return;}
  watch.voice=a[8]=="voice"&&listening&&(a[5]=="local"||a[5]=="studio");
  watch.pinnedTitle=a[3];watch.remaining=3;watch.strip=a[7];
 }
 if(!SetTimer(bar,7,1000,nullptr)){endWatch();bad("Watch unavailable.");return;}
 done("true");observe();return;
 }
 if(op=="candidate"){
 if(!valid(target)||sensitiveApp(target)){bad("Select another application first.");return;}
 done("{\"id\":"+quote(to_string((uintptr_t)target))+",\"title\":"+quote(title(target))+"}");return;
 }
 if(op=="destination"){
  auto w=windowForSwitch(arg);
  if(!w||sensitiveApp(w)){bad("Use a unique open window title. Say list windows.");return;}
  done("{\"id\":"+quote(to_string((uintptr_t)w)+":"+to_string(processId(w)))+
       ",\"title\":"+quote(title(w))+"}");return;
 }
 if(op=="lockPC"){
  if(locked||!LockWorkStation()){bad("Windows could not lock this session.");return;}
  done("true");return;
 }
 if(op=="browserTabs"){
  string output;
  if(!bound||!valid(bound)||arg!=to_string(ticket)||boundPid!=processId(bound)||!same()||
     sensitiveApp(bound)||protectedFocus()||!Browser::enumerate(output))bad("Could not verify the browser tab strip.");
  else done(output);
  if(a[3]=="list")Browser::snapshot.clear();
  return;
 }
 if(op=="browserResults"){
  HWND w=GetForegroundWindow();
  if(valid(w)&&!sensitiveApp(w)&&Browser::results(w,arg,a[3])&&GetForegroundWindow()==w){
   done(quote(to_string((uintptr_t)w)+":"+to_string(processId(w))));
  }else done("false");
  return;
 }
 if(op=="ready"){
  if(!bound||!valid(bound)||bound!=GetForegroundWindow()||boundPid!=processId(bound)||
     (arg!=to_string(ticket)&&!(completedTicket>=0&&ticket==completedTicket+1&&arg==to_string(completedTicket)))||sensitiveApp(bound)){bad("Focus changed. I stopped the sequence.");return;}
  done(IsWindowEnabled(bound)&&!IsHungAppWindow(bound)&&settled(bound,ticket)?"true":"false");return;
 }
 if(op=="placed"){
  if(!bound||!valid(bound)||bound!=target||GetForegroundWindow()!=bound||
     boundPid!=processId(bound)||arg!=to_string(ticket)){
   bad("Focus changed. I stopped the sequence.");return;
  }
  done(layoutReached(bound,a[3])?"true":"false");return;
 }
 if(op=="calcDisplay"){
  HWND active=GetForegroundWindow();
  if(!active||active!=target||arg!=to_string((uintptr_t)active)+":"+to_string(processId(active))||
     !appMatches(active,"calculator")||sensitiveApp(active)){bad("Calculator lost focus.");return;}
  done(quote(utf(Calculator::display(ua,active))));return;
 }
 if(op=="launched"){
 HWND active=GetForegroundWindow();
 bool match=valid(active)&&!sensitiveApp(active)&&
    (a[3]=="installed"?installedLaunch.matches(active,arg):a[3]=="switch"?windowForSwitch(arg)==active:
     webApps.count(arg)?atSite(active,webApps.at(arg)):arg=="browser"?browserWindow(active):
     (arg=="downloads"||arg=="documents"||arg=="music"||arg=="videos"||arg=="pictures")?
      appMatches(active,"explorer"):appMatches(active,arg));
 if(match&&active==GetForegroundWindow()){
  target=active;
  done(quote(to_string((uintptr_t)active)+":"+to_string(processId(active))));
 }else done("false");
 return;
 }
 if(op=="folderTitle"){
 // Explorer can take focus before its first folder has loaded.
 wchar_t cls[64]={};
 bool explorer=valid(target)&&target==GetForegroundWindow()&&
    GetClassNameW(target,cls,64)&&!wcscmp(cls,L"CabinetWClass");
 done(explorer?quote(title(target)):"false");return;
 }
 if(op=="microphones"){done(Speech::inputs());return;}
 if(op=="speechSmallAvailable"){done((LocalVoice::installed()&&LocalVoice::smallAvailable())?"true":"false");return;}
 if(op=="speechModelFolder"){done(LocalVoice::showModelFolder()?"true":"false");return;}
 if(op=="speechModelSource"){
  // Only this immutable publisher page; do not accept a URL from the UI.
  done((INT_PTR)ShellExecuteW(bar,L"open",L"https://huggingface.co/ggerganov/whisper.cpp/blob/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin",nullptr,nullptr,SW_SHOWNORMAL)>32?"true":"false");return;
 }
 if(op=="embeddedSpeech"){done(LocalVoice::installed()?"true":"false");return;}
 if(op=="onboarding"){
  if(arg=="done"){
   auto result=RegDeleteKeyValueW(HKEY_CURRENT_USER,reg,L"ShowSetup");
   done(result==ERROR_SUCCESS||result==ERROR_FILE_NOT_FOUND?"true":"false");return;
  }
  DWORD flag=0,n=sizeof flag;
  done(RegGetValueW(HKEY_CURRENT_USER,reg,L"ShowSetup",RRF_RT_REG_DWORD,nullptr,&flag,&n)==ERROR_SUCCESS&&flag?"true":"false");
  return;
 }
 if(op=="init"){done(quote(sensitiveApp(target)?"Protected window":title(target)));return;}
 if(op=="caption"){
  if(arg=="speed"){
   cursorDuration=a[3]=="slow"?400:a[3]=="fast"?100:0;
   done("true");return;
  }
  if(arg=="color"||arg=="background"||arg=="stroke"){
   bool bg=arg=="background";
   auto color=a[3]=="blue"?(bg?0xff104879u:0xff8edaffu):a[3]=="yellow"?0xffffe277u:a[3]=="green"?0xff97ffbbu:a[3]=="black"?0xff070d16u:0xffffffffu;
   if(arg=="stroke"){Ink::strokeColor=color;Ink::restyle();done("true");return;}
   (bg?Ink::paperColor:Ink::letterColor)=color;
   if(bg)Ink::strokeColor=color;
   if(Ink::paperColor==Ink::letterColor)(bg?Ink::letterColor:Ink::paperColor)=color==0xff070d16u?0xffffffffu:0xff070d16u;
   Ink::restyle();
   (bg?Captions::background:Captions::inkColor)=color;
   if(Captions::background==Captions::inkColor)(bg?Captions::inkColor:Captions::background)=color==0xff070d16u?0xffffffffu:0xff070d16u;
   Captions::render(1.f);
   done("true");return;
  }
  if(arg=="clear"){unmark();Captions::clear();done("true");return;}
  if(arg!="write"||!Captions::show(a[3],a[4])){bad("Could not show text on this display.");return;}
  done("true");return;
 }
 if(op=="shortcut"){
  done(bindShortcut(arg)?"true":"false");return;
 }
 if(op=="moveBar"){
  bool moved=!sheet&&moveBar(arg=="back");if(moved)rememberComposer();done(moved?"true":"false");return;
 }
 if(op=="size"){
  inlineBar=a[6]=="inline";
  BOOL effects=TRUE;
  reduced=a[7]=="still"||(SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION,0,&effects,0)&&!effects);
  sheet=a[4]=="sheet";
  userSize=sheet?(a[5]=="setup"?&setupSize:&settingsSize):nullptr;
  const bool collapsed=!sheet&&inlineBar&&arg=="52"&&a[3]=="52";
  panelWidth=collapsed?52:userSize&&userSize->width?userSize->width:clamp(atoi(a[3].c_str()),280,740);
  resizeBar(userSize&&userSize->height?userSize->height:clamp(atoi(arg.c_str()),52,740));
 }
 if(op=="micSettings"){done((INT_PTR)ShellExecuteW(bar,L"open",L"ms-settings:privacy-microphone",nullptr,nullptr,SW_SHOW)>32?"true":"false");return;}
 if(op=="timer"){MessageBeep(MB_ICONINFORMATION);done("true");return;}
 if(op=="speechProfiles"){done(speechProfiles());return;}
 if(op=="recordingInputs"){
  auto list=Speech::inputs();
  done(list=="[]"?recordingInputs():list);return;
 }
 if(op=="recordingOutputs"){done(Speech::inputs(eRender));return;}
 if(op=="inputs"){done((INT_PTR)ShellExecuteW(bar,L"open",L"ms-settings:sound",nullptr,nullptr,SW_SHOW)>32?"true":"false");return;}
 if(op=="hide"){BundledPlan::disconnect();event("link","closed");Captions::clear();++micEpoch;listening=false;halt();ShowWindow(bar,SW_HIDE);done("true");return;}
 if(op=="drag"||(op=="resize"&&sheet)){
  sizing=op=="resize";GetCursorPos(&dragStart);GetWindowRect(bar,&dragRect);
  SetTimer(bar,11,15,nullptr);
 }
 if(op=="quit"){GeminiPreview::stop();PostMessage(bar,WM_CLOSE,0,0);}
 if(op=="mic"){int id=++micEpoch;checkEpoch=arg=="test"?id:-1;listening=arg=="on"||id==checkEpoch;if(!listening)meter={};if(listening){
  if(a[3]=="hold"&&!holdingVoice){listening=false;bad("Hold Ctrl + F8 until you finish speaking.");return;}
  thread(mic,id,id==checkEpoch,a[4],arg=="on"&&a[5]=="continuous",a[3],a[6],a[7]=="commands").detach();
 }}
 if(op=="phrase"){
  if(!voice||!listening||!dockTalk||arg.empty()||arg.size()>12000||speakingTurn.empty()||
     speakingTurn!=a[3]||FAILED(voice->Speak(wide(arg).c_str(),SPF_ASYNC|SPF_IS_NOT_XML,nullptr))){
   bad("This conversation is no longer active.");return;
  }
  done("true");return;
 }
 if(op=="replaySample"){
  const int generation=++Playback::generation;
  if(arg.empty()){done("true");return;}
  thread([seq=string(id),arg,pcm=a[3],generation](){
   bool ok=Playback::replay(arg,pcm,generation);
   reply(web,seq.c_str(),0,ok?"true":"false");
  }).detach();return;
 }
 if(op=="say"&&!arg.empty()&&!Playback::route(a[3])){bad("Speech output unavailable. Select a connected output in Settings.");return;}
 if(op=="say"&&arg.empty())PlaySoundW(nullptr,nullptr,0);
 if(op=="say"){
  speakingGemini=false;
  Speech::renderSession=-1;
  if(listening&&voice&&!arg.empty()&&a[4]=="duplex"){
   lock_guard<mutex> guard(Speech::renderLock);
   Speech::renderOutput=a[3];Speech::renderSession=micEpoch.load();
  }
  if(!voice||FAILED(voice->Speak(wide(arg).c_str(),SPF_ASYNC|SPF_PURGEBEFORESPEAK|SPF_IS_NOT_XML,nullptr))){
   Speech::renderSession=-1;
   if(!arg.empty()){bad("Speech output failed. Check your speakers.");return;}
  }else speakingGemini=!arg.empty()&&a[4]=="gemini";
 }
 if(op=="appNames"){done(appNames());return;}
 if(op=="taskGuard"){
  if(!guardTask(arg=="begin")){bad("Manual input monitoring unavailable.");return;}
  if(arg=="begin"){takenOver=false;guardId=a[3];}
  done("true");return;
 }
 if(op=="arm"&&takenOver){bad("You took over. Task cancelled.");return;}
 if(op=="arm"){LASTINPUTINFO info{sizeof info};armed=GetLastInputInfo(&info);armedAt=info.dwTime;}
 if(op=="stop"){Browser::snapshot.clear();if(arg=="all")endWatch();armed=false;halt();}
 if(op=="preview"){
  // A partial transcript never binds a window, captures an image or arms input.
  if(speechPreview)unmark();
  RECT frame{};
  if(arg!="off"&&listening&&!dockBusy&&!guarding&&!armed&&!Ink::active()&&!IsWindowVisible(marker)&&!IsWindowVisible(grid)&&
     !IsWindowVisible(marker)&&!IsWindowVisible(grid)&&target==GetForegroundWindow()&&
     region(target,frame)&&!sensitiveApp(target)&&!protectedFocus()){
   POINT p{};
   bool named=arg=="named",found=false;
   if(named){
    found=approved(watch)&&watch.hwnd==target&&hints.find(wide(a[3]),frame,p);
   }else{
    int x=atoi(arg.c_str()),y=atoi(a[3].c_str());
    found=x>=0&&x<1000&&y>=0&&y<1000;
    if(found)p={frame.left+(frame.right-frame.left)*x/1000,frame.top+(frame.bottom-frame.top)*y/1000};
   }
   if(found&&(a[4]=="circle"||a[4]=="arrow"||a[4]=="highlight")&&
      GetAncestor(WindowFromPoint(p),GA_ROOT)==target){
    namedPreview=named;speechPreview=true;
    mark(p,a[4],"Preview",120);SetTimer(bar,2,1600,nullptr);
   }
  }
  done(speechPreview?"true":"false");return;
 }
 if(op=="planMove"){
  if(dockTalk||!Background::prepare(arg,a[3])){bad("Choose one restored background window by title. Check its size and try again.");return;}
  done("{\"id\":"+to_string(ticket)+",\"title\":"+quote(Background::pending.caption)+"}");return;
 }
 if(op=="moveWindow"||op=="verifyMove"){
  auto state=dockTalk?string("changed"):Background::advance(arg,op=="moveWindow");
  armed=false;
  if(state!="waiting")Background::pending={};
  done(quote(state));return;
 }
 if(op=="windows"){done(windowList());return;}
 if(op=="emptyNote"){
  armed=false;
  if(arg!=to_string(ticket)||!same()||boundPid!=processId(bound)||!Notepad::officialApp(bound)){
   done("0");return;
  }
  int draft=Notepad::review(a[3]);
  if(draft&&Notepad::draft->chars==0){done(to_string(draft));return;}
  Notepad::clear();
  if(draft){bad("This document already contains text. Select a blank Notepad tab first.");return;}
  done("0");return;
 }
 if(op=="writeEmptyNote"){
  if(!Notepad::draft||Notepad::draft->chars||!Notepad::write(arg)){
   armed=false;Notepad::clear();bad("Check Notepad before retrying. The editor or document changed.");return;
  }
  done(quote("verifiedField"));return;
 }
 if(op=="notepadReview"||op=="notepadWrite"){
  if(!listening||dockTalk||watch.hwnd){
   Notepad::clear();armed=false;bad("Keep the microphone on and end conversation or screen help first.");return;
  }
  if(op=="notepadReview"){
   armed=false;
   const int draft=Notepad::review(arg);
   if(!draft){bad("Use a supported Notepad document with no selection. Find boxes and unsupported editor versions can't receive text.");return;}
   done("{\"id\":"+to_string(draft)+"}");return;
  }
  if(!Notepad::write(arg)){bad("Could not confirm insertion. Check Notepad before trying again.");return;}
  done("true");return;
 }
 if(op=="look"){
 Browser::snapshot.clear();
 if(watch.follow){bad("Stop reading before requesting a desktop action.");return;}
 Notepad::clear();unmark();ticket++;liveTicket=0;
 if(arg=="live"||arg=="changes"){
  if(arg=="changes"){
   if(!watch.remaining||a[3]!=watch.strip||GetForegroundWindow()!=watch.hwnd||GetTickCount64()<watch.nextScan||(listening&&!watch.voice)){
    bad("Automatic explanation paused.");return;
   }
   watch.remaining--;watch.nextScan=GetTickCount64()+15000;
  }
  if(watch.provider.empty()||!approved(watch)||watch.provider!=a[4]){
   bad("Screen help expired. Select a window in Tools.");return;
  }
  liveTicket=watch.version;arg="image";
 }
 // Resolve the actual foreground app even if a request beats the polling timer.
 HWND foreground=GetForegroundWindow();
 // Reject a changed foreground before enumerating another window's labels.
 if(arg=="labels"&&a[3]=="watchLabel"&&!a[4].empty()&&
    (!bound||foreground!=bound||!same()||boundPid!=processId(bound)||a[4]!=to_string((uintptr_t)bound)+":"+to_string(boundPid))){
  bad("Window changed. Watch stopped.");return;
 }
 const bool reading=arg=="ocr";
 if(reading)arg="image";
 const bool actionTurn=!reading&&(a[3]=="geminiAct"||a[3]=="geminiTask")&&arg=="image";
 const bool preview=actionTurn||(!reading&&a[3]=="gemini"&&(arg=="image"||arg=="basic"));
 const bool watching=!reading&&arg=="image"&&(a[3]=="local"||preview);
 // The user may click the consent button on our own bar. Only return
 // focus to the original bound window, never an unrelated foreground app.
 if(watching&&!a[4].empty()&&foreground==bar&&bound&&bound==target&&same()&&focus())
  foreground=GetForegroundWindow();
 if(watching&&!a[4].empty()&&(!bound||bound!=foreground||boundPid!=processId(bound)||
    a[4]!=to_string((uintptr_t)bound)+":"+to_string(boundPid))){
  bad("Window changed. Live preview ended.");return;
 }
 if(arg=="named"){
  const string name=a[3];
  if(name!="calculator"&&name!="paint"&&name!="notepad"&&name!="settings"&&name!="spotify"){
   bad("Choose the window first.");return;
  }
  LASTINPUTINFO before{sizeof before},after{sizeof after};
  HWND match=nullptr;
  if(!GetLastInputInfo(&before)){bad("Could not verify input.");return;}
  for(HWND w:windows())if(appMatches(w,name)&&!GetWindow(w,GW_OWNER)){
   if(match){bad("Several windows match. Select one and say Close this window.");return;}
   match=w;
  }
  if(!match||!IsWindowEnabled(match)||!appMatches(match,name)){
   bad("Could not find one open window for this app.");return;
  }
  if(!GetLastInputInfo(&after)||before.dwTime!=after.dwTime||foreground!=GetForegroundWindow()){
   bad("User input detected. Close cancelled.");return;
  }
  if(IsIconic(match))ShowWindowAsync(match,SW_RESTORE);
  if(GetForegroundWindow()!=match)SetForegroundWindow(match);
  if(GetForegroundWindow()!=match||!appMatches(match,name)){bad("Could not activate that app. Nothing closed.");return;}
  target=match;arg="basic";
 }else if(foreground!=bar&&valid(foreground))target=foreground;
 if(!focus()||!region(target,area)){bad("Focus the app you want to work in, then try again.");return;}
 if(sensitiveApp(target)){bad("This app is protected or could not be identified.");return;}
 bound=target;boundPid=processId(bound);boundTitle=title(bound);
 if(boundTitle.find("SkyGlide settings")!=string::npos||boundTitle.find("GlideCue settings")!=string::npos){bad("Switch away from SkyGlide settings first.");return;}
 if(arg!="layout"&&protectedFocus()){bad("Focus a non-password control in the target app.");return;}
 if(arg=="basic"&&a[3]=="geminiDesktop"){
  if(watch.hwnd||liveTicket||!same()||GetForegroundWindow()!=bound){bad("Select a public window first.");return;}
  string first;
  auto frame=DesktopFrames::read("preview","",&first);
  if(frame.empty()||!same()||GetForegroundWindow()!=bound){
   DesktopFrames::clear();bad("Desktop changed or unavailable.");return;
  }
  armed=false;visionTicket=-1;releaseField();pixels.clear();
  GeminiPreview::prepare(first,true);
  done(frame);return;
 }
 const bool guideLabels=arg=="labels"&&(a[3]=="watchLabel"||a[3]=="guideRepeat");
 Browser::View pageView;
 if(((arg=="labels"&&a[3]=="planner")||arg=="fields")&&browserWindow(bound)&&(!pageView.read(bound)||!pageView.document)){
  bad("No unique browser document. Close split view or focus the page and try again.");return;
 }
 string names=arg=="basic"||arg=="layout"||arg=="image"?"[]":controls(bound,arg=="buttons",arg=="fields",guideLabels,pageView.document.get());
 if(arg=="fields"&&names=="null"){bad("Too many controls to identify a unique field. Narrow the view and retry.");return;}
 if(pageView.document&&(!same()||GetForegroundWindow()!=bound||protectedFocus())){
  bad("The browser changed while reading. Ask again.");return;
 }
 if(guideLabels&&(names=="null"||!same()||GetForegroundWindow()!=bound||protectedFocus())){
  bad("Cannot verify this view. Try a smaller, stable window.");return;
 }
 string image;
 if(arg=="image"){
 // Hide both the owned Win32 pill and the composer for our own snapshots.
 bool visible=IsWindowVisible(dock);
 if(!watching){
  if(visible)ShowWindow(dock,SW_HIDE);
  ShowWindow(bar,SW_HIDE);DwmFlush();
 }
 vector<RECT> masks;
 if(masksFor(bound,area,masks)&&same()&&GetForegroundWindow()==bound&&!protectedFocus()){
  auto before=masks;
  if(watching){
   // Keep Stop usable. Mask our own windows to prevent recursive previews.
   for(HWND panel:{bar,dock}){
    RECT box{};
    if(panel&&IsWindowVisible(panel)&&GetWindowRect(panel,&box))masks.push_back(box);
   }
  }
  if(a[3]=="top")masks.push_back({area.left,area.top,area.right,area.top+(area.bottom-area.top)/4});
  if(a[3]=="left")masks.push_back({area.left,area.top,area.left+(area.right-area.left)/3,area.bottom});
  if(a[3]=="right")masks.push_back({area.right-(area.right-area.left)/3,area.top,area.right,area.bottom});
  image=capture(area,masks,nullptr,preview?1280:1440);
  // Drop the frame if a popup appeared, a password moved or focus changed.
  vector<RECT> after;
  if(!masksFor(bound,area,after)||protectedFocus()||before.size()!=after.size()||
     !equal(before.begin(),before.end(),after.begin(),[](const RECT& x,const RECT& y){return EqualRect(&x,&y);})||
     (liveTicket&&!approved(watch)))image.clear();
 }
 if(!watching){
  ShowWindow(bar,SW_SHOWNOACTIVATE);
  if(visible)placeDock();
 }
 if(image.empty()){bad("Could not capture this window.");return;}
 }
 if(!same()||GetForegroundWindow()!=bound||locked){bad("Window changed. Try again.");return;}
 if(reading){
  visionTicket=-1;
  thread([seq=string(id),bytes=std::move(image),hwnd=bound,pid=boundPid,gen=int(epoch)](){
   static mutex exclusive;
   unique_lock<mutex> lock(exclusive,try_to_lock);
   wchar_t text[4096]{};
   int n=-1;
   if(lock.owns_lock()&&gen==epoch){
    auto dll=LoadLibraryExW(LocalVoice::path(L"SkyVoice.dll").c_str(),nullptr,
         LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR|LOAD_LIBRARY_SEARCH_SYSTEM32);
    if(dll){
     using Read=int(*)(const wchar_t*,wchar_t*,int);
     auto read=reinterpret_cast<Read>(GetProcAddress(dll,"sky_read"));
     if(read)n=read(wide(bytes).c_str(),text,4096);
     FreeLibrary(dll);
    }
   }
   bool current=gen==epoch&&GetForegroundWindow()==hwnd&&processId(hwnd)==pid;
   string result=!current?"Window changed. Reading cancelled.":n<0?"Windows OCR unavailable. Check installed language support.":n==0?"No readable text found.":utf(text);
   reply(web,seq.c_str(),current&&n>0?0:1,quote(result).c_str());
  }).detach();
  return;
 }
 if(preview){
  armed=false;visionTicket=-1;releaseField();pixels.clear();
  GeminiPreview::prepare(image,false,actionTurn);
  GeminiPreview::task=actionTurn&&a[3]=="geminiTask";
 }
 if(watching||preview)visionTicket=-1;
 else if(arg=="image"){visionTicket=ticket;visionExpiry=GetTickCount64()+30000;}
 POINT cursor{};
 string pointer="null";
 if((arg=="basic"||arg=="labels")&&GetCursorPos(&cursor)&&PtInRect(&area,cursor)&&hit(cursor))
  pointer="{\"x\":"+to_string((cursor.x-area.left)*1000/(area.right-area.left))+
          ",\"y\":"+to_string((cursor.y-area.top)*1000/(area.bottom-area.top))+"}";
 done(string("{\"browser\":")+(browserWindow(bound)?"true":"false")+",\"pid\":"+to_string(boundPid)+",\"pointer\":"+pointer+",\"windowId\":"+quote(to_string((uintptr_t)bound))+",\"id\":"+to_string(ticket)+",\"title\":"+quote(boundTitle)+",\"labels\":"+names+",\"image\":"+quote(image)+"}");return;
 }
 if(op=="desktopFrames"){
  auto result=DesktopFrames::read(arg,a[3]);
  if(result.empty()){DesktopFrames::clear();bad("Desktop changed or unavailable. Sharing stopped.");}
  else done(result);
  return;
 }
 if(op=="sketch"){
  auto request=a[3];
  if(request.empty()||request.size()>4000||arg!=to_string(ticket)||!Ink::stillValid()||
     protectedFocus()||sensitiveApp(bound)||watch.hwnd||liveTicket){
   bad("Choose an unlocked public window for drawing.");return;
  }
  armed=false;visionTicket=-1;releaseField();pixels.clear();unmark();
  struct Preview{string seq,result;int generation,view;};
  thread([seq=string(id),request,gen=int(epoch),view=int(++ticket)](){
   auto exe=LocalVoice::path(L"SkyNotes.exe");
   auto output=BundledPlan::exchangeWithWorker(exe,L"\""+exe+L"\" --sketch",request,gen,270000,12000);
   dispatch(web,[](View,void* data){
    unique_ptr<Preview> p(static_cast<Preview*>(data));
    bool valid=p->generation==epoch&&ticket==p->view&&Ink::stillValid()&&!protectedFocus()&&
               !sensitiveApp(bound)&&!watch.hwnd&&!liveTicket;
    if(valid&&Freehand::preview(p->result))reply(web,p->seq.c_str(),0,"true");
    else reply(web,p->seq.c_str(),1,quote(valid?"Could not verify the sketch.":"Window changed.").c_str());
   },new Preview{seq,std::move(output),gen,view});
  }).detach();return;
 }
 if(op=="freehand"){
  if(arg!=to_string(ticket)||!Ink::stillValid()||protectedFocus()||sensitiveApp(bound)||watch.hwnd||liveTicket){
   bad("Choose an unlocked public window for drawing.");return;
  }
  armed=false;visionTicket=-1;releaseField();pixels.clear();ticket++;unmark();
  if(!Freehand::create(area)){bad("Choose a smaller drawing surface.");return;}
  done("true");return;
 }
 if(op=="ink"||op=="notes"){
 // Consume this view. A drawing can never leave an actionable input ticket.
 if(arg!=to_string(ticket)||!focus()||!Ink::stillValid()||protectedFocus()){
  bad("Choose an unlocked, visible window for drawing.");return;
 }
 armed=false;visionTicket=-1;releaseField();pixels.clear();ticket++;
 if(op=="ink"&&cursorDuration)a[3]=to_string(cursorDuration);
 if(!(op=="notes"?Ink::startNotes(a):Ink::start(a))){bad("Move the panel away or choose a visible spot in a larger window.");return;}
 done("true");return;
 }
 if(op=="mark"||op=="act"){
 string kind=a[3],value=a[4];int x=atoi(a[5].c_str()),y=atoi(a[6].c_str());
 if(op=="act"){
 if(watch.follow||!watch.provider.empty()||liveTicket){bad("Screen help is read-only.");return;}
 LASTINPUTINFO info{sizeof info};
 if(!armed||!GetLastInputInfo(&info)||info.dwTime!=armedAt){armed=false;bad("User input detected. Action cancelled.");return;}
 armed=false;
 }
 if(op=="act"&&kind=="calcKey"){
  HWND active=GetForegroundWindow();
  auto current=[&](){
   LASTINPUTINFO info{sizeof info};
   return active&&active==target&&GetForegroundWindow()==active&&!locked&&
     arg==to_string((uintptr_t)active)+":"+to_string(processId(active))&&
     appMatches(active,"calculator")&&!sensitiveApp(active)&&GetLastInputInfo(&info)&&info.dwTime==armedAt;
  };
  if(value.size()!=1||!current()||!Calculator::press(ua,active,value.front(),current))
   bad("Use Standard mode in Windows Calculator.");
  else done("true");
  return;
 }
 if(op=="act"&&kind=="play"){
  if(!Player::launch(a[5],value))bad("Could not open the player. Check WebView2.");
  else done("true");
  return;
 }
 if(op=="act"&&kind=="site"){
  if(!searchWeb(value,false,a[5]))bad("Could not open this site search.");
  else done("true");
  return;
 }
 if(op=="act"&&kind=="folder"){
  // One literal leaf under a known folder. Never invoke a shell or replace anything.
  if((a[5]!="documents"&&a[5]!="downloads")||value.empty()||value.size()>64||value.back()==' '||
     value.find_first_not_of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 _-")!=string::npos){
   bad("Choose a simple folder name in Documents or Downloads.");return;
  }
  PWSTR base=nullptr;
  if(FAILED(SHGetKnownFolderPath(a[5]=="documents"?FOLDERID_Documents:FOLDERID_Downloads,0,nullptr,&base))){
   bad("Folder unavailable.");return;
  }
  wstring path=wstring(base)+L"\\"+wide(value);CoTaskMemFree(base);
  LASTINPUTINFO info{sizeof info};if(!GetLastInputInfo(&info)||info.dwTime!=armedAt){bad("Input changed. Folder cancelled.");return;}
  if(!CreateDirectoryW(path.c_str(),nullptr)){bad("Could not create that folder. Check its name and whether it already exists.");return;}
  done("true");return;
 }
 if(op=="act"&&kind=="switch"){
  HWND destination=windowForSwitch(value);
  if(!destination){bad("Use a unique open window title. Say list windows.");return;}
  DWORD pid=processId(destination);
  if(sensitiveApp(destination)||a[8]!=to_string((uintptr_t)destination)+":"+to_string(pid)||a[9]!=title(destination)){
   bad("The focused control changed. Ask again.");return;
  }
  LASTINPUTINFO latest{sizeof latest};
  if(!pid||!GetLastInputInfo(&latest)||latest.dwTime!=armedAt){
   bad("User input detected. Switch cancelled.");return;
  }
  if(IsIconic(destination))ShowWindowAsync(destination,SW_RESTORE);
  SetForegroundWindow(destination);
  if(valid(destination)&&GetForegroundWindow()==destination){done("true");return;}
  // A cold app may complete activation asynchronously. Only observe here.
  // Keep the UI thread free for interruption. Never repeat the activation.
  thread([seq=string(id),destination,pid,gen=int(epoch)](){
   const auto deadline=GetTickCount64()+1500;
   for(DWORD delay=1;gen==epoch&&GetTickCount64()<deadline;delay=min(32ul,delay*2)){
    if(processId(destination)!=pid)break;
    if(GetForegroundWindow()==destination&&valid(destination)){
     reply(web,seq.c_str(),0,"true");return;
    }
    Sleep(delay);
   }
   reply(web,seq.c_str(),1,"\"Windows could not confirm the switch. Check the active app.\"");
  }).detach();return;
 }
 if(op=="act"&&(kind=="media"||kind=="search"||(kind=="window"&&(value=="show desktop"||value=="restore windows"||value=="task view")))){
 bool ok=kind=="media"?media(value):kind=="search"?searchWeb(value,a[7]=="chrome"):globalMove(value);
 if(ok)done("true");else bad("Windows could not complete that request.");return;
 }
 // Show the glider during app launches without moving the user's pointer.
 if(op=="act"&&(kind=="installed"||kind=="open"||kind=="window"||kind=="media"||kind=="search")){
  RECT panel{};GetWindowRect(bar,&panel);
  mark(POINT{panel.left+31,panel.bottom+30},"","",180);
 }
 if(kind=="installed"&&op=="act"){
  if(!installedApp(value))bad("Windows could not start that app. Check that it is installed and enabled.");
  else done("true");
  return;
 }
 if(kind=="open"&&op=="act"){
 if(value=="vs code"&&!a[10].empty()){
 auto path=wide(a[10]);
 auto attr=GetFileAttributesW(path.c_str());
 if(path.size()<4||path.size()>240||!iswalpha(path[0])||path.substr(1,2)!=L":\\"||
    path.find_first_of(L"\"\r\n")!=wstring::npos||path.back()==L'\\'||attr==INVALID_FILE_ATTRIBUTES||
    !(attr&FILE_ATTRIBUTE_DIRECTORY)||!openTool(value,L"\""+path+L"\"")){
 bad("Check the project folder and VS Code installation.");return;}
 done("true");return;
 }
 if(!::launch(value)&&!installedApp(value=="chrome"?"Google Chrome":value=="vs code"?"Visual Studio Code":value)){bad("Windows could not launch this shortcut. Check the installation or default browser.");return;}done("true");return;}
 if(atoi(arg.c_str())!=ticket||sensitiveApp(bound)||boundPid!=processId(bound)||!same()||!focus()||(kind!="window"&&protectedFocus())){
 bad("Focus changed or the field is protected. Ask again.");return;}
 if(op=="act"&&(kind=="browserTab"||kind=="browse"||kind=="pageFind")){
  bool ok=kind=="browserTab"?Browser::selectTab(x,value):
          kind=="browse"?Browser::search(a[5],value):Browser::findText(value);
  if(!ok)bad("Could not verify the browser action. Check the current tab.");
  else{completedTicket=ticket++;done("true");}
  return;
 }
 if(kind=="nyx"&&op=="act"){
  if(!guarding||listening||takenOver||!appWindow(bound)||value.size()>2048||
     value.find_first_of("\r\n")!=string::npos||value.find('\0')!=string::npos||
     (a[5]!="voice"&&a[5]!="text")||(a[5]=="text"&&value.empty())){
   bad("Choose a non-private application and stop the local microphone first.");return;
  }
  auto path=executable(bound);
  auto base=path.substr(path.find_last_of(L"\\/")+1);
  for(auto name:{L"cmd.exe",L"powershell.exe",L"pwsh.exe",L"wsl.exe",L"WindowsTerminal.exe",L"bash.exe",L"conhost.exe",L"regedit.exe",L"mmc.exe"}){
   if(!_wcsicmp(base.c_str(),name)){bad("Choose a non-administrative application.");return;}
  }
  auto folder=NyxBridge::directory();
  if(folder.empty()){bad("Nyx is not installed in the default Windows location.");return;}
  auto display=NyxBridge::display(bound);
  if(display.empty()){bad("Could not verify the active display.");return;}
  ++ticket;
  thread([seq=string(id),folder,display,value,window=bound,pid=boundPid,gen=int(epoch),voiceMode=a[5]=="voice",record=a[6]=="record"](){
   string output=NyxBridge::run(folder,display,window,pid,gen,value,voiceMode,record);
   const bool ok=gen==epoch&&!output.empty();
   reply(web,seq.c_str(),ok?0:1,quote(ok?output:"Nyx stopped or returned no result. Check the selected window, Nyx version and provider setup.").c_str());
  }).detach();
  return;
 }
 if(kind=="paintDrag"){
  int u=atoi(a[7].c_str()),v=atoi(a[8].c_str());
  POINT start=xy(x,y),end=xy(u,v);
  unmark();DwmFlush();
  if(x<0||x>999||y<0||y>999||u<0||u>999||v<0||v>999||
     (start.x==end.x&&start.y==end.y)||!paintSurface(start,end)){
   stroke={};bad("Choose two visible cells on the same Paint canvas.");return;
  }
  if(op=="mark"){
   stroke={ticket,start,end,sample(start),sample(end)};
   if(!reduced)mark(start,"","",200);
   done("true");return;
  }
  PaintStroke proposed=std::move(stroke);stroke={};
  if(proposed.view!=ticket||proposed.start.x!=start.x||proposed.start.y!=start.y||
     proposed.end.x!=end.x||proposed.end.y!=end.y||
     proposed.from.empty()||proposed.to.empty()||sample(start)!=proposed.from||sample(end)!=proposed.to||
     protectedFocus()||!guarding||takenOver||!sendStroke(start,end)){
   bad("Drag stopped. Check the canvas before trying again.");return;
  }
  ++ticket;taskMotion.start(end.x,end.y);
  if(!reduced)mark(end,"","",0,true);
  done("true");return;
 }
 if(kind=="key"&&(value=="new tab"||value=="close tab"||value=="reopen tab"||value=="address bar")&&!browserWindow(bound)){
  bad("Select a supported browser window first, then try the tab command again.");return;
 }
 if(kind=="close"){
  if(op!="act"||GetForegroundWindow()!=bound||!appWindow(bound)||!same()||protectedFocus()||
     !PostMessageW(bound,WM_CLOSE,0,0)){bad("Focus changed or the field is protected. Ask again.");return;}
  ++ticket;done("true");return;
 }
 if(kind=="window"){if(op=="mark"||applyLayout(bound,value))done("true");else bad("This window cannot be arranged.");return;}
 if((kind=="grid"||kind=="buttons")&&op=="mark"){showGrid(kind=="buttons");done("true");return;}
 POINT p=xy(x,y);
 bool at=kind=="click"||kind=="double"||kind=="scroll"||kind=="point";
 // Keyboard actions use UI Automation identity. Only pixel comparisons
 // need to wait for a previously visible overlay to leave the compositor.
 bool covered=IsWindowVisible(marker)||IsWindowVisible(grid);
 unmark();
 if(at&&covered)DwmFlush();
 if(at&&op=="mark"&&x>=0&&x<1000&&y>=0&&y<1000){
 RECT panel{};GetWindowRect(bar,&panel);
 if(PtInRect(&panel,p)){
 MONITORINFO mi{sizeof mi};
 if(GetMonitorInfo(MonitorFromWindow(bar,MONITOR_DEFAULTTONEAREST),&mi)){
 int dest=p.y>(mi.rcWork.top+mi.rcWork.bottom)/2?mi.rcWork.top+8:mi.rcWork.bottom-(panel.bottom-panel.top)-8;
 SetWindowPos(bar,HWND_TOPMOST,panel.left,dest,0,0,SWP_NOSIZE|SWP_NOACTIVATE);
 DwmFlush();
 }
 }
 }
 if(at&&(x<0||x>=1000||y<0||y>=1000||!hit(p))){bad("That spot is covered. Move the panel or window and try again.");return;}
 bool invoke=kind=="click"&&a[7]=="invoke";
 AccessibleAction pattern;
 Com<IUIAutomationValuePattern> field;
 Com<IUIAutomationElement> writtenField;
 bool form=kind=="type"&&a[10]=="form";
 if(op=="mark"){
 releaseField();
 if(invoke&&!buttonPattern(p,value,true,pattern,a[10])){
  bad("That control is not available for activation. Try another visible button or link.");return;
 }
 if(at){
  if(kind=="point")pixels.clear();
  else pixels=sample(p);
  // An immediate scroll has no review interval. Avoid drawing an overlay
  // only to wait for it to disappear before checking the target again.
  if(kind!="scroll"||a[11]!="instant")mark(p,a[8],value,atoi(a[9].c_str()));
 }
 else if(FAILED(ua->GetFocusedElement(&proposedField))||!proposedField){bad("Focus an editable control first.");return;}
 if(form&&emptyField(proposedField,field,a[11])){done(quote("draft"));return;}
 done("true");return;
 }
 if(!at){
 Com<IUIAutomationElement> now;BOOL equal=FALSE;
 if(!proposedField||FAILED(ua->GetFocusedElement(&now.p))||!now.p||
 FAILED(ua->CompareElements(proposedField,now.p,&equal))||!equal){
 releaseField();bad("The focused control changed. Ask again.");return;}
 if(form&&!emptyField(now.p,field,a[11])){releaseField();bad("The field changed. Check it and ask again.");return;}
 if(form){writtenField.p=now.p;now.p=nullptr;}
 releaseField();
 }
 if(at&&kind!="scroll"){
 Com<IUIAutomationElement> el;BOOL pw=TRUE;
 if(!ua||FAILED(ua->ElementFromPoint(p,&el.p))||!el.p||FAILED(el->get_CurrentIsPassword(&pw))||pw){
 bad("This target is protected or could not be verified.");return;}
 }
 if(at&&(pixels.empty()||sample(p)!=pixels)){bad("The target changed. Please ask again.");return;}
 if(GetAsyncKeyState(VK_CONTROL)<0||GetAsyncKeyState(VK_MENU)<0||GetAsyncKeyState(VK_SHIFT)<0||GetAsyncKeyState(VK_LWIN)<0||GetAsyncKeyState(VK_RWIN)<0){bad("Release modifier keys first.");return;}
 if(invoke&&(!buttonPattern(p,value,false,pattern,a[10])||!same()||!hit(p)||protectedFocus())){
  forgetInvoke();bad("The reviewed button changed. Ask again.");return;
 }
 if(!invoke&&invokeTarget){forgetInvoke();bad("The requested operation changed.");return;}
 LASTINPUTINFO finalInput{sizeof finalInput};
 if(!GetLastInputInfo(&finalInput)||finalInput.dwTime!=armedAt||GetForegroundWindow()!=bound){
 bad("Input or focus changed. Nothing sent.");return;}
 bool ok=false;
 if(invoke&&pattern.pointer)forgetInvoke();
 if(invoke&&!pattern.pointer){
  forgetInvoke();ticket++;
  if(FAILED(pattern.run())){bad("Windows could not confirm activation. Check the app before trying again.");return;}
  completedTicket=ticket-1; // Observation only. Never re-arm a consumed action.
  if(!reduced&&bound==GetForegroundWindow()&&same())mark(p,"","",0,true);
  done("true");return;
 }
 if(form){
  auto words=wide(value);
  BSTR text=SysAllocStringLen(words.data(),UINT(words.size()));
  ok=text&&SUCCEEDED(field->SetValue(text));SysFreeString(text);
  // Read back through the same provider. Only a status leaves this process.
  ++ticket;completedTicket=ticket-1;
  const bool verified=ok&&verifyFieldValue(writtenField.p,field.p,words);
  if(!verified){bad("Could not verify the draft. Check the field before trying again.");return;}
  done(quote("verifiedField"));return;
 }else if(kind=="type")ok=sendText(wide(value));
 else if(kind=="key")ok=keyInput(value);
 else if(at&&kind!="point"&&SetCursorPos(p.x,p.y)&&hit(p)){
 INPUT in[4]{};for(auto& e:in)e.type=INPUT_MOUSE;
 int count=kind=="double"?4:2;
 if(kind=="scroll"){in[0].mi.dwFlags=MOUSEEVENTF_WHEEL;in[0].mi.mouseData=value=="up"?360:-360;count=1;}
 else for(int i=0;i<count;i++)in[i].mi.dwFlags=i%2?MOUSEEVENTF_LEFTUP:MOUSEEVENTF_LEFTDOWN;
 ok=SendInput(count,in,sizeof(INPUT))==count;taskMotion.start(p.x,p.y);
 if(ok&&!reduced)mark(p,"","",0,true);
 }
 if(ok&&!at&&!reduced&&bound==GetForegroundWindow()){
  POINT cue{};
  if(!GetCursorPos(&cue)||!PtInRect(&area,cue))cue={area.left+64,area.top+64};
  mark(cue,"","",0,true);
 }
 ticket++;if(!ok){bad("Windows could not deliver that input.");return;}
 completedTicket=ticket-1;
 }
 done("true");
}
LRESULT CALLBACK windowProc(HWND h,UINT msg,WPARAM w,LPARAM l){
 if(msg==WM_INPUT&&guarding){
  RAWINPUT input{};UINT size=sizeof(input);
  auto read=GetRawInputData((HRAWINPUT)l,RID_INPUT,&input,&size,sizeof(RAWINPUTHEADER));
  // A real key press, button press or wheel always wins. A mouse
  // packet alone is not a gesture. Check displacement in screen space.
  bool failed=read==UINT(-1)||read<sizeof(RAWINPUTHEADER);
  bool manual=false;
  if(!failed&&input.header.dwType==RIM_TYPEKEYBOARD)
   manual=!(input.data.keyboard.Flags&RI_KEY_BREAK)&&input.data.keyboard.VKey!=255;
  if(!failed&&input.header.dwType==RIM_TYPEMOUSE){
   const auto& mouse=input.data.mouse;
   manual=(mouse.usButtonFlags&(RI_MOUSE_LEFT_BUTTON_DOWN|RI_MOUSE_RIGHT_BUTTON_DOWN|
     RI_MOUSE_MIDDLE_BUTTON_DOWN|RI_MOUSE_BUTTON_4_DOWN|RI_MOUSE_BUTTON_5_DOWN|
     RI_MOUSE_WHEEL|RI_MOUSE_HWHEEL))!=0;
   if(!manual){
    POINT cursor{};
    failed=!GetCursorPos(&cursor);
    manual=!failed&&taskMotion.moved(cursor.x,cursor.y);
   }
  }
  if(failed||manual){
   takenOver=true;halt();event(failed?"guardError":"takeover",guardId);
  }
  return DefWindowProcW(h,msg,w,l);
 }
 static UINT taskbar=RegisterWindowMessage(L"TaskbarCreated");
 if(msg==WM_WTSSESSION_CHANGE&&(w==WTS_SESSION_LOCK||w==WTS_REMOTE_DISCONNECT||w==WTS_CONSOLE_DISCONNECT)){
 Captions::clear();KillTimer(bar,11);locked=true;Browser::snapshot.clear();BundledPlan::disconnect();Background::history.clear();endWatch();layouts.clear();minimized.clear();badges.clear();pixels.clear();boundTitle.clear();target=nullptr;
 ++pageEpoch;++micEpoch;listening=false;halt();event("locked");return 0;
 }
 if(msg==WM_WTSSESSION_CHANGE&&(w==WTS_SESSION_UNLOCK||w==WTS_REMOTE_CONNECT||w==WTS_CONSOLE_CONNECT)){
 locked=false;return 0;
 }
 if(locked&&(msg==WM_HOTKEY||msg==WM_TIMER||msg==WM_APP+44||msg==WM_APP+45))return 0;
 if(msg==taskbar){registerTray();return 0;}
 if(msg==WM_APP+44){if(l==WM_RBUTTONUP)dockMenu();if(l==WM_LBUTTONUP){ShowWindow(bar,SW_SHOW);SetForegroundWindow(bar);event("focus");}return 0;}
 if(msg==WM_APP+45){endWatch();halt();event("configured",configJSON());return 0;}
 if(msg==WM_APP+46){if(!locked&&!LiveVoice::active)event("cloudVoiceEnd");return 0;}
 if(msg==WM_DISPLAYCHANGE&&bar&&web&&!locked){
  Captions::clear();endWatch();halt();++micEpoch;listening=false;
  event("stop");event("layout");return 0;
 }
 if(msg==WM_SETTINGCHANGE)appIndex.clear();
 if(msg==WM_DEVICECHANGE&&sheet)event("inputsChanged");
 if(msg==WM_TIMER&&w==13){Captions::tick();return 0;}
 if(msg==WM_MOVE&&dock&&compactNative)placeDock();
 if(msg==WM_TIMER&&w==14){
  if(GetAsyncKeyState(VK_F8)>=0){
   KillTimer(h,14);holdingVoice=false;
   if(listening)releasedMic=micEpoch.load();
   event("releaseVoice");
  }
  return 0;
 }
 if(msg==WM_HOTKEY&&w==5){
  if(!guarding&&!listening&&!holdingVoice){
   holdingVoice=true;SetTimer(h,14,20,nullptr);
   ShowWindow(h,SW_SHOWNOACTIVATE);event("holdVoice");
  }
  return 0;
 }
 if(msg==WM_HOTKEY){if(w==6||w==7){if(w!=shortcutId)return 0;w=1;}if(w==4||w==3){ShowWindow(h,SW_SHOW);SetForegroundWindow(h);event(w==4?"preferences":"toggleMic");return 0;}if(w==1&&!guarding&&!listening){ShowWindow(h,SW_SHOW);SetForegroundWindow(h);event("focus");}else{++micEpoch;listening=false;Captions::clear();halt();event("stop");}return 0;}
 if(msg==WM_TIMER&&w==12){Captions::clear();return 0;}
 if(msg==WM_TIMER&&w==11){
  if(GetAsyncKeyState(VK_LBUTTON)>=0){KillTimer(bar,11);if(!sizing)rememberComposer();return 0;}
  POINT pt{};GetCursorPos(&pt);
  int dx=pt.x-dragStart.x,dy=pt.y-dragStart.y;
  RECT r=dragRect;
  if(!sizing)OffsetRect(&r,dx,dy);
  MONITORINFO mi{sizeof mi};
  GetMonitorInfo(MonitorFromRect(&r,MONITOR_DEFAULTTONEAREST),&mi);
  auto d=mi.rcWork;
  int width=r.right-r.left,height=r.bottom-r.top;
  double scale=GetDpiForWindow(bar)/96.;
  if(sizing){
   width=min(int(d.right-r.left),clamp(width+dx,int(360*scale),int(900*scale)));
   height=min(int(d.bottom-r.top),clamp(height+dy,int(320*scale),int(850*scale)));
   if(userSize)*userSize={int(width/scale+.5),int(height/scale+.5)};
   clipBar(width,height,int(34*scale));
  }
  int x=max(d.left,min(r.left,d.right-width)),y=max(d.top,min(r.top,d.bottom-height));
  if(!sizing){
   const int snap=int(18*scale);
   if(x-d.left<snap)x=d.left;else if(d.right-x-width<snap)x=d.right-width;
   if(y-d.top<snap)y=d.top;else if(d.bottom-y-height<snap)y=d.bottom-height;
  }
  SetWindowPos(bar,nullptr,x,y,width,height,SWP_NOACTIVATE|SWP_NOZORDER);
  return 0;
 }
 if(msg==WM_TIMER&&w==8){Ink::tick();return 0;}
 if(msg==WM_TIMER&&w==7){if(watch.hwnd)observe();return 0;}
 if(msg==WM_TIMER&&w==5){meterFrame();return 0;}
 if(msg==WM_TIMER&&w==6){if(reveal.start)revealFrame();return 0;}
 if(msg==WM_TIMER&&w==3){if(IsWindowVisible(marker))animateMarker();return 0;}
 if(msg==WM_TIMER&&w==4){hideGrid();return 0;}
 if(msg==WM_TIMER&&w==2){unmark();return 0;}
 if(msg==WM_TIMER&&w==1){
 // Keep takeover detection responsive during work. Back off while muted
 // without affecting registered hotkeys or the separate animation timers.
 if(GeminiPreview::viewId>=0&&(GeminiPreview::viewId!=ticket||GetTickCount64()>=GeminiPreview::expires||
    (GeminiPreview::active&&(GetForegroundWindow()!=bound||!same()||boundPid!=processId(bound))))){
  halt();event("stop");return 0;
 }
 if(!Freehand::tick()){halt();event("stop");return 0;}
 static UINT interval=30;
 UINT next=(Freehand::canvas.hwnd||listening||armed||watch.hwnd||dockBusy||Ink::active()||IsWindowVisible(marker)||IsWindowVisible(grid))?16:60;
 if(next!=interval){SetTimer(bar,1,next,nullptr);interval=next;}
 static bool esc=false,spoken=false,f12=false;
 bool interrupt=GetAsyncKeyState(VK_F12)<0;
 if(interrupt&&!f12&&(BundledPlan::link||guarding||listening||armed||watch.hwnd||IsWindowVisible(bar))){
  BundledPlan::disconnect();++micEpoch;listening=false;Captions::clear();halt();event("stop");
 }
 f12=interrupt;
 bool down=GetAsyncKeyState(VK_ESCAPE)<0;
 if(down&&!esc){DWORD now=GetTickCount();if(speakingGemini||GeminiPreview::viewId>=0||(lastEsc&&now-lastEsc<800)){BundledPlan::disconnect();++micEpoch;listening=false;Captions::clear();halt();event("stop");}lastEsc=now;}esc=down;
 HWND current=GetForegroundWindow();
 static HWND lastVoiceFocus=nullptr;
 if(lastVoiceFocus!=current){
  lastVoiceFocus=current;++voiceFocusEpoch;
  if(listening&&!valid(current))event("voiceAnchorLost");
 }
 if(speechPreview&&(current!=target||!listening||(namedPreview&&!hints.fresh())))unmark();
 if(watch.hwnd&&current!=bar&&current!=watch.hwnd){endWatch();event("watchEnd");}
 if(valid(current)&&current!=target){Notepad::clear();badges.clear();unmark();target=current;event("target",sensitiveApp(target)?"Protected window":title(target));}
 POINT p{};
 if(GetCursorPos(&p)){
  Ink::hover(p,current);
  // Raw input can arrive before the OS updates the visible cursor.
  if(guarding&&taskMotion.moved(p.x,p.y)){takenOver=true;halt();event("takeover",guardId);}
 }
 if(voice){SPVOICESTATUS st{};if(SUCCEEDED(voice->GetStatus(&st,nullptr))){
 bool speaking=st.dwRunningState==SPRS_IS_SPEAKING;if(spoken&&!speaking){speakingGemini=false;Speech::renderSession=-1;event("quiet");}spoken=speaking;}}
 return 0;}
 if(msg==WM_MOVING){
 RECT& r=*reinterpret_cast<RECT*>(l);
 MONITORINFO info{sizeof info};
 if(GetMonitorInfo(MonitorFromRect(&r,MONITOR_DEFAULTTONEAREST),&info)){
 auto d=info.rcWork;int margin=MulDiv(16,GetDpiForWindow(bar),96);
 auto snap=[&](LONG a,LONG b){return abs(a)<margin?a:abs(b)<margin?b:0L;};
 OffsetRect(&r,snap(d.left-r.left,d.right-r.right),snap(d.top-r.top,d.bottom-r.bottom));
 }
 return TRUE;
 }
 if(msg==WM_DPICHANGED&&l){
  if(GeminiPreview::viewId>=0){halt();event("stop");}
  // Adopt the OS suggestion now. The WebView's later layout callback
  // cannot recover a clipped origin or a stale drag anchor by itself.
  RECT proposed=*reinterpret_cast<RECT*>(l);
  MONITORINFO info{sizeof info};
  if(!IsRectEmpty(&proposed)&&GetMonitorInfo(MonitorFromRect(&proposed,MONITOR_DEFAULTTONEAREST),&info)){
   auto next=DisplayGeometry::fit(proposed,info.rcWork);
   KillTimer(bar,6);reveal.start=0;
   armed=false;visionTicket=-1;releaseField();++ticket;unmark();
   SetWindowPos(h,nullptr,next.left,next.top,next.right-next.left,next.bottom-next.top,SWP_NOACTIVATE|SWP_NOZORDER);
   GetCursorPos(&dragStart);GetWindowRect(h,&dragRect);
   int width=dragRect.right-dragRect.left,height=dragRect.bottom-dragRect.top;
   clipBar(width,height,compactNative?height:MulDiv(38,LOWORD(w),96));
   if(dock)placeDock();
  }
  event("layout");
 }
 return CallWindowProc(oldproc,h,msg,w,l);
}
int WINAPI WinMain(HINSTANCE inst,HINSTANCE,LPSTR args,int){
 const string flags=args?args:"";
 if(flags.rfind("--sky-tool=",0)==0){
  SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
  SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32|LOAD_LIBRARY_SEARCH_APPLICATION_DIR);
  CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED);
  CoCreateInstance(CLSID_CUIAutomation,0,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&ua);
  return reviewedTool(flags.substr(11));
 }
 const bool playback=flags.rfind("--sky-play=",0)==0;
 // A second launch must not create a second recognizer and repeat input.
 HANDLE instance=playback?nullptr:CreateMutexW(nullptr,FALSE,L"Local\\SkyGlide.Desktop.SingleInstance");
 if(!playback&&(!instance||GetLastError()==ERROR_ALREADY_EXISTS))return 0;
 SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
 SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_SYSTEM32|LOAD_LIBRARY_SEARCH_APPLICATION_DIR);
 target=GetForegroundWindow();CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED);
 ULONG_PTR gd;Gdiplus::GdiplusStartupInput gdi;Gdiplus::GdiplusStartup(&gd,&gdi,0);
 auto dll=LoadLibraryW(L"webview.dll");
 auto fail=[](){MessageBox(nullptr,L"Keep webview.dll beside SkyGlide.exe and install Microsoft Edge WebView2 Runtime.",L"SkyGlide",MB_ICONERROR);return 1;};
 if(!dll)return fail();
 #define LINK(name,fn) name=reinterpret_cast<decltype(name)>(GetProcAddress(dll,"webview_" #fn));if(!name)return fail()
 LINK(createView,create);LINK(getWindow,get_window);LINK(bindView,bind);LINK(html,set_html);LINK(reply,return);
 LINK(run,run);LINK(destroyView,destroy);LINK(eval,eval);LINK(dispatch,dispatch);
 if(playback)return Player::session(dll,flags.substr(11));
 GUID guid;CoCreateGuid(&guid);token=b64((BYTE*)&guid,sizeof guid);
 web=createView(0,nullptr);if(!web)return fail();bar=getWindow(web);
 SetWindowText(bar,L"SkyGlide");
 SetWindowLongPtr(bar,GWL_STYLE,WS_POPUP|WS_VISIBLE|WS_CLIPCHILDREN);
 SetWindowPos(bar,HWND_TOPMOST,0,0,0,0,SWP_NOSIZE|SWP_NOMOVE|SWP_FRAMECHANGED|SWP_NOACTIVATE);
 oldproc=(WNDPROC)SetWindowLongPtr(bar,GWLP_WNDPROC,(LONG_PTR)windowProc);
 WNDCLASS wc{};wc.lpfnWndProc=pointerProc;wc.hInstance=inst;wc.lpszClassName=L"SkyGlideMarker";wc.hbrBackground=nullptr;RegisterClass(&wc);
 marker=CreateWindowEx(WS_EX_TOPMOST|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW|WS_EX_TRANSPARENT|WS_EX_LAYERED,wc.lpszClassName,L"",WS_POPUP,0,0,54,54,0,0,inst,nullptr);
 SetLayeredWindowAttributes(marker,RGB(0,0,0),255,LWA_COLORKEY|LWA_ALPHA);
 wc.lpfnWndProc=gridProc;wc.lpszClassName=L"GlideGrid";wc.hbrBackground=nullptr;RegisterClass(&wc);
 grid=CreateWindowEx(WS_EX_TOPMOST|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW|WS_EX_TRANSPARENT|WS_EX_LAYERED,wc.lpszClassName,L"",WS_POPUP,0,0,1,1,0,0,inst,nullptr);
 SetLayeredWindowAttributes(grid,RGB(0,0,0),230,LWA_COLORKEY|LWA_ALPHA);
 CoCreateInstance(CLSID_CUIAutomation,0,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&ua);
 CoCreateInstance(CLSID_SpVoice,0,CLSCTX_ALL,IID_ISpVoice,(void**)&voice);
 readConfig();
 BOOL animations=TRUE;
 if(SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION,0,&animations,0))reduced=!animations;
 Ink::init(inst);createDock(inst);
 WTSRegisterSessionNotification(bar,NOTIFY_FOR_THIS_SESSION);
 SetWindowDisplayAffinity(bar,0x11); // WDA_EXCLUDEFROMCAPTURE on supported Windows builds
 // The panel registers the optional keyboard shortcut after reading preferences.
 RegisterHotKey(bar,5,MOD_CONTROL|MOD_NOREPEAT,VK_F8);
 hotkeys[3]=RegisterHotKey(bar,4,MOD_CONTROL|MOD_SHIFT|MOD_NOREPEAT,VK_OEM_COMMA);
 resizeBar(0);SetTimer(bar,1,30,nullptr);
 hotkeys[0]=RegisterHotKey(bar,1,MOD_CONTROL|MOD_SHIFT|MOD_NOREPEAT,VK_SPACE);
 hotkeys[2]=RegisterHotKey(bar,3,MOD_CONTROL|MOD_SHIFT|MOD_NOREPEAT,'D');
 hotkeys[1]=RegisterHotKey(bar,2,MOD_CONTROL|MOD_SHIFT|MOD_NOREPEAT,VK_OEM_PERIOD);
 string doc=page;doc.replace(doc.find("@@TOKEN@@"),9,token);
 bindView(web,"hostBridge",bridge,nullptr);html(web,doc.c_str());run(web);
 WTSUnRegisterSessionNotification(bar);Shell_NotifyIconW(NIM_DELETE,&tray);++micEpoch;++epoch;ExitProcess(0);
}
