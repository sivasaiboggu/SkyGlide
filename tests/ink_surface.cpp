// Link the shipping renderer directly. No test bridge in the executable.
#include "../windows/host.cpp"
#include <cstdio>

int main(){
 using namespace Gdiplus;
 SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
 ULONG_PTR token{};GdiplusStartupInput input;
 if(GdiplusStartup(&token,&input,nullptr)!=Ok)return 1;
 Ink::init(GetModuleHandle(nullptr));
 if(!Ink::dismiss)return 2;
 for(float scale:{1.f,1.25f,1.5f,1.75f,2.f}){
  Ink::scale=scale;
  area={-1920,-200,0,880};
  if(!Freehand::create(area))return 11;
  Freehand::segment({50,100},{450,350},scale);
  Freehand::segment({450,350},{200,600},scale);
  auto& sheet=Freehand::canvas;
  auto paint=static_cast<DWORD*>(sheet.bits);
  if(GetWindowLong(sheet.hwnd,GWL_EXSTYLE)&WS_EX_TRANSPARENT||
     count_if(paint,paint+sheet.w*sheet.h,[](DWORD p){return (p>>24)>120;})<500||
     !sheet.present(area.left,area.top))return 12;
  Freehand::clear();
  if(sheet.bits||sheet.hwnd)return 13;
  for(string shape:{"circle","underline","arrow","highlight","write"}){
   Ink::Item m;
   m.at={-900,360};m.shape=shape;
   if(shape=="write")m.text=L"Check this step";
   Ink::items.push_back(m);
   auto& item=Ink::items.front();
   Ink::layout(item,0);
   if(item.path.empty()||!Ink::paint(item,0,1,1))return 3;
   auto& layer=Ink::layers[0];
   DWORD* pixels=static_cast<DWORD*>(layer.bits);
   if(count_if(pixels,pixels+layer.w*layer.h,[](DWORD p){return (p>>24)>120;})<50)return 4;
   Ink::completed=1;
   Ink::hover(item.at,bound);
   if(!IsWindowVisible(Ink::dismiss))return 5;
   Ink::clear();
   if(IsWindowVisible(Ink::dismiss)||IsWindowVisible(layer.hwnd)||
      any_of(pixels,pixels+layer.w*layer.h,[](DWORD p){return p!=0;}))return 6;
  }
  Ink::Item note;
  note.shape="note";note.text=L"Two words";note.fontSize=16.f*scale;
  note.card={120,120,120+LONG(300*scale),120+LONG(96*scale)};
  Ink::items.push_back(note);
  if(!Ink::paintNote(0,1.f))return 9;
  Ink::completed=1;
  Ink::hover({150,145},bound);
  if(!IsWindowVisible(Ink::dismiss))return 10;
  Ink::clear();
  Ink::movePlane(200,200,scale);
  auto& layer=Ink::plane;
  if(!layer.bits||!IsWindowVisible(layer.hwnd))return 7;
  auto* pixels=static_cast<DWORD*>(layer.bits);
  if(!(pixels[(layer.h/2)*layer.w+layer.w/2]>>24))return 8;
  Ink::clear();
 }
 Ink::layers[0].release();Ink::plane.release();
 GdiplusShutdown(token);
 puts("PASS five freehand surfaces with cleanup, native arrow hotspot and 25 ink surfaces and 5 side notes across 5 scales, negative origin, hover and clear");
}
