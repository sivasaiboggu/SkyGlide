// Test helper only. Replay signed mono 16 kHz PCM through the capture front
// end and return the first complete utterance for the packaged Whisper DLL.
#include "../windows/voice/audio_frames.h"
#include <string>
#include <cstdio>
#ifdef _WIN32
#include <io.h>
#include <fcntl.h>
#endif
int main(int argc,char**){
#ifdef _WIN32
 _setmode(_fileno(stdin),_O_BINARY);
 _setmode(_fileno(stdout),_O_BINARY);
#endif
 using D=VoiceCapture::Detector;
 D gate;
 VoiceCapture::Conditioner filter;
 short raw[160]{},clean[160]{};
 VoiceCapture::PreRoll history;
 std::string pcm;
 int frames=0;
 while(fread(raw,sizeof(short),160,stdin)==160){
  ++frames;
  filter.process(raw,clean);
  auto event=gate.feed(clean);
  if(event==D::idle){history.push(clean);continue;}
  if(event==D::start)history.take(pcm);
  pcm.append(reinterpret_cast<const char*>(clean),sizeof clean);
  if(event==D::reject)pcm.clear();
  if(event==D::complete){
   // The speculative decode starts at 180 ms of quiet.
   if(argc>1)fprintf(stderr,"%d %d\n",frames-gate.endpoint,gate.endpoint);
   pcm.resize(pcm.size()-(gate.endpoint-18)*sizeof clean);
   return fwrite(pcm.data(),1,pcm.size(),stdout)==pcm.size()?0:2;
  }
 }
 return 1;
}
