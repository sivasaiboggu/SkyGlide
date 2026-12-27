// Verify the browser's address field rather than trusting a page title.
// Ignore edits inside documents (including arbitrary HTML from a web page).
bool browserAddress(HWND hwnd,wstring& url,IUIAutomationElement** out=nullptr){
 if(!ua||!browserWindow(hwnd))return false;
 Com<IUIAutomationTreeWalker> walker;
 if(FAILED(ua->get_ControlViewWalker(&walker.p))||!walker.p)return false;
 for(auto id:{L"view_1020",L"addressEditBox",L"urlbar-input",L"omnibox"}){
  Com<IUIAutomationElement> edit;
  if(!Calculator::control(ua,hwnd,id,&edit.p))continue;
  CONTROLTYPEID kind{};BOOL flag=TRUE;
  if(FAILED(edit->get_CurrentControlType(&kind))||kind!=UIA_EditControlTypeId||
     FAILED(edit->get_CurrentIsOffscreen(&flag))||flag||
     FAILED(edit->get_CurrentIsPassword(&flag))||flag)continue;
  Com<IUIAutomationElement> node;
  edit->AddRef();node.p=edit.p;
  bool toolbar=false,verified=false;
  for(int i=0;i<24;++i){
   IUIAutomationElement* parent=nullptr;
   if(FAILED(walker->GetParentElement(node.p,&parent))||!parent)break;
   node->Release();node.p=parent;
   if(FAILED(node->get_CurrentControlType(&kind))||kind==UIA_DocumentControlTypeId)break;
   if(kind==UIA_ToolBarControlTypeId)toolbar=true;
   UIA_HWND handle{};
   if(SUCCEEDED(node->get_CurrentNativeWindowHandle(&handle))&&HWND(handle)==hwnd){verified=toolbar;break;}
  }
  if(!verified)continue;
  Com<IUIAutomationValuePattern> value;
  BSTR raw=nullptr;
  if(FAILED(edit->GetCurrentPatternAs(UIA_ValuePatternId,IID_IUIAutomationValuePattern,(void**)&value.p))||
     !value.p||FAILED(value->get_CurrentValue(&raw))||!raw)continue;
  url.assign(raw,SysStringLen(raw));SysFreeString(raw);
  if(out){edit->AddRef();*out=edit.p;}
  return true;
 }
 return false;
}
bool atSite(HWND hwnd,const wstring& origin){
  wstring url;
  if(!browserAddress(hwnd,url))return false;
  if(url.rfind(L"https://",0)==0)url.erase(0,8);
  auto host=url.substr(0,url.find(L'/'));
  auto expected=origin.substr(8,origin.size()-9);
  return host==expected||(expected.rfind(L"www.",0)==0&&host==expected.substr(4));
}
