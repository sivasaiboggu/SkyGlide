#include "../windows/display_geometry.h"
#include <cassert>
#include <cstdio>
struct Box{long left,top,right,bottom;};
int main(){
 int cases=0;
 for(auto work:{Box{-1920,-100,-40,940},Box{0,0,1920,1020},Box{20,-1080,930,-30}}){
  for(long dpi:{96,120,144,168,192,240}){
   for(long off:{-6000,0,25,480,6000}){
    long x=work.left+off,y=work.top+off;
    auto rect=DisplayGeometry::fit(Box{x,y,x+552*dpi/96,y+695*dpi/96},work);
    assert(rect.left>=work.left&&rect.top>=work.top&&rect.right<=work.right&&rect.bottom<=work.bottom);
    assert(rect.right-rect.left==std::min(work.right-work.left,552*dpi/96));
    assert(rect.bottom-rect.top==std::min(work.bottom-work.top,695*dpi/96));
    ++cases;
   }
  }
 }
 printf("PASS %d physical work area and suggested rectangle cases\n",cases);
}
