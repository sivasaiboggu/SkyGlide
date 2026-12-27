"""Only run on an isolated Windows desktop. The three documents are local fixtures."""
import asyncio
import tempfile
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

            async def populate(page, name):
                file = Path(profile) / (name + ".html")
                file.write_text(f"""<title>SG-Fixture-{name}</title>
                    <div role="tablist"><button role="tab">SG-Fixture-Outlook</button></div>
                    <button onclick="document.body.dataset.checked='yes'">SG Fixture Preview</button>
                    <h2 style="margin-top:2500px">Fixture heading</h2>""", encoding="utf-8")
                await page.goto(file.as_uri())
                return page

            home = await populate(ctx.pages[0], "Home")
            spare = await populate(await ctx.new_page(), "Spare")
            mail = await populate(await ctx.new_page(), "Outlook")
            await home.bring_to_front()
            await home.wait_for_timeout(650)
            proc = await asyncio.create_subprocess_exec(str(Path("dist/BrowserNative.exe").resolve()),
                stdin=asyncio.subprocess.PIPE, stdout=asyncio.subprocess.PIPE)
            ready = await asyncio.wait_for(proc.stdout.readline(), 45)
            assert ready.strip() == b"READY", (channel, ready, await proc.wait())
            await home.wait_for_timeout(750)
            position = await home.evaluate("""() => {
                const r = document.querySelector('h2').getBoundingClientRect()
                return {top:r.top, height:innerHeight, scroll:scrollY, visible:r.top<innerHeight && r.bottom>0}
            }""")
            print(channel, "heading", position, flush=True)
            # Same title set and count after reordering. Keep the original
            # requested page alive while its index moves from three to two.
            await spare.close()
            await populate(await ctx.new_page(), "Spare")
            await home.bring_to_front()
            await home.wait_for_timeout(650)
            output, _ = await asyncio.wait_for(proc.communicate(b"Y\n"), 30)
            print(channel, output.decode(), flush=True)
            assert proc.returncode == 0, (channel, proc.returncode)
            assert await mail.evaluate("document.visibilityState === 'visible'")
            assert await home.get_attribute("body", "data-checked") == "yes"
            assert position["visible"] and position["scroll"] > 0, position
        finally:
            if proc and proc.returncode is None:
                proc.kill()
                await proc.wait()
            await ctx.close()


async def main():
    async with async_playwright() as pw:
        failures = []
        for channel in ["chrome", "msedge"]:
            try:
                await check(pw, channel)
            except Exception as exc:
                failures.append((channel, repr(exc)))
        assert not failures, failures


if __name__ == "__main__":
    asyncio.run(main())
