// Explicit, read-only, sampled desktop sharing. No retained pixels or disk cache.
namespace DesktopFrames {
struct View {
 RECT screen{};
 vector<RECT> visible,masks;
 vector<HWND> handles;
 string windows,titles;
};
struct Session {
 string key,windows;
 ULONGLONG until=0,next=0;
 bool approved=false;
 int remaining=0;
};
Session session;
void clear(){session={};}
bool inspect(View& v){
 if(locked||protectedFocus())return false;
 LONG x=GetSystemMetrics(SM_XVIRTUALSCREEN),y=GetSystemMetrics(SM_YVIRTUALSCREEN);
 v.screen={x,y,x+GetSystemMetrics(SM_CXVIRTUALSCREEN),y+GetSystemMetrics(SM_CYVIRTUALSCREEN)};
 if(IsRectEmpty(&v.screen))return false;
 auto coords=[](RECT r){
  return to_string(r.left)+","+to_string(r.top)+","+to_string(r.right)+","+to_string(r.bottom)+";";
 };
 v.windows=coords(v.screen);
 int count=0;
 for(HWND h=GetTopWindow(nullptr);h;h=GetWindow(h,GW_HWNDNEXT)){
  if(++count>512)return false;
  if(!IsWindowVisible(h)||IsIconic(h))continue;
  DWORD hidden=0;
  if(SUCCEEDED(DwmGetWindowAttribute(h,DWMWA_CLOAKED,&hidden,sizeof hidden))&&hidden)continue;
  wchar_t cls[128]={};
  if(!GetClassNameW(h,cls,128))return false;
  if(!wcscmp(cls,L"WorkerW")||!wcscmp(cls,L"Progman"))continue;
  RECT outer{},r{};
  if(!GetWindowRect(h,&outer))return false;
  if(!IntersectRect(&r,&outer,&v.screen))continue;
  DWORD affinity=0;
  auto mask=[&](){InflateRect(&r,8,8);v.masks.push_back(r);};
  // The affinity query is only guaranteed for layered windows, which
  // we exclude outright. Keep DWM/Windows capture protection in force.
  if(!appWindow(h)||GetWindowTextLengthW(h)>=199||
     (GetWindowLongPtrW(h,GWL_EXSTYLE)&(WS_EX_LAYERED|WS_EX_TRANSPARENT))||
     (GetWindowDisplayAffinity(h,&affinity)&&affinity!=WDA_NONE)){
   mask();continue;
  }
  // Restrict sharing to the opaque interior. No chrome, shadows or desktop gaps.
  RECT client{};
  if(!GetClientRect(h,&client)||!ClientToScreen(h,(POINT*)&client.left)||
     !ClientToScreen(h,(POINT*)&client.right))return false;
  InflateRect(&client,-12,-12);
  RECT safe{};
  if(IsRectEmpty(&client)||!IntersectRect(&safe,&client,&r)){mask();continue;}
  string name=title(h);
  if(name.empty()||v.visible.size()>=16||!passwordMasks(h,v.masks))return false;
  // A lower approved window may extend behind this one's non-client area.
  for(RECT border: {RECT{r.left,r.top,r.right,safe.top},RECT{r.left,safe.bottom,r.right,r.bottom},
       RECT{r.left,safe.top,safe.left,safe.bottom},RECT{safe.right,safe.top,r.right,safe.bottom}})
   if(!IsRectEmpty(&border))v.masks.push_back(border);
  v.visible.push_back(safe);
  v.handles.push_back(h);
  v.windows+=to_string((uintptr_t)h)+":"+to_string(processId(h))+":"+coords(safe)+quote(name);
  if(!v.titles.empty())v.titles+=",";
  v.titles+=quote(name);
 }
 return !v.visible.empty();
}
string read(const string& op,const string& key,string* guideImage=nullptr){
 const bool preview=op=="preview";
 if(preview)clear();
 else if(key!=session.key||key.empty()||GetTickCount64()>=session.until||
   GetTickCount64()<session.next||session.remaining<=0||
   op!=(session.approved?"next":"approve"))return "";
 View before,after;
 if(!inspect(before)||(!preview&&before.windows!=session.windows))return "";
 auto image=capture(before.screen,before.masks,&before.visible,guideImage?1280:1440);
 if(image.empty()||image.size()>1900000||!inspect(after)||before.windows!=after.windows||
    before.masks.size()!=after.masks.size()||!equal(before.masks.begin(),before.masks.end(),after.masks.begin(),
     [](const RECT& a,const RECT& b){return EqualRect(&a,&b);}))return "";
 auto now=GetTickCount64();
 if(preview)session={to_string(++ticket),before.windows,now+30000,0,false,60};
 else {
  if(now>=session.until||key!=session.key)return "";
  if(!session.approved){session.approved=true;session.until=now+60000;}
  session.next=now+850;--session.remaining;
 }
 if(guideImage)*guideImage=image;
 return "{\"key\":"+quote(session.key)+",\"titles\":["+before.titles+"],\"image\":"+quote(image)+"}";
}
}
