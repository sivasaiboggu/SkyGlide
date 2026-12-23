"""Run here with kokoro-onnx, numpy and scipy. Supply model and voice bank paths."""

from pathlib import Path
import json, sys, math
import numpy as np
from scipy.io.wavfile import write
from kokoro_onnx import Kokoro

model = Kokoro(*sys.argv[1:3])
out = Path("out")
out.mkdir(exist_ok=True)
clock = 0
timeline = []
for i, (key, a, b, *phrases) in enumerate(json.load(open("script.json", encoding="utf-8"))):
    start = clock
    clock += 15 if i else 26
    cues = []
    for j, phrase in enumerate(phrases):
        audio, rate = model.create(
            phrase.replace("SkyGlide", "Sky Glide"),
            voice="af_heart",
            speed=1.0,
            lang="en-us",
        )
        sound = np.flatnonzero(np.abs(audio) > 0.006)
        audio = audio[max(0, sound[0] - 1800) : sound[-1] + 4800]
        audio = audio * 0.87 / max(np.max(np.abs(audio)), 0.01)
        write(out / f"{i}-{j}.wav", rate, (audio * 32767).astype(np.int16))
        length = math.ceil(len(audio) * 24 / rate)
        cues.append(dict(text=phrase, start=clock, end=clock + length))
        clock += length + 8
    clock += 10 if key != "outro" else 38
    timeline.append(dict(key=key, a=a, b=b, start=start, end=clock, cues=cues))
    print(key, start / 24, clock / 24, flush=True)
Path("timeline.json").write_text(
    json.dumps(timeline, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
)
