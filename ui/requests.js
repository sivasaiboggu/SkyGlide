// Direct requests are parsed before a general plan. Only original user text can
// enter these routes. No screen label or model output becomes an instruction.
const Requests=(()=>{
 const digits='zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty'.split(' ')
 const tens='zero ten twenty thirty forty fifty sixty seventy eighty ninety'.split(' ')
 const number=s=>s.replace(/\b(twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)(?:[ -](one|two|three|four|five|six|seven|eight|nine))?\b/g,(_,t,u)=>String(tens.indexOf(t)*10+(u?digits.indexOf(u):0))).replace(/\b[a-z]+\b/g,w=>digits.includes(w)?String(digits.indexOf(w)):w)
 function math(raw){
  let q=raw.toLowerCase().trim().replace(/[.!?]+$/,'').replace(/ +/g,' ')
  const app='(?:the )?(?:windows |microsoft )?(?:calc|calci|calculator|calculater|calculatr|calulator|calclator|calculate or)(?: app)?'
  const first=new RegExp('^(?:(?:open|launch|start|use|using|in|on) )?'+app+'[, :] *(?:(?:and then|then|and|to) )?(.+)$')
  const last=new RegExp('^(.+) (?:on|in|using|with) '+app+'$')
  const match=q.match(first)||q.match(last)
  if(!match)return null
  q=number(match[1].replace(/^(?:please )?(?:what is |calculate |compute |do |evaluate )/,''))
  const verbs={add:'+',subtract:'-',multiply:'*',divide:'/'}
  const pair=q.match(/^(add|subtract|multiply|divide) ([\d.]+) (and|to|from|by) ([\d.]+)$/)
  if(pair){
   const [,v,a,join,b]=pair
   if(!({add:['and','to'],subtract:['from','and'],multiply:['by','and'],divide:['by']})[v].includes(join))return null
   q=join==='from'?b+'-'+a:a+verbs[v]+b
  }
  q=q.replace(/\bplus\b/g,'+').replace(/\bminus\b/g,'-').replace(/times|multiplied by|×/g,'*').replace(/divided by|÷/g,'/')
  const m=q.match(/^(?:(add|subtract|multiply|divide) )?(\d{1,10}(?:\.\d{1,5})?) *([+*/x-]) *(\d{1,10}(?:\.\d{1,5})?)$/)
  if(!m)return null
  const op=m[3]==='x'?'*':m[3]
  if(m[1]&&verbs[m[1]]!==op)return null
  const a=String(Number(m[2])),b=String(Number(m[4]))
  return {kind:'math',value:a+op+b}
 }
 const providers='you ?tube|google maps|maps|google|git ?hub|wikipedia|reddit|bing|duck ?duck ?go|spotify|amazon'
 const before=new RegExp('^(?:(?:on|in|open|launch|go to|use) )?('+providers+')[,. ]+ *(?:(?:and then|then|and|to) )?(?:search(?: for)?|look up|find) (.+)$','i')
 const after=new RegExp('^(?:search(?: for)?|look up|find) (.+) (?:on|in|using) ('+providers+')[.!?]*$','i')
 const site=new RegExp('^search ('+providers+') for (.+)$','i')
 function parse(text){
  if(!text||text.length>500||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  const calc=math(text)
  if(calc)return calc
  const query=text.replace(/^(open |go to )?(wikipedia)\.org([, ]+)/i,'$1$2$3')
  const m=query.match(before)||query.match(site)
  const r=m?null:text.match(after)
  if(m||r){
   const provider=(m?m[1]:r[2]).toLowerCase().replace(/ /g,'')
   const value=(m?m[2]:r[1]).trim()
   if(!value||value.length>160)return null
   return {kind:'site',provider:provider==='googlemaps'?'maps':provider,value}
  }
  const note=text.match(/^(?:(?:in|using|open|launch|start) (?:the )?(?:windows )?(?:note ?pad|notes)[, ]+ *(?:(?:and then|and|then|to) )?(?:write|type|enter|draft) (.+)|(?:type|write|draft) (.+) in (?:the )?(?:windows )?(?:note ?pad|notes)[.!?]*)$/i)
  if(note)return {kind:'note',value:note[1]||note[2]}
  return null
 }
 // A window name is a selector, never executable text. Keep the action
 // separate so typing can contain commas, "and" and "then" literally.
 function context(raw){
  const text=raw.trim().replace(/^(?:inside|within) /i,'in ')
  const scoped=text.match(/^(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'’()-]{0,59}?)(?:,? +(?:and then |then |and |to )?|: +)(?=(?:click|tap|select|press|scroll|type|write|enter|snap|move|zoom|go|refresh|reload|maximize|minimize|restore|new tab|next tab|previous tab|search for|look up|find|show grid)\b)(.+)$/iu)
  if(!scoped||/^(?:a|my|an)$/i.test(scoped[1])||/\b(?:and|then|type|click|run|execute|using|with|or)\b/i.test(scoped[1]))return null
  const app=scoped[1].trim().replace(/ (app|application)$/i,'')
  const current=/^(?:(?:this|current|active) )?(?:app|window|website|page|site|tab)$/i.test(scoped[1])
  const action=scoped[2].replace(/^(?:tap|select|click on) /i,'click ').replace(/^(?:write|enter) /i,'type ')
  return {app:current?'':app,action}
 }
 return {parse,math,context}
})()
if(typeof module!=='undefined')module.exports=Requests
