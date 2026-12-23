"""Optional smoke test with LiquidLilly's real browser and server transport.

Use a trusted checkout on PYTHONPATH. No model, hardware mic or external URL.
"""
import asyncio
import os
from pathlib import Path

from aiohttp import web
from liquidlilly.server import app
import numpy as np
from playwright.async_api import async_playwright, expect

ROOT = Path(__file__).resolve().parents[1]
URL = "http://127.0.0.1:8765/"


class Stub:
    cut = False
    elapsed_ms = 1
    caption = (1, "SkyGlide audio check", True)
    frames = 0
    reset_done = False

    def step(self, pair, *, output_ready, playhead):
        assert pair.shape == (2, 3840)
        self.frames += 1
        # Respond with silence rather than replaying the browser input.
        chunk = np.zeros(7680, dtype=np.float32) if output_ready else None
        return True, chunk

    def reset(self):
        self.reset_done = True


async def test():
    for source in ("windows/host.cpp", "android/src/main/java/dev/glidecue/PhoneActions.kt"):
        assert (ROOT / source).read_text().count(URL) == 1
    model = Stub()
    server = web.AppRunner(app(model, 8765))
    await server.setup()
    try:
        await web.TCPSite(server, "127.0.0.1", 8765).start()
        async with async_playwright() as pw:
            browser = await pw.chromium.launch(executable_path=os.getenv("CHROME"),
                args=["--use-fake-device-for-media-stream", "--autoplay-policy=no-user-gesture-required"])
            page = await browser.new_page()
            # Replace only the microphone source. The upstream AudioWorklet,
            # playback, WebSocket, mute control and caption path run unchanged.
            await page.add_init_script("""navigator.mediaDevices.getUserMedia = async () => {
                const audio = new AudioContext({sampleRate:48000})
                const source = audio.createOscillator()
                const gain = audio.createGain()
                gain.gain.value = 0.02
                const out = audio.createMediaStreamDestination()
                source.connect(gain).connect(out)
                source.start()
                await audio.resume()
                window.sourceTrack = out.stream.getAudioTracks()[0]
                return out.stream
            }""")
            await page.route("**/*", lambda route: route.continue_() if route.request.url.startswith(URL) else route.abort())
            await page.goto(URL)
            button = page.locator("#toggle")
            await expect(button).to_have_text("Start call")
            assert not model.frames
            await button.click()
            await expect(button).to_have_text("End call", timeout=15000)
            await expect(page.locator("#lines")).to_contain_text("SkyGlide audio check", timeout=15000)
            await page.locator("#mute").click()
            await expect(page.locator("#mute")).to_have_attribute("aria-pressed", "true")
            assert await page.evaluate("sourceTrack.enabled === false")
            await button.click()
            await expect(button).to_have_text("Start call", timeout=10000)
            assert await page.evaluate("sourceTrack.readyState === 'ended'")
            await browser.close()
        assert model.frames and model.reset_done
        print("PASS LiquidLilly browser, duplex packets, caption, mute, end and server reset")
    finally:
        await server.cleanup()


if __name__ == "__main__":
    asyncio.run(test())
