(()=>{
'use strict'
const $=id=>document.getElementById(id)
const call=(...args)=>window.hostBridge(['@@TOKEN@@',...args].map(s=>encodeURIComponent(s??'')).join('|'))
const paths={
 mic:'M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0z M5 11a7 7 0 1 0 14 0 M12 18v4 M9 22h6',
 audio:'M3 9h4l5-4v14l-5-4H3z M16 8q4 4 0 8 M19 5q7 7 0 14',
 mute:'M3 9h4l5-4v14l-5-4H3z M16 10l5 5m0-5-5 5',
 stop:'M6 6h12v12H6z',
 historyBtn:'M3 4v6h6 M3 10a9 9 0 1 1 1 7M12 7v5l4 2',
 prefs:'M3 7h6m4 0h8 M3 17h10m4 0h4 M9 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0 M13 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0',
 collapse:'M6 10l6 6 6-6',expand:'M6 15l6-6 6 6',quit:'M6 6l12 12M18 6 6 18',
 monitor:'M3 4h18v13H3z M12 17v3 M8 20h8',send:'M12 20V4M5 11l7-7 7 7'
}
function icon(id,name=id){$(id).innerHTML='<svg viewBox="0 0 24 24"><path d="'+paths[name]+'"/></svg>'}
for(const id of ['historyBtn','prefs','collapse','quit','expand','monitor'])icon(id)
icon('miniStop','stop')
for(let i=0;i<16;i++){let e=document.createElement('i');e.style.setProperty('--i',i);$('wave').append(e);$('miniWave').append(e.cloneNode())}
let gen=0,busy=false,pending=null,startupOnly=false,listening=false,quietUntil=0,compact=false,history=[],timer,drive=false
let dockEnabled=false,stepsDone=0,totalSteps=0,quietMotion=false
let reviewPlan=null,revisingPlan=false
let workflow=false,searchContext=null,wakePhrase='',interrupted=false
let sharing=null,buttonMap=null,live=false
let verbalRef=null,hasEmbedded=false,hasSmall=false,hasBundledPlanner=false,retries=0
const readOnly=()=>startupOnly||live||readingPage
const speechRoute=()=>saved.speechInput||(hasEmbedded?'embedded':'windows')
const speechLanguage=()=>saved.language||(speechRoute()==='embedded'?'en':'auto')
let voiceRequest=false,hands=false,queue=[],lastPoint=null,partial='',speechTimer,levelTimer,waitingForLaunch=false
let current='Active window',config={provider:'basic',model:'',key:'',wake:false,speak:false,neural:false,challenge:false}
let layoutFrame=0,lastDock='',targetVersion=0,wakeLaunch=null
let candidate=null,watching=false,watchVersion=0,saved={},recent=[],mask='',speed=220
const providerNames={basic:'Windows',local:'Ollama',cloud:'OpenAI',gemini:'Gemini',studio:'LM Studio',claude:'Claude'}
const providerName=()=>providerNames[config.provider]
const hosted=()=>['gemini','cloud','claude'].includes(config.provider)
const timings=new Map()
let speechStart=0,commandStart=0,firstPartial=false,firstLevel=false
function record(metric,start){
 if(!start)return
 const values=timings.get(metric)||[]
 values.push(Math.max(0,Math.round(performance.now()-start)))
 timings.set(metric,values.slice(-64))
}
/*TALK*/
// Read a fresh phrase off the review panel. It never goes through TTS,
// the model, or the user's command history. Any other answer cancels.
let offer=null,offerTimer=0,lastVoice=-Infinity
function clearOffer(){
 clearTimeout(offerTimer)
 offer=null
}
function confirmation(){
 const colors=['blue','red','green','orange','gold','silver','purple','white','yellow','brown','pink','black']
 return 'glide '+Array.from(crypto.getRandomValues(new Uint8Array(3)),i=>colors[i%colors.length]).join(' ')
}
const oldDictationCodes=new Set()
function dictationCode(){
 for(let attempts=0;attempts<12;attempts++){
  const code=confirmation()
  if(!oldDictationCodes.has(code)){
   // Keep recently expired confirmations one-use across consecutive drafts.
   if(oldDictationCodes.size>=24)oldDictationCodes.delete(oldDictationCodes.values().next().value)
   oldDictationCodes.add(code);return code
  }
 }
 throw Error('Could not create a fresh voice confirmation. Start a new request.')
}
const sessions=new Map([
 ['start hands free','hands'],['start hands-free','hands'],['start local conversation','talk'],
 ['follow visible text','read'],['watch this window','watch'],['explain as i scroll','live'],
 ['स्थानीय बातचीत शुरू करो','talk'],['మాట్లాడుకుందాం','talk'],
 ['स्क्रीन पढ़ो','read'],['స్క్రీన్ చదువు','read']
])
async function offerSession(kind,question=''){
 verbalRef=null
 if(busy||watching||pending||$('text').value)return
 const local=kind==='talk'||kind==='live'
 if(local&&(!['local','studio'].includes(config.provider)||!config.model)){
  compact=false;view('main')
  return show('Local model required','Select Ollama or LM Studio first.','No screen or transcript was sent.')
 }
 const request=offer={kind,question,version:targetVersion,g:gen}
 compact=false;view('main')
 if(kind!=='talk'&&kind!=='hands'){
  try{request.window=await call('candidate')}catch{}
  if(request!==offer)return
  if(!request.window?.id||!request.window.title){
   clearOffer();return show('No access','Choose a readable window and ask again.')
  }
 }
 request.code=confirmation()
 request.until=performance.now()+15000
 const what={
  hands:'Allow basic navigation without a prompt until muted',
  talk:'Send questions to '+providerName()+' for five minutes',
  read:'Read visible text locally for five minutes',
  watch:'Watch control changes locally for five minutes',
  live:'Allow '+providerName()+' up to 3 automatic images plus views on request for five minutes'
 }
 show('Voice review',what[kind]+(request.window?' · '+request.window.title:''),
      'Say “'+request.code+'” within 15 seconds or say “Cancel”.')
 offerTimer=setTimeout(()=>{if(offer===request){clearOffer();show('Expired','No access granted.')}},15000)
}
function answerOffer(phrase){
 const request=offer
 clearOffer()
 if(!request.code||request.code!==phrase||request.g!==gen||request.version!==targetVersion||
    performance.now()>=request.until||busy||watching||!listening||$('main').hidden||$('text').value){
  return show('Cancelled','No access granted.')
 }
 if(request.kind==='hands'){
  startupOnly=false;hands=true;compact=true;view('main')
  return show('Listening','Ready for your next request')
 }
 if(request.kind==='talk'){
  $('talkStart').click()
  if(request.question&&talk)return talkTurn(request.question)
  return
 }
 hands=false;compact=true;view('main')
 candidate=request.window
 return beginWatch(request.kind==='live',request.kind==='read',request.kind==='live')
}
let readingPage=false,voiceScan=false
let autoLeft=0,nextScan=0,scanning=false
function watchOff(native=true){
 cancelPreview()
 clearOffer();voiceScan=false;readingPage=false;autoLeft=0;$('autoGuide').checked=false
 watchVersion++
 if(native&&watching)call('watch','off')
 watching=live=false;$('watchStrip').hidden=true
 $('watchStart').textContent='Watch window'
}
$('watchStop').onclick=()=>{if(live)stop();else{watchOff();draw()}}
$('watchStart').onclick=()=>beginWatch(false)
$('liveStart').onclick=()=>beginWatch(true)
$('readStart').onclick=()=>beginWatch(false,true)
async function beginWatch(guide,read=false,spoken=false){
 if(watching){watchOff();draw();return}
 if(!candidate)return
 const version=++watchVersion
 const selected=candidate
 voiceScan=spoken&&guide
 const auto=guide&&(voiceScan||$('autoGuide').checked)
 autoLeft=auto?3:0;nextScan=0;$('autoGuide').checked=false
 watching=true;live=guide;readingPage=read
 $('watchStrip').hidden=false;$('changes').textContent=guide?'Live · '+providerName():'Watching · Local only'
 $('watchStart').textContent='Stop watching';draw()
 try{
 await call('watch',read?'read':guide?'live':'on',selected.title,selected.id,guide?config.provider:'',...(auto?['changes',mask]:[]),...(voiceScan?['voice']:[]))
 if(version!==watchVersion)return
 if(!guide&&!read&&listening)show('Watching','Local changes only','Say “Stop” to end.')
 if(read){compact=true;show('Reading','Following visible text','Say “Stop” or use the READ indicator.')}
 if(guide){hands=false;show('Screen help · '+providerName(),auto?'Watching for changes · 3 images left':'What should I explain?','Read-only for five minutes. Ask about this window or say “Stop”.')}
 view('main')
 }catch(e){
 if(version===watchVersion){watchOff();$('sessionNote').textContent=String(e);show('Access stopped',String(e))}
 }
}
function observation(data){
 if(!watching)return
 const [count,bits,error]=data.split('|').map(Number)
 const cells=['top left','top','top right','left','center','right','bottom left','bottom','bottom right']
 const zones=cells.filter((_,i)=>bits&(1<<i))
 $('changes').textContent=(live?'Live · '+providerName()+' · ':'Watching · ')+(error?'Possible error':zones.length?'Changed '+(zones.length>2?zones.length+' areas':zones.join(', ')):count+' controls')
 if(autoLeft)$('changes').textContent+=' · Auto '+autoLeft
 draw()
 if(!bits||!live||!autoLeft||scanning||performance.now()<nextScan||busy||
    $('main').hidden||$('text').value||partial||pending||sharing||chatConsent||(listening&&(!voiceScan||performance.now()-lastVoice<900)))return
 // The accessibility event supplies a bitset only. Never interpolate screen text.
 autoLeft--;nextScan=performance.now()+15000
 $('changes').textContent='Live · '+providerName()+' · '+(autoLeft?'Auto '+autoLeft:'Ask only')
 submit('Summarize the current content in the changed '+(zones.length>2?'window':zones.join(' and ')+' area')+'. Point out a useful next step.',false,true)
}
function validatePersonal(v){
 const {project='',wake='',mask='',theme='dark',speed=220,companion=true,avatar='plane',speechInput=hasEmbedded?'embedded':'windows',voiceModel='base',inputDevice='',language=speechInput==='embedded'?'en':'auto',launchMic=false,standby=false,offlineNav=false,piper=false}=v
 if(!['','top','left','right'].includes(mask)||!['dark','light'].includes(theme)||![100,220,400].includes(speed)||
    !['plane','robot','fox','cat','astronaut','orb'].includes(avatar)||typeof companion!=='boolean'||typeof wake!=='string'||(wake&&!/^[\p{L}\p{M}0-9 ]{3,32}$/u.test(wake)))throw Error('Check the wake phrase and panel options.')
 if(typeof inputDevice!=='string'||inputDevice.length>512||/[\u0000-\u001f\u007f]/.test(inputDevice))throw Error('Choose a microphone from the list.')
 if(!['base','small'].includes(voiceModel))throw Error('Choose Base or Small for local speech.')
 if(!['windows','whisper','embedded'].includes(speechInput)||!['auto','en','hi','te'].includes(language)||typeof piper!=='boolean'||typeof launchMic!=='boolean'||typeof offlineNav!=='boolean')throw Error('Select a supported voice option.')
 if(typeof standby!=='boolean'||(standby&&(launchMic||speechInput==='whisper')))throw Error('Choose built-in or Windows speech for voice standby.')
 if(project!==''&&!Engine.validProject(project))throw Error('Enter a local folder such as C:\\Projects\\Example.')
 return {project,wake,routines:Engine.routineLibrary(v),mask,theme,speed,companion,avatar,speechInput,voiceModel,inputDevice,language,piper,offlineNav,launchMic,standby}
}
function applyPersonal(value){
 saved=validatePersonal(value)
 wakePhrase=saved.wake;mask=saved.mask;speed=saved.speed
 $('shell').classList.toggle('light',saved.theme==='light');draw()
}
function chooseAvatar(id){
 for(const b of $('faces').children)b.setAttribute('aria-pressed',String(b.value===id))
}
for(const b of $('faces').children)b.onclick=()=>chooseAvatar(b.value)
function fillPersonal(index=0){
 $('project').value=saved.project||'';$('customWake').value=wakePhrase;$('mask').value=mask;$('theme').value=saved.theme||'dark'
 chooseAvatar(saved.avatar||'plane')
 $('companion').checked=saved.companion!==false
 $('micStart').value=saved.standby?'standby':saved.launchMic?'read':'off'
 $('offlineNav').checked=!!saved.offlineNav
 $('speechInput').value=speechRoute();$('voiceModel').value=saved.voiceModel||'base';$('language').value=speechLanguage();$('piper').checked=!!saved.piper
 $('speed').value=String(speed)
 const list=$('routineList')
 list.replaceChildren(new Option('New routine','-1'))
 for(const [i,item] of (saved.routines||[]).entries())list.add(new Option('Start '+item.name,String(i)))
 list.value=saved.routines?.[index]?String(index):'-1'
 editRoutine()
}
// Teach from successful SkyGlide navigation only. Do not hook the keyboard
// or pointer, and don't copy requests from the model or another routine.
let lesson=null
function teachingStatus(){
 $('endLesson').hidden=!lesson
 $('endLesson').textContent='Review teaching · '+(lesson?.length||0)+'/8'
}
$('teach').onclick=()=>{
 if(watching)watchOff()
 lesson=[];teachingStatus()
 view('main');show('Teaching','Run a few navigation commands.','Only completed navigation steps are included. Stop discards the lesson.')
}
$('endLesson').onclick=()=>{
 const steps=lesson
 lesson=null;teachingStatus()
 $('sessionBtn').click()
 $('routineList').value='-1';editRoutine()
 $('steps').value=steps.join('\n')
 $('sessionNote').textContent='Check each step. Add a name and choose Save locally.'
 $('shortcut').focus()
}
function rememberStep(task){
 try{
 const [step]=Engine.routine([task])
 recent=[...recent,step].slice(-8)
 if(lesson&&lesson.length<8){lesson.push(step);teachingStatus()}
 }catch{}
}
$('importSkill').onclick=()=>{
 try{
 const skill=Engine.readSkill($('skill').value)
 $('routineList').value='-1';editRoutine()
 $('steps').value=skill.steps.join('\n');$('shortcut').value=skill.name
 $('sessionNote').textContent='Draft loaded. Review each step before saving.'
 $('shortcut').focus()
 }catch(e){$('sessionNote').textContent=e.message}
}
$('exportSkill').onclick=()=>{
 try{
 const text=JSON.stringify({format:'skyglide/1',name:$('shortcut').value.trim(),steps:$('steps').value.split('\n').map(t=>t.trim()).filter(Boolean)})
 Engine.readSkill(text)
 $('skill').value=text;$('skill').select()
 $('sessionNote').textContent='Copy the selected text to share only this routine.'
 }catch(e){$('sessionNote').textContent=e.message}
}
// The whiteboard stays in this panel and never becomes model input.
const pad=$('pad'),pen=pad.getContext('2d')
let strokes=[],line=null,animation=0
function paintBoard(){
 cancelAnimationFrame(animation)
 pen.clearRect(0,0,pad.width,pad.height)
 pen.lineWidth=5;pen.lineCap=pen.lineJoin='round'
 for(const path of strokes){
 if(path.text){
 pen.font='italic 40px Cambria, serif';pen.fillStyle=path.color
 pen.fillText(path.text,30,path.y,pad.width-60)
 }else{
 pen.strokeStyle=path.color;pen.beginPath()
 for(const [x,y] of path.points)pen.lineTo(x,y)
 pen.stroke()
 }
 }
 $('rewind').disabled=!strokes.length
}
function addStroke(path){
 strokes.push(path)
 if(strokes.length>80)strokes.shift()
}
function plot(e){
 const rect=pad.getBoundingClientRect()
 return [(e.clientX-rect.left)*pad.width/rect.width,(e.clientY-rect.top)*pad.height/rect.height]
}
pad.onpointerdown=e=>{
 if(line||e.button!==0||!e.isPrimary)return
 pad.setPointerCapture(e.pointerId)
 const [x,y]=plot(e)
 line={id:e.pointerId,color:$('tone').value,points:[[x,y],[x+.2,y]]}
 addStroke(line);paintBoard()
}
pad.onpointermove=e=>{
 if(line?.id!==e.pointerId||line.points.length>=2000)return
 const [x,y]=plot(e),[u,v]=line.points.at(-1)
 line.points.push([x,y])
 pen.beginPath();pen.moveTo(u,v);pen.lineTo(x,y);pen.stroke()
}
pad.onlostpointercapture=()=>{line=null}
$('writeStep').onclick=()=>{
 const text=$('math').value.trim()
 if(!text||line)return
 const y=(strokes.filter(s=>s.text).length%7)*64+62
 const path={text,color:$('tone').value,y}
 addStroke(path);$('math').value=''
 if(quietMotion||matchMedia('(prefers-reduced-motion: reduce)').matches)return paintBoard()
 const start=performance.now()
 function reveal(time){
 const fraction=Math.min(1,Math.max(0,(time-start)/640))
 pen.save();pen.beginPath();pen.rect(0,0,pad.width*fraction,pad.height);pen.clip()
 paintBoard();pen.restore()
 if(fraction<1)animation=requestAnimationFrame(reveal)
 }
 animation=requestAnimationFrame(reveal)
}
$('rewind').onclick=()=>{line=null;strokes.pop();paintBoard()}
function eraseBoard(){line=null;strokes=[];$('math').value='';paintBoard()}
$('erase').onclick=eraseBoard
$('board').onclick=()=>{if(watching)watchOff();view('whiteboard');paintBoard()}
$('exitBoard').onclick=()=>view('session')
function discardWorkspace(){
 eraseBoard();lesson=null;teachingStatus();$('skill').value=''
}

function markRemoval(remove){
 for(const id of ['shortcut','steps','useRecent'])$(id).disabled=remove
 $('removeRoutine').setAttribute('aria-pressed',String(remove))
 $('removeRoutine').textContent=remove?'Undo':'Remove'
 $('sessionNote').textContent=remove?'Save locally to remove this routine.':'Up to eight navigation commands, one per line.'
}
function editRoutine(){
 const item=saved.routines?.[$('routineList').value]
 $('shortcut').value=item?.name||''
 $('steps').value=item?.steps.join('\n')||''
 $('removeRoutine').hidden=!item
 markRemoval(false)
}
$('routineList').onchange=editRoutine
$('removeRoutine').onclick=()=>markRemoval(!$('steps').disabled)
function renderTimings(){
 $('timings').replaceChildren()
 for(const [name,values] of timings){
 const sorted=values.slice().sort((a,b)=>a-b),middle=Math.floor(sorted.length/2)
 const metric=document.createElement('div')
 metric.textContent=name+' · median '+((sorted[middle]+sorted[Math.floor((sorted.length-1)/2)])/2)+' ms · p95 '+sorted[Math.ceil(.95*sorted.length)-1]+' ms · '+values.length+' samples'
 $('timings').append(metric)
 }
 if(!timings.size)$('timings').textContent='Use voice or run a command to collect samples.'
}
// Only the built-in recognizer accepts a pinned WASAPI endpoint. A stale
// selection must remain visible so that saving another preference can't silently
// grant access to the default mic.
function voiceChoices(){
 return {speechInput:$('speechInput').value,voiceModel:$('voiceModel').value||'base',inputDevice:$('inputDevice').value,
  language:$('language').value,launchMic:$('micStart').value==='read',standby:$('micStart').value==='standby',
  offlineNav:$('offlineNav').checked,piper:$('piper').checked}
}
function inputHint(){
 const engine=$('speechInput').value
 const start=$('micStart')
 if(engine==='whisper')start.value='off'
 start.disabled=engine==='whisper'
 const standby=start.value==='standby'
 $('saveVoice').textContent=standby?'Save and listen':'Save voice settings'
 $('startupHint').textContent=standby?
  'Mic stays on locally. Say “'+(wakePhrase||'Hey SkyGlide')+', scroll down”. '+(config.wake?'Repeat the wake phrase for each request.':'Follow up for 15 seconds without repeating the name.')+' Nearby voices can trigger actions. Say “Go to sleep” to wait or “Stop listening” to mute.':
  start.value==='read'?'Say “Start hands free” and read the confirmation aloud to navigate.':
  engine==='whisper'?'External speech requires a manual start.':'Tap the wing to start listening.'
 $('modelPicker').hidden=engine!=='embedded'
 $('smallHelp').hidden=$('voiceModel').value!=='small'
 $('modelStatus').textContent=hasSmall?'File found. The checksum is verified every time Small starts. Try Test microphone before saving.':'Small is not installed or has the wrong size. Set it up below, or use Base.'
 $('inputPicker').hidden=engine!=='embedded'
 $('inputHelp').textContent=engine==='embedded'?'Audio stays on this PC. If your headset disconnects, listening stops.':
  engine==='windows'?'Uses the Windows speech input. Check the default device in Sound settings.':
  'Audio goes to your local Whisper server using the default input.'
}
$('speechInput').onchange=$('voiceModel').onchange=$('micStart').onchange=inputHint
$('modelSource').onclick=()=>call('speechModelSource').then(ok=>{if(ok!==true)$('modelStatus').textContent='Could not open the publisher page. The exact link is in the speech model guide.'}).catch(()=>{$('modelStatus').textContent='Could not open the publisher page.'})
$('modelFolder').onclick=()=>call('speechModelFolder').then(ok=>{if(ok!==true)$('modelStatus').textContent='Could not open the folder. See the speech model guide.'}).catch(()=>{$('modelStatus').textContent='Could not open the models folder.'})
$('modelRefresh').onclick=async()=>{hasSmall=await call('speechSmallAvailable').catch(()=>false)===true;inputHint()}
function checkVoiceChoice(value){
 if(value.speechInput!=='embedded')return
 if(listening&&value.voiceModel!==(saved.voiceModel||'base'))throw Error('Stop listening before changing speech models.')
 if(value.voiceModel==='small'&&!hasSmall)throw Error('Set up Whisper Small and choose Check file first, or use Base.')
}
function listInputs(){
 const list=$('inputDevice'),id=saved.inputDevice||'',version=gen
 list.replaceChildren(new Option('Windows default',''))
 if(id)list.add(new Option('Saved microphone · disconnected',id))
 list.value=id
 inputHint()
 call('microphones').then(items=>{
  if(version!==gen||$('session').hidden||!Array.isArray(items))return
  const selected=list.value
  for(const [key,name] of items){
   if(key===id&&list.options[1])list.options[1].textContent=name
   else list.add(new Option(name,key))
  }
  list.value=selected
 }).catch(()=>{})
}
$('saveVoice').onclick=async()=>{
 if(micTest)return
 const version=gen
 try{
  const value=validatePersonal({...saved,...voiceChoices()})
  checkVoiceChoice(value)
  const data=JSON.stringify(value)
  if(new TextEncoder().encode(data).length>16384||!await call('savePersonal',data))throw Error('Could not save voice settings.')
  if(version!==gen)return
  applyPersonal(value)
  if(value.standby&&!$('session').hidden&&!busy&&!listening&&!micTest){
   startupOnly=false;hands=false;compact=true;view('main');setMic(true)
  }
  $('micPrompt').textContent=value.standby?'Voice standby saved.':'Saved. Tap the microphone to start.'
  $('micScore').textContent=''
 }catch(e){$('micPrompt').textContent=e.message||String(e)}
}
$('fixMic').onclick=()=>{
 $('fixMic').hidden=true
 $('sessionBtn').click()
 $('speechChoices').open=true
 $('session').scrollTop=0
}
function missedSpeech(){
 retries++
 if(retries>=3){
  compact=false;view('main')
  $('fixMic').hidden=false
 }
 show('Listening',retries<3?'Say that again':'Check your microphone',
  retries<3?'Try “Show grid”. I’m still listening.':'I’m still listening. Choose the mic and language you use, then test them without running commands.')
}
const checkPhrases=['Open Pictures','Snap right','Show grid']
let micTest=null, micRequest=0
function showCheckProgress(done){
 for(const [index,bar] of Array.from($('micSteps').children).entries()){
  bar.classList.toggle('complete',index<done)
  bar.classList.toggle('current',index===done)
 }
}
function checkDeadline(t){
 clearTimeout(t.timeout)
 const id=setTimeout(()=>{if(micTest===t&&t.timeout===id)checkTimedOut(t)},30000)
 t.timeout=id
}
function checkTimedOut(t){
 if(!t.ready)return endCheck('Recognition did not start. Check the selected speech engine and input, then retry.')
 if(!t.peak&&!t.sounded&&!t.index)return endCheck('No signal. Check mute, microphone access and your input device.')
 if(!t.index)return endCheck(t.sounded?'Speech was detected but no phrase was recognized. Try again with Base or Windows speech.':'Input level moved, but no speech was detected. Check the selected microphone and its input volume.')
 endCheck('Time’s up')
}
function endCheck(message='Check stopped'){
 if(!micTest)return
 clearTimeout(micTest.timeout)
 const {index,matches}=micTest
 micTest=null
 call('mic','off')
 $('session').classList.remove('testing')
 $('micCheck').textContent='Test microphone';$('saveVoice').disabled=false
 $('micSteps').hidden=true
 $('micLevel').hidden=true
 $('micPrompt').textContent=message
 $('micScore').textContent=index?matches+' of '+index+' matched'+(matches<index?' · Try a quieter room or check the selected input.':''):''
 renderTimings()
}
$('micCheck').onclick=()=>{
 if(micTest)return endCheck()
 if(listening||busy||pending||talk||watching||live){
  $('micPrompt').textContent='Stop the current session before testing.'
  return
 }
 const builtIn=$('speechInput').value==='embedded',small=builtIn&&$('voiceModel').value==='small'
 if(small&&!hasSmall){$('micPrompt').textContent='Set up Whisper Small and choose Check file first, or use Base.';return}
 const test=micTest={index:0,matches:0,peak:0,ready:false,sounded:false,timeout:0}
 checkDeadline(test)
 $('session').classList.add('testing')
 $('micCheck').textContent='Stop microphone check';$('saveVoice').disabled=true
 $('micPrompt').textContent='Starting speech recognition…'
 $('micScore').textContent=''
 $('micSteps').hidden=false
 showCheckProgress(-1)
 $('micLevel').value=0
 $('micLevel').hidden=false
 call('mic','test',builtIn?'embedded':'windows','en',builtIn?$('inputDevice').value:'',...(small?['small']:[])).catch(()=>{if(micTest===test)endCheck('Microphone unavailable')})
}
function checkEvent(name,data){
 const t=micTest
 if(!t)return
 const prompt=()=>{showCheckProgress(t.index);$('micPrompt').textContent=(t.index+1)+'/3 · Say “'+checkPhrases[t.index]+'”'}
 switch(name){
 case 'micReady':if(!t.ready){t.ready=true;checkDeadline(t);prompt()}break
 case 'micError':endCheck(data);break
 case 'timeout':checkTimedOut(t);break
 case 'soundStart':t.sounded=true;t.start=performance.now();t.end=0;t.partial=t.level=false;break
 case 'soundEnd':t.end=performance.now();break
 case 'level':
  $('micLevel').value=Number(data)||0;t.peak=Math.max(t.peak,$('micLevel').value)
  if(t.start&&!t.level){record('Check · first level after onset',t.start);t.level=true}
  break
 case 'draft':case 'partial':
  if(t.start&&!t.partial){record('Check · first partial after onset',t.start);t.partial=true}
  break
 case 'heard':case 'uncertain':case 'unclear':{
  const words=String(data||'').trim().toLowerCase().replace(/[.!?]+$/,'')
  if(['stop','stop listening','cancel'].includes(words))return endCheck()
  if(!t.ready)return // Late input from a previous session must not advance the new test.
  if(name==='heard'&&t.end)record('Check · sound end to final',t.end)
  t.start=t.end=0
  const match=name==='heard'&&words===checkPhrases[t.index].toLowerCase()
  if(match)t.matches++
  $('micScore').textContent=match?'Matched':'No confident match'
  if(++t.index===checkPhrases.length)return endCheck(
   t.matches===t.index?'All test phrases matched.':
   t.matches?'Some test phrases matched. Try again before enabling voice standby.':
   'None of the test phrases matched. Check the input level, then try Base or Windows speech.')
  prompt()
 }
 }
}
$('openLiveVoice').onclick=async()=>{
 try{
  watchOff();await stop(true);if(listening)setMic(false)
  const opened=await call('openLiveVoice')
  if(!opened)throw Error('Could not open the protected local voice page.')
  $('endCloudVoice').hidden=false;compact=false;view('main');show('Live voice · Mic off here','Continue in your browser','Only its Start button connects your mic to OpenAI. Stop here to revoke access.')
 }catch(e){const msg=String(e.message||e);$('sessionNote').textContent=msg;$('liveVoiceNote').textContent=msg}
}
$('endCloudVoice').onclick=()=>{stop();$('endCloudVoice').hidden=true;show('Stopped','Live voice ended.','Offline microphone off.')}
$('sessionBtn').onclick=async()=>{
 stop(true);if(listening)setMic(false)
 view('session');fillPersonal();listInputs()
 $('sessionNote').textContent='Save only what you want to keep on this PC.'
 renderTimings()
 candidate=null;$('watchStart').disabled=true;$('liveOffer').hidden=true
 try{
 const c=await call('candidate')
 if(!c?.id||!c.title)throw Error()
 $('liveOffer').hidden=watching||config.provider==='basic'
 $('liveNotice').textContent='For five minutes, allow '+providerName()+' to receive masked views of “'+c.title+'” and your request when you ask for screen help. No further image previews. All tabs in this window are in scope.'+(hosted()?' Cloud charges may apply.':'')
 $('liveStart').textContent='Allow Live Guide · '+providerName()
 candidate=c;$('watchApp').textContent=c.title;$('watchApp').title=c.title
 $('watchStart').disabled=false
 }catch{$('watchApp').textContent='Select an application first.'}
}
$('phones').onclick=async()=>{
 const id=gen
 $('allowPhone').checked=false;resetHandoff()
 const devices=await call('phones')
 if(id!==gen||$('session').hidden)return
 $('device').replaceChildren()
 for(const [id,name] of devices)$('device').append(new Option(name,id))
 $('device').hidden=$('receive').disabled=!devices.length
 const reply=lastChat.at(-1)
 if(devices.length&&reply&&Date.now()-reply.time<300000){
 const text=reply.answer.replace(/\s+/gu,' ').trim()
 if(text.length<=800&&!/[\p{Cc}\u202a-\u202e\u2066-\u2069]/u.test(text)){
 $('replyPreview').textContent=text
 $('handoff').hidden=false
 }
 }
 $('transfer').textContent=devices.length?'Select your phone.':'No paired devices found.'
}
function resetHandoff(){
 $('handoff').open=false;$('handoff').hidden=true;$('replyPreview').textContent=''
 $('sendReply').disabled=false
}
$('sendReply').onclick=async()=>{
 const g=gen,device=$('device').value,text=$('replyPreview').textContent
 if(!device||!text||$('handoff').hidden||!lastChat.length||Date.now()-lastChat.at(-1).time>=300000)return resetHandoff()
 $('sendReply').disabled=true
 $('transfer').textContent='Connecting to '+$('device').selectedOptions[0].text
 const ok=await call('sendReply',device,text).catch(()=>false)
 if(g===gen){resetHandoff();$('transfer').textContent=ok==='received'?'Reply delivered.':'Could not confirm delivery.'}
}
$('receive').onclick=async()=>{
 if($('text').value){$('transfer').textContent='Clear the current draft first.';return}
 const g=gen
 $('receive').disabled=true;$('transfer').textContent='Waiting for your phone…'
 try{
 const draft=await call('receiveDraft',$('device').value)
 if(g!==gen||$('session').hidden)return
 if(typeof draft!=='string'||!draft.trim()||draft.length>800||/[\u0000-\u001f\u007f\u202a-\u202e\u2066-\u2069]/.test(draft)){
 $('transfer').textContent='No usable draft. Offer it on the selected phone and retry.';return
 }
 $('text').value=draft
 view('main');show('Phone draft','Check your request.','Nothing has run. Press Send when ready.')
 }finally{$('receive').disabled=!$('device').value}
}
$('sessionBack').onclick=()=>{stop(true);view('main')}
$('useRecent').onclick=()=>{$('steps').value=recent.join('\n')}
async function savePersonal(forget){
 try{
 const routines=[...(saved.routines||[])]
 let index=Number($('routineList').value)
 const remove=$('steps').disabled
 if(!forget){
 const name=$('shortcut').value.trim()
 const steps=$('steps').value.split('\n').map(s=>s.trim()).filter(Boolean)
 if(remove&&index>=0)routines.splice(index,1)
 else if(index>=0||name||steps.length){
 if(index<0)index=routines.length
 routines[index]={name,steps}
 }
 }
 const value=validatePersonal(forget?{}:{
 project:$('project').value.trim(),wake:$('customWake').value.trim(),routines,
 ...voiceChoices(),avatar:$('faces').querySelector('[aria-pressed=true]').value,companion:$('companion').checked,mask:$('mask').value,speed:Number($('speed').value),theme:$('theme').value})
 if(!forget)checkVoiceChoice(value)
 const data=forget?'':JSON.stringify(value)
 if(new TextEncoder().encode(data).length>16384)throw Error('These choices are too large. Shorten a routine and try again.')
 if(!await call('savePersonal',data))throw Error('Windows could not save these choices.')
 applyPersonal(value);fillPersonal(remove?0:index);listInputs()
 if(forget){discardWorkspace();recent=[]}
 const item=value.routines[index]
 $('sessionNote').textContent=forget?'Saved choices removed.':remove?'Routine removed.':'Saved on this PC.'+(item?' Say “Start '+item.name+'”.':'')
 }catch(e){$('sessionNote').textContent=e.message||String(e)}
}
$('savePersonal').onclick=()=>savePersonal(false)
$('forgetPersonal').onclick=()=>savePersonal(true)

let tourIndex=0,offerTour=false
const tour=[
 ['Find a control','Focus an app, then try “Show grid”. It numbers the window without clicking.','Show grid'],
 ['Point without clicking','Ask where a control is to mark it. Ask to click it only when you’re ready.','Circle number 23'],
 ['Keep control','Stop with Ctrl + Shift + period or press Escape twice. In Tools you can review saved steps and choose a window to watch.','Finish tour']
]
function showTour(){
 if(!offerTour||busy||listening||compact)return
 const [title,note,action]=tour[tourIndex]
 $('tourTitle').textContent=title
 $('tourNote').textContent=note
 $('tourNext').textContent=action
 $('tour').hidden=false
}
function endTour(){
 offerTour=false;$('tour').hidden=true
 call('tourDone')
}
$('tourSkip').onclick=endTour
$('tourNext').onclick=async()=>{
 if(tourIndex===tour.length-1){endTour();return}
 const command=tour[tourIndex][2]
 $('tourNext').disabled=true
 await submit(command)
 $('tourNext').disabled=false
 if($('state').textContent!=='Paused'&&offerTour)tourIndex++
 showTour()
}
$('tourReplay').onclick=()=>{
 if(listening)setMic(false)
 view('main');tourIndex=0;offerTour=true;showTour()
}
function layout(){
 if(layoutFrame)return
 layoutFrame=requestAnimationFrame(()=>{
 layoutFrame=0
 if(compact&&dockEnabled)return
 const shell=$('shell')
 // The native dock gives the WebView a 44px viewport. Measure the
 // scrollable content, not just the box already clipped to that viewport.
 const height=shell.scrollHeight+shell.offsetHeight-shell.clientHeight
 call('size',Math.min(676,Math.max(height,Math.ceil(shell.getBoundingClientRect().height))))
 })
}
new ResizeObserver(layout).observe($('shell'))
// This sheet only displays fixed command labels from Engine.planSteps;
// it never captures or interpolates text from other applications.
const unchanged=document.createElement('option')
unchanged.value='';unchanged.textContent='Choose a replacement…'
$('planEdit').append(unchanged)
for(const step of Engine.planSteps){
 const option=document.createElement('option');option.value=option.textContent=step;$('planEdit').append(option)
}
let lastSheet=''
function drawPlan(){
 const visible=!!reviewPlan,editable=visible&&pending?.g===gen&&!pending.phone
 $('planCard').hidden=!visible;$('planEditLabel').hidden=!editable
 $('planDrop').hidden=!(editable&&queue.length)
 const key=visible?JSON.stringify([reviewPlan.steps,stepsDone,editable]):''
 if(lastSheet===key)return
 lastSheet=key;$('planList').replaceChildren();$('planEdit').value=''
 if(!visible)return
 reviewPlan.steps.forEach((step,i)=>{
  const li=document.createElement('li'),state=document.createElement('small')
  state.textContent=i<stepsDone?'✓ Finished':i===stepsDone?'● Current':'○ Up next'
  if(i===stepsDone)li.setAttribute('aria-current','step')
  li.append(state,document.createTextNode(step));$('planList').append(li)
 })
}
function approvalPhrase(){
 for(let i=0;i<12;i++){
  const code=confirmation()
  if(!reviewPlan.used.has(code)){reviewPlan.used.add(code);return code}
 }
 throw Error('Could not create a fresh spoken approval. Please restart the plan.')
}
// Only a final user command (never a draft/model) may shorten a plan.
// Keep the current action; dropping an opener and then running its layout
// step would unexpectedly retarget the previous app.
const dropTailCommand=text=>Engine.norm(text)==='drop last step'
function dropTail(){
 if(!reviewPlan||!queue.length)return
 return revisePlan({dropTail:true})
}
function replaceStep(text){return revisePlan({replace:text})}
async function revisePlan(edit){
 const plan=reviewPlan,p=pending,index=stepsDone
 if(!plan||!p||p.g!==gen||p.phone||readOnly()||waitingForLaunch||drive||revisingPlan)return
 const steps=plan.steps.slice()
 if(edit.dropTail){
  if(index>=steps.length-1||queue.length!==steps.length-index-1)return
  steps.pop()
 }else{
  const value=Engine.reviewedStep(edit.replace)
  if(!value){stop(true);return show('Plan stopped','That replacement is not a supported navigation step. No further input sent.')}
  steps[index]=value
 }
 // Invalidate the JS generation and revoke the native ticket BEFORE
 // capturing a new target. Never transfer approval across a revision.
 const version=targetVersion,revoked=stop(true),g=gen
 revisingPlan=busy=true;show('Updating plan','Discarding the old approval…')
 try{
  await revoked
  if(g!==gen)return
  if(version!==targetVersion||readOnly())throw Error('The foreground app changed. Start a new plan.')
  revisingPlan=false;reviewPlan={...plan,steps}
  workflow=true;stepsDone=index;totalSteps=steps.length;queue=steps.slice(index+1)
  voiceRequest=plan.spoken
  await next(steps[index],[],g,p.windowId)
 }catch(e){if(g===gen){stop(true);reject(e)}}
}
$('planDrop').onclick=dropTail
$('planEdit').onchange=()=>{const value=$('planEdit').value;$('planEdit').value='';if(value)replaceStep(value)}
function draw(){
 drawPlan()
 $('shell').classList.toggle('active',listening||busy)
 for(const id of ['mic','miniMic']){
  icon(id,listening?'stop':'mic')
  $(id).setAttribute('aria-pressed',String(listening))
  $(id).setAttribute('aria-label','Microphone')
  $(id).classList.toggle('live',listening)
 }
 $('audio').classList.toggle('on',config.speak);icon('audio',config.speak?'audio':'mute')
 $('review').hidden=!pending
 $('phoneReview').hidden=!canReviewOnPhone(pending)
 $('phoneReview').disabled=!!pending?.phone
 $('allow').disabled=!!pending?.phone
 $('allow').hidden=!!pending?.dictation
 $('dictation').hidden=!pending?.dictation
 $('dictation').textContent=pending?.literal||''
 $('share').hidden=!sharing
 $('shell').classList.toggle('sharing',!!sharing)
 $('connection').textContent=providerName()
 $('connection').classList.toggle('cloud',hosted())
 icon('send',busy&&!$('text').value?'stop':'send')
 $('send').title=busy&&!$('text').value?'Stop':'Send'
 $('miniText').textContent=partial||$('message').textContent
 $('miniStatus').textContent=$('state').textContent
 for(const id of ['mic','miniMic']){
  $(id).setAttribute('aria-pressed',String(listening))
  $(id).title=listening?'Mute microphone':'Start voice navigation'
 }
 $('stopVoice').hidden=!listening
 $('permissions').textContent=listening&&saved.standby&&!awakeUntil&&!watching&&!talk?'Standby · mic on · waiting for your wake phrase':readOnly()?'Read-only session · say “Stop listening” to end.':listening?'Mic on until stopped. Clicks and typing need approval.':'Local voice starts on request. Clicks and typing need approval.'
 $('mini').classList.toggle('working',busy)
 $('shell').classList.toggle('compact',compact)
 $('shell').classList.toggle('listening',listening)
 $('shell').classList.toggle('reviewing',!!pending)
 $('shell').classList.toggle('running',busy&&!pending)
 $('heard').hidden=$('heard').textContent===$('message').textContent
 $('app').textContent=current||'Active window'
 $('app').title=current
 const progress=busy&&totalSteps>1?'  ·  '+Math.min(stepsDone+1,totalSteps)+'/'+totalSteps:''
 $('miniStatus').textContent=(lesson?'Teach '+lesson.length+'/8 · ':'')+(watching?'Watching · ':'')+$('miniStatus').textContent+progress
 if(dockEnabled){
 const payload=[compact?1:0,compact?$('miniStatus').textContent.toUpperCase():'',compact?$('miniText').textContent:'',busy?1:0,quietMotion?1:0,talk?'talk':readingPage?'read':watching?(live?'live':'watch'):'',saved.companion===false?'off':'on',saved.avatar||'plane']
 const key=JSON.stringify(payload)
 if(key!==lastDock){lastDock=key;call('dock',...payload)}
 }
 $('journey').hidden=totalSteps<2||(!busy&&stepsDone===0)
 if(!$('journey').hidden){
 $('journey').replaceChildren()
 for(let i=0;i<totalSteps;i++){
 const segment=document.createElement('span')
 segment.className=i<stepsDone?'complete':busy&&i===stepsDone?'now':''
 $('journey').append(segment)
 }
 $('journey').title=stepsDone+' of '+totalSteps+' steps completed'
 }
 if(!compact||!dockEnabled)layout()
}
function say(note){
 if(!config.speak||!note||/^Type /i.test(note))return
 quietUntil=Date.now()+Math.max(3500,note.length*100)
 if(saved.piper||(config.neural&&config.provider==='cloud'&&config.key)){
 const g=gen;quietUntil=Infinity;
 (saved.piper?call('piper',note.slice(0,1400)):call('voice',config.key,JSON.stringify({model:'gpt-4o-mini-tts',input:note.slice(0,1400),voice:'marin',response_format:'wav'}))).catch(()=>false).then(ok=>{
 if(g!==gen||!config.speak)return
 quietUntil=Date.now()+(ok?400:Math.max(4000,note.length*100))
 if(!ok)call('say',note)
 })
 }else call('say',note)
}
function show(state,msg,hint=''){
 $('shell').classList.toggle('finished',['Input sent','Reply','Guide'].includes(state))
 partial='';$('state').textContent=state;$('message').textContent=msg
 $('message').classList.toggle('long',msg.length>54)
 $('hint').textContent=hint;draw()
 if(!(compact&&dockEnabled)&&!quietMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches)$(compact?'miniText':'message').animate([{opacity:.15,transform:'translateY(3px)'},{opacity:1,transform:'translateY(0)'}],{duration:210,easing:'ease-out'})
}
function view(id){
 if(id!=='session')endCheck()
 for(const name of ['main','settings','archive','commands','session','whiteboard','arrival'])$(name).hidden=name!==id
 $('mini').hidden=!compact;$('full').hidden=compact
 draw()
}
const snapshot=$('snapshot')
function releasePreview(allowed){
 if(!sharing)return
 const {resolve,expires,original,drag}=sharing
 const approved=allowed&&!drag&&!$('shareOnce').disabled&&Date.now()<expires
 sharing=null;clearTimeout(timer)
 snapshot.onload=snapshot.onerror=null
 snapshot.removeAttribute('src')
 if(original)original.width=0
 $('selection').hidden=$('share').hidden=true
 $('shell').classList.remove('sharing')
 resolve(approved)
}
function maskReady(){
 $('shareOnce').disabled=false
 const n=sharing.masks.length
 $('undoMask').disabled=!n
 $('maskInfo').textContent=n?n+' hidden · Guide only':'Drag over private details to hide them.'
}
function canvasFor(img){
 const canvas=document.createElement('canvas')
 canvas.width=img.naturalWidth;canvas.height=img.naturalHeight
 return canvas
}
function applyMasks(){
 const session=sharing
 $('shareOnce').disabled=$('undoMask').disabled=true
 try{
 const {frame,original,masks,initial}=session
 // Always render from the already privacy-scanned source. Only the encoded
 // image shown here is passed to the provider, never the source canvas.
 if(masks.length){
 const canvas=canvasFor(snapshot),ctx=canvas.getContext('2d')
 ctx.drawImage(original,0,0)
 ctx.fillStyle='#0a101c'
 for(const rect of masks)ctx.fillRect(...rect)
 const url=canvas.toDataURL('image/jpeg',.95)
 canvas.width=0
 if(!url.startsWith('data:image/jpeg;base64,'))throw Error()
 frame.image=url.split(',')[1]
 }else frame.image=initial
 frame.redacted=!!masks.length
 snapshot.src='data:image/jpeg;base64,'+frame.image
 }catch{releasePreview(false)}
}
$('undoMask').onclick=()=>{
 if(!sharing||sharing.drag||!sharing.masks.length)return
 sharing.masks.pop();applyMasks()
}
snapshot.onpointerdown=e=>{
 if(!sharing||sharing.drag||$('shareOnce').disabled||!e.isPrimary||e.button!==0)return
 e.preventDefault()
 $('shareOnce').disabled=$('undoMask').disabled=true
 sharing.drag={id:e.pointerId,x:e.clientX,y:e.clientY}
 snapshot.setPointerCapture(e.pointerId)
}
function selection(e){
 const d=sharing.drag,r=snapshot.getBoundingClientRect()
 const x=Math.max(r.left,Math.min(e.clientX,r.right))
 const y=Math.max(r.top,Math.min(e.clientY,r.bottom))
 return {r,left:Math.min(x,d.x),top:Math.min(y,d.y),width:Math.abs(x-d.x),height:Math.abs(y-d.y)}
}
snapshot.onpointermove=e=>{
 if(sharing?.drag?.id!==e.pointerId)return
 const b=selection(e),stage=$('maskStage').getBoundingClientRect()
 Object.assign($('selection').style,{left:b.left-stage.left+'px',top:b.top-stage.top+'px',width:b.width+'px',height:b.height+'px'})
 $('selection').hidden=false
}
snapshot.onpointerup=e=>{
 if(sharing?.drag?.id!==e.pointerId)return
 const {r,left,top,width,height}=selection(e)
 sharing.drag=null;$('selection').hidden=true
 if(!r.width||!r.height)return releasePreview(false)
 // Round outwards, with padding to cover edge pixels on scaled displays.
 const sx=snapshot.naturalWidth/r.width,sy=snapshot.naturalHeight/r.height
 const x=Math.floor((left-r.left-2)*sx),y=Math.floor((top-r.top-2)*sy)
 sharing.masks.push([x,y,Math.ceil((width+4)*sx)+1,Math.ceil((height+4)*sy)+1])
 applyMasks()
}
snapshot.onpointercancel=snapshot.onlostpointercapture=e=>{
 if(sharing?.drag?.id===e.pointerId)releasePreview(false)
}
function previewImage(frame,steps){
 return new Promise(resolve=>{
 const session=sharing={resolve,expires:Date.now()+30000,frame,initial:frame.image,masks:[]}
 compact=false;view('main')
 $('shareOnce').disabled=$('undoMask').disabled=true
 $('maskInfo').textContent='Preparing preview…'
 snapshot.onload=()=>{
 if(sharing!==session)return
 try{
 if(!session.original){
 session.original=canvasFor(snapshot)
 session.original.getContext('2d').drawImage(snapshot,0,0)
 }
 maskReady()
 }catch{releasePreview(false)}
 }
 snapshot.onerror=()=>{if(sharing===session)releasePreview(false)}
 snapshot.src='data:image/jpeg;base64,'+frame.image
 const cloud=hosted()
 $('shareOnce').textContent=cloud?'Share once':'Use once'
 $('snapshot').alt='Image for '+providerName()
 show((cloud?'Cloud preview  ·  ':'Local preview  ·  ')+providerName(),cloud?'Share this image once?':'Use this image on this PC?',steps.length?'Includes your request and earlier steps in this task.':'Includes your current request. Check the image for private details.')
 timer=setTimeout(()=>releasePreview(false),30000)
 })
}
$('shareOnce').onclick=()=>releasePreview(true)
$('denyShare').onclick=()=>releasePreview(false)
let lastChat=[],chatConsent=null,stream=null
function releaseChat(allow){
 const pending=chatConsent
 chatConsent=null;$('outgoing').textContent='';$('chatReview').hidden=true
 if(pending){clearTimeout(timer);pending.resolve(allow&&Date.now()<pending.expires)}
}
$('sendChat').onclick=()=>releaseChat(true)
$('discardChat').onclick=()=>releaseChat(false)
async function chat(messages,g){
 if(config.provider==='basic')throw Error('Choose a model in Preferences for text questions.')
 compact=false;view('main')
 const local=config.provider==='local'
 const question=messages.at(-1).content
 $('outgoing').textContent=messages.slice(1).map(m=>(m.role==='user'?'You · ':'Assistant · ')+m.content).join('\n\n')
 $('chatReview').hidden=false
 show('Text only · '+providerName(),'Send this conversation?',!hosted()?'No screen capture.':'No screen capture. API charges may apply.')
 const allowed=await new Promise(resolve=>{
 chatConsent={resolve,expires:Date.now()+30000}
 timer=setTimeout(()=>releaseChat(false),30000)
 })
 if(g!==gen)return
 if(!allowed){stop(true);return show('Private','Question discarded.')}
 show('Waiting for reply',question,'Text only · no desktop actions')
 const started=performance.now()
 stream={g,started,read:Engine.replyStream(local)}
 try{
 const raw=await call('chat',config.provider,config.key,JSON.stringify({model:config.model,messages,stream:true,...(config.provider==='claude'?{max_tokens:1500}:{})}),String(g))
 if(g!==gen)return
 const answer=Engine.replyStream(local)(raw,true)
 if(stream.started)record('First reply text',started)
 record('Full reply',started)
 const retained=(messages.length-2)/2
 lastChat=retained?lastChat.slice(-retained):[]
 lastChat.push({question,answer,time:Date.now()})
 lastChat=lastChat.slice(-3)
 finish('Reply',answer,'Say “Follow up” and your next question within five minutes.')
 }finally{if(stream?.g===g)stream=null}
}
function chatChunk(data){
 if(!stream||stream.g!==gen||!data.startsWith(gen+'|'))return
 let text
 try{text=stream.read(data.slice(data.indexOf('|')+1))}
 catch{if(talk)endTalk();stop(true);show('Paused','Could not read the reply. Please ask again.');return}
 if(talk&&text)speakProgress(text)
 if(!text||text===$('message').textContent)return
 if(stream.started){
 record('First reply text',stream.started);stream.started=0
 show('Replying',text,'Text only · Stop to interrupt')
 }else{
 $('message').textContent=text
 $('message').classList.toggle('long',text.length>54)
 $('miniText').textContent=text
 }
}
function closeFiles(){
 $('downloads').hidden=true;$('files').replaceChildren()
}
$('dismissFiles').onclick=closeFiles
function stop(silent=false){
 endCheck()
 if(!silent&&shortWake){resetWake();hands=false}
 verbalRef=null
 clearOffer()
 cancelPreview()
 resetHandoff();scanning=false;stream=null;closeFiles();releaseChat(false)
 releasePreview(false)
 clearTimeout(timer);clearTimeout(speechTimer);wakeLaunch?.();reviewPlan=null;revisingPlan=false;workflow=false;queue=[];waitingForLaunch=false;pending=null;drive=false;stepsDone=totalSteps=0;++gen;busy=false;quietUntil=0;const revoked=call('stop',silent?'':'all')
 if(!silent){lesson=null;teachingStatus();$('tour').hidden=true;watchOff(false);buttonMap=null;lastPoint=null;partial=''}
 if(!silent)show('Stopped','You have control.',listening?'Still listening. Say “stop listening” to mute.':'')
 return revoked
}
function finish(state,note,hint='',silentReply=false){
 silentReply=silentReply||!!reviewPlan?.localDraft // local draft results never use optional network TTS
 reviewPlan=null
 clearTimeout(timer);pending=null;busy=false;drive=false
 if(compact&&dockEnabled&&(['Reply','Open windows','Routine','Under the pointer'].includes(state)||(state==='On screen'&&note.length>28&&!config.speak)||(state==='Guide'&&note.length>60&&!config.speak))){compact=false;view('main')}
 if(history.length)history.at(-1).reply=note
 const silent=scanning||silentReply;scanning=false
 show(state,note,hint);if(!silent)say(note)
}
function reject(e){revisingPlan=false;drive=waitingForLaunch=false;queue=[];compact=false;view('main');finish('Paused',String(e.message||e).slice(0,240),'Try another instruction or change Preferences.')}
// Standby is a local transcript gate, not speaker recognition. Only an
// accepted final can open a short command window. Check the deadline on
// each event too, since WebView timers can be throttled in the background.
let awakeUntil=0,sleepTimer,shortWake=false
function resetWake(){
 clearTimeout(sleepTimer)
 awakeUntil=0;shortWake=false
}
function waitForWake(){
 resetWake()
 hands=false;verbalRef=null;lastPoint=null;buttonMap=null;searchContext=null
 cancelPreview();clearTimeout(speechTimer);$('heard').textContent=''
 show('Standby','Say “'+(wakePhrase||'Hey SkyGlide')+'”','Microphone on · say “Stop listening” to mute.')
}
function expireWake(){
 if(!listening||!saved.standby||!awakeUntil)return
 if(talk||watching||busy||offer||pending||chatConsent||sharing||Date.now()<quietUntil){
  sleepTimer=setTimeout(expireWake,500)
  return
 }
 const left=awakeUntil-performance.now()
 if(left>0){sleepTimer=setTimeout(expireWake,Math.ceil(left));return}
 waitForWake()
}
function armWakeWindow(ms,cautious=false){
 resetWake();hands=true;shortWake=cautious;awakeUntil=performance.now()+ms
 sleepTimer=setTimeout(expireWake,ms)
}
function loseShortWake(){
 if(!shortWake)return
 if(busy||pending||offer){resetWake();hands=false}
 else waitForWake()
}
function showWake(){
 show('Listening',config.wake?'Include the wake phrase in each request.':'Go ahead.','Say “Go to sleep” to return to standby.')
}
function standbyEvent(name,data,embeddedUncertain=false){
 if(!saved.standby||!listening||talk)return false
 if(name==='micReady'){waitForWake();return true}
 const final=name==='heard',low=name==='uncertain'
 if(final||low){
  const spoken=Engine.norm(Engine.speech(String(data),wakePhrase).body)
  if(spoken==='stop listening'||spoken==='mic off'||spoken==='pause listening'){
   stop();setMic(false);return true
  }
  if(spoken==='go to sleep'||spoken==='back to standby'){
   stop();waitForWake();return true
  }
 }
 if(!['draft','partial','heard','unclear','uncertain','soundEnd'].includes(name))return false
 if(watching)return false
 if(offer||pending||chatConsent||sharing||busy){
  // Keep cancellation and the exact, one-time review reply available
  // without accepting new commands after the wake window closes.
  if(awakeUntil&&performance.now()<awakeUntil)return false
  const reply=Engine.norm(String(data))
  return !(final&&(reply==='stop'||reply==='cancel'||(awakeUntil&&
    (reply===offer?.code||reply===pending?.code||(pending?.voiceOK&&reply==='glide approve')))))
 }
 if(awakeUntil&&performance.now()>=awakeUntil)waitForWake()
 // An exact brand name by itself can be heard with lower confidence. Only
 // a final bundled recognizer result can open this shorter window. Never
 // grant authority for a combined request, alias, or provisional result.
 if(embeddedUncertain&&!awakeUntil&&!wakePhrase&&hasEmbedded&&speechRoute()==='embedded'&&
    !readOnly()&&!$('text').value&&Date.now()>=quietUntil&&/^hey,? sky ?glide[,.!?।]*$/i.test(String(data).trim())){
  armWakeWindow(5000,true);showWake();return true
 }
 if(final&&Date.now()>=quietUntil){
  const turn=Engine.speech(String(data),wakePhrase,true)
  if(turn.woke&&!turn.interrupt){
   armWakeWindow(15000)
   if(!turn.body){showWake();return true}
  }
 }
 // The shorter wake window never exposes provisional desktop previews,
 // drafts or a low-confidence approval. Explicit Stop is handled above.
 if(shortWake&&!final&&name!=='soundEnd')return true
 // Other low-confidence, unaddressed and provisional speech in standby
 // must not populate the draft, history, previews or provider requests.
 return !awakeUntil
}
function toggleVoice(){
 if(listening)return setMic(false)
 if(busy||pending||sharing||chatConsent||offer)return
 startupOnly=false
 hands=!live&&!readingPage&&!talk
 if(!readingPage){compact=true;view('main')}
 setMic(true)
}
function setMic(on){
 resetWake()
 if(on&&saved.standby)hands=false
 endCheck()
 verbalRef=null
 clearOffer()
 if(!on&&voiceScan)watchOff()
 if(!on&&talk)return endTalk()
 if(on&&speechRoute()==='embedded'&&saved.voiceModel==='small'&&!hasSmall){
  hands=false;compact=false;view('main');$('fixMic').hidden=false
  return show('Microphone off','Whisper Small unavailable','Open Tools to check the model file or select Base. No input was switched.')
 }
 if(on&&speechRoute()==='embedded'&&!hasEmbedded){
  hands=false;compact=false;view('main')
  $('fixMic').hidden=false
  return show('Microphone off','Built-in speech unavailable','Use the x64 installer on an AVX2 PC or choose Windows speech.')
 }
 if(on&&readingPage){watchOff();hands=false}
 if(on){$('tour').hidden=true;if(dockEnabled&&!pending&&!sharing&&!chatConsent){compact=true;view('main')}}
 if(!on){cancelPreview();speechStart=0;interrupted=false;hands=false;if(busy)stop(true)}
 if(!on)startupOnly=false
 retries=0;partial='';clearTimeout(speechTimer);$('heard').textContent=''
 $('fixMic').hidden=true
 listening=on
 const endpoint=on&&speechRoute()==='embedded'?saved.inputDevice:''
 const small=on&&speechRoute()==='embedded'&&saved.voiceModel==='small'
 const request=++micRequest
 call('mic',on?'on':'off',speechRoute(),speechLanguage(),...(small?[endpoint||'','small']:endpoint?[endpoint]:[])).catch(()=>{
  if(request!==micRequest)return
  if(on&&listening)window.signal('micError','Could not start the microphone. Check your input and try again.')
  else if(!on)show('Check microphone','Could not confirm mute. Quit SkyGlide to end capture.')
 })
 if(!busy)show(on?'Starting microphone':'Mic off',on?'One moment…':'What can I do for you?',on?'':'Type a request or tap the microphone.')
 draw()
}
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms))
let previewTimer=0,previewVisible=false
function cancelPreview(){
 clearTimeout(previewTimer)
 if(previewVisible){previewVisible=false;call('preview','off')}
}
function prepareSpeech(part){
 cancelPreview()
 if(!listening||busy||part.interrupt||pending||sharing||chatConsent||$('text').value||!compact)return
 const location=Engine.previewPoint(part.body,watching&&!live)
 if(!location)return
 const version=targetVersion,turn=gen,grant=watchVersion
 previewTimer=setTimeout(()=>{
  if(turn!==gen||targetVersion!==version||grant!==watchVersion||!listening||busy||pending||sharing||chatConsent||!compact||$('text').value)return
  previewVisible=true;call('preview',...location)
 },130)
}
async function showNotes(values,frame,g){
 if(g!==gen)return
 const cards=Engine.checkNotes(values)
 lastPoint=buttonMap=null
 await call('notes',frame.id,...cards)
 if(g!==gen)return
 finish('Side notes',cards.length===1?'One note on screen':cards.length+' notes on screen','Say “Clear notes” to dismiss. Nothing was typed.')
}
async function drawInk(marks,frame,g,note='',anchors=[],local=false){
 if(g!==gen)return
 Engine.check({kind:'answer',note})
 const items=Engine.checkInk(marks)
 buttonMap=lastPoint=null
 await call('ink',frame.id,speed,...items.map((m,i)=>[m.x,m.y,(anchors[i]?.label?'@':'')+m.shape,m.text].join(',')))
 if(g!==gen)return
 const summary=items.length===1?'One annotation':items.length+' annotations'
 finish('On screen',note||summary,'Say “Clear annotations” to erase. Nothing was typed.',local)
}
async function next(task,steps,g,expectedWindowId){
 if(gen!==g)return
 if(steps.length>=6)return finish('Paused','Six steps reached.','Check the result before continuing.')
 show(steps.length?'Checking the result':'Working',task,steps.length?'Step '+(steps.length+1):'Looking at the active window…')
 if(!steps.length&&/^(help|show commands|what can i say|voice commands)$/.test(Engine.norm(task))){
 finish('Commands','Choose a command to try.');openCommands();return
 }
 const move=steps.length?null:Engine.backgroundMove(task)
 if(move){
  if(readOnly()||watching||queue.length||workflow)throw Error('End observation before moving a background window.')
  const plan=await call('planMove',move.name,move.move)
  if(g!==gen)return
  const scroll=move.move.startsWith('scroll ')
  const code=scroll&&voiceRequest&&listening?confirmation():''
  const desc=(scroll?'Scroll '+move.move.slice(7):move.move==='undo'?'Restore':move.move==='center'?'Center':'Snap '+move.move.slice(5))+' · '+plan.title
  pending={g,a:{kind:'background'},args:[plan.id],desc,voiceOK:false,code,scroll}
  compact=false;view('main')
  if(scroll)show('Review background scroll',desc,'One page, without moving your mouse.'+(code?' Say “'+code+'” to allow once.':''))
  else show('Review background move',desc,'Only the window position and size will change. Your mouse stays free.')
  timer=setTimeout(()=>{if(g===gen&&pending){stop(true);show('Expired','Ask again to review the window.')}},30000)
  return
 }
 if(!steps.length&&Engine.priceGuide(task)){
  lastPoint=buttonMap=null
  try{
   const count=await call('lowestPrice')
   if(g===gen)finish('On screen','Lowest of '+count+' labels marked.','Visible labeled prices at scan time only. No clicks or purchases.',true)
  }catch(e){if(g===gen)finish('Price guide',String(e.message||e).slice(0,230),'Only clearly labeled prices in the active browser are compared.',true)}
  return
 }
 const notes=steps.length?null:Engine.sideNotes(task)
 if(notes){
 lastPoint=buttonMap=null
 if(!notes.length)return finish('Cleared','Notes removed.')
 return showNotes(notes,await call('look','basic'),g)
 }
 const ink=steps.length?null:Engine.inkRequest(task)
 if(ink){
 buttonMap=lastPoint=null
 if(!ink.length)return finish('Cleared','Annotations removed.','',true)
 const frame=await call('look',ink.some(i=>i.label)?'labels':'basic')
 if(g!==gen)return
 return drawInk(Engine.placeInk(ink,frame),frame,g,'',ink,true)
 }
 let d=steps.length?null:Engine.direct(task)
 if(d?.kind==='answer'){
  lastPoint=buttonMap=null
  return finish('Reply',d.note,'Calculated on this PC.',config.neural&&config.provider==='cloud')
 }
 const messages=steps.length?null:Engine.conversation(task,lastChat,Date.now())
 if(messages)return chat(messages,g)
 const repeat=/^(?:click|tap|press) (?:it|that|there)(?: please)?$/.test(Engine.norm(task))
 if(repeat){
 if(!lastPoint||Date.now()-lastPoint.time>=16000||lastPoint.title!==current)throw Error('Point to a target first.')
 d=lastPoint.button?{kind:'click',button:lastPoint.button}:lastPoint.label?{kind:'click',label:lastPoint.label}:{kind:'click',x:lastPoint.x,y:lastPoint.y,value:'the last pointer'}
 }
 if(!repeat&&d?.kind!=='point')lastPoint=null
 if(d?.kind==='pointed'){
 const label=await call('pointed')
 if(g!==gen)return
 if(!label)throw Error('Point to a visible, named control in the active app.')
 compact=false;view('main');busy=false
 return show('Under the pointer',label,'Read locally. No input sent.')
 }
 if(d?.kind==='downloads'){
 const names=await call('downloads')
 if(g!==gen)return
 if(!Array.isArray(names))throw Error('Could not read Downloads.')
 compact=false;view('main')
 for(const name of names){
 const row=document.createElement('div'),file=document.createElement('bdi'),category=document.createElement('b')
 file.textContent=name;category.textContent=Engine.downloadCategory(name)
 row.append(file,category);$('files').append(row)
 }
 $('downloads').hidden=false;busy=false
 return show('Downloads · preview only',names.length+' files · no changes made','Up to 100 visible files. Suggested folders are based on extensions.')
 }
 if(d?.kind==='list'){
 const names=await call('windows')
 if(g!==gen)return
 compact=false;view('main')
 return finish('Open windows',names.slice(0,10).join(' · ')||'No visible apps yet.','Say “switch to” and part of a title.')
 }
 // Give a local orientation even on a fresh PC with no vision provider.
 // Only show short, visible button names. Never feed these into speech,
 // model instructions, history or the action parser.
 if(!steps.length&&config.provider==='basic'&&Engine.spokenRequest(task)==='what is on my screen'){
  const frame=await call('look','buttons')
  if(g!==gen)return
  const names=[...new Set(frame.labels.map(row=>row[0]).filter(name=>
    typeof name==='string'&&/^[\p{L}\p{M}][\p{L}\p{M} .’'&-]{0,31}$/u.test(name)&&
    !/password|secret|passcode|token|sign in|log in|payment|billing/i.test(name)))].slice(0,4)
  if(!names.length)return finish('Reply','I couldn’t identify any visible controls. Try “Show grid”.')
  return showNotes(['Visible controls · '+names.join(' · ')],frame,g)
 }
 let viaModel=config.provider!=='basic'&&!d
 let a,frame={id:0}
 if(d?.kind==='buttons'||d?.button!==undefined){
 frame=await call('look','buttons')
 if(g!==gen)return
 current=frame.title
 if(d.kind==='buttons'){
 buttonMap=null;lastPoint=null
 if(!frame.labels.length)throw Error('No accessible buttons here. Try “Show grid”.')
 await call('mark',frame.id,'buttons')
 if(g!==gen)return
 buttonMap={...frame,expires:Date.now()+16000}
 return finish('Buttons · '+frame.labels.length,'Say “click button one”','Mint numbers mark Windows controls for 16 seconds. Each click needs approval.')
 }
 a=Engine.resolveButton(d,buttonMap,frame,Date.now())
 }else if(d&&!d.label&&(['answer','open','search','switch','media'].includes(d.kind)||(d.kind==='window'&&['show desktop','restore windows','task view'].includes(d.value))))a=Engine.check(d)
 else{
 if(!d&&!viaModel){
  if(voiceRequest&&listening&&task.split(/\s+/).length<=2){
   busy=drive=false;queue=[];totalSteps=0
   return show('Listening','Say that again','Try “Where is Save?” or “Open Pictures”.')
  }
  throw Error('Select a model in Settings for open-ended questions, or ask me to find a control by name.')
 }
 const captureStart=performance.now()
 const session=live?watchVersion:0
 const imageMode=scanning?'changes':live?'live':'image'
 frame=await call('look',viaModel?imageMode:d.invoke?'buttons':d.label?'labels':d.kind==='window'?'layout':'basic',mask,...(live?[config.provider]:[]))
 if(viaModel&&g===gen)record('Snapshot with privacy scan',captureStart)
 if(g!==gen)return
 if(expectedWindowId&&frame.windowId!==expectedWindowId)throw Error('The foreground app changed. Start a new plan.')
 current=frame.title
 if(d?.label){
 // Resolve visible, unique controls on the PC even with a model connected.
 if(d.invoke||frame.labels.some(([name])=>Engine.norm(name).includes(d.label))||config.provider==='basic'){
 a=Engine.locate(d,frame.labels)
 }else{
 const localFrame=frame
 frame=await call('look',imageMode,mask,...(live?[config.provider]:[]))
 if(g!==gen)return
 if(frame.windowId!==localFrame.windowId||frame.title!==localFrame.title)throw Error('Window changed. Ask again.')
 viaModel=true
 }
 }
 if(viaModel){
 if(session&&(!live||session!==watchVersion||frame.windowId!==candidate?.id))throw Error('Live window changed. Choose it again in Tools.')
 const consent=session||await previewImage(frame,steps)
 if(g!==gen)return
 if(!consent){stop(true);show('Private','Image discarded.');return}
 show('Thinking',task,config.provider==='local'?'Using Ollama on this PC…':'Using '+providerName()+' vision…')
 let req=Engine.plan(task,frame,[],steps,frame.redacted||readOnly()||Engine.teaching(task)?'guide':'assist',config.provider,config.model)
 let raw=await call('ask',config.provider,config.key,JSON.stringify(req),frame.id)
 if(g!==gen)return
 if(typeof raw==='string')raw=JSON.parse(raw)
 const msg=raw.message?.content??raw.choices?.[0]?.message?.content
 if(!msg)throw Error('No reply from the model. Check that it supports images.')
 const proposal=JSON.parse(msg)
 const teaching=frame.redacted||d?.kind==='point'||readOnly()||Engine.teaching(task)
 if(Engine.wantsNotes(task)&&proposal?.kind==='notes'){
 if(Object.keys(proposal).some(k=>!['kind','cards'].includes(k)))throw Error('Unexpected fields in notes.')
 return showNotes(proposal.cards,frame,g)
 }
 if(Engine.wantsNotes(task)&&proposal?.kind==='answer'&&typeof proposal.note==='string'&&proposal.note.trim()&&proposal.note.length<=180)
 return showNotes([proposal.note.replace(/[\r\n]+/g,' ')],frame,g)
 if(teaching&&proposal?.kind==='annotate'){
 if(Object.keys(proposal).some(k=>!['kind','marks','note'].includes(k)))throw Error('Unexpected fields in drawing.')
 return drawInk(proposal.marks,frame,g,proposal.note)
 }
 a=Engine.check(proposal)
 if(teaching)a=Engine.review(a,'guide')
 }else if(!a)a=Engine.check(d)
 }
 if(a.kind==='grid'&&d?.kind==='grid'){
 await call('mark',frame.id,'grid')
 if(g===gen)finish('Grid','Say “click number 24”','Choose a cell from 1 to 60. The grid fades in 16 seconds.')
 return
 }
 if(['list','grid'].includes(a.kind))throw Error('Say “list windows” or “show grid” directly.')
 a=Engine.review(a,readOnly()?'guide':'assist')
 if(a.kind==='answer')return finish('Reply',a.note||'No further action suggested.')
 const project=d?.project?saved.project:''
 if(d?.project&&!project)throw Error('Save your project folder in Tools first.')
 const args=[frame.id,a.kind,a.value,a.x,a.y,d?.invoke&&a.kind==='click'?'invoke':d?.chrome?'chrome':'',d?.shape||a.shape,speed,project]
 const manual=!!d?.invoke||workflow||viaModel||(repeat&&lastPoint?.model)||['terminal','chrome','vs code','undo layout'].includes(a.value)||a.kind==='type'||/\b(submit|send|buy|pay|publish|remove|delete|install|transfer|sign in|login|password|share|accept|confirm|enter|paste|reset|order|checkout|purchase)\b/i.test([a.value,a.note,task].join(' '))
 const automatic=!workflow&&!manual&&voiceRequest&&hands&&listening&&!viaModel&&Engine.quick(d)&&!readOnly()
 if(automatic&&a.kind==='scroll')args.push('instant')
 // Local layouts have no pointer or text field to preview. The native act
 // handler still rechecks the captured window and cancellation ticket.
 if(frame.id&&!['open','media','search','switch','window'].includes(a.kind))await call('mark',...args)
 if(g!==gen)return
 if(a.kind==='point'&&voiceRequest&&!viaModel&&!frame.redacted&&!live&&d?.kind==='point')
  verbalRef=Engine.verbalReference(d,performance.now())
 if(a.kind==='point'&&!frame.redacted&&!live)lastPoint={x:a.x,y:a.y,title:frame.title,label:d?.label,button:d?.button,model:viaModel,time:Date.now()}
 if(a.kind==='point')return finish('Guide',a.note||Engine.describe(a),'Marked for you. No input sent.')
 const desc=(d?.invoke?'Without moving your mouse · ':'')+(d?.chrome?'Chrome · ':'')+Engine.describe(a)+(project?' · '+project:'')+(viaModel&&['click','double'].includes(a.kind)?' · '+(a.x/10).toFixed(1)+'%, '+(a.y/10).toFixed(1)+'%':'')
 if(steps.includes(desc)&&a.kind!=='scroll')throw Error('That step repeated. Check the window before continuing.')
 const voiceOK=!viaModel&&['window','switch','media','scroll','open','key'].includes(a.kind)&&!['enter','paste','undo','backspace'].includes(a.value)
 const words=['blue','red','green','orange','gold','silver','purple','white','yellow','brown','pink','black']
 const ids=crypto.getRandomValues(new Uint8Array(2))
 const code=reviewPlan&&listening?approvalPhrase():(config.challenge||hands)&&listening&&!voiceOK&&!manual?'glide '+words[ids[0]%words.length]+' '+words[ids[1]%words.length]:''
 pending={a,args,task,steps,g,windowId:frame.windowId,viaModel,desc,voiceOK:voiceOK&&!manual,code,automatic}
 if(automatic)return approve()
 if(compact){compact=false;view('main')}
 show('Review · '+(workflow?(stepsDone+1)+' of '+totalSteps:steps.length+1),desc,(a.note?a.note.slice(0,140)+' ':'')+(voiceOK&&!manual&&listening?'Say “Glide approve” or cancel.':code?'Say “'+code+'” to allow once.':'Check the target before allowing this step.'))
 timer=setTimeout(()=>{if(g===gen&&pending){stop(true);show('Expired','That request timed out.','Ask again to refresh the target.')}},30000)
}
// A launch can change focus before act() resolves, including to a
// second window with the same title. Count foreground events, not titles.
async function settle(p,version){
 if(p.a.kind==='open'&&targetVersion===version){
 await new Promise(resolve=>{
 const timeout=setTimeout(()=>wakeLaunch?.(),3200)
 wakeLaunch=()=>{clearTimeout(timeout);wakeLaunch=null;resolve()}
 })
 if(gen!==p.g)return
 if(targetVersion===version)throw Error('No new window was detected. I stopped the sequence.')
 }
 const arrived=targetVersion
 if(p.a.kind==='window'){
 // A successful asynchronous move only means Windows queued it. Keep the
 // task interruptible while the app processes the change.
 if(!p.args[0]||p.a.value==='minimize')throw Error('The active window changed. Start a new command.')
 const deadline=performance.now()+6500
 let delay=24
 do{
 await wait(delay)
 if(gen!==p.g)return
 if(version!==targetVersion)break
 const ready=await call('placed',p.args[0],p.a.value)
 if(gen!==p.g)return
 if(ready===true&&version===targetVersion)return
 delay=Math.min(delay*2,160)
 }while(performance.now()<deadline)
 throw Error('I could not verify the window layout. Remaining steps cancelled.')
 }
 await wait(p.a.kind==='open'?110:p.a.kind==='media'?50:140)
 if(gen!==p.g)return
 const expectedVersion=p.a.kind==='open'?arrived:version
 const focusChanged=p.a.kind==='switch'?targetVersion-version>1:targetVersion!==expectedVersion
 if(focusChanged)throw Error('Focus changed again. I stopped the sequence.')
 if(p.a.kind!=='open')return
 if(targetVersion!==version+1)throw Error('Several windows opened. Check the target before continuing.')
 if(!['pictures','downloads','documents','music','videos'].includes(p.a.value)){
 if(!await call('launched',p.a.value))throw Error('I could not verify the opened app. Remaining steps cancelled.')
 return
 }
 // The initial foreground event can carry an empty or generic Explorer
 // title. Only continue with a fresh match on the same Explorer window.
 const deadline=performance.now()+4200
 let backoff=45
 do{
 const caption=await call('folderTitle')
 if(gen!==p.g)return
 if(arrived!==targetVersion||caption===false)break
 const folder=Engine.norm(caption).replace(/ - file explorer$/,'').split('\\').pop()
 if(folder===p.a.value){current=caption;return}
 await wait(backoff)
 if(gen!==p.g)return
 backoff=Math.min(backoff*2,200)
 }while(performance.now()<deadline&&arrived===targetVersion)
 throw Error('I could not verify the folder. I stopped the sequence.')
}
function canReviewOnPhone(p){
 return !!(p&&p.g===gen&&!p.viaModel&&!workflow&&p.voiceOK&&p.args[0]&&p.a.kind==='window'&&
  ['snap left','snap right','center','maximize'].includes(p.a.value)&&$('allowPhone').checked&&$('device').value)
}
$('phoneReview').onclick=async()=>{
 const p=pending
 if(!canReviewOnPhone(p)||p.phone)return
 const address=$('device').value,deadline=performance.now()+25000
 const nonce=Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
 p.phone=true
 show('Check your phone',p.desc,'Waiting for '+$('device').selectedOptions[0].text+' · Cancel to stop.')
 try{
 // Keep the original input timestamp through the entire phone decision.
 await call('arm')
 if(p!==pending||p.g!==gen)return
 const response=await call('reviewMove',address,nonce,p.a.value,p.args[0])
 if(p!==pending||p.g!==gen)return
 if(response===nonce&&performance.now()<deadline&&canReviewOnPhone(p)&&address===$('device').value)return approve(true)
 }catch{}
 if(p===pending){stop(true);show('Cancelled','No valid phone approval.','Ask again when ready.')}
}
async function approve(fromPhone=false,spokenProof=''){
 const p=pending;if(!p||p.g!==gen||readOnly()||(p.phone&&fromPhone!==true))return
 if(p.dictation&&(!listening||p.code!==spokenProof))return
 pending=null;clearTimeout(timer);drive=true;show('Acting',p.desc,'Move the pointer to cancel.')
 try{if(fromPhone!==true)await call('arm')}catch(e){if(p.g===gen)reject(e);return}
 // Allow local navigation to respond quickly. Reviewed actions keep their cancellation window.
 if(gen!==p.g)return
 const quick=p.automatic&&['window','media','switch','open','key','scroll'].includes(p.a.kind)
 // The awaited native arm already yields to the host. Avoid an extra
 // timer only on eligible navigation. Native dispatch rechecks user input.
 if(!quick)await wait(p.automatic?100:380)
 if(gen!==p.g)return
 const version=targetVersion
 drive=false
 waitingForLaunch=queue.length>0
 try{
 if(p.dictation){
  await call('notepadWrite',p.args[0])
  if(gen!==p.g)return
  if(listening&&(hands||dockEnabled)){compact=true;view('main')}
  return finish('Text inserted','Text inserted in Notepad.','Use Notepad Undo if needed. Nothing was saved or submitted.',true)
 }
 if(p.a.kind==='background'){
  let result=await call('moveWindow',p.args[0])
  for(let delay=16;result==='waiting'&&p.g===gen;delay=Math.min(100,delay*2)){
   await wait(delay)
   if(gen!==p.g)return
   result=await call('verifyMove',p.args[0])
  }
  if(gen!==p.g)return
  if(p.scroll){
   if(result!=='verified')throw Error('Scroll unverified ('+result+'). Check the window. No automatic retry.')
   return finish('Verified',p.desc,'Scroll position changed. Your original application stayed in front.')
  }
  if(result!=='verified')throw Error('Could not confirm the placement. Check the background window before continuing.')
  return finish('Verified',p.desc,'Window position checked. Your original application stayed in front.')
 }
 await call('act',...p.args)
 if(gen!==p.g)return
 if(!p.viaModel){
 if(!workflow&&!p.steps.length){
 rememberStep(p.task)
 }
 if(voiceRequest&&!workflow&&!queue.length&&targetVersion===version)
  verbalRef=Engine.verbalReference(p.a,performance.now())
 if(p.automatic&&stepsDone===0){
 record('Transcript to input',commandStart)
 if(speechStart)record('Speech onset to input',speechStart)
 }
 if(p.a.kind==='search')searchContext={query:p.a.value,time:Date.now(),chrome:p.args[5]==='chrome'}
 stepsDone++
 if(queue.length){
 show('Next step',p.desc,p.a.kind==='open'?'Waiting for the new window…':'Preparing the next step…')
 await settle(p,version)
 if(gen!==p.g)return
 waitingForLaunch=false
 return await next(queue.shift(),[],gen)
 }
 if((reviewPlan||totalSteps>1)&&p.a.kind==='window'&&['snap left','snap right','center','maximize','restore'].includes(p.a.value)){
 waitingForLaunch=true
 show('Verifying',p.desc,'Waiting for Windows to finish arranging the window…')
 await settle(p,version)
 if(gen!==p.g)return
 waitingForLaunch=false
 }
 if(listening&&(hands||dockEnabled)&&!compact){compact=true;view('main')}
 if(reviewPlan){
 const n=totalSteps
 return finish('Plan complete',n+' of '+n+' steps sent.','Last step: '+p.desc+'. Check the result in your app.')
 }
 return finish(listening?'Listening':'Input sent',p.a.kind==='type'?'Text inserted.':p.desc, hands?'Ready for the next command.':'Check the result in your app.')
 }
 show('Checking',p.desc,'Waiting for the screen to settle…')
 await wait(900);await next(p.task,[...p.steps,p.desc],p.g)
 }catch(e){if(gen===p.g)reject(e)}
}
async function reviewDictation(text,spoken){
 const blocked=readOnly()||watching
 stop(true)
 if(blocked||!listening||!hands||!spoken)
  return show('Notepad dictation','Use hands-free listening, then say your line aloud.','This path never takes a screenshot or sends text to a model.')
 const g=gen
 busy=true;compact=false
 $('heard').textContent='';$('text').value='';view('main')
 show('Checking editor','Looking for the focused Notepad document…')
 try{
  const draft=await call('notepadReview',text)
  if(g!==gen)return
  if(!Number.isInteger(draft?.id)||draft.id<1)throw Error('Focus an editable Notepad document first.')
  const code=dictationCode()
  pending={g,a:{kind:'notepad'},args:[draft.id],desc:'Insert text in Notepad',dictation:true,code,literal:text}
  show('Review dictation','Insert this line in Notepad?','Say “'+code+'” to insert once, or “Stop” to discard.')
  timer=setTimeout(()=>{if(g===gen&&pending){stop(true);show('Expired','Notepad draft discarded.')}},30000)
 }catch(e){if(g===gen){stop(true);reject(e)}}
}
// Any change invalidates an in-flight model response, including switching away and back.
let localDraftSettingsVersion=0
function updateLocalDraftSettings(){
 ++localDraftSettingsVersion
 const picker=$('localDraftPreset')
 picker.disabled=!$('useLocalDraftModel').checked
 $('localDraftPull').textContent=picker.value==='expanded'?'ollama pull qwen3.5:4b-q4_K_M':'ollama pull qwen2.5:1.5b'
}
$('useLocalDraftModel').onchange=updateLocalDraftSettings
$('localDraftPreset').onchange=updateLocalDraftSettings
// Local model output is data, not a command string. It never re-enters submit.
async function draftNavigation(q,spoken,bundledOnly=false){
 const revoked=stop(true),g=gen,v=targetVersion
 compact=false;view('main');busy=true;voiceRequest=spoken
 try{
  await revoked
  if(g!==gen)return
  if(readOnly()||watching)throw Error('End observation before drafting a navigation plan.')
  let ids=LocalDrafts.classify(q)
  if(!ids){
   if(!LocalDrafts.eligible(q))throw Error('I could not match that to supported navigation. No text was sent.')
   const external=!bundledOnly&&$('useLocalDraftModel').checked
   if(!external&&!hasBundledPlanner)
    throw Error('That wording is outside the built-in planner. Try “Draft a plan to open Calculator then snap left”.')
   show('Drafting locally',external?'Waiting for your selected Ollama model…':'Reading the request with the bundled model…','No screen access. Stop cancels this request.')
   const preset=$('localDraftPreset').value,settingsVersion=localDraftSettingsVersion
   if(external&&!['compact','expanded'].includes(preset))throw Error('Choose an installed planner.')
   const wire=external?await call('localPlan',q.input,preset):await call('bundledPlan',q.input,q.parts.length)
   if(g!==gen)return
   if(external&&(!$('useLocalDraftModel').checked||settingsVersion!==localDraftSettingsVersion||$('localDraftPreset').value!==preset))
    throw Error('Local planner settings changed. Ask again.')
   ids=LocalDrafts.modelReply(wire,q)
  }
  if(g!==gen)return
  if(v!==targetVersion||readOnly()||watching)throw Error('The active window changed. Ask again.')
  const steps=LocalDrafts.labels(ids,Engine)
  reviewPlan={steps,used:new Set(),spoken,localDraft:true};workflow=true;stepsDone=0
  queue=[...steps];totalSteps=queue.length
  await next(queue.shift(),[],g)
 }catch(e){if(g===gen){stop(true);show('No plan',String(e.message||e).slice(0,230),'Nothing else was sent or run.')}}
}
async function submit(text,spoken=false,automaticScan=false){
 if(talk)return
 text=text.trim();if(!text)return
 let literal
 try{literal=Engine.notepadDraft(text)}catch(e){stop(true);return reject(e)}
 if(literal!==null)return reviewDictation(literal,spoken)
 if(dropTailCommand(text)){
  $('text').value=''
  if(reviewPlan)return dropTail()
  if(!busy&&!pending)show('No plan','Start a reviewed plan before dropping its last step.')
  return
 }
 const replacement=text.match(/^change this step to (.+)$/i)
 if(reviewPlan&&pending&&replacement)return replaceStep(replacement[1])
 let requestedPlan
 try{
  const draft=LocalDrafts.request(text)
  if(draft)return draftNavigation(draft,spoken)
  // Hands-free phrasing can use the embedded model without a prefix. Never
  // route an implicit request to a service or override a direct command.
  if(spoken&&config.provider==='basic'&&!Engine.priceGuide(text)&&!Engine.direct(text)&&Engine.sequence(text).length===1&&!/^walk me through\b/i.test(text)){
   let inferred
   try{inferred=LocalDrafts.request('Draft a plan to '+text)}catch{}
   if(inferred&&(LocalDrafts.classify(inferred)||(hasBundledPlanner&&LocalDrafts.eligible(inferred))))
    return draftNavigation(inferred,spoken,true)
  }
  requestedPlan=Engine.reviewedPlan(text)
 }catch(e){stop(true);if(/^draft (?:a |my )?plan\b/i.test(text)){compact=false;view('main');return show('No plan',e.message,'Nothing was sent or run.')}return reject(e)}

 if(requestedPlan&&(readOnly()||watching)){
  stop(true);return finish('Read-only',requestedPlan.join(' → '),'End observation before running a plan. No steps ran.')
 }
 if(readingPage)watchOff()
 if(!$('tourNext').disabled)$('tour').hidden=true
 const updated=Engine.redirect(text,searchContext,Date.now())
 if(updated!==text)text=searchContext.chrome?'open chrome and '+updated:updated
 else if(!/^((open chrome and )?search|google) /i.test(text))searchContext=null
 stop(true);scanning=automaticScan;voiceRequest=spoken;const g=gen;busy=true
 $('examples').hidden=true;$('heard').textContent=text;$('text').value=''
 history.push({request:/^type /i.test(text)?'Dictation · text hidden':/(?:\bwrite |\bnote[: ]|नोट लिखो|నోట్ రాయి)/iu.test(text)?'Screen note · text hidden':text});history=history.slice(-24);view('main')
 commandStart=performance.now()
 const shortcut=Engine.norm(text).normalize().replace(/ +/g,' ')
 let recipe=saved.routines?.find(r=>'start '+r.name===shortcut)?.steps
 if(Object.hasOwn(Engine.recipes,shortcut))recipe=Engine.recipes[shortcut]
 if(shortcut==='start coding mode'&&saved.project)recipe=['Open my project in VS Code',...recipe.slice(1)]
 if(requestedPlan){
 reviewPlan={steps:requestedPlan,used:new Set(),spoken};workflow=true
 queue=[...requestedPlan];totalSteps=queue.length;text=queue.shift()
 }else if(recipe){
 if(readOnly())return finish('Routine',recipe.join(' → '))
 workflow=true;queue=Engine.routine(recipe);totalSteps=queue.length;text=queue.shift()
 }else if(spoken&&hands&&!readOnly()){
 queue=Engine.sequence(text);totalSteps=queue.length
 text=queue.shift()
 }
 try{await next(text,[],g)}catch(e){if(g===gen)reject(e)}
}
window.signal=(name,data)=>{
 if(name.startsWith('check:'))return checkEvent(name.slice(6),data)
 const embeddedUncertain=name==='embeddedUncertain'
 if(embeddedUncertain&&(!listening||speechRoute()!=='embedded'))return
 if(embeddedUncertain)name='uncertain'
 if(micTest){
  if(['toggleMic','dockMic'].includes(name))return endCheck()
  if(['heard','partial','uncertain','unclear','whisper','micReady','level','soundStart'].includes(name))return
  if(['configured','preferences','target'].includes(name))endCheck()
 }
 if(name==='locked'){endCheck();$('micScore').textContent=$('micPrompt').textContent=''}

 if(name==='locked')resetWake()
 if(standbyEvent(name,data,embeddedUncertain)||talkEvent(name,data))return
 switch(name){
 case 'chatChunk':chatChunk(data);break
 case 'observation':observation(data);break
 case 'watchEnd':if(live){stop();show('Screen help ended','Window access removed.')}else{watchOff(false);draw()}break
 case 'soundStart':lastVoice=performance.now();interrupted=false;speechStart=performance.now();firstPartial=firstLevel=false;break
 case 'cloudVoiceEnd':
 if(!$('endCloudVoice').hidden){$('endCloudVoice').hidden=true;show('Stopped','Live voice ended.','Offline microphone off.')}break
 case 'locked':
 $('endCloudVoice').hidden=true
 $('useLocalDraftModel').checked=false;$('localDraftPreset').value='compact';updateLocalDraftSettings()
 discardWorkspace()
 $('fixMic').hidden=true;$('inputDevice').replaceChildren()
 $('tour').hidden=true
 watchOff(false);$('allowPhone').checked=false;$('device').replaceChildren();$('receive').disabled=true;recent=[];timings.clear();candidate=null;speechStart=commandStart=0
 $('watchApp').textContent=$('watchApp').title=$('steps').value=$('timings').textContent=''
 stop(true);listening=hands=startupOnly=false;call('mic','off')
 lastChat=[];searchContext=null;interrupted=false;buttonMap=lastPoint=null;history=[];current='Active window'
 $('log').replaceChildren();$('text').value=$('heard').textContent=$('filter').value=$('key').value=''
 compact=true;view('main');show('SkyGlide · Mic off','Session cleared');break
 case 'toggleMic':case 'dockMic':toggleVoice();break
 case 'endSession':stop();break
 case 'preferences':$('prefs').click();break
 case 'configured':applyConfig(JSON.parse(data),false);break
 case 'meterOnset':
 case 'level':{
 if(speechStart&&!firstLevel){record('Speech onset to level event',speechStart);firstLevel=true}
 if(quietMotion||name==='meterOnset')break
 if(dockEnabled&&compact){call('meter',data);break}
 const level=Math.max(0,Math.min(1,Number(data)/78))
 for(const wave of [$('miniWave'),$('wave')])for(const [i,e] of [...wave.children].entries())e.style.height=(3+level*(6+10*Math.abs(Math.cos(i*1.7+Date.now()/190))))+'px'
 clearTimeout(levelTimer);levelTimer=setTimeout(()=>{for(const e of document.querySelectorAll('.wave i'))e.style.height='3px'},250)
 break}
 case 'soundEnd':
 if(listening&&!busy&&!pending&&!offer&&!sharing&&!chatConsent&&Date.now()>=quietUntil)
  show('Recognizing','One moment…')
 break
 case 'draft':
 // A provisional pass over a long utterance is display-only.
 if(!listening||busy||pending||offer||sharing||chatConsent||Date.now()<quietUntil)break
 if(!firstPartial){record('Speech onset to partial',speechStart);firstPartial=true}
 partial=String(data).trim().slice(0,160)
 prepareSpeech(Engine.speech(partial,wakePhrase,config.wake))
 $('heard').textContent=partial;draw()
 break
 case 'partial':{
 if(!listening)break
 if(!firstPartial){record('Speech onset to partial',speechStart);firstPartial=true}
 const part=Engine.speech(data,wakePhrase,config.wake)
 // A hypothesis may revoke authority. Only a final transcript can grant it.
 if(part.interrupt&&!interrupted&&Engine.norm(data)!=='stop listening'){
 interrupted=true;stop()
 }
 if(offer||Date.now()<quietUntil||busy)break
 if(data===partial)break
 prepareSpeech(part);partial=data;$('heard').textContent=data;draw()
 clearTimeout(speechTimer);speechTimer=setTimeout(()=>{cancelPreview();partial='';$('heard').textContent='';draw()},1800)
 }break
 case 'voiceAnchorLost':loseShortWake();break
 case 'target':loseShortWake()
 verbalRef=null;cancelPreview();if(live)stop();else watchOff();candidate=null;$('liveOffer').hidden=true;$('watchStart').disabled=true;targetVersion++;wakeLaunch?.();if(sharing||pending||drive||revisingPlan||$('state').textContent==='Checking editor'||(reviewPlan&&!waitingForLaunch)||(busy&&['Thinking','Checking','Drafting locally'].includes($('state').textContent)))stop()
 buttonMap=null;lastPoint=null;current=data;draw();break
 case 'move':if(waitingForLaunch||drive||(busy&&!pending&&['Thinking','Checking','Drafting locally'].includes($('state').textContent)))stop();break
 case 'layout':if(compact&&dockEnabled)call('size',66);else layout();break
 case 'quiet':quietUntil=Date.now()+350;break
 case 'focus':compact=false;view('main');showTour();$('text').focus();break
 case 'stop':stop();if(listening){setMic(false);show('Stopped','Microphone off.')}break
 case 'micError':if(voiceScan)watchOff();stop(true);setMic(false);reject(data);$('fixMic').hidden=false;break
 case 'micReady':
 if(listening&&!busy&&saved.speechInput==='whisper'){
 const quick=hands&&saved.offlineNav
 show('Whisper · local',quick?'Say “'+(wakePhrase||'Hey SkyGlide')+', snap left”':'Speak to draft a request.',quick?'Layouts, scrolling and grid only.':'Review the transcript before sending.')
 break
 }
 if(listening&&!busy)show('Listening',hands?'Say “open Pictures”':'Go ahead.',config.wake?'Start with “'+(wakePhrase||'Hey Glide')+'”.':'Try “open Notepad” or “scroll down”.');break
 case 'unclear':
 cancelPreview();partial='';clearTimeout(speechTimer);$('heard').textContent=''
 if(offer){clearOffer();show('Cancelled','No access granted.');break}
 if(listening&&!busy&&!pending&&!sharing&&!chatConsent&&!$('main').hidden&&Date.now()>=quietUntil&&!config.wake){
  missedSpeech()
 }else draw()
 break
 case 'whisper':{
 if(!listening||saved.speechInput!=='whisper')return
 let text
 try{text=JSON.parse(data).text}catch{}
 if(typeof text!=='string'||!text.trim()||text.length>800||/[\u0000-\u001f\u007f\u202a-\u202e\u2066-\u2069]/.test(text.trim()))return signal('unclear','')
 record('Whisper to draft',speechStart)
 if(saved.offlineNav&&hands&&!readOnly()&&!busy&&!pending&&!live&&!$('text').value&&Date.now()>=quietUntil){
 const command=Engine.offlineNavigation(text.trim(),wakePhrase)
 if(command)return submit(command,true)
 }
 return signal('uncertain',text.trim())
 }
 case 'uncertain':{
 clearTimeout(speechTimer);cancelPreview();partial='';$('heard').textContent=''
 if(!listening)return
 data=String(data).trim()
 const turn=Engine.speech(data,wakePhrase,config.wake)
 if(turn.interrupt){stop();if(Engine.norm(data).endsWith('stop listening')||turn.body==='stop listening')setMic(false);return}
 if(offer){clearOffer();show('Cancelled','Unclear confirmation. No access granted.');return}
 if(busy||pending||sharing||chatConsent||!turn.body||Date.now()<quietUntil||$('text').value)return
 if(speechRoute()==='embedded'&&(compact||retries>=3)){
  missedSpeech()
  return
 }
 compact=false;view('main');$('text').value=turn.body.slice(0,800)
 show('Check transcript','Did I hear that right?','Edit the draft or press Send. Nothing has run.')
 break}
 case 'heard':{
 $('fixMic').hidden=true;retries=0;clearTimeout(speechTimer);cancelPreview();partial='';$('heard').textContent=''
 if(!listening)return
 data=String(data).trim()
 const turn=Engine.speech(data,wakePhrase,config.wake)
 const q=Engine.norm(turn.body)
 const revoked=interrupted;interrupted=false
 if(/^(?:(?:hey )?(?:sky ?)?glide[, ]+)?stop listening$/.test(Engine.norm(data))||q==='stop listening'){stop();setMic(false);return}
 if(turn.interrupt||revoked){
 stop()
 if(!turn.redirect||!q||q.startsWith('glide '))return
 return submit(turn.body,false)
 }else{
 if(q==='exit hands free'||q==='exit hands-free'||q==='pause listening'){stop(true);setMic(false);return}
 if(Date.now()<quietUntil||chatConsent||sharing||drive||waitingForLaunch||revisingPlan)return
 const approval=Engine.norm(data)
 if(offer)return answerOffer(approval)
 if(!pending&&/^glide (?:blue|red|green|orange|gold|silver|purple|white|yellow|brown|pink|black) /.test(approval))return
 if(pending?.code&&approval===pending.code){approve(false,approval);return}
 if(pending?.dictation)return
 if(approval==='glide approve'){if(pending?.voiceOK)approve();return}
 if(reviewPlan&&busy){
  if(pending&&dropTailCommand(turn.body))return dropTail()
  const change=turn.body.match(/^change this step to (.+)$/i)
  if(change&&pending)return replaceStep(change[1])
  // A stale approval or unrelated speech must not start a different task.
  return
 }
 }
 if(!q){if(!busy&&!pending&&!offer)show('Listening','Go ahead.');return}
 const sentence=Engine.spokenRequest(turn.body,verbalRef,performance.now())
 if(!sentence){
  verbalRef=null
  if(!busy)show('Listening','What should I do again?','Try “Scroll down” or name a control.')
  return
 }
 const intent=Engine.norm(sentence)
 if(sessions.has(intent)){
  if(sessions.get(intent)==='hands'&&hands&&!busy)return show('Listening','Ready for your next request')
  return offerSession(sessions.get(intent))
 }
 // With a local text server, offer to answer the first general question
 // without sending pixels or routing model output into desktop input.
 if(!busy&&!watching&&!pending&&['local','studio'].includes(config.provider)&&
    /^(?:what is|how (?:do|does|can|would)|why (?:is|do|does)|who (?:is|was)|tell me about|can you explain) /.test(q)&&
    !/\b(?:this|that|here|my|these|those|screen|window|error|visible|page|document|chart|diagram|code|pointing)\b/.test(q)&&
    !Engine.direct(sentence))return offerSession('talk',turn.body)
 if(q==='open settings'||q==='glide settings'||q==='open preferences'){$('prefs').click();return}
 if(q==='expand panel'||q==='show controls'){compact=false;view('main');return}
 if(q==='compact mode'||q==='hide controls'){compact=true;view('main');return}
 submit(sentence,true);break
 }
 }
}
function openCommands(){
 if(busy)stop(true)
 compact=false;view('commands')
 $('filter').value='';renderCommands()
}
function renderCommands(){
 const list=$('catalog'),filter=$('filter').value.trim().toLowerCase()
 list.replaceChildren()
 for(const [category,phrases] of Object.entries({
 'Windows':['Snap left','Snap right','Maximize','Center this window','List windows','Show desktop','Restore windows'],
 'Offline answers':['5 miles to km','What time is it?'],
 'Text only':['Ask how a binary search works','Follow up with an example'],
 'Try saying':['Where can I find Search?','Circle it','Make the text bigger','The other way','A little further'],
 'Spoken sessions':['Hey SkyGlide, scroll down','Go to sleep','Start hands free','Start local conversation','Follow visible text','Explain as I scroll','Watch this window','Stop listening'],
 'Background windows':['Scroll Atlas down in background','Move Atlas to the left in background','Undo background move'],
 'Local plan drafts':['Draft a plan to open my calculator then put it on the left'],
 'Reviewed plans':['Walk me through open Notepad then snap right','Walk me through zoom in then scroll down'],
 'Side notes':['Note Check the budget; Confirm the dates','Summarize this window','Clear notes','Activate button Save'],
 'Screen writing':['Write on screen: Check units','Clear screen writing','Dictate in Notepad: Review the introduction'],
 'Screen ink':['Mark the lowest price','Write Check units here','Write Start here at number 23','Circle number 22 and underline number 35','Annotate this diagram','Clear annotations'],
 'Explain on screen':['Circle number 23','Highlight Save','Draw an arrow to Help'],
 'Find & select':['Show buttons','Point to button two','Click that','Show grid','Point to number 33'],
 'My routines':(saved.routines||[]).map(r=>'Start '+r.name),
 'Routines':['Organize my downloads','What am I pointing at?','Open my project in VS Code','Start coding mode','Study mode','Undo what you just did'],
 'Apps & folders':['Open VS Code','Open Chrome','Open Terminal','Open Pictures','Open Downloads','Open Calculator','Open Paint','Open File Explorer'],
 'Browsing':['Scroll down','Scroll up','Previous tab','Next tab','Zoom in','Zoom out','Find'],
 'Audio':['Volume up','Volume down','Play pause','Next track']})){
 const options=phrases.filter(q=>(category+' '+q).toLowerCase().includes(filter))
 if(!options.length)continue
 const heading=document.createElement('h3');heading.textContent=category;list.append(heading)
 for(const phrase of options){
 const b=document.createElement('button');b.textContent=phrase
 b.onclick=()=>{view('main');$('text').value=phrase;$('text').focus();draw()}
 list.append(b)
 }
 }
 if(!list.children.length)list.textContent='No matches. Try “snap” or “tab”.'
 list.scrollTop=0
}
$('commandsBtn').onclick=openCommands
$('filter').oninput=renderCommands
$('closeCommands').onclick=()=>view('main')
$('miniText').ondblclick=()=>{compact=false;view('main')}
$('composer').onsubmit=e=>{e.preventDefault();const t=$('text').value;if(t.trim())submit(t);else if(busy)stop()}
$('text').oninput=draw
// A mouse or spacebar press started on an old review must not approve
// a new ticket when released after a spoken correction.
let pressedReview=null
$('allow').onpointerdown=()=>{pressedReview=pending}
$('allow').onkeydown=e=>{
 if(e.key!==' '&&e.key!=='Enter')return
 if(e.repeat)e.preventDefault();else pressedReview=pending
}
$('allow').onclick=()=>{
 const seen=pressedReview;pressedReview=null
 if(!seen||seen===pending)approve()
}
$('cancel').onclick=()=>stop()
$('quit').onclick=()=>call('quit')
$('mic').onclick=$('miniMic').onclick=toggleVoice
$('miniStop').onclick=()=>signal('stop','')
$('stopVoice').onclick=()=>signal('stop','')
$('brand').onpointerdown=$('miniText').onpointerdown=e=>{if(!e.button)call('drag')}
$('expand').onclick=$('collapse').onclick=()=>{compact=!compact;view('main');showTour()}
$('audio').onclick=()=>{config.speak=!config.speak;$('speak').checked=config.speak;if(!config.speak){quietUntil=0;call('say','');if(!busy)call('stop')}draw()}
for(const b of $('examples').children)b.onclick=()=>submit(b.dataset.ask||b.textContent)
function applyConfig(c,startup){
 if(!c||typeof c.flags!=='string')return
 dockEnabled=true
 if(!startup){lastChat=[];searchContext=null;recent=[];watchOff();stop(true);if(listening)setMic(false)}
 if(config.provider!==c.provider){history=[];$('heard').textContent=''}
 config.provider=c.provider;config.model=c.model;config.key=c.hasKey?'@windows':''
 ;['wake','challenge','speak','neural'].forEach((k,i)=>config[k]=c.flags[i]==='1')
 quietMotion=c.flags[4]==='1'||matchMedia('(prefers-reduced-motion: reduce)').matches
 $('shell').classList.toggle('reduce',quietMotion)
 compact=true;view('main')
 show(startup?'SkyGlide · Mic off':'Settings saved',startup?'Tap the mic and speak':c.provider==='basic'?'Windows controls':providerName()+' vision')
}
function settings(){
 let p=$('provider').value
 $('modelFields').hidden=p==='basic';$('keyLabel').hidden=$('voiceLabel').hidden=p!=='cloud'
 $('model').value=p===config.provider?config.model:p==='local'?'qwen2.5vl:7b':'gpt-5-mini'
 $('disclosure').textContent=p==='basic'?'Uses local speech and visible control labels. No screenshots or internet required.':(p==='local'?'Ollama on this PC':'OpenAI (API charges may apply)')+' receives the image, request and current task steps. Review each image before use. Hide private content first.'
}
$('provider').onchange=settings
$('prefs').onclick=async()=>{
 watchOff()
 if(dockEnabled){
 stop(true);if(listening)setMic(false)
 compact=true;view('main')
 const ok=await call('preferences')
 show(ok?'Settings · Mic off':'Settings unavailable',ok?'Continue in your browser':'Try opening settings again')
 return
 }
 if(!$('settings').hidden)return view('main')
 stop(true);if(listening)setMic(false)
 for(const k of ['provider','key'])$(k).value=config[k]
 for(const k of ['speak','wake','neural','challenge'])$(k).checked=config[k]
 settings();view('settings')
}
$('save').onclick=()=>{
 lastChat=[]
 if(config.provider!==$("provider").value){history=[];$("heard").textContent=""}
 for(const k of ['provider','key','model'])config[k]=$(k).value.trim()
 if(config.provider!=='cloud')config.key=''
 $('key').value=''
 for(const k of ['speak','wake','neural','challenge'])config[k]=$(k).checked
 view('main');show('Ready','What can I do for you?',config.provider==='basic'?'Using Windows controls.':'Vision is on · '+config.model)
}
$('historyBtn').onclick=()=>{
 if(!$('archive').hidden)return view('main')
 if(busy)stop()
 const log=$('log');log.replaceChildren()
 if(!history.length)log.textContent='No requests yet.'
 for(const h of history.slice().reverse()){
 let row=document.createElement('article');row.textContent=h.request+'\n'+(h.reply||'Interrupted');log.append(row)
 }
 view('archive')
}
$('clear').onclick=()=>{discardWorkspace();lastChat=[];searchContext=null;recent=[];timings.clear();history=[];$('log').textContent='Session cleared.';$('heard').textContent='';show('Ready','What can I do for you?')}
$('back').onclick=()=>view('main')
document.addEventListener('keydown',e=>{if(e.key==='Escape'){stop();compact=false;view('main')}})
const firstRun=call('tour').catch(()=>null)
const steps=[
 ['Welcome to SkyGlide','Control your computer','Speak or type to arrange windows, find a control or point out a detail. Start with your microphone off.','Get started'],
 ['Choose what to share','Screen access','Local commands work without sending screen images. Review any image before sharing it with a provider.','Continue'],
 ['Bring Glide back','Ctrl + Shift + Space','Press the shortcut to open the bar. Ctrl + Shift + D toggles the microphone. Stop ends a task.','Open SkyGlide']
]
let arrivalIndex=0
function arrival(index){
 arrivalIndex=index
 const [title,sample,note,next]=steps[index]
 $('arrivalTitle').textContent=title
 $('flightSample').lastElementChild.textContent=sample
 $('arrivalNote').textContent=note
 $('arrivalNext').textContent=next
 compact=false;view('arrival')
 if(index&&!quietMotion&&!matchMedia('(prefers-reduced-motion: reduce)').matches)
  $('flightSample').animate([{opacity:0,transform:'translateY(12px)'},{opacity:1,transform:'none'}],{duration:280})
}
function chooseLocal(){
 endTour();compact=false;view('main')
 show('Local mode','What can I do on your PC?',hasBundledPlanner?'Whisper and Qwen are available in Tools.':'Type a request or tap the mic.')
 $('text').focus()
}
$('arrivalNext').onclick=()=>arrivalIndex===steps.length-1?chooseLocal():arrival(arrivalIndex+1)
$('useLocal').onclick=chooseLocal
$('modelsArrival').onclick=$('modelsOpen').onclick=()=>{endTour();$('prefs').click()}
const initialGeneration=gen
const loadedPersonal=call('personal').catch(()=>null)
Promise.all([call('init'),call('config'),loadedPersonal,call('embeddedSpeech').catch(()=>false),call('speechSmallAvailable').catch(()=>false),call('bundledPlanner').catch(()=>false)]).then(([title,c,data,available,small,planner])=>{
 hasBundledPlanner=planner==='qwen2.5'
 $('bundledPlannerStatus').hidden=!hasBundledPlanner
 hasSmall=small===true
 hasEmbedded=available===true
 if(typeof data==='string'&&data){
  try{applyPersonal(JSON.parse(data))}catch{show('Paused','Saved choices could not be read.')}
 }
 $('speechInput').querySelector('option[value=embedded]').disabled=!hasEmbedded
 if(!hasEmbedded&&saved.speechInput==='embedded'){
  // Never switch a pinned input to the Windows default on startup.
  saved.launchMic=saved.standby=false
  if(!saved.inputDevice&&saved.voiceModel!=='small')saved.speechInput='windows'
 }
 current=title;applyConfig(c,true)
 firstRun.then(value=>{
  if(value==='new'&&gen===initialGeneration&&!listening&&!busy&&compact&&!saved.launchMic&&!saved.standby)arrival(0)
 })
 if((saved.standby||saved.launchMic)&&speechRoute()!=='whisper'&&c?.flags&&!listening&&!busy&&gen===initialGeneration){
  startupOnly=!!saved.launchMic;hands=false;setMic(true)
 }
})
draw()
})()
