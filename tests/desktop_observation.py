"""Real panel and canvas encoder with synthetic frames and a fake account."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright

with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    p = browser.new_page()
    p.set_default_timeout(6500)
    p.add_init_script("""window.calls=[];window.sends=[];window.frame=0;
    window.hostBridge=async raw=>{
      const [,op,arg,key]=raw.split('|').map(decodeURIComponent)
      calls.push(op)
      if(op==='personal')return JSON.stringify({glide:{ready:true,model:'alpha'}})
      if(op==='onboarding')return false
      if(op==='desktopFrames'){
        if(arg!=='preview'&&key!=='123')throw Error('No scope')
        const c=document.createElement('canvas')
        c.width=60;c.height=30
        c.getContext('2d').fillStyle='white'
        c.getContext('2d').fillRect(0,0,++frame,15)
        return {key:window.mismatch?'124':'123',titles:[window.private?'Inbox':'Sketch','Editor'],
         image:c.toDataURL('image/jpeg').split(',')[1]}
      }
      if(op==='account'){
        const req=JSON.parse(arg)
        if(req.Action==='ask')sends.push(req)
        return JSON.stringify({Sharing:true,Label:'Test',Models:[{Slug:'alpha'}],
          Answer:'Open Camera',Call:window.tool?{name:'open'}:undefined})
      }
      return true
    }""")
    p.goto(Path("dist/Windows/panel.html").resolve().as_uri())
    p.wait_for_selector("#command")
    p.evaluate("document.querySelector('#images').checked=true")

    def submit():
        p.fill("#command", "Explain changes across my full desktop")
        p.press("#command", "Enter")

    submit()
    p.wait_for_selector("#approve")
    assert "ALL displays" in p.inner_text("body")
    preview = p.get_attribute("#preview", "src").split(",")[1]
    assert p.evaluate("sends.length===0")
    p.click("#approve")
    p.wait_for_function("()=>sends.length===2")
    assert p.evaluate("sends[0].Image") == preview
    assert p.evaluate("JSON.parse(sends[1].Text).offsetsMs.length") == 3
    assert p.evaluate("""async()=>{const im=new Image();im.src='data:image/jpeg;base64,'+
        sends[1].Image;await im.decode();return im.height}""") == 90
    p.click("#cancel")
    count = p.evaluate("frame")
    p.wait_for_timeout(1150)
    assert count == p.evaluate("frame")
    p.evaluate("window.private=true")
    submit()
    p.wait_for_function("()=>document.body.innerText.includes('private. Sharing stopped')")
    assert not p.is_visible("#approve")
    p.evaluate("window.private=false")
    submit()
    p.wait_for_selector("#approve")
    p.evaluate("window.mismatch=true")
    p.click("#approve")
    p.wait_for_function("()=>document.body.innerText.includes('Sharing stopped')")
    assert p.evaluate("sends.length===2")
    p.evaluate("window.mismatch=false;window.tool=true")
    submit()
    p.click("#approve")
    p.wait_for_function("()=>document.body.innerText.includes('Could not explain desktop')")
    assert p.evaluate("!calls.some(c=>['act','arm','chat','mark'].includes(c))")
    print("PASS desktop consent, ordered JPEG sequence, Stop, private title, scope drift, tool rejection")
