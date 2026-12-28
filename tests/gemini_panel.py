"""Real panel in Chrome with a fake native bridge. Nothing leaves this process."""
from pathlib import Path
from playwright.sync_api import expect


def check_gemini(browser):
    page = browser.new_page(viewport={"width": 406, "height": 680}, reduced_motion="reduce")
    errors = []
    page.on("pageerror", lambda exc: errors.append(str(exc)))
    page.set_default_timeout(7000)
    page.add_init_script("""
        window.sent=[]
        window.hostBridge=async message=>{
          const [,op,arg,...args]=message.split('|').map(decodeURIComponent)
          sent.push([op,arg,...args])
          if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true}})
          if(op==='onboarding')return false
          if(op==='config'||op==='maintenance')return {}
          if(['recordingInputs','recordingOutputs','speechProfiles'].includes(op))return []
          if(op==='look'&&args[0]==='geminiDesktop')
            return {key:'41',titles:[window.privateApp?'Inbox':'Sample'],image:'/9j/2Q=='}
          if(op==='look'&&arg==='labels')return {id:42,title:'Sample',labels:[['Edit',310,410]]}
          if(op==='look')return {id:31,title:'Sample',image:arg==='image'?'/9j/2Q==':''}
          if(op==='gemini'&&arg==='labels')return [['Save',234,432]]
          if(op==='gemini'&&arg==='usage')return '{"usage":{"gemini-4-live":0}}'
          if(op==='gemini'&&arg==='start'){
            if(window.hold)await new Promise(resolve=>window.release=resolve)
            return JSON.stringify({model:'Fixture',proposal:{action:{type:'click',x:2,y:3,text:'Save'},
               status:'continue',speak_text:'<b>untrusted</b>',needs_confirmation:true}})
          }
          return true
        }
    """)
    page.goto((Path(__file__).resolve().parents[1]/"dist/Windows/panel.html").as_uri())
    expect(page.locator("#bar")).to_be_visible()
    page.click("#gear")
    page.click("#geminiSettings summary")
    expect(page.locator("#geminiCounts")).to_contain_text("gemini-4-live 0")
    page.fill("#geminiKey", "test_value_only_"*2)
    page.click("#geminiSave")
    expect(page.locator("#geminiKey")).to_have_value("")
    page.click("#geminiForget")
    page.click("#done")
    assert page.evaluate("!sent.some(([op,...v])=>op!=='gemini'&&JSON.stringify(v).includes('test_value_only_'))")

    def submit(text):
        page.fill("#command", text)
        page.press("#command", "Enter")

    submit("Guide me to the Edit button")
    page.wait_for_function("sent.some(x=>x[0]==='mark'&&x[2]==='point'&&x[3]==='Edit')")
    assert page.evaluate("!sent.some(x=>['act','arm'].includes(x[0])||x[1]==='start')")
    submit("Gemini desktop find Save")
    expect(page.locator("#message")).to_contain_text("Enable Window previews")
    page.click("#gear")
    expect(page.locator("#images")).to_be_enabled()
    page.evaluate("document.querySelector('#images').checked=true;window.privateApp=true")
    page.click("#done")
    submit("Gemini desktop find Save")
    expect(page.locator("#message")).to_contain_text("private")
    page.evaluate("window.privateApp=false")
    submit("Explain changes across my desktop find Save")
    expect(page.locator("#message")).to_contain_text("ALL displays")
    assert page.evaluate("!sent.some(x=>x[1]==='start')")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("nothing executed")
    assert page.evaluate("sent.some(x=>x.at(-1)==='acceptAll18')&&sent.some(x=>x.join('|')==='gemini|dot|41|234|432')")
    page.evaluate("sent.length=0")
    submit("Gemini preview find Save")
    expect(page.locator("#approve")).to_contain_text("18+")
    assert page.evaluate("!sent.some(([op,arg])=>op==='gemini'&&['listen','start'].includes(arg))")
    page.click("#cancel")
    expect(page.locator("#preview")).to_be_hidden()
    submit("Gemini preview find Save")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("nothing executed")
    assert not page.locator("#message b").count()
    assert page.evaluate("sent.some(x=>x.join('|')==='gemini|dot|31|234|432')")
    page.evaluate("window.hold=true;sent.length=0")
    page.click("#gear")
    if not page.evaluate("document.getElementById('geminiSettings').open"):
        page.click("#geminiSettings summary")
    page.check("#geminiNext")
    page.click("#done")
    page.click("#mic")
    expect(page.locator("#approve")).to_be_visible()
    assert not page.is_checked("#geminiNext")
    assert page.evaluate("!sent.some(x=>x[1]==='listen'||x[1]==='start')")
    page.evaluate("document.getElementById('approve').click()")
    assert page.evaluate("!sent.some(x=>x[1]==='start')")
    page.click("#approve")
    page.wait_for_function("typeof window.release==='function'")
    page.evaluate("signal('geminiReady','')")
    page.wait_for_function("sent.some(x=>x[1]==='listen')")
    expect(page.locator("#message")).not_to_contain_text("Listening")
    page.evaluate("signal('micReady','shared')")
    expect(page.locator("#message")).to_contain_text("Listening")
    page.evaluate("signal('heard','open calculator')")
    page.click("#cancel")
    page.evaluate("release()")
    page.wait_for_timeout(150)
    assert page.evaluate("sent.some(x=>x[0]==='stop') && !sent.some(([op,a])=>['act','arm','say','ask'].includes(op)||a==='dot')")
    assert page.evaluate("sent.some(x=>x[1]==='listen')")
    assert not errors, errors
    page.close()
