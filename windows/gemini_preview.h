#include "task_progress.h"
// UI thread owns each grant. Only an explicit, single-window action turn may stage input.
namespace GeminiPreview {
wchar_t credential[]=L"SkyGlide/GeminiPreview";
int viewId=-1;
ULONGLONG expires=0,nextFrame=0;
string image;
bool voice=false,markerAllowed=false,allDisplays=false;
shared_ptr<BundledPlan::PreviewStream> active;

bool validKey(const string& key){
 return key.size()>=20&&key.size()<=200&&_strnicmp(key.c_str(),"gemini-",7)!=0&&all_of(key.begin(),key.end(),[](unsigned char c){
  return isalnum(c)||c=='_'||c=='-'||c=='.';
 });
}
string readKey(){
 PCREDENTIALW record=nullptr;
 if(!CredReadW(credential,CRED_TYPE_GENERIC,0,&record))return {};
 string key;
 if(record->CredentialBlobSize&&record->CredentialBlobSize<=200)
  key.assign((const char*)record->CredentialBlob,record->CredentialBlobSize);
 SecureZeroMemory(record->CredentialBlob,record->CredentialBlobSize);CredFree(record);
 return validKey(key)?key:string{};
}
bool saveKey(string& key){
 if(!validKey(key)){SecureZeroMemory(key.data(),key.size());return false;}
 CREDENTIALW record{};
 record.Type=CRED_TYPE_GENERIC;record.TargetName=credential;
 record.Persist=CRED_PERSIST_LOCAL_MACHINE;
 record.CredentialBlob=(LPBYTE)key.data();record.CredentialBlobSize=DWORD(key.size());
 bool saved=CredWriteW(&record,0)!=0;
 SecureZeroMemory(key.data(),key.size());return saved;
}
bool unchanged(DesktopFrames::View& view){
 return !DesktopFrames::session.key.empty()&&DesktopFrames::inspect(view)&&
        view.windows==DesktopFrames::session.windows;
}
namespace Action {void reset();extern bool enabled;}
bool task=false,quotaUsed=false;
ULONGLONG retryAt=0;
string taskGoal,taskModel;
vector<string> history;
size_t taskSteps=0,missingTargets=0;
TaskProgress progress;
void stop(){
 task=false;quotaUsed=false;retryAt=0;taskGoal.clear();taskModel.clear();history.clear();taskSteps=missingTargets=0;progress={};
 Action::reset();
 if(viewId>=0&&viewId==ticket)++ticket;
 if(allDisplays)DesktopFrames::clear();
 allDisplays=false;
 if(active)active->stop();
 active.reset();
 if(voice){++micEpoch;listening=false;meter={};}
 voice=false;viewId=-1;expires=0;markerAllowed=false;image.clear();
}
void prepare(const string& jpeg,bool desktop=false,bool execute=false){
 stop();allDisplays=desktop;Action::enabled=execute&&!desktop&&!jpeg.empty();viewId=ticket;expires=GetTickCount64()+30000;image=jpeg;
}
bool current(){
 return viewId==ticket&&bound&&bound==GetForegroundWindow()&&!locked&&
        GetTickCount64()<expires&&boundPid==processId(bound)&&same()&&!watch.hwnd&&
        !liveTicket&&!sensitiveApp(bound)&&!protectedFocus();
}
bool masks(vector<RECT>& boxes){
 if(!current()||!masksFor(bound,area,boxes))return false;
 for(HWND panel:{bar,dock}){
  RECT box{};
  if(panel&&IsWindowVisible(panel)){
   if(!GetWindowRect(panel,&box))return false;
   boxes.push_back(box);
  }
 }
 return true;
}
bool frame(){
 if(!voice||!active||GetTickCount64()<nextFrame)return false;
 if(allDisplays){
  string frame;
  if(!current()||DesktopFrames::read("next",DesktopFrames::session.key,&frame).empty()||!current())return false;
  nextFrame=GetTickCount64()+1000;
  return active->send("frame "+frame);
 }
 vector<RECT> before,after;
 if(!masks(before))return false;
 auto jpeg=capture(area,before,nullptr,1280);
 if(jpeg.empty()||!masks(after)||before.size()!=after.size()||
    !equal(before.begin(),before.end(),after.begin(),[](const RECT& a,const RECT& b){return EqualRect(&a,&b);}))return false;
 nextFrame=GetTickCount64()+1000;
 return active->send("frame "+jpeg);
}
bool coordinate(const string& s){
 return !s.empty()&&s.size()<=4&&s.find_first_not_of("0123456789")==string::npos&&atoi(s.c_str())<=1000;
}
#include "gemini_action.h"
bool dot(const string& x,const string& y){
 if(Action::enabled||!markerAllowed||!coordinate(x)||!coordinate(y)||!current())return false;
 if(allDisplays){
  DesktopFrames::View v;
  if(!unchanged(v))return false;
  auto& r=v.screen;
  POINT p{r.left+MulDiv(atoi(x.c_str()),r.right-r.left-1,1000),
          r.top+MulDiv(atoi(y.c_str()),r.bottom-r.top-1,1000)};
  for(auto& box:v.masks)if(PtInRect(&box,p))return false;
  auto h=GetAncestor(WindowFromPoint(p),GA_ROOT);
  for(size_t i=0;i<v.visible.size();++i){
   if(v.handles[i]==h&&PtInRect(&v.visible[i],p)&&current()){
    markerAllowed=false;mark(p,"circle","Preview",300);return true;
   }
  }
  return false;
 }
 POINT p{area.left+MulDiv(atoi(x.c_str()),area.right-area.left-1,1000),
         area.top+MulDiv(atoi(y.c_str()),area.bottom-area.top-1,1000)};
 vector<RECT> boxes;
 if(!masks(boxes)||!hit(p)||!current())return false;
 for(auto& box:boxes)if(PtInRect(&box,p))return false;
 markerAllowed=false;mark(p,"circle","Preview",300);return true;
}
struct Result{string seq,data;int generation,view;bool usage;};
void launch(string seq,string request,bool usage){
 auto pipe=usage?shared_ptr<BundledPlan::PreviewStream>{}:active;
 thread([seq,request=std::move(request),usage,pipe,gen=int(epoch),view=viewId]()mutable{
  auto exe=LocalVoice::path(L"SkyNotes.exe");
  auto output=BundledPlan::exchangeWithWorker(exe,L"\""+exe+L"\" --gemini-preview",
        request,gen,32768,usage?18000:75000,nullptr,false,nullptr,pipe);
  SecureZeroMemory(request.data(),request.size());
  dispatch(web,[](View,void* data){
   unique_ptr<Result> p(static_cast<Result*>(data));
   bool ok=p->generation==epoch&&!locked;
   if(!p->usage&&ok&&p->view!=viewId)ok=false;
   if(!p->usage&&ok){
    ok=active&&current();
    if(ok&&allDisplays){DesktopFrames::View view;ok=unchanged(view);}
    if(voice){++micEpoch;listening=false;meter={};voice=false;}
    active.reset();markerAllowed=ok&&!p->data.empty();
    retryAt=0;
    // Only accept the worker's fixed top-level quota response. Text inside
    // a proposal cannot grant another upload or allow an action.
    if(ok&&task&&!taskGoal.empty()&&!quotaUsed){
     const string prefix=R"json({"error": "Usage limit reached. Task paused. No retry sent.", "retryAfter": )json";
     if(p->data.compare(0,prefix.size(),prefix)==0){
      markerAllowed=false;
      const int seconds=atoi(p->data.c_str()+prefix.size());
      if(seconds>=4&&seconds<=15)retryAt=GetTickCount64()+seconds*1000;
     }
    }
   }
   if(ok&&!p->data.empty())reply(web,p->seq.c_str(),0,quote(p->data).c_str());
   else reply(web,p->seq.c_str(),1,quote(ok?"Preview unavailable. Check the Windows installation.":"Window changed or preview stopped.").c_str());
  },new Result{seq,std::move(output),gen,view,usage});
 }).detach();
}
string visibleLabels(){
 if(!browserWindow(bound))return controls(bound,false,false,true,nullptr,&area);
 Browser::View view;
 view.chromeArea=&area;
 if(!view.read(bound)||!view.document||view.ambiguousDocument)return "null";
 string list=controls(bound,false,false,true,view.document.get(),&area);
 if(list=="null"||view.chromeLabels.empty())return list;
 return list.substr(0,list.size()-1)+(list.size()>2?",":"")+view.chromeLabels+"]";
}
void handle(const char* id,vector<string>& a){
 auto done=[&](string result){reply(web,id,0,result.c_str());};
 auto bad=[&](string reason){reply(web,id,1,quote(reason).c_str());};
 const auto& op=a[2];
 if(!active&&sheet){
  if(op=="speechToken"&&a[3]=="speechOnly18BillingOff"&&!listening&&viewId<0){
   auto key=readKey();
   if(key.empty()){bad("Save a Gemini key before preparing speech.");return;}
   if(!a[4].empty()&&a[4]!="en-IN"&&a[4]!="en-US"&&a[4]!="hi-IN"&&a[4]!="te-IN"){
    SecureZeroMemory(key.data(),key.size());bad("Unsupported speech language.");return;
   }
   string request=R"({"mode":"speechToken","approved18":true,"billingOff":true,"language":)"+quote(a[4])+R"(,"key":)"+quote(key)+"}";
   SecureZeroMemory(key.data(),key.size());
   launch(id,std::move(request),true);return;
  }
  if(op=="save"){
   if(saveKey(a[3]))done("true");else bad("Check the key and Windows Credential Manager.");
   return;
  }
  if(op=="forget"){
   if(CredDeleteW(credential,CRED_TYPE_GENERIC,0)||GetLastError()==ERROR_NOT_FOUND)done("true");
   else bad("Cannot remove the credential.");
   return;
  }
  if(op=="usage"){launch(id,"{\"mode\":\"usage\"}",true);return;}
 }
 if(op=="saved"){
  auto key=readKey();bool saved=!key.empty();
  SecureZeroMemory(key.data(),key.size());
  done(saved?"true":"false");return;
 }
 if(op=="handoff"&&task&&Action::enabled&&!Action::pending&&!active&&viewId>=0&&a[3]==to_string(viewId)){
  const bool safe=current()&&Action::idle()&&same()&&!sheet;
  stop();
  if(safe)done("true");else bad("Window or input changed before handoff.");
  return;
 }
 if(op=="finish"&&!active&&viewId>=0&&a[3]==to_string(viewId)){
  stop();done("true");return;
 }
 if(sheet||a[3]!=to_string(viewId)||viewId!=ticket||!bound||!same()||
    ((op=="start"||op=="commit")&&!focus())||!current()){
  bad("Window changed or consent expired. Try again.");return;
 }
 if(op=="start"&&!active&&!markerAllowed&&!listening&&!dockTalk&&!Action::spent&&!Action::pending){
  auto mode=a[4];
  string request;
  if(mode=="demo"&&image.empty())request="{\"mode\":\"demo\"}";
  else{
   if(image.empty()||a[6]!=(allDisplays?"acceptAll18":task?"acceptTask18":Action::enabled?"acceptAction18":"accept18")||a[5].size()>2000||
      (mode!="live"&&mode!="flash"&&mode!="helium")){
    bad("Review this window and consent first.");return;
   }
   if(allDisplays){
    string checked;
    if(DesktopFrames::read("approve",DesktopFrames::session.key,&checked).empty()||!current()){
     bad("Desktop changed. Review again.");return;
    }
   }
   if(Action::enabled&&!GetLastInputInfo(&Action::consent)){bad("Cannot monitor manual input.");return;}
   auto key=readKey();
   if(key.empty()){bad("Save your Gemini preview key in Settings.");return;}
   request="{\"mode\":"+quote(mode)+",\"key\":"+quote(key)+",\"approved18\":true,\"command\":"+
           quote(a[5])+",\"image\":"+quote(image)+"}";
   SecureZeroMemory(key.data(),key.size());
   if(task){
    taskGoal=a[5];taskModel=mode;progress.observe(image);
    request.pop_back();request+=",\"history\":[]}";
   }
   voice=a[5].empty();
  }
  image.clear();expires=GetTickCount64()+76000;nextFrame=0;
  active=make_shared<BundledPlan::PreviewStream>();
  launch(id,std::move(request),false);return;
 }
 const bool retry=op=="retry"&&task&&retryAt&&GetTickCount64()>=retryAt&&!markerAllowed&&!quotaUsed&&!Action::spent&&!taskGoal.empty();
 const bool refresh=op=="refresh"&&task&&markerAllowed&&!Action::spent&&!retryAt;
 if(task&&Action::enabled&&!Action::pending&&!active&&
    ((op=="next"&&Action::spent&&!markerAllowed)||retry||refresh)){
  auto abortTask=[&](){stop();bad("Window, input or task changed. Stopped.");};
  // A trusted Resume click renews the input timestamp, not the task
  // authority. Require the same target and a fresh capture below.
  if(retry){
   if(!GetLastInputInfo(&Action::consent)){abortTask();return;}
   quotaUsed=true;retryAt=0;markerAllowed=false;
  }
  if(refresh){
   if(!Action::idle()||++missingTargets>=3){abortTask();return;}
   markerAllowed=false;
   if(history.size()==5)history.erase(history.begin());
   history.push_back("[\"click\",\"\","+to_string(++taskSteps)+",\"missing\"]");
  }
  if((history.empty()&&!retry)||a[4].empty()||a[4].size()>2000||
     (!taskGoal.empty()&&taskGoal!=a[4])||!Action::idle()){abortTask();return;}
  taskGoal=a[4];
  unmark();DwmFlush();
  vector<RECT> before,after;
  if(!masks(before)){abortTask();return;}
  auto jpeg=capture(area,before,nullptr,1280);
  if(jpeg.empty()||!masks(after)||before.size()!=after.size()||
     !equal(before.begin(),before.end(),after.begin(),[](auto& x,auto& y){return EqualRect(&x,&y);})||
     !Action::idle()||!current()){abortTask();return;}
  auto key=readKey();
  if(key.empty()){abortTask();return;}
  if(retry&&!progress.same(jpeg)){abortTask();return;}
  if(!retry&&!progress.observe(jpeg)){
   stop();bad("Three attempts returned to the same screen. Check the target or redirect the task.");return;
  }
  string recent;
  for(size_t i=history.size()>5?history.size()-5:0;i<history.size();++i){
   if(!recent.empty())recent+=",";
   recent+=history[i];
  }
  string request="{\"mode\":"+quote(taskModel)+",\"key\":"+quote(key)+",\"approved18\":true,\"command\":"+
                 quote(taskGoal)+",\"stalled\":"+to_string(progress.stalled)+",\"image\":"+quote(jpeg)+",\"history\":["+recent+"]}";
  SecureZeroMemory(key.data(),key.size());
  // A hint has no input authority. Copy only literal substrings of the
  // original user command. Never send field contents or a model suggestion.
  if(op=="next"&&!a[5].empty()&&!a[6].empty()&&taskGoal.find(a[5])!=string::npos&&taskGoal.find(a[6])!=string::npos){
   request.pop_back();
   request+=R"(,"pendingDraft":[)"+quote(a[5])+","+quote(a[6])+"]}";
  }
  Action::spent=false;expires=GetTickCount64()+76000;
  active=make_shared<BundledPlan::PreviewStream>();
  launch(id,std::move(request),false);return;
 }
 if(Action::enabled&&!active&&(op=="stage"||op=="commit"||op=="tick")){
  auto result=op=="stage"?Action::stage(a):Action::advance(op=="commit",a[4]);
  if(result.empty()){
   stop();bad("Target or input changed, or the action is unsupported. Check the window before retrying.");return;
  }
  if(op!="stage"&&result!="pending"){
   if(task){
    auto& s=*Action::pending;
    if(result!="waited")missingTargets=0;
    if(history.size()==5)history.erase(history.begin());
    history.push_back("["+quote(s.kind)+","+quote(s.kind=="type"?"":s.value)+","+
      to_string(++taskSteps)+","+quote(result)+"]");
    if(!GetLastInputInfo(&Action::consent)){stop();bad("Check input before continuing.");return;}
    expires=GetTickCount64()+30000;
   }
   Action::pending.reset();
  }
  done(op=="stage"?result:quote(result));return;
 }
 if(op=="observe"&&task&&Action::enabled&&Action::spent&&!active&&!Action::pending&&Action::idle()){
  const auto labels=visibleLabels();
  if(current()&&Action::idle()&&labels!="null")done(labels);
  else bad("Window changed before the result could be checked.");
  return;
 }
 if(op=="labels"&&markerAllowed){
  string labels;
  if(allDisplays){
   DesktopFrames::View v;
   if(!unchanged(v)){bad("Desktop changed.");return;}
   labels="[";
   for(auto h:v.handles){
    auto list=controls(h,false,false,true,nullptr,&v.screen);
    if(list=="null"||labels.size()+list.size()>256000){bad("Cannot verify controls.");return;}
    if(list.size()>2){
     if(labels.size()>1)labels+=",";
     labels+=list.substr(1,list.size()-2);
    }
   }
   labels+="]";
  }else labels=visibleLabels();
  if(current()&&labels!="null")done(labels);else bad("Cannot verify visible controls.");
  return;
 }
 if(op=="dot"&&dot(a[4],a[5])){done("true");return;}
 if(voice&&active){
  if(op=="listen"&&!listening&&!nextFrame){
   int generation=++micEpoch;checkEpoch=-1;listening=true;
   nextFrame=GetTickCount64()+1000;
   thread(mic,generation,false,a[4],true,"realtime","geminiTurn",false).detach();
   done("true");return;
  }
  if(listening&&op=="frame"&&frame()){done("true");return;}
  if(listening&&op=="end"&&active->send("end")){
   ++micEpoch;listening=false;meter={};voice=false;done("true");return;
  }
 }
 bad("Target unavailable. Nothing marked.");
}
}
