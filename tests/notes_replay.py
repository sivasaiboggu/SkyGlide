"""Replay local Notes commands in the actual packaged controller with a disposable DOM editor.

No native application, microphone, speech model or account. Simulate the native
blank-document ticket and verify editor state separately from the panel reply.
"""
import os
from pathlib import Path
import subprocess
import sys
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, 'windows/build.py', '--ui'], cwd=root, check=True)
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv('CHROME'))
    page = browser.new_page()
    page.set_default_timeout(4500)
    page.route('https://**/*',lambda route: route.abort())
    page.add_init_script("""window.opens=[]; window.writes=0; window.external=0
    window.hostBridge=async raw=>{
      const [,op,arg,kind,value]=raw.split('|').map(decodeURIComponent)
      if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true}})
      if(op==='onboarding')return false
      if(['gemini','account','chat'].includes(op)){external++;throw Error('Unexpected provider')}
      if(op==='look')return {id:1,windowId:'7',pid:8,title:'Untitled',labels:[]}
      if(op==='act'){opens.push([kind,value]);return true}
      if(op==='launched')return '7:8'
      if(op==='emptyNote'){
        if(editor.value || opens.length!==1 || opens[0][1]!=='notepad')return 0
        window.draft=kind;return 12
      }
      if(op==='writeEmptyNote'){
        writes++
        if(arg!=='12'||editor.value||!window.draft)return false
        editor.value=window.draft;window.draft=null;return true
      }
      return true
    }""")
    for mode in ('text','final'):
        for trial in range(5):
            page.goto((root/'dist/Windows/panel.html').as_uri()+f'?{mode}={trial}')
            page.wait_for_selector('#mic')
            page.evaluate("window.editor=document.body.appendChild(document.createElement('textarea'));editor.hidden=true")
            command='Open the notes app and type hello'
            if mode=='text':
                page.fill('#command',command)
                page.press('#command','Enter')
            else:
                page.click('#mic')
                page.evaluate("signal('micReady','')")
                page.evaluate("q=>signal('heard',q)",command)
            for _ in range(100):
                if page.evaluate("writes"): break
                page.wait_for_timeout(40)
            page.wait_for_timeout(200)
            result=page.evaluate("[editor.value,writes,opens,external]")
            assert result==['hello',1,[['open','notepad']],0],result
        print('PASS',mode,'5/5 packaged panel to blank editor, exact hello once')
    browser.close()
