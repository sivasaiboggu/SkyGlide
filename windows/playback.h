// Resolve the WASAPI ID at playback time. A disconnected headset must not
// turn private speech into loudspeaker playback.
namespace Playback {
atomic<int> generation{0};
UINT device(const string& id){
 auto expected=wide(id);
 for(UINT i=0;i<waveOutGetNumDevs();++i){
  DWORD n=0;
  auto handle=(HWAVEOUT)(UINT_PTR)i;
  if(waveOutMessage(handle,0x0812,(DWORD_PTR)&n,0)||n<2||n>32768)continue;
  vector<wchar_t> key(n/2+1);
  if(!waveOutMessage(handle,0x0811,(DWORD_PTR)key.data(),n)&&expected==key.data())return i;
 }
 return WAVE_MAPPER;
}
bool route(const string& endpoint){
 static bool pinned=false;
 if(!voice)return false;
 if(endpoint.empty()){
  if(pinned&&FAILED(voice->SetOutput(nullptr,TRUE)))return false;
  pinned=false;
  return true;
 }
 auto index=device(endpoint);
 if(index==WAVE_MAPPER)return false;
 Com<ISpMMSysAudio> speaker;
 if(FAILED(CoCreateInstance(CLSID_SpMMAudioOut,nullptr,CLSCTX_INPROC_SERVER,
     IID_ISpMMSysAudio,(void**)&speaker.p))||FAILED(speaker->SetDeviceId(index))||
    FAILED(voice->SetOutput(speaker.p,TRUE)))return false;
 pinned=true;
 return true;
}
bool replay(const string& endpoint,const string& sample,int id){
 UINT index=device(endpoint);
 if(index==WAVE_MAPPER||sample.size()>129000||sample.empty())return false;
 vector<BYTE> data(96044);
 struct Wipe{vector<BYTE>& data;~Wipe(){SecureZeroMemory(data.data(),data.size());}} wipe{data};
 DWORD n=DWORD(data.size());
 if(!CryptStringToBinaryA(sample.c_str(),DWORD(sample.size()),CRYPT_STRING_BASE64,data.data(),&n,nullptr,nullptr)||
    n!=data.size()||memcmp(data.data(),"RIFF",4)||generation!=id)return false;
 WAVEFORMATEX format{WAVE_FORMAT_PCM,1,16000,32000,2,16,0};
 HWAVEOUT out=nullptr;
 if(waveOutOpen(&out,index,&format,0,0,CALLBACK_NULL)!=MMSYSERR_NOERROR)return false;
 WAVEHDR header{};header.lpData=(LPSTR)data.data()+44;header.dwBufferLength=96000;
 bool complete=false;
 if(!waveOutPrepareHeader(out,&header,sizeof header)){
  if(id==generation&&!waveOutWrite(out,&header,sizeof header)){
   auto end=GetTickCount64()+4500;
   while(id==generation&&GetTickCount64()<end&&!(header.dwFlags&WHDR_DONE))Sleep(10);
   complete=id==generation&&(header.dwFlags&WHDR_DONE);
  }
  waveOutReset(out);
  waveOutUnprepareHeader(out,&header,sizeof header);
 }
 waveOutClose(out);
 return complete;
}
}
