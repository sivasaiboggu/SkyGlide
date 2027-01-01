"""Generate small, non-user regression samples outside the release archive."""
import audioop
from pathlib import Path
import subprocess
import tempfile
import wave


def generate(out):
    out.mkdir(parents=True, exist_ok=True)
    for name, text in {
        "hi-down": "नीचे स्क्रॉल करो",
        "hi-up": "ऊपर स्क्रॉल करो",
        "hi-mixed": "नीचे scroll करो",
        "hi-neutral": "आज मौसम अच्छा है",
        "te-down": "కిందకి స్క్రోల్ చేయి",
        "te-up": "పైకి స్క్రోల్ చేయి",
        "te-mixed": "scroll down చేయి",
        "te-neutral": "ఈ రోజు వాతావరణం బాగుంది",
        "en-neutral": "The red bicycle is parked under the tree.",
    }.items():
        with tempfile.TemporaryDirectory() as temp:
            source = Path(temp) / "source.wav"
            subprocess.run(["espeak-ng", "-s", "145", "-v", name[:2], "-w", str(source),
                            "--stdin"], input=text.encode(), check=True)
            with wave.open(str(source)) as audio:
                assert audio.getnchannels() == 1 and audio.getsampwidth() == 2
                pcm, _ = audioop.ratecv(audio.readframes(audio.getnframes()), 2, 1,
                                        audio.getframerate(), 16000, None)
            with wave.open(str(out / (name + ".wav")), "wb") as audio:
                audio.setparams((1, 2, 16000, 0, "NONE", ""))
                audio.writeframes(bytes(6400) + pcm + bytes(6400))


if __name__ == "__main__":
    generate(Path("dist/speech-probes"))

    # Optional runtime comparison. Synthetic files only, outside the packaged app.
    import os
    import sys
    if os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted":
        with tempfile.TemporaryDirectory() as folder:
            result = subprocess.run([sys.executable, "-m", "pip", "install", "--target", folder,
                                     "--disable-pip-version-check", "numpy==2.2.6", "onnxruntime==1.22.1"])
            if not result.returncode:
                result = subprocess.run([sys.executable, "tests/indic_compare.py"],
                                        env={**os.environ, "PYTHONPATH": folder})
            print("Offline comparison exit", result.returncode)
