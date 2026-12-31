"""Exercise the shipped request gate with a local, deterministic streaming transport."""
import os
import subprocess
import sys
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

root=Path(__file__).resolve().parents[1]
subprocess.run([sys.executable,'windows/build.py','--ui'],cwd=root,check=True)
with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.getenv("CHROME"))
    p=b.new_page()
    p.set_default_timeout(5000)
    p.add_init_script(r"""
      window.requests=[]
      window.saved={glide:{ready:true,localMode:true}}
      window.hostBridge=async raw=>{
       const [,op,id,key,payload]=raw.split('|').map(decodeURIComponent)
       if(op==='personal')return JSON.stringify(saved)
       if(op==='savePersonal'){window.saved=JSON.parse(id);return true}
       if(op==='config')return {provider:'cloud',model:'fixture',hasKey:true}
       if(op==='onboarding')return false
       if(op==='workspace'){
        const a=JSON.parse(id)
        return a.stamp?{verified:true,file:a.name}:{file:a.name,stamp:'a'.repeat(64)}
       }
       if(op==='savedNote'){window.shown=[id,key,payload];return true}
       if(op==='look')return {id:1,windowId:'7',pid:8,labels:[],title:'Example'}
       if(op==='act'){(window.acted??=[]).push(payload);return true}
       if(op==='launched')return '7:8'
       if(op==='chat'){
        requests.push([JSON.parse(payload),saved.textLedger.reserved,saved.textMonth.reserved])
        return 'data: '+JSON.stringify({choices:[{delta:{content:'{"answer":"Paris"}'}}]})+'\n'+
         'data: '+JSON.stringify({choices:[],usage:{prompt_tokens:100,completion_tokens:20}})+'\ndata: [DONE]\n'
       }
       return true
      }
    """)
    p.goto((root/'dist/Windows/panel.html').as_uri())
    def ask():
        p.fill('#command','What is the capital of France?')
        p.press('#command','Enter')
    p.click('#gear')
    p.check('#useProvider')
    p.click('#done')
    ask()
    expect(p.locator('#message')).to_contain_text('prices')
    assert not p.evaluate('requests.length')
    p.click('#gear')
    p.locator('#apiPrices summary').click()
    for name,value in [('inputRate','1'),('outputRate','2'),('dailyLimit','0.00001')]:
        p.fill('#'+name,value)
    p.click('#done')
    ask()
    expect(p.locator('#message')).to_contain_text('Daily text budget reached')
    assert not p.evaluate('requests.length')
    p.click('#gear')
    p.fill('#dailyLimit','1')
    p.click('#done')
    ask()
    expect(p.locator('#message')).to_contain_text('Monthly text budget reached')
    assert not p.evaluate('requests.length')
    p.click('#gear')
    p.fill('#monthLimit','1')
    p.click('#done')
    ask()
    expect(p.locator('#message')).to_contain_text('Paris')
    expect(p.locator('#costNow')).to_contain_text('$0.000140')
    assert p.evaluate("requests.length===1 && requests[0][0].max_completion_tokens===800 && requests[0][1]>140 && saved.textLedger.spent===140 && saved.textLedger.reserved===0 && requests[0][2]===requests[0][1] && saved.textMonth.spent===140 && saved.textMonth.reserved===0")
    print("PASS no paid dispatch until rates and sufficient budget, reservation saved before dispatch, usage settled")
    def submit(text):
        p.fill('#command',text)
        p.press('#command','Enter')
    p.click('#gear')
    p.check('#budgetLock')
    p.click('#done')
    submit('Gemini task click Search')
    expect(p.locator('#message')).to_contain_text('Unmetered AI is blocked')
    assert p.evaluate('saved.glide.budgetLock && requests.length===1')
    submit('Queue open Calculator')
    submit('Queue snap left')
    expect(p.locator('#message')).to_contain_text('2. snap left')
    assert p.evaluate('!window.acted')
    submit('Run queue')
    expect(p.locator('#message')).to_have_text('Dispatched 2 steps.')
    assert p.evaluate('acted')==['calculator','snap left']
    submit('Queue open Paint')
    submit('Stop')
    submit('Run queue')
    expect(p.locator('#message')).to_contain_text('No queued steps')
    assert p.evaluate('acted')==['calculator','snap left']
    submit('Save in Notepad Travel.txt: Pack bags')
    expect(p.locator('#approve')).to_be_visible()
    assert p.evaluate('!window.shown')
    p.click('#approve')
    expect(p.locator('#message')).to_contain_text('saved and visible in Notepad')
    assert p.evaluate('shown')==['check','Travel.txt','Pack bags']
    print('PASS deferred queue, hard stop and reviewed saved note readback')
    b.close()
