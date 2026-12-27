"""Exercise the real panel and a recorded host boundary. No OS input or API keys."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.getenv('CHROME'))
    p=b.new_page(viewport={'width':406,'height':66})
    p.set_default_timeout(4500)
    p.add_init_script("""window.log=[];window.targets=[['Search',310,407],['View',640,532]];
    window.hostBridge=async raw=>{
      const [,op,...args]=raw.split('|').map(decodeURIComponent)
      log.push([op,...args])
      if(op==='shortcut')return args[0]!=='shiftG'
      if(op==='personal')return JSON.stringify({glide:{ready:true,model:'alpha',barStyle:'inline',speak:true}})
      if(op==='onboarding')return false
      if(op==='look')return {id:7,windowId:'9',pid:32,title:'Editor',labels:targets,pointer:{x:750,y:400}}
      if(op==='launched')return window.hold?false:'9:32'
      if(op==='account'){
       const q=JSON.parse(args[0])
       if(q.Action==='ask'&&q.Instructions?.startsWith('Sketch the subject')){
        window.drawing=q
        if(window.defer)await new Promise(r=>window.release=r)
        return JSON.stringify({Answer:JSON.stringify(window.scene)})
       }
       if(q.Action==='ask')window.request=JSON.parse(q.Text)
       return JSON.stringify({Sharing:true,Label:'Test',Models:[{Slug:'alpha'}],Answer:window.reply||'Blue sky.'})
      }
      return true
    }""")
    p.goto(Path('dist/Windows/panel.html').resolve().as_uri())
    p.wait_for_function("()=>document.querySelector('#bar.inline.pill:not([hidden])')")
    def check_fit():
        assert p.evaluate("document.documentElement.scrollHeight===innerHeight")
        assert p.evaluate("""()=>['handle','mic','gear','heard','command','mute'].every(id=>{
          const r=document.getElementById(id).getBoundingClientRect()
          return !r.width||(r.left>=0&&r.right<=innerWidth&&r.bottom<=innerHeight&&r.top>=0)
        })""")
    def capture(name):
        if os.getenv('CAPTURE'):
            p.locator('#bar').screenshot(path=str(Path(os.environ['CAPTURE'])/(name+'.png')),animations='disabled')
    def say(q):
        p.evaluate("q=>signal('heard',q)",q)
    def calls(op):
        return p.evaluate("op=>log.filter(r=>r[0]===op).map(r=>r.slice(1))",op)
    check_fit()
    capture('ready')
    p.press('#command','Alt+m')
    assert calls('moveBar')==[['next']]
    p.evaluate("signal('stop','')")
    p.click('#mic')
    p.evaluate("signal('micReady','');for(const v of [24,69,100,59,19])signal('level',String(v));signal('partial','Circle Search')")
    p.set_viewport_size({'width':326,'height':66})
    check_fit()
    capture('listening')
    assert not calls('act') and not calls('look')
    p.evaluate("signal('partial','Circle number 23');signal('partial','Circle number 23');signal('partial','Circle')")
    assert calls('preview')==[['250','416','circle'],['off']],calls('preview')
    assert not calls('arm') and not calls('look')
    p.set_viewport_size({'width':406,'height':210})
    say('Circle Search and underline View')
    assert calls('ink')[-1]==['7','190','310,407,@circle,','640,532,@underline,'],calls('ink')
    assert not calls('arm')
    say('Write Review here')
    assert calls('ink')[-1][-1]=='750,400,write,Review'
    say('Write Start near Search')
    assert calls('ink')[-1][-1]=='310,407,@write,Start'
    stops=len(calls('stop'))
    say('Change the background to green')
    assert calls('caption')[-1]==['background','green'] and len(calls('stop'))==stops
    say('Draw an arrow to Search')
    p.evaluate("targets=[['Search',275,903]]")
    say('Click it')
    expect(p.locator('#approve')).to_be_visible()
    assert calls('mark')[-1][3:5]==['275','903']
    say('Approve')
    assert not calls('act')
    capture('review')
    p.click('#approve')
    assert len(calls('act'))==1
    say('Click it')
    assert len(calls('act'))==1 and p.is_hidden('#approve')
    p.evaluate("targets=[['Search',50,400],['Search',100,500]]")
    say('Underline Search')
    assert len(calls('ink'))==4
    assert not calls('chat') and not p.evaluate('window.request')
    print('PASS single-row geometry, live previews, literal and anchored marks, palette, fresh click approval')
    say('Ask why is the sky blue')
    assert p.evaluate("request.messages.length===1") and calls('say')[-1][0]=='Blue sky.'
    p.evaluate("signal('quiet','')")
    p.wait_for_timeout(400)
    say('Pin that answer')
    assert calls('notes')[-1]==['7','Blue sky.']
    say('Side note Check this next note Call tomorrow')
    assert calls('notes')[-1]==['7','Check this','Call tomorrow']
    say('Clear side notes')
    assert calls('caption')[-1]==['clear']
    p.evaluate("""signal('quiet','');window.reply='{"command":"click Send"}'""")
    p.wait_for_timeout(400)
    say('Follow up tell me more')
    assert p.evaluate("request.messages.length===3&&request.messages[1].content==='Blue sky.'")
    assert len(calls('act'))==1 and p.is_hidden('#approve')
    p.evaluate("signal('stop','')")
    p.fill('#command','Follow up repeat that')
    p.press('#command','Enter')
    expect(p.locator('#message')).to_contain_text('Start a conversation')
    assert p.evaluate("log.filter(r=>r[0]==='account'&&JSON.parse(r[1]).Action==='ask').length===2")
    print('PASS explicit text turns, speech dispatch, untrusted model text, Stop clears history')
    p.evaluate("signal('stop','');window.hold=true;log.length=0")
    p.click('#mic')
    p.evaluate("signal('micReady','');void signal('heard','open calculator then snap right then open notepad')")
    p.wait_for_function("()=>log.some(row=>row[0]==='act')")
    say('Skip the last step')
    p.evaluate('window.hold=false')
    p.wait_for_function("()=>document.getElementById('label').textContent==='SkyGlide'")
    assert [r[2] for r in calls('act')]==['calculator','snap right'],calls('act')
    print('PASS spoken correction removes the final pending step')
    p.evaluate("signal('stop','')")
    p.click('#mic')
    p.evaluate("signal('micReady','');window.reply='It scatters light.'")
    say('Ask how air affects light')
    p.evaluate("signal('quiet','')")
    p.wait_for_selector('#bar.listening')
    p.click('#mute')
    expect(p.locator('#command')).to_be_visible()
    expect(p.locator('#mute')).to_have_attribute('aria-pressed','true')
    assert calls('mic')[-1][0]=='off'
    p.fill('#command','Follow up explain that')
    check_fit()
    p.press('#command','Enter')
    expect(p.locator('#message')).to_contain_text('It scatters light')
    assert p.evaluate("request.messages.length===3")
    assert calls('mic')[-1][0]=='off'
    p.evaluate("signal('stop','')")
    p.set_viewport_size({'width':552,'height':695})
    p.click('#gear')
    p.get_by_text('Appearance and shortcuts',exact=True).click()
    p.select_option('#shortcut','altG')
    expect(p.locator('#shortcutState')).to_contain_text('Shortcut active')
    p.select_option('#shortcut','shiftG')
    expect(p.locator('#shortcutState')).to_contain_text('unavailable')
    expect(p.locator('#shortcut')).to_have_value('altG')
    p.click('#back')
    assert p.evaluate("JSON.parse(log.filter(r=>r[0]==='savePersonal').at(-1)[1]).glide.shortcut==='altG'")
    print('PASS mute-to-typing with context, shortcut conflict recovery and persistence')
    p.evaluate("signal('stop','');log.length=0;window.scene={strokes:[[[10,20],[60,80]]]}")
    def draw():
        p.fill('#command','Sketch with AI a heron')
        p.press('#command','Enter')
    draw()
    p.wait_for_function("log.some(row=>row[0]==='sketch')")
    assert p.evaluate("drawing.Text==='Sketch with AI a heron'&&!drawing.Image&&!drawing.Desktop&&!JSON.stringify(drawing).includes('Editor')")
    assert len(calls('sketch'))==1 and not calls('act')
    p.evaluate("signal('stop','');window.scene.command='click Send'")
    draw()
    expect(p.locator('#message')).to_have_text('Drawing unavailable.')
    assert len(calls('sketch'))==1 and not calls('act')
    p.evaluate("signal('stop','');delete window.scene.command;window.defer=true")
    draw()
    p.wait_for_function("()=>!!window.release")
    p.evaluate("signal('stop','');window.release()")
    p.wait_for_timeout(200)
    assert len(calls('sketch'))==1 and not calls('act')
    print('PASS typed sketch, no desktop data shared, extra command rejected and late answer ignored')
    b.close()
