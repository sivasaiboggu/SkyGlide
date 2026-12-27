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
 int count=0;
 while(!readyForTest()){
  if(++count>25){printf("No matching foreground strip, tabs=%zu\n",Browser::snapshot.size());return 2;}
  Sleep(200);
 }
 int index=indexOfFixture("SG-Fixture-Outlook");
 auto label=Browser::snapshot[index-1].name;
 if(!armNow()||!Browser::findText("Fixture heading"))return 3;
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
   return 0;
  }
 }
 return 9;
}
