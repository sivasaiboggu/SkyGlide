"""Replay external DOM observations locally. No real sites, accounts or media."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

asset = Path(__file__).resolve().parents[1] / "android/src/main/assets/play.js"
board = "https://gabrielecirulli.github.io/2048/"
observations = """
<div class="score-container">292</div>
<div class="tile-container">
 <div class="tile tile-position-1-1">2</div>
 <div class="tile tile-position-2-1">2</div>
</div>
<script>window.moves=[];document.addEventListener("keydown", e=>{
 if(!e.isTrusted)moves.push(e.which)
})</script>
"""
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    page = browser.new_page()
    page.set_default_timeout(4500)
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.add_init_script(path=asset)
    def respond(route):
        url = route.request.url
        if "/results" in url:
            body = """<ytd-ad-slot-renderer><ytd-video-renderer><a href="/watch?v=11111111111">Ad</a></ytd-video-renderer></ytd-ad-slot-renderer>
            <ytd-video-renderer><a href="https://example.org/watch?v=22222222222">Other site</a></ytd-video-renderer>
            <ytd-video-renderer><a href="/watch?v=aaaaaaaaaaa&tracking=1">Example</a></ytd-video-renderer>"""
        elif "/watch?" in url:
            body = """<video></video><script>const v=document.querySelector('video')
            Object.defineProperty(v,'readyState',{value:3})
            v.play=()=>{window.played=true;return Promise.resolve()}</script>"""
        else:
            body = observations
        route.fulfill(content_type="text/html",body=body)
    page.route("**/*",respond)
    page.goto(board)
    page.wait_for_function("moves.length===1")
    assert page.evaluate("moves[0]>=37 && moves[0]<=40")
    page.evaluate("document.querySelector('.score-container').textContent='300'")
    expect(page.locator("button")).to_have_text("Score 300 · 1 move")
    page.reload()
    page.wait_for_function("moves.length===1")
    expect(page.locator("button")).to_have_text("Move unverified · Score 292 · 1 move")
    assert page.evaluate("moves.length===1")
    page.reload()
    page.keyboard.press("Escape")
    page.wait_for_timeout(600)
    assert page.evaluate("!moves.length")
    page.goto(board + "#tile128")
    page.reload()
    page.evaluate("document.querySelector('.tile').textContent='128'")
    expect(page.locator("button")).to_have_text("Score 292 · 0 moves · Tile 128")
    assert page.evaluate("moves.length===0")
    page.goto("https://example.org/2048/")
    page.wait_for_timeout(500)
    assert page.evaluate("!moves.length && !window.__skyController")
    for origin in ("https://www.youtube.com", "https://m.youtube.com"):
        page.goto(origin+"/results?search_query=rain")
        page.wait_for_url(origin+"/watch?v=aaaaaaaaaaa")
        page.wait_for_function("window.played===true")
    assert not errors, errors
    browser.close()
print("PASS score check, no blind move retry, takeover, origin isolation and video selection")
