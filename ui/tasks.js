// Parse the entire request before granting any step access to the desktop.
const Tasks=(function(engine){
 const blocked=/\b(pay\w*|buy|checkout|purchase|authorize|approve|grant|allow|install|unlock|log in|sign in|transfer|delete|erase|password|passcode|otp|pin|security code|one.time code|private key|secret|token|bank|credentials?|credit card)\b/i
 const tabs=['close tab','reopen tab']
 const navigation=['tab','shift tab','new tab','address bar','next tab','previous tab','find','go back','go forward','refresh','full screen','zoom in','zoom out','reset zoom','home','end','page up','page down','up','down','left','right']
 const transition=a=>['open','installed','switch','search','site'].includes(a.kind)
 const global=a=>transition(a)||a.kind==='media'
 const invalid=()=>{throw Error('Unsupported sequence. Try “Open Notepad then snap right”.')}
 function parts(text){
  if(engine.teaching(text)||/^(?:type|write|label|draw|share window|search for|google) /i.test(text))return null
  const list=text.split(/(?:[.,]?\s+(?:and then|then)\s+|,\s*|\s+and\s+)/i)
  if(list.length<2)return null
  const result=[]
  let pos=0
  for(let i=0;i<list.length;i++){
   const start=text.indexOf(list[i],pos)
   pos=start+list[i].length
   // Literal text consumes the rest, including punctuation and conjunctions.
   if(/^(?:type|write|enter|search for|google) /i.test(list[i])){
    result.push(text.slice(start).replace(/^(?:write|enter) /i,'type '))
    break
   }
   let s=list[i].trim().replace(/^(?:tap|select|click on) (?:the )?/i,'click ').replace(/^(?:start|launch) /i,'open ')
   if(i&&!engine.direct(s)&&/^open /i.test(result[0])&&engine.direct('open '+s)?.kind==='open')s='open '+s
   result.push(s)
  }
  return result.length>1?result:null
 }
 function compile(steps,request,shared=null,installed=''){
  if(!Array.isArray(steps)||steps.length<2||steps.length>64||engine.teaching(request))invalid()
  if(blocked.test(request))throw Error('Complete sensitive tasks directly in the app.')
  const explicit=parts(request)||[]
  // Only the explicit user sequence can repeat a single operation at length.
  if(steps.length>8&&steps.every(x=>x===steps[0])&&explicit.length!==steps.length)invalid()
  return steps.map((s,i)=>{
   if(typeof s!=='string'||!s.trim()||s.length>500||/[\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]/.test(s))invalid()
   if(i===0&&installed&&!shared&&s==='open '+installed&&!engine.restricted.test(installed)&&!blocked.test(installed))
    return {kind:'installed',value:installed}
   const a=engine.direct(s.trim())
   const last=i===steps.length-1
   if(!a||a.project||a.value==='terminal'||blocked.test(a.label||a.value||''))invalid()
   if(a.kind==='click'){
    if(!a.label||!engine.norm(request).includes(a.label)||shared&&!shared.some(x=>engine.norm(x)===a.label))invalid()
    return a
   }
   if(a.kind==='key'){
    if(tabs.includes(a.value)){
     if(!last||!explicit.some(p=>engine.direct(p)?.value===a.value))invalid()
    }else if(!navigation.includes(a.value))invalid()
   }else if(a.kind==='window'){
    if(!['maximize','restore','center','snap left','snap right'].includes(a.value)&&!(last&&a.value==='minimize'))invalid()
   }else if(a.kind==='type'){
    if(!last||!request.endsWith(a.value)||!explicit.some(p=>engine.direct(p)?.kind==='type'&&engine.direct(p).value===a.value))invalid()
   }else if(a.kind==='search'||a.kind==='switch'){
    if(!engine.norm(request).includes(a.value))invalid()
   }else if(!['open','scroll','media'].includes(a.kind))invalid()
   return engine.check(a)
  })
 }
 return {parts,compile,transition,global,blocked,navigation,tabs}
})(typeof module==='undefined'?Engine:require('./engine.js'))
if(typeof module!=='undefined')module.exports=Tasks
