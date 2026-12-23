#include "../windows/voice/duplex.h"
#include "../windows/voice/audio_frames.h"
#include <cassert>
#include <iostream>
#include <random>
#include <vector>
using namespace VoiceCapture;
int main(){
 std::vector<short> quiet(16000,2100);quiet[321]=32767;
 assert(inputScale(quiet.data(),int(quiet.size()))*2100>.35f);
 std::mt19937 rng(107);
 for(int n:{160,240}){
  RenderFilter f;
  std::vector<short> reference,voice(n),mic(n);
  for(int i=0;i<44*n;i++){
   short x=int(rng()%18000)-9000;
   reference.push_back(x);f.push(x);
  }
  for(int lag:{0,37,n*6+11,n*18}){
   for(int i=0;i<n;i++)mic[i]=reference[reference.size()-n-lag+i]/2;
   assert(f.reduce(mic.data(),n));
   for(auto s:mic)assert(std::abs(s)<=2);
   for(int i=0;i<n;i++){
    voice[i]=int(rng()%2600)-1300;
    mic[i]=voice[i]+reference[reference.size()-n-lag+i]/2;
   }
   assert(f.reduce(mic.data(),n));
   double residual=0,signal=0;
   for(int i=0;i<n;i++){
    residual+=std::pow(mic[i]-voice[i],2);
    signal+=std::pow(voice[i],2);
   }
   assert(residual<signal*.1);
   mic=voice;assert(!f.reduce(mic.data(),n));assert(mic==voice);
  }
  f.clear();assert(!f.reduce(mic.data(),n));
  StreamLevel level;
  for(int count=0;count<20;count++){
   for(int i=0;i<n;i++)mic[i]=i%2?230:-230;
   level.apply(mic.data(),n);
  }
  assert(mic.back()>1200);
  mic.back()=31900;level.apply(mic.data(),n);assert(mic.back()>30000);
 }
 std::cout<<"PASS 16/24 kHz delayed echo, double talk, unrelated speech, reset, low gain and clipping\n";
}
