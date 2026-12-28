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
          if(op==='gemini'&&arg==='labels')return [['Save',234,432],['Search',310,410],['Send',340,550]]
          if(op==='gemini'&&arg==='stage')return {label:window.actualLabel||'Search',review:false}
          if(op==='gemini'&&['commit','tick'].includes(arg)){
            if(arg==='tick')document.body.dataset.ticked='true'
            if(window.stale)throw Error('Target changed')
            return window.inFlight?'pending':'sent'
          }
          if(op==='gemini'&&arg==='usage')return '{"usage":{"gemini-4-live":0}}'
          if(op==='gemini'&&(arg==='next'||args.at(-1)==='acceptTask18')){
            if(arg==='start'&&window.voiceTask)await new Promise(resolve=>window.endVoice=resolve)
            const action=window.steps.shift()
            return JSON.stringify({model:'Fixture',proposal:{action,transcribed_command:window.voiceTask?'zoom in':'Click Send',
              status:action.type==='none'?'done':'continue',speak_text:'Checked.',needs_confirmation:false}})
          }
          if(op==='gemini'&&arg==='end'&&window.voiceTask)window.endVoice()
          if(op==='gemini'&&arg==='start'){
            if(args.at(-1)==='acceptAction18'){
              const q=args[2]||window.transcript
              const action=q==='zoom in'?{type:'zoom_in',text:''}:{type:'click',text:q==='click Send'?'Send':'Search',x:0,y:0}
              return JSON.stringify({model:'Fixture',proposal:{action,transcribed_command:q,
                status:'continue',speak_text:'The target is Search.',needs_confirmation:false}})
            }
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
    page.click("#modelSettings")
    expect(page.locator("#geminiCounts")).to_contain_text("gemini-4-live 0")
    page.fill("#geminiKey","gemini-3.5-flash-lite")
    page.click("#geminiSave")
    expect(page.locator("#geminiKeyStatus")).to_contain_text("full Google AI Studio")
    assert page.evaluate("!sent.some(x=>x[1]==='save'||x[0]==='preferences')")
    page.fill("#geminiKey", "test_value_only_"*2)
    page.click("#geminiSave")
    expect(page.locator("#geminiKey")).to_have_value("")
    page.click("#geminiForget")
    page.click("#done")
    assert page.evaluate("!sent.some(([op,...v])=>op!=='gemini'&&JSON.stringify(v).includes('test_value_only_'))")

    def submit(text):
        page.fill("#command", text)
        page.press("#command", "Enter")

    # Real panel with a simulated host. Keep separate from device trial records.
    completed=[]
    def passed(name):
        completed.append(name)
        print("PASS offline panel",len(completed),name)
    passed("reject model ID in key field")
    assert page.evaluate("sent.filter(x=>x[1]==='save').length===1 && sent.some(x=>x[1]==='forget')")
    passed("store and forget isolated fixture")
    for route,words,scope in [("task","click Search","geminiTask"),("guide","Gemini task click Search","gemini"),("task","show me Search","gemini")]:
        page.select_option("#route",route)
        submit(words)
        expect(page.locator("#approve")).to_be_visible()
        assert page.evaluate("scope=>sent.filter(x=>x[0]==='look').at(-1)[2]===scope && !sent.some(x=>x[1]==='start')",scope)
        page.click("#cancel")
        expect(page.locator("#route")).to_have_value("local")
    submit("Gemini demo")
    expect(page.locator("#message")).to_contain_text("nothing executed")
    assert page.evaluate("sent.some(x=>x[1]==='start'&&x[3]==='demo')&&!sent.some(x=>x[1]==='commit')")
    page.evaluate("sent.length=0")
    passed("offline demo does not commit")
    submit("Guide me to the Edit button")
    page.wait_for_function("sent.some(x=>x[0]==='mark'&&x[2]==='point'&&x[3]==='Edit')")
    assert page.evaluate("!sent.some(x=>['act','arm'].includes(x[0])||x[1]==='start')")
    passed("guide Edit locally")
    submit("Gemini desktop find Save")
    expect(page.locator("#message")).to_contain_text("Enable Window previews")
    passed("desktop requires opt-in")
    page.click("#gear")
    expect(page.locator("#images")).to_be_enabled()
    page.evaluate("document.querySelector('#images').checked=true;window.privateApp=true")
    page.click("#done")
    submit("Gemini desktop find Save")
    expect(page.locator("#message")).to_contain_text("private")
    passed("reject private desktop")
    page.evaluate("window.privateApp=false")
    submit("Explain changes across my desktop find Save")
    expect(page.locator("#message")).to_contain_text("ALL displays")
    assert page.evaluate("!sent.some(x=>x[1]==='start')")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("nothing executed")
    assert page.evaluate("sent.some(x=>x.at(-1)==='acceptAll18')&&sent.some(x=>x.join('|')==='gemini|dot|41|234|432')")
    passed("mark public desktop only")
    page.evaluate("sent.length=0")
    submit("Gemini preview find Save")
    expect(page.locator("#approve")).to_contain_text("18+")
    assert page.evaluate("!sent.some(([op,arg])=>op==='gemini'&&['listen','start'].includes(arg))")
    page.click("#cancel")
    passed("refuse sharing")
    expect(page.locator("#preview")).to_be_hidden()
    submit("Gemini preview find Save")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("nothing executed")
    assert not page.locator("#message b").count()
    assert page.evaluate("sent.some(x=>x.join('|')==='gemini|dot|31|234|432')")
    passed("preview Save without executing HTML")
    # Execution is a separate, single-window opt-in. All native effects are simulated.
    page.evaluate("sent.length=0;document.querySelector('#speak').checked=true")
    submit("Gemini act click Search")
    expect(page.locator("#message")).to_contain_text("Run one action")
    assert page.evaluate("sent.some(x=>x.join('|')==='look|image|geminiAct')&&!sent.some(x=>x[1]==='stage')")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("Input sent")
    page.wait_for_function("sent.some(x=>x[0]==='say'&&x[1]==='The target is Search.')")
    assert page.evaluate("""sent.some(x=>x.at(-1)==='acceptAction18')&&
       sent.some(x=>x.join('|')==='gemini|stage|31|click|310|410|')&&
       sent.filter(x=>x[1]==='commit'&&x[3]==='routine').length===1&&
       !sent.some(([op])=>['act','arm'].includes(op))""")
    page.evaluate("signal('quiet','');sent.length=0")
    passed("resolve Search by name and speak")
    # The real target is Send, despite a low-risk proposal.
    page.evaluate("window.actualLabel='Send'")
    submit("Gemini act click Search")
    page.click("#approve")
    expect(page.locator("#approve")).to_have_text("Allow once")
    expect(page.locator("#message")).to_contain_text("Send")
    page.evaluate("document.getElementById('approve').click();signal('heard','approve')")
    assert page.evaluate("!sent.some(x=>x[1]==='commit')")
    page.click("#cancel")
    assert page.evaluate("!sent.some(x=>x[1]==='commit')")
    page.evaluate("sent.length=0")
    passed("reject forged approval and cancel changed target")
    submit("Gemini act click Send")
    page.click("#approve")
    expect(page.locator("#approve")).to_have_text("Allow once")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("Input sent")
    assert page.evaluate("sent.filter(x=>x[1]==='commit'&&x[3]==='once').length===1")
    passed("approve Send once in isolated fixture")
    page.evaluate("signal('quiet','');window.actualLabel='Search';sent.length=0;window.inFlight=true")
    submit("Gemini act click Search")
    page.click("#approve")
    expect(page.locator("body")).to_have_attribute("data-ticked","true")
    page.click("#cancel")
    page.wait_for_timeout(80)
    assert page.evaluate("""sent.some(x=>x[0]==='stop')&&!sent.some(x=>x[1]==='finish'||x[0]==='say')
      && !sent.slice(sent.findLastIndex(x=>x[0]==='stop')+1).some(x=>x[1]==='tick')""")
    passed("interrupt pointer movement")
    page.evaluate("sent.length=0;window.inFlight=false;window.stale=true")
    submit("Gemini act click Search")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("changed")
    assert page.evaluate("!sent.some(x=>x[0]==='say'||x[1]==='finish')")
    passed("reject stale click")
    page.evaluate("sent.length=0;window.stale=false;window.transcript='Hey Sky Glide'")
    submit("Gemini act")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("Nothing sent")
    assert page.evaluate("!sent.some(x=>x[1]==='stage'||x[1]==='commit')")
    passed("wake phrase grants no action")
    page.evaluate("sent.length=0;window.transcript='zoom in'")
    submit("Gemini act")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("Input sent")
    assert page.evaluate("sent.some(x=>x.join('|')==='gemini|stage|31|zoom_in|0|0|zoom in')")
    passed("voice zoom in")
    page.evaluate("signal('quiet','');sent.length=0;document.querySelector('#speak').checked=false")
    page.evaluate("document.querySelector('#speak').checked=true;window.steps=[{type:'zoom_in',text:''},{type:'zoom_out',text:''},{type:'none'}]")
    submit("Gemini task zoom in then zoom out")
    expect(page.locator("#message")).to_contain_text("10 steps")
    assert page.evaluate("!sent.some(x=>x[1]==='start')")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("reports done")
    assert page.evaluate("sent.filter(x=>x[1]==='commit').length===2&&sent.filter(x=>x[1]==='next'&&x[3]==='zoom in then zoom out').length===2")
    assert page.evaluate("sent.filter(x=>x[0]==='say'&&x[1]==='Checked.').length>=2")
    passed("two-step zoom and follow-up")
    page.evaluate("signal('quiet','');document.querySelector('#speak').checked=false;sent.length=0;window.steps=[{type:'zoom_in',text:''}]")
    submit("Gemini task zoom in")
    page.click("#approve")
    expect(page.locator("#message")).to_contain_text("Checking the window")
    page.click("#cancel")
    page.wait_for_timeout(800)
    assert page.evaluate("!sent.some(x=>x[1]==='next')")
    passed("cancel before next screenshot")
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
    passed("require trusted consent for mic")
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
    passed("stop during capture and discard late reply")
    assert len(set(completed))==20, completed
    for event in ("micRetry", "geminiEnd"):
        page.evaluate("window.voiceTask=true;window.steps=[{type:'zoom_in',text:''},{type:'none'}];sent.length=0")
        page.click("#gear")
        if not page.evaluate("document.getElementById('geminiSettings').open"):
            page.click("#geminiSettings summary")
        page.check("#geminiNext")
        page.check("#geminiTaskNext")
        assert not page.is_checked("#geminiNext")
        page.click("#done")
        page.evaluate("document.querySelector('#mic').click()")
        assert not page.evaluate("sent.some(x=>x[1]==='start'||x.at(-1)==='geminiTask')")
        if event == "micRetry":
            page.evaluate("signal('dockMic','')")
        else:
            page.click("#mic")
        expect(page.locator("#message")).to_contain_text("10 steps")
        assert not page.is_checked("#geminiTaskNext")
        assert not page.evaluate("sent.some(x=>x[1]==='start'||x[1]==='listen')")
        page.click("#approve")
        page.wait_for_function("sent.some(x=>x.at(-1)==='acceptTask18')")
        page.evaluate("signal('geminiReady','')")
        page.wait_for_function("sent.some(x=>x[1]==='listen')")
        page.evaluate("signal('micReady','shared');signal('inputQuiet','')")
        expect(page.locator("#message")).to_contain_text("Check mute")
        expect(page.locator("#mic")).to_have_accessible_name("Stop Gemini voice task")
        expect(page.locator("#mic")).to_be_enabled()
        page.evaluate("signal('level','68');signal('inputRestored','')")
        assert page.evaluate("document.querySelector('#bar').style.getPropertyValue('--gain')==='0.68'")
        expect(page.locator("#message")).to_contain_text("Listening")
        if event == "micRetry":
            page.evaluate("signal('micRetry','Selected microphone disconnected.');window.endVoice()")
            expect(page.locator("#message")).to_contain_text("Selected microphone disconnected.")
            assert not page.evaluate("sent.some(x=>['stage','commit','next'].includes(x[1]))")
        else:
            page.evaluate("signal('geminiEnd','');signal('geminiEnd','')")
            expect(page.locator("#message")).to_contain_text("reports done")
            assert page.evaluate("['end','stage','commit','next'].every(op=>sent.filter(x=>x[1]===op).length===1)")
        expect(page.locator("#mic")).to_have_accessible_name("Microphone")
        assert not page.evaluate("document.querySelector('#bar').classList.contains('sharingVoice')")
    print("PASS one-use voice task consent, dock mic, device failure, stale reply and single action")
    assert not errors, errors
    print("PASS simulated Gemini action, named control, reclassification, trusted approval, cancellation, wake rejection, TTS and zoom")
    page.close()
