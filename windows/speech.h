// Optional local servers. Audio never touches disk and redirects are forbidden.
#include "voice/capture_watch.h"
#include "voice/native_pcm.h"
#include "voice/audio_frames.h"
#include "voice/duplex.h"
namespace Speech {
#include "render_reference.h"
string request(bool decode,string body,int generation){
 Handle session{WinHttpOpen(L"SkyGlide/0.12",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
 if(!session.h)return {};
 WinHttpSetTimeouts(session.h,1500,1500,4000,20000);
 Handle conn{WinHttpConnect(session.h,L"127.0.0.1",decode?8080:5000,0)};
 Handle req{WinHttpOpenRequest(conn.h,L"POST",decode?L"/inference":L"/synthesize",nullptr,nullptr,nullptr,0)};
 DWORD policy=WINHTTP_OPTION_REDIRECT_POLICY_NEVER,status=0,n=sizeof status;
 auto valid=[&]{return generation==(decode?micEpoch.load():epoch.load());};
 auto type=decode?L"Content-Type: multipart/form-data; boundary=SkyGlideAudioBoundary\r\n":L"Content-Type: application/json\r\n";
 if(!req.h||!WinHttpSetOption(req.h,WINHTTP_OPTION_REDIRECT_POLICY,&policy,sizeof policy)||!valid()||
    !WinHttpSendRequest(req.h,type,-1,body.data(),body.size(),body.size(),0)||!WinHttpReceiveResponse(req.h,0)||
    !WinHttpQueryHeaders(req.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&status,&n,nullptr)||status!=200)return {};
 string result;char chunk[8192];auto start=GetTickCount64();
 while(valid()&&GetTickCount64()-start<30000&&WinHttpReadData(req.h,chunk,sizeof chunk,&n)){
  if(!n)return result;
  if(result.size()+n>(decode?65536u:12000000u))break;
  result.append(chunk,n);
 }
 return {};
}
bool play(const string& wave,int gen){
 if(wave.size()<44||wave.compare(0,4,"RIFF")||wave.compare(8,4,"WAVE"))return false;
 auto read32=[&](size_t pos){DWORD n;memcpy(&n,wave.data()+pos,4);return n;};
 if(read32(4)!=wave.size()-8)return false;
 bool fmt=false,data=false;
 for(size_t pos=12;pos<wave.size();){
  if(pos+8>wave.size())return false;
  size_t bytes=read32(pos+4);
  if(bytes>wave.size()-pos-8)return false;
  if(!wave.compare(pos,4,"fmt "))fmt=bytes>=16&&(read32(pos+8)&65535)==1;
  if(!wave.compare(pos,4,"data"))data=bytes>0;
  pos+=8+bytes+(bytes&1);
 }
 return fmt&&data&&gen==epoch&&PlaySoundA(wave.data(),nullptr,SND_MEMORY|SND_SYNC|SND_NODEFAULT);
}
string makeWave(const string& pcm){
 string wav="RIFF";
 auto word=[&](DWORD value,int count=4){wav.append((const char*)&value,count);};
 word(36+pcm.size());wav+="WAVEfmt ";word(16);word(1,2);word(1,2);
 word(16000);word(32000);word(2,2);word(16,2);wav+="data";word(pcm.size());wav+=pcm;
 return wav;
}
string multipart(const string& pcm,const string& language){
 string wav=makeWave(pcm);
 string part="--SkyGlideAudioBoundary\r\nContent-Disposition: form-data; name=\"";
 return part+"language\"\r\n\r\n"+language+"\r\n"+part+"response_format\"\r\n\r\njson\r\n"+
   part+"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n"+wav+"\r\n--SkyGlideAudioBoundary--\r\n";
}
// Tune between 600 and 800 ms without changing the interface.
int endpointMs(){
 wchar_t value[8]{};
 DWORD n=GetEnvironmentVariableW(L"SKYGLIDE_END_SILENCE_MS",value,8);
 return n==3?clamp(_wtoi(value),600,800):650;
}
// Enumerate active capture endpoints only. IDs stay inside the local panel.
string inputs(EDataFlow flow=eCapture){
 Com<IMMDeviceEnumerator> api;
 Com<IMMDeviceCollection> list;
 UINT count=0;
 if(FAILED(CoCreateInstance(CLSID_MMDeviceEnumerator,nullptr,CLSCTX_INPROC_SERVER,
     IID_IMMDeviceEnumerator,(void**)&api.p))||
    FAILED(api->EnumAudioEndpoints(flow,DEVICE_STATE_ACTIVE,&list.p))||
    FAILED(list->GetCount(&count)))return "[]";
 string out="[";
 for(UINT i=0;i<min(count,64u);i++){
  Com<IMMDevice> mic;
  Com<IPropertyStore> properties;
  LPWSTR id=nullptr;
  if(FAILED(list->Item(i,&mic.p))||FAILED(mic->OpenPropertyStore(STGM_READ,&properties.p))||
     FAILED(mic->GetId(&id))||!id)continue;
  PROPVARIANT value{};
  if(SUCCEEDED(properties->GetValue(PKEY_Device_FriendlyName,&value))&&
     value.vt==VT_LPWSTR&&value.pwszVal){
   if(out.size()>1)out+=",";
   out+="["+quote(utf(id))+","+quote(utf(value.pwszVal))+"]";
  }
  PropVariantClear(&value);
  CoTaskMemFree(id);
 }
 return out+"]";
}
// Request the driver's communications processing graph. Available effects
// depend on the endpoint. Never switch devices halfway through an utterance.
const char* captureFailure(const VoiceCapture::Watch& health){
 return health.ready()?
  "The microphone stopped sending audio. Reconnect it or check Windows Sound > Input, then start again.":
  "The microphone opened, but Windows sent no audio. Test that input in Windows Sound > Input, then start again.";
}
constexpr char micAccess[]="Windows denied microphone access. In Windows microphone privacy settings, allow microphone access for desktop apps, then retry.";
template<class Consume,class Invalidate>
VoiceCapture::Start communications(int id,WAVEFORMATEX fmt,HANDLE signal,Consume consume,Invalidate invalidate,const string& choice,bool diagnostic,bool playback=false){
 using VoiceCapture::Start;
 Com<IMMDeviceEnumerator> devices;
 Com<IMMDevice> device;
 Com<IAudioClient2> client;
 Com<IAudioCaptureClient> capture;
 AudioClientProperties props{};
 props.cbSize=sizeof props;props.eCategory=AudioCategory_Communications;
 const DWORD flags=(playback?AUDCLNT_STREAMFLAGS_LOOPBACK:0)|AUDCLNT_STREAMFLAGS_EVENTCALLBACK|AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM|
                   AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;
 HRESULT hr;
 auto failed=[&](){
  if(hr==E_ACCESSDENIED)return Start::denied;
  if(hr==AUDCLNT_E_DEVICE_IN_USE||hr==HRESULT_FROM_WIN32(ERROR_SHARING_VIOLATION))return Start::busy;
  if(hr==AUDCLNT_E_DEVICE_INVALIDATED||hr==HRESULT_FROM_WIN32(ERROR_NOT_FOUND))return Start::missing;
  return Start::unavailable;
 };
 if(FAILED(hr=CoCreateInstance(CLSID_MMDeviceEnumerator,nullptr,CLSCTX_INPROC_SERVER,
         IID_IMMDeviceEnumerator,(void**)&devices.p))||
    FAILED(hr=choice.empty()?devices->GetDefaultAudioEndpoint(playback?eRender:eCapture,eConsole,&device.p):
      devices->GetDevice(wide(choice).c_str(),&device.p)))return failed();
 Com<IMMEndpoint> endpoint;
 EDataFlow flow=eRender;
 if(FAILED(hr=device->QueryInterface(IID_IMMEndpoint,(void**)&endpoint.p))||
    FAILED(hr=endpoint->GetDataFlow(&flow))||flow!=(playback?eRender:eCapture))return failed();
 if(id!=micEpoch)return Start::handled;
 RenderReference reference;
 VoiceCapture::NativePcm converter;
 bool native=false;
 auto begin=[&](bool processing,const VoiceCapture::Watch* startup=nullptr)->HRESULT{
  auto active=[&](){return id==micEpoch&&(!startup||!startup->expired(GetTickCount64()));};
  if(!active())return HRESULT_FROM_WIN32(ERROR_CANCELLED);
  if(capture.p){capture->Release();capture.p=nullptr;}
  if(client.p){client->Release();client.p=nullptr;}
  if(FAILED(hr=device->Activate(IID_IAudioClient2,CLSCTX_INPROC_SERVER,nullptr,(void**)&client.p))||
     (processing&&FAILED(hr=client->SetClientProperties(&props))))return hr;
  WAVEFORMATEX* mix=nullptr;
  native=false;
  // Prefer the endpoint's actual channels and sample rate. A Windows
  // conversion path remains available for other formats and loopback.
  if(!playback&&SUCCEEDED(client->GetMixFormat(&mix))&&mix){
   unsigned tag=mix->wFormatTag;
   if(tag==WAVE_FORMAT_EXTENSIBLE&&mix->cbSize>=22)
    tag=reinterpret_cast<WAVEFORMATEXTENSIBLE*>(mix)->SubFormat.Data1;
   unsigned width=mix->wBitsPerSample/8;
   native=(tag==WAVE_FORMAT_PCM||tag==WAVE_FORMAT_IEEE_FLOAT)&&
    mix->wBitsPerSample==width*8&&mix->nBlockAlign==width*mix->nChannels&&
    converter.configure(mix->nSamplesPerSec,fmt.nSamplesPerSec,mix->nChannels,width,tag==WAVE_FORMAT_IEEE_FLOAT);
  }
  if(!native)converter.configure(fmt.nSamplesPerSec,fmt.nSamplesPerSec,1,2,false);
  hr=client->Initialize(AUDCLNT_SHAREMODE_SHARED,native?DWORD(AUDCLNT_STREAMFLAGS_EVENTCALLBACK):flags,
                        0,0,native?mix:&fmt,nullptr);
  if(mix)CoTaskMemFree(mix);
  if(FAILED(hr)||
     FAILED(hr=client->SetEventHandle(signal))||
     FAILED(hr=client->GetService(IID_IAudioCaptureClient,(void**)&capture.p)))return hr;
  // A slow driver activation must not start a replacement capture after
  // the deadline or after Stop invalidates this generation.
  return active()?client->Start():HRESULT_FROM_WIN32(ERROR_CANCELLED);
 };
 bool processing=!playback;
 hr=begin(processing);
 // Communications effects aren't supported by every USB/headset driver.
 // Retry the same endpoint's ordinary shared stream once. A denied or
 // cancelled session never tries another mode, and nothing switches inputs.
 if(FAILED(hr)&&hr!=E_ACCESSDENIED&&id==micEpoch){
  processing=false;
  hr=begin(processing);
 }
 if(id!=micEpoch){if(SUCCEEDED(hr))client->Stop();return Start::handled;}
 if(FAILED(hr))return failed();
 VoiceCapture::Watch health(GetTickCount64(),diagnostic);
 short frame[240]{};unsigned used=0;
 bool ok=true,running=true;
 // Device indices can be reused by a USB driver. Compare persistent IDs.
 LPWSTR opened=nullptr;
 wstring initial;
 if(SUCCEEDED(device->GetId(&opened))&&opened){initial=opened;CoTaskMemFree(opened);}
 unsigned silentFrames=0;bool hadSignal=false;
 auto lastCheck=GetTickCount64();
 bool changed=false;
 while(id==micEpoch&&ok&&!health.finished(GetTickCount64())){
  if(!playback&&choice.empty()&&GetTickCount64()-lastCheck>=350){
   lastCheck=GetTickCount64();
   Com<IMMDevice> current;LPWSTR latest=nullptr;
   if(FAILED(devices->GetDefaultAudioEndpoint(eCapture,eConsole,&current.p))){changed=true;break;}
   if(SUCCEEDED(current->GetId(&latest))&&latest){
    changed=!initial.empty()&&initial!=latest;
    CoTaskMemFree(latest);if(changed)break;
   }
  }
  DWORD ready=WaitForSingleObject(signal,40);
  if(!diagnostic&&!playback)reference.drain(id,devices.p,fmt.nSamplesPerSec);
  if(ready!=WAIT_OBJECT_0&&ready!=WAIT_TIMEOUT){ok=false;break;}
  // Some shared-mode drivers queue PCM but miss the event notification.
  // On the bounded wait timeout, poll the same endpoint. GetBuffer returns
  // AUDCLNT_S_BUFFER_EMPTY immediately if there is no packet to drain.
  while(id==micEpoch&&!health.finished(GetTickCount64())){
   BYTE* bytes=nullptr;UINT32 frames=0;DWORD status=0;
   hr=capture->GetBuffer(&bytes,&frames,&status,nullptr,nullptr);
   if(hr==AUDCLNT_S_BUFFER_EMPTY)break;
   if(FAILED(hr)){ok=false;break;}
   const auto now=GetTickCount64();
   if(!frames||id!=micEpoch||health.finished(now)){
    if(FAILED(hr=capture->ReleaseBuffer(frames)))ok=false;
    break;
   }
   if(status&AUDCLNT_BUFFERFLAGS_DATA_DISCONTINUITY){
    used=0;converter.reset();invalidate();
   }
   const bool silent=status&AUDCLNT_BUFFERFLAGS_SILENT;
   if(!silent&&!bytes){
    capture->ReleaseBuffer(frames);ok=false;break;
   }
   if(health.packet(now,frames)){
    post("micReady",processing?"communications":"shared",id);
    if(diagnostic&&native)post("inputFormat",to_string(converter.rate)+" Hz · "+to_string(converter.channels)+" ch",id);
   }
   converter.packet(silent?nullptr:bytes,frames,[&](short sample){
    if(id!=micEpoch)return;
    if(abs(int(sample))>8)hadSignal=true;
    if(!hadSignal)++silentFrames;
    frame[used++]=sample;
    if(used==fmt.nSamplesPerSec/100){
     if(reference.source.p&&renderSession==id)reference.filter.reduce(frame,int(used));
     consume(frame,used*sizeof(short));used=0;
    }
   });
   if(FAILED(hr=capture->ReleaseBuffer(frames))){ok=false;break;}
   if(processing&&!hadSignal&&silentFrames>=fmt.nSamplesPerSec*2)break;
  }
  // Some drivers return success from Start() but never produce PCM with
  // communications effects. Wait for packets first, then retry once on the
  // same opened IMMDevice without renewing the original startup deadline.
  const bool mutedGraph=processing&&!playback&&!hadSignal&&silentFrames>=fmt.nSamplesPerSec*2;
  if(ok&&id==micEpoch&&(mutedGraph||health.retryPlain(GetTickCount64(),processing,true))){
   if(mutedGraph){used=0;converter.reset();invalidate();}
   if(FAILED(hr=client->Stop())){ok=false;break;}
   running=false;
   processing=false;
   if(FAILED(hr=begin(processing,&health))){ok=false;break;}
   running=true;
   if(mutedGraph&&diagnostic)post("inputFormat","Retrying the same input without effects…",id);
  }
 }
 invalidate();
 if(running)client->Stop();
 SecureZeroMemory(frame,sizeof frame);
 if(id==micEpoch&&changed)post("routeChanged","",id);
 else if(id==micEpoch&&ok&&health.timeUp(GetTickCount64()))post("timeout","",id);
 else if(id==micEpoch){
  const char* error=playback?"Play sound on the selected output and retry the system audio test.":hr==E_ACCESSDENIED?micAccess:
    !ok&&running?"The microphone disconnected. Check the same input and start again.":captureFailure(health);
  post(!diagnostic&&!playback&&hr!=E_ACCESSDENIED?"micRetry":"micError",error,id);
 }
 return Start::handled;
}
// Thirty-two 10 ms buffers leave room for scheduling jitter. Allow one
// transcription at a time. Drop overlapping audio instead of queuing commands.
void listen(int id,string language,bool embedded,bool diagnostic,string choice,bool small,UINT pinned=WAVE_MAPPER,bool meterOnly=false,bool playback=false,bool streaming=false,bool sampleTest=false,const string& pinnedName="",bool gemini=false,bool singleTurn=false,bool automaticLanguage=false){
 shared_ptr<LocalVoice::Decoder> engine;
 if(embedded){
  // User already started the mic. Buffer the selected input during model
  // verification and warm-up. No audio can be decoded by an invalid model.
  engine=make_shared<LocalVoice::Decoder>(id);
  engine->automaticLanguage=automaticLanguage;
  if(id!=micEpoch)return;
  thread([engine,id,small]{
   try{if(id==micEpoch)engine->load(small);}catch(...){}
   engine->loaded.set_value();
   if(id==micEpoch&&!engine->ctx)
    post("micError","Local speech pack missing or damaged. Reinstall SkyGlide or choose a Windows speech profile.",id);
  }).detach();
 }
 if(language!="te"&&language!="hi"&&language!="en")language="en";
 WAVEFORMATEX fmt{WAVE_FORMAT_PCM,1,16000,32000,2,16,0};
 if(streaming&&!gemini){fmt.nSamplesPerSec=24000;fmt.nAvgBytesPerSec=48000;}
 HWAVEIN input=nullptr;
 HANDLE signal=CreateEventW(nullptr,FALSE,FALSE,nullptr);
 auto decoding=make_shared<atomic<bool>>(false);
 VoiceCapture::Conditioner filter;
 VoiceCapture::StreamLevel levels;int interruptionFrames=0;
 VoiceCapture::Detector gate(endpointMs());
 using Endpoint=VoiceCapture::TurnEndpoint;
 Endpoint turn(gate.endpoint*10);VoiceAnchor anchor{};
 VoiceCapture::PreRoll pre;string clip;
 unique_ptr<promise<bool>> pending;
 auto resolve=[&](bool complete){
  if(!pending)return;
  if(!complete)++engine->revision;
  pending->set_value(complete);
  pending.reset();
 };
 unsigned index=0,filled=0;
 VoiceCapture::StartupSignal presence;
 string sample;
 if(sampleTest)sample.reserve(96000);
 struct ClearSample {string& pcm;~ClearSample(){SecureZeroMemory(pcm.data(),pcm.size());}} erase{sample};
 BYTE packet[1920]{}; // four 10 ms frames of 24 kHz mono PCM16

 auto invalidate=[&](){
  if(singleTurn&&turn.result==Endpoint::recording){
   turn.resetInput();
   if(turn.result==Endpoint::interrupted)post("micError","Audio interrupted. Please repeat the request.",id);
  }
  SecureZeroMemory(packet,sizeof packet);filled=0;
  resolve(false);
  if(sampleTest&&!sample.empty()&&sample.size()<96000){
   SecureZeroMemory(sample.data(),sample.size());sample.clear();
  }
  if(engine)++engine->revision;
  SecureZeroMemory(clip.data(),clip.size());
  filter={};levels={};interruptionFrames=0;pre.clear();clip.clear();gate=VoiceCapture::Detector(gate.endpoint*10);
 };
 auto consume=[&](const short* samples,DWORD length){
  // End the utterance with silence. Never decode samples recorded after key-up.
  static const short quiet[240]{};
  if(id==releasedMic){
   if(length>sizeof quiet)return;
   samples=quiet;
  }
  int peak=0;
  for(unsigned i=0;i<length/sizeof(short);++i)peak=max(peak,abs(int(samples[i])));
  if(sampleTest){
   if(sample.size()>=96000)return;
   sample.append((const char*)samples,length);
   if(sample.size()==96000){
    auto wav=makeWave(sample);
    post("sample",b64((BYTE*)wav.data(),DWORD(wav.size())),id);
    SecureZeroMemory(wav.data(),wav.size());
   }
  }else if(!playback){
   auto signalState=presence.frame(peak);
   if(signalState==VoiceCapture::StartupSignal::missing)post("inputQuiet","Check mute or choose another input.",id);
   if(signalState==VoiceCapture::StartupSignal::restored)post("inputRestored","",id);
  }
  if(streaming){
   if(length!=(gemini?320u:480u)||id!=micEpoch)return;
   if(singleTurn&&turn.result!=Endpoint::recording)return;
   auto state=singleTurn?turn.feed(samples):Endpoint::recording;
   if(state!=Endpoint::recording&&state!=Endpoint::end){
    post("micError",state==Endpoint::clipped?"Audio clipped. Lower microphone gain and try again.":
     state==Endpoint::tooLong?"Try a shorter request.":"No speech detected. Check the microphone.",id);
    return;
   }
   short clean[240];
   memcpy(clean,samples,length);
   levels.apply(clean,int(length/2));
   if(renderSession==id){
    int sum=0;
    for(unsigned i=0;i<length/2;i++)sum+=abs(int(samples[i]));
    if(sum>int(length/2)*170){
     if(++interruptionFrames==5)post("soundStart","",id);
    }else interruptionFrames=0;
   }else interruptionFrames=0;
   memcpy(packet+filled,clean,length);filled+=length;
   if(filled==4*length){
    post(singleTurn?"geminiPCM":"realtimePCM",b64(packet,filled),id);filled=0;
    if(state==Endpoint::end)post("geminiEnd","",id);
    SecureZeroMemory(packet,sizeof packet);
   }
   if(++index%3==0)post("level",to_string(min(100,peak/60)),id);
   return;
  }
  if(length!=320)return;
  short clean[160];
  if(embedded&&!meterOnly){filter.process(samples,clean);samples=clean;}
  const int precedingQuiet=gate.quiet;
  auto event=gate.feed(samples,pending&&engine?engine->pauseHint():0);
  using D=VoiceCapture::Detector;
  if(++index%3==0||event==D::start)post("level",to_string(min(100,gate.level/15)),id);
  if(meterOnly)return;
  if(event==D::idle){
   pre.push(samples);
   return;
  }
  if(event==D::start){
   // Invalidate an old recognizer immediately at speech onset. A new
   // turn may be too short to produce a preview or a final transcript.
   if(engine)++engine->revision;
   anchor={GetForegroundWindow(),voiceFocusEpoch.load(),epoch.load()};
   pre.take(clip);post("soundStart","",id);
  }
  clip.append((const char*)samples,length);
  // Start an isolated decode after 180 ms. More speech revokes the
  // tentative result before it can reach either the planner or the desktop.
  if(pending&&event==D::more&&!gate.quiet)resolve(false);
  if(engine&&event==D::more&&gate.candidate()){
   pending=make_unique<promise<bool>>();
   LocalVoice::dispatchClip(engine,clip,language,false,anchor,pending->get_future());
  }
  // Start the first disposable preview after 320 ms of sustained speech.
  // Retain the normal cadence and final endpoint for actual actions.
  if(engine&&event==D::more&&!pending&&gate.voiced>=26&&gate.frames%80==32&&!gate.quiet){
   LocalVoice::dispatchClip(engine,clip,language,true,anchor);
  }
  if(event==D::complete||event==D::reject){
   post("soundEnd",event==D::complete?to_string((precedingQuiet+1)*10):"",id);
   if(event==D::reject&&gate.impulse){
    // No decode was scheduled for <120 ms of voice. A click or tap after
    // speech must not revoke the preceding final decode or noise estimate.
    SecureZeroMemory(clip.data(),clip.size());
    post("transient","",id);
   }else if(event==D::reject||clip.size()>480000){
    bool clipped=gate.overload;
    invalidate();post(clipped?"inputClipped":"unclear","",id);
   }else if(pending)resolve(true);
   else if(engine)LocalVoice::dispatchClip(engine,std::move(clip),language,false,anchor);
   else if(decoding->exchange(true)){
    // Never submit just the tail of a turn that started during a slow
    // server decode. Keep recording, but do not queue complete commands.
    SecureZeroMemory(clip.data(),clip.size());post("unclear","",id);
   }else{
    thread([pcm=std::move(clip),id,language,decoding](){
     string result=request(true,multipart(pcm,language),id);
     if(result.empty())post("micError","Start whisper-server on 127.0.0.1:8080 with a multilingual model.",id);
     else post("whisper",result,id);
     *decoding=false;
    }).detach();
   }
   clip.clear();pre.clear();
  }
 };
 if(pinned==WAVE_MAPPER&&signal&&SUCCEEDED(CoInitializeEx(nullptr,COINIT_MULTITHREADED))){
  auto result=communications(id,fmt,signal,consume,invalidate,choice,diagnostic,playback);
  CoUninitialize();
  if(result!=VoiceCapture::Start::unavailable){
   CloseHandle(signal);
   if(result==VoiceCapture::Start::denied)post("micError",playback?"Windows denied playback capture. Check the output device.":micAccess,id);
   if(result==VoiceCapture::Start::busy)post(diagnostic?"micError":"micRetry",
    "Device busy. Another app may hold exclusive access. Close it or turn off exclusive mode in Sound settings.",id);
   if(result==VoiceCapture::Start::missing)post(diagnostic?"micError":"micRetry",playback?
    "No output available. Check the selected speaker.":choice.empty()?"No input device. Connect a microphone and check Windows Sound.":"Selected microphone disconnected. Reconnect it or choose Automatic.",id);
   return;
  }
 }
 if(id!=micEpoch){if(signal)CloseHandle(signal);return;}
 if(playback){if(signal)CloseHandle(signal);post("micError","System audio unavailable. Play sound on your default output and retry.",id);return;}
 // An explicitly chosen mic is a privacy boundary. Do not try another one.
 if(!choice.empty()){
  if(signal)CloseHandle(signal);
  post(diagnostic?"micError":"micRetry","The chosen input could not start. Check Windows Sound and microphone access for desktop apps.",id);
  return;
 }
 // A headset can move to another index while the decoder loads. A named
 // legacy device must still be unique before opening and before recording.
 auto matchesPinned=[&](){
  if(pinned==WAVE_MAPPER)return true;
  if(pinnedName.empty()||inputName(pinned)!=pinnedName)return false;
  for(UINT i=0,n=waveInGetNumDevs();i<n;++i)if(i!=pinned&&inputName(i)==pinnedName)return false;
  return true;
 };
 if(!matchesPinned()){
  if(signal)CloseHandle(signal);
  post("micRetry","Selected microphone unavailable. Reconnect it or choose Automatic.",id);return;
 }
 MMRESULT open=signal?waveInOpen(&input,pinned,&fmt,(DWORD_PTR)signal,0,CALLBACK_EVENT):MMSYSERR_ERROR;
 if(open){
  if(signal)CloseHandle(signal);
  const char* error=open==MMSYSERR_ALLOCATED?"The Windows input is busy. Close other recording apps, then retry.":
    open==WAVERR_BADFORMAT?"This mic could not provide the requested audio format. Select an input in Settings and retry.":
    "Could not open the Windows input. Test it in Windows Sound > Input and check microphone privacy settings.";
  post("micError",error,id);return;
 }
 UINT openedIndex=WAVE_MAPPER;
 if(pinned!=WAVE_MAPPER&&(waveInGetID(input,&openedIndex)!=MMSYSERR_NOERROR||openedIndex!=pinned||!matchesPinned())){
  waveInClose(input);CloseHandle(signal);
  post("micRetry","Selected microphone changed. Check the input and try again.",id);return;
 }
 constexpr int count=32;
 short raw[count][240]{};WAVEHDR buffers[count]{};
 int prepared=0;
 for(int i=0;i<count;i++){
  auto& b=buffers[i];b.lpData=(char*)raw[i];b.dwBufferLength=fmt.nAvgBytesPerSec/100;
  if(waveInPrepareHeader(input,&b,sizeof b))break;
  prepared++;
  if(waveInAddBuffer(input,&b,sizeof b)){prepared--;waveInUnprepareHeader(input,&b,sizeof b);break;}
 }
 bool running=id==micEpoch&&prepared==count&&!waveInStart(input);
 VoiceCapture::Watch health(GetTickCount64(),diagnostic);
 int slot=0;
 short frame[240]{};unsigned used=0;
 while(running&&id==micEpoch&&!health.finished(GetTickCount64())){
  DWORD ready=WaitForSingleObject(signal,40);
  if(ready!=WAIT_OBJECT_0&&ready!=WAIT_TIMEOUT){running=false;break;}
  // Wakeups may coalesce. Drain ready buffers instead of adding 40 ms of
  // latency per queued 10 ms frame while the worker is catching up.
  for(int drained=0;drained<count&&running&&id==micEpoch&&!health.finished(GetTickCount64());drained++){
   auto& b=buffers[slot];
   if(!(b.dwFlags&WHDR_DONE))break;
   DWORD samples=min(b.dwBytesRecorded,DWORD(sizeof raw[slot]))/sizeof(short);
   if(health.packet(GetTickCount64(),samples))post("micReady","compatibility",id);
   for(DWORD j=0;j<samples;j++){
    frame[used++]=raw[slot][j];
    if(used==fmt.nSamplesPerSec/100){consume(frame,used*sizeof(short));used=0;}
   }
   b.dwBytesRecorded=0;
   if(waveInAddBuffer(input,&b,sizeof b))running=false;
   slot=(slot+1)%count;
  }
 }
 invalidate();
 waveInReset(input);
 for(int i=0;i<prepared;i++)waveInUnprepareHeader(input,&buffers[i],sizeof(WAVEHDR));
 waveInClose(input);CloseHandle(signal);
 SecureZeroMemory(raw,sizeof raw);
 SecureZeroMemory(frame,sizeof frame);
 if(id==micEpoch&&running&&health.timeUp(GetTickCount64()))post("timeout","",id);
 else if(id==micEpoch)post(diagnostic?"micError":"micRetry",running?captureFailure(health):
  "Could not start or continue recording from this microphone. Test it in Windows Sound > Input, then retry.",id);
}
}
