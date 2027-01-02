"""Generate public speech only in memory and request a single speech-only grant."""
import audioop
import base64
import io
import json
import os
import subprocess
import sys
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT))
from desktop_agent.gemini_preview import Meter, run, PreviewError

CASES = [
    ("open calculator","कैलकुलेटर खोलो","క్యాలిక్యులేటర్ తెరవండి"),
    ("scroll down","नीचे स्क्रॉल करो","కిందకి స్క్రోల్ చేయి"),
    ("open chrome","क्रोम खोलें","క్రోమ్ తెరవండి"),
    ("new tab","नया टैब खोलो","కొత్త ట్యాబ్ తెరువు"),
    ("scroll up","ऊपर स्क्रॉल करो","పైకి స్క్రోల్ చేయండి"),
    ("previous tab","पिछला टैब","మునుపటి ట్యాబ్"),
    ("open notepad","नोटपैड खोलो","నోట్‌ప్యాడ్ తెరువు"),
    ("next tab","अगला टैब","తదుపరి ట్యాబ్"),
    ("go back","वापस जाओ","వెనక్కి వెళ్ళు"),
    ("stop","सुनना बंद करो","ఆపండి")
]


def synth(lang,phrase):
    wav=subprocess.check_output(["espeak-ng","--stdout","-s","140","-v",lang,phrase],timeout=5)
    with wave.open(io.BytesIO(wav)) as audio:
        assert audio.getsampwidth()==2 and audio.getnchannels()==1
        pcm=audioop.ratecv(audio.readframes(500000),2,1,audio.getframerate(),16000,None)[0]
    assert 3200<len(pcm)<320000
    data=bytes(6400)+pcm+bytes(48000)
    return base64.b64encode(data+bytes(-len(data)%1280)).decode()


def main():
    key=os.environ.pop("GEMINI_API_KEY","")
    if not key:
        sys.exit("Missing repository secret")
    fixtures=[dict(lang=lang,expected=row[0],audio=synth(lang,row[index]))
              for index,lang in enumerate(("en-us","hi","te")) for row in CASES]
    grant=run(dict(mode="speechToken",key=key,approved18=True,billingOff=True),Meter(":memory:"),iter(()))
    # Neither espeak nor Node receives the API key. No shell, temp media or token arguments.
    process=subprocess.run(["node","tests/public_speech.js"],cwd=ROOT,
        input=json.dumps(dict(fixtures=fixtures,token=grant["token"])),text=True,
        stderr=subprocess.DEVNULL,timeout=300)
    sys.exit(process.returncode)


if __name__=="__main__":
    try:
        main()
    except PreviewError:
        sys.exit("Speech-only session unavailable before streaming")
    except Exception as exc:
        sys.exit("Public voice setup failed at "+type(exc).__name__)
