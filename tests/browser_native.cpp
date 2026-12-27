// Exercise the shipping UIA walker and selection guard in a disposable profile.
// Only accepts the fixture window. No proxy for the web document or fake UIA.
#include "../windows/host.cpp"
#include <cstdio>
static int indexOfFixture(const string& name) {
 int found=0;
 for(int i=0;i<int(Browser::snapshot.size());++i)
  if(Browser::snapshot[i].name.find(name)!=string::npos){
   if(found)return 0;
   found=i+1;
  }
 return found;
}
static void inspectFixture(IUIAutomationTreeWalker* walk,IUIAutomationElement* parent,int depth,int& left){
 Com<IUIAutomationElement> node;
 walk->GetFirstChildElement(parent,&node.p);
 while(node.p&&--left>0){
  CONTROLTYPEID kind=0;BOOL off=TRUE;BSTR name=nullptr;
  node->get_CurrentControlType(&kind);
  node->get_CurrentIsOffscreen(&off);
  node->get_CurrentName(&name);
  string label=name?utf(name):"";
  SysFreeString(name);
  if(depth<=2||kind==UIA_DocumentControlTypeId||kind==UIA_TabItemControlTypeId||label.find("SG-Fixture-")!=string::npos)
   fprintf(stderr,"depth=%d type=%d off=%d fixture=%d\n",depth,int(kind),int(off),int(label.find("SG-Fixture-")!=string::npos));
  if(depth<25&&kind!=UIA_DocumentControlTypeId)inspectFixture(walk,node.p,depth+1,left);
  IUIAutomationElement* next=nullptr;
  walk->GetNextSiblingElement(node.p,&next);
  node->Release();node.p=next;
 }
}
static void diagnose(){
 bool browser=browserWindow(bound),fixture=boundTitle.find("SG-Fixture-Home")!=string::npos;
 fprintf(stderr,"browser=%d fixture=%d visible=%d protected=%d\n",browser,fixture,region(bound,area),protectedFocus());
 if(!browser||!fixture)return;
 Browser::View view;
 bool ok=view.read(bound);
 fprintf(stderr,"read=%d scanned=%d tabs=%zu doc=%d same=%d\n",ok,360-view.budget,view.tabs.size(),int(!!view.document),same());
 Com<IUIAutomationTreeWalker> walk;Com<IUIAutomationElement> root;
 ua->get_ControlViewWalker(&walk.p);ua->ElementFromHandle(bound,&root.p);
 int left=420;
 if(walk.p&&root.p)inspectFixture(walk.p,root.p,1,left);
}
static bool readyForTest(){
 bound=target=GetForegroundWindow();
 boundTitle=title(bound);
 boundPid=processId(bound);
 if(!browserWindow(bound)||boundTitle.find("SG-Fixture-Home")==string::npos||
    !region(bound,area)||protectedFocus())return false;
 string output;
 ++ticket;
 if(!Browser::enumerate(output))return false;
 return Browser::snapshot.size()==3&&indexOfFixture("SG-Fixture-Home")&&
   indexOfFixture("SG-Fixture-Spare")&&indexOfFixture("SG-Fixture-Outlook")&&
   Browser::snapshot[indexOfFixture("SG-Fixture-Home")-1].selected;
}
static bool clickFixture(){
 Browser::View browser;
 if(!browser.read(bound)||!browser.document)return false;
 string data=controls(bound,false,false,false,browser.document.get());
 const string label="SG Fixture Preview";
 auto at=data.find(quote(label)+",");
 if(at==string::npos||data.find(quote(label),at+1)!=string::npos)return false;
 int x=0,y=0;
 if(sscanf(data.c_str()+at+quote(label).size(),",%d,%d",&x,&y)!=2)return false;
 auto pt=xy(x,y);
 AccessibleAction first,second,wrong;
 if(buttonPattern(pt,label,true,wrong,"link")){forgetInvoke();return false;}
 bool ok=Browser::unchanged()&&hit(pt)&&buttonPattern(pt,label,true,first,"button")&&
    buttonPattern(pt,label,false,second,"button")&&second.invoke.p&&Browser::unchanged()&&SUCCEEDED(second.run());
 forgetInvoke();
 return ok;
}
static bool armNow(){
 LASTINPUTINFO info{sizeof info};
 if(!GetLastInputInfo(&info))return false;
 armedAt=info.dwTime;
 return Browser::unchanged();
}
int main(){
 SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
 if(FAILED(CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED))||
    FAILED(CoCreateInstance(CLSID_CUIAutomation,nullptr,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&ua)))return 1;
 if(!interruption("hey SkyGlide stop")||!interruption("aapu")||!interruption("Hey Sky Glide, सुनना बंद करो।")||interruption("wait for the link Next")||interruption("type stop"))return 11;
 int count=0;
 while(!readyForTest()){
  if(++count>12){diagnose();printf("No matching foreground strip, tabs=%zu\n",Browser::snapshot.size());return 2;}
  Sleep(200);
 }
 int index=indexOfFixture("SG-Fixture-Outlook");
 auto label=Browser::snapshot[index-1].name;
 if(!armNow())return 3;
 bool clicked=clickFixture();
 fprintf(stderr,"UIA fixture invoke=%d\n",clicked);
 bool found=Browser::findText("Fixture heading");
 fprintf(stderr,"UIA text visible=%d\n",found);
 puts("READY");fflush(stdout);
 if(getchar()!='Y'||!armNow())return 4;
 if(Browser::selectTab(index,label))return 5;
 if(!readyForTest())return 6;
 int moved=indexOfFixture("SG-Fixture-Outlook");
 if(moved==index)return 7;
 if(!armNow()||!Browser::selectTab(moved,Browser::snapshot[moved-1].name))return 8;
 for(int i=0;i<30;++i){
  Sleep(100);
  if(GetForegroundWindow()==bound&&title(bound).find("SG-Fixture-Outlook")!=string::npos){
   puts("PASS native document, tab identity, stale approval rejected and new selection verified");
   return !found?10:clicked?0:12;
  }
 }
 return 9;
}
