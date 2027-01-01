"""Exercise the installer speech library on a recorded sample and silence."""
import ctypes as c
import json
from pathlib import Path
import sys
import time
import wave
import tempfile

folder, sample, fixtures = map(Path, sys.argv[1:])
engine = c.CDLL(str(folder.resolve() / 'SkyVoice.dll'))
engine.sky_open.argtypes = [c.c_wchar_p]
engine.sky_open.restype = c.c_void_p
engine.sky_close.argtypes = [c.c_void_p]
engine.sky_close.restype = None
engine.sky_decode.argtypes = [c.c_void_p, c.c_char_p, c.c_int, c.c_char_p,
                              c.c_char_p, c.c_int, c.c_void_p, c.c_void_p]
engine.sky_preview.argtypes = engine.sky_decode.argtypes
# Normal builds do not fetch the 181 MiB model. Exercise both refusal paths
# before any model parser sees the supplied bytes. An exact-size sparse file
# must not pass just because its metadata resembles the optional model.
engine.sky_open_small.argtypes = [c.c_wchar_p]
engine.sky_open_small.restype = c.c_void_p
with tempfile.TemporaryDirectory() as tmp:
    invalid = Path(tmp) / 'ggml-small-q5_1.bin'
    invalid.write_bytes(b'not a Whisper model')
    assert not engine.sky_open(str(invalid))
    assert not engine.sky_open_small(str(invalid))
    with invalid.open('wb') as fake:
        fake.truncate(190085487)
    assert not engine.sky_open_small(str(invalid))
