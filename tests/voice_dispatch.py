"""Exercise the shipped document without an account or hardware. No transcript logging."""
from pathlib import Path
import time, os, subprocess, statistics, sys
from playwright.sync_api import sync_playwright

root=Path(__file__).resolve().parents[1]
subprocess.run([sys.executable,'windows/build.py','--ui'],cwd=root,check=True)
with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.getenv('CHROME'))
    p=b.new_page()
    p.set_default_timeout(4000)
    p.add_init_script("""window.trace=[];window.hold=false
    window.captures=0;window.cloudCalls=0
    window.hostBridge=async raw=>{
      const [,op,arg,kind,val]=raw.split('|').map(decodeURIComponent)
      if(op==='stop' && window.stopStart!=null){
        stopTimes.push(performance.now()-stopStart)
        window.stopStart=null
      }
      if(op==='arm'&&window.pauseArm)await new Promise(done=>window.finishArm=done)
      if(op==='mic'&&arg!=='off')captures++
      if(op==='account'||(op==='look'&&arg==='image'))cloudCalls++
      if(op==='sketch'){window.sketchRequest=JSON.parse(kind);return true}
      if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true}})
      if(op==='onboarding')return false
      if(op==='browserTabs')return {titles:window.names,current:1}
      if(op==='browserResults')return window.wrongBrowser?'8:9':'7:8'
      if(op==='look')return {browser:!!window.names,id:1,windowId:'7',pid:8,title:window.fixtureTitle||'Example',labels:[['Pay',120,240],['Allow',160,200],['Issues',270,300],['Search',300,400],['Send',400,400]]}
      if(op==='emptyNote'){window.literal=kind;return window.empty?12:0}
      if(op==='writeEmptyNote'){
        window.written=arg
        if(window.trialNote){
          if(arg!=='12'||window.trialNote.writes++)throw Error('Invalid or repeated draft')
          window.trialNote.value=window.literal
          return 'verifiedField'
        }
        return true
      }
      if(op==='launched'&&arg==='notepad'&&window.changed)return '55:6'
      if(op==='launched')return hold?false:'7:8'
      if(op==='placed')return true
      if(op==='destination')return {id:'7:8',title:window.privateWindow?'Inbox - Outlook':'Atlas'}
      if(op==='act'||op==='mark'||op==='account'||op==='timer')trace.push([op,kind,val,performance.now()])
      return true
    }""")
    p.goto((root/'dist/Windows/panel.html').as_uri())
    assert p.evaluate("captures===0&&cloudCalls===0")
    p.click('#mic')
    p.evaluate("signal('micReady','')")
    p.evaluate("signal('routeChanged','')")
    assert p.evaluate("captures===2")
    p.evaluate("signal('micReady','')")
    p.evaluate("signal('timeout','Open Calculator')")
    deadline=time.monotonic()+4
    while not p.evaluate("captures===3"):
        assert time.monotonic()<deadline,"continuous capture did not restart"
        p.wait_for_timeout(25)
    assert p.evaluate("!trace.some(x=>x[0]==='act') && cloudCalls===0")
    p.evaluate("signal('micReady','')")
    print("PASS timeout discarded and continuous microphone reopened")
    def say(words):
        return p.evaluate("async w=>{const start=performance.now();await signal('heard',w);return performance.now()-start}",words)
    def steps():
        return p.evaluate("trace.filter(x=>x[0]==='act').map(x=>x[2])")
    def wait_steps(count):
        end=time.monotonic()+4
        while len(steps())<count:
            assert time.monotonic()<end,steps()
            p.wait_for_timeout(15)
    def reset():
        p.evaluate("window.trace=[];if(!document.querySelector('#approve').hidden)document.querySelector('#cancel').click()")
    def reviewing():
        return p.is_visible('#approve')
    def check_wake(event,words):
        p.evaluate("([event,words])=>signal(event,words)",[event,words])
        assert p.inner_text("#heard")=="Listening · what do you need?",words
        assert not steps() and not reviewing()
    for phrase in ("Hey Glide.","Hey Sky Glide!","Hey SkyGlide"):
        check_wake("heard",phrase)
        check_wake("uncertain",phrase)
    print("PASS standalone English wake aliases give feedback only")
    for phrase in ['Sketch a cat','Draw a system architecture with client then api then database']:
        p.evaluate('window.sketchRequest=null')
        say(phrase)
        assert p.evaluate('window.sketchRequest?.goal?.toLowerCase()')==phrase.lower(),p.evaluate('window.sketchRequest')
        assert not steps() and not reviewing() and not p.evaluate("cloudCalls")
        p.evaluate("signal('stop','')")
        if not p.evaluate("document.querySelector('#bar').classList.contains('listening')"):
            p.click("#mic")
            p.evaluate("signal('micReady','')")
    p.evaluate("window.fixtureTitle='Inbox - Outlook';window.sketchRequest=null")
    say('Sketch a cat')
    assert not p.evaluate('window.sketchRequest')
    p.evaluate("window.fixtureTitle=''")
    say("Draw freehand")
    assert steps()==["freehand"],steps()
    reset()
    say("Draw a flowchart Plan then Review then Ship")
    assert steps()==["flowchart Plan then Review then Ship"],steps()
    reset()
    say("Play twenty forty eight")
    assert steps()==["2048"] and not reviewing(),steps()
    reset()
    say("Play rain sounds on YouTube")
    assert steps()==["rain sounds"] and not reviewing(),steps()
    reset()
    chain='Open Calculator then snap left then open Notepad then snap right'
    reset()
    p.evaluate("signal('uncertain','పైకి స్క్రోల్ చేయండి')")
    assert not steps() and not reviewing()
    p.get_by_text("Edit suggestion",exact=True).click()
    assert p.input_value('#command')=='scroll up' and not steps()
    p.fill('#command','')
    p.click('#mic')
    p.evaluate("signal('micReady','');signal('uncertain','Open Calculator')")
    p.get_by_text("Edit suggestion",exact=True).wait_for()
    p.evaluate("signal('soundStart','')")
    assert not p.get_by_text("Edit suggestion",exact=True).is_visible()
    print('PASS uncertain local shortcuts stay editable and expire on new speech')
    assert not steps() and not reviewing()
    reset()
    p.evaluate("signal('uncertain','Click Send')")
    say('[music]')
    say('snap right, snap right, snap right, snap right')
    say('open calculator, open calculator, open calculator')
    assert not steps() and not reviewing()
    say('type password test')
    assert not steps() and not reviewing() and p.evaluate("cloudCalls===0")
    say(chain)
    assert steps()==['calculator','snap left','notepad','snap right'] and not reviewing()
    reset()
    say('Hey, Sky Glide. Please, open Calculator. Then, snap left, after that, open Notepad. Then, snap right.')
    assert steps()==['calculator','snap left','notepad','snap right'],(steps(),p.inner_text('#message'))
    request='Open Chrome. Then, go to GitHub, then open Notepad then type Review issues. Then, close tab.'
    for empty,changed in [(False,False),(True,True),(True,False)]:
        reset()
        p.evaluate("([empty,changed])=>{window.empty=empty;window.changed=changed;window.written='';window.literal=''}",[empty,changed])
        say(request)
        assert steps()==['chrome','github','notepad'],(steps(),p.inner_text('#message'))
        assert p.evaluate("written")==('12' if empty and not changed else ''),p.inner_text('#message')
        if not changed:
            assert p.evaluate('literal')=='Review issues. Then, close tab.',p.evaluate('literal')
    print("PASS English sentence breaks, browser to blank Notepad, changed-window and occupied-note refusals")
    reset()
    for mode in ('final','typed'):
        if mode=='typed':
            p.evaluate("signal('stop','')")
        for i in range(5):
            reset()
            p.evaluate("window.trialNote={writes:0,value:''}")
            command='Open the notes app and type hello'
            if mode=='typed':
                p.fill('#command',command)
                p.press('#command','Enter')
            else:
                say(command)
            p.get_by_text('Verified the draft in the field. Nothing submitted.',exact=True).wait_for()
            assert p.evaluate("trialNote")=={'writes':1,'value':'hello'}
            assert steps()==['notepad']
        print('PASS',mode,'5/5 Notes controller to simulated blank field')
    p.click('#mic')
    p.evaluate("signal('micReady','')")
    for command in ['Could you please take a note saying Red Pandas',
                    'Open up the notes app. Then, type Red Pandas',
                    'नोट्स में लिखो Red Pandas', 'నోట్స్ లో రాయి Red Pandas']:
        reset()
        p.evaluate("window.trialNote={writes:0,value:''}")
        say(command)
        p.get_by_text('Verified the draft in the field. Nothing submitted.',exact=True).wait_for()
        assert p.evaluate("trialNote")=={'writes':1,'value':'Red Pandas'},command
        assert steps()==['notepad']
    print('PASS spoken draft aliases through controller and blank editor')
    reset()
    p.evaluate('window.trialNote=null')
    samples=[say('scroll down') for i in range(31)]
    print('Final event to completion with fake host, scroll median ms',round(statistics.median(samples),2))
    reset()
    print('Two navigation steps with fake host, ms',round(say('Open Edge then next tab then previous tab'),2))
    reset()
    say("Where's the Search button?")
    marker=p.evaluate("trace.some(x=>x[0]==='mark'&&x[1]==='point')") and not steps()
    reset()
    say('Open Outlook')
    private=reviewing() and not steps()
    reset()
    say('send this email')
    send=reviewing() and not steps()
    reset()
    for title,phrase in [('Outlook Inbox','send this email'),('Settings','Click Allow'),('Checkout','Click Pay')]:
        p.evaluate("s=>window.fixtureTitle=s",title)
        say(phrase)
        assert reviewing() and not steps(),(phrase,steps(),p.inner_text('#message'))
        p.click('#cancel')
        assert not steps() and not reviewing()
        reset()
    p.evaluate("window.fixtureTitle=''")
    print('PASS isolated Outlook, system permission and payment cancellation')
    say(' then '.join(['scroll down']*10))
    long_chain=len(steps())==10
    reset()
    p.evaluate("hold=true;void signal('heard','Open Calculator then snap right then open Notepad then snap right')")
    wait_steps(1)
    p.evaluate("signal('soundStart','')")
    p.evaluate("hold=false")
    p.wait_for_timeout(180)
    assert steps()==['calculator']
    say('Wait, do it on the left')
    p.evaluate('hold=false')
    wait_steps(4)
    steer=steps()==['calculator','snap left','notepad','snap right']
    reset()
    p.click("#mic")
    p.evaluate("hold=true")
    p.fill("#command","Open Calculator then snap right then open Notepad then snap right")
    p.press("#command","Enter")
    wait_steps(1)
    p.fill('#command','Wait, do it on the left')
    p.press('#command','Enter')
    p.evaluate('hold=false')
    wait_steps(4)
    assert steps()==['calculator','snap left','notepad','snap right']
    reset()
    p.click("#mic")
    p.evaluate("signal('micReady','')")
    p.evaluate("signal('partial','open calculator')")
    assert not steps()
    say('Open Paint')
    assert steps()==['paint']
    reset()
    p.evaluate("window.privateWindow=true")
    say('switch to Atlas')
    assert reviewing() and not steps()
    reset()
    p.evaluate("window.privateWindow=false")
    say("Close Calculator")
    assert steps()==['Close window'] and not reviewing()
    for command in ('Open Calculator','Open Notepad','Open Paint','Open Chrome','Open Edge','Open Pictures',
                    'snap left','snap right','center','restore','maximize','minimize','scroll down','scroll up',
                    'next tab','previous tab','new tab','close tab','zoom in','zoom out','volume up','volume down',
                    'close this window','switch to Atlas'):
        reset()
        say(command)
        assert len(steps())==1 and not reviewing(),command
    p.evaluate("window.names=['Example','GitHub - SkyGlide','Outlook Inbox']")
    reset()
    p.evaluate("signal('partial','switch to the first tab then scroll down')")
    assert not steps()
    say('switch to the second tab then scroll up')
    assert steps()==['GitHub - SkyGlide','up']
    reset()
    p.evaluate("signal('partial','switch to tab two then scroll down')")
    assert not steps()
    p.evaluate("window.names[1]='Outlook Inbox'")
    say('switch to tab two then scroll down')
    assert reviewing() and not steps()
    p.evaluate("window.names[1]='GitHub - SkyGlide'")
    for words,expected in [
        ('In Chrome, open a new tab then search GitHub for SkyGlide then click Issues then scroll down',['chrome','new tab','SkyGlide','Issues','down']),
        ('Could you please open up Google Chrome and look up SkyGlide on GitHub',['chrome','SkyGlide']),
        ('Search GitHub for SkyGlide then zoom in',['SkyGlide','zoom in']),
        ('Switch to the GitHub tab then find Releases on this page',['GitHub - SkyGlide','Releases']),
        ('go to tab two',['GitHub - SkyGlide']),
        ('next tab',['GitHub - SkyGlide']),
        ('first tab',['Example'])]:
        reset()
        say(words)
        assert steps()==expected and not reviewing(),(words,steps(),p.inner_text('#message'))
    reset()
    say('list browser tabs')
    assert 'GitHub - SkyGlide' in p.inner_text('#message') and 'Inbox' not in p.inner_text('#message')
    for words in ['last tab','previous tab','switch to the third tab']:
        reset()
        say(words)
        assert reviewing() and not steps(),words
    reset()
    p.evaluate("window.names=['Example','GitHub - SkyGlide','GitHub - Notes']")
    say('switch to the GitHub tab then scroll down')
    assert not steps() and not reviewing()
    reset()
    p.evaluate("hold=true;void signal('heard','Open Edge then switch to the third tab then scroll down')")
    wait_steps(1)
    say('Wait, switch to the first tab')
    p.evaluate("hold=false")
    wait_steps(3)
    assert steps()==['edge','Example','down'],steps()
    reset()
    p.evaluate("window.wrongBrowser=true")
    say('In Edge search GitHub for SkyGlide then click Issues')
    assert steps()==['edge','SkyGlide'] and not reviewing(),steps()
    p.evaluate("window.wrongBrowser=false;window.names=null")
    assert p.evaluate("cloudCalls===0")
    print('PASS scoped search, tab identity, find, ambiguity, private targets, changed browser and no cloud calls')
    # Optional replay of CI's synthesized English speech. No user recordings.
    if len(sys.argv)==2:
        from gemini_panel import check_gemini
        check_gemini(b)
        p.bring_to_front()
        import json
        cases=json.loads(Path(sys.argv[1]).read_text(encoding='utf-8'))
        totals={'exact action':0,'review':0,'point':0,'uncertain':0,'other':0}
        for expected,confidence,actual in cases:
            reset()
            if not p.evaluate("document.querySelector('#bar').classList.contains('listening')"):
                p.click('#mic')
                p.evaluate("signal('micReady','')")
            if expected in ('hey glide','hey sky glide'):
                assert actual.lower().strip().rstrip('!?.').replace('skyglide','sky glide')==expected
                check_wake('heard' if confidence==2 else 'uncertain',actual)
                totals['standalone feedback']=totals.get('standalone feedback',0)+1
                if confidence!=2:totals['uncertain']+=1
                continue
            if confidence!=2:
                p.evaluate("w=>signal('uncertain',w)",actual)
                assert not steps() and not reviewing(),expected
                totals['uncertain']+=1
                continue
            say(actual)
            normalized=actual.lower().strip().rstrip('!?.')
            # The recognizer can spell the wake name as one word. Still require the exact action.
            if expected=='hey sky glide, scroll down' and normalized=='hey skyglide, scroll down':
                assert steps()==['down'] and p.evaluate("trace.some(x=>x[0]==='act'&&x[1]==='scroll')")
                normalized=expected
            if expected=='go to sleep' and normalized==expected:
                assert not steps()
                say('Hey SkyGlide, wake up')
                assert not steps()
            if normalized!=expected:
                assert not steps(),expected
                totals['other']+=1
                continue
            if expected in ('send this email','open outlook'):
                assert reviewing() and not steps()
                totals['review']+=1
            elif expected=='where is the search button':
                assert p.evaluate("trace.some(x=>x[0]==='mark'&&x[1]==='point')") and not steps()
                totals['point']+=1
            elif steps():
                assert len(steps())==1+expected.count(' then '),expected
                totals['exact action']+=1
            else:
                totals['other']+=1
        print('Controller replay of synthetic Windows speech',totals)
        assert len(cases)>=32 and totals['exact action']>=18
    # Cancel a delayed launch repeatedly to catch late actions.
    reset()
    p.evaluate("signal('stop','');window.pauseArm=true")
    p.fill("#command","Open Calculator then snap right")
    p.press("#command","Enter")
    p.wait_for_function("typeof window.finishArm==='function'")
    p.click("#planPause")
    assert p.locator("#planPause").inner_text()=="Resume"
    p.evaluate("window.pauseArm=false;window.finishArm()")
    p.get_by_text("Input cancelled during pause.",exact=False).wait_for()
    assert not steps()
    reset()
    print("PASS pause during arm prevents native input")
    p.click('#mic')
    p.evaluate("signal('micReady','');hold=true;void signal('heard','Open Calculator then snap left')")
    wait_steps(1)
    p.evaluate("signal('partial','Instead open Paint')")
    p.wait_for_timeout(80)
    assert steps()==['calculator']
    say('Instead open Paint')
    p.evaluate('hold=false')
    p.wait_for_timeout(300)
    assert steps()==['calculator','paint'],steps()
    print("PASS final replacement cancels the outstanding launch and drops its remaining input")
    p.evaluate("window.stopTimes=[]")
    for trial in range(20):
        reset()
        if not p.evaluate("document.querySelector('#bar').classList.contains('listening')"):
            p.click('#mic')
            p.evaluate("signal('micReady','')")
        p.evaluate("hold=true;void signal('heard','Open Calculator then snap left')")
        wait_steps(1)
        p.evaluate("window.stopStart=performance.now()")
        if trial % 2:
            p.evaluate("signal('uncertain','Hey Sky Glide, सुनना बंद करो।')")
        else:
            say('stop')
        p.evaluate('hold=false')
        p.wait_for_timeout(170)
        assert steps()==['calculator']
    times=sorted(p.evaluate("stopTimes"))
    assert len(times)==20,times
    print("Controller Stop to bridge ms (includes Playwright round trip), median / p95 / max", round(statistics.median(times),2),round(times[18],2),round(times[-1],2))
    print("PASS 20 delayed launches interrupted by Stop without a later snap")
    assert p.evaluate('cloudCalls===0')
    print('PASS 24 single voice routes, changed partial, typed steering, target review and stop')
    checks={'mark':marker,'private':private,'send':send,'long chain':long_chain,'steer':steer}
    print(checks)
    b.close()
    assert all(checks.values())
