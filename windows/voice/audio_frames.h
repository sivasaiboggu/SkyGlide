#pragma once
#include <algorithm>
#include <array>
#include <cstring>
#include <cmath>
#include <cstdint>
#include <cctype>
#include <string>

namespace VoiceCapture {
// Only public navigation phrases can surface as alternate drafts.
// The result is always uncertain, even if the hinted pass was confident.
inline bool navigationDraft(std::string text){
 for(auto& c:text)if(c>='A'&&c<='Z')c=char(c-'A'+'a');
 text.erase(0,text.find_first_not_of(" "));
 while(!text.empty()&&std::strchr(" .!?",text.back()))text.pop_back();
 if(text.size()>=3&&text.compare(text.size()-3,3,"।")==0)text.resize(text.size()-3);
 for(auto phrase:{"scroll down","scroll up","नीचे स्क्रॉल करो","ऊपर स्क्रॉल करो",
                  "नीचे स्क्रॉल करें","ऊपर स्क्रॉल करें","नीचे scroll करो","ऊपर scroll करो",
                  "కిందకి స్క్రోల్ చేయి","పైకి స్క్రోల్ చేయి","కిందకి స్క్రోల్ చేయండి","పైకి స్క్రోల్ చేయండి",
                  "scroll down చేయి","scroll up చేయి"})
  if(text==phrase)return true;
 return false;
}
// A tentative local transcript can change the length of a pause, never
// authorize input. Keep ordinary endings conservative, especially for drafts.
inline int pauseFrames(std::string text,bool confident){
 auto first=text.find_first_not_of(" ");
 if(first==std::string::npos)return 0;
 text.erase(0,first);
 for(char& c:text)c=char(std::tolower((unsigned char)c));
 while(!text.empty()&&std::string(" .!?,").find(text.back())!=std::string::npos)text.pop_back();
 // Only shorten a complete, reversible navigation request. The tentative
 // decode remains revocable and the capture thread still owns the verdict.
 if(confident)for(auto command:{"scroll down","scroll up","zoom in","zoom out","next tab","previous tab"})
  if(text==command)return 50;
 auto word=text.substr(text.find_last_of(' ')+1);
 for(auto tail:{"then","and","next","open","click","type","search","for","to","the","with","on","into","press","please","plus","minus","times","divided","multiply","add","in","by","until","see","find","drag","from","cell","snap","scroll","move","routine","as","tell","show","switch","when","watch","wait","say","preview","searching","navigate","named","called","second","third","actually","instead"})
  if(word==tail)return 95;
 // A complete Stop still takes precedence over the extended pause.
 if(confident&&(text=="stop"||text=="cancel"||text=="stop listening"))return 36;
 return 0;
}
// One 10 ms signed PCM frame at 16 kHz. Keep the original quiet consonants
// in the prefix even while adapting to steady background noise.
// Remove DC bias and low-frequency rumble before measuring the envelope.
// Use the same conditioned PCM for Whisper. Keep raw clipping evidence.
// The peak of a single cable click should not determine the gain of a whole
// utterance. Use a high percentile of 10 ms peaks with bounded gain.
inline float inputScale(const short* pcm,int n){
 int histogram[256]={},peak=0,count=0;
 for(int i=0;i<n;i+=160){
  int high=0;
  for(int j=i;j<std::min(n,i+160);j++)high=std::max(high,std::abs(int(pcm[j])));
  peak=std::max(peak,high);
  if(high>=80){histogram[std::min(255,high/128)]++;count++;}
 }
 if(peak<80)return 0.f;
 int ignored=count/40,bucket=255;
 while(bucket>0&&ignored>=histogram[bucket])ignored-=histogram[bucket--];
 const int reference=std::min(peak,(bucket+1)*128);
 // An isolated impulse may exceed the reference by 10x. Limit the
 // influence of that single outlier instead of attenuating the whole phrase.
 if(reference>1750)return std::min(16.f,28000.f/std::min(peak,reference*2))/32768.f;
 return std::min(48.f,28000.f/reference)/32768.f;
}
struct Conditioner {
 float baseline=0;
 void process(const short* input,short* output){
  for(int i=0;i<160;++i){
   const int x=input[i];
   baseline+=.021f*(x-baseline);
   output[i]=std::abs(x)>=32760?input[i]:short(std::clamp(int(x-baseline),-32759,32759));
  }
 }
};
// Fixed-size PCM history. Only the onset copies the retained half second.
// Discontinuities and device changes erase samples before reusing this buffer.
class PreRoll {
 static constexpr size_t frame=320, capacity=50*frame;
 std::array<char,capacity> pcm{};
 size_t next=0,used=0;
public:
 static constexpr int bytes=int(capacity);
 void push(const short* samples){
  std::memcpy(pcm.data()+next,samples,frame);
  next=(next+frame)%capacity;
  used=std::min(used+frame,capacity);
 }
 void clear(){
  volatile char* p=pcm.data();
  for(size_t i=0;i<capacity;++i)p[i]=0;
  next=used=0;
 }
 void take(std::string& clip){
  clip.clear();
  if(used==capacity)clip.append(pcm.data()+next,capacity-next);
  clip.append(pcm.data(),next);
  clear();
 }
 ~PreRoll(){clear();}
};
// Compare a whole wake phrase only. Ignore spelling and punctuation
// variations without relaxing comparison of commands or literal dictation.
inline int standaloneWake(const std::string& text){
 std::string plain;
 for(unsigned char c:text){
  if(c==' '||c==','||c=='!'||c=='.'||c=='?'){
   if(!plain.empty()&&plain.back()!=' ')plain.push_back(' ');
  }else plain.push_back(char(std::tolower(c)));
 }
 if(!plain.empty()&&plain.back()==' ')plain.pop_back();
 if(plain=="hey glide")return 1;
 if(plain=="hey skyglide"||plain=="hey sky glide")return 2;
 return 0;
}
// A punctuated standalone greeting may have a weak final period. Score
// only lexical tokens on a second, matching name. Never use this for actions.
inline bool wakeEvidence(int name,int corroboration,double total,int count,float noise){
 return name!=0&&name==corroboration&&count>=2&&noise<.25f&&noise>=0&&
        std::isfinite(total)&&total/count>=.70;
}
struct Detector {
 static constexpr int preRollBytes=PreRoll::bytes;
 int quiet=0,voiced=0,hot=0,clipped=0,frames=0,level=0,endpoint;
 bool active=false,overload=false,impulse=false;
 float floor=65.f;
 // Two resumed pauses in one turn allow extra thinking time. Decay
 // across fluent turns. No audio or timing profile survives a device reset.
 int hesitations=0,extra=0;
 int starting=0,low=32768,high=0;
 explicit Detector(int ms=650):endpoint(std::clamp(ms,600,800)/10){}
 enum Event { idle,start,more,complete,reject };
 bool candidate()const{return active&&quiet==18&&voiced>=12&&clipped*5<=voiced;}
 Event feed(const short *samples,int suggestedPause=0,int maxFrames=1450){
  int sum=0,rails=0;
  for(int i=0;i<160;i++){
   int a=std::abs(int(samples[i]));
   sum+=a;rails+=a>=32760;
  }
  level=sum/160;
  // Low-gain headsets in a quiet room can peak below the usual gate.
  // Only lower the minimum after observing a quiet noise floor.
  // Smooth the old 52 -> 105 jump that swallowed softly spoken words.
  int onset=std::clamp(int(floor*2.35f),std::clamp(int(floor*3)+24,42,105),2400);
  // Starting the microphone in a noisy room can otherwise trip the gate
  // on frame two and prevent the floor from ever adapting. Keep this
  // short probe inside the pre-roll. Speech with a changing envelope
  // leaves the probe immediately, including speech at sample zero.
  if(starting<10){
   ++starting;
   low=std::min(low,level);high=std::max(high,level);
   if(low<80||high*10>low*16||rails>=8)starting=10;
   else{
    if(starting==10)floor=std::min(900,(high+low)/2);
    return idle;
   }
  }
  bool began=false;
  if(!active){
   if(level>onset)hot++;
   else{hot=0;floor+=.025f*(std::min(level,900)-floor);}
   if(hot<2)return idle;
   active=began=true;
  }
  ++frames;
  if(rails>=8)++clipped;
  // The release threshold must exceed quiet-room ripple even at the minimum floor.
  if(level>=std::max(onset>=100?80:32,onset*3/4)){
   if(quiet>=48&&voiced>=12&&++hesitations>=2)extra=12;
   ++voiced;quiet=0;
  }else ++quiet;
  if(suggestedPause==50&&(extra||hesitations||endpoint>65))suggestedPause=0;
  if(frames>=maxFrames||quiet>=(suggestedPause?suggestedPause:std::min(90,endpoint+extra))){
   overload=clipped*5>voiced;
   impulse=voiced<12&&frames<maxFrames;
   bool bad=frames>=maxFrames||impulse||overload;
   if(bad)extra=0;
   else if(hesitations==0)extra=std::max(0,extra-4);
   hesitations=0;
   active=false;quiet=voiced=frames=clipped=hot=0;
   return bad?reject:complete;
  }
  return began?start:more;
 }
};
// A consented Gemini turn streams from sample zero. Decide on raw 10 ms
// frames before gain, and close only after the last complete 40 ms packet.
struct TurnEndpoint {
 enum Result { recording, end, silent, tooLong, clipped, interrupted };
 Detector gate;
 int count=0,run=0,longest=0,probe=0;
 bool closing=false;
 Result result=recording;
 explicit TurnEndpoint(int pause):gate(pause){}
 void resetInput(){
  if(result!=recording)return;
  if(gate.active||closing)result=interrupted;
  gate=Detector(gate.endpoint*10);
  count-=count%4; // discard partial packet with the native capture buffer
  run=longest=0;
 }
 Result feed(const short* samples){
  if(result!=recording)return result;
  if(!closing){
   // A quiet lead-in can be shorter than the normal floor adaptation time.
   auto e=gate.feed(samples,0,4501);
   if(count<10)probe+=gate.level;
   if(count==9&&!gate.active&&probe<250)gate.floor=probe/10.f;
   if((e==Detector::reject&&gate.overload)||gate.clipped>=12)return result=clipped;
   if(e==Detector::complete&&longest>=6)closing=true;
   if(!gate.active)longest=run=0;
   else{
    run=gate.quiet?0:run+1;
    longest=std::max(run,longest);
   }
  }
  ++count;
  if(closing&&count%4==0)return result=end;
  // Keep the silence watchdog separate from the spoken turn budget.
  // Never commit a truncated utterance as a complete instruction.
  if(count>=1180&&!gate.active&&!closing)return result=silent;
  if(count>=4500)return result=longest>=6?tooLong:silent;
  return recording;
 }
};
}