ctx = engine.sky_open(str(folder / 'ggml-base-q5_1.bin'))
assert ctx
try:
    with wave.open(str(sample)) as audio:
        assert (audio.getnchannels(), audio.getframerate(), audio.getsampwidth()) == (1, 16000, 2)
        pcm = audio.readframes(audio.getnframes())
    result = c.create_string_buffer(4096)
    start = time.monotonic()
    status = engine.sky_decode(ctx, pcm, len(pcm)//2, b'en', result, len(result), None, None)
    print('Voice check', status, result.value, 'decode seconds', round(time.monotonic() - start, 3))
    assert status in (1, 2) and b'country' in result.value.lower()
    assert engine.sky_preview(ctx, bytes(32000), 16000, b'en', result, len(result), None, None) == 0
    assert not result.value
    # A short clip takes the same reduced context path as desktop commands.
    start = time.monotonic()
    short = pcm[:16000*2*5]
    status = engine.sky_decode(ctx, short, len(short)//2, b'en', result, len(result), None, None)
    print('Voice check short', status, result.value, 'decode seconds', round(time.monotonic() - start, 3))
    assert status in (1, 2) and b'american' in result.value.lower()
    assert engine.sky_decode(ctx, bytes(32000), 16000, b'en', result, len(result), None, None) == 0
    assert not result.value
    # Never forward unknown speech as an action in the harness. Exercise
    # the same confidence gate and controller in the separate replay step.
    probes = fixtures.parent / 'speech-probes'
    if probes.exists():
        def probe_model(model, variant):
            rows = []
            for lang in ('en', 'hi', 'te', 'auto'):
                assert engine.sky_decode(model, bytes(64000), 32000, lang.encode(), result, len(result), None, None) == 0
                assert not result.value
            for path in sorted(probes.glob('*.wav')):
                with wave.open(str(path)) as audio:
                    block = audio.readframes(audio.getnframes())
                start = time.monotonic()
                state = engine.sky_decode(model, block, len(block)//2, path.stem[:2].encode(), result, len(result), None, None)
                assert state >= 0
                rows.append([path.stem, state, result.value.decode().strip()])
                print('Language probe', variant, path.stem, state, ascii(rows[-1][2]), round(time.monotonic()-start, 3))
                if variant == "base" and state == 1 and 4800 <= len(block)//2 <= 64000:
                    start = time.monotonic()
                    retry = engine.sky_decode(model, block, len(block)//2, b'auto', result, len(result), None, None)
                    assert retry in (0, 1, 2)
                    # A second guess must never replace the replay's actual primary state.
                    print('Detector draft only', path.stem, retry, ascii(result.value.decode().strip()),
                          round(time.monotonic()-start, 3))
            assert len(rows) == 9
            (fixtures / (variant + "-language.json")).write_text(json.dumps(rows), encoding='utf-8')
        probe_model(ctx, "base")
        small_path = fixtures / "ggml-small-q5_1.bin"
        if small_path.is_file():
            optional = engine.sky_open_small(str(small_path))
            assert optional
            try:
                probe_model(optional, "small")
            finally:
                engine.sky_close(optional)
    passed = recognized = 0
    clips = list(fixtures.glob('*.wav'))
    replay = []
    for path in clips:
        with wave.open(str(path)) as audio:
            assert (audio.getnchannels(), audio.getframerate(), audio.getsampwidth()) == (1, 16000, 2)
            pcm = bytes(6400) + audio.readframes(audio.getnframes()) + bytes(13440)
        if path.stem in ("scroll down", "open outlook", "hey glide", "hey sky glide"):
            before = time.monotonic()
            draft = engine.sky_preview(ctx, pcm, len(pcm)//2, b'en', result, len(result), None, None)
            assert draft in (0,1,2)
            print("Synthetic preview only", path.stem, draft, round((time.monotonic()-before)*1000), "ms")
        start = time.monotonic()
        status = engine.sky_decode(ctx, pcm, len(pcm)//2, b'en', result, len(result), None, None)
        replay.append([path.stem, status, result.value.decode()])
        matched = status == 2 and result.value.decode().lower().strip().rstrip('.!?') == path.stem
        # Wake and cancellation fixtures must not mask a navigation regression.
        recognized += matched
        passed += matched and path.stem in ('open pictures', 'scroll down', 'show grid')
        print('Voice check synthetic', path.stem, status, result.value, round(time.monotonic()-start, 3))
    if clips:
        def transcript(value):
            return value.lower().strip().rstrip(".!?").replace("skyglide", "sky glide")
        exact = sum(transcript(actual) == transcript(expected) for expected, _, actual in replay)
        print("English confident exact / total", sum(state == 2 and transcript(actual) == transcript(expected)
              for expected, state, actual in replay), len(clips))
        print("Normalized transcript matches including review-only drafts", exact, "of", len(replay))
        assert exact >= 29, "Transcript regression"
        wakes = {"hey glide", "hey sky glide"}
        confident = {expected for expected, state, actual in replay
                     if expected in wakes and state == 2 and transcript(actual) == expected}
        assert confident == wakes, "Standalone greeting needs a confident whole-name match"
        print("PASS both isolated English wake phrases confirmed without a command")
        # These come from the disposable build directory, never from the mic.
        (fixtures / 'speech-fixtures.json').write_text(json.dumps(replay), encoding='utf-8')
        print("Exact confident matches on synthetic clips", recognized, "of", len(clips))
        assert passed >= 1, 'No synthetic navigation commands matched confidently'
        assert len(clips) >= 32 and recognized >= 26, "Speech fixture accuracy regressed"
        # Keep the more challenging English turns separate. No fixture
        # dispatches a real application or sends audio to a provider.
        import re
        turns = sorted((fixtures / "english-turns").glob("*.wav"))
        assert len(turns) == 6
        matches = confident = 0
        for path in turns:
            with wave.open(str(path)) as audio:
                clip = bytes(6400) + audio.readframes(audio.getnframes()) + bytes(13440)
            status = engine.sky_decode(ctx, clip, len(clip)//2, b'en', result, len(result), None, None)
            assert status in (0, 1, 2)
            words = re.sub('[,.!?]', '', transcript(result.value.decode()))
            matches += words == path.stem
            confident += status == 2 and words == path.stem
            print("English turn", path.stem, status, ascii(words))
        print("English chained transcripts / confident / total", matches, confident, len(turns))
        assert matches >= 5 and confident >= 5, "English multi-step speech accuracy regressed"
        abort = c.CFUNCTYPE(c.c_bool, c.c_void_p)(lambda _: True)
        assert engine.sky_decode(ctx, clip, len(clip)//2, b'en', result, len(result), abort, None) == -1
        assert not result.value
        print("PASS cancelled decode leaves no dispatchable words")
        # Repeat synthetic speech at 1/16 gain with DC bias and trailing
        # silence. Include the detector and pre-roll in this pass.
        import array
        import subprocess
        quiet_totals = [0, 0, 0]
        for name in ('open calculator', 'open notepad', 'open paint', 'scroll down', 'snap left', 'new tab'):
            with wave.open(str(fixtures / (name + '.wav'))) as audio:
                samples = array.array('h', audio.readframes(audio.getnframes()))
            quiet = array.array('h', [350] * 16000)
            quiet.extend(350 + sample // 16 for sample in samples)
            quiet.extend([350] * 16000)
            capture = subprocess.run([str(fixtures / 'Release/QuietCapture.exe')],
                                     input=quiet.tobytes(), capture_output=True)
            if capture.returncode == 1:
                continue
            capture.check_returncode()
            quiet_totals[0] += 1
            clip = capture.stdout
            status = engine.sky_decode(ctx, clip, len(clip)//2, b'en', result, len(result), None, None)
            if result.value.decode().lower().strip().rstrip('.!?') == name:
                quiet_totals[1] += 1
                quiet_totals[2] += status == 2
        print('Low-gain PCM clips (of 6), detected / matched / confident', quiet_totals)
        assert quiet_totals[0] >= 4 and quiet_totals[1] >= 2
finally:
    engine.sky_close(ctx)
