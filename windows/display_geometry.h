#pragma once
#include <algorithm>
// Physical desktop coordinates. A monitor left of or above the primary
// has a negative origin. Keep the suggested size unless it cannot fit.
namespace DisplayGeometry {
template<class Rect> Rect fit(Rect r,Rect work){
 auto width=std::min(r.right-r.left,work.right-work.left);
 auto height=std::min(r.bottom-r.top,work.bottom-work.top);
 r.left=std::clamp(r.left,work.left,work.right-width);
 r.top=std::clamp(r.top,work.top,work.bottom-height);
 r.right=r.left+width;r.bottom=r.top+height;
 return r;
}
}
