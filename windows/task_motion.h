#pragma once

// Screen pixels, never raw mickeys. Absolute HID packets can repeat a
// non-zero position forever. Keep a fixed origin so slow motion adds up.
struct TaskMotion {
 long x=0,y=0;
 void start(long px,long py){x=px;y=py;}
 bool moved(long px,long py)const{
  const long long dx=static_cast<long long>(px)-x,dy=static_cast<long long>(py)-y;
  return dx>4||dx< -4||dy>4||dy< -4;
 }
};
