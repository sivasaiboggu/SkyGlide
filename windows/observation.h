// Watch permissions apply to exactly one foreground window for a bounded session.
// No bitmap or UIA text is retained in the observation history.
// Transient 48 x 36 samples. Compare 12 coarse light levels per region.
// Only the quantized levels live as long as the grant. Two consecutive
// changes in a region are required to suppress carets and cursor flicker.
struct VisualSample {
 int levels[108]{};
 int pending=0;
 bool initialized=false;
 int update(const int* current){
  int changed=0;
  for(int cell=0;cell<9;cell++){
   int difference=0;
   for(int j=cell*12;j<cell*12+12;j++)difference+=abs(current[j]-levels[j]);
   if(difference>=18)changed|=1<<cell;
  }
  int ready=initialized?(changed&pending):0;
  for(int j=0;j<108;j++)if(!initialized||(ready&(1<<(j/12))))levels[j]=current[j];
  pending=initialized?changed&~ready:0;
  initialized=true;
  return ready;
 }
};
bool masksFor(HWND,RECT,vector<RECT>&);
struct Observation {
 HWND hwnd=nullptr;
 DWORD pid=0;
 wstring path;
 ULONGLONG expires=0;
 unsigned version=0;
 string provider;
 string pinnedTitle;
 int remaining=0;
 ULONGLONG nextScan=0;
 string strip;
 VisualSample visual;
 bool follow=false,voice=false;
 size_t page=0;
};
Observation watch;
// Only the local Watch grant supplies hints. A hint has no UIA object,
// command, image or input ticket. Final commands always resolve independently.
struct ControlHints {
 unsigned grant=0;
 ULONGLONG sampled=0;
 DWORD input=0;
 size_t caption=0;
 RECT area{};
 vector<pair<size_t,POINT>> positions;
 bool fresh() const {
  LASTINPUTINFO last{sizeof last};
  return sampled&&grant==watch.version&&GetTickCount64()-sampled<=1350&&
    GetLastInputInfo(&last)&&last.dwTime==input;
 }
 bool find(wstring name,RECT frame,POINT& point) const {
  if(!fresh()||name.empty()||name.size()>64||!EqualRect(&frame,&area)||
     !watch.provider.empty()||caption!=hash<string>{}(title(watch.hwnd)))return false;
  CharLowerBuffW(name.data(),name.size());
  auto key=hash<wstring>{}(name);
  bool found=false;
  for(const auto& item:positions)if(item.first==key){
   if(found)return false;
   point=item.second;found=true;
  }
  return found;
 }
};
ControlHints hints;
bool namedPreview=false;
void unmark();
bool reading=false;
unsigned liveTicket=0;
void endWatch(){
 if(namedPreview||watch.follow)unmark();
 hints={};
 KillTimer(bar,7);
 watch={nullptr,0,{},0,watch.version+1};
}
bool approved(const Observation& w){
 HWND active=GetForegroundWindow();
 return !locked&&w.hwnd&&valid(w.hwnd)&&target==w.hwnd&&
   (active==bar||active==w.hwnd)&&GetTickCount64()<w.expires&&
   (w.pinnedTitle.empty()||title(w.hwnd)==w.pinnedTitle)&&processId(w.hwnd)==w.pid&&executable(w.hwnd)==w.path;
}
bool sampleWindow(RECT frame,int (&levels)[108]){
 HDC screen=GetDC(nullptr);
 if(!screen)return 0;
 HDC mem=CreateCompatibleDC(screen);
 BITMAPINFO info{};info.bmiHeader={sizeof(BITMAPINFOHEADER),48,-36,1,32,BI_RGB};
 void* data=nullptr;
 HBITMAP bmp=mem?CreateDIBSection(mem,&info,DIB_RGB_COLORS,&data,nullptr,0):nullptr;
 bool ok=false;
 if(bmp){
  auto old=SelectObject(mem,bmp);
  if(old&&SetStretchBltMode(mem,COLORONCOLOR)&&
     StretchBlt(mem,0,0,48,36,screen,frame.left,frame.top,frame.right-frame.left,frame.bottom-frame.top,SRCCOPY)){
   GdiFlush();
   auto bytes=static_cast<BYTE*>(data);
   for(int y=0;y<36;y++)for(int x=0;x<48;x++){
    int cell=3*(y/12)+x/16;
    int index=cell*12+4*((y%12)/4)+(x%16)/4;
    auto pixel=bytes+4*(y*48+x);
    levels[index]+=pixel[0]+2*pixel[1]+pixel[2];
   }
   for(auto& value:levels)value/=1024;
   ok=true;
  }
  SecureZeroMemory(data,48*36*4);
  if(old)SelectObject(mem,old);
  DeleteObject(bmp);
 }
 if(mem)DeleteDC(mem);
 ReleaseDC(nullptr,screen);
 return ok;
}
// Require two independent foreground observations. Retain only coarse levels.
bool settled(HWND hwnd,int action){
 static int prior[108]{},last=-1;
 static HWND owner=nullptr;
 static ULONGLONG at=0;
 RECT frame{};int levels[108]{};
 if(!region(hwnd,frame)||protectedFocus()||!sampleWindow(frame,levels)||
    GetForegroundWindow()!=hwnd){last=-1;return false;}
 const auto now=GetTickCount64();
 bool stable=action==last&&owner==hwnd&&now-at<400;
 if(stable&&now-at<16)return false;
 for(unsigned i=0;i<108;i++){
  if(abs(prior[i]-levels[i])>1)stable=false;
  prior[i]=levels[i];
 }
 owner=hwnd;last=stable?-1:action;at=now;
 return stable;
}
int visualChanges(RECT box){
 if(!watch.remaining||watch.pinnedTitle.empty()||watch.provider.empty()||
    GetForegroundWindow()!=watch.hwnd||(listening&&!watch.voice)||Ink::active()||
    IsWindowVisible(grid)||IsWindowVisible(marker)||GetTickCount64()<watch.nextScan)return 0;
 vector<RECT> masks;
 RECT frame{};
 if(!approved(watch)||protectedFocus()||!masksFor(watch.hwnd,box,masks)||!masks.empty()||
    !region(watch.hwnd,frame)||!EqualRect(&box,&frame)||GetForegroundWindow()!=watch.hwnd)return 0;
 // Exclude the user-selected strip from the source rectangle itself.
 if(watch.strip=="top")frame.top+=(frame.bottom-frame.top)/4;
 if(watch.strip=="left")frame.left+=(frame.right-frame.left)/3;
 if(watch.strip=="right")frame.right-=(frame.right-frame.left)/3;
 if(frame.right-frame.left<48||frame.bottom-frame.top<36)return 0;
 int levels[108]{};bool ok=sampleWindow(frame,levels);
 if(!ok||!approved(watch)||GetForegroundWindow()!=watch.hwnd||protectedFocus())return 0;
 return watch.visual.update(levels);
}
// Bound cross-process work to one in-flight query. Only the UI thread can
// publish results, after confirming the grant still applies.
struct Excerpt {POINT at;wstring text;};
void displayPage(const RECT&,const vector<Excerpt>&);
struct Summary {
 unsigned version;
 vector<Excerpt> lines;
 bool ok=false,error=false;
 RECT area{};
 POINT hint{};
 unsigned count=0;
 size_t cells[9]{};
 ControlHints controls;
};
void observe(){
 if(!approved(watch)){
  endWatch();event("watchEnd");return;
 }
 if(reading)return;
 reading=true;
 thread([w=watch](){
  auto sample=new Summary{w.version};
  if(SUCCEEDED(CoInitializeEx(nullptr,COINIT_MULTITHREADED))){
   [&](){
    Com<IUIAutomation> api;
    Com<IUIAutomationElement> root,field;
    Com<IUIAutomationCacheRequest> cache;
    Com<IUIAutomationCondition> visible;
    Com<IUIAutomationElementArray> list;
    RECT box;BOOL secret=TRUE;
    LASTINPUTINFO last{sizeof last};
    if(w.provider.empty()&&GetLastInputInfo(&last)){
     sample->controls.grant=w.version;
     sample->controls.sampled=GetTickCount64();
     sample->controls.input=last.dwTime;
     sample->controls.caption=hash<string>{}(title(w.hwnd));
    }
    if(!region(w.hwnd,box)||FAILED(CoCreateInstance(CLSID_CUIAutomation,0,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&api.p))||
       FAILED(api->GetFocusedElement(&field.p))||!field.p||FAILED(field->get_CurrentIsPassword(&secret))||secret||
       FAILED(api->ElementFromHandle(w.hwnd,&root.p))||!root.p||FAILED(api->CreateCacheRequest(&cache.p)))return;
    for(auto prop:{UIA_NamePropertyId,UIA_ControlTypePropertyId,UIA_IsPasswordPropertyId,UIA_BoundingRectanglePropertyId})
     if(FAILED(cache->AddProperty(prop)))return;
    VARIANT v{};v.vt=VT_BOOL;v.boolVal=VARIANT_FALSE;
    if(FAILED(api->CreatePropertyCondition(UIA_IsOffscreenPropertyId,v,&visible.p))||
       FAILED(root->FindAllBuildCache(TreeScope_Descendants,visible.p,cache.p,&list.p))||!list.p)return;
    sample->area=box;
    int n=0;if(FAILED(list->get_Length(&n))||n>1500)return;
    for(int i=0;i<n;i++){
     Com<IUIAutomationElement> el;
     CONTROLTYPEID type{};RECT r{},clip{};BSTR label=nullptr;
     if(FAILED(list->GetElement(i,&el.p))||!el.p||FAILED(el->get_CachedIsPassword(&secret))||secret||
        FAILED(el->get_CachedControlType(&type))||type==UIA_EditControlTypeId||
        FAILED(el->get_CachedBoundingRectangle(&r))||!IntersectRect(&clip,&r,&box))continue;
     if(FAILED(el->get_CachedName(&label))||!label)continue;
     wstring name(label,min(256u,SysStringLen(label)));SysFreeString(label);
     if(name.empty())continue;
     if(w.follow&&sample->lines.size()<150&&(type==UIA_TextControlTypeId||type==UIA_HeaderControlTypeId)&&
        name.size()>=4&&name.size()<=180&&r.top>=box.top&&r.bottom<=box.bottom&&
        r.left>=box.left&&r.right<=box.right&&
        none_of(name.begin(),name.end(),[](wchar_t c){return c<32||c==127||(c>=0x2028&&c<=0x202e)||(c>=0x2066&&c<=0x2069);})){
      sample->lines.push_back({{(r.left+r.right)/2,(r.top+r.bottom)/2},name});
     }
     CharLowerBuffW(name.data(),name.size());
     if(sample->controls.sampled&&name.size()<=64&&
        (type==UIA_ButtonControlTypeId||type==UIA_HyperlinkControlTypeId)){
      POINT center{(clip.left+clip.right)/2,(clip.top+clip.bottom)/2};
      sample->controls.positions.emplace_back(hash<wstring>{}(name),center);
     }
     if(!sample->error&&(name.find(L"error")!=wstring::npos||name.find(L"failed")!=wstring::npos||
                   name.find(L"exception")!=wstring::npos)){
      sample->error=true;
      sample->hint={(clip.left+clip.right)/2,(clip.top+clip.bottom)/2};
     }
     int x=((clip.left+clip.right)/2-box.left)*3/(box.right-box.left);
     int y=((clip.top+clip.bottom)/2-box.top)*3/(box.bottom-box.top);
     auto& cell=sample->cells[3*y+x];
     cell=cell*31+hash<wstring>{}(name)+type+31*r.left+r.top;
     sample->count++;
    }
    sample->ok=true;
   }();
   CoUninitialize();
  }
  dispatch(web,[](View,void* data){
   unique_ptr<Summary> result((Summary*)data);
   reading=false;
   if(result->version!=watch.version)return;
   if(!result->ok||!approved(watch)){endWatch();event("watchEnd");return;}
   if(watch.follow){
    displayPage(result->area,result->lines);
    return;
   }
   result->controls.area=result->area;
   hints=std::move(result->controls);
   static Summary previous{};
   int changed=visualChanges(result->area);
   for(int i=0;i<9;i++)if(result->cells[i]!=previous.cells[i])changed|=1<<i;
   bool first=previous.version!=result->version;
   if(namedPreview&&(changed||first||!hints.fresh()))unmark();
   if(first||changed||result->error!=previous.error){
    event("observation",to_string(result->count)+"|"+to_string(first?0:changed)+"|"+(result->error?"1":"0"));
    // Only a local visual hint. Never turn accessibility text into a command.
    RECT current{};
    if(!watch.provider.empty()&&result->error&&(first||!previous.error)&&
       GetForegroundWindow()==watch.hwnd&&region(watch.hwnd,current)&&EqualRect(&current,&result->area)&&
       GetAncestor(WindowFromPoint(result->hint),GA_ROOT)==watch.hwnd&&!Ink::active()&&!IsWindowVisible(marker)){
     mark(result->hint,"arrow","Possible error",220,false);
    }
    previous=*result;
   }
  },sample);
 }).detach();
}
// Redact UIA password bounds before encoding. Refuse an incomplete privacy
// scan and any overlapping foreign top-level windows, including pop-ups.
bool passwordMasks(HWND h,vector<RECT>& masks){
 if(!ua)return false;
 Com<IUIAutomationElement> root;Com<IUIAutomationCondition> cond;Com<IUIAutomationElementArray> fields;
 VARIANT v{};v.vt=VT_BOOL;v.boolVal=VARIANT_TRUE;
 if(FAILED(ua->ElementFromHandle(h,&root.p))||!root.p||
    FAILED(ua->CreatePropertyCondition(UIA_IsPasswordPropertyId,v,&cond.p))||
    FAILED(root->FindAll(TreeScope_Descendants,cond.p,&fields.p))||!fields.p)return false;
 int n=0;if(FAILED(fields->get_Length(&n))||n>128)return false;
 for(int i=0;i<n;i++){
  Com<IUIAutomationElement> field;BOOL hidden=FALSE;RECT r{};
  if(FAILED(fields->GetElement(i,&field.p))||!field.p||FAILED(field->get_CurrentIsOffscreen(&hidden)))return false;
  if(hidden)continue;
  if(FAILED(field->get_CurrentBoundingRectangle(&r))||IsRectEmpty(&r))return false;
  InflateRect(&r,8,8);masks.push_back(r);
 }
 return true;
}
bool masksFor(HWND h,RECT frame,vector<RECT>& masks){
 if(!passwordMasks(h,masks))return false;
 for(HWND other=GetWindow(h,GW_HWNDPREV);other;other=GetWindow(other,GW_HWNDPREV)){
  if(!IsWindowVisible(other)||IsIconic(other)||processId(other)==GetCurrentProcessId())continue;
  DWORD hidden=0;RECT covered{},overlap{};
  if(SUCCEEDED(DwmGetWindowAttribute(other,DWMWA_CLOAKED,&hidden,sizeof hidden))&&hidden)continue;
  if(!GetWindowRect(other,&covered))return false;
  if(IntersectRect(&overlap,&frame,&covered))masks.push_back(overlap);
 }
 return true;
}
