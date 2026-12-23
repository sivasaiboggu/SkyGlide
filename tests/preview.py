"""Visual simulation using the shipped panel, a sample editor, and a mock bridge."""
import os,shutil,subprocess,sys,time
from pathlib import Path
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parents[1]
subprocess.run([sys.executable,'windows/build.py','--ui'],cwd=root,check=True)
doc=(root/'dist/Windows/panel.html').read_text(encoding='utf-8')
with sync_playwright() as w:
 b=w.chromium.launch(executable_path=os.getenv('CHROME'),args=['--no-sandbox'])
 p=b.new_page(viewport={'width':1280,'height':720})
 p.set_content("""<style>
 body{margin:0;font-family:Arial,sans-serif;background:radial-gradient(ellipse at 110% 80%,#647fa8,transparent 64%),linear-gradient(127deg,#15273e,#294463);color:#172942}
 header{display:flex;align-items:center;justify-content:space-between;margin:35px 56px 30px;color:#f0f6ff}
 b{font-size:24px;letter-spacing:-.7px}small{font-size:14px;color:#d6e7fc;letter-spacing:.4px}
 main{background:#fffefa;position:absolute;left:54px;top:103px;width:700px;height:550px;overflow:hidden;border-radius:18px;box-shadow:0 18px 52px #00113344}
 nav{padding:18px 30px;display:flex;align-items:center;gap:27px;border-bottom:1px solid #e7e7e1;font-size:15px;background:#f7f7f3}
 em{color:#315dc5;font-size:19px;font-weight:bold;font-style:normal;margin-right:auto}
 article{padding:58px 60px;color:#292b30}h1{font:49px Georgia;margin:17px 0 24px;letter-spacing:-1.8px}
 p{margin:0;font:23px/1.65 Georgia}
 label{font:bold 13px Arial;letter-spacing:2px;color:#587166}
 #out{white-space:pre-line}#caret{background:#3477ff;display:inline-block;width:2px;height:22px;vertical-align:middle;animation:blink 1s infinite}
 @keyframes blink{50%{opacity:0}}
 #menu{background:white;position:absolute;right:14px;top:54px;padding:16px 23px;line-height:2.4;border:1px solid #dedede;border-radius:14px;box-shadow:0 12px 30px #17223621}
 iframe{position:absolute;bottom:67px;right:55px;width:410px;border:0;border-radius:20px;box-shadow:0 20px 52px #00112d6e}
 #ring{position:absolute;width:48px;height:48px;border:5px solid #2864ff;border-radius:100%;box-shadow:0 0 0 8px #558cff33}
 #caption{color:white;position:absolute;top:123px;left:815px;width:392px;font-size:28px;letter-spacing:-.8px;line-height:1.28}
 #step{font:bold 12px Arial;letter-spacing:2.6px;color:#b9ddff;display:block;margin-bottom:12px}
 #pointer{position:absolute;z-index:10;width:25px;filter:drop-shadow(0 1px 2px #0006);pointer-events:none;transition:all .5s ease}
 </style><header><b>SkyGlide</b><small>Windows panel preview &nbsp; / &nbsp; Simulated speech and desktop input</small></header>
 <main><nav><em>Fieldnotes</em><span>File</span><span>Edit</span><span id="format">Format</span></nav>
 <article><label>WEEKEND JOURNAL &nbsp; / &nbsp; 08</label><h1>Along the coast</h1>
 <p>We caught the first ferry out of Kochi. The city was just waking up, and the water was perfectly still.</p><br>
 <p><span id="out"></span><span id="caret"></span></p></article><div id="menu" hidden>Heading<br>Body text<br>Quote</div></main>
 <div id="caption"><span id="step">01 &nbsp; / &nbsp; GUIDE</span><span id="desc">Find a control by voice.</span></div>
 <iframe></iframe><div id="ring" hidden></div>
 <svg id="pointer" viewBox="0 0 28 32"><path d="M2 2L23 20H13L18 29L13 31L8 21L2 26Z" fill="#101725" stroke="white" stroke-width="1.6"/></svg>
 <script>
 const ui=document.querySelector('iframe')
 const r=format.getBoundingClientRect();ring.style.cssText='left:'+(r.x+r.width/2-29)+'px;top:'+(r.y+r.height/2-29)+'px'
 function move(id){let t=ui.contentDocument.getElementById(id).getBoundingClientRect(),c=ui.getBoundingClientRect();pointer.style.left=(c.x+t.x+t.width/2)+'px';pointer.style.top=(c.y+t.y+t.height/2)+'px'}
 function hit(id){ui.contentDocument.getElementById(id).click()}
 function speak(msg){ui.contentWindow.signal('heard',msg)}
 window.sim=async raw=>{
 const [token,op,id,k,v]=raw.split('|').map(decodeURIComponent)
 if(op==='init')return 'Fieldnotes'
 if(op==='size')ui.height=id
 if(op==='mic')setTimeout(()=>ui.contentWindow.signal('micReady',''),150)
 if(op==='look')return {id:1,title:'Fieldnotes',labels:[['Format',920,58]]}
 if(op==='stop')ring.hidden=true
 if(op==='mark'&&['click','point'].includes(k))ring.hidden=false
 if(op==='act'){ring.hidden=true;if(k==='click')menu.hidden=false;if(k==='type')out.textContent=v}
 return true
 }
 </script>""")
 p.evaluate('doc=>{ui.srcdoc=doc}',doc.replace('<script>','<script>window.hostBridge=parent.sim;</script><script>',1))
 p.wait_for_timeout(380)
 events=[(0,"move('guide')"),(.6,"hit('guide');move('mic')"),(1.3,"hit('mic')"),(2.4,"speak('Where is Format?')"),(4.3,"move('assist')"),(5,"hit('assist');step.textContent='02   /   ASSIST';desc.textContent='Review a click before it happens.'"),(6,"speak('Click Format')"),(7.2,"move('allow')"),(8,"hit('allow')"),(10,"menu.hidden=true;step.textContent='03   /   DICTATE';desc.textContent='Put your words into the editor.'"),(11,"speak('Type We made it to the beach by sunrise.')"),(12.2,"move('allow')"),(13,"hit('allow')"),(15,"move('collapse')"),(15.7,"hit('collapse')")]
 path=root/'dist/SkyGlide-Preview.mp4'
 ff=subprocess.Popen(['ffmpeg','-loglevel','error','-y','-f','image2pipe','-framerate','20','-vcodec','mjpeg','-i','-','-c:v','libx264','-preset','veryfast','-crf','17','-pix_fmt','yuv420p','-movflags','+faststart',str(path)],stdin=subprocess.PIPE)
 start=time.monotonic();n=0
 while n<350:
  now=time.monotonic()-start
  while events and events[0][0]<=now:p.evaluate(events.pop(0)[1])
  img=p.screenshot(type='jpeg',quality=93)
  for i in range(n,min(350,int((time.monotonic()-start)*20)+1)):
   ff.stdin.write(img);n+=1
  if n in [72,146,290]: (root/('dist/frame%d.jpg'%n)).write_bytes(img)
 ff.stdin.close();assert ff.wait()==0
 b.close()
