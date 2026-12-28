"""Replay generated speech through the production detector. No microphone required.
Needs g++, NumPy and an FFmpeg build with libflite. Run on Linux.
"""
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

import numpy as np

root = Path(__file__).resolve().parents[1]
driver = r"""
#include "windows/voice/audio_frames.h"
#include <iostream>
using Detection = VoiceCapture::Detector;
int main() {
    Detection d;
    VoiceCapture::TurnEndpoint turn(650);
    VoiceCapture::PreRoll pre;
    VoiceCapture::Conditioner filter;
    short frame[160], clean[160];
    int index=0;
    while (std::cin.read(reinterpret_cast<char*>(frame),sizeof frame)) {
        if (turn.result==VoiceCapture::TurnEndpoint::recording &&
            turn.feed(frame)==VoiceCapture::TurnEndpoint::end)
            std::cout<<"gemini "<<turn.count<<"\n";
        filter.process(frame,clean);
        auto event=d.feed(clean);
        if (event==Detection::idle) pre.push(clean);
        if (event==Detection::start) {
            std::string retained;
            pre.take(retained);
            std::cout<<"start "<<index-int(retained.size()/320)<<"\n";
        }
        if (event==Detection::complete) std::cout<<"complete "<<index<<"\n";
        if (event==Detection::reject) std::cout<<"reject "<<index<<"\n";
        ++index;
    }
}
"""
commands = (
    "Open Calculator then snap left then open Notepad then snap right",
    "Where is the Search button", "Open Outlook", "Send this email",
    "Wait do it on the left", "Stop", "Scroll down", "New tab"
)
voices = ("slt", "awb", "kal16")
def check(binary, clip, sigma, rng, lead=16000):
    # Frame indices are relative to the first and last non-silent synthesizer samples.
    speech = np.flatnonzero(np.abs(clip.astype(float)) > 32)
    first, last = speech[0], speech[-1]
    speech = clip[first:last + 1]
    audio = np.pad(speech, (lead, 32000)).astype(float)
    signal = np.clip(audio + rng.normal(0, sigma, size=len(audio)), -32768, 32767).astype('<i2')
    if isinstance(binary, list):
        end = int(subprocess.check_output(binary, input=signal.tobytes()))
        return 'bounded' if end * 160 >= len(speech) + lead else 'Android endpoint'
    events = subprocess.check_output([binary], input=signal.tobytes()).decode().splitlines()
    ends = [int(e.split()[1]) for e in events if e.startswith('gemini ')]
    if len(ends) != 1 or ends[0]*160 < len(speech)+lead or ends[0]%4:
        return 'Gemini endpoint'
    events = [e for e in events if not e.startswith('gemini ')]
    if len(events) != 2 or not events[0].startswith("start ") or not events[1].startswith("complete "):
        return 'segmentation'
    if int(events[0].split()[1]) > lead // 160:
        return 'late start'
    if int(events[1].split()[1]) * 160 < len(speech) + lead:
        return 'early end'
    return 'bounded'

def main():
    from collections import Counter
    rng = np.random.default_rng(87)
    totals = {sigma: Counter() for sigma in (0, 52, 120, 200, 300)}
    quiet = Counter()
    immediate = Counter()
    with TemporaryDirectory() as temp:
        binary = Path(temp)/"detector"
        subprocess.run(["g++","-std=c++17","-O2","-I",str(root),"-x","c++","-","-o",str(binary)],
                       input=driver.encode(), check=True)
        if "--android" in sys.argv:
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", temp,
                            str(root/"android/src/main/java/dev/glidecue/SpeechBoundary.java"),
                            str(root/"tests/AndroidBoundaryReplay.java")], check=True)
            binary = ["java", "-cp", temp, "dev.glidecue.AndroidBoundaryReplay"]
        for voice in voices:
            for words in commands:
                data = subprocess.check_output(["ffmpeg", "-nostdin", "-loglevel", "error", "-f", "lavfi", "-i",
                    f"flite=text='{words}':voice={voice}", "-ac", "1", "-ar", "16000", "-f", "s16le", "-"])
                if words in ("Scroll down", "Open Outlook", "New tab"):
                    quiet[check(binary, np.frombuffer(data, dtype='<i2')*.04, 0, rng)] += 1
                immediate[check(binary, np.frombuffer(data, dtype='<i2'), 0, rng, lead=0)] += 1
                for sigma, summary in totals.items():
                    summary[check(binary, np.frombuffer(data, dtype='<i2'), sigma, rng)] += 1
        for sigma, summary in totals.items():
            print("Noise standard deviation in PCM units", sigma, dict(summary))
        print('Low gain', dict(quiet))
        assert quiet['bounded']==9
        print('Speech at the first sample', dict(immediate))
        for counter in [immediate, *totals.values()]:
            assert counter['bounded'] == len(voices) * len(commands)

if __name__ == "__main__":
    main()
