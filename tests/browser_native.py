"""Only run on an isolated Windows desktop. The three documents are local fixtures."""
import asyncio
import ctypes
import os
import tempfile
import secrets
from pathlib import Path
from playwright.async_api import async_playwright


async def check(pw, channel):
    with tempfile.TemporaryDirectory() as profile:
        ctx = await pw.chromium.launch_persistent_context(
            profile, channel=channel, headless=False, no_viewport=True,
            args=["--force-renderer-accessibility", "--no-first-run", "--no-default-browser-check"])
        proc = None
        try:
            await ctx.route("https://**/*", lambda r: r.abort())

            suffix = "".join(secrets.choice("abcdefghjkmnpqrstuvwxyz") for _ in range(8))
            async def populate(page, name):
                file = Path(profile) / (name + ".html")
                file.write_text(f"""<title>SG-Fixture-{name}</title>
                    <div role="tablist"><button role="tab">SG-Fixture-Outlook</button></div>
                    <button onclick="document.body.dataset.checked='yes'">SG Fixture Preview</button>
                    <button onclick="document.body.dataset.actions=1+Number(document.body.dataset.actions||0)">SG Action Target</button>
                    <form onsubmit="document.body.dataset.submitted='yes';return false">
                      <input aria-label="Search box" id="lookup">
                      <input aria-label="Section {suffix}" id="named">
                      <input aria-label="Duplicate"><input aria-label="Duplicate">
                      <input type="password" aria-label="Secret fixture" autocomplete="off">
                    </form>
                    <h2 style="margin-top:2500px">Fixture heading</h2>""", encoding="utf-8")
                await page.goto(file.as_uri())
                return page

            home = await populate(ctx.pages[0], "Home")
            spare = await populate(await ctx.new_page(), "Spare")
            mail = await populate(await ctx.new_page(), "Outlook")
            await home.bring_to_front()
            await home.wait_for_timeout(650)
            proc = await asyncio.create_subprocess_exec(str(Path("dist/BrowserNative.exe").resolve()),
                env={**os.environ, "SKYGLIDE_EDIT_FIXTURE": suffix},
                stdin=asyncio.subprocess.PIPE, stdout=asyncio.subprocess.PIPE)
            ready = await asyncio.wait_for(proc.stdout.readline(), 45)
            assert ready.strip() == b"READY", (channel, ready, await proc.wait())
            await home.wait_for_timeout(750)
            position = await home.evaluate("""() => {
                const r = document.querySelector('h2').getBoundingClientRect()
                return {top:r.top, height:innerHeight, scroll:scrollY, visible:r.top<innerHeight && r.bottom>0}
            }""")
            assert await home.input_value("#lookup") == "Red and Blue"
            assert await home.input_value("#named") == "North Trail"
            assert await spare.input_value("#named") == ""
            assert await home.locator('[aria-label="Duplicate"]').evaluate_all("items=>items.every(i=>!i.value)")
            print(channel, "PASS randomized document field and isolation", flush=True)
            assert await home.evaluate("!document.body.dataset.submitted")
            print(channel, "PASS document draft observed without submission", flush=True)
            print(channel, "heading", position, flush=True)
            # Same title set and count after reordering. Keep the original
            # requested page alive while its index moves from three to two.
            await mail.bring_to_front()
            await mail.wait_for_timeout(350)
            # Playwright's page keyboard targets the renderer. Use the native
            # tab shortcut only on this foreground disposable fixture.
            user = ctypes.windll.user32
            user.GetForegroundWindow.restype = ctypes.c_void_p
            title = ctypes.create_unicode_buffer(512)
            user.GetWindowTextW(ctypes.c_void_p(user.GetForegroundWindow()), title, len(title))
            assert "SG-Fixture-Outlook" in title.value, channel
            for key, flags in [(17, 0), (16, 0), (33, 1), (33, 3), (16, 2), (17, 2)]:
                user.keybd_event(key, 0, flags, 0)
            await mail.wait_for_timeout(350)
            assert all(not p.is_closed() for p in (home, spare, mail))
            await home.bring_to_front()
            await home.wait_for_timeout(650)
            output, _ = await asyncio.wait_for(proc.communicate(b"Y\n"), 30)
            print(channel, output.decode(), flush=True)
            assert proc.returncode == 0, (channel, proc.returncode)
            assert await mail.evaluate("document.visibilityState === 'visible'")
            assert await home.get_attribute("body", "data-checked") == "yes"
            if os.getenv("SKYGLIDE_DISPOSABLE_CAPTURE"):
                assert await home.get_attribute("body","data-actions") == "1", channel
            assert position["visible"] and position["scroll"] > 0, position
        finally:
            if proc and proc.returncode is None:
                proc.kill()
                await proc.wait()
            await ctx.close()


async def blank_editor():
    # No system-wide typing. Use an isolated empty file and only close
    # the exact child we started. The native helper checks PID again.
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "SkyGlide-Blank-Fixture.txt"
        path.touch()
        import os
        child = await asyncio.create_subprocess_exec(str(Path(os.environ["SystemRoot"]) / "System32/notepad.exe"), str(path))
        try:
            check = await asyncio.create_subprocess_exec(str(Path("dist/BrowserNative.exe").resolve()), str(child.pid))
            status = await asyncio.wait_for(check.wait(), 20)
            if status == 21 and child.returncode is not None:
                print("::notice::Notepad launcher redirected to another process. Native write not exercised.")
                return
            assert status == 0, ("Notepad", status)
            assert path.stat().st_size == 0
        finally:
            if child.returncode is None:
                child.kill()
                await child.wait()


async def main():
    async with async_playwright() as pw:
        failures = []
        for channel in ["chrome", "msedge"]:
            try:
                await check(pw, channel)
            except Exception as exc:
                failures.append((channel, repr(exc)))
        try:
            await blank_editor()
        except Exception as exc:
            failures.append(("Notepad", repr(exc)))
        assert not failures, failures


if __name__ == "__main__":
    asyncio.run(main())
