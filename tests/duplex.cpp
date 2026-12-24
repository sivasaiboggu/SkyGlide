#include "../windows/voice/duplex.h"
#include "../windows/voice/audio_frames.h"
#include <cassert>
#include <iostream>
#include <random>
#include <vector>
using namespace VoiceCapture;
// A weaker second, later path should not defeat the main delay match.
// Measure residual power instead of requiring total acoustic cancellation.
static void reflectedPlayback(int n) {
 std::mt19937 rng(420);
 RenderFilter filter;
 std::vector<short> reference;
 double before=0,after=0;
 auto push=[&](){
  reference.push_back(short(int(rng()%14001)-7000));
  filter.push(reference.back());
 };
 for(int i=0;i<60*n;i++)push();
 for(int t=0;t<500;t++){
  short block[240];
  for(int i=0;i<n;i++){
   push();
   auto x=reference.size()-1;
   block[i]=short(reference[x-6*n]/2+reference[x-8*n]/7);
   before+=double(block[i])*block[i];
  }
  assert(filter.reduce(block,n));
  for(int i=0;i<n;i++)after+=double(block[i])*block[i];
 }
 assert(after<before*.10);
 std::cout<<n*100<<" Hz two-path echo residual power "<<100*after/before<<"%\n";
}

int main(){
 std::vector<short> quiet(16000,2100);quiet[321]=32767;
 assert(inputScale(quiet.data(),int(quiet.size()))*2100>.35f);
 std::mt19937 rng(107);
 for(int n:{160,240}){
  reflectedPlayback(n);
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
