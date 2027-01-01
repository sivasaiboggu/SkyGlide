"""Compare offline providers with disposable synthetic fixtures only."""
from pathlib import Path
import hashlib
import json
import subprocess
import tempfile
import time
import wave
import zipfile

MODELS = {"hi":"vosk-model-small-hi-0.22","te":"vosk-model-small-te-0.42"}
TERMS = {
    "hi":["नीचे स्क्रॉल करो", "ऊपर स्क्रॉल करो", "नीचे जाओ", "ऊपर जाओ", "नीचे", "ऊपर", "रुको", "मत करो", "नहीं", "आज मौसम अच्छा है"],
    "te":["కిందకి స్క్రోల్ చేయి", "పైకి స్క్రోల్ చేయి", "కిందకు వెళ్ళు", "పైకి వెళ్ళు", "కింద", "పైకి", "ఆపు", "వద్దు", "ఈ రోజు వాతావరణం బాగుంది"],
}

def compare(root, lang):
    import vosk
    name = MODELS[lang]
    path = root / (name + ".zip")
    subprocess.run(["curl","--proto","=https","-fSsL","--max-time","75","--max-filesize","100000000",
                    "-o",str(path),"https://alphacephei.com/vosk/models/"+path.name],check=True)
    print("Vosk archive",name,path.stat().st_size,hashlib.sha256(path.read_bytes()).hexdigest(),flush=True)
    expected={"hi":"7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48",
              "te":"3e77b05becc7599a596ccebd8b22cb95eb4eca0cfca524827cdfbfd66af09497"}
    if hashlib.sha256(path.read_bytes()).hexdigest()!=expected[lang]:
        raise ValueError("Unexpected model revision")
    with zipfile.ZipFile(path) as z:
        assert sum(i.file_size for i in z.infolist()) < 250000000
        assert all(i.filename.startswith(name+"/") and ".." not in i.filename for i in z.infolist())
        z.extractall(root)
    vosk.SetLogLevel(-1)
    model = vosk.Model(str(root / name))
    print("Vosk lexicon",lang,{t:model.vosk_model_find_word(t) for t in " ".join(TERMS[lang]).split()},flush=True)
    for mode in ("free","vocabulary"):
        for sample in sorted(Path("dist/speech-probes").glob(lang+"-*.wav")):
            with wave.open(str(sample)) as audio:
                pcm = audio.readframes(audio.getnframes())
            t = time.monotonic()
            args = [] if mode=="free" else [json.dumps(TERMS[lang]+["[unk]"],ensure_ascii=False)]
            rec = vosk.KaldiRecognizer(model,16000,*args)
            rec.SetWords(True)
            rec.AcceptWaveform(pcm)
            row=json.loads(rec.FinalResult())
            print("Vosk replay",sample.stem,mode,row.get("text"),[round(w["conf"],3) for w in row.get("result",[])],round(time.monotonic()-t,3),flush=True)

if __name__ == "__main__":
    for language in MODELS:
        with tempfile.TemporaryDirectory() as folder:
            compare(Path(folder),language)
