"""Windows synthetic PCM -> shipping decoder and panel -> observed browser scroll.

Replay timing starts at the detector's last voiced frame. Precompute segmentation
with QuietCapture. Replay the lookahead at wall speed and conservatively wait for
the normal endpoint even if the recognizer could have shortened it. The wheel
adapter replaces native Windows input. No device, account or network is used.
"""
import ctypes as c
import json
from pathlib import Path
import statistics
import subprocess
import time
import wave
from playwright.sync_api import sync_playwright

build = Path("dist/voice-build")
app = Path("dist/Windows").resolve()


def replay(panel, page, decoder, ctx):
    with wave.open(str(build / "scroll down.wav")) as audio:
        raw = bytes(16000) + audio.readframes(audio.getnframes()) + bytes(32000)
    capture = subprocess.run([str(build / "Release/QuietCapture.exe"), "--timing"],
                             input=raw, capture_output=True, check=True)
    end, pause = map(int, capture.stderr.split())
    assert end > 50 and pause == 65
    clip = capture.stdout
    times = []
    decode_ms = []
    for _ in range(20):
        page.evaluate("scrollTo(0,0)")
        page.wait_for_function("scrollY===0")
        result = c.create_string_buffer(4096)
        start = time.perf_counter()
        time.sleep(.18)
        before = time.perf_counter()
        status = decoder.sky_decode(ctx, clip, len(clip)//2, b'en', result, len(result), None, None)
        decoded = time.perf_counter()
        assert status == 2 and result.value.lower().strip().rstrip(b".!?") == b"scroll down", (status, result.value)
        time.sleep(max(0, start + pause/100 - decoded))
        panel.evaluate("w=>signal('heard',w)", result.value.decode())
        page.wait_for_function("scrollY>0", timeout=2000)
        elapsed = (time.perf_counter()-start)*1000
        times.append(round(elapsed))
        decode_ms.append(round((decoded - before) * 1000))
        print("Synthetic scroll ms decode / end to observed scroll / file speech region to scroll",
              round((decoded-before)*1000), round(elapsed), round(elapsed+(end-50)*10))
    print("Decoder ms median / p95 / max", statistics.median(decode_ms), sorted(decode_ms)[18], max(decode_ms))
    print("Misses where decoder alone consumed the remaining 820 ms after lookahead",
          sum(t >= 1000 and d >= 820 for t, d in zip(times, decode_ms)))
    print("Synthetic end-to-scroll ms median / p95 / max / under 1 second",
          statistics.median(times), sorted(times)[18], max(times), sum(t < 1000 for t in times), "of", len(times))


with sync_playwright() as pw:
    browser = pw.chromium.launch()
    panel, page = browser.new_page(), browser.new_page()
    page.set_content("<main style='height:5000px'>Local scroll probe</main>")
    actions = []
    def bridge(raw):
        op, *args = raw
        if op == 'personal':
            return json.dumps(dict(glide=dict(ready=True, localMode=True)))
        if op == 'onboarding':
            return False
        if op == 'look':
            return dict(id=1, windowId='7', pid=8, title="Fixture", browser=True, labels=[])
        if op == 'act':
            actions.append(args[1:3])
            if args[1:3] == ['scroll', 'down']:
                page.mouse.wheel(0, 250)
        assert op not in ('account', 'timer')
        return True
    panel.expose_function("fixture", bridge)
    panel.add_init_script("window.hostBridge=raw=>fixture(raw.split('|').slice(1).map(decodeURIComponent))")
    panel.goto((app / "panel.html").as_uri())
    panel.click("#mic")
    panel.evaluate("signal('micReady','')")
    dll = c.CDLL(str(app / "SkyVoice.dll"))
    dll.sky_open.argtypes = [c.c_wchar_p]
    dll.sky_open.restype = c.c_void_p
    dll.sky_decode.argtypes = [c.c_void_p, c.c_char_p, c.c_int, c.c_char_p, c.c_char_p, c.c_int, c.c_void_p, c.c_void_p]
    dll.sky_close.argtypes = [c.c_void_p]
    dll.sky_close.restype = None
    ctx = dll.sky_open(str(app / "ggml-base-q5_1.bin"))
    assert ctx
    try:
        replay(panel, page, dll, ctx)
        assert actions == [['scroll', 'down']] * 20
    finally:
        dll.sky_close(ctx)
    for samples in sorted(build.glob("*-language.json")):
        for name, state, words in json.loads(samples.read_text()):
            actions.clear()
            panel.evaluate("signal('soundStart','')")
            panel.evaluate("([k,w])=>signal(k,w)", ["heard" if state == 2 else "uncertain", words])
            allowed = [] if name.endswith("neutral") or state != 2 else [["scroll", "up" if name.endswith("up") else "down"]]
            print("Probe controller", samples.stem, name, state, actions)
            assert not actions or actions == allowed, name
            print("Editable navigation suggestion", samples.stem, name,
                  panel.get_by_text("Edit suggestion", exact=True).is_visible())
            assert not panel.is_visible("#approve")
    browser.close()
