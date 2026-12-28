// Pure helpers for the one-turn Windows preview. No action bridge.
const GeminiGuide=(()=>{
 function parse(text){
  const m=/^gemini (demo|preview|flash|helium|desktop)(?:\s+(.+))?$/i.exec(text.trim())
  if(!m)return null
  const mode=m[1].toLowerCase()
  if(mode==='desktop')return {mode:'live',desktop:true,command:(m[2]||'').trim()}
  return {mode:mode==='preview'?'live':mode,command:mode==='demo'?'':(m[2]||'').trim()}
 }
 function label(task){
  return task.trim().replace(/^(?:to |where (?:is|can i find) |find |show |click |locate )/i,'')
   .replace(/^the /i,'').replace(/(?: (?:button|link|control))?[.?!]*$/i,'').trim()
 }
 function matchLabel(text,labels){
  const norm=s=>s.normalize('NFKC').toLowerCase().trim().replace(/\s+/g,' ')
  const name=norm(text)
  const matches=name?labels.filter(([s])=>norm(s)===name):[]
  if(matches.length>1)throw Error('Several controls match. Choose a more specific target.')
  return matches[0]||null
 }
 function target(action,labels){
  if(!['click','right_click','double_click','scroll'].includes(action.type))return null
  const match=matchLabel(action.text,labels)
  const [x,y]=match?match.slice(1):[action.x,action.y]
  if(![x,y].every(n=>Number.isInteger(n)&&n>=0&&n<=1000))throw Error('Invalid target.')
  return [x,y]
 }
 function endpoint(){
  let packets=0,loud=0,quiet=0
  return data=>{
   const raw=atob(data)
   if(raw.length!==1280)throw Error('Invalid microphone data.')
   let energy=0
   for(let i=0;i<1280;i+=2){
    const sample=(raw.charCodeAt(i)|(raw.charCodeAt(i+1)<<8))<<16>>16
    energy+=sample*sample
   }
   packets++
   if(energy>640*180*180){loud++;quiet=0}else quiet++
   if(loud>=4&&quiet>=18)return 'end'
   if(packets>=295)throw Error(loud>=4?'Try a shorter request.':'No speech detected. Check the microphone.')
   return 'more'
  }
 }
 return {parse,label,matchLabel,target,endpoint}
})()
if(typeof module!=='undefined')module.exports=GeminiGuide
