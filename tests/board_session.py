"""Exercise our controller against a separately checked-out copy of the public site.
Usage: CHROME=... python tests/board_session.py /path/to/2048
"""
import os, sys
from pathlib import Path
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright

base = "https://gabrielecirulli.github.io/2048/"
root = Path(sys.argv[1]).resolve()
assert (root/"index.html").is_file()
asset = Path(__file__).resolve().parents[1] / "android/src/main/assets/play.js"

def local(route):
    # No requests leave this browser context, including trackers and ads.
    if route.request.url.startswith(base):
        path = urlsplit(route.request.url).path[len("/2048/"):] or "index.html"
        file = (root / path).resolve()
        if file.is_relative_to(root) and file.is_file():
            return route.fulfill(path=file)
    route.abort()

with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    for width in [1280,390]:
        page = browser.new_page(viewport={"width":width,"height":840},has_touch=width==390)
        page.route("**/*",local)
        page.add_init_script(path=asset)
        page.goto(base)
        page.wait_for_function("document.querySelector('.score-container')?.firstChild?.textContent >= 300",timeout=94000)
        score = page.locator(".score-container").evaluate("el=>el.firstChild.textContent")
        page.wait_for_timeout(920)
        assert page.locator(".score-container").evaluate("el=>el.firstChild.textContent") == score
        print("PASS",width,score,page.locator('button').all_text_contents(),flush=True)
        page.close()
    browser.close()
