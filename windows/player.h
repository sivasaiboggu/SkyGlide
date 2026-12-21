// Playback runs in a separate process, with no SkyGlide hostBridge, device
// permissions, account helper, or desktop control exposed to the page.
namespace Player {
HANDLE child = nullptr;
bool validQuery(const string& s) {
 if (s.empty() || s.size() > 2410) return false;
 for (size_t i=0;i<s.size();++i) {
  unsigned char c=s[i];
  if (isalnum(c)) continue;
  if (c!='%' || i+2>=s.size() || !isxdigit((unsigned char)s[i+1]) || !isxdigit((unsigned char)s[i+2])) return false;
  i+=2;
 }
 return true;
}
void stop() {
 if (!child) return;
 if (WaitForSingleObject(child,0)==WAIT_TIMEOUT) {
  EnumWindows([](HWND h,LPARAM data)->BOOL {
   DWORD pid=0;GetWindowThreadProcessId(h,&pid);
   if (pid==DWORD(data) && IsWindowVisible(h)) PostMessageW(h,WM_CLOSE,0,0);
   return TRUE;
  },GetProcessId(child));
 }
 CloseHandle(child);child=nullptr;
}
bool launch(const string& mode,const string& query) {
 string arg;
 if (mode=="board" && query=="2048") arg="board";
 else if(mode=="board" && query=="128")arg="tile128";
 else if ((mode=="video" || mode=="studio") && !query.empty() && query.size()<=800) {
  if(mode=="studio")arg="studio";
  for(unsigned char c:query){
   if(c<32 || c==127) return false;
   char hex[4];snprintf(hex,4,"%%%02X",c);arg+=hex;
  }
 } else return false;
 wchar_t path[MAX_PATH]{};
 DWORD n=GetModuleFileNameW(nullptr,path,MAX_PATH);
 if(!n || n>=MAX_PATH)return false;
 wstring cmd=L"\""+wstring(path)+L"\" --sky-play="+wstring(arg.begin(),arg.end());
 STARTUPINFOW start{};start.cb=sizeof start;PROCESS_INFORMATION info{};
 if(mode!="studio")stop();
 if(!CreateProcessW(path,cmd.data(),nullptr,nullptr,FALSE,0,nullptr,nullptr,&start,&info))return false;
 if(mode=="studio")CloseHandle(info.hProcess);else child=info.hProcess;
 CloseHandle(info.hThread);return true;
}
int session(HMODULE dll,const string& value) {
 if(!validQuery(value))return 1;
 const auto init=reinterpret_cast<int(*)(View,const char*)>(GetProcAddress(dll,"webview_init"));
 const auto navigate=reinterpret_cast<int(*)(View,const char*)>(GetProcAddress(dll,"webview_navigate"));
 if(!init||!navigate)return 1;
 string url=value=="board"?"https://gabrielecirulli.github.io/2048/":"https://www.youtube.com/results?search_query="+value;
 if(value=="tile128")url="https://gabrielecirulli.github.io/2048/#tile128";
 View view=createView(0,nullptr);
 if(!view)return 1;
 HWND hwnd=getWindow(view);
 if(value.rfind("studio",0)==0){
  string doc=studioPage;
  doc.replace(doc.find("@@INPUT@@"),9,value.substr(6));
  SetWindowTextW(hwnd,L"SkyGlide Studio");
  ShowWindow(hwnd,SW_MAXIMIZE);
  if(html(view,doc.c_str())<0)return 1;
  run(view);destroyView(view);return 0;
 }
 SetWindowTextW(hwnd,(value=="board"||value=="tile128")?L"SkyGlide | 2048":L"SkyGlide | YouTube");
 ShowWindow(hwnd,SW_MAXIMIZE);
 if(init(view,playController)<0 || navigate(view,url.c_str())<0)return 1;
 run(view);destroyView(view);
 return 0;
}
}
