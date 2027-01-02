"""Wall-clock controller soak. The bridge injects events and never touches an audio device."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parents[1]
args = argparse.ArgumentParser()
args.add_argument('--seconds', type=int, default=10)
args.add_argument('--memory',action='store_true',help='Report renderer heap after garbage collection every minute')
opts = args.parse_args()
duration = opts.seconds
subprocess.run([sys.executable, "windows/build.py", "--ui"], cwd=root, check=True)
with sync_playwright() as pw:
    b = pw.chromium.launch(executable_path=os.getenv("CHROME"))
    p = b.new_page()
    if opts.memory:
        session = p.context.new_cdp_session(p)
        # Sampling is opt-in because explicit GC can disturb timing measurements.
        samples = []
        def memory(elapsed):
            session.send("HeapProfiler.collectGarbage")
            heap = session.send("Runtime.getHeapUsage")
            dom = session.send("Memory.getDOMCounters")
            samples.append(heap["usedSize"])
            print("renderer",elapsed,heap["usedSize"],dom["nodes"],dom["jsEventListeners"],flush=True)

    errors = []
    p.on("pageerror", lambda e: errors.append(str(e)))
    p.add_init_script("""window.stats={opens:0,acts:0,closed:0,errors:0};
    window.hostBridge=async raw=>{
        const [,op,arg,kind,val]=raw.split('|').map(decodeURIComponent)
        if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true,device:location.search?'1:Headset':''}})
        if(op==='onboarding')return false
        if(op==='recordingInputs')return [[1,'Headset']]
        if(op==='account')throw Error('unexpected cloud request')
        if(op==='mic')arg==='off'?stats.closed++:stats.opens++
        if(op==='look')return {id:5,pid:22,windowId:'3',title:'Example',labels:[]}
        if(op==='act'){stats.acts++;if(kind!=='scroll'||val!=='down')stats.errors++}
        return true
    }""")
    url = (root / 'dist/Windows/panel.html').as_uri()
    p.goto(url+'?pinned')
    p.click('#mic')
    p.evaluate("""async()=>{signal('micReady','');signal('micRetry','Selected microphone disconnected.')}""")
    p.wait_for_timeout(750)
    assert p.evaluate("stats.opens===1 && stats.closed===1"), p.evaluate("stats")
    p.goto(url)
    p.click('#mic')
    p.evaluate("""seconds=>{ window.soak=(async()=>{
      const wait=ms=>new Promise(done=>setTimeout(done,ms))
      const start=performance.now()
      signal('micReady','')
      await signal('heard','Go to sleep')
      await signal('heard','scroll down')
      await signal('uncertain','Hey SkyGlide, wake up')
      await signal('routeChanged','');signal('micReady','')
      await signal('heard','scroll down')
      if(stats.acts)throw Error('standby lost across recovery')
      for(const name of ['uncertain','heard']){
        for(const wake of ['Hey Glide','Hey Sky Glide']){
          await signal(name,wake)
          await signal('heard','scroll down')
          if(stats.acts)throw Error('standalone wake leaked permission')
        }
      }
      await signal('heard','Hey Glide, scroll down')
      await signal('heard','scroll down')
      if(stats.acts!==1)throw Error('expected one wake-prefixed action')
      await signal('heard','Hey SkyGlide, wake up')
      let n=1, recovered=0
      while(performance.now()-start < seconds*1000){
        if(n%40===5){
          const old=stats.opens
          signal('micRetry','Device busy')
          for(let i=0;i<50&&old===stats.opens;i++)await wait(30)
          if(stats.opens!==old+1)throw Error('retry lost')
          signal('micReady','');recovered++
        }
        if(n%19===1){await signal('routeChanged','');signal('micReady','')}
        signal('soundStart','');signal('partial','open calculator')
        signal('uncertain','open calculator');signal('uncertain','open calculator')
        signal('soundStart','');signal('partial','scroll down')
        if(stats.acts!==n)throw Error('premature dispatch')
        signal('soundEnd','500')
        await signal('heard',['scroll down','hey skyglide scroll down','కిందకి స్క్రోల్ చేయి','नीचे स्क्रॉल करो','kinda scroll cheyi'][n%5])
        if(stats.acts!==++n||stats.errors)throw Error('dispatch '+n+': '+document.getElementById('message').innerText)
        await wait(200)
      }
      const metrics=VoiceMetrics.snapshot()
      if(!metrics.finalToDispatch?.length||!metrics.onsetToBridgeReturn?.length||
         Object.values(metrics).some(a=>a.length>128||a.some(t=>!Number.isFinite(t)||t<0)))throw Error('invalid timings')
      const stopStart=performance.now()
      await signal('partial','Hey SkyGlide stop')
      const controllerStopMs=performance.now()-stopStart
      if(stats.closed!==stats.opens||controllerStopMs>200)throw Error('Stop budget missed: '+controllerStopMs)
      await signal('heard','scroll down')
      if(stats.acts!==n||stats.closed!==stats.opens)throw Error('Stop failed')
      const opens=stats.opens
      await document.querySelector('#mic').click()
      signal('micReady','');signal('micRetry','busy');signal('stop','')
      await wait(800)
      if(stats.opens!==opens+1||stats.closed!==stats.opens)throw Error('restarted after Stop')
      return {...stats,recovered,controllerStopMs,seconds:(performance.now()-start)/1000}
    })().then(value=>({value}),err=>({error:String(err)})) }""", duration)
    if opts.memory:
        for elapsed in range(0,duration,60):
            memory(elapsed)
            p.wait_for_timeout(min(60, duration-elapsed)*1000)
    outcome=p.evaluate("window.soak")
    assert 'error' not in outcome, outcome
    result=outcome['value']
    if opts.memory:
        memory(duration)
        if len(samples)>=20:
            from statistics import median
            # Skip warmup. Flag sustained growth across the final three quarters.
            q=len(samples)//4
            blocks=[median(samples[i*q:(i+1)*q]) for i in range(1,4)]
            growth=blocks[-1]-blocks[0]
            print("post-warmup heap medians in bytes",blocks,"net change",growth)
            assert not (blocks[0]<blocks[1]<blocks[2] and growth>1024*1024), "Sustained renderer growth"
    assert not errors, errors
    print("PASS simulated continuous controller",result)
    b.close()
