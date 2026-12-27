// A temporary mouse canvas. Never inject pointer input into the target.
// Physical virtual-screen coordinates may be negative. Stroke coordinates
// stay relative to the canvas, even on a secondary display.
namespace Freehand {
using namespace Gdiplus;
Ink::Layer canvas;
HWND owner{};
DWORD pid{};
RECT bounds{};
POINT last{};
bool down=false,dirty=false;
void clear(){
 if(!canvas.hwnd)return;
 if(GetCapture()==canvas.hwnd)ReleaseCapture();
 canvas.hide();
 if(canvas.bits)SecureZeroMemory(canvas.bits,size_t(canvas.w)*canvas.h*4);
 canvas.release();
 DestroyWindow(canvas.hwnd);
 canvas.hwnd=nullptr;owner=nullptr;down=dirty=false;
}
bool current(){
 RECT r{};
 return !locked&&owner&&owner==GetForegroundWindow()&&owner==bound&&
        processId(owner)==pid&&region(owner,r)&&EqualRect(&r,&bounds);
}
void segment(POINT from,POINT to,float unit){
 // Paint directly into the premultiplied bitmap. Alpha 1 makes empty
 // pixels hit-testable on Windows layered windows without obscuring the app.
 Bitmap bitmap(canvas.w,canvas.h,canvas.w*4,PixelFormat32bppPARGB,static_cast<BYTE*>(canvas.bits));
 Graphics g(&bitmap);g.SetSmoothingMode(SmoothingModeAntiAlias);
 Pen border(Color(0xeefdfdfd),6.f*unit),stroke(Color(Ink::strokeColor),3.f*unit);
 for(auto pen:{&border,&stroke}){
  pen->SetLineCap(LineCapRound,LineCapRound,DashCapFlat);
  g.DrawLine(pen,float(from.x),float(from.y),float(to.x)+.01f,float(to.y)+.01f);
 }
 dirty=true;
}
LRESULT CALLBACK proc(HWND h,UINT msg,WPARAM w,LPARAM l){
 if(msg==WM_MOUSEACTIVATE)return MA_NOACTIVATE;
 if(msg==WM_CAPTURECHANGED||msg==WM_CANCELMODE){down=false;return 0;}
 if(msg==WM_LBUTTONDOWN||msg==WM_LBUTTONUP||msg==WM_MOUSEMOVE){
  if(!canvas.bits||!current())return 0;
  POINT p{short(LOWORD(l)),short(HIWORD(l))};
  if(msg==WM_LBUTTONDOWN){SetCapture(h);down=true;last=p;}
  if(down){
   segment(last,p,max(1.f,GetDpiForWindow(h)/96.f));
   last=p;
   if(msg==WM_LBUTTONUP||!(w&MK_LBUTTON)){down=false;if(GetCapture()==h)ReleaseCapture();}
  }
  return 0;
 }
 return DefWindowProc(h,msg,w,l);
}
bool create(RECT rect){
 clear();
 const int width=rect.right-rect.left,height=rect.bottom-rect.top;
 if(width<1||height<1||width>8192||height>8192||int64_t(width)*height>18000000)return false;
 WNDCLASS wc{};wc.lpfnWndProc=proc;wc.hInstance=GetModuleHandle(nullptr);
 wc.lpszClassName=L"SkyGlideDrawing";wc.hCursor=LoadCursor(nullptr,IDC_CROSS);
 if(!RegisterClass(&wc)&&GetLastError()!=ERROR_CLASS_ALREADY_EXISTS)return false;
 canvas.hwnd=CreateWindowEx(WS_EX_TOPMOST|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW|WS_EX_LAYERED,
     wc.lpszClassName,L"SkyGlide drawing",WS_POPUP,0,0,1,1,nullptr,nullptr,wc.hInstance,nullptr);
 if(!canvas.hwnd||!canvas.prepare(width,height,true)){clear();return false;}
 fill_n(static_cast<DWORD*>(canvas.bits),size_t(width)*height,0x01000000u);
 bounds=rect;owner=bound;pid=boundPid;
 if(!canvas.present(rect.left,rect.top)){clear();return false;}
 if(bar)SetWindowPos(bar,HWND_TOPMOST,0,0,0,0,SWP_NOMOVE|SWP_NOSIZE|SWP_NOACTIVATE);
 return true;
}
bool tick(){
 if(!canvas.hwnd)return true;
 if(!current()||GetAsyncKeyState(VK_ESCAPE)<0||
    (dirty&&!canvas.present(bounds.left,bounds.top))){clear();return false;}
 dirty=false;
 return true;
}
}
