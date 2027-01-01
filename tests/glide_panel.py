"""Exercise the packaged WebView with simulated native events and desktop assistant responses."""
import os
from pathlib import Path
import subprocess
import sys
from playwright.sync_api import sync_playwright, expect

root = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, "windows/build.py", "--ui"], cwd=root, check=True)
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    from account_panel import check_local_upgrade
    check_local_upgrade(browser)
    from gemini_panel import check_gemini
    check_gemini(browser)
    page = browser.new_page(viewport={"width": 668, "height": 578}, reduced_motion="reduce")
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.set_default_timeout(15000)
    page.add_init_script("""
      // Each launch receives independent native preferences. File URLs do
      // not share a stable storage partition across Chrome releases.
      window.calls=[];
      window.pendingSetup=location.search==='?reinstall';
      window.returning=location.search==='?returning';
      window.prefs=window.pendingSetup ? JSON.stringify({glide:{ready:true,localMode:true,commandsOnly:true}})
          : window.returning ? JSON.stringify({glide:{ready:true,model:'first'}}) : '';
      window.answer={command:'open calculator'};
      window.hostBridge=async msg=>{
        const [,op,arg,...rest]=msg.split('|').map(decodeURIComponent)
        calls.push([op,arg,...rest])
        if(op==='workspace'){
          const a=JSON.parse(arg)
          return a.stamp?{verified:true,file:a.name}:{file:a.name,stamp:'a'.repeat(64)}
        }
        if(op==='maintenance'){
          return {Tag:window.updateTag||'',Ready:!!window.updateTag&&arg==='stageUpdate'}
        }
        if(op==='config')return {provider:'local',model:'example:3b'}
        if(op==='chat')return JSON.stringify({done:true,message:{content:JSON.stringify({answer:'Paris'})}})
        if(op==='nyxReady')return !window.noNyx
        if(op==='onboarding')return !!window.pendingSetup
        if(op==='personal')return prefs
        if(op==='speechProfiles')return [['en-IN','English (India)'],['en-US','English (United States)']]
        if(op==='calcDisplay')return window.calcScreen||'Display is 0'
        if(op==='act'&&rest[0]==='calcKey')window.calcScreen=rest[1]==='='?'Display is '+(window.product||13):'Display is 0'
        if(op==='browserResults')return '9:42'
        if(op==='launched')return window.waitLaunch?false:'9:42'
        if(op==='placed')return true
        if(op==='appNames')return ['My Editor','Telegram Desktop','WhatsApp Desktop','Zoom Workplace','Studio Lite','Studio Pro','Uninstall Studio']
        if(op==='mark'&&window.form&&rest.includes('form'))return 'draft'
        if(op==='act'&&rest[0]==='nyx')return JSON.stringify({status:'done',answer:'External check'})
        if(op==='act'&&['city','first name','country','search box'].includes(rest.at(-1)))return 'verifiedField'
        if(op==='look'&&arg==='fields'&&window.slowFields-->0)return {id:4,windowId:'9',pid:42,labels:[],title:'Draft'}
        if(op==='emptyNote')return window.blank?81:0
        if(op==='recordingOutputs')return [['speaker','USB headphones']]
        if(op==='recordingInputs')return window.testInputs||[[0,'Headset'],[1,'USB mic']]
        if(op==='savePersonal')prefs=arg
        if(op==='look'&&arg==='ocr')return 'Open Calculator'
        if(op==='look'&&window.noFocus)throw Error('Select a window first.')
        if(op==='look')return {id:5,windowId:window.changed?'11':'9',pid:42,image:arg==='image'?(window.fixturePicture||'/9j/2Q=='):'',labels:window.targets||[['Edit',500,350]],title:'Draft'}
        if(op==='assistant'){
          window.last=JSON.parse(arg)
          if(window.limited)return JSON.stringify({Notice:'Usage limit reached. Try again later.'})
          if(window.hold)await new Promise(resolve=>window.finish=resolve)
          return JSON.stringify({Answer:JSON.stringify(answer)})
        }
        return true
      }
      window.hostBridge.assistant={name:'Fixture',request:async q=>
        JSON.parse(await window.hostBridge('test|assistant|'+encodeURIComponent(JSON.stringify(q))))}
    """)
    page.goto((root / "dist/Windows/panel.html").as_uri())
    def el(name):
        return page.locator("#" + name)
    def shot(name):
        if "--gallery" in sys.argv:
            page.screenshot(path=root / "website/windows" / (name + ".png"), animations="disabled")
    def capture_details(name):
        # Match the size the packaged panel requests from WebView2.
        h, w = page.evaluate("calls.filter(c=>c[0]==='size').at(-1).slice(1,3).map(Number)")
        page.set_viewport_size(dict(width=w, height=h))
        assert el("cancel").evaluate("e=>e.getBoundingClientRect().bottom<=innerHeight")
        shot(name)
        page.set_viewport_size(dict(width=406, height=142))
    def act_count():
        return page.evaluate("calls.filter(c=>c[0]==='act').length")
    def submit(text):
        el("command").fill(text)
        el("command").press("Enter")
    expect(el("title")).to_have_text("Welcome to SkyGlide")
    shot("welcome")
    el("instant").click()
    expect(el("mic")).to_be_visible()
    assert page.evaluate("!calls.some(c=>c[0]==='mic'&&c[1]!=='off')")
    assert page.evaluate("JSON.parse(calls.filter(c=>c[0]==='savePersonal').at(-1)[1]).glide.budgetLock")
    el("mic").click()
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1).slice(1,6)")==["on","windows","","continuous",""]
    page.evaluate("signal('micReady',''); signal('heard','Stop')")
    assert act_count()==0
    print("PASS automatic first run, no microphone before tap, local continuous capture and stop")
    page.reload()
    expect(el("title")).to_have_text("Welcome to SkyGlide")
    el("next").click()
    expect(el("next")).to_be_enabled()
    shot("account")
    assert not page.locator("#login,#logout,#picker").count()
    el("modelSettings").click()
    expect(el("geminiKey")).to_be_visible()
    assert not page.evaluate("calls.some(c=>c[0]==='preferences')")
    el("geminiKey").fill("unsaved-fixture")
    el("next").click()
    expect(el("geminiKey")).to_have_value("")
    el("prev").click()
    el("next").click()
    shot("access")
    el("setupAccess").click()
    assert page.evaluate("calls.some(c=>c[0]==='micSettings')")
    el("setupDevices").select_option("1:USB mic")
    el("setupRecognizer").select_option("local:hi:small")
    el("check").click()
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[5]==='local:hi:small'")
    page.evaluate("signal('check:heard','नीचे स्क्रॉल करो')")
    assert act_count()==0
    el("setupRecognizer").select_option("en-IN")
    page.set_viewport_size(dict(width=360,height=320))
    assert el("setup").evaluate("e=>e.scrollWidth<=e.clientWidth")
    page.set_viewport_size(dict(width=668,height=578))
    el("check").click()
    page.evaluate("signal('check:level','73')")
    assert el("setupLevel").evaluate("e=>e.value") == 73
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[3]==='1:USB mic'")
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[5]==='en-IN'")
    page.evaluate("signal('check:uncertain','But Neil them a long')")
    expect(el("result")).to_contain_text("Uncertain")
    assert act_count()==0
    page.evaluate("signal('check:heard','Hello')")
    expect(el("result")).to_contain_text("Hello")
    assert not page.evaluate("window.last")
    el("next").click()
    expect(el("title")).to_have_text("Screen sharing")
    expect(el("pictures")).not_to_be_checked()
    expect(el("grant")).not_to_be_checked()
    shot("sharing")
    el("pictures").check()
    el("next").click()
    shot("shortcut")
    el("next").click()
    expect(el("title")).to_have_text("Stopping SkyGlide")
    shot("stop")
    el("next").click()
    expect(el("title")).to_have_text("SkyGlide is ready")
    shot("ready")
    el("next").click()
    page.set_viewport_size(dict(width=560, height=66))
    expect(el("command")).to_be_visible()
    shot("bar")
    page.set_viewport_size(dict(width=440,height=56))
    expect(el("route")).to_be_hidden()
    for control in ("handle","command","gear","mic"):
        box=el(control).bounding_box()
        assert box and box["x"]>=0 and box["x"]+box["width"]<=440 and box["y"]>=0 and box["y"]+box["height"]<=56, (control,box)
    el("handle").click()
    expect(el("command")).to_be_hidden()
    page.set_viewport_size(dict(width=52,height=52))
    el("handle").click()
    page.set_viewport_size(dict(width=440,height=56))
    expect(el("command")).to_be_visible()
    print("PASS compact bar and collapsed logo round trip")
    if "--gallery" in sys.argv:
        submit("Queue open Calculator")
        submit("Queue snap left")
        expect(el("message")).to_contain_text("2. snap left")
        assert act_count() == 0
        capture_details("queue")
        submit("Clear queue")
        expect(el("message")).to_contain_text("Queue empty")
        el("cancel").click()
    submit("Save note Trip.txt: Pack a bag")
    expect(el("approve")).to_be_visible()
    if "--gallery" in sys.argv:
        capture_details("file-review")
    page.evaluate("signal('heard','approve')")
    assert page.evaluate("calls.filter(x=>x[0]==='workspace').length")==1
    el("cancel").click()
    submit("Save note Trip.txt: Pack a bag")
    el("approve").click()
    expect(el("message")).to_contain_text("Verified · SkyGlide Notes")
    assert page.evaluate("calls.filter(x=>x[0]==='workspace'&&JSON.parse(x[1]).stamp).length")==1
    el("cancel").click()
    print("PASS one-use file review and spoken self-approval rejection")
    el("mic").click()
    page.evaluate("signal('micReady','')")
    expect(el("command")).to_have_attribute("placeholder","Listening…")
    expect(el("heard")).to_have_text("Listening…")
    expect(el("mic")).to_have_accessible_name("Stop listening")
    page.set_viewport_size(dict(width=326, height=142))
    box=el("handle").bounding_box()
    assert box and box["width"] > 0
    assert el("mic").bounding_box()["x"] > box["x"] + box["width"]
    page.set_viewport_size(dict(width=560,height=66))
    expect(el("phase")).to_have_text("Listening")
    assert el("gear").bounding_box()["x"] < 530
    shot("listening")
    page.evaluate("signal('level','65');signal('partial','Open')")
    expect(el("heard")).to_have_text("Open")
    assert page.evaluate("document.getElementById('level').value===65")
    page.evaluate("signal('heard','But Neil them a long')")
    expect(el("heard")).to_contain_text("Hey SkyGlide")
    assert not page.evaluate("window.last") and act_count()==0
    page.evaluate("signal('heard','Open calculator')")
    page.set_viewport_size(dict(width=406, height=235))
    expect(el("approve")).to_be_hidden()
    assert not page.evaluate("window.last")
    assert act_count() == 1 and page.evaluate("calls.some(c=>c[0]==='act' && c[2]==='open' && c[3]==='calculator')")
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[1]==='on'")
    page.evaluate("signal('heard','Stop')")
    submit("Watch this window")
    expect(el("label")).to_have_text("Live")
    page.wait_for_function("()=>calls.filter(c=>c[0]==='look'&&c[2]==='local').length>=2")
    expect(el("approve")).to_be_hidden()
    el("cancel").click()
    expect(el("preview")).to_be_hidden()
    assert not page.evaluate("window.last || document.querySelector('#preview').hasAttribute('src')")
    before=act_count()
    submit("Draw freehand on this window")
    expect(el("label")).to_have_text("Drawing")
    page.wait_for_function("calls.some(c=>c[0]==='freehand'&&c[1]==='5')")
    assert page.evaluate("calls.filter(c=>c[0]==='taskGuard').at(-1)[1]==='end'")
    el('cancel').click()
    submit("Watch this window until I stop")
    expect(el('message')).to_contain_text("In view")
    page.evaluate("window.targets=[['Open Calculator',1,2],['Pay',3,4]];window.fixturePicture='/9j/AA=='")
    expect(el('message')).to_contain_text("Change 1 · Open Calculator")
    assert 'Pay' not in el('message').inner_text() and not page.evaluate('window.last')
    page.evaluate("window.changed=true")
    expect(el('preview')).to_be_hidden()
    assert act_count()==before and not el('preview').get_attribute('src')
    page.evaluate("window.changed=false;window.targets=null;window.fixturePicture=''")
    print("PASS local change summaries, focus loss, read-only labels and temporary drawing mode")
    # Text extracted from the screen must never be interpreted as an action.
    assert not el("replayFrame").get_attribute("src")
    before=act_count()
    submit("Read this window")
    expect(el("message")).to_have_text("Open Calculator")
    assert act_count()==before and not page.evaluate("window.last")
    page.evaluate("document.getElementById('keepFrames').click()")
    submit("Watch this window")
    expect(el('frameIndex')).to_have_attribute('max','0')
    # A second observation of the same pixels must not evict useful history.
    samples=page.evaluate("calls.filter(c=>c[0]==='look'&&c[1]==='image').length")
    page.wait_for_function("n=>calls.filter(c=>c[0]==='look'&&c[1]==='image').length>n",arg=samples)
    expect(el('frameIndex')).to_have_attribute('max','0')
    page.evaluate("window.fixturePicture='/9j/AA=='")
    expect(el('frameIndex')).to_have_attribute('max','1')
    page.evaluate("window.fixturePicture=''")
    assert el("replayFrame").get_attribute("src").startswith("data:image/jpeg")
    page.evaluate("signal('locked','')")
    assert not el("keepFrames").is_checked() and not el("replayFrame").get_attribute("src")
    assert not el("preview").get_attribute("src") and not page.evaluate("window.last")
    print("PASS OCR as text, preview retention off by default and memory clearing on lock")
    submit("Share window explain this chart")
    expect(el("approve")).to_have_text("Share once")
    assert not page.evaluate("window.last")
    el("cancel").click()
    assert not page.evaluate("window.last")
    expect(el("preview")).to_be_hidden()
    submit("Share window explain this chart")
    el("approve").click()
    expect(el("label")).to_have_text("Fixture")
    assert page.evaluate("last.Image==='/9j/2Q==' && last.Text==='explain this chart'")
    assert act_count()==1
    # An explicit session shares the reviewed image only after consent.
    previous=page.evaluate("calls.filter(c=>c[0]==='assistant').length")
    submit("Explain changes in this window")
    expect(el("approve")).to_have_text("Share for 1 min")
    el("cancel").click()
    assert page.evaluate("calls.filter(c=>c[0]==='assistant').length")==previous
    submit("Explain changes in this window")
    el("approve").click()
    expect(el("label")).to_have_text("Sharing · 1/6")
    assert page.evaluate("last.Image==='/9j/2Q==' && !last.Desktop")
    assert page.evaluate("JSON.parse(last.Text).frame===1 && !JSON.parse(last.Text).previousDescription")
    assert act_count()==1
    page.evaluate("signal('target','Other window')")
    expect(el("label")).to_have_text("Stopped")
    assert not page.evaluate("document.querySelector('#preview').hasAttribute('src')")
    # Exercise the cap without waiting a minute. Use a response that looks
    # like an instruction. No model reply in this mode should cause input.
    page.evaluate("""() => {
      window.realTimer=window.setTimeout
      window.setTimeout=(fn,delay,...args)=>delay===5000?(window.tick=fn,0):realTimer(fn,delay,...args)
      window.sourceImage='/9j/2Q=='
      window.savedBridge=hostBridge
      window.hostBridge=async raw=>{
        const out=await savedBridge(raw)
        return out?.image?{...out,image:sourceImage}:out
      }
      window.shareCount=()=>calls.filter(c=>c[0]==='assistant'&&JSON.parse(c[1]).Image).length
    }""")
    before=page.evaluate("shareCount()")
    submit("Explain changes in this window")
    el("approve").click()
    expect(el("label")).to_have_text("Sharing · 1/6")
    def tick(image):
        page.wait_for_function("()=>!!window.tick")
        page.evaluate("v=>{window.sourceImage=v;const go=window.tick;window.tick=null;go()}",image)
    tick("/9j/2Q==")
    page.wait_for_function("()=>!!window.tick")
    assert page.evaluate("shareCount()")==before+1
    for n in range(5):
        tick("image"+str(n))
    expect(el("label")).to_have_text("Sharing ended")
    assert page.evaluate("shareCount()")==before+6 and act_count()==1
    assert page.evaluate("JSON.parse(last.Text).frame===6 && JSON.parse(last.Text).previousDescription.length<=800 && !last.Desktop")
    assert not el("preview").is_visible()
    page.evaluate("()=>{window.setTimeout=realTimer;window.hostBridge=savedBridge}")
    print("PASS opt-in observation, deduplication, six-image cap, target change and read-only replies")
    submit("Drag from cell 32 to cell 39")
    page.wait_for_function("()=>calls.some(c=>c[0]==='mark'&&c[2]==='paintDrag')")
    el("cancel").click()
    page.wait_for_timeout(350)
    assert act_count()==1
    submit("Start My Editor")
    expect(el("approve")).to_be_hidden()
    assert act_count()==2
    submit("Help me calculate")
    expect(el("approve")).to_be_hidden()
    assert page.evaluate("last.Model==='Fixture' && !JSON.parse(last.Text).labels.length")
    assert act_count() == 3
    submit("Type my message")
    expect(el("approve")).to_be_visible()
    page.evaluate("signal('target','Other window')")
    expect(el("approve")).to_be_hidden()
    page.evaluate("window.hold=true")
    submit("Help me with a calculation")
    page.wait_for_function("() => !!window.finish")
    el("cancel").click()
    page.evaluate("window.hold=false;finish()")
    expect(el("approve")).to_be_hidden()
    page.evaluate("window.answer={command:'type secret'}")
    submit("Explain something")
    expect(el("message")).to_contain_text("Unsupported")
    assert act_count() == 3
    page.set_viewport_size(dict(width=552,height=695))
    el("gear").click()
    expect(el("notice")).to_have_text("Local commands are ready.")
    # Capture the complete scrollable sheet, including its footer.
    if "--gallery" in sys.argv:
        height = el("settings").evaluate("s=>s.scrollHeight")
        page.set_viewport_size(dict(width=552, height=height))
        shot("settings")
        page.set_viewport_size(dict(width=552, height=695))
    el("devices").select_option("1:USB mic")
    el("commandsOnly").check()
    expect(el("recognizer")).to_have_value("en-IN")
    el("test").click()
    assert page.evaluate("calls.some(c=>c[0]==='mic' && c[1]==='test' && c[3]==='1:USB mic')")
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[6]==='commands'")
    page.evaluate("signal('check:soundStart','');signal('check:timeout','')")
    expect(el("meter")).to_contain_text("Audio detected")
    el("share").check()
    el("done").click()
    page.evaluate("window.answer={answer:'Done reading'}")
    submit("What can you see?")
    expect(el("message")).to_have_text("Done reading")
    assert page.evaluate("JSON.parse(last.Text).labels[0]==='Edit'")
    page.evaluate("window.answer={kind:'click',label:'Edit'}")
    submit("Click Edit")
    expect(el("approve")).to_be_hidden()
    assert page.evaluate("calls.some(c=>c[0]==='mark' && c[2]==='click' && c[6]==='invoke')")
    el("command").fill("New request")
    expect(el("approve")).to_be_hidden()
    assert act_count() == 4
    page.evaluate("window.answer={command:'open calculator',extra:'open camera'}")
    submit("Help me with a calculation")
    expect(el("message")).to_contain_text("No supported step")
    el("mic").click()
    assert page.evaluate("calls.some(c=>c[0]==='mic' && c[1]==='on' && c[3]==='1:USB mic')")
    page.evaluate("signal('micError','No recording device')")
    expect(el("message")).to_have_text("No recording device")
    el("mic").click()
    page.evaluate("signal('uncertain','Click Pay')")
    expect(el("command")).to_have_value("")
    expect(el("heard")).to_contain_text("repeat")
    expect(el("choices").locator("button")).to_have_count(0)
    page.evaluate("signal('micRetry','Reconnecting')")
    expect(el("mic")).to_have_accessible_name("Stop listening")
    page.wait_for_timeout(800)
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[1]==='on'")
    expect(el("approve")).to_be_hidden()
    assert act_count() == 4
    el("gear").click()
    page.locator("summary",has_text="LiquidLilly").click()
    el("liquidCall").click()
    expect(el("liquidStatus")).to_contain_text("browser")
    assert page.evaluate("calls.filter(c=>c[0]==='liquidCall').length===1")
    page.locator("summary",has_text="LiquidLilly").click()
    el("devices").select_option("")
    el("done").click()
    el("mic").click()
    page.evaluate("signal('routeChanged','')")
    page.evaluate("signal('heard','Draw a line from Start to Stop')")
    expect(el("heard")).to_have_text("Listening…")
    assert page.evaluate("calls.some(c=>c.join('|')==='caption|write|Start|Stop')")
    page.evaluate("signal('heard','Write Thank you on my desktop')")
    expect(el("heard")).to_have_text("Listening…")
    assert page.evaluate("calls.some(c=>c.join('|')==='caption|write|Thank you')")
    page.evaluate("window.finish=null;window.hold=true;void signal('heard','Explain this window')")
    page.wait_for_function("() => !!window.finish")
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[1]==='on'")
    page.evaluate("signal('heard','Stop');window.hold=false;finish()")
    page.wait_for_timeout(400)
    expect(el("mic")).to_have_accessible_name("Microphone")
    assert act_count()==4
    el("gear").click()
    el("sample").click()
    assert page.evaluate("calls.at(-1)[2]==='sample'")
    page.evaluate("signal('check:sample','')")
    expect(el("meter")).to_contain_text("Silence recorded")
    assert act_count()==4
    el("meterOnly").click()
    page.evaluate("signal('check:level','80')")
    assert el("level").evaluate("e=>e.value") == 80
    el("meterOnly").click()
    el("outputs").select_option("speaker")
    el("playback").click()
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[3]==='speaker'")
    assert page.evaluate("calls.some(c=>c[0]==='mic' && c[1]==='test' && c[2]==='playback')")
    el("playback").click()
    el("test").click()
    page.evaluate("signal('check:speechUnavailable','Speech engine missing')")
    expect(el("meter")).to_contain_text("Speech engine missing")
    assert not page.locator("#repair,#engine,#setupRepair").count()
    el("test").click()
    page.evaluate("signal('check:heard','Open Calculator')")
    expect(el("meter")).to_contain_text("Open Calculator")
    assert act_count()==4
    page.evaluate("window.updateTag='v0.12.0-rc.35'")
    el("stage").check()
    el("checkUpdate").click()
    expect(el("folder")).to_be_visible()
    expect(el("updateState")).to_contain_text("checksum verified")
    el("replay").click()
    el("next").click()
    expect(el("next")).to_be_enabled()
    el("local").click()
    for _ in range(5):
        el("next").click()
    submit("in calculator add 7+6")
    expect(el("message")).to_contain_text("Verified in Calculator")
    assert page.evaluate("calls.filter(c=>c[2]==='calcKey').map(c=>c[3]).join('')")== "C7+6="
    page.evaluate("window.product=441")
    submit("In Calculator calculate eighteen percent of two thousand four hundred and fifty")
    expect(el("message")).to_contain_text("Verified in Calculator")
    assert page.evaluate("calls.filter(c=>c[2]==='calcKey').slice(-11).map(c=>c[3]).join('')")=="C0.18*2450="
    page.evaluate("window.product=null")
    submit("Open Microsoft Edge")
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1)[3]==='edge'")
    before = act_count()
    submit("Hey SkyGlide, could you please launch Calculator and Notepad for me?")
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length===n",arg=before+2)
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["calculator","notepad"]
    submit("Open Calculator and then open WhatsApp")
    expect(el("approve")).to_be_visible()
    assert act_count()==before+3
    el("approve").click()
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length===n",arg=before+4)
    submit("Open WhatsApp")
    expect(el("approve")).to_be_visible()
    el("approve").click()
    assert act_count()==before+5
    el("mic").click()
    page.evaluate("signal('micRetry','Lost input')")
    el("mic").click()
    page.wait_for_timeout(800)
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[1]==='off'")
    el("gear").click()
    el("replay").click()
    expect(el("title")).to_have_text("Welcome to SkyGlide")
    panel = (root / "dist/Windows/panel.html").as_uri()
    page.goto(panel + "?reinstall")
    page.wait_for_function("() => calls.some(c=>c[0]==='onboarding' && c[1]==='pending')")
    expect(el("title")).to_have_text("Welcome to SkyGlide")
    el("next").click()
    el("local").click()
    expect(el("setupCommands")).to_be_checked()
    el("setupCommands").uncheck()
    el("setupDevices").select_option("1:USB mic")
    el("setupRecognizer").select_option("en-IN")
    el("check").click()
    page.evaluate("signal('check:speechUnavailable','Missing speech profile')")
    el("setupAutoSpeech").click()
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1).slice(3).join('|')==='1:USB mic|once||mixed'")
    page.evaluate("signal('check:heard','Open Calculator')")
    expect(el("result")).to_contain_text("Open Calculator")
    expect(el("setupAutoSpeech")).to_be_hidden()
    assert act_count()==0
    print("PASS automatic speech retry on the same headset and visible reinstall preferences")
    page.goto(panel + "?returning")
    expect(el("bar")).to_be_visible()
    expect(el("details")).to_be_hidden()
    page.evaluate("window.limited=true")
    submit("Explain this panel")
    expect(el("label")).to_have_text("API limit")
    submit("Open Calculator")
    expect(el("approve")).to_be_hidden()
    expect(el("performance")).to_contain_text("median")
    before = act_count()
    page.evaluate("window.targets=[['Search',410,255],['Pay',345,240],['Send',238,190]]")
    submit("Click Search")
    expect(el("approve")).to_be_hidden()
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length===n",arg=before+1)
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2,7)")==["click","Search","410","255","invoke"]
    submit("Click Send")
    expect(el("approve")).to_be_visible()
    el("cancel").click()
    submit("Click Send but don't submit")
    expect(el("message")).to_contain_text("Nothing submitted")
    submit("Click I'm not a robot")
    expect(el("message")).to_contain_text("Robot check")
    submit("Click Pay")
    expect(el("approve")).to_be_visible()
    assert act_count()==before+1
    el("cancel").click()
    submit("Click Pay")
    el("approve").click()
    expect(el("message")).to_contain_text("to cancel")
    el("cancel").click()
    page.wait_for_timeout(3100)
    assert act_count()==before+1
    page.evaluate("window.targets.push(['Search',120,345])")
    submit("Click Search")
    expect(el("message")).to_contain_text("Several controls match")
    assert act_count()==before+1
    page.evaluate("window.limited=false;window.last=null")
    submit("Could you please close this tab?")
    expect(el("message")).to_have_text("Input sent.")
    assert act_count()==before+2
    assert page.evaluate("!window.last && calls.filter(c=>c[0]==='act').at(-1)[3]==='close tab'")
    page.evaluate("window.answer={command:'close tab'}")
    submit("What is this shortcut?")
    expect(el("message")).to_contain_text("Ask explicitly")
    assert act_count()==before+2
    submit("Open claculator")
    expect(el("approve")).to_be_hidden()
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1)[3]==='calculator'")
    page.evaluate("window.blank=true")
    submit("Open Notepad then snap right then type Hello and welcome")
    expect(el("message")).to_have_text("Dispatched 3 steps.")
    assert page.evaluate("calls.some(c=>c[0]==='emptyNote'&&c[2]==='Hello and welcome')&&calls.some(c=>c[0]==='writeEmptyNote'&&c[1]==='81')")
    page.evaluate("window.blank=false;window.answer={steps:['open calculator','snap left','open notepad','snap right']}")
    submit("Arrange calculator beside notepad")
    expect(el("message")).to_have_text("Dispatched 4 steps.")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-4).map(c=>c[3])")==['calculator','snap left','notepad','snap right']
    before=act_count()
    page.evaluate("window.answer={steps:['open calculator','press enter']}")
    submit("Arrange calculator beside notepad")
    expect(el("message")).to_contain_text("Unsupported sequence")
    assert act_count()==before
    page.evaluate("window.changed=true")
    submit("Open Notepad then maximize")
    expect(el("message")).to_contain_text("window changed")
    assert act_count()==before+1
    page.evaluate("window.changed=false;window.waitLaunch=true")
    submit("Open Notepad then maximize")
    expect(el("label")).to_have_text("Working")
    el("cancel").click()
    page.evaluate("window.waitLaunch=false")
    page.wait_for_timeout(220)
    assert act_count()==before+2
    submit("Click Send then maximize")
    expect(el("approve")).to_be_visible()
    el("cancel").click()
    assert act_count()==before+2
    submit("Click Send then maximize")
    el("approve").click()
    expect(el("message")).to_have_text("Dispatched 2 steps.")
    assert act_count()==before+4
    before=act_count()
    page.evaluate("window.noFocus=true")
    submit("Close the current tab")
    expect(el("message")).to_have_text("Select a window first.")
    submit("Open a new tab")
    expect(el("message")).to_have_text("Select a window first.")
    assert act_count()==before
    submit("Share window")
    expect(el("message")).to_contain_text("Enable Window previews")
    page.evaluate("window.noFocus=false;window.form=true")
    submit("Type London")
    expect(el("message")).to_have_text("Input sent.")
    assert act_count()==before+1
    page.evaluate("window.targets=[['City',180,340]];window.slowFields=2")
    submit("In this website fill City with Hyderabad")
    expect(el("message")).to_contain_text("Verified the draft")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["City","Hyderabad"]
    page.evaluate("window.slowFields=50")
    start=act_count()
    submit("In this website fill City with Jaipur")
    page.wait_for_function("window.slowFields < 50")
    submit("Pause task")
    submit("Actually set Country to India")
    assert act_count()==start
    submit("Actually set City to Pune")
    page.evaluate("window.slowFields=0")
    page.wait_for_function("calls.filter(c=>c[0]==='act').at(-1)[3]==='Pune'")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["City","Pune"]
    assert act_count()==start+2
    expect(el("message")).to_contain_text("Verified the draft")
    print("PASS pending field correction without replay")
    submit("Click the City field then type Jaipur")
    expect(el("message")).to_contain_text("Verified the draft")
    page.wait_for_function("calls.filter(c=>c[0]==='act').at(-1)[3]==='Jaipur'")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["City","Jaipur"]
    print("PASS named field click and literal input routed through verified draft")
    page.evaluate("window.targets=[['Search box',180,340]]")
    submit("In this app search for Red and Blue")
    expect(el("message")).to_contain_text("Verified the draft")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["Search box","Red and Blue"]
    before=act_count()
    page.evaluate("window.targets=[['Search',180,340],['Search box',190,350]]")
    submit("In this app look up Ambiguous")
    expect(el("message")).to_contain_text("Choose one visible")
    assert act_count()==before
    page.evaluate("window.targets=[['City',180,340]]")
    print("PASS verified in-app search and ambiguous alias refusal")
    page.evaluate("window.targets=[['Library',140,180],['Search box',180,340]]")
    submit("In this app tap Library then search for Red and Blue")
    expect(el("message")).to_contain_text("Verified the draft")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-3).map(c=>c[3])")==["Library","Search box","Red and Blue"]
    page.evaluate("window.targets=[['City',180,340]]")
    page.evaluate("window.targets=[['Filters',140,180],['City',180,340]]")
    before=act_count()
    el("command").fill("In this website tap Filters then type Pune into City")
    expect(el("composer")).to_have_attribute("data-steps","2")
    assert act_count()==before
    el("command").fill("In this website tap Filters then type Jaipur into City")
    assert act_count()==before
    expect(el("composer")).to_have_attribute("data-steps","2")
    assert act_count()==before
    el("command").press("Enter")
    expect(el("message")).to_contain_text("Verified the draft")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-3).map(c=>c[3])")==["Filters","City","Jaipur"]
    page.evaluate("window.targets=[['City',180,340]]")
    before=act_count()
    page.evaluate("window.targets=[];setTimeout(()=>window.targets=[['Filters',140,180],['City',180,340]],500)")
    submit("In this website wait for Filters then tap it and set City to Pune")
    expect(el("message")).to_contain_text("Verified the draft",timeout=10000)
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1)[3]")=="Pune"
    assert act_count()==before+3
    page.evaluate("window.targets=[['Library',140,180],['Library',150,200],['Search',180,340]]")
    submit("In this app go to Library and find Blue")
    expect(el("message")).to_contain_text("Choose one visible")
    assert act_count()==before+3
    page.evaluate("window.targets=[['City',180,340]]")
    print("PASS delayed control, ambiguous control and verified drafts")
    before=act_count()
    page.evaluate("window.form=false")
    submit("Fill City with London")
    expect(el("message")).to_contain_text("Nothing entered")
    assert act_count()==before+1
    page.evaluate("window.form=true;window.targets=[['City',180,340],['City',210,350]]")
    submit("Fill City with London")
    expect(el("message")).to_contain_text("Choose one visible")
    assert act_count()==before+1
    page.evaluate("window.targets=null")
    baseline=page.evaluate("calls.filter(c=>['act','assistant'].includes(c[0])).length")
    submit("Remember my project is Maple")
    expect(el("message")).to_contain_text("Remembered on this PC")
    submit("Recall project")
    expect(el("message")).to_contain_text("project · Maple")
    submit("Add task open Calculator")
    submit("Next task")
    expect(el("message")).to_have_text("open calculator")
    submit("Finish task open Calculator")
    submit("Next task")
    expect(el("message")).to_have_text("No open tasks.")
    assert page.evaluate("calls.filter(c=>['act','assistant'].includes(c[0])).length")==baseline
    page.evaluate("window.targets=[['First name',180,250],['City',180,340]]")
    submit("Fill form first name Ada, city London, don't submit")
    expect(el("message")).to_have_text("Verified 2 fields. Nothing submitted.")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-4).map(c=>c[3])")==["First name","Ada","City","London"]
    before=act_count()
    submit("Fill form first name Ada, country UK")
    expect(el("message")).to_contain_text("Show one visible field")
    assert act_count()==before
    page.evaluate("window.targets=null")
    submit("Nyx live")
    expect(el("message")).to_contain_text("Live microphone and screen")
    el("cancel").click()
    assert act_count()==before
    submit("Nyx: compare the visible prices")
    expect(el("message")).to_contain_text("Task and screen")
    assert act_count()==before
    el("approve").click()
    expect(el("message")).to_contain_text("External check")
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2)")==["nyx","live: compare the visible prices","text","off"]
    page.evaluate("window.noNyx=true")
    before=act_count()
    submit("Nyx: scroll down")
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length>n",arg=before)
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1)[2]") == "scroll"
    submit("Nyx: compare the visible prices")
    expect(el("choices").get_by_text("Use Assist me")).to_be_visible()
    assert act_count()==before+1
    page.evaluate("window.noNyx=false")
    submit("Change the background color to blue")
    assert page.evaluate("calls.some(c=>c.join('|')==='caption|background|blue')")
    submit("Create a folder called Sketches in Documents")
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2,5)") == ["folder","Sketches","documents"]
    before=act_count()
    page.evaluate("window.finish=null;window.hold=true;window.answer={command:'open calculator'}")
    submit("Help me calculate")
    page.wait_for_function("()=>!!window.finish")
    page.evaluate("signal('takeover','-5')")
    expect(el("label")).to_have_text("Thinking")
    page.evaluate("signal('takeover',calls.filter(c=>c[0]==='taskGuard'&&c[1]==='begin').at(-1)[2]);window.hold=false;finish()")
    expect(el("message")).to_contain_text("Manual input")
    assert act_count()==before
    el("gear").click()
    page.evaluate("document.querySelector('#pace').value='Deliberate'")
    el("done").click()
    # Simulate loss of focus during the delay in a single browser turn.
    # A slow remote Playwright round trip may exceed the entire delay.
    page.evaluate("""async () => {
      for(let i=0;i<20;i++){
        const field=document.getElementById('command')
        field.value='Open Calculator then maximize'
        document.getElementById('composer').requestSubmit()
        await Promise.resolve()
        if(document.getElementById('label').textContent!=='Working')throw Error('not working')
        signal('focus','')
      }
    }""")
    page.wait_for_timeout(520)
    assert act_count()==before
    el("gear").click()
    page.evaluate("document.querySelector('#pace').value='Fast'")
    el("done").click()
    el("mic").click()
    page.evaluate("signal('micReady','shared')")
    def heard(phrase):
        page.evaluate("async s=>await signal('heard',s)",phrase)
    def sent():
        return page.evaluate("calls.filter(c=>c[0]==='act').at(-1)[3]")
    heard("Open, what's app please.")
    expect(el("approve")).to_be_visible()
    el("approve").click()
    assert sent()=="WhatsApp Desktop"
    heard("Open Telegran")
    expect(el("approve")).to_be_visible()
    el("approve").click()
    assert sent()=="Telegram Desktop"
    heard("Open Studio")
    expect(el("choices").locator("button")).to_have_count(2)
    heard("Second one")
    assert sent()=="Studio Pro"
    heard("Open You Tube.")
    assert sent()=="youtube"
    heard("In calculator add 7 + 6.")
    expect(el("message")).to_contain_text("Verified in Calculator")
    heard("Open YouTube and search for red pandas")
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2,5)")==["site","red pandas","youtube"]
    heard("In Telegran scroll down")
    expect(el("approve")).to_be_visible()
    el("approve").click()
    expect(el("message")).to_contain_text("Dispatched 2 steps")
    assert page.evaluate("calls.filter(c=>c[0]==='act').slice(-2).map(c=>c[3])")==["Telegram Desktop","down"]
    heard("Open Calculator")
    assert sent()=="calculator"
    before=act_count()
    page.evaluate("signal('unclear','');signal('transient','');signal('uncertain','Open Calculator')")
    assert act_count()==before
    for event,words in [('uncertain','Click Pay'),('uncertain','Click Pay'),('uncertain','open terminal'),
                        ('uncertain','Open Calculator then send'),('draftChanged','Open Calculator'),
                        ('rejected','Open Calculator'),('partial','Open Calculator'),('unclear','')]:
        page.evaluate("([k,w])=>signal(k,w)",[event,words])
        assert act_count()==before
        expect(el("choices").locator("button")).to_have_count(0)
        expect(el("command")).to_have_value("")
    # A retry keeps listening. Exercise the visible Stop control to type.
    expect(el("mic")).to_have_accessible_name("Stop listening")
    el("mic").click()
    expect(el("command")).to_be_visible()
    print("PASS exact voice shortcut, stale focus, rejected speech and manual fallback")
    page.evaluate("window.targets=[['Search',240,270],['Pay',200,260]]")
    submit("Click Serach")
    expect(el("message")).to_have_text("Input sent.")
    assert sent()=="Search"
    before=act_count()
    # Run the packaged panel against an in-memory Realtime peer. No audio,
    # paid API access, user account or network is needed.
    page.evaluate("""() => {
      window.WebSocket=class {
        constructor(){ window.peer=this; this.readyState=1; this.bufferedAmount=0; this.sent=[] }
        send(value){ this.sent.push(JSON.parse(value)) }
        close(){ this.readyState=3 }
        emit(type,body={}){ this.onmessage?.({data:JSON.stringify({type,...body})}) }
        say(id,command){
          this.emit('input_audio_buffer.speech_started',{item_id:id})
          this.emit('input_audio_buffer.committed',{item_id:id})
          this.emit('conversation.item.input_audio_transcription.completed',{item_id:id,transcript:command})
          const output=[{type:'function_call',call_id:id,name:'control',arguments:JSON.stringify({command})}]
          this.emit('response.done',{response:{metadata:{utterance:id},output,status:'completed'}})
        }
      }
      window.noFocus=false
      window.targets=[['Pay',300,300]]
    }""")
    el("gear").click()
    page.evaluate("""() => {
      document.querySelector('#temporary').value='ek_dummy_session'
      document.querySelector('#pace').value='Fast'
    }""")
    el("done").click()
    el("mic").click()
    assert page.evaluate("!calls.some(c=>c.includes('realtime'))")
    page.evaluate("peer.emit('session.created');peer.emit('session.updated')")
    assert page.evaluate("calls.some(c=>c[0]==='mic'&&c[2]==='realtime')")
    assert page.evaluate("!JSON.stringify(calls).includes('ek_dummy_session')&&!document.querySelector('#temporary').value")
    page.evaluate("signal('micReady','shared');signal('realtimePCM','A'.repeat(2560))")
    assert page.evaluate("peer.sent.at(-1).type==='input_audio_buffer.append'")
    page.evaluate("peer.say('first','Open Calculator')")
    expect(el('message')).to_contain_text("Opening calculator")
    page.evaluate("peer.say('second','Click Pay')")
    expect(el('approve')).to_be_visible()
    assert act_count()==before+1
    page.evaluate("peer.say('third','Stop')")
    expect(el('approve')).to_be_hidden()
    assert page.evaluate("peer.readyState===3")
    assert act_count()==before+1
    page.goto(panel + "?returning")
    expect(el("bar")).to_be_visible()
    expect(el("details")).to_be_hidden()
    el("gear").click()
    expect(el("notice")).to_have_text("Local commands are ready.")
    assert page.evaluate("!calls.some(c=>['account','planUsage','assistant'].includes(c[0]))")
    el("sample").click()
    assert page.evaluate("calls.at(-1)[2]==='sample'")
    page.evaluate("signal('check:sample','')")
    expect(el("sample")).to_have_text("Record & replay 3s")
    el("practice").click()
    for phrase in ["Open Calculator","Open Notepad","Scroll down","Scroll up","Show grid","Snap left","Snap right","New tab","Zoom in","Stop listening"]:
        expect(el("score")).to_contain_text(phrase)
        page.evaluate("s=>signal('check:heard',s)", phrase)
    expect(el("score")).to_have_text("10 / 10 matched")
    assert act_count()==0 and not page.evaluate("window.last")
    el("share").check()
    el("done").click()
    page.evaluate("""() => {
      const orig=hostBridge
      window.hostBridge=async raw=>{
        const [,op,arg]=raw.split('|').map(decodeURIComponent)
        if(op==='assistant' && JSON.parse(arg).Desktop){
          const q=window.last=JSON.parse(arg)
          if(window.waitPlan)await new Promise(resolve=>window.continueTask=resolve)
          const n=q.History.length
          if(n)return JSON.stringify({Answer:'Checked updated controls'})
          return JSON.stringify({Call:{name:'click',namespace:'desktop',arguments:JSON.stringify({value:'s0e0'}),call_id:'call_a'}})
        }
        return orig(raw)
      }
    }""")
    submit("Guide me to Edit")
    expect(el("label")).to_have_text("Guide")
    assert act_count()==0
    page.evaluate("window.targets=[['Send',500,350]]")
    submit("Assist me click Send")
    expect(el("approve")).to_be_visible()
    assert act_count()==0
    el("cancel").click()
    assert act_count()==0
    page.evaluate("window.targets=null")
    submit("Assist me click Edit")
    expect(el("approve")).to_be_hidden()
    expect(el("message")).to_have_text("Checked updated controls")
    assert act_count()==1
    assert page.evaluate("last.History[0].Call.call_id==='call_a' && JSON.parse(last.History[0].Output).controls[0].id==='s1e0'")
    page.evaluate("window.waitPlan=true")
    submit("Assist me click Edit")
    page.wait_for_function("()=>!!window.continueTask")
    page.evaluate("window.changed=true;continueTask()")
    expect(el("message")).to_contain_text("Window changed")
    assert act_count()==1
    el("gear").click()
    expect(el("journal")).to_contain_text("click · sent")
    assert "Edit" not in el("journal").text_content()
    el("done").click()
    page.evaluate("window.changed=false;window.product=816;window.blank=true;window.waitPlan=false")
    for i in range(5):
        submit("In Calculator multiply forty-eight by seventeen")
        expect(el("message")).to_contain_text("816 · Verified in Calculator")
        assert page.evaluate("calls.filter(c=>c[2]==='calcKey').slice(-7).map(c=>c[3]).join('')")== "C48*17="
        submit("Open Notes and type Pick up milk")
        expect(el("message")).to_have_text("Dispatched 2 steps.")
        assert page.evaluate("calls.filter(c=>c[0]==='emptyNote').at(-1)[2]==='Pick up milk'")
        assert page.evaluate("calls.filter(c=>c[0]==='writeEmptyNote').length")==i+1
        submit("Open wikipedia.org, search for Ada Lovelace")
        expect(el("message")).to_contain_text("Verified the search URL on wikipedia")
        assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2,5)")==["site","Ada Lovelace","wikipedia"]
    submit("Remember routine study as open Notepad then snap left")
    expect(el("message")).to_contain_text("Saved on this PC")
    submit("Run routine study")
    expect(el("message")).to_have_text("Dispatched 2 steps.")
    submit("Show routine study")
    expect(el("message")).to_contain_text("open notepad")
    submit("Forget routine study")
    expect(el("message")).to_contain_text("Forgot")
    submit("Run routine study")
    expect(el("message")).to_contain_text("No matching routine")
    page.evaluate("window.targets=[['First page',500,300]]")
    before=act_count()
    submit("Scroll down until you see Downloads")
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length>n",arg=before)
    page.evaluate("window.targets=[['Downloads',500,440]]")
    expect(el("label")).to_have_text("Guide")
    assert act_count()==before+1
    assert page.evaluate("calls.filter(c=>c[0]==='mark').at(-1)[2]==='point'")
    # Replan exactly once when a control moves. The first call must not run.
    page.evaluate("""() => {
      const orig=window.hostBridge
      window.targets=[['Search',300,210]]
      window.hostBridge=async raw=>{
        const [,op,arg]=raw.split('|').map(decodeURIComponent)
        if(op!=='assistant'||!JSON.parse(arg).Desktop)return orig(raw)
        const q=window.replan=JSON.parse(arg)
        const n=q.History.length
        if(n===2)return JSON.stringify({Answer:'Checked the new target'})
        if(!n)window.targets=[['Search',440,200]]
        return JSON.stringify({Call:{name:'click',namespace:'desktop',arguments:JSON.stringify({value:'s'+n+'e0'}),call_id:'new_'+n}})
      }
    }""")
    before=act_count()
    submit("Assist me click Search")
    expect(el("message")).to_have_text("Checked the new target")
    assert act_count()==before+1
    assert page.evaluate("JSON.parse(replan.History[0].Output).status.startsWith('not sent') && calls.filter(c=>c[0]==='act').at(-1)[4]==='440'")
    # No movement on a stagnant page. Stop after the first scroll.
    before=act_count()
    submit("Scroll to Downloads")
    expect(el("message")).to_contain_text("No further visible change")
    assert act_count()==before+1
    before=act_count()
    submit("Scroll to Downloads")
    page.wait_for_function("n=>calls.filter(c=>c[0]==='act').length>n",arg=before)
    el("cancel").click()
    page.evaluate("window.targets=[['Downloads',100,200]]")
    page.wait_for_timeout(400)
    assert act_count()==before+1 and not el("approve").is_visible()
    submit("Drag from cell 32 to cell 39")
    expect(el("message")).to_have_text("Input sent.")
    assert page.evaluate("calls.filter(c=>c[0]==='act').at(-1).slice(2,8).join('|')")== "paintDrag|cell 32 to cell 39|150|583|850|583"
    assert act_count()==before+2
    print("PASS drag dispatch and interrupted preview on the simulated bridge")
    print("PASS stale observation recovery, unchanged screen and interrupted search")
    print("PASS local routine save/run/forget and scroll to label")
    print("PASS five simulated dispatches each for Calculator, Notepad and Wikipedia")
    print("PASS ten diagnostic phrases, assisted review, guide, call history, target change and log privacy")
    page.goto((root / "dist/Windows/panel.html").as_uri()+"?returning")
    submit("In Calculator add 7+6")
    expect(el("message")).to_contain_text("Verified in Calculator")
    before = act_count()
    submit("Repeat answer")
    expect(el("cancel")).to_have_text("Stop reading")
    assert "13" in page.evaluate("calls.filter(c=>c[0]==='say').at(-1)[1]")
    el("cancel").click()
    assert act_count()==before and page.evaluate("calls.some(c=>c[0]==='stop')")
    submit("Say that again")
    expect(el("cancel")).to_have_text("Stop reading")
    page.evaluate("signal('quiet','')")
    expect(el("cancel")).to_have_text("Dismiss")
    assert act_count()==before
    page.evaluate("signal('holdVoice','')")
    assert page.evaluate("calls.filter(c=>c[0]==='mic').at(-1)[2]==='hold'")
    page.evaluate("signal('releaseVoice','')")
    expect(el("message")).to_contain_text("Hold Ctrl")
    page.evaluate("""() => {
      document.getElementById('interrupt').checked=true
      document.getElementById('continuous').checked=true
      document.getElementById('mic').click()
      signal('micReady','')
      signal('heard','Repeat answer')
    }""")
    expect(el("cancel")).to_have_text("Stop reading")
    page.evaluate("signal('soundStart','');signal('heard','Open Calculator')")
    expect(el("heard")).to_contain_text("Interrupted")
    expect(el("choices").locator("button")).to_have_count(0)
    assert page.evaluate("calls.filter(c=>c[0]==='say').at(-1)[1]===''")
    assert act_count()==before
    page.evaluate("signal('stop','')")
    page.evaluate("""() => {
      document.getElementById('duplex').checked=true
      document.getElementById('mic').click()
      signal('micReady','shared')
      signal('heard','Repeat answer')
    }""")
    expect(el("cancel")).to_have_text("Stop reading")
    assert page.evaluate("calls.filter(c=>c[0]==='say').at(-1)[3]==='duplex'")
    page.evaluate("signal('soundStart','');signal('heard','Open Calculator')")
    expect(el("heard")).to_contain_text("Interrupted")
    expect(el("choices").locator("button")).to_have_count(0)
    assert act_count()==before
    page.evaluate("signal('stop','')")
    page.evaluate("""() => {
      const duplex=document.getElementById('duplex')
      duplex.checked=true
      duplex.dispatchEvent(new Event('change'))
      document.getElementById('mic').click()
      signal('micReady','shared')
      signal('heard','Repeat answer')
    }""")
    expect(el("cancel")).to_have_text("Stop reading")
    page.evaluate("signal('soundStart','');signal('heard','Hey SkyGlide, open Paint')")
    expect(el("message")).to_contain_text("paint is in front")
    assert act_count()==before+1
    page.evaluate("signal('stop','')")
    print("PASS duplex interruption, echo rejection and verified launch reply")
    print("PASS hold / release and no automatic execution of playback overlap")
    print("PASS one-shot repeat, stop, finish and no repeat dispatch")
    page.goto(panel + "?returning")
    expect(el("bar")).to_be_visible()
    expect(el("details")).to_be_hidden()
    before = act_count()
    page.evaluate("window.targets=[]")
    submit("Watch for Downloads")
    expect(el("label")).to_have_text("Watching")
    page.evaluate("window.targets=[['Downloads',500,300]]")
    expect(el("label")).to_have_text("Guide")
    page.evaluate("window.targets=[['Downloads',600,350]]")
    submit("Highlight that")
    expect(el("label")).to_have_text("Guide")
    assert page.evaluate("calls.filter(c=>c[0]==='mark').at(-1).slice(2,6)") == ["point","Downloads","600","350"]
    page.evaluate("window.targets=[]")
    submit("Wait for Downloads")
    expect(el("label")).to_have_text("Watching")
    el("cancel").click()
    expect(el("details")).to_be_hidden()
    page.evaluate("window.targets=[['Downloads',500,300]]")
    submit("When I say study mode, open Notepad then snap left")
    expect(el("message")).to_contain_text("Saved")
    submit("Preview study mode")
    expect(el("message")).to_have_text("open notepad → snap left")
    assert act_count() == before
    submit("Study mode")
    expect(el("message")).to_have_text("Dispatched 2 steps.")
    submit("Remove study mode")
    expect(el("message")).to_contain_text("Forgot")
    assert page.evaluate("calls.filter(c=>c[0]==='mark' && c[2]==='point').length") == 2
    print("PASS live guides, fresh coordinates, cancellation and voice modes")
    page.goto(panel+"?returning")
    el("gear").click()
    expect(el("useProvider")).not_to_be_checked()
    el("providers").click()
    page.wait_for_function("()=>calls.some(c=>c[0]==='preferences')")
    el("useProvider").check()
    el("done").click()
    submit("What is the capital of France?")
    expect(el("message")).to_contain_text("Paris")
    assert page.evaluate("""()=>{
      const msgs=calls.filter(c=>c[0]==='chat'), req=JSON.parse(msgs[0][3])
      return msgs.length===1 && msgs[0][1]==='local' && !msgs[0][2] &&
       req.model==='example:3b' && JSON.parse(req.messages[1].content).labels.length===0 &&
       !window.last && !calls.some(c=>c[0]==='act')
    }""")
    page.evaluate("signal('configured',{provider:'studio',model:'next'})")
    el("gear").click()
    expect(el("useProvider")).not_to_be_checked()
    expect(el("providerStatus")).to_contain_text("LM Studio")
    print("PASS provider selection, text-only request and session reset")
    el("done").click()
    before=act_count()
    submit("Check Nyx")
    expect(el("nyxStatus")).to_contain_text("files detected")
    el("done").click()
    submit("Check LiquidLilly server")
    expect(el("liquidStatus")).to_contain_text("Call page detected")
    assert act_count()==before and not page.evaluate("calls.some(c=>c[0]==='liquidCall')")
    el("done").click()
    submit("/settings")
    expect(el("settings")).to_be_visible()
    # A matching name alone cannot authorize a different recording endpoint.
    page.evaluate("window.testInputs=[['{fixture}','Headset']];signal('inputsChanged','')")
    el("devices").select_option("{fixture}:Headset")
    el("continuous").check()
    el("done").click()
    el("mic").click()
    page.evaluate("window.testInputs=[['{other}','Headset']];signal('micRetry','Selected microphone unavailable.')")
    expect(el("message")).to_contain_text("Waiting for the same input")
    page.wait_for_timeout(1050)
    assert page.evaluate("calls.filter(x=>x[0]==='mic').at(-1)[1]==='off'")
    page.evaluate("window.testInputs=[['{fixture}','Headset']]")
    page.wait_for_function("()=>calls.filter(x=>x[0]==='mic').at(-1)[1]==='on'",timeout=5000)
    page.evaluate("signal('micRetry','Headset unplugged')")
    el("cancel").click()
    page.wait_for_timeout(950)
    assert page.evaluate("calls.filter(x=>x[0]==='mic').at(-1)[1]==='off'")
    print("PASS reconnect only to the original endpoint and never after Stop")
    # Exercise the same loopback page without giving it a real key or network access.
    from urllib.parse import unquote
    settings = browser.new_page(viewport=dict(width=376,height=720))
    settings.on("pageerror",lambda e: errors.append(str(e)))
    requests=[]
    def control(route):
        req=route.request
        if req.url=="http://127.0.0.1:8675/":
            return route.fulfill(path=root/"ui/providers.html",content_type="text/html; charset=utf-8")
        if not req.url.endswith("/settings"): return route.abort()
        assert req.headers["x-glide"]=="test"
        fields=[unquote(x) for x in req.post_data.split("|")]
        requests.append(fields)
        if fields[0] in ("hardware","install"):
            return route.fulfill(json={"ram":8,"model":"qwen2.5vl:3b","state":2 if fields[0]=="install" else 0})
        return route.fulfill(json={"provider":"basic","flags":"000000","model":"","hasKey":False})
    settings.route("**/*",control)
    settings.goto("http://127.0.0.1:8675/#test")
    settings.locator("#provider").select_option("gemini")
    expect(settings.locator("#model")).to_have_value("gemini-3.5-flash-lite")
    settings.locator("#model").fill("gemini-4-live")
    settings.locator("#test").click()
    expect(settings.locator("#status")).to_contain_text("Gemini text model")
    assert len(requests)==1
    settings.locator("#provider").select_option("cloud")
    settings.locator("#key").fill("fixture")
    settings.locator("#provider").select_option("local")
    expect(settings.locator("#key")).to_have_value("")
    settings.locator("#suggest").click()
    expect(settings.locator("#pull")).to_be_visible()
    assert [r[0] for r in requests]==["read","hardware"]
    settings.locator("#pull").click()
    expect(settings.locator("#status")).to_contain_text("Installed")
    settings.locator("#save").click()
    expect(settings.locator("#status")).to_contain_text("Saved")
    assert requests[-2:]==[["install","qwen2.5vl:3b"],["save","local","qwen2.5vl:3b","000000","","keep"]]
    assert not settings.evaluate("location.hash")
    for provider in ["router","deepseek","custom"]:
        settings.locator("#provider").select_option(provider)
        if provider=="custom":
            settings.locator("#server").fill("https://example.org/v1")
        settings.locator("#key").fill("ephemeral")
        settings.locator("#model").fill("example/vision" if provider=="router" else "example")
        settings.locator("#save").click()
        expect(settings.locator("#fields")).to_be_enabled()
        assert requests[-1][1]==("https://example.org/v1" if provider=="custom" else provider)
        assert requests[-1][4]=="ephemeral"
    settings.locator("#provider").select_option("custom")
    settings.locator("#key").fill("ephemeral")
    settings.locator("#server").fill("http://127.0.0.1:8000/v1")
    expect(settings.locator("#key")).to_have_value("")
    expect(settings.locator("#credentials")).to_be_hidden()
    print("PASS custom endpoint and provider key isolation")
    print("PASS local model recommendation, explicit download and credential clearing")
    page.goto(panel + "?returning")
    expect(el("command")).to_be_visible()
    submit("Pair phone")
    page.evaluate("signal('link','confirm|356192')")
    expect(el("message")).to_contain_text('356192')
    el("approve").click()
    assert page.evaluate("calls.some(c=>c[0]==='link'&&c[1]==='accept')")
    page.evaluate("signal('link','linked');signal('link','pc|1|notepad')")
    expect(el("approve")).to_be_visible()
    assert not page.evaluate("calls.some(c=>c[0]==='link'&&c[1]==='open')")
    el("cancel").click()
    page.evaluate("signal('link','launch|1|notepad');signal('link','pc|2|cmd')")
    assert not page.evaluate("calls.some(c=>c[0]==='link'&&c[1]==='open')")
    submit("On my phone, open Spotify")
    expect(el('message')).to_contain_text("Spotify")
    assert page.evaluate("calls.some(c=>c[0]==='link'&&c[1].toLowerCase()==='phone|spotify')")
    page.evaluate("signal('link','result|verified')")
    expect(el('message')).to_contain_text('Verified')
    page.evaluate("signal('link','pc|3|calculator')")
    el("approve").click()
    page.wait_for_function("()=>calls.some(c=>c[0]==='link'&&c[1]==='allow|3')",timeout=6500)
    page.evaluate("signal('link','launch|3|calculator')")
    page.wait_for_function("()=>calls.some(c=>c[0]==='link'&&c[1]==='verified|3')")
    page.evaluate("signal('stop','');signal('link','launch|3|calculator')")
    assert page.evaluate("calls.filter(c=>c[0]==='link'&&c[1]==='open').length===1")
    print("PASS paired approvals, cancellation, stale grants, verified PC and phone receipts")
    assert not errors, errors
    browser.close()
    print("PASS onboarding, speech profiles, multi-step plans, target checks, approval, cancellation, stale replies, labels, local mode")
