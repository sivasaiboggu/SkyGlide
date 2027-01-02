#include "../windows/voice/audio_frames.h"
#include "../windows/voice/native_pcm.h"
#include "../windows/voice/shortcuts.h"
#include <cassert>
#include <vector>
#include <iostream>
using D=VoiceCapture::Detector;
int main(){
 assert(VoiceCapture::navigationDraft("Scroll down చేయి."));
 assert(VoiceCapture::navigationDraft(" नीचे स्क्रॉल करो।"));
 assert(VoiceCapture::navigationDraft("పైకి స్క్రోల్ చేయండి!"));
 for(auto text:{"don't scroll up","scroll down then pay","నోట్ పైకి స్క్రోల్ చేయి","stop","", "click send"})
  assert(!VoiceCapture::navigationDraft(text));
 assert(VoiceCapture::shortcutText(L"नीचे स्क्रॉल करें")==L"scroll down");
 assert(VoiceCapture::shortcutText(L"పైకి స్క్రోల్ చేయండి")==L"scroll up");
 assert(VoiceCapture::shortcutText(L"क्रोम खोलें")==L"open chrome");
 assert(VoiceCapture::shortcutText(L"కొత్త ట్యాబ్ తెరవండి")==L"new tab");
 assert(VoiceCapture::shortcutText(L"do not scroll down").empty());
 using Turn=VoiceCapture::TurnEndpoint;
 auto replay=[](int floor,int speech,int mode=0){
  Turn turn(650);
  short pcm[160];
  for(int i=0;i<4500&&turn.result==Turn::recording;i++){
   int amplitude=i>=40&&i<112?speech:floor;
   if(mode==1)amplitude=i<144&&i%36<4?900:0;
   if(mode==2)amplitude=i<75?(i%2?900:2400):0;
   if(mode==3)amplitude=i>=40?speech:floor;
   if(mode==6)amplitude=i>=40&&i<2250?speech:floor;
   for(int j=0;j<160;j++)pcm[j]=mode==4?32767:short(std::round(amplitude*std::sin(6.283185307*j/40)));
   turn.feed(pcm);
   if(i==53&&mode==5)turn.resetInput();
  }
  if(turn.result==Turn::end)assert(turn.count%4==0&&turn.count<=(mode==6?2340:180));
  return turn.result;
 };
 assert(replay(420,1800)==Turn::end);
 assert(replay(5,110)==Turn::end);
 assert(replay(0,0,1)==Turn::silent);
 assert(replay(0,0,2)==Turn::end);
 assert(replay(0,950,3)==Turn::tooLong);
 assert(replay(0,950,6)==Turn::end);
 assert(replay(0,0,4)==Turn::clipped);
 assert(replay(10,1600,5)==Turn::interrupted);
 assert(replay(420,420)==Turn::silent);
 std::cout<<"PASS Gemini raw audio: noise, soft speech, impulses, immediate onset, budget, clipping, interruption and silence\n";
 assert(VoiceCapture::wakeEvidence(1,1,1.65,2,.11f));
 assert(!VoiceCapture::wakeEvidence(0,0,1.99,2,.11f));
 assert(!VoiceCapture::wakeEvidence(1,2,1.99,2,.11f));
 assert(!VoiceCapture::wakeEvidence(1,1,1.39,2,.11f));
 assert(!VoiceCapture::wakeEvidence(2,2,1.99,2,.25f));
 assert(!VoiceCapture::wakeEvidence(2,2,.99,1,.01f));
 assert(VoiceCapture::standaloneWake(" Hey Glide.")==1);
 assert(VoiceCapture::standaloneWake("Hey, SkyGlide!")==2);
 assert(VoiceCapture::standaloneWake("Hey Sky Glide")==2);
 for(auto words:{"Glide","hey glider","hey sky glide send","type hey glide","heyglide"})
  assert(!VoiceCapture::standaloneWake(words));
 VoiceCapture::PreRoll history;
 std::string retained;
 short block[160];
 for(int i=1;i<=123;++i){std::fill_n(block,160,short(i));history.push(block);}
 history.take(retained);
 assert(retained.size()==16000);
 for(int i=0;i<8000;++i){
  short v=0;std::memcpy(&v,retained.data()+2*i,2);assert(v==74+i/160);
 }
 history.take(retained);assert(retained.empty());
 history.push(block);history.clear();history.take(retained);assert(retained.empty());
 history.push(block);history.take(retained);assert(retained.size()==320);
 for(auto unfinished:{"When I say","Let me know when","Watch","Preview","Scroll down until","drag from cell","remember routine study as","switch","snap","Scroll down until you see"})
  assert(VoiceCapture::pauseFrames(unfinished,true)==95);
 using VoiceCapture::shortcutText;
 assert(VoiceCapture::localProfile("local:te:small")&&VoiceCapture::localProfile("local:hi"));
 assert(!VoiceCapture::localProfile("local:hi:unknown")&&!VoiceCapture::localProfile("local:"));
 assert(shortcutText(L"रुको।")==L"stop"&&shortcutText(L"ఆపండి!")==L"stop");
 assert(shortcutText(L"Hey Sky Glide, नीचे scroll करो।")==L"hey skyglide scroll down");
 assert(shortcutText(L"కొత్త ట్యాబ్ తెరువు")==L"new tab");
 assert(shortcutText(L"Hey SkyGlide, scroll down")==L"hey skyglide scroll down");
 assert(shortcutText(L"నోట్ రాయి ఆపు").empty()&&shortcutText(L"रुको then open paint").empty());
 assert(shortcutText(L"Hey Glide.")==L"hey skyglide");
 assert(shortcutText(L"Hey Sky Glide")==L"hey skyglide");
 assert(shortcutText(L"Hey Glide, scroll down")==L"hey skyglide scroll down");
 assert(shortcutText(L"Hey Glider, scroll down").empty());
 assert(shortcutText(L"Hey Glide then send").empty());
 for(auto phrase:VoiceCapture::shortcuts)assert(!shortcutText(phrase).empty());
 assert(shortcutText(L"  OPEN Calculator and then Snap Left. ")==L"open calculator then snap left");
 assert(shortcutText(L"Open Calculator, then snap left, and open Notepad, then snap right.")==L"open calculator then snap left then open notepad then snap right");
 assert(shortcutText(L"stop and open calculator").empty());
 assert(shortcutText(L"open calculator, then pay").empty());
 assert(shortcutText(L"New tab!")==L"new tab");
 for(auto unsafe:{L"",L"never open calculator",L"open calculator then type hello",L"scroll down then",L"stop and send",L"open notepad. click pay"})
  assert(shortcutText(unsafe).empty());
 std::wstring chain=L"scroll down";
 for(int i=1;i<64;++i)chain+=L" then scroll down";
 assert(shortcutText(chain)==chain);
 assert(shortcutText(chain+L" then scroll down").empty());
 std::cout<<"PASS shared shortcut vocabulary, rejection of free text and 64-step limit\n";
 for(unsigned rate:{8000u,16000u,44100u,48000u,96000u}){
  for(unsigned target:{16000u,24000u}){
   VoiceCapture::NativePcm pcm;
   assert(pcm.configure(rate,target,2,4,true));
   float channel[]={0.f,.25f};
   int n=0;
   for(unsigned i=0;i<3*rate;i++)pcm.packet((unsigned char*)channel,1,[&](short v){assert(v==8192);++n;});
   assert(n==int(3*target));
   pcm.packet(nullptr,rate,[&](short v){assert(!v);++n;});
   assert(n==int(4*target));
  }
 }
 VoiceCapture::NativePcm mix;
 assert(!mix.configure(0,16000,1,4,true));
 assert(mix.configure(48000,16000,1,3,false));
 unsigned char packed[]={0,0,192,0,0,192,0,0,192};
 int measured=0;mix.packet(packed,3,[&](short v){measured=v;});assert(measured==-16384);
 using Signal=VoiceCapture::StartupSignal;
 Signal live;
 for(int i=0;i<799;i++)assert(live.frame(0)==Signal::none);
 assert(live.frame(0)==Signal::missing);
 assert(live.frame(60)==Signal::restored);
 for(int i=0;i<180000;i++)assert(live.frame(0)==Signal::none);
 std::cout<<"PASS native PCM, three-second samples, dead stereo channel and 30 minutes of silence after speech\n";
 short softPCM[160*100]{};
 assert(VoiceCapture::inputScale(softPCM,16000)==0);
 std::fill_n(softPCM,16000,short(240));
 softPCM[0]=30000;
 assert(VoiceCapture::inputScale(softPCM,16000)*240>.3f);
 assert(VoiceCapture::pauseFrames("open calculator and add seven plus",true)==95);
 static_assert(D::preRollBytes==16000);
 // Quiet fricative preceding the vowel that finally arms the detector.
 D onset;int triggered=-1;
 for(int f=0;f<220;++f){
  short soft[160];
  for(int i=0;i<160;i++)soft[i]=(i%2?1:-1)*(f<100?10:f<146?34:550);
  if(onset.feed(soft)==D::start)triggered=f;
 }
 assert(triggered>=146&&triggered-D::preRollBytes/320<=100);
 short frame[160]{};
 // A low-gain 200 Hz voice-like signal on a microphone with DC offset.
 VoiceCapture::Conditioner conditioner;
 short raw[160]{},clean[160]{};
 D quiet;
 int startsQuiet=0,endsQuiet=0;
 for(int f=0;f<350;++f){
  for(int i=0;i<160;i++)raw[i]=short(310+(f>=180&&f<245?100:8)*std::sin(i*.07853981634));
  conditioner.process(raw,clean);
  auto e=quiet.feed(clean);
  startsQuiet+=e==D::start;
  endsQuiet+=e==D::complete;
  assert(e!=D::reject);
 }
 assert(startsQuiet==1&&endsQuiet==1);
 D vad;
 auto feed=[&](int value){std::fill_n(frame,160,short(value));return vad.feed(frame);};
 for(int i=0;i<20000;i++)assert(feed(i%90)==D::idle);
 assert(feed(1500)==D::idle);
 assert(feed(0)==D::idle);
 for(int ms:{600,650,800}){
  vad=D(ms);
  assert(feed(0)==D::idle);
  for(int i=0;i<100;i++){
   assert(feed(900)==D::idle);
   assert(feed(900)==D::start);
   for(int j=0;j<40;j++)assert(feed(800)==D::more);
   for(int j=0;j<44;j++){assert(feed(20)==D::more);assert(vad.candidate()==(j==17));}
   assert(feed(800)==D::more);assert(!vad.candidate());
   for(int j=1;j<ms/10;j++)assert(feed(0)==D::more);
   assert(feed(0)==D::complete);
  }
 }
 vad=D();
 for(int j=0;j<40;j++)feed(-32768);
 for(int j=1;j<65;j++)feed(0);
 assert(feed(0)==D::reject);
 for(int i=0;i<1450;i++)feed(1000);
 assert(feed(1000)==D::reject);
 // Steady fan noise from the very first sample. Retain enough headroom
 // for a real utterance and end it while that same fan is still running.
 vad=D();
 for(int i=0;i<180;i++)assert(feed(280+i%20)==D::idle);
 assert(feed(1450)==D::idle);assert(feed(1510)==D::start);
 for(int i=0;i<30;i++)assert(feed(1400)==D::more);
 for(int i=0;i<64;i++)assert(feed(300)==D::more);
 assert(feed(320)==D::complete);
 vad=D();
 assert(feed(250)==D::idle);assert(feed(1200)==D::idle);
 assert(feed(1700)==D::start);
 // Stop can finish early, but a connecting word holds the utterance open.
 using VoiceCapture::pauseFrames;
 for(auto text:{"scroll down","Next tab.","zoom in"}){
  assert(pauseFrames(text,true)==50&&pauseFrames(text,false)!=50);
  for(int endpoint:{650,800}){
   D detector(endpoint);
   short samples[160]{};
   assert(detector.feed(samples)==D::idle);
   std::fill_n(samples,160,short(900));
   for(int n=0;n<40;n++)detector.feed(samples);
   std::fill_n(samples,160,short(0));
   int n=0;
   while(++n<100&&detector.feed(samples,pauseFrames(text,true))==D::more){}
   assert(n==(endpoint==650?50:80));
  }
 }
 for(auto text:{"scroll down then","click pay","type zoom in","next tab and","open calculator"})
  assert(pauseFrames(text,true)!=50);
 assert(pauseFrames(" Stop.",true)==36&&pauseFrames("stop",false)==0);
 assert(pauseFrames("Open Calculator, then...",false)==95);
 assert(pauseFrames("type stop",true)==0&&pauseFrames("click Send",true)==0);
 vad=D();
 for(int i=0;i<40;i++)feed(60);
 for(int i=0;i<32;i++)feed(550);
 for(int i=0;i<84;i++){
  std::fill_n(frame,160,short(60));
  assert(vad.feed(frame,95)==D::more);
 }
 assert(feed(380)==D::more&&vad.quiet==0);
 for(int i=0;i<64;i++)assert(feed(60)==D::more);
 assert(feed(60)==D::complete);
 vad=D();
 for(int i=0;i<40;i++)feed(60);
 for(int i=0;i<6;i++)feed(3000);
 for(int i=0;i<64;i++)feed(60);
 assert(feed(60)==D::reject&&vad.impulse);
 // A hesitant phrase survives another 700 ms gap. A confident Stop
 // always uses 360 ms, even with the learned margin still active.
 vad=D();
 feed(0);
 for(int gap:{50,55,70}){
  for(int i=0;i<30;i++)feed(600);
  for(int i=0;i<gap;i++)assert(feed(0)==D::more);
 }
 assert(vad.extra==12);
 for(int i=0;i<30;i++)feed(600);
 for(int i=1;i<=36;i++){
  std::fill_n(frame,160,short(0));
  assert(vad.feed(frame,36)==(i==36?D::complete:D::more));
 }
 for(int margin:{12,8,4,0}){
  assert(vad.extra==margin);
  for(int i=0;i<30;i++)feed(600);
  for(int i=1;i<65+margin;i++)assert(feed(0)==D::more);
  assert(feed(0)==D::complete);
 }
 std::cout<<"PASS adaptive pauses, early stop and decay\n";
 // Accelerated frame count equivalent to two hours. This checks detector
 // state only. It cannot test the Windows audio driver or wall-clock uptime.
 vad=D();
 int complete=0,starts=0;
 for(int i=0;i<720000;i++){
  const int pos=i%600;
  auto event=feed(pos>=200&&pos<260?900:i%64);
  starts+=event==D::start;
  complete+=event==D::complete;
  assert(event!=D::reject);
 }
 assert(starts==1200&&complete==1200&&!vad.active);
 std::cout<<"PASS 720000 frames and 1200 endpoints in accelerated playback\n";
 std::cout<<"PASS PCM silence, impulses, pauses, clipping, bounds and 300 utterances\n";
}
