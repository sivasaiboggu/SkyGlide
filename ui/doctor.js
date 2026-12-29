// Only fixed stage labels and durations are retained. Never store audio,
// transcripts, endpoint identifiers, credentials or provider errors.
const VoiceDoctor=(()=>{
 let start=0,active=false,stages=new Map()
 function show(){
  const text=[...stages].map(([key,value])=>key+' · '+value).join('\n')
  for(const id of ['setupDoctor','doctor'])document.getElementById(id).textContent=text
 }
 function mark(k,v){
  stages.set(k,v+' · '+Math.round(performance.now()-start)+' ms')
  show()
 }
 function begin(pinned){
  active=true;start=performance.now()
  stages=new Map([['Input',pinned?'Selected microphone':'Windows default'],['Capture','Opening…'],
   ['Signal','Waiting'],['English check','Say “Open Calculator”'],['External AI','Skipped · offline check']])
  show()
 }
 function event(name,data){
  if(!active)return
  if(name==='micReady')mark('Capture','Opened')
  if(name==='inputFormat'&&/^\d+ Hz · \d+ ch$/.test(data))mark('Format',data)
  if(name==='level'&&+data>0&&!stages.has('First signal')){
   stages.delete('Signal');mark('First signal','Detected')
  }
  if(name==='soundStart'&&!stages.has('Voice'))mark('Voice','Detected')
  if(name==='partial'&&!stages.has('Partial'))mark('Partial','Received')
  if(name==='heard'){
   const action=Engine.direct(String(data).trim().replace(/[.!?]+$/,''))
   const ok=action?.kind==='open'&&action.value==='calculator'
   mark('English check',ok?'Matched':'Different phrase · retry')
   mark('Router',ok?'Open Calculator · execution disabled for test':'No command sent')
   active=false
  }else if(['uncertain','rejected','unclear'].includes(name)){
   mark('English check','Unclear · try closer to the mic')
  }else if(['micError','micRetry','timeout','routeChanged','speechUnavailable'].includes(name)){
   mark('Check',name==='timeout'?(stages.has('Voice')?'No transcript · check speech language':'No speech · check input and mute'):'Interrupted · check access and selected device')
   active=false
  }
 }
 function stop(){if(active)mark('Check','Stopped');active=false}
 return {begin,event,stop}
})()
