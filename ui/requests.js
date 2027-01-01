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
  // Speech commonly spells out both parts of a percentage. Restrict
  // place values to complete groups so arbitrary words cannot become keys.
  q=q.replace(/\b([1-9]) hundred(?: (?:and )?([1-9]\d?))?\b/g,(_,a,b)=>String(+a*100+Number(b||0)))
     .replace(/\b([1-9]\d{0,2}) thousand(?: (?:and )?([1-9]\d{0,2}))?\b/g,(_,a,b)=>String(+a*1000+Number(b||0)))
     .replace(/\b(\d{1,3}),(\d{3})\b/g,'$1$2')
  const percent=(typeof module==='undefined'?Desktop:require('./desktop')).percent(q)
  if(percent)return {kind:'math',value:percent}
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
 const providers='you ?tube|google maps|maps|google|git ?hub(?: issues| repositories| pull requests| discussions)?|wikipedia|reddit|bing|duck ?duck ?go|spotify|amazon|stack ?overflow|hacker ?news|mdn|arxiv|x'
 const before=new RegExp('^(?:(?:on|in|open|launch|go to|use) )?('+providers+')[,. ]+ *(?:(?:and then|then|and|to) )?(?:search(?: for)?|look up|find) (.+)$','i')
 const after=new RegExp('^(?:search(?: for)?|look up|find) (.+) (?:on|in|using) ('+providers+')[.!?]*$','i')
 const site=new RegExp('^search ('+providers+') for (.+)$','i')
 function parse(text){
  if(!text||text.length>500||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  if(/^(?:draw freehand|open (?:a )?sketchpad|freehand drawing)[.!?]*$/i.test(text.trim()))return {kind:'play',provider:'studio',value:'freehand'}
  const diagram=text.trim().match(/^(?:please )?(?:(?:draw|create|make|show) (?:a )?)?((?:flow ?chart|bar chart)\b.{0,190})$/i)
  if(diagram)return {kind:'play',provider:'studio',value:diagram[1]}
  const play=text.trim().replace(/^(?:please )?/i,'').replace(/[.!?]+$/,'')
  if(/^play (?:2048|20 48|twenty forty[ -]eight) (?:until|to|up to) (?:the |a )?128(?: tile)?$/i.test(play))
   return {kind:'play',provider:'board',value:'128'}
  if(/^play (?:the game )?(?:2048|20 48|twenty forty[ -]eight|two thousand (?:and )?forty[ -]eight)(?: to (?:a score of )?300)?$/i.test(play))
   return {kind:'play',provider:'board',value:'2048'}
  const movie=play.match(/^(?:play|watch) (?:a video (?:of|about) )?(.{1,120}?) on you ?tube$/i)||play.match(/^play (?:a |the )?(?:you ?tube )?video (?:of |about |for )?(.{1,120})$/i)
  if(movie && movie[1].trim()&&!/\b(?:then|password|token|bank|pin|otp|payment|secret|credentials)\b|@|:\/\/|\d{5}/i.test(movie[1]))return {kind:'play',provider:'video',value:movie[1].trim()}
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
  const scoped=text.match(/^(?:in|on|open|launch|start) (?:the )?([\p{L}\d][\p{L}\d .+&'’()-]{0,59}?)(?:,? +(?:and then |then |and |to )?|: +)(?=(?:put|fill|click|tap|select|press|scroll|type|write|enter|snap|move|zoom|go|refresh|reload|maximize|minimize|restore|new tab|next tab|previous tab|search for|look up|find|show grid)\b)(.+)$/iu)
  if(!scoped||/^(?:a|my|an)$/i.test(scoped[1])||/\b(?:and|then|type|click|run|execute|using|with|or)\b/i.test(scoped[1]))return null
  const app=scoped[1].trim().replace(/ (app|application)$/i,'')
  const current=/^(?:(?:this|current|active) )?(?:app|window|website|page|site|tab)$/i.test(scoped[1])
  const action=reverseField(scoped[2]).replace(/^(?:tap|select|click on) /i,'click ').replace(/^(?:write|enter) /i,'type ')
  return {app:current?'':app,action}
 }
 // A form value stays literal even if it contains a conjunction. No Enter.
 function reverseField(text){
  // Resolve the field by its accessible name instead of typing wherever
  // focus happens to land. No Enter or implicit form submission.
  const named=text.match(/^(?:click|tap|select|focus)(?: on)? (?:the )?(city|title|first name|last name|company|country|subject|search|filter)(?: box| field| bar)?,? (?:and then|then|and) (?:type|enter|write) (.{1,120})$/i)
  if(named)return 'fill '+named[1]+' with '+named[2]
  const match=text.match(/^(?:put|type|enter|write) (.{1,110}?) (?:in|into) (?:the )?(city|title|first name|last name|company|country|subject|search|filter)(?: field| box)?[.!?]?$/i)
  return match?'fill '+match[2]+' with '+match[1]:text
 }
 function field(text){
  const m=text.match(/^fill (?:the )?(city|title|first name|last name|company|country|subject|search(?: box)?|find|filter)(?: field)? with (.{1,120})$/i)
  if(!m||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  return {name:m[1].toLowerCase(),text:m[2]}
 }
 // Multiple fields require a distinct "fill form" prefix so an ordinary
 // draft containing commas or commands always remains a single literal.
 function fields(text){
  const m=text.match(/^fill (?:in )?(?:(?:the|this) )?form[,: ]+(.{1,420})$/i)
  if(!m)return null
  const items=m[1].replace(/[, ]+(?:do not|don['’]t) submit[.!]?$/i,'').split(/\s*[,;]\s*| +(?:and |then )(?=(?:city|title|first name|last name|company|country|subject)\b)/i)
  const values=[]
  for(const part of items){
   const p=part.trim().match(/^(?:and )?(city|title|first name|last name|company|country|subject)(?: *[:=] *| +(?:is |with )?)(.{1,80})$/i)
   if(!p||/[\x00-\x1f\u202a-\u202e\u2066-\u2069@]|\d{5,}|\b(?:then|submit|send|pay|delete|click|tap|upload|password|pin|card|secret|bank|sign in|agree|consent|execute)\b/i.test(part))return null
   const name=p[1].toLowerCase(),value=p[2].trim()
   if(!value||values.some(v=>v.name===name))return null
   values.push({name,text:value})
  }
  return values.length&&values.length<=6?values:null
 }
 function formPlan(text){
  text=reverseField(text)
  // Prefixes are explicit local navigation, never instructions from a page.
  const boundary=text.search(/(?:^|,? (?:and then|then|and) )fill /i)
  if(boundary<0)return null
  const body=text.slice(boundary).replace(/^,? (?:and then|then|and) /i,'')
  const group=fields(body)
  const value=group?{fields:group}:field(body)
  if(!value)return null
  const steps=boundary?text.slice(0,boundary).split(/,? (?:and then|then|and) /i):[]
  if(steps.length>6)return null
  const actions=[]
  for(const step of steps){
   const match=step.match(/^(?:click|tap|select) (?:on )?(?:the )?(menu|edit|filter|filters|search|settings|library|view|home|browse|new|more options)(?: button)?$/i)
   if(match)actions.push({kind:'click',label:match[1].toLowerCase()})
   else if(/^scroll (?:up|down)$/i.test(step))actions.push({kind:'scroll',value:step.split(' ')[1].toLowerCase(),x:500,y:500})
   else return null
  }
  return {...value,actions}
 }
 function taskIntent(text){
  return /^(?:navigate|go to|locate|look for|choose|select|find and|help me (?:click|open|find)|sort|filter|expand|collapse|switch to|show only|change (?:the )?view|move to|go through)\b/i.test(text)||
   /^(?:open|launch|in|on|click|tap|scroll|select) .+ (?:and|then) (?:go|look|locate|sort|filter|show|choose|click|tap|select|find|scroll|expand|collapse)\b/i.test(text)
 }
 // Local notebook entries are display data. Never interpolate them into
 // agent input or dispatch them as commands.
 function notebook(raw,stored){
  const q=raw.trim().replace(/[.!?]+$/,'').replace(/ +/g,' ')
  if(!/^(?:(?:search|reset) notebook\b|remember (?!routine\b)|recall\b|forget (?!routine\b)|(?:list|show) (?:my )?(?:memories|tasks)\b|(?:add|finish|reopen) task\b|next task\b|what(?:'s| is) my )/i.test(q))return null
  const safe=s=>typeof s==='string'&&s.length>0&&s.length<=100&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069@:/\\]|\d{5,}|\b(?:password|passcode|secret|pin|card|token|api key|bank|otp|cvv|private key|credentials?|phone|address|account number|ssn|recovery phrase)\b/i.test(s)
  const rows=(Array.isArray(stored)?stored:[]).filter(r=>Array.isArray(r)&&r.length===3&&['fact','todo','done'].includes(r[0])&&safe(r[1])&&safe(r[2])).slice(0,20)
  if(/^reset notebook$/i.test(q))return {message:'Notebook cleared.',updated:[],review:true}
  const search=q.match(/^search notebook (.+)$/i)
  if(search){
   const key=search[1].toLowerCase()
   const matches=rows.filter(([,k,v])=>[k,v].some(t=>t.toLowerCase().includes(key)))
   return {message:matches.map(([kind,k,v])=>kind==='fact'?k+' · '+v:(kind==='done'?'✓ ':'○ ')+k).join('\n')||'No matching entries.'}
  }
  const task=/^(?:add|finish|reopen|next) task\b|^(?:list|show) (?:my )?tasks\b|^forget task\b/i.test(q)
  const group=rows.filter(r=>(r[0]!=='fact')===task)
  if(/^(list|show) (my )?(memories|tasks)$/i.test(q))return {message:group.map(([s,k])=>(s==='done'?'✓ ':s==='todo'?'○ ':'')+k).join('\n')||'Nothing saved yet.'}
  if(/^next task$/i.test(q))return {message:group.find(r=>r[0]==='todo')?.[1]||'No open tasks.'}
  const fact=q.match(/^remember (?:(?:that )?(?:my )?)(.{1,36}?) is (.+)$/i)
  const match=q.match(/^(recall|what(?:'s| is) my|forget task|forget|add task|finish task|reopen task) (.+)$/i)
  const op=fact?'remember':match?.[1].toLowerCase()
  const key=(fact?.[1]||match?.[2]||'').trim().replace(/^my /i,'').toLowerCase()
  const value=fact?.[2]||key
  if(!op||!safe(key)||!safe(value))return {message:'Use short, non-private text. Try “Remember my project is Maple” or “Add task review slides”.'}
  const row=group.find(r=>r[1]===key)
  if(op==='recall'||op.startsWith('what'))return {message:row?key+' · '+row[2]:'No saved memory for '+key+'.'}
  if(op==='remember'||op==='add task'){
   if(row)return {message:'Already saved. Forget this entry first to replace it.'}
   if(rows.length>=20)return {message:'Notebook full. Forget an entry first.'}
   return {message:task?'Task added.':'Remembered on this PC.',updated:[...rows,[task?'todo':'fact',key,value]]}
  }
  if(!row)return {message:'No matching entry.'}
  if(op.startsWith('forget'))return {message:'Entry removed.',updated:rows.filter(r=>r!==row)}
  return {message:op==='finish task'?'Task completed.':'Task reopened.',updated:rows.map(r=>r===row?[op==='finish task'?'done':'todo',key,key]:r)}
 }
 // Resolve a user-named destination and a terminal goal without treating
 // arbitrary page text as instructions. Preserve the entire value.
 function guided(text){
  if(text.length>200||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  const m=text.match(/^(?:in|on|inside) (?:the )?([\p{L}\d][\p{L}\d .+&'()-]{0,48}?),? (go to|open|wait for) (?:the )?(library|filters?|browse|home|menu|view|edit|search)(?: section| button| tab)?,? (?:and then|then|and) (.+)$/iu)
  if(!m)return null
  const [,name,verb,label,tail]=m
  const wait=verb.toLowerCase()==='wait for'
  const goal=wait?tail.replace(/^(?:click|tap|select) it,? (?:and then|then|and) /i,''):tail
  if(wait&&goal===tail)return null
  const prefix='In '+name+' tap '+label+' then '
  const query=goal.match(/^(?:look for|find|search for|look up) (.{1,120})$/i)
  const place=goal.match(/^set (?:the )?(city|country|first name|last name|title|subject|company|filter) to (.{1,110})$/i)
  const route=query?appLookup(prefix+'search for '+query[1]):place?placement(prefix+'type '+place[2]+' into '+place[1]):null
  if(!route)return null
  return {...route,wait}
 }
 // A terminal placement is compiled before browser shortcuts. Only parse
 // the navigation prefix. Never split or dispatch words within the value.
 function placement(text){
  if(text.length>220||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  const scope=context(text)
  const route=scope?.action.match(/^((?:(?:(?:click|tap|select) (?:the )?(?:menu|edit|filters?|search|browse|settings|library|home|view|more options)(?: button)?|scroll (?:down|up)),? (?:and then|then|and) ){1,4})((?:put|type|enter|write) .+)$/i)
  if(!route)return null
  const tail=reverseField(route[2])
  const value=field(tail)
  if(!value||/\b(?:then|click|tap|submit|press|open|launch|pay|send|delete|install|approve|password|otp|pin|token|secret|never|don't|do not)\b|@|:\/\/|\d{5}/i.test(value.text))return null
  const action=route[1]+tail
  const plan=formPlan(action)
  if(!plan)return null
  const labels=plan.actions.filter(a=>a.kind==='click').map(a=>a.label)
  return labels.length===new Set(labels).size?{app:scope.app,action}:null
 }
 // Explicit in-app lookups never use a web provider or a keyboard shortcut.
 function appLookup(text){
  if(text.length>220||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(text))return null
  const scope=context(text)
  if(!scope||/^(?:(?:google )?chrome|(?:microsoft )?edge|firefox|brave|comet|browser)$/i.test(scope.app))return null
  // Resolve navigation only before a terminal search. Never split its value.
  const route=scope.action.match(/^((?:(?:(?:click|tap|select) (?:the )?(?:library|filters?|search|browse|settings|home)(?: button)?|scroll (?:down|up)),? (?:and then|then|and) ){1,4})(?:search for|look up) (.{1,120})$/i)
  const query=route?[null,route[2]]:scope.action.match(/^(?:search for|look up) (.{1,120})$/i)
  if(!query||parse(text)?.kind==='site'||/\b(?:then|after that|click|tap|submit|press enter|open|launch|type|pay|send|delete|install|approve|password|otp|pin|token|secret|never|don't|do not)\b|@|:\/\/|\d{5}/i.test(query[1]))return null
  const action=(route?route[1]:'')+'fill Search with '+query[1]
  const plan=formPlan(action)
  if(!plan)return null
  const clicks=plan.actions.filter(a=>a.kind==='click').map(a=>a.label)
  return clicks.length===new Set(clicks).size?{app:scope.app,action}:null
 }
 return {notebook,parse,math,context,field,fields,formPlan,taskIntent,appLookup,placement,guided}
})()
if(typeof module!=='undefined')module.exports=Requests
