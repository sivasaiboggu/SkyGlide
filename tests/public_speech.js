// No actuator. Score final transcripts against the existing desktop router.
const {translate}=require('../ui/desktop')
const open=require('../ui/gemini-live')
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms))
async function probe({fixtures,token,language}){
 let start,active,failed=false
 const ready=new Promise(resolve=>{start=resolve})
 const client=open(token,{
  language,ready:start,
  partial(){if(active&&active.partial==null)active.partial=Math.round(performance.now()-active.start)},
  heard(text){if(active)active.results.push(translate(text).trim().toLowerCase().replace(/[.!?।]+$/u,''))},
  interrupt(){if(active)active.interrupted=true},
  error(){failed=true;start()}
 })
 const scores={}
 try{
  await ready
  for(const {lang,expected,audio} of fixtures){
   if(failed)throw Error()
   const data=Buffer.from(audio,'base64')
   active={start:performance.now(),results:[]}
   for(let n=0;n<data.length;n+=1280){
    if(failed)throw Error()
    client.append(data.subarray(n,n+1280).toString('base64'))
    await delay(40)
   }
   for(let i=0;i<20&&!active.results.length&&!failed;i++)await delay(100)
   await delay(250)
   const ok=!active.interrupted&&active.results.length===1&&active.results[0]===expected
   scores[lang]=(scores[lang]||0)+Number(ok)
   console.log('Synthetic',lang,expected,ok?'pass':'miss','finals',active.results.length,'first partial ms',active.partial??'missing')
   active=null
  }
  if(failed)throw Error()
  console.log('Live synthetic routed commands per ten',JSON.stringify(scores))
  if(Object.values(scores).some(n=>n<9))process.exitCode=1
 }finally{client.close()}
}
probe(JSON.parse(require('fs').readFileSync(0,'utf8'))).catch(()=>{console.log('Speech session interrupted or unavailable');process.exitCode=2})
