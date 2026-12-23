// Deliberate, local procedural memory. Never store model output, labels,
// transcripts, URLs, typed content or generic native arguments.
const Routines=(()=>{
 const permitted=/^(?:open (?:calculator|notepad|chrome|edge|firefox|paint|explorer|documents|downloads|pictures|clock|calendar)|snap (?:left|right)|maximize|restore|center|scroll (?:up|down)|zoom (?:in|out)|new tab|next tab|previous tab)$/
 const valid=name=>/^[a-z][a-z ]{1,27}$/.test(name)&&!/^(?:cancel|stop|delete|pay|send|yes|no|approve|password|secret|otp|token|pin|key)\b/.test(name)
 const stepList=value=>Array.isArray(value)&&value.length>0&&value.length<=8&&value.every(s=>typeof s==='string'&&permitted.test(s))
 // Only an explicit "when I say" creates a trigger. An old routine with
 // the same display name must never start responding to a bare phrase.
 const mode=/^([a-z]{2,16}(?: [a-z]{2,6})? mode)$/
 const reserved=/\b(?:stop|cancel|approve|no|yes|pay|password|delete|run|send|forget|preview|show|help|new|open|type|write|tap|click|zoom|scroll|search|label|note|remember|voice|list|command|commands|secret|token|pin|key|private|watch|wait|then|and|not|never|don't|safe|admin|developer|airplane|dark|light)\b/
 const intro=/^when i say\b/
 const normalize=t=>t.trim().toLowerCase().replace(/[.!?]+$/,'').replace(/ +/g,' ')
 function shortcut(raw,stored){
  const q=normalize(raw)
  return intro.test(q)||/^(?:list (?:my )?modes|(?:preview|remove|show) [a-z ]+ mode|preview routine .+)$/.test(q)||
   (mode.test(q)&&Array.isArray(stored)&&stored.some(r=>r?.trigger===true&&r.name===q))
 }
 function parse(raw,stored){
  let text=normalize(raw)
  const rows=Array.isArray(stored)?stored.filter(r=>typeof r?.name==='string'&&valid(r.name)&&stepList(r.steps)).slice(0,8):[]
  const modes=rows.filter(r=>r.trigger===true&&mode.test(r.name)&&!reserved.test(r.name))
  let trigger=false
  if(/^list (?:my )?modes$/.test(text))return {note:modes.map(r=>r.name).join(' · ')||'No saved modes.'}
  if(intro.test(text)){
   const m=text.match(/^when i say ([a-z ]+? mode)(?:[,.:]? +)(.+)$/)
   if(!m||!mode.test(m[1])||reserved.test(m[1]))throw Error('Try “When I say study mode, open Notepad then snap left”.')
   text='remember routine '+m[1]+' as '+m[2]
   trigger=true
  }else if(/^(preview|show|remove) [a-z ]+ mode$/.test(text)&&!text.includes(' routine ')){
   const name=text.slice(text.indexOf(' ')+1)
   if(!modes.some(r=>r.name===name))throw Error('No matching mode. Try “List modes”.')
   text=(text.startsWith('remove ')?'forget':'show')+' routine '+name
  }else if(modes.some(r=>r.name===text))text='run routine '+text
  else if(text.startsWith('preview routine '))text='show '+text.slice(8)
  if(!/^(?:(?:run|remember|forget|show) routine\b|(?:list|show) (?:my )?routines\b)/.test(text))return null
  if(/^(?:list|show) (?:my )?routines$/.test(text))return {note:rows.map(r=>r.name).join(' · ')||'No saved routines.'}
  const match=text.match(/^(run|show|remember|forget) routine (.+?)(?: as (.+))?$/)
  if(!match||!valid(match[2])||!!match[3] !== (match[1]==='remember'))throw Error('Try “Remember routine study as open Notepad then snap left”.')
  const [,verb,name,body]=match
  const row=rows.find(r=>r.name===name)
  if(verb==='remember'){
   const steps=body.split(/,? (?:and )?then /)
   if(!stepList(steps))throw Error('Use up to eight app launches, window layouts or navigation shortcuts.')
   if(row||rows.length===8)throw Error('Forget a routine before replacing it or exceeding eight routines.')
   if(trigger)return {updated:[...rows,{name,steps,trigger:true}],note:'Saved “'+name+'” · '+steps.join(' → ')+'. Say “'+name+'” to run.'}
   return {updated:[...rows,{name,steps}],note:'Saved on this PC. Say “Run routine '+name+'”.'}
  }
  if(!row)throw Error('No matching routine. Try “List routines”.')
  if(verb==='show')return {note:row.steps.join(' → ')}
  if(verb==='forget')return {updated:rows.filter(r=>r!==row),note:'Forgot routine '+name+'.'}
  return {steps:row.steps}
 }
 return {parse,shortcut}
})()
if(typeof module!=='undefined')module.exports=Routines
