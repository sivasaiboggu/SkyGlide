"""Exercise the shipped static site and gallery without microphone permissions."""

import os, json, re, time
from pathlib import Path
from playwright.sync_api import sync_playwright

site = Path(__file__).resolve().parents[1] / "website"
errors = []
headers = dict(line.strip().split(": ", 1) for line in (site / "_headers").read_text(encoding="utf-8").splitlines()[1:])
assert "microphone=()" in headers["Permissions-Policy"]
assert "frame-ancestors 'none'" in headers["Content-Security-Policy"]
release = "https://github.com/sivasaiboggu/SkyGlide/releases/"
readme = (site.parent / "README.md").read_text(encoding="utf-8")
tags = set(re.findall(re.escape(release) + r"download/([^/]+)/", readme))
assert len(tags) == 1, tags
html = (site / "index.html").read_text(encoding="utf-8")
assert "Only Share once sends" not in html
for example in ("Explain changes in this window", "Drag from cell 32 to cell 39", "Open Settings then scroll down then open Clock"):
    assert example in html and example in readme, example
tag = tags.pop()
downloads = {release + f"download/{tag}/{name}" for name in (
    "SkyGlide-Setup-x64-development-signed.exe", "SkyGlide-Setup-x64-unsigned.exe", "SkyGlide-rc.apk", "SHA256SUMS.txt"
)}
assert all(link in readme for link in downloads)
timeline = json.loads((site.parent / "tools/film/timeline.json").read_text(encoding="utf-8"))
with sync_playwright() as pw:
    browser = pw.chromium.launch(
        executable_path=os.getenv("CHROME"), args=["--no-sandbox"]
    )
    for width in (360, 390, 430, 768, 1024, 1440, 1920):
        page = browser.new_page(
            viewport={"width": width, "height": 900}, reduced_motion="reduce"
        )
        page.set_default_timeout(10000)
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.add_init_script("""
          Object.defineProperty(window,'speechSynthesis',{value:{
            getVoices:()=>[{lang:'en-US',localService:false},{lang:'en-GB',localService:true}],
            addEventListener(){}, speak(s){window.demoVoice=[s.voice.localService,s.text]}, cancel(){window.cancelled=true}
          }})
          window.SpeechSynthesisUtterance=class {constructor(text){this.text=text}}
        """)
        page.goto((site / "index.html").as_uri())
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth"), width
        links = page.locator('a[href*="/releases/"]').evaluate_all("a=>a.map(l=>l.href)")
        assert set(links) == downloads | {release + "tag/" + tag}, links
        # Exercise hit testing even at narrow widths without fetching installers.
        for platform, suffix in (("windows", "-development-signed.exe"), ("android", ".apk")):
            for area in (".hero-ctas", ".platforms"):
                page.locator(f'{area} a[href$="{suffix}"]').click(trial=True)
            page.locator(f'a[href="https://skyglide.pages.dev/download/{platform}"]').click(trial=True)
        page.locator(f'.hero a[href="{release}tag/{tag}"]').click(trial=True)
        page.locator("#bar-demo").click()
        assert "Snap left" in page.locator("#bar-words").inner_text()
        assert page.locator(".voice-stage").get_attribute("data-phase") == "ready"
        assert page.locator('.hero h1').inner_text().startswith("Your devices,")
        assert page.locator('.hero a[href="practice.html"]').count() == 1
        for key, expected in (("form","Hyderabad"), ("clip","Clouds at sunrise"), ("math","13"), ("memory","Maple")):
            page.locator(f"[data-sample={key}]").press("Enter")
            assert expected in page.locator("#phone-result").inner_text()
            assert page.locator("[data-sample][aria-pressed=true]").count() == 1
            assert page.evaluate("document.documentElement.scrollWidth<=innerWidth"), width
        page.locator("#speak").click()
        assert page.evaluate("demoVoice") == [True,"Your project is Maple."]
        page.locator("[data-sample=private]").click()
        assert page.evaluate("window.cancelled")
        assert page.locator("#speak").is_hidden()
        page.locator("#phone-cancel").click()
        page.evaluate("speechSynthesis.getVoices=()=>[{lang:'en-US',localService:false}]")
        page.locator("[data-sample=math]").click()
        assert page.locator("#speak").is_hidden()
        assert page.locator("html").get_attribute("data-motion") == "off"
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth"), width
        assert page.locator('a[href$=".apk"]').count() >= 2
        assert page.locator('a[href$="-development-signed.exe"]').count() == 2
        assert page.locator('a[href$="-unsigned.exe"]').count() == 2
        assert page.locator('a[href$=".exe"]').count() == 4
        assert page.evaluate(
            "Array.from(document.links).filter(l=>l.hash&&l.href.startsWith('file:')).every(l=>document.getElementById(l.hash.slice(1)))"
        )
        scene = page.locator(".task-scene")
        for choice in ("cancel", "approve"):
            page.locator("[data-task=assist]").press("Enter")
            assert scene.get_attribute("data-step") == "review"
            assert "Share" in page.locator("#task-request").text_content()
            page.locator("#task-" + choice).press("Enter")
            assert scene.get_attribute("data-step") == choice
            assert page.locator(".task-review").is_hidden()
        page.locator("[data-task=guide]").press("Enter")
        assert scene.get_attribute("data-step") == "guide"
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth"), width
        for mode, decision, expected in [
            ("find", None, "done"),
            ("arrange", None, "done"),
            ("review", "cancel", "cancelled"),
            ("review", "allow", "done"),
        ]:
            page.locator("[data-mode=" + mode + "]").click()
            page.locator("#play").click()
            if decision:
                page.locator("#" + decision).click()
            assert page.locator(".console").get_attribute("data-phase") == expected
            if mode == "arrange":
                assert page.locator(".example-calc").is_visible() and page.locator(".example-note").is_visible()
                assert page.locator(".example-calc i").evaluate(
                    "keys=>keys.getBoundingClientRect().bottom<=keys.parentElement.getBoundingClientRect().bottom+1"
                )
            if mode == "review":
                assert page.locator(".example-inbox").is_visible() == (decision == "allow")
            page.locator("#reset").click()
        for key in ["bar", "options", "review", "tools", "settings", "models", "home"]:
            button = page.locator("[data-screen=" + key + "]")
            button.focus()
            button.press("Enter")
            assert page.locator("[data-screen][aria-pressed=true]").count() == 1
            assert (
                page.locator(".capture").get_attribute("href") == f"android/{key}.png"
            )
            page.locator(".capture img").scroll_into_view_if_needed()
            page.locator(".capture img").evaluate("(img)=>img.decode()")
            assert page.locator(".capture img").evaluate(
                "(img)=>img.naturalWidth===320 && !img.getAnimations().length"
            )
        for key in ("account", "access", "sharing", "shortcut", "stop", "ready", "bar", "listening", "settings", "queue", "file-review", "welcome"):
            page.locator("[data-panel=" + key + "]").press("Enter")
            assert page.locator("[data-panel][aria-pressed=true]").count() == 1
            assert page.locator(".panel-shot").get_attribute("href") == f"windows/{key}.png"
            shot = page.locator(".panel-shot img")
            shot.scroll_into_view_if_needed()
            shot.evaluate("(img)=>img.decode()")
            assert shot.evaluate("(img)=>img.naturalWidth>=(img.src.endsWith('/listening.png') ? 320 : 351) && !img.getAnimations().length")
        if width == 390:
            page.locator("#panel-play").click()
            page.wait_for_selector('[data-panel="account"][aria-pressed=true]')
            page.locator("#screen-play").click()
            assert page.locator("#panel-play").get_attribute("aria-pressed") == "false"
            page.locator("[data-screen=review]").click()
            assert page.locator("#screen-play").get_attribute("aria-pressed") == "false"
        links = page.locator('a[href*="/releases/"]').evaluate_all("a=>a.map(l=>l.href)")
        assert set(links) == downloads | {release + "tag/" + tag}, links
        assert page.locator("video").get_attribute("preload") == "none"
        assert page.locator(".chapters button").count() == 8
        starts = [round(scene["start"] / 24, 3) for scene in timeline]
        for chapter in page.locator(".chapters button").all():
            assert float(chapter.get_attribute("data-time")) in starts
        for key, action in [("private", "cancel"), ("private", "confirm")]:
            page.locator("[data-sample=" + key + "]").click()
            page.locator("#phone-" + action).click()
            assert page.locator(".phone-controls").get_attribute("hidden") is not None
            assert ("Cancelled" if action == "cancel" else "Search approved") in page.locator(
                "#phone-result"
            ).inner_text()
        for key, expected in [("timer", "Clock"), ("draft", "Wi-Fi settings"), ("search", "rain sounds"), ("math", "= 13")]:
            page.locator("[data-sample=" + key + "]").press("Enter")
            assert expected in page.locator("#phone-result").inner_text()
            assert page.locator(".phone-controls").get_attribute("hidden") is not None
        page.locator("[data-sample=math]").click()
        assert "Example" in page.locator(".phone-demo small").inner_text()
        page.fill("#help-query", "billing Gemini")
        assert page.locator(".questions details:visible").count() >= 1
        assert not page.locator("#restricted").is_visible()
        page.fill("#help-query", "xyz-no-matches")
        assert "No matches" in page.inner_text("#help-result")
        page.fill("#help-query", "")
        page.locator("#restricted summary").press("Enter")
        assert page.locator("#restricted p").is_visible()
        page.locator("#restricted summary").press("Enter")
        page.locator(".transcript summary").click()
        assert page.locator(".transcript p").count() == len(timeline)
        page.locator(".transcript summary").click()
        if os.getenv("CAPTURE") and width in (390, 1440):
            for selector in [".hero", "#screens", "#windows", "#film"]:
                page.locator(selector).screenshot(
                    path="/tmp/" + selector[1:] + str(width) + ".png"
                )
        if not os.getenv("LAYOUT_ONLY"):
            page.locator("video").evaluate("(v)=>{v.muted=true}")
            page.locator(".chapters button").first.click()
            page.wait_for_function("Number.isFinite(document.querySelector('video').duration)")
            assert abs(page.locator("video").evaluate("v=>v.duration") - timeline[-1]["end"]/24) < 0.1
            for button in page.locator(".chapters button").all():
                button.click()
                page.wait_for_function(
                    '(s)=>Math.abs(document.querySelector("video").currentTime-s)<2',
                    arg=float(button.get_attribute("data-time")),
                )
                page.wait_for_function('!document.querySelector("video").paused')
                page.locator("video").evaluate("(v)=>v.pause()")
        page.emulate_media(reduced_motion="no-preference")
        page.wait_for_function('document.documentElement.dataset.motion==="on"')
        page.locator("#bar-demo").click()
        assert page.locator(".voice-stage").get_attribute("data-phase") == "playing"
        assert page.locator("#bar-demo rect").is_visible() and page.locator("#bar-demo path").is_hidden()
        page.locator("#bar-demo").click()
        assert page.locator("#bar-words").inner_text() == "Listening stopped"
        page.evaluate("document.querySelector('[data-mode=find]').click()")
        page.evaluate("document.getElementById('play').click()")
        page.evaluate("document.getElementById('reset').click()")
        assert page.locator(".console").get_attribute("data-phase") == "ready"
        page.evaluate(
            """() => {for(let i=0;i<17;i++)document.querySelectorAll('[data-screen]')[i%4].click()}"""
        )
        assert page.locator(".capture img").evaluate(
            "(img)=>img.getAnimations().length<=1"
        )
        page.evaluate("document.querySelector('#motion-toggle').click()")
        assert page.locator(".capture img").evaluate(
            "(img)=>!img.getAnimations().length"
        )
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
        print("PASS", width, flush=True)
        page.close()
    if not os.getenv("LAYOUT_ONLY"):
        # Serve whole files even when the browser asks for just one byte range.
        page = browser.new_page(viewport={"width": 390, "height": 844}, has_touch=True)
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.route(
            "https://tour.test/**",
            lambda route: route.fulfill(
                status=200, headers=headers, path=site / route.request.url.split("tour.test/", 1)[1]
            ),
        )
        page.add_init_script("""document.addEventListener("securitypolicyviolation",
            e => console.error("Blocked by site policy: " + e.violatedDirective))""")
        page.on("console", lambda msg: errors.append(msg.text) if msg.text.startswith("Blocked by site policy:") else None)
        requested = []
        page.on("request", lambda r: requested.append(r.url))
        page.goto("https://tour.test/index.html")
        assert page.evaluate("""() => ['camera','microphone','geolocation','display-capture']
            .every(name => !document.featurePolicy.allowsFeature(name))""")
        assert not any(url.endswith(".mp4") for url in requested)
        page.locator("video").evaluate("v => {v.muted = true}")
        page.locator(".chapters button").last.tap()
        # Playwright's wait_for_function uses eval, which the site intentionally blocks.
        def expect_playing(start, end):
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                playing, position = page.locator("video").evaluate("v => [!v.paused, v.currentTime]")
                if playing and start < position < end:
                    return
                page.wait_for_timeout(50)
            raise AssertionError((start, end, playing, position, errors))

        expect_playing(126, 146)
        page.locator(".chapters button").nth(1).tap()
        expect_playing(9, 12)
        print("PASS chapter jumps without range responses", flush=True)
    browser.close()
assert not errors, errors
