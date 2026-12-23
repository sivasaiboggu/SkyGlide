#pragma once
#include <cstdint>

namespace VoiceCapture {
// A driver can accept Start() yet never deliver a packet. This clock checks
// transport, not speech: a packet with quiet/silent samples is still live.
class Watch {
 std::uint64_t last,first=0;
 bool diagnostic;
 bool seen=false;
public:
 explicit Watch(std::uint64_t start,bool test=false):last(start),diagnostic(test){}
 bool ready() const{return seen;}
 bool expired(std::uint64_t now) const{return now-last>=(seen?2500u:4000u);}
 // Recover once within the existing startup window, before any PCM was seen.
 // Even quiet PCM proves transport and must not trigger a route change.
 bool retryPlain(std::uint64_t now,bool communications,bool current) const{
  return communications&&current&&!seen&&now-last>=2500u&&!expired(now);
 }
 // Give tests a bounded listening window starting with real audio, not model load.
 bool timeUp(std::uint64_t now) const{return diagnostic&&seen&&now-first>=30000u;}
 bool finished(std::uint64_t now) const{return expired(now)||timeUp(now);}
 bool packet(std::uint64_t now,unsigned samples){
  if(!samples||finished(now))return false;
  last=now;
  if(seen)return false;
  first=now;
  return seen=true;
 }
};
enum class Start{handled,unavailable,denied,busy,missing};
}
