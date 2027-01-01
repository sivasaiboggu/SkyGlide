// Use the named accessible control at the reviewed point. Labels inside a
// button often hit its Text child. Never guess coordinates or retry an input.
IUIAutomationElement* invokeTarget=nullptr;
bool invokeExpand=false,invokeEdit=false,invokeSelection=false,invokePointer=false;
void forgetInvoke(){
 if(invokeTarget)invokeTarget->Release();
 invokeTarget=nullptr;invokeEdit=false;invokeSelection=false;
}
struct AccessibleAction {
 bool pointer=false;
 Com<IUIAutomationInvokePattern> invoke;
 Com<IUIAutomationSelectionItemPattern> select;
 Com<IUIAutomationExpandCollapsePattern> expand;
 Com<IUIAutomationElement> field;
 HRESULT run(){return field.p?field->SetFocus():expand.p?expand->Expand():invoke.p?invoke->Invoke():select.p?select->Select():E_FAIL;}
};
bool draftLabel(wstring label){
 CharLowerBuffW(label.data(),DWORD(label.size()));
 return label==L"search"||label==L"search box"||label==L"search field"||label==L"search bar"||label==L"find"||label==L"filter"||
        label==L"subject"||label==L"company"||label==L"country"||label==L"title"||label==L"first name"||label==L"last name"||label==L"city";
}
bool buttonPattern(POINT p,const string& label,bool review,AccessibleAction& pattern,const string& role=""){
 Com<IUIAutomationElement> el;
 Com<IUIAutomationTreeWalker> parents;
 if(!ua||label.empty()||FAILED(ua->ElementFromPoint(p,&el.p))||!el.p)return false;
 for(int depth=0;depth<4&&el.p;++depth){
  BOOL hidden=TRUE,secret=TRUE,enabled=FALSE;
  int pid=0;CONTROLTYPEID type{};RECT rect{};BSTR name=nullptr;
  if(FAILED(el->get_CurrentControlType(&type))||
     FAILED(el->get_CurrentProcessId(&pid))||DWORD(pid)!=boundPid||
     FAILED(el->get_CurrentIsPassword(&secret))||secret||
     FAILED(el->get_CurrentIsEnabled(&enabled))||!enabled||
     FAILED(el->get_CurrentIsOffscreen(&hidden))||hidden||
     FAILED(el->get_CurrentBoundingRectangle(&rect))||!PtInRect(&rect,p))return false;
  if(type!=UIA_TextControlTypeId&&type!=UIA_ImageControlTypeId&&type!=UIA_GroupControlTypeId){
   if(FAILED(el->get_CurrentName(&name))||!name)return false;
   bool exact=label==utf(wstring(name,SysStringLen(name)));SysFreeString(name);
   if(!exact)return false;
   if(!role.empty()&&!((role=="field"&&type==UIA_EditControlTypeId)||
                      (role=="button"&&type==UIA_ButtonControlTypeId)||
                      (role=="link"&&type==UIA_HyperlinkControlTypeId)||
                      (role=="list item"&&type==UIA_ListItemControlTypeId)||
                      (role=="menu item"&&type==UIA_MenuItemControlTypeId)||
                      (role=="combo box"&&type==UIA_ComboBoxControlTypeId)||
                      (role=="tab"&&type==UIA_TabItemControlTypeId)))return false;
   const bool selection=type==UIA_TabItemControlTypeId||type==UIA_ListItemControlTypeId;
   const bool edit=type==UIA_EditControlTypeId;
   if(edit){
    BOOL focusable=FALSE;
    if(!draftLabel(wide(label))||
        FAILED(el->get_CurrentIsKeyboardFocusable(&focusable))||!focusable)return false;
    el->AddRef();pattern.field.p=el.p;
   }else if(type==UIA_ComboBoxControlTypeId){
    if(FAILED(el->GetCurrentPatternAs(UIA_ExpandCollapsePatternId,IID_IUIAutomationExpandCollapsePattern,
       (void**)&pattern.expand.p))||!pattern.expand.p)return false;
   }else if(selection){
    if(FAILED(el->GetCurrentPatternAs(UIA_SelectionItemPatternId,IID_IUIAutomationSelectionItemPattern,
       (void**)&pattern.select.p))||!pattern.select.p)return false;
   }else{
    if(type!=UIA_ButtonControlTypeId&&type!=UIA_HyperlinkControlTypeId&&type!=UIA_MenuItemControlTypeId)return false;
    if(FAILED(el->GetCurrentPatternAs(UIA_InvokePatternId,IID_IUIAutomationInvokePattern,
       (void**)&pattern.invoke.p))||!pattern.invoke.p){
     // Never retry an Invoke failure by clicking. Only use a verified,
     // named navigation button that exposes no automation pattern.
     if(type!=UIA_ButtonControlTypeId||pattern.invoke.p||
        (label!="Back"&&label!="Forward"&&label!="Search"&&label!="Home"&&
         label!="Next page"&&label!="Previous page"&&label!="Refresh"))return false;
     pattern.pointer=true;
    }
   }
   if(review){invokeExpand=pattern.expand.p!=nullptr;invokeEdit=edit;invokePointer=pattern.pointer;invokeTarget=el.p;el.p=nullptr;invokeSelection=selection;return true;}
   BOOL equal=FALSE;
   return invokeTarget&&invokeExpand==(pattern.expand.p!=nullptr)&&invokeEdit==edit&&invokePointer==pattern.pointer&&selection==invokeSelection&&SUCCEEDED(ua->CompareElements(el.p,invokeTarget,&equal))&&equal;
  }
  if(!parents.p&&(FAILED(ua->get_ControlViewWalker(&parents.p))||!parents.p))return false;
  IUIAutomationElement* parent=nullptr;
  if(FAILED(parents->GetParentElement(el.p,&parent)))return false;
  el->Release();el.p=parent;
 }
 return false;
}
