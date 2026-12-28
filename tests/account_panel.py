"""Exercise the shipping Windows panel without a desktop assistant or credentials."""
from pathlib import Path
import os
from playwright.sync_api import expect, sync_playwright


def check_local_upgrade(browser):
    panel = Path(__file__).resolve().parents[1] / "dist/Windows/panel.html"
    for width, returning in [(360, False), (410, True)]:
        page = browser.new_page(viewport={"width": width, "height": 680}, reduced_motion="reduce")
        errors = []
        page.on("pageerror", lambda exc: errors.append(str(exc)))
        page.set_default_timeout(6000)
        page.add_init_script("""window.sent=[]; window.hostBridge=async value=>{
          const [,op,arg]=value.split('|').map(decodeURIComponent)
          sent.push([op,arg])
          if(op==='personal')return location.search ? JSON.stringify({glide:{
            ready:true,model:'obsolete',localMode:false,images:true,share:true,theme:'night',
            device:'1:USB mic',continuous:false}}) : ''
          if(op==='config')return {provider:'local',model:'text-only'}
          if(op==='onboarding')return false
          if(op==='recordingInputs')return [[1,'USB mic']]
          if(['recordingOutputs','speechProfiles'].includes(op))return []
          if(op==='maintenance')return {}
          if(op==='savePersonal')window.saved=JSON.parse(arg)
          if(op==='look')return {id:1,windowId:'7',pid:12,title:'Fixture',labels:[]}
          return true
        }""")
        page.goto(panel.as_uri() + ("?upgrading" if returning else ""))
        if not returning:
            page.click("#next")
            expect(page.locator("#next")).to_be_enabled()
            page.click("#local")
            for _ in range(5):
                page.click("#next")
        expect(page.locator("#bar")).to_be_visible()
        assert not page.locator("#login,#logout,#picker,#planQuestion").count()
        page.click("#gear")
        # Local OCR is usable independently. Old sharing preferences never carry over.
        expect(page.locator("#share")).to_be_disabled()
        expect(page.locator("#images")).to_be_enabled()
        for control in ("share", "images"):
            expect(page.locator("#" + control)).not_to_be_checked()
        expect(page.locator("#useProvider")).not_to_be_checked()
        if returning:
            expect(page.locator("#continuous")).not_to_be_checked()
        page.click("#done")
        expect(page.locator("#command")).to_be_visible()
        assert page.evaluate("saved.glide.ready && !('model' in saved.glide) && !('share' in saved.glide) && !('images' in saved.glide)")
        page.fill("#command", "Share window")
        page.press("#command", "Enter")
        expect(page.locator("#message")).to_contain_text("unavailable")
        assert page.evaluate("""!sent.some(([op,arg])=>['account','planUsage','chat','preferences','desktopFrames','act'].includes(op)
                                  || (op==='look'&&arg==='image'))""")
        assert not errors, errors
        page.close()
    print("PASS local onboarding and upgrade without login, inherited sharing or provider calls")


if __name__ == "__main__":
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
        check_local_upgrade(browser)
        browser.close()
