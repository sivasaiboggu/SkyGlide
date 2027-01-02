// Included inside GeminiPreview. The UI thread owns one immutable proposal.
// No command string, path, virtual key code or arbitrary clipboard paste is accepted.
namespace Action {
struct Clipboard {
 HGLOBAL previous=nullptr;
 DWORD sequence=0;
 ~Clipboard(){restore();if(previous)GlobalFree(previous);}
 bool begin(const wstring& text){
  if(!bar||!OpenClipboard(bar))return false;
  struct Close{bool open=true;~Close(){if(open)CloseClipboard();}} close;
  // Do not flatten files, rich text, images or private clipboard formats.
  SetLastError(ERROR_SUCCESS);
  for(UINT f=EnumClipboardFormats(0);f;f=EnumClipboardFormats(f))
   if(f!=CF_TEXT&&f!=CF_UNICODETEXT&&f!=CF_OEMTEXT&&f!=CF_LOCALE)return false;
  if(GetLastError()!=ERROR_SUCCESS)return false;
  if(CountClipboardFormats()){
   auto old=GetClipboardData(CF_UNICODETEXT);
   SIZE_T size=old?GlobalSize(old):0;
   if(!size||size>1024*1024)return false;
   previous=GlobalAlloc(GMEM_MOVEABLE,size);
   auto from=GlobalLock(old),to=previous?GlobalLock(previous):nullptr;
   if(from&&to)memcpy(to,from,size);
   if(from)GlobalUnlock(old);
   if(to)GlobalUnlock(previous);
   if(!from||!to)return false;
  }
  auto bytes=(text.size()+1)*sizeof(wchar_t);
  auto data=GlobalAlloc(GMEM_MOVEABLE,bytes);
  auto buffer=data?GlobalLock(data):nullptr;
  if(!buffer){if(data)GlobalFree(data);return false;}
  memcpy(buffer,text.c_str(),bytes);GlobalUnlock(data);
  UINT exclude=RegisterClipboardFormatW(L"ExcludeClipboardContentFromMonitorProcessing");
  auto flag=GlobalAlloc(GMEM_MOVEABLE|GMEM_ZEROINIT,sizeof(DWORD));
  if(!exclude||!flag||!EmptyClipboard()){
   GlobalFree(data);if(flag)GlobalFree(flag);return false;
  }
  bool excluded=SetClipboardData(exclude,flag)!=nullptr;
  if(!excluded)GlobalFree(flag);
  if(!excluded||!SetClipboardData(CF_UNICODETEXT,data)){
   GlobalFree(data);EmptyClipboard();
   if(previous&&SetClipboardData(CF_UNICODETEXT,previous))previous=nullptr;
   return false;
  }
  // Windows may finish synthesizing text formats when the writer closes.
  // Only claim the resulting sequence if we still own this clipboard.
  if(!CloseClipboard())return false;
  close.open=false;
  sequence=GetClipboardSequenceNumber();
  return owns();
 }
 bool owns()const{return sequence&&sequence==GetClipboardSequenceNumber()&&GetClipboardOwner()==bar;}
 bool restore(){
  if(!owns()){sequence=0;return true;}
  if(!OpenClipboard(bar))return false;
  bool ok=true;
  if(owns()){
   ok=EmptyClipboard()!=0;
   if(ok&&previous){
    ok=SetClipboardData(CF_UNICODETEXT,previous)!=nullptr;
    if(ok)previous=nullptr;
   }
  }
  CloseClipboard();if(ok)sequence=0;
  return ok;
 }
};
struct Step {
 string kind,value,label,fieldName;
 POINT point{},origin{},last{};
 RECT rect{};
 CONTROLTYPEID role=0;
 Com<IUIAutomationElement> element;
 HWND editor=nullptr;
 wstring text;
 Clipboard clip;
 vector<COLORREF> before;
 bool pointer=false,review=false,committed=false,delivered=false;
 ULONGLONG began=0;
};
unique_ptr<Step> pending;
bool enabled=false,spent=false;
LASTINPUTINFO consent{sizeof consent};
void reset(){
 pending.reset();enabled=spent=false;consent.dwTime=0;
}
bool idle(){
 LASTINPUTINFO now{sizeof now};
 if(!GetLastInputInfo(&now)||now.dwTime!=consent.dwTime)return false;
 for(int key:{VK_CONTROL,VK_SHIFT,VK_MENU,VK_LWIN,VK_RWIN,VK_ESCAPE,VK_LBUTTON,VK_RBUTTON,VK_MBUTTON})
  if(GetAsyncKeyState(key)<0)return false;
 return true;
}
bool allowed(const string& kind,const string& value){
 if(kind=="type"){wstring text;return Notepad::literal(value,text);}
 if(kind=="scroll")return value=="up"||value=="down"||value=="left"||value=="right";
 if(kind=="zoom_in"||kind=="zoom_out")return value==(kind=="zoom_in"?"zoom in":"zoom out");
 if(kind=="hotkey"){
  for(auto key:{"find","select all","copy","undo","new tab","close tab","address bar","zoom in",
      "zoom out","reset zoom","tab","shift tab","enter","escape","space","go back","go forward"})
   if(value==key)return true;
  return false;
 }
 return value.empty()&&(kind=="click"||kind=="double_click"||kind=="right_click"||kind=="wait");
}
// Named drafts require an exact user-provided label in the active document.
// Resolve only public Edit roles. Never inspect text values to find a match.
bool namedEditor(Step& s, bool first, Com<IUIAutomationValuePattern>& value, bool readback=false){
 if(!task||!current()||!idle()||!ua||s.kind!="type"||s.fieldName.empty()||
    s.fieldName.size()>160||taskGoal.find(quote(s.fieldName))==string::npos||
    taskGoal.find(quote(s.value))==string::npos)return false;
 Browser::View page;
 Com<IUIAutomationElement> root,chosen;
 if(browserWindow(bound)){
  if(!page.read(bound)||!page.document||page.ambiguousDocument)return false;
  root.p=page.document.get();root->AddRef();
 }else if(FAILED(ua->ElementFromHandle(bound,&root.p))||!root.p)return false;
 VARIANT v{};v.vt=VT_I4;v.lVal=UIA_EditControlTypeId;
 Com<IUIAutomationCondition> filter;
 Com<IUIAutomationElementArray> edits;
 int n=0;
 if(FAILED(ua->CreatePropertyCondition(UIA_ControlTypePropertyId,v,&filter.p))||!filter.p||
    FAILED(root->FindAll(TreeScope_Descendants,filter.p,&edits.p))||!edits.p||
    FAILED(edits->get_Length(&n))||n<1||n>64)return false;
 for(int i=0;i<n;++i){
  Com<IUIAutomationElement> field;
  BOOL flag=TRUE;
  if(FAILED(edits->GetElement(i,&field.p))||!field.p||
     FAILED(field->get_CurrentIsPassword(&flag)))return false;
  if(flag)continue;
  if(FAILED(field->get_CurrentIsOffscreen(&flag)))return false;
  if(flag)continue;
  BSTR raw=nullptr;
  if(FAILED(field->get_CurrentName(&raw)))return false;
  const bool match=raw&&utf(wstring(raw,SysStringLen(raw)))==s.fieldName;
  SysFreeString(raw);
  if(!match)continue;
  if(chosen.p)return false;
  chosen.p=field.p;chosen->AddRef();
 }
 BOOL ok=FALSE;RECT box{};int pid=0;
 if(!chosen.p||FAILED(chosen->get_CurrentProcessId(&pid))||DWORD(pid)!=boundPid||
    FAILED(chosen->get_CurrentIsEnabled(&ok))||!ok||
    FAILED(chosen->get_CurrentBoundingRectangle(&box))||IsRectEmpty(&box))return false;
 POINT center{(box.left+box.right)/2,(box.top+box.bottom)/2};
 if(!PtInRect(&area,center)||!hit(center))return false;
 if(!first&&(!EqualRect(&s.rect,&box)||FAILED(ua->CompareElements(chosen.p,s.element.p,&ok))||!ok))return false;
 if(FAILED(chosen->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&value.p))||
    !value.p||FAILED(value->get_CurrentIsReadOnly(&ok))||ok||
    FAILED(chosen->get_CurrentIsPassword(&ok))||ok)return false;
 BSTR raw=nullptr;
 if(FAILED(value->get_CurrentValue(&raw)))return false;
 bool matches=readback?(raw&&wstring(raw,SysStringLen(raw))==s.text):SysStringLen(raw)==0;
 SysFreeString(raw);
 if(!matches||!current()||!idle())return false;
 if(first){
  s.rect=box;s.label=s.fieldName;s.role=UIA_EditControlTypeId;
  s.element.p=chosen.p;chosen->AddRef();
 }
 return true;
}
bool inspect(Step& s,bool first){
 if(!current()||allDisplays||!ua||!idle())return false;
 if(s.kind=="wait")return true;
 if(!s.fieldName.empty()){
  Com<IUIAutomationValuePattern> value;
  return namedEditor(s,first,value);
 }
 if(s.pointer){
  vector<RECT> boxes;
  if(!hit(s.point)||!masks(boxes))return false;
  for(auto& box:boxes)if(PtInRect(&box,s.point))return false;
 }
 Com<IUIAutomationElement> el;
 if(FAILED(s.pointer?ua->ElementFromPoint(s.point,&el.p):ua->GetFocusedElement(&el.p))||!el.p)return false;
 BOOL b=TRUE;RECT r{};CONTROLTYPEID role{};BSTR name=nullptr;
 if(FAILED(el->get_CurrentIsPassword(&b))||b||FAILED(el->get_CurrentIsEnabled(&b))||!b||
    FAILED(el->get_CurrentIsOffscreen(&b))||b||FAILED(el->get_CurrentControlType(&role))||
    FAILED(el->get_CurrentBoundingRectangle(&r))||IsRectEmpty(&r)||
    (s.pointer&&!PtInRect(&r,s.point))||FAILED(el->get_CurrentName(&name)))return false;
 string label=name?utf(wstring(name,SysStringLen(name))):"";
 SysFreeString(name);
 if(label.size()>160||any_of(label.begin(),label.end(),[](unsigned char c){return c<32;}))return false;
 if(first){
  s.rect=r;s.label=label;s.role=role;s.element.p=el.p;el->AddRef();
 }else if(label!=s.label||role!=s.role||!EqualRect(&r,&s.rect)||
          FAILED(ua->CompareElements(s.element.p,el.p,&b))||!b)return false;
 if(s.kind=="type"){
  Com<IUIAutomationValuePattern> field;
  if(Notepad::officialApp(bound)){
   DWORD caret=0;DWORD_PTR chars=0;Com<IUIAutomationElement> edit;
   HWND h=Notepad::documentEditor(bound,edit,caret);
   if(!h||caret||!Notepad::length(h,chars)||chars||(!first&&h!=s.editor))return false;
   s.editor=h;
  }else if(!emptyField(el.p,field,""))return false;
 }
 return current()&&idle();
}
bool safeRole(CONTROLTYPEID role){
 return role==UIA_ButtonControlTypeId||role==UIA_HyperlinkControlTypeId||
        role==UIA_TabItemControlTypeId||role==UIA_MenuItemControlTypeId;
}
string stage(const vector<string>& a){
 if(!enabled||spent||pending||!markerAllowed||!allowed(a[4],a[7])||
    !coordinate(a[5])||!coordinate(a[6]))return {};
 auto step=make_unique<Step>();auto& s=*step;
 s.kind=a[4];s.value=a[7];
 if(s.kind=="type"&&a.size()>8)s.fieldName=a[8];
 s.pointer=s.kind=="click"||s.kind=="double_click"||s.kind=="right_click"||s.kind=="scroll";
 if(s.kind=="type"&&!Notepad::literal(s.value,s.text))return {};
 s.point={area.left+MulDiv(atoi(a[5].c_str()),area.right-area.left-1,1000),
          area.top+MulDiv(atoi(a[6].c_str()),area.bottom-area.top-1,1000)};
 if(!inspect(s,true))return {};
 s.review=(s.pointer&&s.kind!="scroll"&&!safeRole(s.role))||
          (s.kind=="hotkey"&&(s.value=="enter"||s.value=="space"||s.value=="undo"||
           s.value=="close tab"||s.value=="copy"||s.value=="select all"));
 if(s.pointer){
  s.before=sample(s.point);
  if(s.before.empty())return {};
  mark(s.point,"circle","",300);
 }
 pending=std::move(step);
 markerAllowed=false;expires=GetTickCount64()+30000;
 return "{\"label\":"+quote(s.label)+",\"review\":"+(s.review?"true":"false")+"}";
}
bool pasteVerified(Step& s){
 // Notepad adds an unsaved-change prefix to its window title after a paste.
 if(s.editor){
  if(!bound||locked||bound!=GetForegroundWindow()||boundPid!=processId(bound)||
     !IsChild(bound,s.editor)||protectedFocus())return false;
 }else if(!current())return false;
 Com<IUIAutomationElement> focused;BOOL equal=FALSE;
 if(FAILED(ua->GetFocusedElement(&focused.p))||!focused.p||
    FAILED(ua->CompareElements(focused.p,s.element.p,&equal))||!equal)return false;
 if(s.editor){
  wchar_t buffer[242]{};DWORD_PTR n=0;
  return SendMessageTimeoutW(s.editor,WM_GETTEXT,242,(LPARAM)buffer,SMTO_BLOCK|SMTO_ABORTIFHUNG,100,&n)&&
         n==s.text.size()&&wstring(buffer,n)==s.text;
 }
 BOOL password=TRUE;
 if(FAILED(focused->get_CurrentIsPassword(&password))||password)return false;
 Com<IUIAutomationValuePattern> field;
 if(FAILED(focused->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&field.p))||!field.p)return false;
 BSTR value=nullptr;
 if(FAILED(field->get_CurrentValue(&value)))return false;
 bool ok=value&&wstring(value,SysStringLen(value))==s.text;
 SysFreeString(value);return ok;
}
bool pointerInput(const Step& s){
 INPUT in[4]{};for(auto& i:in)i.type=INPUT_MOUSE;
 int count=s.kind=="double_click"?4:2;
 if(s.kind=="scroll"){
  count=1;bool horizontal=s.value=="right"||s.value=="left";
  in[0].mi.dwFlags=horizontal?MOUSEEVENTF_HWHEEL:MOUSEEVENTF_WHEEL;
  in[0].mi.mouseData=(s.value=="up"||s.value=="right")?360:-360;
 }else{
  bool right=s.kind=="right_click";
  for(int i=0;i<count;i++)in[i].mi.dwFlags=i%2?(right?MOUSEEVENTF_RIGHTUP:MOUSEEVENTF_LEFTUP):
                                                    (right?MOUSEEVENTF_RIGHTDOWN:MOUSEEVENTF_LEFTDOWN);
 }
 UINT sent=SendInput(count,in,sizeof(INPUT));
 if(count>1&&sent%2)SendInput(1,&in[1],sizeof(INPUT));
 return sent==UINT(count);
}
// Advance from the panel's cancellable timer. Never block the host for a cursor flight.
string advance(bool begin,const string& authority){
 if(!enabled||!pending||!current())return {};
 Step& s=*pending;
 if(begin){
  if(spent||s.committed||(authority!="once"&&authority!="routine")||
     (s.review&&authority!="once"))return {};
  if(authority=="once"&&!GetLastInputInfo(&consent))return {};
  spent=true;s.committed=true;
  if(s.pointer){unmark();DwmFlush();}
  if(!inspect(s,false))return {};
  if(s.pointer){
   if(sample(s.point)!=s.before||!GetCursorPos(&s.origin))return {};
   s.last=s.origin;
   mark(s.point,"circle","",300);
  }
  s.began=GetTickCount64();
  if(s.kind=="type"){
   if(!s.fieldName.empty()){
    Com<IUIAutomationValuePattern> field;
    if(!namedEditor(s,false,field))return {};
    BSTR literal=SysAllocStringLen(s.text.data(),static_cast<UINT>(s.text.size()));
    if(!literal)return {};
    s.delivered=SUCCEEDED(field->SetValue(literal));
    SysFreeString(literal);
    return s.delivered?"pending":"";
   }
   if(!s.clip.begin(s.text)||!s.clip.owns()||!inspect(s,false)||!s.clip.owns())return {};
   if(s.editor){
    DWORD_PTR ignored=0;
    bool ok=SendMessageTimeoutW(s.editor,WM_PASTE,0,0,SMTO_ABORTIFHUNG|SMTO_BLOCK,300,&ignored)!=0;
    bool restored=s.clip.restore();
    return ok&&restored&&pasteVerified(s)?"verified":"";
   }
   s.delivered=keyInput("paste");
   return s.delivered?"pending":"";
  }
  if(!s.pointer&&s.kind!="wait")return keyInput(s.value)?"sent":"";
 }else if(!spent||!s.committed)return {};
 auto ms=GetTickCount64()-s.began;
 if(s.kind=="type"){
  if(!s.delivered)return {};
  if(!s.fieldName.empty()){
   Com<IUIAutomationValuePattern> field;
   if(namedEditor(s,false,field,true))return "verified";
   return ms<950&&idle()?"pending":"";
  }
  bool verified=pasteVerified(s);
  if(!verified&&ms<1200)return "pending";
  if(!s.clip.restore())return ms<1600?"pending":"";
  return verified?"verified":"";
 }
 if(!idle()||ms>2000||s.delivered)return {};
 if(s.kind=="wait")return ms>=300?"waited":"pending";
 if(!s.pointer)return {};
 POINT pos{};
 if(!GetCursorPos(&pos)||pos.x!=s.last.x||pos.y!=s.last.y)return {};
 double t=reduced?1.:min(1.,double(ms)/300.);
 t=t*t*(3.-2.*t);
 POINT next{LONG(lround(s.origin.x+(s.point.x-s.origin.x)*t)),LONG(lround(s.origin.y+(s.point.y-s.origin.y)*t))};
 if(!SetCursorPos(next.x,next.y)||!GetLastInputInfo(&consent))return {};
 s.last=next;
 if(t<1.)return "pending";
 unmark();DwmFlush();
 if(!inspect(s,false)||!GetCursorPos(&pos)||pos.x!=s.point.x||pos.y!=s.point.y||!idle())return {};
 s.delivered=pointerInput(s);
 if(s.delivered&&!reduced)mark(s.point,"","",0,true);
 return s.delivered?"sent":"";
}
}
