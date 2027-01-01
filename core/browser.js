// Parse explicit local browser instructions only. A tab title is data, never a step.
const BrowserTasks=((engine,requests,tasks,routing)=>{
 const control=/^(?:tap|click on|select|choose|click) (?:the )?(?:(button|link) (?:called |named )?)?/i
 const positions='first second third fourth fifth sixth seventh eighth ninth tenth'.split(' ')
 const numbers='one two three four five six seven eight nine ten'.split(' ')
 function destination(step){
  if(!/^(?:go to|visit|open) /i.test(step))return null
  const domain=step.match(/^(?:go to|visit|open) (?:www\.)?(github|google|youtube|reddit)\.com\/?$/i)
  if(domain)return domain[1].toLowerCase()
  const a=engine.direct(step.replace(/^(?:go to|visit) /i,'open '))
  return a?.kind==='open'&&engine.webApps.includes(a.value)?a.value:null
 }
 const invalid=()=>{throw Error('Check the browser steps. Nothing dispatched.')}
 function tab(text){
  const q=text.replace(/^(?:(?:switch|go|jump|move) to |select |activate |show )?(?:the |my )?/i,'')
  if(/^(?:new|next|previous|close|reopen|current|this|active|shift|open a new) tab$/i.test(q))return null
  const prefix=q.match(/^tab (?:number |called |named |titled )?(.{1,100})$/i)
  const suffix=q.match(/^(.{1,100}?) tab$/i)
  if(!prefix&&!suffix)return null
  const value=(prefix||suffix)[1].toLowerCase()
  let n=positions.indexOf(value)+1||numbers.indexOf(value)+1
  if(/^\d+(?:st|nd|rd|th)?$/.test(value))n=parseInt(value)||-1
  if(n||value==='last')return {kind:'browserTab',value,index:n||'last'}
  return prefix||/^(?:switch to|go to|select|activate|show|jump to|move to) /i.test(text)?{kind:'browserTab',value}:null
 }
 function resolve(action,titles){
  if(!Array.isArray(titles)||!titles.length)throw Error('Could not read the browser tabs.')
  const clean=s=>s.toLowerCase().replace(/[^\p{L}\p{N}]+/gu,' ').trim()
  const name=clean(action.value)
  let index=action.index==='last'?titles.length:action.index
  if(!index&&name){
   const named=titles.map((s,i)=>({name:clean(s),index:i+1}))
   let matches=named.filter(t=>t.name===name)
   if(!matches.length)matches=named.filter(t=>(' '+t.name+' ').includes(' '+name+' '))
   if(matches.length>1)throw Error('Several tabs match. Say the tab number.')
   index=matches[0]?.index
  }
  const title=titles[index-1]
  if(!title||routing.secrets.test(title)||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(title))throw Error('No matching accessible tab.')
  return {kind:'browserTab',value:title,x:index}
 }
 // Match a user-specified set of alternatives against the current document.
 // Ambiguity is not an instruction to choose the first result.
 function waitingLabel(action,rows){
  const choices=action.alternatives||[action.label]
  const hits=rows.filter(row=>(!action.role||row[3]===action.role)&&choices.includes(engine.norm(row[0])))
  if(hits.length>1)throw Error('Several controls match. Remaining steps stopped.')
  return hits.length?engine.norm(hits[0][0]):null
 }
 function parse(text){
  if(!text||/^(?:type|write|draft|draw|label|note|tell me|explain|remember|queue) /i.test(text))return null
  // A handoff to Notepad is terminal. Split before parsing the browser
  // prefix, so no command-like words in the note can become more steps.
  const handoff=text.match(/^(.+?)[,.]? (?:and then|then) ((?:open|launch) notepad[,.]? (?:and then|then|and) (?:type|write|enter) .+)$/i)
  if(handoff&&!/\b(?:type|write|draft|enter) /i.test(handoff[1])){
   const plan=parse(handoff[1])
   if(!plan)return null
   if(plan.length>62||plan.some(a=>a.kind==='listTabs')||routing.veto.test(text)||routing.secrets.test(text)||routing.challenge.test(text))invalid()
   const tail=tasks.compile(tasks.parts(handoff[2]),handoff[2])
   if(tail.length!==2||tail[0].value!=='notepad'||tail[1].kind!=='type')invalid()
   return [...plan,tail[0],{...tail[1],blankNoteOnly:true}]
  }
  let q=text.trim().replace(/[.!?]+$/,'')
  const role=control.exec(q)?.[1]
  if(role){
   // Keep numbered overlays on their own path. Never reinterpret a button
   // number as a coordinate in the desktop grid.
   if(engine.direct(q)?.button>0)return null
  }else if(!/\b(?:tabs?|page|search|google|visit|chrome|edge|firefox|brave|comet|go to|open|then|wait for|wait until)\b/i.test(q))return null
  if(/^(list|show|read) (?:my |the |all )?(?:open |browser )*tabs$/i.test(q))return [{kind:'listTabs'}]
  const browser='(?:google chrome|chrome|microsoft edge|edge|firefox|brave|comet)'
  const suffix=q.match(new RegExp('^((?:search |open a new tab|new tab).*) in ('+browser+')$','i'))
  if(suffix)q='in '+suffix[2]+', '+suffix[1]
  const scoped=q.match(new RegExp('^(?:in|using|on|open|launch|start) ('+browser+')(?:,? (?:and then |then |and |to )?)(.+)$','i'))
  if(scoped)q=scoped[2]
  if(scoped&&/^(?:open|launch) notepad (?:then|and)/i.test(q))invalid()
  q=q.replace(/^(open |visit |go to |search )(.+?) in (?:a )?new tab(?= then |$)/i,'new tab then $1$2')
  q=q.replace(/^open (?:a )?new tab (?:for|with) (.+)$/i,'new tab then open $1')
  // "Open YouTube and search for ..." already has a specific provider.
  if(!scoped&&!/\bthen\b|\band (?:click |scroll |zoom |switch to |go back|go forward)/i.test(q)&&requests.parse(q)?.kind==='site')return null
  const parts=q.split(/[,.]?\s+(?:and then|then)\s+|\s+and\s+(?=(?:open (?:a )?new tab|go to |search |switch to |click |scroll |zoom |go back|go forward))/i)
  if(parts.some(s=>/^(type|write|draft|enter) /i.test(s))&&!parts.some(s=>/^search /i.test(s)))return null
  for(let i=0;i+1<parts.length;i++){
   const site=destination(parts[i])
   if(!site||!/^search for /i.test(parts[i+1]))continue
   const combined='open '+site+' and '+parts[i+1]
   if(requests.parse(combined)?.kind==='site')parts.splice(i,2,combined)
  }
  const special=parts.some(s=>control.exec(s)?.[1]||tab(s)||/^wait (?:for|until) (?:the )?(?:button |link )?.{1,72}$/i.test(s)||((scoped||parts.length>1)&&destination(s))||/^find .+ on (?:this|the) page$/i.test(s))
  const search=parts.some(s=>/^(?:search |google )/i.test(s)||requests.parse(s)?.kind==='site')
  if(!special&&!(search&&(scoped||parts.length>1))&&!(scoped&&/^(?:(?:open )?(?:a )?new tab|next tab|previous tab)$/i.test(parts[0])))return null
  if(parts.length+!!scoped>64||routing.veto.test(text)||routing.secrets.test(text)||routing.challenge.test(text))invalid()
  const plan=scoped?[engine.direct('open '+scoped[1])]:[]
  if(scoped&&plan[0]?.kind!=='open')invalid()
  for(const raw of parts){
   const s=raw.trim()
   if(!s||s.length>500||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(s))invalid()
   const wait=s.match(/^wait (?:for|until) (?:the )?(?:(button|link) )?(.{1,72}?)(?: to appear| appears| is visible)?$/i)
   if(wait){
    if(!plan.length&&!/\b(?:page|button|link|tab)\b/i.test(s))return null
    const role=wait[1]?.toLowerCase(),label=engine.norm(wait[2])
    const choices=role?label.split(/ +or +/):[label]
    if(!label||choices.length>3||new Set(choices).size!==choices.length||
       choices.some((c,i)=>!c||i>0&&/^(?:the )?(?:link|button) |^(?:click|tap|press|choose|select|open|go to) /i.test(c)))invalid()
    plan.push({kind:'waitControl',label,role,...(choices.length>1?{alternatives:choices}:{})})
    continue
   }
   // Bind a pronoun only to the immediately preceding explicit role.
   // Re-observe the document for the click. Never reuse old coordinates.
   if(/^(?:click|tap|choose|select)(?: on)? (?:it|that|that (?:link|button))$/i.test(s)){
    const last=plan[plan.length-1]
    if(last?.kind!=='waitControl'||!last.role||/ (button|link)$/i.test(s)&&!s.toLowerCase().endsWith(' '+last.role))invalid()
    plan.push({kind:'click',label:last.label,role:last.role,pageTarget:true,exactTarget:true})
    continue
   }
   const target=tab(s),find=s.match(/^find (.{1,128}) on (?:this|the) page$/i)
   if(target){plan.push(target);continue}
   if(find){plan.push({kind:'pageFind',value:find[1]});continue}
   const home=destination(s)
   if(home){
    plan.push(plan.length?{kind:'browse',provider:'home',value:home}:{kind:'open',value:home})
    continue
   }
   const site=requests.parse(s)
   const a=site?.kind==='site'?site:engine.direct(s.replace(control,'click '))
   if(!a||a.project)invalid()
   if(a.kind==='click'&&a.label){
    a.pageTarget=true
    a.role=control.exec(s)?.[1]?.toLowerCase()
   }
   if(['site','search'].includes(a.kind)){
    if(!a.value||a.value.length>160||/[\r\n]/.test(a.value))invalid()
    // An unscoped initial search uses the OS default. Later searches stay
    // in the browser established by the preceding step.
    plan.push(plan.length?{kind:'browse',value:a.value,provider:a.provider||'google'}:a)
   }else if(a.kind==='key'&&(tasks.navigation.includes(a.value)||tasks.tabs.includes(a.value))||
            a.kind==='scroll'||a.kind==='window'||a.kind==='click'&&a.label||
            a.kind==='open'&&a.value!=='terminal')plan.push(a)
   else invalid()
  }
  return plan
 }
 return {parse,resolve,tab,waitingLabel}
})(...(typeof module==='undefined'?[Engine,Requests,Tasks,Routing]:[require('../ui/engine'),require('../ui/requests'),require('../ui/tasks'),require('./routing')]))
if(typeof module!=='undefined')module.exports=BrowserTasks
