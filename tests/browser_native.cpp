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
// Exercise the same document-only edit lookup, role proof, empty check
// and UI Automation value provider as the named draft path.
static bool searchDraftFixture(){
 Browser::View browser;
 if(!browser.read(bound)||!browser.document)return false;
 auto data=controls(bound,false,true,false,browser.document.get());
 const string label="Search box";
 auto at=data.find(quote(label)+",");
 fprintf(stderr,"edit discovery bytes=%zu match=%d protected=%d\n",data.size(),int(at!=string::npos),int(data.find("Secret fixture")!=string::npos));
 if(at==string::npos||data.find(quote(label),at+1)!=string::npos||data.find("Secret fixture")!=string::npos)return false;
 int x=0,y=0;
 if(sscanf(data.c_str()+at+quote(label).size(),",%d,%d",&x,&y)!=2)return false;
 auto pt=xy(x,y);
 AccessibleAction first,second;
 bool foreground=Browser::unchanged()&&hit(pt);
 bool reviewed=foreground&&buttonPattern(pt,label,true,first,"field");
 bool fresh=reviewed&&buttonPattern(pt,label,false,second,"field")&&second.field.p;
 bool ok=fresh&&Browser::unchanged()&&SUCCEEDED(second.run());
 fprintf(stderr,"edit foreground=%d reviewed=%d fresh=%d focus=%d\n",int(foreground),int(reviewed),int(fresh),int(ok));
 forgetInvoke();
 if(!ok)return false;
 for(int i=0;i<20;i++){
  Sleep(40);
  Com<IUIAutomationElement> focused;
  Com<IUIAutomationValuePattern> edit;
  BOOL sameField=FALSE;
  if(!Browser::unchanged()){fprintf(stderr,"edit interrupted\n");return false;}
  if(FAILED(ua->GetFocusedElement(&focused.p))||!focused.p||
      FAILED(ua->CompareElements(focused.p,second.field.p,&sameField))||!sameField||
      !emptyField(focused.p,edit,"search box")){
   if(!i||i==19)fprintf(stderr,"edit focused=%d same=%d writable=%d\n",int(!!focused.p),int(sameField),int(!!edit.p));
   continue;
  }
  BSTR draft=SysAllocString(L"Red and Blue");
  bool written=draft&&Browser::unchanged()&&SUCCEEDED(edit->SetValue(draft));
  SysFreeString(draft);
  bool verified=written&&verifyFieldValue(focused.p,edit.p,L"Red and Blue");
  fprintf(stderr,"edit write=%d verified=%d\n",int(written),int(verified));
  Com<IUIAutomationValuePattern> occupied;
  return verified&&!emptyField(focused.p,occupied,"search box");
 }
 return false;
}
// Real UI Automation, fictional form. Try a fresh label on each run.
// The harness independently checks the resulting DOM and untouched controls.
static bool namedFixture(){
 namespace A=GeminiPreview::Action;
 const char* raw=getenv("SKYGLIDE_EDIT_FIXTURE");
 if(!raw||strlen(raw)!=8||strspn(raw,"abcdefghjkmnpqrstuvwxyz")!=8)return false;
 const string name=string("Section ")+raw;
 vector<string> args(12);args[4]="type";args[5]=args[6]="0";args[7]="North Trail";
 auto stage=[&](const string& field){
  GeminiPreview::prepare("fixture",false,true);
  GeminiPreview::markerAllowed=true;GeminiPreview::task=true;
  GeminiPreview::taskGoal="Fill "+quote(field)+" with "+quote(args[7]);
  args[8]=field;
  return GetLastInputInfo(&A::consent)&&!A::stage(args).empty();
 };
 if(stage("Duplicate")||stage("Secret fixture")||stage("Missing")||stage("Search box"))return false;
 if(!stage(name)){fprintf(stderr,"Cannot stage unique document draft\n");return false;}
 GeminiPreview::stop();
 if(!A::advance(true,"routine").empty()||!stage(name))return false;
 string result=A::advance(true,"routine");
 for(int i=0;i<50&&result=="pending";i++){Sleep(25);result=A::advance(false,"");}
 const bool ok=result=="verified"&&A::advance(true,"routine").empty()&&!stage(name);
 GeminiPreview::stop();
 fprintf(stderr,"Named edit verified and second use refused=%d\n",int(ok));
 return ok;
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
// Run only on the hosted disposable runner. The file has already been checked
// for the exact launcher PID, test name, editor, empty document and caret.
static bool clipboardProbe(HWND edit){
 namespace A=GeminiPreview::Action;
 boundPid=processId(bound);boundTitle=title(bound);
 if(!region(bound,area))return false;
 bar=CreateWindowW(L"STATIC",L"SG clipboard owner",WS_POPUP,0,0,1,1,nullptr,nullptr,GetModuleHandleW(nullptr),nullptr);
 if(!bar)return false;
 // Seed and read back a plain-text sentinel independently of the paste.
 auto write=[](const wstring& value){
  if(!OpenClipboard(bar))return false;
  auto bytes=(value.size()+1)*sizeof(wchar_t);
  auto data=GlobalAlloc(GMEM_MOVEABLE,bytes);
  auto ptr=data?GlobalLock(data):nullptr;
  if(ptr){memcpy(ptr,value.c_str(),bytes);GlobalUnlock(data);}
  bool ok=ptr&&EmptyClipboard()&&SetClipboardData(CF_UNICODETEXT,data);
  if(!ok&&data)GlobalFree(data);
  CloseClipboard();return ok;
 };
 auto matches=[](const wstring& expected){
  if(!OpenClipboard(bar))return false;
  auto data=GetClipboardData(CF_UNICODETEXT);
  auto ptr=data?(const wchar_t*)GlobalLock(data):nullptr;
  bool ok=ptr&&expected==ptr;
  if(ptr)GlobalUnlock(data);
  CloseClipboard();return ok;
 };
 A::Clipboard scratch;
 if(!write(L"first")||!scratch.begin(L"scratch")||!scratch.owns()||!matches(L"scratch")||
    !scratch.restore()||!matches(L"first")){fprintf(stderr,"Clipboard round trip failed\n");return false;}
 if(!scratch.begin(L"scratch")||!write(L"new copy")||scratch.owns()||!scratch.restore()||
    !matches(L"new copy")){fprintf(stderr,"Clipboard replacement failed\n");return false;}
 fprintf(stderr,"PASS clipboard restore and newer copy preserved\n");
 GeminiPreview::prepare("fixture",false,true);
 GeminiPreview::markerAllowed=true;
 vector<string> a(12);a[4]="type";a[5]=a[6]="0";a[7]="SkyGlide typed fixture";
 bool staged=GetLastInputInfo(&A::consent)&&!A::stage(a).empty();
 bool verified=staged&&A::advance(true,"routine")=="verified";
 bool okay=verified&&A::advance(true,"routine").empty()&&matches(L"new copy");
 fprintf(stderr,"Notepad staged=%d current=%d committed=%d verified=%d restored=%d\n",int(staged),
   int(GeminiPreview::current()),int(A::spent),int(verified),int(matches(L"new copy")));
 GeminiPreview::stop();
 DestroyWindow(bar);bar=nullptr;
 DWORD_PTR result=0,length=0;
 if(!okay||!SendMessageTimeoutW(edit,WM_UNDO,0,0,SMTO_ABORTIFHUNG|SMTO_BLOCK,500,&result)||
    !Notepad::length(edit,length)||length)return false;
 puts("PASS native clipboard paste and exact readback on a disposable blank Notepad");
 return true;
}
// Require the exact disposable Notepad launched by the test. A user's
// existing document can never satisfy both the process and file checks.
static int blankEditor(DWORD process,const string& text="Review issues. Then, close tab.",const string& preview=""){
 for(int attempt=0;attempt<40;attempt++){
  Sleep(125);
  bound=target=GetForegroundWindow();
  if(processId(target)!=process||!Notepad::officialApp(target)||
     title(target).find("SkyGlide-Blank-Fixture")==string::npos)continue;
  if(!preview.empty()){
   boundPid=process;
   if(!region(bound,area)||!Freehand::preview(preview))return 26;
   auto& layer=Freehand::canvas;
   auto pixels=static_cast<DWORD*>(layer.bits);
   const auto end=pixels+layer.w*layer.h;
   if(count_if(pixels,end,[](DWORD v){return (v>>24)>200&&(v&0xffffff)<0x909090;})<50)return 27;
   Freehand::clear();
   if(Freehand::canvas.hwnd||Freehand::canvas.bits)return 28;
   puts("PASS worker PNG displayed on verified Notepad window and cleared");
  }
  int grant=Notepad::review(text);
  if(!grant)continue;
  HWND edit=Notepad::draft->editor;
  if(Notepad::draft->chars||Notepad::draft->caret)return 22;
  if(getenv("GITHUB_ACTIONS")&&getenv("SKYGLIDE_DISPOSABLE_CAPTURE")){
   Notepad::clear();
   if(!clipboardProbe(edit))return 46;
   grant=Notepad::review(text);
   if(!grant||Notepad::draft->chars||Notepad::draft->caret)return 47;
  }
  LASTINPUTINFO info{sizeof info};
  if(!GetLastInputInfo(&info))return 23;
  armed=true;armedAt=info.dwTime;
  if(!Notepad::write(to_string(grant))||Notepad::write(to_string(grant)))return 24;
  wchar_t readback[80]{};DWORD_PTR count=0;
  if(!SendMessageTimeoutW(edit,WM_GETTEXT,80,(LPARAM)readback,SMTO_ABORTIFHUNG|SMTO_BLOCK,500,&count)||
     count!=text.size()||utf(readback)!=text)return 25;
  puts("PASS native Notepad literal readback and spent ticket rejection");
  return 0;
 }
 return 21;
}
// Explicit device probes. Never emit a frame, a window title, a key or model output.
static int desktopProbe(){
 Gdiplus::GdiplusStartupInput input;ULONG_PTR gd{};
 if(Gdiplus::GdiplusStartup(&gd,&input,nullptr)!=Gdiplus::Ok)return 38;
 string preview,jpeg;
 for(int attempt=0;attempt<3&&preview.empty();++attempt){
  preview=DesktopFrames::read("preview","",&jpeg);
  if(preview.empty())Sleep(200);
 }
 string key=DesktopFrames::session.key;
 GeminiPreview::prepare(jpeg,true);
 bool valid=GeminiPreview::allDisplays&&GeminiPreview::image==jpeg&&jpeg.find("/9j/")==0&&
   preview.find(jpeg)!=string::npos&&key==to_string(ticket)&&!key.empty()&&DesktopFrames::read("next",key).empty()&&
   DesktopFrames::read("approve","wrong").empty()&&!DesktopFrames::read("approve",key).empty()&&
   DesktopFrames::read("approve",key).empty();
 GeminiPreview::stop();
 valid=valid&&!GeminiPreview::allDisplays&&GeminiPreview::image.empty()&&key!=to_string(ticket)&&DesktopFrames::read("next",key).empty();
 Gdiplus::GdiplusShutdown(gd);
 if(!valid)return 39;
 fprintf(stderr,"PASS native desktop preview, scope binding, one-use approval and revoke\n");
 return 0;
}
// Only the disposable browser fixture. No credential or provider access.
// Drive the same window guard, capture encoder and marker as Gemini preview.
// Only the isolated, three-tab browser process launched by browser_native.py.
// The Python harness verifies the **page effect**, including the exact click count.
static bool actionProbe(){
 namespace A=GeminiPreview::Action;
 if(!readyForTest()||!armNow())return false;
 const string label="SG Action Target";
 auto labels=GeminiPreview::visibleLabels();
 auto at=labels.find(quote(label)+",");
 if(at==string::npos||labels.find(quote(label),at+1)!=string::npos){fprintf(stderr,"Action label missing=%d bytes=%zu\n",int(at==string::npos),labels.size());return false;}
 int x=0,y=0;
 if(sscanf(labels.c_str()+at+quote(label).size(),",%d,%d",&x,&y)!=2)return false;
 vector<string> a(12);a[4]="click";a[5]=to_string(x);a[6]=to_string(y);
 auto prepare=[&](){
  GeminiPreview::prepare("fixture",false,true);
  GeminiPreview::markerAllowed=true;
  return GetLastInputInfo(&A::consent)&&!A::stage(a).empty()&&A::pending->label==label;
 };
 if(A::allowed("hotkey","paste")||A::allowed("zoom_in","close tab")||
    !A::allowed("scroll","left")||!A::allowed("right_click","")||!A::allowed("double_click",""))return false;
 if(!prepare()){fprintf(stderr,"Action stage failed, staged=%d current=%d\n",int(!!A::pending),int(GeminiPreview::current()));return false;}
 GeminiPreview::stop();
 unmark();DwmFlush();
 if(!A::advance(true,"once").empty()||!prepare())return false;
 reduced=false;
 auto status=A::advance(true,"once");
 for(int frames=0;frames<80&&status=="pending";++frames){
  Sleep(16);status=A::advance(false,"");
 }
 fprintf(stderr,"Action result sent=%d delivered=%d\n",int(status=="sent"),int(A::pending&&A::pending->delivered));
 bool ok=status=="sent"&&A::advance(true,"once").empty();
 GeminiPreview::stop();unmark();
 if(ok)fprintf(stderr,"PASS native one-action click, cancelled and spent grants rejected\n");
 return ok;
}
static bool guideProbe(){
 Gdiplus::GdiplusStartupInput input;ULONG_PTR gd{};
 if(Gdiplus::GdiplusStartup(&gd,&input,nullptr)!=Gdiplus::Ok)return false;
 WNDCLASSW wc{};
 wc.lpfnWndProc=pointerProc;wc.hInstance=GetModuleHandleW(nullptr);wc.lpszClassName=L"SGFixtureGuide";
 if(!RegisterClassW(&wc))return false;
 marker=CreateWindowExW(WS_EX_TOPMOST|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW|WS_EX_TRANSPARENT|WS_EX_LAYERED,
   wc.lpszClassName,L"",WS_POPUP,0,0,54,54,nullptr,nullptr,wc.hInstance,nullptr);
 if(!marker||!SetLayeredWindowAttributes(marker,RGB(0,0,0),255,LWA_COLORKEY|LWA_ALPHA))return false;
 POINT before{},after{};
 vector<RECT> boxes;
 reduced=true;
 GeminiPreview::prepare("");
 bool ok=GeminiPreview::masks(boxes)&&GetCursorPos(&before);
 if(ok){
  auto jpeg=capture(area,boxes,nullptr,1280);
  ok=jpeg.rfind("/9j/",0)==0&&jpeg.size()>100;
 }
 // An unapproved ticket, a bad coordinate and a spent ticket all fail closed.
 ok=ok&&!GeminiPreview::dot("500","500");
 GeminiPreview::markerAllowed=true;
 ok=ok&&!GeminiPreview::dot("1001","500")&&GeminiPreview::dot("500","500")&&
    !GeminiPreview::dot("500","500")&&IsWindowVisible(marker)&&!ripple&&
    markPoint.x==area.left+(area.right-area.left)/2&&markPoint.y==area.top+(area.bottom-area.top)/2&&
    GetCursorPos(&after)&&before.x==after.x&&before.y==after.y&&GetForegroundWindow()==bound;
 GeminiPreview::stop();
 ok=ok&&!GeminiPreview::current();
 unmark();DwmFlush();
 if(ok)ok=actionProbe();
 DestroyWindow(marker);marker=nullptr;reduced=false;
 Gdiplus::GdiplusShutdown(gd);
 if(ok)fprintf(stderr,"PASS Gemini window JPEG, Win32 preview marker, stationary pointer and spent grant\n");
 return ok;
}
static int displayProbe(){
 vector<UINT> scales;
 if(!EnumDisplayMonitors(nullptr,nullptr,[](HMONITOR monitor,HDC,LPRECT,LPARAM context)->BOOL{
  MONITORINFO info{sizeof info};
  if(!GetMonitorInfoW(monitor,&info))return FALSE;
  RECT r=info.rcWork;
  HWND window=CreateWindowExW(WS_EX_TOOLWINDOW,L"STATIC",L"",WS_POPUP,r.left+2,r.top+2,60,60,0,0,GetModuleHandle(nullptr),0);
  if(!window)return FALSE;
  auto dpi=GetDpiForWindow(window);
  bool onTarget=MonitorFromWindow(window,MONITOR_DEFAULTTONULL)==monitor;
  DestroyWindow(window);
  if(!onTarget||!dpi)return FALSE;
  reinterpret_cast<vector<UINT>*>(context)->push_back(dpi);
  return TRUE;
 },(LPARAM)&scales)||scales.empty())return 40;
 for(auto dpi:scales)printf("Monitor DPI %u\n",dpi);
 if(*min_element(scales.begin(),scales.end())==*max_element(scales.begin(),scales.end()))return 41;
 puts("PASS distinct screen DPI values on real window handles");
 return 0;
}
static int apiProbe(){
 readConfig();
 auto key=providerKey("cloud");
 if(key.empty()||!validPrefs(prefs))return 42;
 auto body="{\"model\":"+quote(prefs.model)+",\"max_completion_tokens\":128,\"messages\":[{\"role\":\"user\",\"content\":\"Reply only with SG_OK\"}]}";
 auto response=http(false,key,body,epoch,false,"",false,"cloud");
 if(response.find("\"choices\"")==string::npos||response.find("\"SG_OK\"")==string::npos)return 43;
 puts("PASS configured OpenAI API text response");
 return 0;
}
// Only the isolated Actions runner's randomly titled practice document.
// No credential, model text, script, coordinates or general command channel.
static int publicPlanner(const string& nonce,const string& kind,const string& name,const string& value){
 namespace A=GeminiPreview::Action;
 if(!getenv("GITHUB_ACTIONS")||nonce.size()!=16||
    nonce.find_first_not_of("abcdef0123456789")!=string::npos)return 70;
 bound=target=GetForegroundWindow();boundTitle=title(bound);boundPid=processId(bound);
 if(boundTitle.rfind("SG-Practice-"+nonce,0)!=0||!browserWindow(bound)||
    !region(bound,area)||protectedFocus())return 71;
 vector<string> a(12);a[4]=kind;a[5]=a[6]="0";
 if(kind=="click"){
  if((name!="Library"&&name!="Details"&&name!="Documentation")||!value.empty())return 72;
  const string data=GeminiPreview::visibleLabels(),word=quote(name);
  auto pos=data.find(word+",");
  int x=0,y=0;
  if(pos==string::npos||data.find(word,pos+1)!=string::npos||
     sscanf(data.c_str()+pos+word.size(),",%d,%d",&x,&y)!=2)return 73;
  a[5]=to_string(x);a[6]=to_string(y);
 }else if(kind=="type"){
  if(name.size()!=13||name.rfind("Section ",0)!=0||
     name.find_first_not_of("ABCDEFGHIJKLMNOPQRSTUVWXYZ",8)!=string::npos||
     (value!="Quiet Lake"&&value!="Blue Horizon"&&value!="Golden Valley"))return 74;
  a[7]=value;a[8]=name;
 }else return 75;
 GeminiPreview::prepare("fixture",false,true);
 GeminiPreview::task=GeminiPreview::markerAllowed=true;
 GeminiPreview::taskGoal=kind=="click"?"Click "+name:"Fill "+quote(name)+" with "+quote(value);
 if(!GetLastInputInfo(&A::consent)||A::stage(a).empty()||A::pending->label!=name||A::pending->review)return 76;
 auto result=A::advance(true,"routine");
 for(int i=0;i<100&&result=="pending";++i){Sleep(16);result=A::advance(false,"");}
 GeminiPreview::stop();unmark();
 return result==(kind=="click"?"sent":"verified")?0:77;
}
int main(int argc,char** argv){
 SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
 if(FAILED(CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED))||
    FAILED(CoCreateInstance(CLSID_CUIAutomation,nullptr,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&ua)))return 1;
 if(argc==4&&string(argv[1])=="--live-handoff"&&getenv("GITHUB_ACTIONS")){
  const string literal=argv[3];
  if(literal!="North Trail"&&literal!="Quiet Lake"&&literal!="Golden Valley")return 79;
  return blankEditor(DWORD(atoi(argv[2])),literal);
 }
 if(argc==6&&string(argv[1])=="--live-public"){
  Gdiplus::GdiplusStartupInput input;ULONG_PTR gdi{};
  if(Gdiplus::GdiplusStartup(&gdi,&input,nullptr)!=Gdiplus::Ok)return 78;
  int result=publicPlanner(argv[2],argv[3],argv[4],argv[5]);
  Gdiplus::GdiplusShutdown(gdi);
  return result;
 }
 const auto filtered=Browser::destination("githubissues","Red and Blue");
 if(filtered!=L"https://github.com/search?type=issues&q=Red%20and%20Blue"||
    !Browser::verifiedSearchURL(filtered,L"https://github.com/search?q=Red+and+Blue&type=issues")||
    Browser::verifiedSearchURL(filtered,filtered+L"&q=other")||
    Browser::verifiedSearchURL(filtered,filtered+L"&type=code")||
    Browser::verifiedSearchURL(filtered,L"https://github.com.evil/search?type=issues&q=Red+and+Blue"))return 61;
 if(argc==2&&string(argv[1])=="--display-dpi")return displayProbe();
 if(argc==2&&string(argv[1])=="--local-desktop-preview")return desktopProbe();
 if(argc==2&&string(argv[1])=="--authorized-api-charge")return apiProbe();
 if(argc==3){
  if(_stricmp(argv[2],"review issues")&&_stricmp(argv[2],"review issues."))return 29;
  Gdiplus::GdiplusStartupInput input;ULONG_PTR gdi{};
  if(Gdiplus::GdiplusStartup(&gdi,&input,nullptr)!=Gdiplus::Ok)return 30;
  char preview[270001]{};
  if(!fgets(preview,sizeof preview,stdin))return 31;
  int code=blankEditor(DWORD(atoi(argv[1])),argv[2],preview);
  Gdiplus::GdiplusShutdown(gdi);
  return code;
 }
 if(argc==2)return blankEditor(DWORD(atoi(argv[1])));
 if(interruption("wait until the link Next is visible"))return 14;
 if(!interruption("hey SkyGlide stop")||!interruption("aapu")||!interruption("Hey Sky Glide, सुनना बंद करो।")||interruption("wait for the link Next")||interruption("type stop"))return 11;
 int count=0;
 while(!readyForTest()){
  if(++count>12){diagnose();printf("No matching foreground strip, tabs=%zu\n",Browser::snapshot.size());return 2;}
  Sleep(200);
 }
 if(getenv("SKYGLIDE_DISPOSABLE_CAPTURE")&&desktopProbe())return 39;
 if(getenv("SKYGLIDE_DISPOSABLE_CAPTURE")&&(!guideProbe()||!readyForTest()))return 44;
 int index=indexOfFixture("SG-Fixture-Outlook");
 auto label=Browser::snapshot[index-1].name;
 if(!armNow())return 3;
 if(!searchDraftFixture()){fprintf(stderr,"Search field verification failed\n");return 51;}
 fprintf(stderr,"PASS native browser field readback, password exclusion and overwrite refusal\n");
 if(!namedFixture()||!readyForTest())return 53;
 if(!armNow())return 52;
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
