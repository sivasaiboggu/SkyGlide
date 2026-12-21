// Optional interoperability with a separately installed Nyx runtime.
// There is no shell, remote listener, user-supplied path or command-line goal.
#pragma once
namespace NyxBridge {
wstring directory(){
 PWSTR base=nullptr;
 if(FAILED(SHGetKnownFolderPath(FOLDERID_LocalAppData,0,nullptr,&base)))return {};
 wstring dir=wstring(base)+L"\\Programs\\Nyx";CoTaskMemFree(base);
 for(auto part:{L"",L"\\python",L"\\nyx",L"\\nyx.exe",L"\\python\\python.exe",L"\\nyx\\v2_stream.py"}){
  DWORD attr=GetFileAttributesW((dir+part).c_str());
  if(attr==INVALID_FILE_ATTRIBUTES||(attr&FILE_ATTRIBUTE_REPARSE_POINT))return {};
 }
 return dir;
}
wstring display(HWND window){
 MONITORINFO info{sizeof(info)};
 if(!GetMonitorInfoW(MonitorFromWindow(window,MONITOR_DEFAULTTONULL),&info))return {};
 const auto& r=info.rcMonitor;
 return to_wstring(r.left)+L","+to_wstring(r.top)+L","+to_wstring(r.right)+L","+to_wstring(r.bottom);
}
vector<wchar_t> environment(bool record){
 vector<wstring> vars;
 LPWCH source=GetEnvironmentStringsW();
 if(!source)return {};
 for(auto p=source;*p;p+=wcslen(p)+1){
  // Preserve the installed user's configured provider. Drop Python startup
  // overrides, Nyx debug switches, and inherited approval overrides.
  if(*p!=L'='&&_wcsnicmp(p,L"SLIP_",5)&&_wcsnicmp(p,L"NYX_",4)&&
     _wcsnicmp(p,L"SKYGLIDE_",9)&&_wcsnicmp(p,L"PYTHON",6))vars.emplace_back(p);
 }
 FreeEnvironmentStringsW(source);
 vars.emplace_back(L"SLIP_MIN_CALLS=0");
 vars.emplace_back(L"SLIP_MCP_CONFIRM=block");
 vars.emplace_back(record?L"SLIP_RUNLOG=1":L"SLIP_RUNLOG=0");
 vars.emplace_back(L"SLIP_INSTANT=0");
 sort(vars.begin(),vars.end(),[](const wstring& a,const wstring& b){return _wcsicmp(a.c_str(),b.c_str())<0;});
 vector<wchar_t> block;
 for(auto& item:vars)block.insert(block.end(),item.c_str(),item.c_str()+item.size()+1);
 block.push_back(0);
 return block;
}
string run(const wstring& dir,const wstring& rect,HWND window,DWORD pid,int gen,
           const string& goal,bool live,bool record){
 static mutex lock;
 unique_lock<mutex> gate(lock,try_to_lock);
 if(!gate.owns_lock()||gen!=epoch)return {};
 BundledPlan::WindowWorker job{window,pid,dir,environment(record)};
 if(job.environment.empty()||!job.current())return {};
 wstring exe=dir+L"\\python\\python.exe";
 wstring args=L"\""+exe+L"\" -E -s -u -X utf8 \""+dir+L"\\nyx\\v2_stream.py\" --execute --goal-stdin --confirm block --max-steps 40 --timeout 180 --allow-apps= --display="+rect+L" --hwnd "+to_wstring((uintptr_t)window);
 if(live)args+=L" --voice --speak";
 return BundledPlan::exchangeWithWorker(exe,args,goal,gen,2*1024*1024,195000,&job);
}
}
