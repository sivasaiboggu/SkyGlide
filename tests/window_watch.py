"""Long opt-in local watch regression. No real capture, mic or account."""
import os
from pathlib import Path
import subprocess
import sys
import time

from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, "windows/build.py", "--ui"], cwd=root, check=True)
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    page = browser.new_page()
    page.add_init_script("""window.calls=[];window.index=0;window.windowId='8'
    window.hostBridge=async raw=>{
      const [,op,arg,opts,key]=raw.split('|').map(decodeURIComponent)
      calls.push([op,arg,opts,key])
      if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true}})
      if(op==='onboarding')return false
      if(op==='look'){
        if(arg==='image')++index
        if(window.protected&&arg==='labels')return {id:index,pid:123,windowId:window.windowId,title:'Train timetable',labels:[['Password',12,12]]}
        return {id:index,pid:123,windowId:window.windowId,title:'Train timetable',
                labels:[['Departure '+(index%9),45,67]],image:arg==='image'?btoa('Frame'+index):''}
      }
      return true
    }""")
    page.goto((root / "dist/Windows/panel.html").as_uri())
    page.wait_for_selector("#command")
    page.evaluate("document.querySelector('#images').checked=true")

    def submit():
        page.fill("#command", "Watch this window until I stop")
        page.press("#command", "Enter")
        page.wait_for_function("document.querySelector('#label').textContent==='Local changes'")

    submit()
    begin = time.monotonic()
    page.wait_for_timeout(62500)
    count = page.evaluate("window.index")
    assert count >= 90 and page.is_visible("#preview")
    assert page.evaluate("""() => {
      const labels=calls.filter(c=>c[0]==='look'&&c[1]==='labels')
      return labels.length>=90&&labels.every(c=>c[2]==='watchLabel'&&c[3]==='8:123')
    }""")
    print("PASS simulated local watch", count, "frames in", round(time.monotonic()-begin, 2), "s")
    page.click("#cancel")
    stopped = page.evaluate("window.index")
    page.wait_for_timeout(1200)
    assert not page.get_attribute("#preview", "src") and stopped == page.evaluate("window.index")
    submit()
    page.evaluate("window.windowId='9'")
    page.wait_for_selector("#preview", state="hidden")
    assert not page.get_attribute("#preview", "src")
    assert page.evaluate("!calls.some(c=>['account','ask','chat','mark','act','arm'].includes(c[0]))")
    page.evaluate("window.windowId='8';window.protected=false")
    submit()
    page.evaluate("window.protected=true")
    page.wait_for_selector("#preview",state="hidden",timeout=4000)
    assert not page.get_attribute("#preview","src")
    assert page.evaluate("!calls.some(c=>['account','ask','chat','mark','act','arm'].includes(c[0]))")
    print("PASS password control stops local watch")
    print("PASS Stop, focus change and no cloud or action calls")
    browser.close()
