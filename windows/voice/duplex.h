#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace VoiceCapture {
// 10 ms PCM blocks. Keep at most 240 ms of render history locally.
// Search for the acoustic delay and subtract only a strongly correlated
// projection. Uncorrelated near-end speech must not be noise-gated.
struct RenderFilter {
 static constexpr int capacity=24*240;
 short history[capacity]{};
 int used=0;
 void clear(){std::fill_n(history,capacity,0);used=0;}
 void push(short x){
  if(used==capacity){
   std::memmove(history,history+240,(capacity-240)*sizeof(short));
   used-=240;
  }
  history[used++]=x;
 }
 bool reduce(short* samples,int n)const{
  if((n!=160&&n!=240)||used<n)return false;
  double mic=0;
  for(int i=0;i<n;i++)mic+=double(samples[i])*samples[i];
  if(mic<64*n)return false;
  int best=-1;
  double score=0,gain=0;
  // Screen lags on a sparse sample, then verify the best on the full block.
  for(int j=used-n;j>=std::max(0,used-24*n);--j){
   double dot=0,ref=0;
   for(int k=0;k<n;k+=5){
    const double x=history[j+k];
    dot+=x*samples[k];ref+=x*x;
   }
   if(ref<100*n||dot*dot<=score*ref)continue;
   score=dot*dot/ref;best=j;
  }
  if(best<0)return false;
  double dot=0,ref=0;
  for(int k=0;k<n;k++){
   double x=history[best+k];dot+=x*samples[k];ref+=x*x;
  }
  if(dot*dot<.32*mic*ref)return false;
  gain=std::clamp(dot/ref,-3.,3.);
  for(int i=0;i<n;i++){
   const double residual=samples[i]-gain*history[best+i];
   samples[i]=short(std::clamp(std::round(residual),-32768.,32767.));
  }
  return true;
 }
};

// A slow gain release preserves syllable envelopes. Never amplify a silent
// floor or let a sudden louder syllable clip at the previous gain.
struct StreamLevel {
 float gain=1.f,dc=0.f;
 void apply(short* block,int n){
  int peak=0;
  for(int i=0;i<n;i++){
   dc+=(block[i]-dc)*(n==240?.014f:.021f);
   block[i]=short(std::clamp(block[i]-dc,-32768.f,32767.f));
   peak=std::max(peak,std::abs(int(block[i])));
  }
  float target=peak>=120?std::clamp(13000.f/peak,1.f,8.f):1.f;
  gain=target<gain?target:gain+.13f*(target-gain);
  for(int i=0;i<n;i++)block[i]=short(block[i]*gain);
 }
};
}
