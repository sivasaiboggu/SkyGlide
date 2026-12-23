"""No OpenAI calls: use real local Chromium WebRTC peers and synthetic media."""
import json, os, subprocess, tempfile, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT=Path(__file__).resolve().parents[1]
PAGE=(ROOT/'ui/live-voice.html').read_bytes()
class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200);self.send_header('Content-Type','text/html; charset=utf-8')
        self.send_header('Permissions-Policy','camera=(), microphone=(self), display-capture=(self), geolocation=()')
        self.send_header('Content-Security-Policy',"default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; media-src blob:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        self.end_headers();self.wfile.write(PAGE)
    def log_message(self,*args):pass
server=ThreadingHTTPServer(('127.0.0.1',0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
origin='http://127.0.0.1:'+str(server.server_port)
def until(page,condition):
    # Playwright's string timer can require unsafe-eval under this production CSP.
    end=time.monotonic()+8
    while time.monotonic()<end:
        if page.evaluate(condition):return
        page.wait_for_timeout(60)
    raise AssertionError(condition)
INIT="""(() => {
const RealPC=window.RTCPeerConnection;window.iceTest=[];window.RTCPeerConnection=class extends RealPC{
 constructor(...args){super(...args);this.addEventListener('icegatheringstatechange',()=>iceTest.push(this.iceGatheringState));this.addEventListener('icecandidate',e=>iceTest.push(e.candidate?.type||'done'));this.addEventListener('icecandidateerror',e=>iceTest.push(e.errorCode))}
};
window.calls={mic:0,pick:0,tracks:[],surface:'window',deny:false,delay:0};
const real=navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
navigator.mediaDevices.getUserMedia=async options=>{
 calls.mic++;if(options.video!==false)throw Error('camera request');
 if(calls.deny)throw new DOMException('denied','NotAllowedError');
 const stream=await real(options);calls.tracks.push(...stream.getTracks());
 if(calls.delay)await new Promise(r=>setTimeout(r,calls.delay));return stream;
};
navigator.mediaDevices.getDisplayMedia=async options=>{
 if(options.audio!==false)throw Error('system audio request');calls.pick++;
 const canvas=document.createElement('canvas');canvas.width=64;canvas.height=64;
 canvas.getContext('2d').fillRect(0,0,64,64);const stream=canvas.captureStream(1),t=stream.getVideoTracks()[0];
 const read=t.getSettings.bind(t);t.getSettings=()=>({...read(),displaySurface:calls.surface});
 calls.tracks.push(t);return stream;
};
})()"""
ANSWER="""async offer => {
 const p=window.peer=new RTCPeerConnection();window.closedSeen=false;
 p.ondatachannel=({channel:c})=>{window.channel=c;c.onopen=()=>c.send(JSON.stringify({type:'session.started'}));
 c.onmessage=e=>{if(JSON.parse(e.data).type==='session.close'){window.closedSeen=true;c.send(JSON.stringify({type:'session.closed'}));}};};
 await p.setRemoteDescription({type:'offer',sdp:offer});await p.setLocalDescription(await p.createAnswer());
 for(let i=0;i<100&&p.iceGatheringState!=='complete';i++)await new Promise(r=>setTimeout(r,30));return p.localDescription.sdp;
}"""
with tempfile.TemporaryDirectory() as tmp, sync_playwright() as pw:
    exe=str(Path(tmp)/'contract')
    subprocess.run(['g++','-std=c++17','-O1',str(ROOT/'tests/live_voice_contract.cpp'),'-o',exe],check=True)
    def contract(mode,s,window,ok=True):
        r=subprocess.run([exe,mode,'window' if window else 'audio'],input=s.encode(),capture_output=True)
        assert (r.returncode==0)==ok,(mode,window,r.returncode,s[:200]);return r.stdout.decode()
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROME'),args=['--no-sandbox','--allow-loopback-in-peer-connection','--disable-features=WebRtcHideLocalIpsWithMdns','--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream','--autoplay-policy=no-user-gesture-required'])
    ctx=browser.new_context(permissions=['microphone']);remote=ctx.new_page()
    def setup():
        p=ctx.new_page();p.add_init_script(INIT);requests=[];errors=[];p.on('pageerror',lambda e:errors.append(str(e)))
        def route(r):
            req=r.request;path=req.url.split('/')[-1];requests.append(path)
            assert req.headers.get('x-glide')=='fixture' and req.headers.get('origin')==origin
            if path in ('status','stop'):return r.fulfill(body='ready' if path=='status' else 'stopped')
            assert path in ('offer','share-offer')
            sharing=path=='share-offer';offer=req.post_data
            body=json.loads(contract('offer',offer,sharing))
            assert body['session']['model']=='gpt-live-1.2' and body['session']['store'] is False
            assert 'tools' not in body['session'] and body['session']['delegation']=={'type':'client'}
            assert body['session']['client']['data_channel']['allowed_client_events']==['session.close']
            assert body['transport']['sdp']==offer and ('m=video ' in offer)==sharing
            assert not contract('offer',offer,not sharing,False)
            answer=remote.evaluate(ANSWER,offer)
            returned=contract('answer',json.dumps({'session':{'id':'fixture'},'transport':{'type':'webrtc','sdp':answer}}),sharing)
            assert returned==answer
            return r.fulfill(body=returned,content_type='text/plain')
        p.route(origin+'/*',lambda r: route(r) if r.request.method=='POST' else r.continue_())
        p.goto(origin+'/#fixture');assert p.url==origin+'/' and not p.evaluate('Boolean(window.hostBridge)')
        assert p.evaluate('calls.mic+calls.pick')==0 and not requests
        return p,requests,errors
    # Voice-only after discarding a local preview; use an actual second WebRTC peer.
    p,req,errs=setup();p.click('#choose');p.wait_for_selector('#share:visible')
    assert 'offer' not in req and 'share-offer' not in req and p.evaluate('calls.mic')==0
    p.click('#start')
    try:p.get_by_text('Live. Your microphone',exact=False).wait_for(timeout=12000)
    except Exception:print('voice setup:',p.inner_text('#status'),req,errs,p.evaluate("({media:calls.mic,iceStates:iceTest,state:session?.pc?.connectionState,ice:session?.pc?.iceGatheringState,channel:session?.dc?.readyState})"));raise
    assert 'offer' in req and 'share-offer' not in req and p.evaluate("calls.tracks[0].readyState")=='ended'
    p.click('#stop');until(p,"calls.tracks.every(t=>t.readyState==='ended')")
    until(remote,'window.closedSeen');assert not errs,errs;p.close()
    # Visuals require their own click. Detaching video must leave the voice call alive.
    p,req,errs=setup();p.click('#choose');p.wait_for_selector('#share:visible');assert 'share-offer' not in req
    p.click('#share');p.get_by_text('Sharing this window with OpenAI.',exact=True).wait_for(timeout=15000)
    assert 'share-offer' in req and 'offer' not in req
    remote.evaluate("channel.send(JSON.stringify({type:'delegation.requested',name:'open_notepad'}))")
    p.click('#discard');assert p.evaluate("calls.tracks[0].readyState==='ended'&&calls.tracks[1].readyState==='live'")
    p.click('#stop');until(p,"calls.tracks.every(t=>t.readyState==='ended')")
    assert not errs,errs;p.close()
    # Full monitors and browser tabs are not supported; deny without a cloud request.
    for surface in ('monitor','browser',''):
        p,req,errs=setup();p.evaluate('s=>calls.surface=s',surface);p.click('#choose')
        p.get_by_text('Choose a single application window',exact=False).wait_for()
        assert p.is_hidden('#share') and p.evaluate("calls.tracks.every(t=>t.readyState==='ended')") and not req;p.close()
    p,req,errs=setup();p.evaluate('calls.deny=true');p.click('#start');p.get_by_text('Browser microphone access was denied.',exact=False).wait_for()
    assert 'offer' not in req and 'share-offer' not in req and not errs;p.close()
    p,req,errs=setup();p.evaluate('calls.delay=600');p.click('#start');until(p,'calls.mic===1')
    p.click('#stop');until(p,"calls.tracks.length>0&&calls.tracks.every(t=>t.readyState==='ended')")
    assert 'offer' not in req and 'share-offer' not in req and not errs;p.close()
    p,req,errs=setup();p.click('#choose');p.wait_for_selector('#share:visible');p.evaluate("dispatchEvent(new Event('pagehide'))")
    assert p.evaluate("calls.tracks.every(t=>t.readyState==='ended')") and p.is_hidden('#share');p.close()
    subprocess.run([os.sys.executable,'windows/build.py','--ui'],check=True,cwd=ROOT)
    # Exercise the shipped panel, including both temporary-token providers.
    # The native bridge logs requests in memory. No device or account is used.
    panel=ctx.new_page()
    panel.add_init_script('''window.ops=[];window.peers=[];
    window.hostBridge=async m=>{
      const [,op,...args]=m.split('|').map(decodeURIComponent);ops.push([op,...args]);
      if(op==='config')return {provider:'local',model:''};
      if(op==='personal')return JSON.stringify({glide:{ready:true,localMode:true,autoUpdate:false}});
      if(op==='onboarding')return false;
      if(['speechProfiles','recordingInputs','recordingOutputs'].includes(op))return [];
      return true;
    };
    window.WebSocket=class {
      constructor(url){this.host=new URL(url).hostname;this.readyState=1;this.bufferedAmount=0;peers.push(this)}
      send(){} close(){this.readyState=3}
      emit(data){this.onmessage({data:JSON.stringify(data)})}
    };''')
    panel.goto((ROOT/'dist/Windows/panel.html').as_uri())
    for token,provider,host in [('ek_example_session','OpenAI','api.openai.com'),
                                ('auth_tokens/example_session','Gemini','generativelanguage.googleapis.com'),
                                ('sk-invalid-test-key','Check voice token',None)]:
        panel.click('#gear')
        if not panel.is_visible('#temporary'):
            panel.locator('summary').filter(has_text='Realtime voice').click()
        panel.fill('#temporary', token)
        panel.click('#done')
        panel.wait_for_selector('#command:visible')
        assert provider in panel.get_attribute('#command','placeholder')
        assert panel.evaluate('peers.every(p=>p.readyState===3)')
        starts=panel.evaluate("ops.filter(([op,a])=>op==='mic'&&a==='on').length")
        assert starts == panel.evaluate('peers.length')
        panel.click('#mic')
        assert not panel.input_value('#temporary')
        assert not panel.evaluate('t=>JSON.stringify(ops).includes(t)', token)
        assert panel.evaluate("ops.filter(([op,a])=>op==='mic'&&a==='on').length") == starts
        if not host:
            assert panel.evaluate('peers.length')==starts
            continue
        assert panel.evaluate('peers.at(-1).host')==host
        if provider=='OpenAI':
            panel.evaluate("peers.at(-1).emit({type:'session.created'});peers.at(-1).emit({type:'session.updated'})")
        else:
            panel.evaluate("peers.at(-1).onopen();peers.at(-1).emit({setupComplete:{}})")
        assert panel.evaluate("ops.filter(([op,a,b])=>op==='mic'&&a==='on'&&b==='realtime').length")==starts+1
        panel.evaluate("signal('micReady','shared')")
        panel.click('#mic')
        assert panel.evaluate("peers.at(-1).readyState===3 && ops.filter(x=>x[0]==='mic').at(-1)[1]==='off'")
    assert panel.evaluate("!ops.some(([op])=>op==='act'||op==='openLiveVoice')")
    browser.close()
server.shutdown()
print('PASS: two local real WebRTC negotiations, no boot capture, separate window consent, voice-only discard, H.264 window detach, microphone denial, late grant cancellation, window-only validation, close acknowledgement, native SDP/key boundary; no OpenAI or physical devices used.')
