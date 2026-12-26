// The loopback companion manages settings only. It has no input or capture routes.
#include "settings_page.h"
struct Prefs{string provider="basic",model="",flags="000000",key="";};
Prefs prefs;
mutex prefsMutex;
const wchar_t* reg=L"Software\\GlideCue";
bool hosted(const string& provider){auto t=Endpoints::chat(provider);return t&&!t.local;}
// Read a key only for its selected host, under the same lock as the check.
// In particular the OpenAI speech route must never receive a Gemini key.
string providerKey(const string& provider){
 lock_guard<mutex> lock(prefsMutex);
 return prefs.provider==provider?prefs.key:"";
}
string configJSON(){
 lock_guard<mutex> lock(prefsMutex);
 return "{\"provider\":"+quote(prefs.provider)+",\"model\":"+quote(prefs.model)+",\"flags\":"+quote(prefs.flags)+",\"hasKey\":"+(prefs.key.empty()?"false":"true")+"}";
}
bool validPrefs(const Prefs& p){
 if(p.flags.size()!=6||p.flags.find_first_not_of("01")!=string::npos)return false;
 if(p.provider!="basic"&&!Endpoints::chat(p.provider))return false;
 if(p.provider!="basic"&&(p.model.empty()||p.model.size()>100))return false;
 for(unsigned char c:p.model)if(!isalnum(c)&&string("_.:-/").find(c)==string::npos)return false;
 if(hosted(p.provider)&&((p.provider!="router"&&!Endpoints::custom(p.provider)&&p.model.find('/')!=string::npos)||p.model=="."||p.model.find("..")!=string::npos))return false;
 if(p.provider=="gemini"&&p.model.rfind("gemini-",0)!=0)return false;
 if(p.provider=="claude"&&p.model.rfind("claude-",0)!=0)return false;
 if(p.provider=="cloud"&&(p.model.rfind("gemini",0)==0||p.model.rfind("claude-",0)==0))return false;
 if(!hosted(p.provider)&&!p.key.empty())return false;
 if(p.key.size()>512)return false;
 for(unsigned char c:p.key)if(c<33||c>126)return false;
 return true;
}
wchar_t credentialName[]=L"SkyGlide/Model";
bool syncKey(const Prefs& p){
 if(!hosted(p.provider)||p.flags[5]!='1'||p.key.empty()){
  return CredDeleteW(credentialName,CRED_TYPE_GENERIC,0)||GetLastError()==ERROR_NOT_FOUND;
 }
 auto owner=wide(p.provider);
 CREDENTIALW record{};
 record.Type=CRED_TYPE_GENERIC;
 record.TargetName=credentialName;
 record.Persist=CRED_PERSIST_LOCAL_MACHINE;
 record.UserName=owner.data();
 record.CredentialBlobSize=DWORD(p.key.size());
 record.CredentialBlob=(LPBYTE)p.key.data();
 return CredWriteW(&record,0)!=0;
}
bool writeConfig(Prefs p){
 lock_guard<mutex> lock(prefsMutex);
 string raw=p.provider+"\n"+p.model+"\n"+p.flags+"\n";
 DATA_BLOB in{DWORD(raw.size()),(BYTE*)raw.data()},out{};
 if(!CryptProtectData(&in,L"SkyGlide",nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out))return false;
 bool ok=syncKey(p);
 if(ok&&RegSetKeyValueW(HKEY_CURRENT_USER,reg,L"Settings",REG_BINARY,out.pbData,out.cbData)!=ERROR_SUCCESS){
  syncKey(prefs);
  ok=false;
 }
 LocalFree(out.pbData);
 if(ok)prefs=p;
 return ok;
}
void readConfig(){
 BYTE data[4096];DWORD n=sizeof data;
 if(RegGetValueW(HKEY_CURRENT_USER,reg,L"Settings",RRF_RT_REG_BINARY,nullptr,data,&n))return;
 DATA_BLOB in{n,data},out{};
 if(!CryptUnprotectData(&in,nullptr,nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out))return;
 string raw((char*)out.pbData,out.cbData);SecureZeroMemory(out.pbData,out.cbData);LocalFree(out.pbData);
 istringstream s(raw);Prefs p;
 if(!getline(s,p.provider)||!getline(s,p.model)||!getline(s,p.flags)||!validPrefs(p))return;
 if(hosted(p.provider)){
  if(p.flags[5]!='1')return;
  if(getline(s,p.key)&&!p.key.empty()){
   // One-time migration of the encrypted RC40 settings, only after a valid read.
   if(validPrefs(p))writeConfig(p);
   return;
  }
  PCREDENTIALW record=nullptr;
  if(!CredReadW(credentialName,CRED_TYPE_GENERIC,0,&record))return;
  if(record->UserName&&wide(p.provider)==record->UserName&&record->CredentialBlobSize&&record->CredentialBlobSize<=512)
   p.key.assign((char*)record->CredentialBlob,record->CredentialBlobSize);
  if(record->CredentialBlobSize)SecureZeroMemory(record->CredentialBlob,record->CredentialBlobSize);
  CredFree(record);
  if(p.key.empty()||!validPrefs(p))return;
 }
 prefs=p;
}
string probe(Prefs p){
 if(p.provider=="basic")return "Offline controls are available. No service is required.";
 bool local=p.provider=="local",gemini=p.provider=="gemini",studio=p.provider=="studio",claude=p.provider=="claude";
 Handle s{WinHttpOpen(L"SkyGlide/0.12",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
 if(!s.h)return "Network unavailable.";
 WinHttpSetTimeouts(s.h,3000,3000,5000,7000);
 auto target=Endpoints::chat(p.provider);
 if(!target)return "Invalid endpoint.";
 Handle c{WinHttpConnect(s.h,wide(target.host).c_str(),target.port,0)};
 bool catalog=studio||p.provider=="deepseek"||p.provider=="router"||bool(Endpoints::custom(p.provider));
 wstring path=catalog?wide(target.base+"/models"):local?L"/api/show":(gemini?L"/v1beta/models/":L"/v1/models/")+wide(p.model);
 Handle r{WinHttpOpenRequest(c.h,local?L"POST":L"GET",path.c_str(),nullptr,nullptr,nullptr,target.local?0:WINHTTP_FLAG_SECURE)};
 DWORD policy=WINHTTP_OPTION_REDIRECT_POLICY_NEVER;
 wstring header=target.local?L"Content-Type: application/json\r\n":(claude?L"anthropic-version: 2023-06-01\r\nx-api-key: ":gemini?L"x-goog-api-key: ":L"Authorization: Bearer ")+wide(p.key)+L"\r\n";
 string data=local?"{\"model\":"+quote(p.model)+"}":"";
 if(!r.h||!WinHttpSetOption(r.h,WINHTTP_OPTION_REDIRECT_POLICY,&policy,sizeof policy)||
 !WinHttpSendRequest(r.h,header.c_str(),-1,data.empty()?nullptr:data.data(),data.size(),data.size(),0)||!WinHttpReceiveResponse(r.h,0))
 return studio?"Start the LM Studio server on port 1234.":local?"Ollama is not responding on port 11434.":"Could not reach the selected provider.";
 DWORD status=0,len=sizeof status;
 WinHttpQueryHeaders(r.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&status,&len,nullptr);
 if(status==200&&studio)return "LM Studio reachable. Check your loaded model ID.";
 if(status==200&&catalog)return "Model list reachable. Confirm the model ID and access with the provider.";
 if(status==200)return "Model found. Vision support was not tested.";
 if(status==401||status==403)return "Access denied. Check the key and permissions.";
 if(status==404)return "Model not found. Check its name or install it locally.";
 return "Connection check returned HTTP "+to_string(status)+".";
}
// A pull can take minutes. Keep settings and the desktop responsive.
atomic<int> pullState{0};
string localInstall(string body){
 MEMORYSTATUSEX info{sizeof info};GlobalMemoryStatusEx(&info);
 int ram=int((info.ullTotalPhys+(1ULL<<29))>>30);
 string model=ram>=16?"qwen2.5vl:7b":"qwen2.5vl:3b";
 if(body=="install|"+model){
  int state=pullState.load();
  if(state!=1&&pullState.compare_exchange_strong(state,1)){
   thread([model](){
    Handle ses{WinHttpOpen(L"SkyGlide/0.12",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
    WinHttpSetTimeouts(ses.h,3000,3000,5000,120000);
    Handle conn{WinHttpConnect(ses.h,L"127.0.0.1",11434,0)};
    Handle req{WinHttpOpenRequest(conn.h,L"POST",L"/api/pull",nullptr,nullptr,nullptr,0)};
    DWORD policy=WINHTTP_OPTION_REDIRECT_POLICY_NEVER,status=0,n=sizeof status;
    string data="{\"model\":"+quote(model)+",\"stream\":true}";
    struct Finish { ~Finish(){if(pullState==1)pullState=-1;} } finish;
    if(!req.h||!WinHttpSetOption(req.h,WINHTTP_OPTION_REDIRECT_POLICY,&policy,sizeof policy)||
       !WinHttpSendRequest(req.h,L"Content-Type: application/json\r\n",-1,data.data(),data.size(),data.size(),0)||
       !WinHttpReceiveResponse(req.h,0)||!WinHttpQueryHeaders(req.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&status,&n,nullptr)||status!=200)return;
    string tail;char buffer[4096];auto start=GetTickCount64();
    while(GetTickCount64()-start<3600000&&WinHttpReadData(req.h,buffer,sizeof buffer,&n)){
     if(!n){
      if(tail.find("\"status\":\"success\"")!=string::npos)pullState=2;
      return;
     }
     tail.append(buffer,n);
     if(tail.size()>8192)tail.erase(0,tail.size()-4096);
    }
   }).detach();
  }
 }
 return "{\"ram\":"+to_string(ram)+",\"model\":"+quote(model)+",\"state\":"+to_string(pullState.load())+"}";
}
string settingRequest(string body){
 if(body=="hardware"||body.rfind("install|",0)==0)return localInstall(body);
 if(body=="read")return configJSON();
 if(body=="health"){
 // Only report availability. Never start recording or capture the desktop.
 auto flag=[](bool b)->string{return b?"true":"false";};
 return "{\"audio\":"+flag(waveInGetNumDevs()>0)+",\"voice\":"+flag(voice!=nullptr)+
 ",\"automation\":"+flag(ua!=nullptr)+",\"dock\":"+flag(dock!=nullptr)+
 ",\"keys\":["+flag(hotkeys[0])+","+flag(hotkeys[1])+","+flag(hotkeys[2])+","+flag(hotkeys[3])+"]}";
 }
 if(count(body.begin(),body.end(),'|')!=5)return quote("Invalid settings.");
 auto f=unpack("[\""+body+"\"]");
 if(f[5]!="keep"||(f[0]!="test"&&f[0]!="save"))return quote("Invalid settings.");
 Prefs p{f[1],f[2],f[3],f[4]};
 if(!hosted(p.provider))p.key="";
 else if(p.key.empty()&&f[5]=="keep")p.key=providerKey(p.provider);
 if(p.provider!="cloud"&&p.flags.size()==6)p.flags[3]='0';
 if(!validPrefs(p))return quote("Check the model name and API key.");
 if(hosted(p.provider)&&p.key.empty())return quote(p.provider=="cloud"?"Enter an OpenAI API key.":p.provider=="claude"?"Enter a Claude API key.":p.provider=="gemini"?"Enter a Gemini API key.":"Enter the key for this provider.");
 if(f[0]=="test")return quote(probe(p));
 if(!writeConfig(p))return quote("Windows could not save these settings.");
 PostMessage(bar,WM_APP+45,0,0);
 return configJSON();
}
#include "live_voice.h"
atomic<unsigned> pageEpoch{0};
void revokeLiveVoice(unsigned id){
 unsigned active=id;
 if(id && LiveVoice::active.compare_exchange_strong(active,0)){unsigned gen=id;pageEpoch.compare_exchange_strong(gen,id+1);PostMessageW(bar,WM_APP+46,0,0);}
}
void revokeLiveVoice(){revokeLiveVoice(LiveVoice::active.load());}
#include "loopback_page.h"
bool launchSettings(bool liveVoice=false){
 static bool started=[](){WSADATA w;return WSAStartup(MAKEWORD(2,2),&w)==0;}();
 if(!started)return false;
 SOCKET server=socket(AF_INET,SOCK_STREAM,IPPROTO_TCP);if(server==INVALID_SOCKET)return false;
 BOOL exclusive=TRUE;setsockopt(server,SOL_SOCKET,SO_EXCLUSIVEADDRUSE,(char*)&exclusive,sizeof exclusive);
 sockaddr_in addr{};addr.sin_family=AF_INET;addr.sin_addr.s_addr=htonl(INADDR_LOOPBACK);int len=sizeof addr;
 if(::bind(server,(sockaddr*)&addr,len)||getsockname(server,(sockaddr*)&addr,&len)||listen(server,6)){closesocket(server);return false;}
 string host="127.0.0.1:"+to_string(ntohs(addr.sin_port));
 GUID nonce{};if(FAILED(CoCreateGuid(&nonce))){closesocket(server);return false;}
 string secret=b64((BYTE*)&nonce,sizeof nonce);
 unsigned id=++pageEpoch;LiveVoice::active=liveVoice?id:0;
 thread([server,host,secret,id,liveVoice](){
 struct Requests{atomic<bool> claimed{false};atomic<unsigned> pending{0};};
 auto requests=make_shared<Requests>();
 auto end=GetTickCount64()+(liveVoice?3:15)*60*1000;
 while(id==pageEpoch&&GetTickCount64()<end){
 fd_set set;FD_ZERO(&set);FD_SET(server,&set);timeval timeout{1,0};
 if(select(0,&set,nullptr,nullptr,&timeout)<=0)continue;
 SOCKET s=accept(server,nullptr,nullptr);if(s==INVALID_SOCKET)break;
 if(id!=pageEpoch){closesocket(s);continue;}
 if(liveVoice){
  // A slow upstream SDP exchange must not block Stop or the heartbeat.
  // Each request has a bounded size/time; cap concurrent workers per invitation.
  if(requests->pending.fetch_add(1)>=4){--requests->pending;closesocket(s);continue;}
  try{thread([s,host,secret,id,end,requests](){
   if(id==pageEpoch)servePage(s,host,secret,id,end,true,requests->claimed);
   closesocket(s);--requests->pending;
  }).detach();}catch(...){--requests->pending;closesocket(s);}
 }else{servePage(s,host,secret,id,end,false,requests->claimed);closesocket(s);}
 }
 closesocket(server);if(liveVoice){unsigned expected=id;if(LiveVoice::active.compare_exchange_strong(expected,0))PostMessageW(bar,WM_APP+46,0,0);}
 }).detach();
 wstring url=wide("http://"+host+"/#"+secret);
 bool ok=(INT_PTR)ShellExecuteW(bar,L"open",url.c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32;
 if(!ok){++pageEpoch;if(liveVoice)LiveVoice::active=0;}
 return ok;
}

// Separate from connection secrets. The browser settings server never exposes
// this value. The embedded client validates each saved step again on load.
bool savePersonal(string value){
 if(value.size()>16384)return false;
 if(value.empty()){
  auto result=RegDeleteKeyValueW(HKEY_CURRENT_USER,reg,L"Personal");
  return result==ERROR_SUCCESS||result==ERROR_FILE_NOT_FOUND;
 }
 DATA_BLOB in{DWORD(value.size()),(BYTE*)value.data()},out{};
 if(!CryptProtectData(&in,L"SkyGlide routines",nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out))return false;
 auto result=RegSetKeyValueW(HKEY_CURRENT_USER,reg,L"Personal",REG_BINARY,out.pbData,out.cbData);
 LocalFree(out.pbData);return result==ERROR_SUCCESS;
}
string personal(){
 BYTE bytes[20000];DWORD size=sizeof bytes;
 if(RegGetValueW(HKEY_CURRENT_USER,reg,L"Personal",RRF_RT_REG_BINARY,nullptr,bytes,&size))return "";
 DATA_BLOB in{size,bytes},out{};
 if(!CryptUnprotectData(&in,nullptr,nullptr,nullptr,nullptr,CRYPTPROTECT_UI_FORBIDDEN,&out))return "";
 string data((char*)out.pbData,out.cbData);
 SecureZeroMemory(out.pbData,out.cbData);LocalFree(out.pbData);
 return data;
}
