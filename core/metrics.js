// Fixed metric names and bounded, volatile durations only. Never record
// bridge arguments, model responses, device IDs, screen text or user input.
const VoiceMetrics=(()=>{
 const samples=new Map()
 const now=()=>performance.now()
 let requested=0,speech=0,end=0,final=0,first=false
 function add(key,start){
  if(!start)return
  const values=samples.get(key)||[]
  if(values.length===128)values.shift()
  values.push(Math.round((now()-start)*10)/10)
  samples.set(key,values)
 }
 let tail=0,origin=0
 function signal(name,data){
  if(name==='micRequested')requested=now()
  if(name==='micReady'||name==='check:micReady'){add('micStartup',requested);requested=0}
  if(name==='soundStart'){speech=now();origin=tail=0;first=true;end=final=0}
  if(name==='soundEnd'&&speech){
   end=now()
   if(+data>0&&+data<=1000)tail=Math.max(speech,end-Number(data))
  }
  if(name==='partial'&&first){add('firstPartial',speech);first=false}
  if(name==='heard'){add('speechToFinal',speech);add('endToFinal',end);final=now();origin=speech;speech=end=0}
  if(['locked','stop','micError','uncertain','unclear','routeChanged','micRetry','transient','rejected','draftChanged'].includes(name)){
   requested=speech=end=final=tail=origin=0;first=false
   if(name==='locked')samples.clear()
  }
 }
 function dispatch(){
  add('finalToDispatch',final)
  const start=origin,last=tail
  final=origin=tail=0
  return ()=>{
   add('onsetToBridgeReturn',start)
   add('estimatedVoiceEndToBridgeReturn',last)
  }
 }
 function snapshot(){return Object.fromEntries([...samples].map(([key,v])=>[key,v.slice()]))}
 return {signal,dispatch,add,now,snapshot}
})()
