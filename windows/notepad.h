// Separate from generic dictation. Only review can populate this ticket;
// committing it takes a ticket ID, never new text, coordinates or a path.
namespace Notepad {
struct Draft {
 HWND window=nullptr;
 DWORD pid=0;
 int id=0;
 HWND editor=nullptr;
 DWORD caret=0;
 DWORD_PTR chars=0;
 ULONGLONG expires=0;
 wstring text;
 string caption;
 Com<IUIAutomationElement> field;
};
unique_ptr<Draft> draft;

bool officialApp(HWND window){
 if(!appMatches(window,"notepad"))return false;
 auto path=executable(window);
 wchar_t system[MAX_PATH]{},windows[MAX_PATH]{};
 if(GetSystemDirectoryW(system,MAX_PATH)&&!_wcsicmp(path.c_str(),(wstring(system)+L"\\notepad.exe").c_str()))return true;
 if(GetWindowsDirectoryW(windows,MAX_PATH)&&!_wcsicmp(path.c_str(),(wstring(windows)+L"\\notepad.exe").c_str()))return true;
 HANDLE process=OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION,FALSE,processId(window));
 if(!process)return false;
 wchar_t family[128]{};UINT32 length=128;
 const auto result=GetPackageFamilyName(process,&length,family);
 CloseHandle(process);
 return result==ERROR_SUCCESS&&!_wcsicmp(family,L"Microsoft.WindowsNotepad_8wekyb3d8bbwe");
}

bool position(HWND edit,DWORD& caret){
 DWORD end=0;DWORD_PTR ignored=0;
 return SendMessageTimeoutW(edit,EM_GETSEL,(WPARAM)&caret,(LPARAM)&end,
                            SMTO_ABORTIFHUNG|SMTO_BLOCK,200,&ignored)&&caret==end;
}
bool length(HWND edit,DWORD_PTR& chars){
 return SendMessageTimeoutW(edit,WM_GETTEXTLENGTH,0,0,
                            SMTO_ABORTIFHUNG|SMTO_BLOCK,200,&chars);
}

HWND documentEditor(HWND window,Com<IUIAutomationElement>& el,DWORD& caret){
 BOOL password=TRUE,enabled=FALSE,offscreen=TRUE,focused=FALSE;
 int pid=0;CONTROLTYPEID type{};RECT rect{};
 UIA_HWND native=nullptr;
 if(!ua||FAILED(ua->GetFocusedElement(&el.p))||!el.p||
    FAILED(el->get_CurrentProcessId(&pid))||DWORD(pid)!=processId(window)||
    FAILED(el->get_CurrentControlType(&type))||(type!=UIA_DocumentControlTypeId&&type!=UIA_EditControlTypeId)||
    FAILED(el->get_CurrentHasKeyboardFocus(&focused))||!focused||
    FAILED(el->get_CurrentIsEnabled(&enabled))||!enabled||
    FAILED(el->get_CurrentIsOffscreen(&offscreen))||offscreen||
    FAILED(el->get_CurrentIsPassword(&password))||password||
    FAILED(el->get_CurrentBoundingRectangle(&rect))||rect.bottom-rect.top<50||
    FAILED(el->get_CurrentNativeWindowHandle(&native))||!native)return nullptr;
 HWND edit=reinterpret_cast<HWND>(native);
 GUITHREADINFO info{sizeof(info)};
 wchar_t name[32]{};
 if(!IsChild(window,edit)||processId(edit)!=DWORD(pid)||
    !GetGUIThreadInfo(GetWindowThreadProcessId(window,nullptr),&info)||info.hwndFocus!=edit||
    !GetClassNameW(edit,name,32)||(wcscmp(name,L"Edit")&&wcscmp(name,L"RichEditD2DPT")))return nullptr;
 const auto style=GetWindowLongPtrW(edit,GWL_STYLE);
 if(!(style&ES_MULTILINE)||(style&(ES_READONLY|ES_PASSWORD))||!position(edit,caret))return nullptr;
 return edit;
}

