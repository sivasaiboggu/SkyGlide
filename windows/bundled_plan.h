// Isolated, installed CPU classifier. Only the limited navigation enum leaves
// the worker; the review pane rechecks every returned step against the request.
namespace BundledPlan {
constexpr ULONGLONG modelSize=491400032;
constexpr wchar_t modelFile[]=L"qwen2.5-0.5b-instruct-q4_k_m.gguf";
struct Handle {
 HANDLE h=nullptr;
 ~Handle(){reset();}
 void reset(){if(h&&h!=INVALID_HANDLE_VALUE)CloseHandle(h);h=nullptr;}
};
struct ChildAttributes {
 LPPROC_THREAD_ATTRIBUTE_LIST list=nullptr;
 vector<unsigned char> storage;
 ~ChildAttributes(){if(list)DeleteProcThreadAttributeList(list);}
 bool allow(HANDLE* handles,size_t bytes){
  SIZE_T size=0;
  InitializeProcThreadAttributeList(nullptr,1,0,&size);
  if(!size)return false;
  storage.resize(size);
  auto attr=reinterpret_cast<LPPROC_THREAD_ATTRIBUTE_LIST>(storage.data());
  if(!InitializeProcThreadAttributeList(attr,1,0,&size))return false;
  list=attr;
  return UpdateProcThreadAttribute(list,0,PROC_THREAD_ATTRIBUTE_HANDLE_LIST,handles,bytes,nullptr,nullptr);
 }
};
bool installed(){
 if(!IsProcessorFeaturePresent(PF_AVX2_INSTRUCTIONS_AVAILABLE))return false;
 WIN32_FILE_ATTRIBUTE_DATA a{},m{};
 return GetFileAttributesExW(LocalVoice::path(L"SkyPlan.exe").c_str(),GetFileExInfoStandard,&a)&&
   !(a.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY)&&
   GetFileAttributesExW(LocalVoice::path(modelFile).c_str(),GetFileExInfoStandard,&m)&&
   !(m.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY)&&!m.nFileSizeHigh&&m.nFileSizeLow==modelSize;
}
mutex flight;
// Run an installed helper in a kill-on-close job with only two inherited pipes.
struct WindowWorker {
 HWND window;
 DWORD pid;
 wstring directory;
 vector<wchar_t> environment;
 bool current() const {
  DWORD observed=0;
  return window&&GetForegroundWindow()==window&&GetWindowThreadProcessId(window,&observed)&&observed==pid;
 }
};
// The pair worker is scoped to a visible, revocable session. Its pipes
// transport bounded control records only. Nothing is persisted.
struct Link {
 atomic<bool> closed{false};
 mutex lock;
 vector<string> pending;
 bool send(string line){
  if(closed||line.empty()||line.size()>64||line.find_first_of("\r\n")!=string::npos)return false;
  lock_guard<mutex> guard(lock);
  if(pending.size()>=8)return false;
  pending.push_back(line+"\n");return true;
 }
 bool flush(HANDLE pipe){
  vector<string> batch;
  {lock_guard<mutex> guard(lock);batch.swap(pending);}
  for(auto& line:batch){
   DWORD n=0;
   if(closed||!WriteFile(pipe,line.data(),DWORD(line.size()),&n,nullptr)||n!=line.size())return false;
  }
  return true;
 }
};
shared_ptr<Link> link;
void disconnect(){
 if(link)link->closed=true;
 link.reset();
}
void notifyLink(shared_ptr<Link> source,string text){
 struct Notice{shared_ptr<Link> owner;string data;};
 dispatch(web,[](View,void* raw){
  unique_ptr<Notice> n((Notice*)raw);
  if(link!=n->owner||locked)return;
  if(n->data=="closed")disconnect();
  event("link",n->data);
 },new Notice{source,text});
}
// Bounded, one-way media pipe. Cancellation also unblocks a stalled WriteFile.
struct PreviewStream {
 mutex guard;
 vector<string> pending;
 Handle jobCopy;
 bool stopped=false,ready=false;
 bool attach(HANDLE job){
  lock_guard<mutex> lock(guard);
  return !stopped&&DuplicateHandle(GetCurrentProcess(),job,GetCurrentProcess(),&jobCopy.h,
                                   JOB_OBJECT_TERMINATE,FALSE,0);
 }
 void stop(){
  lock_guard<mutex> lock(guard);
  stopped=true;pending.clear();
  if(jobCopy.h)TerminateJobObject(jobCopy.h,1);
  jobCopy.reset();
 }
 bool send(string data){
  lock_guard<mutex> lock(guard);
  if(stopped||pending.size()>=28)return false;
  pending.push_back(std::move(data));return true;
 }
 bool flush(HANDLE pipe){
  vector<string> queue;
  {
   lock_guard<mutex> lock(guard);
   if(stopped)return false;
   queue.swap(pending);
  }
  for(auto& line:queue){
   line+='\n';DWORD written=0;
   if(!WriteFile(pipe,line.data(),DWORD(line.size()),&written,nullptr)||written!=line.size())return false;
  }
  return true;
 }
};
string exchangeWithWorker(const wstring& exe,wstring args,const string& request,int gen,
                          size_t cap,ULONGLONG timeout,WindowWorker* external=nullptr,bool phone=false,shared_ptr<Link> peer=nullptr,
                          shared_ptr<PreviewStream> preview=nullptr){
 SECURITY_ATTRIBUTES security{sizeof(security),nullptr,TRUE};
 Handle childIn,parentIn,parentOut,childOut,job,process,primary;
 if(!CreatePipe(&childIn.h,&parentIn.h,&security,0)||
    !CreatePipe(&parentOut.h,&childOut.h,&security,0)||
    !SetHandleInformation(parentIn.h,HANDLE_FLAG_INHERIT,0)||
    !SetHandleInformation(parentOut.h,HANDLE_FLAG_INHERIT,0))return {};
 ChildAttributes attributes;
 HANDLE pass[]={childIn.h,childOut.h};
 if(!attributes.allow(pass,sizeof pass))return {};
 job.h=CreateJobObjectW(nullptr,nullptr);
 if(!job.h)return {};
 JOBOBJECT_EXTENDED_LIMIT_INFORMATION limits{};
 limits.BasicLimitInformation.LimitFlags=JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
 if(!SetInformationJobObject(job.h,JobObjectExtendedLimitInformation,&limits,sizeof limits))return {};
 STARTUPINFOEXW startup{};
 startup.StartupInfo.cb=sizeof(startup);
 startup.StartupInfo.dwFlags=STARTF_USESTDHANDLES;
 startup.StartupInfo.hStdInput=childIn.h;
 startup.StartupInfo.hStdOutput=startup.StartupInfo.hStdError=childOut.h;
 startup.lpAttributeList=attributes.list;
 PROCESS_INFORMATION child{};
 if(!CreateProcessW(exe.c_str(),args.data(),nullptr,nullptr,TRUE,
   CREATE_NO_WINDOW|CREATE_SUSPENDED|EXTENDED_STARTUPINFO_PRESENT|CREATE_UNICODE_ENVIRONMENT,
   external?external->environment.data():nullptr,external?external->directory.c_str():nullptr,&startup.StartupInfo,&child))return {};
 process.h=child.hProcess;primary.h=child.hThread;
 if(!AssignProcessToJobObject(job.h,process.h)){
  TerminateProcess(process.h,1);return {};
 }
 if(preview&&!preview->attach(job.h))return {};
 if((external&&!external->current())||(gen!=-1&&gen!=epoch)||ResumeThread(primary.h)==DWORD(-1))return {};
 childIn.reset();childOut.reset();
 DWORD count=0;
 auto line=request+"\n";
 if(!peer){
  if(!WriteFile(parentIn.h,line.data(),DWORD(line.size()),&count,nullptr)||count!=line.size())return {};
  if(preview)SecureZeroMemory(line.data(),line.size());
  else parentIn.reset();
 }
 string output;
 const auto until=GetTickCount64()+timeout;
 // Only fixed public maintenance requests outlive a command cancellation.
 while((gen==-1||gen==epoch)&&GetTickCount64()<until){
  if(external&&!external->current())return {};
  if(preview&&!preview->flush(parentIn.h))return {};
  if(peer&&(peer->closed||!peer->flush(parentIn.h)))return {};
  DWORD available=0;
  if(PeekNamedPipe(parentOut.h,nullptr,0,nullptr,&available,nullptr)&&available){
   if(output.size()+available>cap)return {};
   char chunk[4096];
   if(!ReadFile(parentOut.h,chunk,min<DWORD>(available,4096),&count,nullptr))return {};
   output.append(chunk,count);
   if(preview&&!preview->ready&&output.rfind("ready\n",0)==0){
    preview->ready=true;output.erase(0,6);
    dispatch(web,[](View,void* data){
     unique_ptr<int> generation(static_cast<int*>(data));
     if(*generation==epoch&&!locked)event("geminiReady");
    },new int(gen));
   }
   if(peer){
    size_t end;
    while((end=output.find('\n'))!=string::npos){
     if(end>185)return {};
     notifyLink(peer,output.substr(0,end));
     output.erase(0,end+1);
    }
    continue;
   }
   if(phone&&output.rfind("SG1|",0)==0&&output.find('\n')!=string::npos){
    size_t end=output.find('\n');
    if(end>180)return {};
    auto qr=new pair<int,string>(gen,output.substr(0,end));
    dispatch(web,[](View,void* data){
     unique_ptr<pair<int,string>> code((pair<int,string>*)data);
     if(code->first==epoch&&!locked)event("phoneQr",code->second);
    },qr);
    output.erase(0,end+1);phone=false;
   }
   continue;
  }
  const DWORD wait=WaitForSingleObject(process.h,25);
  if(wait==WAIT_OBJECT_0){
   // The child might have written between the peek and the exit.
   if(PeekNamedPipe(parentOut.h,nullptr,0,nullptr,&available,nullptr)&&available)continue;
   DWORD code=1;
   if((gen!=-1&&gen!=epoch)||!GetExitCodeProcess(process.h,&code)||code||output.empty())return {};
   if(external){
    // Never expose process logs or stderr to the web UI. The last complete
    // JSON line with a status is the result. It is display data only.
    istringstream lines(output);
    string line,result;
    while(getline(lines,line)){
     if(!line.empty()&&line.back()=='\r')line.pop_back();
     if(line.size()<=131072&&!line.empty()&&line.front()=='{'&&line.back()=='}'&&
        line.find("\"status\"")!=string::npos)result=line;
    }
    return result;
   }
   if(output.front()!='{'||output.back()!='}')return {};
   return output;
  }
  if(wait!=WAIT_TIMEOUT)return {};
 }
 return {};
}
string classify(const string& request,int clauses,int gen){
 unique_lock<mutex> one(flight,try_to_lock);
 if(!one.owns_lock()||gen!=epoch||clauses<1||clauses>4||!LocalPlan::valid(request)||!installed())return {};
 auto exe=LocalVoice::path(L"SkyPlan.exe"),model=LocalVoice::path(modelFile);
 // Send the user's utterance through stdin, never as an argument or on disk.
 wstring args=L"\""+exe+L"\" \""+model+L"\" "+to_wstring(clauses);
 auto output=exchangeWithWorker(exe,args,request,gen,128,18000);
 if(output.empty())return {};
   return "{\"done\":true,\"message\":{\"content\":"+quote(output)+"}}";
}
}
