// Deliberate, local procedural memory. Never store model output, labels,
// transcripts, URLs, typed content or generic native arguments.
const Routines=(()=>{
 const permitted=/^(?:open (?:calculator|notepad|chrome|edge|firefox|paint|explorer|documents|downloads|pictures|clock|calendar)|snap (?:left|right)|maximize|restore|center|scroll (?:up|down)|zoom (?:in|out)|new tab|next tab|previous tab)$/
 const valid=name=>/^[a-z][a-z ]{1,27}$/.test(name)&&!/^(?:cancel|stop|delete|pay|send|yes|no|approve|password|secret|otp|token|pin|key)\b/.test(name)
 const stepList=value=>Array.isArray(value)&&value.length>0&&value.length<=8&&value.every(s=>typeof s==='string'&&permitted.test(s))
 function parse(raw,stored){
  const text=raw.trim().toLowerCase().replace(/[.!?]+$/,'').replace(/ +/g,' ')
  if(!/^(?:(?:run|remember|forget|show) routine\b|(?:list|show) (?:my )?routines\b)/.test(text))return null
  const rows=Array.isArray(stored)?stored.filter(r=>typeof r?.name==='string'&&valid(r.name)&&stepList(r.steps)).slice(0,8):[]
  if(/^(?:list|show) (?:my )?routines$/.test(text))return {note:rows.map(r=>r.name).join(' · ')||'No saved routines.'}
  const match=text.match(/^(run|show|remember|forget) routine (.+?)(?: as (.+))?$/)
  if(!match||!valid(match[2])||!!match[3] !== (match[1]==='remember'))throw Error('Try “Remember routine study as open Notepad then snap left”.')
  const [,verb,name,body]=match
  const row=rows.find(r=>r.name===name)
  if(verb==='remember'){
   const steps=body.split(/,? (?:and )?then /)
   if(!stepList(steps))throw Error('Use up to eight app launches, window layouts or navigation shortcuts.')
   if(row||rows.length===8)throw Error('Forget a routine before replacing it or exceeding eight routines.')
   return {updated:[...rows,{name,steps}],note:'Saved on this PC. Say “Run routine '+name+'”.'}
  }
  if(!row)throw Error('No matching routine. Try “List routines”.')
  if(verb==='show')return {note:row.steps.join(' → ')}
  if(verb==='forget')return {updated:rows.filter(r=>r!==row),note:'Forgot routine '+name+'.'}
  return {steps:row.steps}
 }
 return {parse}
})()
if(typeof module!=='undefined')module.exports=Routines
