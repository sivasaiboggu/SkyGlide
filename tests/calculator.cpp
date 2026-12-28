// On the disposable runner, only interact with an actual Windows Calculator.
#define UNICODE
#define _UNICODE
#define NOMINMAX
#undef _WIN32_WINNT
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <initguid.h>
#include <uiautomation.h>
#include <string>
#include <cstdio>
using namespace std;
template<class T> struct Com{
 T* p=nullptr;
 T* operator->(){return p;}
 ~Com(){if(p)p->Release();}
};
#include "../windows/calculator.h"
#include "../windows/calculator_identity.h"
int main(){
 if(FAILED(CoInitializeEx(nullptr,COINIT_APARTMENTTHREADED)))return 1;
 Com<IUIAutomation> api;
 if(FAILED(CoCreateInstance(CLSID_CUIAutomation,nullptr,CLSCTX_INPROC_SERVER,IID_IUIAutomation,(void**)&api.p)))return 2;
 for(int i=0;i<60;i++){
  Sleep(150);
  HWND w=GetForegroundWindow();
  if(!Calculator::official(w)||Calculator::display(api.p,w).empty())continue;
  auto current=[&](){return w==GetForegroundWindow()&&Calculator::official(w);};
  auto waitDisplay=[&](wstring expected){
   auto end=GetTickCount64()+2400;
   do{
    if(!current())return false;
    auto value=Calculator::display(api.p,w);
    if(value==expected||(value.size()>expected.size()&&value.substr(value.size()-expected.size()-1)==L" "+expected))return true;
    Sleep(30);
   }while(GetTickCount64()<end);
   return false;
  };
  for(auto trial:{pair<string,wstring>{"7+6=",L"13"},{"0.18*2450=",L"441"}}){
   if(!Calculator::press(api.p,w,'C',current)||!waitDisplay(L"0"))return 3;
   for(auto key:trial.first)if(!Calculator::press(api.p,w,key,current))return 4;
   if(!waitDisplay(trial.second))return 5;
  }
  puts("PASS native Calculator UI Automation verified 7 + 6 = 13 and 18 percent of 2450 = 441");
  return 0;
 }
 puts("No verified modern Calculator display in the foreground.");
 return 6;
}
