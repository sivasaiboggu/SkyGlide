#pragma once
#include <algorithm>
#include <array>
#include <functional>
#include <string>

// A changed frame is evidence of motion only. Never authorize an action or
// certify completion from pixels or a hash. Keep only session-local IDs.
struct TaskProgress {
 std::array<size_t,6> recent{};
 size_t count=0,cursor=0;
 unsigned stalled=0;
 bool same(const std::string& jpeg) const{
  return count&&recent[(cursor+recent.size()-1)%recent.size()]==std::hash<std::string>{}(jpeg);
 }
 bool observe(const std::string& jpeg){
  const auto stamp=std::hash<std::string>{}(jpeg);
  const auto end=recent.begin()+count;
  const bool stale=std::find(recent.begin(),end,stamp)!=end;
  stalled=stale?stalled+1:0;
  recent[cursor]=stamp;
  cursor=(cursor+1)%recent.size();
  count=std::min(count+1,recent.size());
  return stalled<3;
 }
};
