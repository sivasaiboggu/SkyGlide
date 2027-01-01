// All navigation commands are closed sets. User text is never a process or shell command.
HWND grid;
DWORD ping;
POINT markPoint;
vector<HWND> minimized;
wstring executable(HWND h);
bool sensitiveApp(HWND h){
 auto path=executable(h);
 if(path.empty())return true;
 auto base=path.substr(path.find_last_of(L"\\/")+1);
 for(auto name:{L"CredentialUIBroker.exe",L"LogonUI.exe",L"consent.exe",L"SecurityHealthSystray.exe",
     L"SecHealthUI.exe",L"WindowsSecurity.exe",L"1Password.exe",L"Bitwarden.exe",L"KeePass.exe",
     L"KeePassXC.exe",L"Keeper.exe",L"Dashlane.exe",L"NordPass.exe",L"ProtonPass.exe",L"LastPass.exe"})
  if(!_wcsicmp(base.c_str(),name))return true;
 return false;
}
bool appWindow(HWND w){
 DWORD pid=0,cloaked=0;GetWindowThreadProcessId(w,&pid);
 if(!pid||pid==GetCurrentProcessId()||!IsWindowVisible(w)||w==GetShellWindow()||w==GetDesktopWindow()||
   (GetWindowLongPtr(w,GWL_EXSTYLE)&WS_EX_TOOLWINDOW)||title(w).empty())return false;
 DwmGetWindowAttribute(w,DWMWA_CLOAKED,&cloaked,sizeof cloaked);
 wchar_t name[100]={};GetClassName(w,name,100);
 return !cloaked&&!sensitiveApp(w)&&wcscmp(name,L"Shell_TrayWnd")&&wcscmp(name,L"Progman")&&wcscmp(name,L"WorkerW");
}
vector<HWND> windows(){
 vector<HWND> out;
 EnumWindows([](HWND w,LPARAM p)->BOOL{
  if(appWindow(w))reinterpret_cast<vector<HWND>*>(p)->push_back(w);return TRUE;
 },(LPARAM)&out);
 return out;
}
string windowList(){
 string list="[";
 for(HWND w:windows()){if(list.size()>1)list+=",";list+=quote(title(w));}
 return list+"]";
}
HWND windowForSwitch(string query){
 if(query.empty())return nullptr;
 vector<HWND> candidates;int best=0;
 auto lower=[](wstring s){CharLowerBuffW(s.data(),s.size());return s;};
 auto q=lower(wide(query));
 for(auto w:windows()){
  auto t=lower(wide(title(w)));wchar_t cls[100]={};GetClassName(w,cls,100);
  int rank=t==q?3:t.find(q)!=wstring::npos?2:0;
  if((q==L"explorer"||q==L"file explorer")&&!wcscmp(cls,L"CabinetWClass"))rank=max(rank,1);
  if(q==L"browser"&&!wcscmp(cls,L"Chrome_WidgetWin_1"))rank=max(rank,1);
  if(rank>best){best=rank;candidates.clear();}
  if(rank&&rank==best)candidates.push_back(w);
 }
 return candidates.size()==1?candidates.front():nullptr;
}
bool shortcut(initializer_list<WORD> keys){
 vector<INPUT> inputs;
 auto add=[&](WORD key,bool up){
 INPUT e{};e.type=INPUT_KEYBOARD;e.ki.wVk=key;
 e.ki.dwFlags=(up?KEYEVENTF_KEYUP:0)|((key==VK_LWIN||key==VK_RIGHT||key==VK_LEFT||key>=VK_VOLUME_MUTE&&key<=VK_MEDIA_PLAY_PAUSE)?KEYEVENTF_EXTENDEDKEY:0);
 inputs.push_back(e);};
 for(auto key:keys)add(key,false);
 for(auto i=keys.end();i!=keys.begin();)add(*--i,true);
 return SendInput(inputs.size(),inputs.data(),sizeof(INPUT))==inputs.size();
}
bool media(string action){
 if(action=="volume up")return shortcut({VK_VOLUME_UP});
 if(action=="volume down")return shortcut({VK_VOLUME_DOWN});
 if(action=="toggle mute")return shortcut({VK_VOLUME_MUTE});
 if(action=="play pause")return shortcut({VK_MEDIA_PLAY_PAUSE});
 if(action=="next track")return shortcut({VK_MEDIA_NEXT_TRACK});
 if(action=="previous track")return shortcut({VK_MEDIA_PREV_TRACK});
 return false;
}
bool globalMove(string op){
 if(op=="task view")return shortcut({VK_LWIN,VK_TAB});
 if(op=="show desktop"){
 vector<HWND> visible;
 for(auto w:windows())if(!IsIconic(w)&&(GetWindowLongPtr(w,GWL_STYLE)&WS_MINIMIZEBOX))visible.push_back(w);
 if(visible.empty())return false;
 minimized=visible;
 for(auto w:minimized)ShowWindowAsync(w,SW_MINIMIZE);
 return true;
 }
 if(op=="restore windows"){
 bool ok=false;
 for(auto i=minimized.rbegin();i!=minimized.rend();i++)if(appWindow(*i)&&IsIconic(*i)){ShowWindowAsync(*i,SW_RESTORE);ok=true;}
 minimized.clear();return ok;
 }
 return false;
}
bool layoutRect(HWND w,const string& op,RECT& out){
 if(op!="snap left"&&op!="snap right"&&op!="center")return false;
 MONITORINFO m{sizeof m};if(!GetMonitorInfo(MonitorFromWindow(w,MONITOR_DEFAULTTONEAREST),&m))return false;
 RECT r=m.rcWork;int ww=r.right-r.left;
 int x=op=="center"?ww/8:op=="snap right"?ww/2:0;
 int width=op=="center"?3*ww/4:ww/2;
 out={r.left+x+8,r.top+80,r.left+x+width-8,r.bottom-6};
 return !IsRectEmpty(&out);
}
bool layoutReached(HWND w,const string& op){
 if(op=="maximize")return IsZoomed(w);
 if(op=="restore")return !IsZoomed(w)&&!IsIconic(w);
 RECT actual{},expected{};
 if(!layoutRect(w,op,expected)||!GetWindowRect(w,&actual))return false;
 return abs(actual.left-expected.left)<=12&&abs(actual.top-expected.top)<=12&&
        abs(actual.right-expected.right)<=12&&abs(actual.bottom-expected.bottom)<=12;
}
bool arrange(HWND w,string op){
 if(!appWindow(w))return false;
 if(op=="minimize")return ShowWindowAsync(w,SW_MINIMIZE);
 if(op=="maximize")return ShowWindowAsync(w,SW_MAXIMIZE);
 if(op=="restore")return ShowWindowAsync(w,SW_RESTORE);
 RECT r{};if(!layoutRect(w,op,r))return false;
 // Never wait for a foreign UI thread in the input handler.
 if(IsZoomed(w)&&!ShowWindowAsync(w,SW_RESTORE))return false;
 return SetWindowPos(w,nullptr,r.left,r.top,r.right-r.left,r.bottom-r.top,SWP_NOZORDER|SWP_NOACTIVATE|SWP_ASYNCWINDOWPOS);
}
bool openFolder(string name){
 const KNOWNFOLDERID *folder=nullptr;
 if(name=="downloads")folder=&FOLDERID_Downloads;
 if(name=="pictures")folder=&FOLDERID_Pictures;
 if(name=="documents")folder=&FOLDERID_Documents;
 if(name=="music")folder=&FOLDERID_Music;
 if(name=="videos")folder=&FOLDERID_Videos;
 if(!folder)return false;
 PWSTR path=nullptr;
 if(FAILED(SHGetKnownFolderPath(*folder,KF_FLAG_DEFAULT,nullptr,&path)))return false;
 bool ok=(INT_PTR)ShellExecuteW(bar,L"open",path,nullptr,nullptr,SW_SHOWNORMAL)>32;
 CoTaskMemFree(path);return ok;
}
#include "workflows.h"
string searchURL(const string& query,const string& provider){
 if(query.empty()||query.size()>600)return {};
 static const map<string,string> sites={
  {"youtube","https://www.youtube.com/results?search_query="},{"google","https://www.google.com/search?q="},
  {"maps","https://www.google.com/maps/search/?api=1&query="},{"github","https://github.com/search?q="},
  {"githubissues","https://github.com/search?type=issues&q="},
  {"githubrepositories","https://github.com/search?type=repositories&q="},
  {"githubpullrequests","https://github.com/search?type=pullrequests&q="},
  {"githubdiscussions","https://github.com/search?type=discussions&q="},
  {"wikipedia","https://en.wikipedia.org/w/index.php?search="},{"reddit","https://www.reddit.com/search/?q="},
  {"bing","https://www.bing.com/search?q="},{"duckduckgo","https://duckduckgo.com/?q="},
  {"spotify","https://open.spotify.com/search/"},{"amazon","https://www.amazon.in/s?k="},
  {"stackoverflow","https://stackoverflow.com/search?q="},{"mdn","https://developer.mozilla.org/en-US/search?q="},
  {"hackernews","https://hn.algolia.com/?q="},{"arxiv","https://arxiv.org/search/?searchtype=all&query="},
  {"x","https://x.com/search?q="}
 };
 auto destination=sites.find(provider);
 if(destination==sites.end())return {};
 string link=destination->second;
 for(unsigned char c:query){
 if((c>='0'&&c<='9')||(c>='a'&&c<='z')||(c>='A'&&c<='Z'))link+=c;
 else{char hex[4];snprintf(hex,4,"%%%02X",c);link+=hex;}}
 return link;
}
bool searchWeb(string query,bool chrome,const string& provider="google"){
 auto link=searchURL(query,provider);
 if(link.empty())return false;
 if(chrome)return openTool("chrome",wide(link));
 return (INT_PTR)ShellExecuteW(bar,L"open",wide(link).c_str(),nullptr,nullptr,SW_SHOWNORMAL)>32;
}
bool showingButtons=false;
LRESULT CALLBACK gridProc(HWND h,UINT m,WPARAM w,LPARAM l){
 if(m==WM_NCHITTEST)return HTTRANSPARENT;
 if(m!=WM_PAINT)return DefWindowProc(h,m,w,l);
 PAINTSTRUCT paint;HDC dc=BeginPaint(h,&paint);
 RECT r;GetClientRect(h,&r);FillRect(dc,&r,(HBRUSH)GetStockObject(BLACK_BRUSH));
 auto brush=CreateSolidBrush(showingButtons?RGB(103,240,204):RGB(22,45,80));auto pen=CreatePen(PS_SOLID,1,RGB(132,226,255));
 auto oldP=SelectObject(dc,pen),oldB=SelectObject(dc,brush);
 auto font=CreateFont(17,0,0,0,600,0,0,0,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Segoe UI");
 auto oldF=SelectObject(dc,font);SetBkMode(dc,TRANSPARENT);SetTextColor(dc,showingButtons?RGB(10,38,52):RGB(255,255,255));
 int count=showingButtons?int(badges.size()):60;
 for(int i=0;i<count;i++){
 int x=(i%10*2+1)*r.right/20,y=(i/10*2+1)*r.bottom/12;
 if(showingButtons){x=badges[i].x;y=badges[i].y;}
 RoundRect(dc,x-17,y-13,x+17,y+13,13,13);RECT label{x-16,y-12,x+16,y+12};
 DrawText(dc,to_wstring(i+1).c_str(),-1,&label,DT_CENTER|DT_SINGLELINE|DT_VCENTER);
 }
 SelectObject(dc,oldP);SelectObject(dc,oldB);SelectObject(dc,oldF);DeleteObject(brush);DeleteObject(pen);DeleteObject(font);EndPaint(h,&paint);
 return 0;
}
void hideGrid(){ShowWindow(grid,SW_HIDE);KillTimer(bar,4);}
void showGrid(bool buttons=false){
 showingButtons=buttons;
 SetWindowPos(grid,HWND_TOPMOST,area.left,area.top,area.right-area.left,area.bottom-area.top,SWP_NOACTIVATE|SWP_SHOWWINDOW);
 InvalidateRect(grid,nullptr,TRUE);SetTimer(bar,4,16000,nullptr);
}
// This cursor is an overlay only. The physical cursor stays with the user
// until the reviewed action passes its final hit test.
POINT departure;
DWORD flightMs=220;
string shape;
wstring caption;
bool ripple=false;
constexpr int paneW=280,paneH=168;
// Hotspot at (0,0). This is a visual layer, never a system cursor replacement.
void guideCursor(Gdiplus::Graphics& g,float x,float y,float factor,bool trail){
 using namespace Gdiplus;
 auto state=g.Save();
 g.TranslateTransform(x,y);g.ScaleTransform(factor,factor);
 g.SetSmoothingMode(SmoothingModeAntiAlias);
 GraphicsPath path;
 path.AddBezier(0.f,2.f,-.6f,-.8f,1.f,-1.f,3.f,.1f);
 path.AddLine(3.f,.1f,22.f,10.f);
 path.AddBezier(22.f,10.f,25.f,12.f,24.f,14.f,21.f,14.4f);
 path.AddLine(21.f,14.4f,13.f,15.5f);
 path.AddLine(13.f,15.5f,8.5f,23.f);
 path.AddBezier(8.5f,23.f,7.f,25.7f,5.f,25.f,4.6f,22.f);
 path.CloseFigure();
 Pen edge(Color(252,254,255),3.6f);edge.SetLineJoin(LineJoinRound);
 SolidBrush body(Color(12,18,28)),spark(Color(139,221,255));
 g.DrawPath(&edge,&path);g.FillPath(&body,&path);
 g.FillEllipse(&spark,5.f,6.f,3.2f,3.2f);
 if(trail){
  g.DrawEllipse(&edge,17.f,19.f,6.f,6.f);g.FillEllipse(&body,17.f,19.f,6.f,6.f);
 }
 g.Restore(state);
}
LRESULT CALLBACK pointerProc(HWND h,UINT m,WPARAM w,LPARAM l){
 if(m==WM_NCHITTEST)return HTTRANSPARENT;
 if(m!=WM_PAINT)return DefWindowProc(h,m,w,l);
 using namespace Gdiplus;
 PAINTSTRUCT ps;HDC dest=BeginPaint(h,&ps);
 HDC dc=CreateCompatibleDC(dest);
 HBITMAP bitmap=CreateCompatibleBitmap(dest,paneW,paneH);
 auto oldBitmap=SelectObject(dc,bitmap);
 {
 Graphics g(dc);
 g.Clear(Color(0,0,0));
 g.TranslateTransform(paneW/2,paneH/2);
 DWORD age=GetTickCount()-ping;
 float t=flightMs?min(1.f,float(age)/flightMs):1.f;
 Pen ink(Color(21,44,89),9),white(Color(248,255,255),6),blue(Color(30,125,255),4);
 SolidBrush mint(Color(137,250,217)),tail(Color(78,155,255)),navy(Color(17,37,64));
 if(ripple){
  g.SetSmoothingMode(SmoothingModeAntiAlias);
  int r=9+int(30*min(1.f,age/550.f));
  g.DrawEllipse(&blue,-r,-r,r*2,r*2);
  g.DrawEllipse(&white,5-r,5-r,r*2-10,r*2-10);
 }else if(t==1){
  int radius=flightMs?20+int(8*exp(-(age-flightMs)/170.)+2*cos(age/160.)):22;
  for(auto pen:{&ink,&white,&blue}){
   if(shape=="highlight")g.DrawRectangle(pen,-64,-20,128,40);
   else if(shape=="arrow"){
    g.DrawLine(pen,-65,41,-6,4);g.DrawLine(pen,-26,3,-6,4);g.DrawLine(pen,-6,4,-13,23);
   }else g.DrawEllipse(pen,-radius,-radius,2*radius,2*radius);
  }
  if(!caption.empty()){
   int y=markPoint.y+80>area.bottom?-78:45;
   int x=clamp(int(area.left-markPoint.x+4),-96, -60);
   if(markPoint.x+x+192>area.right)x=-136;
   FontFamily family(L"Segoe UI");Font font(&family,14,FontStyleBold,UnitPixel);
   StringFormat fmt;fmt.SetAlignment(StringAlignmentCenter);fmt.SetLineAlignment(StringAlignmentCenter);
   fmt.SetTrimming(StringTrimmingEllipsisCharacter);fmt.SetFormatFlags(StringFormatFlagsNoWrap);
   g.FillRectangle(&navy,x,y,192,30);
   g.DrawString(caption.c_str(),-1,&font,RectF(float(x+5),float(y),182,30),&fmt,&mint);
  }
 }
 {
  float unit=clamp(GetDpiForWindow(h)/96.f,1.f,2.5f);
  guideCursor(g,0,0,unit,!reduced&&t<1.f);
 }
 }
 BitBlt(dest,0,0,paneW,paneH,dc,0,0,SRCCOPY);
 SelectObject(dc,oldBitmap);DeleteObject(bitmap);DeleteDC(dc);EndPaint(h,&ps);return 0;
}
void animateMarker(){
 double t=flightMs?min(1.,double(GetTickCount()-ping)/flightMs):1.;
 double ease=1.-pow(1.-t,3.);
 int x=int(departure.x+(markPoint.x-departure.x)*ease);
 int y=int(departure.y+(markPoint.y-departure.y)*ease-min(180.,hypot(double(markPoint.x-departure.x),double(markPoint.y-departure.y))*.32)*ease*(1-ease));
 SetWindowPos(marker,HWND_TOPMOST,x-paneW/2,y-paneH/2,paneW,paneH,SWP_NOACTIVATE|SWP_SHOWWINDOW);
 InvalidateRect(marker,nullptr,FALSE);UpdateWindow(marker);
}
