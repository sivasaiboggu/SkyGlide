#pragma once
// The modern Calculator may be a direct top-level window or a child of
// the Windows 10 app frame. A matching executable basename is insufficient.
namespace Calculator {
inline bool packaged(HWND h){
 using ReadFamily=LONG(WINAPI*)(HANDLE,UINT32*,PWSTR);
 static const auto read=reinterpret_cast<ReadFamily>(GetProcAddress(GetModuleHandleW(L"kernel32.dll"),"GetPackageFamilyName"));
 if(!read)return false;
 DWORD pid=0;GetWindowThreadProcessId(h,&pid);
 HANDLE p=OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION,FALSE,pid);
 if(!p)return false;
 wchar_t family[128]{};
 UINT32 size=128;
 const auto status=read(p,&size,family);
 CloseHandle(p);
 return status==ERROR_SUCCESS&&!_wcsicmp(family,L"Microsoft.WindowsCalculator_8wekyb3d8bbwe");
}
inline bool official(HWND h){
 if(!h)return false;
 if(packaged(h))return true;
 wchar_t type[64]{};
 if(!GetClassNameW(h,type,64)||wcscmp(type,L"ApplicationFrameWindow"))return false;
 for(HWND child=GetWindow(h,GW_CHILD);child;child=GetWindow(child,GW_HWNDNEXT)){
  if(IsWindowVisible(child)&&packaged(child))return true;
 }
 return false;
}
}
