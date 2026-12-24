#include "../windows/task_motion.h"
#include <cassert>
#include <iostream>

int main(){
 TaskMotion m;
 m.start(1350,870);
 for(int i=0;i<1000;i++){
  assert(!m.moved(1350,870));
  assert(!m.moved(1350+i%3,870-i%4));
 }
 for(int i=1;i<=4;i++)assert(!m.moved(1350+i,870));
 assert(m.moved(1355,870));
 assert(m.moved(1350,865));
 m.start(-500,245);
 assert(!m.moved(-501,245));
 assert(m.moved(-495,245));
 assert(m.moved(-500,250));
 std::cout<<"PASS stationary absolute input, jitter, cumulative motion and negative monitor origin\n";
}
