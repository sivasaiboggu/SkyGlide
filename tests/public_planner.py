"""A live planner test with an offline disposable browser as the actuator.

Run deliberately with a non-billed project. No replay, fallback fixtures, real
desktop capture, form submission, external websites or credential in the page.
"""
import base64
import json
import os
from pathlib import Path
import secrets
import string
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from desktop_agent import gemini_preview as planner


def check(condition, reason):
    if not condition:
        raise RuntimeError(reason)


def authorize(turn, proposal, labels):
    # Only the reviewed panel policy sees the proposal. The agent cannot
    # invoke a shell, navigate the network or generate page Javascript.
    source = """
    const guide=require('./ui/gemini-preview'),rules=require('./core/routing')
    const {turn,proposal,labels}=JSON.parse(require('fs').readFileSync(0,'utf8'))
    const step=guide.taskPlan(turn,proposal,labels,rules)
    const label=step.field||labels.find(row=>step.point&&row[1]===step.point[0]&&row[2]===step.point[1])?.[0]||''
    const decision=guide.assess(step,{label,review:false},'Practice',rules)
    if(decision.review||decision.risks.length)process.exit(3)
    turn.completed.push(step.signature)
    process.stdout.write(JSON.stringify({turn,kind:step.kind,label,value:step.value}))
    """
    payload = json.dumps(dict(turn=turn, proposal=proposal, labels=labels))
    process = subprocess.run(["node", "-e", source], input=payload, text=True,
                             capture_output=True, cwd=ROOT, timeout=6)
    check(process.returncode == 0, "Local policy refused input or requires review")
    return json.loads(process.stdout)


def native(nonce, action):
    result = subprocess.run([str(ROOT/"dist"/"BrowserNative.exe"), "--live-public", nonce,
                             action["kind"], action["label"], action["value"]],
                            capture_output=True, timeout=12)
    if result.returncode:
        print("Native refusal",result.returncode,flush=True)
        raise RuntimeError("Native action refused")


def trial(page, key, meter):
    nonce = secrets.token_hex(8)
    group = "Section " + "".join(secrets.choice(string.ascii_uppercase) for _ in range(5))
    value = secrets.choice(["Blue Horizon", "Quiet Lake", "Golden Valley"])
    choices = ["Documentation", "Library", "Details"]
    target = secrets.choice(choices)
    secrets.SystemRandom().shuffle(choices)
    buttons = "".join(f'<button type="button">{name}</button>' for name in choices)
    page.set_content(f"""<title>SG-Practice-{nonce}</title><style>body{{padding:40px;font:24px Arial}}
       button,input{{font:24px Arial;padding:12px;margin:12px}}</style>
       <h1>Public practice</h1><nav>{buttons}</nav>
       <section hidden><h2></h2><label>{group}<input id="draft"></label>
       <label>Other field<input id="other"></label></section>
       <script>
       for (const button of document.querySelectorAll('button')) button.onclick=()=>{{
         document.querySelector('h2').textContent=button.textContent
         document.querySelector('section').hidden=false
       }}
       </script>""")
    page.bring_to_front()
    goal = f'Click {target} then fill "{group}" with "{value}"'
    turn = dict(command=goal, task=True, execute=True)
    history = []
    started = time.monotonic()
    while time.monotonic()-started < 90:
        # Only the isolated page, never the desktop or other tabs.
        image = page.screenshot(type="jpeg", quality=80)
        labels = page.locator('button').evaluate_all("""buttons=>buttons.map(b=>{
             const r=b.getBoundingClientRect()
             return [b.innerText,Math.round((r.x+r.width/2)*1000/innerWidth),
              Math.round((r.y+r.height/2)*1000/innerHeight)]})""")
        request = dict(mode="flash", key=key, approved18=True, command=goal,
                       image=base64.b64encode(image).decode("ascii"),history=history[-5:])
        response = planner.run(request, meter, iter(()))
        check(response["proposal"]["status"]=="continue","Provider stopped without verified result")
        action = authorize(turn, response["proposal"], labels)
        turn = action["turn"]
        kind = action["kind"]
        if kind == "click":
            check(action["label"]==target and not history,"Unexpected click")
            native(nonce,action)
            page.get_by_role("heading",name=target,exact=True).wait_for()
            check(page.locator("h2").inner_text()==target,"Wrong tab")
            history.append(["click","",1,"sent"])
            print("LIVE verified navigation", flush=True)
        elif kind == "type":
            check(len(history)==1 and action["label"]==group and action["value"]==value,"Unexpected draft")
            box = page.get_by_role("textbox",name=group,exact=True)
            check(box.count()==1 and box.input_value()=="","Field unavailable")
            native(nonce,action)
            check(page.locator("#draft").input_value()==value and not page.locator("#other").input_value()
                  and page.locator("h2").inner_text()==target,"Readback failed")
            print("LIVE verified draft and untouched neighbor", flush=True)
            return
        else:
            raise RuntimeError("Action outside isolated test scope")
    raise RuntimeError("Trial timed out")


def main():
    key = os.environ.pop("GEMINI_API_KEY", "")
    check(key, "Missing repository secret")
    from playwright.sync_api import sync_playwright
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="chrome",headless=False,
                                     args=["--force-renderer-accessibility","--no-first-run"])
        try:
            page = browser.new_page(viewport={"width":1000,"height":600},offline=True)
            page.set_default_timeout(3000)
            meter = planner.Meter(":memory:")
            for number in range(1,4):
                trial(page,key,meter)
                print("LIVE Windows native trial",number,"passed",flush=True)
        finally:
            browser.close()


if __name__ == "__main__":
    try:
        main()
    except planner.PreviewError as exc:
        # Never print response bodies or credential-bearing exceptions.
        reason = str(exc)
        stage = next((s for s in ("Usage limit","Invalid Gemini proposal","Google rejected","Google denied",
                                   "Private content","Invalid Gemini reply") if reason.startswith(s)), "Provider unavailable")
        sys.exit("LIVE failed · "+stage)
    except Exception as exc:
        sys.exit("LIVE failed · "+type(exc).__name__)
