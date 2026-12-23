// Included inside Speech. The reference follows only opted-in reply playback.
// It is consumed on the WASAPI thread and never serialized or sent as audio.
atomic<int> renderSession{-1};
mutex renderLock;
string renderOutput;
struct RenderReference {
 Com<IAudioClient> client;
 Com<IAudioCaptureClient> source;
 VoiceCapture::NativePcm convert;
 VoiceCapture::RenderFilter filter;
 bool attempted=false;
 ~RenderReference(){reset();}
 void reset(){
  if(client.p)client->Stop();
  if(source.p){source->Release();source.p=nullptr;}
  if(client.p){client->Release();client.p=nullptr;}
  SecureZeroMemory(&filter,sizeof filter);
  convert={};attempted=false;
 }
 bool open(IMMDeviceEnumerator* devices,unsigned rate){
  string endpoint;
  {lock_guard<mutex> guard(renderLock);endpoint=renderOutput;}
  Com<IMMDevice> out;
  if(FAILED(endpoint.empty()?devices->GetDefaultAudioEndpoint(eRender,eConsole,&out.p):
      devices->GetDevice(wide(endpoint).c_str(),&out.p)))return false;
  if(FAILED(out->Activate(IID_IAudioClient,CLSCTX_INPROC_SERVER,nullptr,(void**)&client.p)))return false;
  WAVEFORMATEX* mix=nullptr;
  if(FAILED(client->GetMixFormat(&mix))||!mix)return false;
  unsigned tag=mix->wFormatTag;
  if(tag==WAVE_FORMAT_EXTENSIBLE&&mix->cbSize>=22)
   tag=reinterpret_cast<WAVEFORMATEXTENSIBLE*>(mix)->SubFormat.Data1;
  unsigned width=mix->wBitsPerSample/8;
  bool ok=(tag==WAVE_FORMAT_PCM||tag==WAVE_FORMAT_IEEE_FLOAT)&&
   width*8==mix->wBitsPerSample&&width*mix->nChannels==mix->nBlockAlign&&
   convert.configure(mix->nSamplesPerSec,rate,mix->nChannels,width,tag==WAVE_FORMAT_IEEE_FLOAT)&&
   SUCCEEDED(client->Initialize(AUDCLNT_SHAREMODE_SHARED,AUDCLNT_STREAMFLAGS_LOOPBACK,0,0,mix,nullptr));
  CoTaskMemFree(mix);
  return ok&&SUCCEEDED(client->GetService(IID_IAudioCaptureClient,(void**)&source.p))&&SUCCEEDED(client->Start());
 }
 void drain(int id,IMMDeviceEnumerator* devices,unsigned rate){
  if(renderSession!=id){if(attempted)reset();return;}
  if(!attempted){
   attempted=true;
   if(!open(devices,rate)){unavailable(id);return;}
  }
  if(!source.p)return;
  for(int i=0;i<12&&renderSession==id;++i){
   BYTE* bytes=nullptr;UINT32 count=0;DWORD flags=0;
   HRESULT hr=source->GetBuffer(&bytes,&count,&flags,nullptr,nullptr);
   if(hr==AUDCLNT_S_BUFFER_EMPTY)return;
   if(FAILED(hr)){unavailable(id);return;}
   if(flags&AUDCLNT_BUFFERFLAGS_DATA_DISCONTINUITY){filter.clear();convert.reset();}
   convert.packet((flags&AUDCLNT_BUFFERFLAGS_SILENT)?nullptr:bytes,count,[this](short x){filter.push(x);});
   if(FAILED(source->ReleaseBuffer(count))){unavailable(id);return;}
  }
 }
 void unavailable(int id){
  reset();attempted=true;
  post("referenceLost","Echo control unavailable · use headphones",id);
 }
};
