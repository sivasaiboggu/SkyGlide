"""Run the shipped panel against real, disposable Chromium pages.

The adapter below stands in for Windows UI Automation. All navigation is
intercepted locally. No Windows app, network, account, or mic is needed.
"""
import asyncio
import os
from pathlib import Path
import subprocess
import sys
from urllib.parse import parse_qs, urlparse
from playwright.async_api import async_playwright, expect

root = Path(__file__).resolve().parents[1]


async def run():
    async with async_playwright() as pw:
        browser = await pw.chromium.launch(executable_path=os.getenv("CHROME"))
        session = await browser.new_context()
        panel = await session.new_page()
        tabs = []
        current = 0
        ticket = 0
        approved = False

        async def fixture(route):
            url = urlparse(route.request.url)
            assert url.hostname == "github.com" and url.path == "/search"
            assert parse_qs(url.query) == {"q": ["SkyGlide"]}
            await route.fulfill(content_type="text/html", body="""
             <title>GitHub results</title><button onclick="document.querySelector('article').hidden=false">Issues</button>
             <article hidden style="padding-top:200vh"><h2>Releases</h2>
             <button onclick="document.title='Sent'">Send</button>
             <button onclick="setTimeout(()=>document.querySelector('#next').hidden=false,280)">Filters</button>
             <button id="next" hidden onclick="document.body.dataset.wrong='yes'">Next</button>
             <a href="#preview" onclick="document.body.dataset.next='yes';return false">Next</a></article>""")

        async def new_tab(title):
            nonlocal current
            page = await session.new_page()
            await page.route("**/*", fixture)
            await page.set_content("<title>" + title + "</title>")
            tabs.append(page)
            current = len(tabs) - 1

        await new_tab("Documentation")
        await new_tab("Outlook Inbox")
        current = 0

        async def adapter(args):
            nonlocal current, ticket
            op, *a = args
            page = tabs[current]
            if op == "personal":
                return '{"glide":{"ready":true,"localMode":true}}'
            if op == "onboarding":
                return False
            if op == "look":
                assert a[0] != "image"
                ticket += 1
                rows = await page.locator("button:visible,a:visible").evaluate_all(
                    "items=>items.map(e=>[e.textContent,e.localName==='a'?'link':'button'])")
                if len(a)<2 or a[1]!='planner':
                    rows.insert(0, ['Filters', 'button'])  # same name in browser chrome
                return dict(id=ticket, windowId="77", pid=8, title=await page.title(), browser=True,
                            labels=[[n, 300, 100 + i * 30, role] for i, (n, role) in enumerate(rows)])
            if op == "browserTabs":
                assert int(a[0]) == ticket
                return dict(current=current+1, titles=[await t.title() for t in tabs])
            if op == "browserResults":
                return "77:8" if page.url == "https://github.com/search?q=SkyGlide" else False
            if op == "act":
                assert int(a[0]) == ticket
                kind, value, x = a[1:4]
                if kind == "key" and value == "new tab":
                    await new_tab("New Tab")
                elif kind == "browse":
                    assert x == "github" and value == "SkyGlide"
                    await page.goto("https://github.com/search?q=SkyGlide")
                elif kind == "click":
                    assert value in {"Issues", "Filters", "Next"}
                    if value == "Next":
                        assert await page.locator("#next").is_visible()
                        assert a[4] == "220" and a[8] == "link", a
                    await page.get_by_role("link" if value == "Next" else "button", name=value, exact=True).click()
                elif kind == "pageFind":
                    await page.get_by_text(value, exact=True).scroll_into_view_if_needed()
                elif kind == "browserTab":
                    selected = int(x)-1
                    assert await tabs[selected].title() == value
                    if selected == 1:
                        assert approved
                    current = selected
                    await tabs[current].bring_to_front()
                else:
                    raise AssertionError(kind)
            assert op != "account"
            return True

        await panel.expose_function("dispatchHost", adapter)
        await panel.add_init_script("window.hostBridge = raw => dispatchHost(raw.split('|').slice(1).map(decodeURIComponent))")
        await panel.goto((root/"dist/Windows/panel.html").as_uri())
        panel.set_default_timeout(5000)
        await panel.click("#mic")
        await panel.evaluate("signal('micReady','')")
        async def say(words):
            await panel.evaluate("async q => await signal('heard', q)", words)
        await say("New tab then search GitHub for SkyGlide then click Issues then find Releases on this page")
        assert current == 2 and await tabs[2].evaluate("scrollY > 0"), await panel.inner_text("#message")
        await say("Switch to tab three then click Filters then wait for the button Next to appear then choose the link Next")
        assert await tabs[2].get_attribute('body', 'data-next') == 'yes', await panel.inner_text("#message")
        assert not await tabs[2].get_attribute('body', 'data-wrong')
        await tabs[2].evaluate("delete document.body.dataset.next")
        await say("Wait for the link Next to appear then click it")
        assert await tabs[2].get_attribute("body", "data-next") == "yes", await panel.inner_text("#message")
        assert not await tabs[2].get_attribute("body", "data-wrong")
        await tabs[2].evaluate("delete document.body.dataset.next")
        await say("Wait for the link Continue or Next then click it")
        assert await tabs[2].get_attribute("body", "data-next") == "yes", await panel.inner_text("#message")
        await tabs[2].evaluate("delete document.body.dataset.next")
        await say("Wait until the link Next is visible then click it")
        assert await tabs[2].get_attribute("body", "data-next") == "yes", await panel.inner_text("#message")
        await tabs[2].evaluate("""() => {
            delete document.body.dataset.next
            const link=document.createElement('a')
            link.href='#';link.textContent='Continue';document.body.appendChild(link)
        }""")
        await say("Wait for the link Continue or Next then click it")
        assert 'Several controls' in await panel.inner_text("#message")
        assert not await tabs[2].get_attribute('body', 'data-next')
        await say("Switch to the Documentation tab")
        assert current == 0
        await say("Switch to tab three then click Send")
        assert current == 2 and await panel.is_visible("#approve")
        await panel.click("#cancel")
        assert await tabs[2].title() == "GitHub results"
        await say("Switch to tab two")
        await panel.wait_for_selector("#approve:visible")
        assert current == 2
        approved = True
        await panel.click("#approve")
        await expect(panel.locator("#label")).to_have_text("SkyGlide")
        assert current == 1
        print("PASS Chromium tabs, local results, real DOM click and scroll, Send cancellation and private tab review")
        await browser.close()


if __name__ == "__main__":
    subprocess.run([sys.executable, "windows/build.py", "--ui"], cwd=root, check=True)
    asyncio.run(run())
