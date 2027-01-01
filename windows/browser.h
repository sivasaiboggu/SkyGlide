// Browser chrome and the web document are separate trust domains. Never
// treat a tab rendered by a web page as a browser tab.
namespace Browser {
struct Tab {
 shared_ptr<IUIAutomationElement> element;
 string name;
 bool selected;
};
struct View {
 vector<Tab> tabs;
 shared_ptr<IUIAutomationElement> document;
 bool ambiguousDocument=false;
 const RECT* chromeArea=nullptr;
 string chromeLabels;
 // Only called outside document subtrees. Never include address field values.
 void toolbarLabel(IUIAutomationElement* el,CONTROLTYPEID type){
  if(!chromeArea||(type!=UIA_ButtonControlTypeId&&type!=UIA_TabItemControlTypeId&&
      type!=UIA_MenuItemControlTypeId))return;
  BOOL flag=TRUE;RECT r{};BSTR raw=nullptr;
  if(FAILED(el->get_CurrentIsPassword(&flag))||flag||FAILED(el->get_CurrentIsOffscreen(&flag))||flag||
     FAILED(el->get_CurrentIsEnabled(&flag))||!flag||FAILED(el->get_CurrentBoundingRectangle(&r))||IsRectEmpty(&r))return;
  POINT pt{(r.left+r.right)/2,(r.top+r.bottom)/2};
  if(!PtInRect(chromeArea,pt)||GetAncestor(WindowFromPoint(pt),GA_ROOT)!=bound||
     FAILED(el->get_CurrentName(&raw))||!raw)return;
  string name=utf(wstring(raw,SysStringLen(raw)));SysFreeString(raw);
  if(name.empty()||name.size()>100)return;
  if(!chromeLabels.empty())chromeLabels+=",";
  chromeLabels+="["+quote(name)+","+to_string(MulDiv(pt.x-chromeArea->left,1000,chromeArea->right-chromeArea->left-1))+","+
     to_string(MulDiv(pt.y-chromeArea->top,1000,chromeArea->bottom-chromeArea->top-1))+"]";
 }
 int budget=360;
 ULONGLONG deadline=GetTickCount64()+900;
 bool scan(IUIAutomationTreeWalker* walker,IUIAutomationElement* root,int depth=0){
  Com<IUIAutomationElement> child;
  if(FAILED(walker->GetFirstChildElement(root,&child.p)))return false;
  while(child.p){
   if(--budget<0||GetTickCount64()>deadline)return false;
   CONTROLTYPEID type{};
   if(FAILED(child->get_CurrentControlType(&type)))return false;
   if(chromeArea)toolbarLabel(child.p,type);
   if(type==UIA_DocumentControlTypeId){
    BOOL hidden=TRUE;
    // Chromium can expose additional top-level renderer HWND documents
    // alongside its native UIA tree. Their presence must not hide the strip.
    // Only consider the embedded document under the browser client. Never
    // descend into a document (a page can render its own tab controls).
    if(depth>0&&!ambiguousDocument&&SUCCEEDED(child->get_CurrentIsOffscreen(&hidden))&&!hidden){
     if(document){
      BOOL equal=FALSE;
      if(FAILED(ua->CompareElements(document.get(),child.p,&equal))||!equal){
       ambiguousDocument=true;document.reset();
      }
     }else{
      child->AddRef();document.reset(child.p,[](auto p){p->Release();});
     }
    }
   }else if(type==UIA_TabItemControlTypeId){
    Com<IUIAutomationSelectionItemPattern> pattern;
    BOOL selected=FALSE;BSTR raw=nullptr;
    if(tabs.size()>=128||
       FAILED(child->GetCurrentPatternAs(UIA_SelectionItemPatternId,IID_IUIAutomationSelectionItemPattern,(void**)&pattern.p))||
       !pattern.p||FAILED(pattern->get_CurrentIsSelected(&selected))||
       FAILED(child->get_CurrentName(&raw))||!raw)return false;
    string name=utf(wstring(raw,SysStringLen(raw)));SysFreeString(raw);
    if(name.empty()||name.size()>512||name.find('\0')!=string::npos)return false;
    child->AddRef();
    tabs.push_back({shared_ptr<IUIAutomationElement>(child.p,[](auto p){p->Release();}),name,!!selected});
   }else if(depth<18&&type!=UIA_EditControlTypeId&&type!=UIA_ButtonControlTypeId&&
            type!=UIA_MenuControlTypeId&&type!=UIA_ListControlTypeId&&type!=UIA_TextControlTypeId){
    if(!scan(walker,child.p,depth+1))return false;
   }
   IUIAutomationElement* next=nullptr;
   if(FAILED(walker->GetNextSiblingElement(child.p,&next)))return false;
   child->Release();child.p=next;
  }
  return true;
 }
 bool read(HWND w){
  Com<IUIAutomationTreeWalker> walker;Com<IUIAutomationElement> root;
  return ua&&browserWindow(w)&&SUCCEEDED(ua->get_ControlViewWalker(&walker.p))&&walker.p&&
   SUCCEEDED(ua->ElementFromHandle(w,&root.p))&&root.p&&scan(walker.p,root.p);
 }
};
vector<Tab> snapshot;
int snapshotTicket=-1;
bool enumerate(string& output){
 snapshot.clear();snapshotTicket=-1;
 View view;
 if(!view.read(bound)||!same())return false;
 string names="[";int current=0,index=0;
 for(auto& t:view.tabs){
  if(index++)names+=",";
  names+=quote(t.name);
  if(t.selected){if(current)return false;current=index;}
 }
 if(!current)return false;
 snapshot=std::move(view.tabs);snapshotTicket=ticket;
 output="{\"titles\":"+names+"],\"current\":"+to_string(current)+"}";
 return true;
}
bool unchanged(){
 LASTINPUTINFO info{sizeof info};
 return bound==GetForegroundWindow()&&boundPid==processId(bound)&&same()&&!protectedFocus()&&
        GetLastInputInfo(&info)&&info.dwTime==armedAt;
}
bool selectTab(int index,const string& title){
 auto old=std::move(snapshot);
 if(ticket!=snapshotTicket||index<1||index>int(old.size()))return false;
 snapshotTicket=-1;
 View view;
 if(!view.read(bound)||view.tabs.size()!=old.size())return false;
 for(size_t i=0;i<old.size();++i){
  BOOL equal=FALSE;
  if(old[i].selected!=view.tabs[i].selected||old[i].name!=view.tabs[i].name||
     FAILED(ua->CompareElements(old[i].element.get(),view.tabs[i].element.get(),&equal))||!equal)return false;
 }
 auto& t=view.tabs[index-1];
 BOOL selected=FALSE;
 Com<IUIAutomationSelectionItemPattern> pattern;
 return t.name==title&&SUCCEEDED(t.element->GetCurrentPatternAs(UIA_SelectionItemPatternId,
  IID_IUIAutomationSelectionItemPattern,(void**)&pattern.p))&&pattern.p&&unchanged()&&
  SUCCEEDED(pattern->Select())&&SUCCEEDED(pattern->get_CurrentIsSelected(&selected))&&selected;
}
bool findText(const string& needle){
 View view;
 if(needle.empty()||needle.size()>512||!view.read(bound)||!view.document)return false;
 Com<IUIAutomationTextPattern> pattern;Com<IUIAutomationTextRange> all,match;
 if(FAILED(view.document->GetCurrentPatternAs(UIA_TextPatternId,IID_IUIAutomationTextPattern,(void**)&pattern.p))||
    !pattern.p||FAILED(pattern->get_DocumentRange(&all.p))||!all.p)return false;
 BSTR value=SysAllocString(wide(needle).c_str());
 if(!value)return false;
 auto result=all->FindText(value,FALSE,TRUE,&match.p);SysFreeString(value);
 if(FAILED(result)||!match.p||!unchanged())return false;
 // Chromium can acknowledge a range scroll without moving the viewport.
 // Prefer the node's native scroll action and fall back to the range.
 Com<IUIAutomationElement> element;
 Com<IUIAutomationScrollItemPattern> item;
 if(SUCCEEDED(match->GetEnclosingElement(&element.p))&&element.p&&
    SUCCEEDED(element->GetCurrentPatternAs(UIA_ScrollItemPatternId,IID_IUIAutomationScrollItemPattern,(void**)&item.p))&&
    item.p&&unchanged())item->ScrollIntoView();
 auto visible=[&](){
  RECT doc{};
  if(FAILED(view.document->get_CurrentBoundingRectangle(&doc)))return false;
  SAFEARRAY* boxes=nullptr;
  if(FAILED(match->GetBoundingRectangles(&boxes))||!boxes)return false;
  LONG lo=0,hi=-1;
  bool ok=false;
  if(SafeArrayGetElemsize(boxes)==sizeof(double)&&SafeArrayGetDim(boxes)==1&&SUCCEEDED(SafeArrayGetLBound(boxes,1,&lo))&&
     SUCCEEDED(SafeArrayGetUBound(boxes,1,&hi))&&hi-lo<1024){
   for(LONG i=lo;i+3<=hi&&!ok;i+=4){
    double r[4]{};bool validBox=true;
    for(int j=0;j<4;++j){LONG k=i+j;if(FAILED(SafeArrayGetElement(boxes,&k,r+j)))validBox=false;}
    ok=validBox&&r[2]>0&&r[3]>0&&r[0]<doc.right&&r[1]<doc.bottom&&
       r[0]+r[2]>doc.left&&r[1]+r[3]>doc.top;
   }
  }
  SafeArrayDestroy(boxes);
  return ok;
 };
 for(int i=0;i<9&&unchanged();i++){
  if(visible())return true;
  if(i==1||i==5)match->ScrollIntoView(i==1?TRUE:FALSE);
  Sleep(35);
 }
 return false;
}
wstring destination(const string& provider,const string& query){
 if(provider!="home")return wide(searchURL(query,provider));
 auto app=webApps.find(query);
 return app==webApps.end()?wstring{}:app->second;
}
bool search(const string& provider,const string& query){
 const auto url=destination(provider,query);
 Com<IUIAutomationElement> edit,focused;Com<IUIAutomationValuePattern> value;
 wstring current;
 if(url.empty()||!browserAddress(bound,current,&edit.p)||!edit.p||
    FAILED(edit->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&value.p))||!value.p||
    !unchanged()||FAILED(edit->SetFocus()))return false;
 BSTR link=SysAllocString(url.c_str());
 if(!link)return false;
 bool written=unchanged()&&SUCCEEDED(value->SetValue(link));SysFreeString(link);
 if(!written)return false;
 BSTR raw=nullptr;
 if(FAILED(value->get_CurrentValue(&raw))||!raw)return false;
 bool exact=wstring(raw,SysStringLen(raw))==url;SysFreeString(raw);
 BOOL equal=FALSE;
 for(auto key:{VK_CONTROL,VK_MENU,VK_SHIFT,VK_LWIN,VK_RWIN})if(GetAsyncKeyState(key)<0)return false;
 return exact&&unchanged()&&SUCCEEDED(ua->GetFocusedElement(&focused.p))&&focused.p&&
  SUCCEEDED(ua->CompareElements(edit.p,focused.p,&equal))&&equal&&unchanged()&&keyInput("enter");
}
// Match encoded parameters independently. A UIA provider may expose
// spaces as '+'. A duplicate key or an unexpected filter is ambiguous.
bool verifiedSearchURL(const wstring& url,const wstring& actual){
 if(url.empty()||actual.size()>4096||actual.find(L'#')!=wstring::npos)return false;
 if(url==actual)return true;
 auto split=url.find(L'?');
 if(split==wstring::npos||actual.find(L'?')!=split||actual.compare(0,split,url,0,split))return false;
 auto params=[&](const wstring& s,map<wstring,wstring>& values){
  size_t pos=split+1;
  while(pos<s.size()){
   auto end=s.find(L'&',pos),equal=s.find(L'=',pos);
   if(equal==wstring::npos||equal>=end||equal==pos||values.size()>=16)return false;
   auto key=s.substr(pos,equal-pos);
   if(key.find_first_not_of(L"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_")!=wstring::npos)return false;
   auto value=s.substr(equal+1,end==wstring::npos?end:end-equal-1);
   for(size_t i=0;(i=value.find(L"%20",i))!=wstring::npos;i++)value.replace(i,3,L"+");
   if(!values.emplace(key,value).second)return false;
   if(end==wstring::npos)return true;
   pos=end+1;
  }
  return false;
 };
 map<wstring,wstring> expected,seen;
 if(!params(url,expected)||!params(actual,seen))return false;
 for(auto name:{L"source",L"sourceid",L"ie",L"oq",L"gs_lcrp",L"ved",L"ei",L"sca_esv",L"client"})
  if(!expected.count(name))seen.erase(name);
 return expected==seen;
}
// Use the document URL, not an uncommitted edit in the address bar.
bool results(HWND hwnd,const string& provider,const string& query){
 auto url=destination(provider,query);
 View view;Com<IUIAutomationValuePattern> value;BSTR raw=nullptr;
 if(url.empty()||!view.read(hwnd)||!view.document||
    FAILED(view.document->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&value.p))||
    !value.p||FAILED(value->get_CurrentValue(&raw))||!raw)return false;
 wstring actual(raw,SysStringLen(raw));SysFreeString(raw);
 if(provider=="home")return actual.rfind(url,0)==0;
 return verifiedSearchURL(url,actual);
}
}
