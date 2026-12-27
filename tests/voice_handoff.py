"""One synthetic speech -> panel -> browser -> editor replay, with external readback.

CI uses the shipping DLL and a child Notepad on a disposable Windows runner.
--controller uses a fixed final transcript and an HTML editor on any platform.
No public network, global keystrokes or preexisting documents are used.
"""

import asyncio
import ctypes as c
import json
import os
import subprocess
import sys
import tempfile
import time
import wave
from pathlib import Path

from playwright.async_api import async_playwright

root = Path(__file__).resolve().parents[1]
app = root / "dist/Windows"
build = root / "dist/voice-build"
phrase = "open chrome then go to github then open notepad then type review issues"


def recognize():
    with wave.open(str(build / "handoff/request.wav")) as wav:
        audio = bytes(16000) + wav.readframes(wav.getnframes()) + bytes(32000)
    clip = subprocess.run(
        [str(build / "Release/QuietCapture.exe")],
        input=audio,
        capture_output=True,
        check=True,
    ).stdout
    dll = c.CDLL(str(app / "SkyVoice.dll"))
    dll.sky_open.argtypes = [c.c_wchar_p]
    dll.sky_open.restype = c.c_void_p
    dll.sky_decode.argtypes = [
        c.c_void_p,
        c.c_char_p,
        c.c_int,
        c.c_char_p,
        c.c_char_p,
        c.c_int,
        c.c_void_p,
        c.c_void_p,
    ]
    dll.sky_close.argtypes = [c.c_void_p]
    dll.sky_close.restype = None
    ctx = dll.sky_open(str(app / "ggml-base-q5_1.bin"))
    assert ctx
    try:
        data = c.create_string_buffer(4096)
        state = dll.sky_decode(
            ctx, clip, len(clip) // 2, b"en", data, len(data), None, None
        )
        text = data.value.decode().strip()
        print("Synthetic handoff decode", state, repr(text))
        return state, text
    finally:
        dll.sky_close(ctx)


async def run(controller, folder, pw):
    state, words = (2, phrase) if controller else recognize()
    correct = (
        words.lower().rstrip(".!?").replace(",", "").replace("git hub", "github")
        == phrase
    )
    b = await pw.chromium.launch(
        executable_path=os.getenv("CHROME"),
        channel=None if controller else "chrome",
    )
    session = await b.new_context()
    panel = await session.new_page()
    page = await session.new_page()
    fixture = Path(folder) / "github.html"
    fixture.write_text("<title>GitHub</title><h1>Fixture</h1>", encoding="utf-8")
    page.set_default_timeout(3000)
    editor = None
    preview = b""
    if not controller:
        preview = subprocess.check_output(
            [str(app / "SkyNotes.exe"), "--sketch"],
            input=b'{"goal":"sketch a cat"}',
            timeout=15,
        )
        assert "ink" in json.loads(preview)
    child = None
    events = []
    path = Path(folder) / "SkyGlide-Blank-Fixture.txt"
    path.touch()
    title = "Example"
    arrived = False
    text = ""

    async def bridge(raw):
        nonlocal child, editor, title, arrived, text
        op, *args = raw
        if op == "personal":
            return json.dumps(dict(glide=dict(ready=True, localMode=True)))
        if op == "onboarding":
            return False
        if op == "look":
            assert args[0] != "image"
            return dict(
                id=1,
                windowId="7",
                pid=8,
                title=title,
                browser=title in ("Chrome", "GitHub"),
                labels=[],
            )
        if op == "act":
            assert state == 2 and correct
            action = args[2]
            assert action == ["chrome", "github", "notepad"][len(events)], args
            events.append(action)
            if action == "chrome":
                title = "Chrome"
            elif action == "github":
                await page.goto(fixture.as_uri())
                title = await page.title()
            else:
                assert arrived
                title = "SkyGlide-Blank-Fixture.txt - Notepad"
                if controller:
                    editor = await session.new_page()
                    await editor.set_content("<textarea></textarea>")
                else:
                    child = subprocess.Popen(
                        [
                            str(
                                Path(os.environ["SystemRoot"]) / "System32/notepad.exe"
                            ),
                            str(path),
                        ]
                    )
        if op == "browserResults":
            arrived = (
                page.url == fixture.as_uri()
                and await page.locator("h1").inner_text() == "Fixture"
            )
            return "7:8" if arrived else False
        if op == "launched":
            assert events[-1] == args[0]
            return "7:8"
        if op == "emptyNote":
            assert arrived and events[-1] == "notepad"
            text = args[1]
            assert text.lower().rstrip(".") == "review issues", text
            return 12
        if op == "writeEmptyNote":
            assert args[0] == "12" and text
            if controller:
                field = editor.locator("textarea")
                assert not await field.input_value()
                await field.fill(text)
                assert await field.input_value() == text
            else:
                assert child.poll() is None
                subprocess.run(
                    [str(root / "dist/BrowserNative.exe"), str(child.pid), text],
                    input=preview,
                    timeout=18,
                    check=True,
                )
                assert path.stat().st_size == 0
            events.append("readback")
        assert op not in ("account", "chat", "timer")
        return True

    try:
        await panel.expose_function("fixture", bridge)
        await panel.add_init_script(
            "window.hostBridge=raw=>fixture(raw.split('|').slice(1).map(decodeURIComponent))"
        )
        await panel.goto((app / "panel.html").as_uri())
        await panel.click("#mic")
        await panel.evaluate("signal('micReady','')")
        start = time.perf_counter()
        await panel.evaluate(
            "([event,text])=>signal(event,text)",
            ["heard" if state == 2 else "uncertain", words],
        )
        if not correct or state != 2:
            assert not events
            raise AssertionError(
                "Synthetic speech did not confidently match the complete handoff"
            )
        assert events == ["chrome", "github", "notepad", "readback"], (
            events,
            await panel.inner_text("#message"),
        )
        print(
            "PASS",
            "controller / Chromium / textarea"
            if controller
            else "synthetic DLL / Chrome fixture / native Notepad",
            events,
            "final to readback ms",
            round((time.perf_counter() - start) * 1000),
        )
    finally:
        if child and child.poll() is None:
            child.kill()
            child.wait()
        await b.close()


async def main():
    with tempfile.TemporaryDirectory() as folder:
        async with async_playwright() as pw:
            await asyncio.wait_for(
                run(sys.argv[1:] == ["--controller"], folder, pw), 90
            )


if __name__ == "__main__":
    asyncio.run(main())
