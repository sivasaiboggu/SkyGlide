// A read-only scene consists of small per-pixel-alpha windows. Completed
// strokes keep their last surface. Only the current stroke needs repainting.
namespace Ink {
using namespace Gdiplus;
constexpr int limit=5;
constexpr DWORD lifetime=20000;
ARGB paperColor=0xfffcfdffu,letterColor=0xff111823u,strokeColor=0xff141d2au;
HWND dismiss=nullptr;
int over=-1;
void clear();
struct PriceMark { RECT box; DWORD inputAt,pid; size_t identity; };
struct GuidePointer { float x=0,y=0; int dx=0,dy=0; };
struct Item {
 POINT at{};
 string shape;
 wstring text;
 RECT card{},tile{};
 float fontSize{};
 vector<PointF> path;
 shared_ptr<IUIAutomationElement> anchor;
 POINT offset{};
 size_t identity=0;
 GuidePointer pointer{};
 bool dismissed=false,fixedPrice=false; RECT freezeAt{}; DWORD inputAt=0,verifiedPid=0;
 DWORD start{},writeTime{};
};
struct Layer {
 HWND hwnd{};
 HDC dc{};
 HBITMAP bitmap{};
 HGDIOBJ old{};
 void* bits{};
 int w=0,h=0;
 void release(){
  if(dc){SelectObject(dc,old);DeleteObject(bitmap);DeleteDC(dc);}
  dc=nullptr;bits=nullptr;w=h=0;
 }
 void hide(){if(hwnd&&IsWindowVisible(hwnd))ShowWindow(hwnd,SW_HIDE);}
 bool prepare(int width,int height,bool large=false){
  if(!hwnd){
   hwnd=CreateWindowEx(WS_EX_TOPMOST|WS_EX_LAYERED|WS_EX_TRANSPARENT|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW,
    L"SkyGlideInk",nullptr,WS_POPUP,0,0,1,1,nullptr,nullptr,GetModuleHandle(nullptr),nullptr);
   if(!hwnd)return false;
  }
  if(dc&&w==width&&h==height)return true;
  release();
  if(width<1||height<1||(!large&&(width>1800||height>1200))||width>8192||height>8192||int64_t(width)*height>18000000)return false;
  BITMAPINFO info{};
  info.bmiHeader={sizeof(BITMAPINFOHEADER),width,-height,1,32,BI_RGB};
  dc=CreateCompatibleDC(nullptr);
  if(!dc)return false;
  bitmap=CreateDIBSection(dc,&info,DIB_RGB_COLORS,&bits,nullptr,0);
  if(!bitmap){DeleteDC(dc);dc=nullptr;return false;}
  old=SelectObject(dc,bitmap);w=width;h=height;
  return true;
 }
 bool present(int x,int y){
  POINT dest{x,y},source{};
  SIZE size{w,h};
  BLENDFUNCTION blend{AC_SRC_OVER,0,255,AC_SRC_ALPHA};
  if(!UpdateLayeredWindow(hwnd,nullptr,&dest,&size,dc,&source,0,&blend,ULW_ALPHA))return false;
  if(!IsWindowVisible(hwnd))ShowWindow(hwnd,SW_SHOWNOACTIVATE);
  return true;
 }
};
Layer layers[limit],plane;
vector<Item> items;
bool active(){return !items.empty();}
int completed=0;
DWORD began=0,travel=220;
float scale=1;
POINT origin{};
bool follow=true,following=false;
float px=0,py=0;
DWORD motion=0;
LRESULT CALLBACK proc(HWND h,UINT m,WPARAM w,LPARAM l){
 if(m==WM_NCHITTEST)return HTTRANSPARENT;
 if(m==WM_MOUSEACTIVATE)return MA_NOACTIVATE;
 return DefWindowProc(h,m,w,l);
}
// Only the close affordance accepts a click. The scene remains click-through.
void hideDismiss(){
 over=-1;
 if(dismiss&&IsWindowVisible(dismiss))ShowWindow(dismiss,SW_HIDE);
}
LRESULT CALLBACK closeProc(HWND h,UINT msg,WPARAM w,LPARAM l){
 if(msg==WM_MOUSEACTIVATE)return MA_NOACTIVATE;
 if(msg==WM_LBUTTONDOWN){SetCapture(h);return 0;}
 if(msg==WM_LBUTTONUP&&GetCapture()==h){
  ReleaseCapture();
  POINT p{};RECT r{};
  if(GetCursorPos(&p)&&GetWindowRect(h,&r)&&PtInRect(&r,p)&&over>=0&&over<int(items.size())){
   auto& layer=layers[over];layer.hide();
   if(layer.bits)SecureZeroMemory(layer.bits,layer.w*layer.h*4);
   items[over].dismissed=true;items[over].anchor.reset();items[over].text.clear();
   hideDismiss();
   if(none_of(items.begin(),items.end(),[](const Item& i){return !i.dismissed;}))clear();
  }
  return 0;
 }
 if(msg==WM_PAINT){
  PAINTSTRUCT ps;HDC dc=BeginPaint(h,&ps);RECT r{};GetClientRect(h,&r);
  {
   Graphics g(dc);g.Clear(Color(23,32,48));g.SetSmoothingMode(SmoothingModeAntiAlias);
   Pen line(Color(255,255,255),max(1.5f,r.right*.08f));
   float a=r.right*.33f,b=r.right*.67f;
   g.DrawLine(&line,a,a,b,b);g.DrawLine(&line,b,a,a,b);
  }
  EndPaint(h,&ps);return 0;
 }
 return DefWindowProc(h,msg,w,l);
}
void init(HINSTANCE inst){
 WNDCLASS wc{};wc.lpfnWndProc=proc;wc.hInstance=inst;wc.lpszClassName=L"SkyGlideInk";
 RegisterClass(&wc);
 wc.lpfnWndProc=closeProc;wc.lpszClassName=L"SkyGlideCloseInk";wc.hCursor=LoadCursor(nullptr,IDC_HAND);
 RegisterClass(&wc);
 dismiss=CreateWindowEx(WS_EX_TOPMOST|WS_EX_NOACTIVATE|WS_EX_TOOLWINDOW,wc.lpszClassName,L"Remove drawing",WS_POPUP,0,0,1,1,nullptr,nullptr,inst,nullptr);
}
void clear(){
 hideDismiss();KillTimer(bar,8);plane.hide();following=false;
 for(int i=0;i<int(items.size());i++){
  auto& layer=layers[i];layer.hide();
  if(layer.bits)SecureZeroMemory(layer.bits,layer.w*layer.h*4);
 }
 items.clear();completed=0;
}
#include "characters.h"
void movePlane(float x,float y,float unit,Pose pose=Draw){
 int size=int(ceil(56*unit));
 bool newImage=!plane.dc||plane.w!=size||painted!=avatar||lastPose!=pose;
 if(!plane.prepare(size,size))return;
 int left=int(round(x))-size/2,top=int(round(y))-size/2;
 if(newImage){
  {
   Bitmap surface(size,size,4*size,PixelFormat32bppPARGB,(BYTE*)plane.bits);
   Graphics g(&surface);g.Clear(Color(0,0,0,0));g.SetSmoothingMode(SmoothingModeAntiAlias);
   g.ScaleTransform(unit,unit);
   painted=avatar;lastPose=pose;
   if(avatar!="plane")character(g,pose);
   else if(pose==Draw)guideCursor(g,28,28,.94f,!reduced);
   else drawEmber(g,true,pose==Blink||pose==Rest,pose==Smile,pose==Thinking?.9f:0.f);
  }
  plane.present(left,top);
 }
 SetWindowPos(plane.hwnd,HWND_TOPMOST,left,top,0,0,SWP_NOACTIVATE|SWP_NOSIZE|SWP_SHOWWINDOW);
}
// Follow only while listening in the compact overlay. The existing input
// timer supplies positions. Stop scheduling animation once the plane settles.
void hover(POINT cursor,HWND current){
 if(!items.empty()){
  if(!dismiss||completed!=int(items.size())||items.front().fixedPrice||current!=bound){hideDismiss();return;}
  RECT box{};
  if(over>=0&&GetWindowRect(dismiss,&box)&&PtInRect(&box,cursor))return;
  for(int i=int(items.size())-1;i>=0;--i){
   const auto& item=items[i];
   if(item.dismissed)continue;
   const RECT& tile=item.shape=="note"?item.card:item.tile;
   if(!PtInRect(&tile,cursor))continue;
   int d=int(24*scale);
   RECT extent=item.shape=="note"?tile:area;
   if(extent.right-extent.left<d||extent.bottom-extent.top<d)break;
   int x=clamp(tile.left,extent.left,extent.right-d),y=clamp(tile.top,extent.top,extent.bottom-d);
   if(i!=over||box.left!=x||box.top!=y){
    over=i;
    HRGN round=CreateEllipticRgn(0,0,d+1,d+1);
    if(round&&!SetWindowRgn(dismiss,round,TRUE))DeleteObject(round);
    SetWindowPos(dismiss,HWND_TOPMOST,x,y,d,d,SWP_NOACTIVATE|SWP_SHOWWINDOW);
   }
   return;
  }
  hideDismiss();return;
 }
 if(!follow||!listening||locked||!compactNative||current!=target||
    !valid(target)||IsWindowVisible(marker)||IsWindowVisible(grid)||
    GetAncestor(WindowFromPoint(cursor),GA_ROOT)!=target){
  plane.hide();following=false;return;
 }
 float unit=clamp(GetDpiForWindow(target)/96.f,1.f,2.5f);
 DWORD now=GetTickCount();
 if(!following){px=float(cursor.x);py=float(cursor.y);motion=now;following=true;}
 float dx=cursor.x-px,dy=cursor.y-py;
 if(abs(dx)+abs(dy)>.6f){
  px+=dx*(reduced?1.f:.45f);py+=dy*(reduced?1.f:.45f);motion=now;
 }
 DWORD still=now-motion;
 Pose pose=reduced?Awake:dockBusy?Thinking:celebrate&&now-celebrate<650?Smile:
           still>1800?Rest:still>900&&still<1020?Blink:Awake;
 if(still>1800&&lastPose==pose&&painted==avatar&&IsWindowVisible(plane.hwnd))return;
 float lift=reduced?0.f:3.f*sin(min(1.f,(now-motion)/1800.f)*6.283185f);
 RECT box{};GetWindowRect(target,&box);
 float x=px+(px+55*unit>box.right?-60:17)*unit;
 float y=py+(py-44*unit<box.top?34:-24)*unit;
 movePlane(x,y+lift,unit,pose);
}
int overlap(const RECT& a,const RECT& b){
 RECT r{};return IntersectRect(&r,&a,&b)?(r.right-r.left)*(r.bottom-r.top):0;
}
GuidePointer guidePointer(const RECT& b,float unit){
 const float gap=3*unit,room=30*unit;
 const float x=b.left+(b.right-b.left)/2.f,y=b.top+(b.bottom-b.top)/2.f;
 if(b.left-area.left>=room)return {b.left-gap,y,1,0};
 if(area.right-b.right>=room)return {b.right+gap,y,-1,0};
 if(b.top-area.top>=room)return {x,b.top-gap,0,1};
 if(area.bottom-b.bottom>=room)return {x,b.bottom+gap,0,-1};
 return {};
}
bool guideHighContrast(){
 HIGHCONTRASTW setting{sizeof setting};
 return SystemParametersInfoW(SPI_GETHIGHCONTRAST,sizeof setting,&setting,0)&&
        (setting.dwFlags&HCF_HIGHCONTRASTON);
}
COLORREF guideFill(bool highContrast){return highContrast?GetSysColor(COLOR_HIGHLIGHT):RGB(255,140,69);}
void paintGuidePointer(Graphics& g,const GuidePointer& p){
 if(!p.dx&&!p.dy)return;
 auto pt=[&](float depth,float side){
  return PointF(p.x-(p.dx*depth+p.dy*side)*scale,p.y+(-p.dy*depth+p.dx*side)*scale);
 };
 PointF path[]{pt(0,0),pt(15,-9),pt(14,-3),pt(24,-3),pt(24,3),pt(14,3),pt(15,9)};
 const bool highContrast=guideHighContrast();
 const COLORREF edge=highContrast?GetSysColor(COLOR_HIGHLIGHTTEXT):RGB(57,24,13);
 auto color=[](COLORREF rgb){return Color(GetRValue(rgb),GetGValue(rgb),GetBValue(rgb));};
 SolidBrush warm(color(guideFill(highContrast)));
 Pen border(color(edge),2.2f*scale);border.SetLineJoin(LineJoinRound);
 g.FillPolygon(&warm,path,7);g.DrawPolygon(&border,path,7);
}
void layout(Item& m,int index){
 // All coordinates are physical screen pixels, including negative monitor origins.
 auto u=[](float n){return int(round(n*scale));};
 int x=m.at.x,y=m.at.y;
 m.tile={x-u(85),y-u(58),x+u(85),y+u(58)};
 if(m.fixedPrice){
  m.pointer=guidePointer(m.freezeAt,scale);
  if(m.pointer.dx||m.pointer.dy){
   const auto& p=m.pointer;
   // Keep the extra tile tight: long accessible labels can extend beyond the underline.
   const int tailX=int(round(p.x))-u(24)*p.dx,tailY=int(round(p.y))-u(24)*p.dy;
   const int tipX=int(round(p.x)),tipY=int(round(p.y)),pad=u(11);
   RECT bounds{min(tipX,tailX)-pad,min(tipY,tailY)-pad,max(tipX,tailX)+pad,max(tipY,tailY)+pad};
   RECT tile{};UnionRect(&tile,&m.tile,&bounds);m.tile=tile;
  }
 }
 if(!m.text.empty()){
  // Measure with the same font used to paint. In particular, wide letters
  // in short handwritten labels should not wrap into a single-line card.
  int maxWidth=min(u(320),int(area.right-area.left-8));
  if(maxWidth<u(118))return;
  Bitmap probe(1,1,PixelFormat32bppPARGB);
  Graphics measure(&probe);measure.SetTextRenderingHint(TextRenderingHintAntiAliasGridFit);
  FontFamily ui(L"Segoe UI"),hand(L"Segoe Print");
  m.fontSize=(m.text.size()>20?15.f:17.f)*scale;
  Font font(hand.IsAvailable()?&hand:&ui,m.fontSize,FontStyleRegular,UnitPixel);
  RectF bounds{};
  if(measure.MeasureString(m.text.c_str(),-1,&font,PointF(0.f,0.f),&bounds)!=Ok)return;
  int w=clamp(int(ceil(bounds.Width))+u(60),u(118),maxWidth);
  RectF box(0,0,float(w-u(48)),float(u(180)));
  INT fit=0,lines=0;
  if(measure.MeasureString(m.text.c_str(),-1,&font,box,nullptr,&bounds,&fit,&lines)!=Ok||
     fit<int(m.text.size()))return;
  int h=max(u(48),int(ceil(bounds.Height))+u(12));
  if(h>area.bottom-area.top-8)return;
  RECT panel{};GetWindowRect(bar,&panel);
  int best=INT_MAX;
  for(auto delta:vector<POINT>{{-w/2,u(46)},{-w/2,-h-u(46)},{u(86),-h/2},{-w-u(86),-h/2}}){
   int left=clamp(x+int(delta.x),int(area.left+4),int(area.right-w-4));
   int top=clamp(y+int(delta.y),int(area.top+4),int(area.bottom-h-4));
   RECT r{left,top,left+w,top+h};
   int score=overlap(r,panel)*3;
   for(int i=0;i<int(items.size());i++){
    POINT a=items[i].at;
    score+=overlap(r,{a.x-u(36),a.y-u(26),a.x+u(36),a.y+u(26)})*4;
    if(i<index)score+=overlap(r,items[i].card)*3;
   }
   if(score<best){best=score;m.card=r;}
  }
  RECT extents{};UnionRect(&extents,&m.card,&m.tile);m.tile=extents;
 }
 auto point=[&](float dx,float dy){m.path.emplace_back(x+dx*scale,y+dy*scale);};
 for(int i=0;i<=72;i++){
  float t=i/72.f,a=t*6.65f-.7f;
  if(m.shape=="circle")point((48+2*t)*cos(a),29*sin(a)-3*cos(a));
  else if(m.shape=="underline")point(-68+136*t,18-5*sin(3.14f*t)+1.8f*sin(8*t));
  else if(m.shape=="highlight"){
   float f=t*4;point(f<1?-64+128*f:f<2?64:f<3?64-128*(f-2):-64,
                    f<1?-22:f<2?-22+44*(f-1):f<3?22:22-44*(f-3));
  }else{
   float direction=x-area.left<u(80)?-1.f:1.f;
   float side=area.bottom-y<u(52)?-1.f:1.f;
   float f=min(t/.7f,1.f);
   if(t<=.7f)point(direction*(-70+64*f),side*(38-36*f*f));
   else{
    float wing=(t-.7f)/.3f;
    float k=wing<.33f?wing*3:wing<.66f?2-wing*3:(wing-.66f)*3;
    point(direction*(-6-(wing<.66f?19:4)*k),side*(2+(wing<.66f?-3:17)*k));
   }
  }
 }
}
bool paint(Item& m,int index,float trace,float write){
 auto& layer=layers[index];
 RECT r=m.tile;
 if(!layer.prepare(r.right-r.left,r.bottom-r.top))return false;
 {
  Bitmap surface(layer.w,layer.h,layer.w*4,PixelFormat32bppPARGB,(BYTE*)layer.bits);
  Graphics g(&surface);g.Clear(Color(0,0,0,0));
  g.SetSmoothingMode(SmoothingModeAntiAlias);g.SetTextRenderingHint(TextRenderingHintAntiAliasGridFit);
  g.TranslateTransform(float(-r.left),float(-r.top));
  g.SetClip(Rect(area.left,area.top,area.right-area.left,area.bottom-area.top));
  Color shade(20,35,65),accent(173,221,255),blue(m.fixedPrice?0xff267bffu:strokeColor);
  int n=1+int(trace*(m.path.size()-1));
  if(m.shape=="highlight"&&trace==1){
   SolidBrush tint(Color(60,77,194,255));g.FillRectangle(&tint,m.at.x-64*scale,m.at.y-22*scale,128*scale,44*scale);
  }
  if(n>1){
   Pen shadow(Color(140,17,38,72),8*scale),border(Color(250,255,255),6*scale),stroke(blue,3.5f*scale);
   for(auto pen:{&shadow,&border,&stroke}){
    pen->SetLineCap(LineCapRound,LineCapRound,DashCapFlat);pen->SetLineJoin(LineJoinRound);
    g.DrawLines(pen,m.path.data(),n);
   }
  }
  if(!m.text.empty()&&write>0){
   float x=float(m.card.left),y=float(m.card.top),w=m.card.right-x,h=m.card.bottom-y,d=22*scale;
   GraphicsPath card;
   card.AddArc(x,y,d,d,180,90);card.AddArc(x+w-d,y,d,d,270,90);
   card.AddArc(x+w-d,y+h-d,d,d,0,90);card.AddArc(x,y+h-d,d,d,90,90);card.CloseFigure();
   SolidBrush bg{Color(paperColor)},mint(accent),navy(shade),paper{Color(letterColor)};
   g.FillPath(&bg,&card);
   Pen edge(Color(165,146,184,237),1.4f*scale);g.DrawPath(&edge,&card);
   g.FillEllipse(&mint,x+10*scale,y+h/2-11*scale,22*scale,22*scale);
   FontFamily ui(L"Segoe UI"),hand(L"Segoe Print");
   Font digit(&ui,13*scale,FontStyleBold,UnitPixel);
   StringFormat centered;centered.SetAlignment(StringAlignmentCenter);centered.SetLineAlignment(StringAlignmentCenter);
   g.DrawString(to_wstring(index+1).c_str(),-1,&digit,RectF(x+10*scale,y,22*scale,h),&centered,&navy);
   RectF box(x+40*scale,y+2*scale,w-48*scale,h-4*scale);
   StringFormat fmt;fmt.SetLineAlignment(StringAlignmentCenter);fmt.SetTrimming(StringTrimmingEllipsisCharacter);
   // Clip the shaped text so partial frames never split a character cluster in the string.
   if(write<1)g.SetClip(RectF(box.X,box.Y,box.Width*write,box.Height),CombineModeIntersect);
   Font font(hand.IsAvailable()?&hand:&ui,m.fontSize,FontStyleRegular,UnitPixel);
   g.DrawString(m.text.c_str(),-1,&font,box,&fmt,&paper);
  }
  if(m.fixedPrice)paintGuidePointer(g,m.pointer);
 }
 return layer.present(r.left,r.top);
}
bool stillValid(){
 return !locked&&valid(bound)&&(bound==GetForegroundWindow()||(!items.empty()&&!items.front().fixedPrice&&items.front().shape!="note"&&GetForegroundWindow()==bar&&target==bound))&&boundPid==processId(bound)&&same()&&
        (!liveTicket||(watch.version==liveTicket&&approved(watch)));
}
// Bind only explicit, named controls. Don't guess a scroll displacement for
// arbitrary pixels, equations or model marks. Never move the physical cursor.
bool anchorRect(Item& m,RECT& r,bool initial){
 BOOL password=TRUE,hidden=TRUE;
 BSTR name=nullptr;int pid=0;
 auto el=m.anchor.get();
 if(!el||FAILED(el->get_CurrentProcessId(&pid))||DWORD(pid)!=(m.verifiedPid?m.verifiedPid:boundPid)||
    FAILED(el->get_CurrentIsPassword(&password))||password||
    FAILED(el->get_CurrentIsOffscreen(&hidden))||hidden||
    FAILED(el->get_CurrentBoundingRectangle(&r))||IsRectEmpty(&r)||
    FAILED(el->get_CurrentName(&name))||!name)return false;
 size_t identity=hash<wstring>{}(name);
 bool named=SysStringLen(name)!=0;SysFreeString(name);
 if(initial)m.identity=identity;
 return named&&identity==m.identity;
}
bool reflow(){
 for(int i=0;i<int(items.size());i++){
  auto& m=items[i];if(!m.anchor)continue;
  RECT r{};
  if(!anchorRect(m,r,false))return false;
  POINT p{r.left+m.offset.x,r.top+m.offset.y};
  if(!PtInRect(&area,p)||!PtInRect(&r,p)||!hit(p))return false;
  if(p.x==m.at.x&&p.y==m.at.y)continue;
  m.at=p;m.path.clear();layout(m,i);
  if(m.path.empty()||!paint(m,i,1.f,1.f))return false;
 }
 return true;
}
void restyle(){
 if(items.empty()||items.front().fixedPrice||items.front().shape=="note")return;
 if(!stillValid()){clear();return;}
 for(int i=0;i<completed;i++){
  auto& m=items[i];
  if(!m.dismissed&&!paint(m,i,1.f,1.f)){clear();return;}
 }
}
#include "notes.h"
void tick(){
 if(items.empty())return;
 DWORD age=GetTickCount()-began;
 // A price is a snapshot, not a live quote. Discard it on any physical
 // input (including wheel/keyboard scrolling), or when the label moves/changes.
 if(items.front().fixedPrice){
  auto& m=items.front();LASTINPUTINFO i{sizeof i};RECT r{};
  if(age>=5500||!GetLastInputInfo(&i)||i.dwTime!=m.inputAt||!stillValid()){
   clear();return;
  }
  static DWORD checked=0;
  if(GetTickCount()-checked>=125){checked=GetTickCount();
   if(!anchorRect(m,r,false)||!EqualRect(&r,&m.freezeAt)){clear();return;}
  }
  if(!completed){
   if(!paint(m,0,1.f,1.f)){clear();return;}
   completed=1;SetTimer(bar,8,125,nullptr);
  }
  return;
 }
 bool notes=items.front().shape=="note";
 if(age>=(notes?45000:lifetime)||!stillValid()){clear();return;}
 if(completed==int(items.size())){if(!notes&&!reflow())clear();return;}
 if(notes){
  while(completed<int(items.size())){
   auto& c=items[completed];
   if(!reduced&&age<c.start)return;
   float progress=reduced?1.f:min(1.f,(age-c.start)/float(c.writeTime));
   if(!paintNote(completed,progress)){clear();return;}
   if(progress<1)return;
   completed++;
  }
  SetTimer(bar,8,150,nullptr);return;
 }
 while(completed<int(items.size())){
  auto& m=items[completed];
  if(!reduced&&age<m.start)return;
  DWORD elapsed=age-m.start;
  float route=reduced?1.f:min(1.f,elapsed/float(travel));
  float draw=reduced?1.f:clamp((float(elapsed)-travel)/350.f,0.f,1.f);
  float write=reduced?1.f:clamp((float(elapsed)-travel-350)/m.writeTime,0.f,1.f);
  PointF tip=m.path.front();
  if(route<1){
   float t=route*route*(3-2*route);
   tip.X=origin.x+(tip.X-origin.x)*t;
   tip.Y=origin.y+(tip.Y-origin.y)*t-148*scale*t*(1-t);
  }else{
   if(!paint(m,completed,draw,write)){clear();return;}
   tip=m.path[size_t(draw*(m.path.size()-1))];
   if(!m.text.empty()&&write>0){
    tip.X=m.card.left+40*scale+(m.card.right-m.card.left-48*scale)*write;
    tip.Y=m.card.top+(m.card.bottom-m.card.top)*.65f;
   }
  }
  movePlane(tip.X,tip.Y,scale);
  if(write<1)return;
  origin={LONG(tip.X),LONG(tip.Y)};
  completed++;
 }
 // No frame work while the finished notes are being read. Check their
 // lifetime and window identity at a lower frequency.
 plane.hide();SetTimer(bar,8,150,nullptr);
}
bool start(const vector<string>& args,const PriceMark* price=nullptr){
 vector<Item> scene;
 for(int i=4;i<4+limit&&!args[i].empty();i++){
  const auto& raw=args[i];
  size_t offset=0;
  auto read=[&](){
   auto end=raw.find(',',offset);
   if(end==string::npos)return string{};
   auto field=raw.substr(offset,end-offset);offset=end+1;return field;
  };
  auto coord=[&](){
   string n=read();
   return n.empty()||n.size()>3||n.find_first_not_of("0123456789")!=string::npos?-1:atoi(n.c_str());
  };
  int x=coord(),y=coord();
  Item m;m.verifiedPid=price?price->pid:0;m.shape=read();m.text=wide(raw.substr(offset));
  bool track=!m.shape.empty()&&m.shape.front()=='@';
  if(track)m.shape.erase(0,1);
  if(x<0||y<0||m.text.size()>48||(m.shape=="write"&&m.text.empty())||
     (m.shape!="write"&&m.shape!="underline"&&m.shape!="highlight"&&m.shape!="circle"&&m.shape!="arrow"))return false;
  for(wchar_t ch:m.text)if(ch<32||(ch>=127&&ch<=159)||(ch>=0x2028&&ch<=0x202e)||(ch>=0x2066&&ch<=0x2069))return false;
  m.at=xy(x,y);
  if(!hit(m.at))return false;
  if(track){
   IUIAutomationElement* el=nullptr;
   if(!ua||FAILED(ua->ElementFromPoint(m.at,&el))||!el)return false;
   m.anchor={el,[](IUIAutomationElement* item){item->Release();}};
   RECT r{};
   if(!anchorRect(m,r,true)||!PtInRect(&r,m.at))return false;
   m.offset={m.at.x-r.left,m.at.y-r.top};
   if(price){
    if(m.identity!=price->identity||!EqualRect(&r,&price->box))return false;
    m.fixedPrice=true;m.freezeAt=r;m.inputAt=price->inputAt;
   }
  }
  scene.push_back(std::move(m));
 }
 if(scene.empty()||!args[4+limit].empty()||(price&&(scene.size()!=1||!scene[0].fixedPrice)))return false;
 clear();items=std::move(scene);
 scale=clamp(GetDpiForWindow(bound)/96.f,1.f,2.5f);
 travel=clamp(atoi(args[3].c_str()),100,400);
 DWORD cursor=0;
 for(int i=0;i<int(items.size());i++){
  auto& m=items[i];layout(m,i);
  if(m.path.empty()){clear();return false;}
  m.start=cursor;
  m.writeTime=m.text.empty()?1:DWORD(200+min(650,int(m.text.size())*21));
  cursor+=travel+350+m.writeTime;
 }
 if(!price)GetCursorPos(&origin);
 began=GetTickCount();
 if(!SetTimer(bar,8,16,nullptr)){clear();return false;}
 tick();return !items.empty();
}
}
