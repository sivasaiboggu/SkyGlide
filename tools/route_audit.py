"""Trace synthetic requests in the packaged Windows panel. No device, key or external action."""
import os
from pathlib import Path
import subprocess
import sys

from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, "windows/build.py", "--ui"], cwd=root, check=True)
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    page = browser.new_page()
    page.route("https://**/*", lambda route: route.abort())
    page.route("http://**/*", lambda route: route.abort())
    page.add_init_script("""window.events=[]
    window.hostBridge=async raw=>{
        const [,op,arg,kind,value,,profile]=raw.split('|').map(decodeURIComponent)
        if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true,profile:'local:te'}})
        if(op==='onboarding')return false
        if(op==='mic'&&arg==='on')events.push(['mic',kind,profile])
        if(op==='act')events.push(['act',kind,value])
        if(op==='account'||op==='gemini')throw Error('unexpected provider request')
        if(op==='launched')return false
        return true
    }""")
    page.set_default_timeout(4500)
    for query in ['open the notes app and type hello','open notepad then type hello','']:
        page.goto((root/'dist/Windows/panel.html').as_uri()+'?case='+str(len(query)))
        page.wait_for_selector('#mic')
        if query:
            page.fill('#command',query)
            page.press('#command','Enter')
        else:
            page.evaluate("signal('holdVoice','')")
        page.wait_for_function('events.length>0')
        expected=['act','open','notepad'] if query else ['mic','hold','local:te']
        assert page.evaluate('events[0]')==expected, page.evaluate('events[0]')
        print(query or 'Ctrl+F8 with local:te',page.evaluate('events[0]'))
        page.evaluate("signal('stop','')")
        page.wait_for_timeout(220)
        assert page.evaluate("events.filter(e=>e[0]==='act').length<=1")
    page.reload()
    page.click('#gear')
    page.click('#test')
    page.evaluate('''()=>{
        signal('check:micReady','shared')
        signal('check:inputFormat','48000 Hz · 2 ch')
        signal('check:level',15)
        signal('check:soundStart','')
        signal('check:partial','open')
        signal('check:heard','Open Calculator')
    }''')
    status=page.inner_text('#doctor')
    assert all(x in status for x in ['Matched','First signal','Partial','48000 Hz','execution disabled']),status
    assert not page.evaluate('events.some(e=>e[0]==="act")')
    page.click('#test')
    page.evaluate("signal('check:timeout','')")
    assert 'No speech' in page.inner_text('#doctor')
    assert 'Matched' not in page.inner_text('#doctor')
    print('PASS Doctor capture, format, signal, partial, final, routing, timeout and no execution')
    page.reload()
    page.evaluate("signal('holdVoice','')")
    page.wait_for_function("events.some(e=>e[0]==='mic')")
    page.evaluate("signal('releaseVoice','');signal('soundStart','')")
    page.wait_for_timeout(320)
    assert page.evaluate("document.querySelector('#bar').classList.contains('listening')")
    page.evaluate("signal('stop','');signal('heard','open calculator')")
    assert not page.evaluate('events.some(e=>e[0]==="act")')
    print('PASS delayed onset after key-up and stale final after Stop')
    browser.close()
