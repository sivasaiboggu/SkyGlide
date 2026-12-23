"""Build the original stereo score and sync speech against the frame timeline."""

import json, subprocess
from pathlib import Path
import numpy as np
from scipy.io.wavfile import read, write

scenes = json.load(open("timeline.json", encoding="utf-8"))
rate = 24000
frames = scenes[-1]["end"]
bed = np.zeros((frames * 1000, 2), dtype="float32")
voice = np.zeros(len(bed), dtype="float32")
for i, scene in enumerate(scenes):
    for j, cue in enumerate(scene["cues"]):
        sr, sound = read(f"out/{i}-{j}.wav")
        assert sr == rate
        start = cue["start"] * 1000
        assert start + len(sound) <= cue["end"] * 1000
        voice[start : start + len(sound)] = sound / 32768


def play(start, midi, gain, pan, pad=False):
    offset = round(start * rate)
    if offset >= len(bed):
        return
    t = np.arange(min(int(rate * 5.4), len(bed) - offset)) / rate
    p = 2 * np.pi * 440 * 2 ** ((midi - 69) / 12) * t
    if pad:
        y = (0.68 * np.sin(p) + 0.32 * np.sin(p * 1.002)) * np.sin(t * np.pi / 5.4) ** 2
    else:
        y = (
            (
                np.sin(p)
                + 0.25 * np.sin(2.001 * p) * np.exp(-2 * t)
                + 0.085 * np.sin(3.01 * p) * np.exp(-3 * t)
            )
            * (1 - np.exp(-78 * t))
            * np.exp(-1.56 * t)
        )
    bed[offset : offset + len(t)] += y[:, None] * gain * np.array([1 - pan, 1 + pan])


chords = [
    [38, 54, 57, 61, 64, 69],
    [33, 52, 56, 59, 61, 64],
    [35, 54, 57, 61, 62, 66],
    [31, 50, 57, 59, 62, 69],
    [40, 55, 59, 62, 66, 71],
    [33, 52, 57, 59, 61, 69],
    [31, 54, 57, 59, 62, 66],
    [38, 54, 57, 61, 64, 69],
]
bars = max(1, round(frames / 24 / 3.2))
for n in range(bars):
    at = n * 3.2
    chord = chords[n % 8] if n < bars - 1 else chords[0]
    for k, m in enumerate(chord[:4]):
        play(at, m, 0.015, 0.2 * np.cos(k), True)
    pattern = [[1, 3, 4, 5, 2], [2, 4, 3, 1, 4], [1, 2, 5, 4, 3], [2, 3, 4, 3, 1]][
        n // 4 % 4
    ]
    for k, j in enumerate(pattern):
        t = at + [0, 0.09, 0.8, 1.6, 2.4][k]
        if n == bars - 1 and k > 2:
            break
        play(t, chord[j], 0.034 if k != 3 else 0.044, 0.29 * np.sin(j))
        play(t + 0.4, chord[j], 0.007, -0.35 * np.sin(j))
for s in scenes[1:]:
    play(s["start"] / 24, 81, 0.012, 0.4)
bed *= np.clip(np.arange(len(bed))[::-1] / (rate * 2.2), 0, 1)[:, None]
write("out/mix.wav", rate, bed + voice[:, None] * 0.78)
subprocess.run(
    [
        "ffmpeg",
        "-loglevel",
        "error",
        "-y",
        "-i",
        "out/mix.wav",
        "-af",
        "highpass=f=55,loudnorm=I=-16:TP=-1.8:LRA=8",
        "-ar",
        "48000",
        "-b:a",
        "160k",
        "out/audio.m4a",
    ],
    check=True,
)