bool literal(const string& bytes,wstring& out){
 if(bytes.empty()||bytes.size()>960)return false;
 int n=MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,bytes.data(),int(bytes.size()),nullptr,0);
 if(n<1||n>240)return false;
 out.resize(n);
 if(MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,bytes.data(),int(bytes.size()),out.data(),n)!=n)return false;
 return none_of(out.begin(),out.end(),[](wchar_t c){
  return c<32||(c>=0x7f&&c<=0x9f)||(c>=0x2028&&c<=0x202e)||(c>=0x2066&&c<=0x2069);
 });
}

void clear(){draft.reset();}
int review(const string& bytes){
 clear();
 auto next=make_unique<Draft>();
 if(!literal(bytes,next->text)||!focus()||sensitiveApp(target)||!officialApp(target))return 0;
 next->editor=documentEditor(target,next->field,next->caret);
 if(!next->editor||!length(next->editor,next->chars))return 0;
 next->window=target;next->pid=processId(target);next->caption=title(target);
 next->expires=GetTickCount64()+30000;next->id=++ticket;
 const int id=next->id;draft=std::move(next);
 return id;
}
bool write(const string& id){
 auto reviewed=std::move(draft);
 const bool approved=armed;armed=false;
 if(!reviewed||!approved||id!=to_string(reviewed->id)||reviewed->id!=ticket||
    GetTickCount64()>=reviewed->expires||reviewed->window!=target||processId(target)!=reviewed->pid)return false;
 // The review itself is non-activating. A focus change is a cancellation,
 // not permission to bring Notepad forward and type there.
 if(target!=GetForegroundWindow()||title(target)!=reviewed->caption||!officialApp(target)||sensitiveApp(target))return false;
 Com<IUIAutomationElement> now;BOOL sameField=FALSE;
 DWORD caret=0;DWORD_PTR before=0;
 if(documentEditor(target,now,caret)!=reviewed->editor||caret!=reviewed->caret||
    FAILED(ua->CompareElements(now.p,reviewed->field.p,&sameField))||!sameField||
    !length(reviewed->editor,before)||before!=reviewed->chars)return false;
 LASTINPUTINFO input{sizeof input};
 if(!GetLastInputInfo(&input)||input.dwTime!=armedAt||GetForegroundWindow()!=reviewed->window||
    title(target)!=reviewed->caption||!IsChild(target,reviewed->editor)||
    processId(reviewed->editor)!=reviewed->pid)return false;
 // Send to this exact editor HWND, not to the global input queue. Actual
 // focus changes cannot redirect the message to another application's field.
 // TRUE allows Notepad's own Undo. Never retry an uncertain result.
 ++ticket;
 DWORD_PTR result=0,after=0;
 if(!SendMessageTimeoutW(reviewed->editor,EM_REPLACESEL,TRUE,(LPARAM)reviewed->text.c_str(),
                         SMTO_ABORTIFHUNG|SMTO_BLOCK,300,&result))return false;
 if(!length(reviewed->editor,after)||after!=before+reviewed->text.size()||
    !position(reviewed->editor,caret)||caret!=reviewed->caret+reviewed->text.size())return false;
 // Only an originally empty document may be read back. Existing notes stay private.
 if(before)return true;
 Com<IUIAutomationElement> finalField;
 BOOL unchanged=FALSE;
 if(GetForegroundWindow()!=reviewed->window||processId(reviewed->window)!=reviewed->pid||
    documentEditor(reviewed->window,finalField,caret)!=reviewed->editor||
    FAILED(ua->CompareElements(finalField.p,reviewed->field.p,&unchanged))||!unchanged||
    caret!=after||after>240)return false;
 wchar_t readback[242]{};
 DWORD_PTR copied=0;
 const bool exact=SendMessageTimeoutW(reviewed->editor,WM_GETTEXT,after+2,(LPARAM)readback,
                                      SMTO_ABORTIFHUNG|SMTO_BLOCK,300,&copied)&&
                  copied==after&&reviewed->text.compare(0,after,readback,copied)==0;
 SecureZeroMemory(readback,sizeof readback);
 return exact&&GetForegroundWindow()==reviewed->window&&processId(reviewed->editor)==reviewed->pid;
}
}
