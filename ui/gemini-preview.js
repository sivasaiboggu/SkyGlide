// Pure planning helpers. Only the native host can deliver input.
const GeminiGuide=(()=>{
 function parse(text){
  // Require a direct address. Quoted requests and bare app names stay local.
  const addressed=/^gemini[, :]\s*(?:(?:could|would|can) you\s+)?(?:please\s+)?(task|preview|act|guide me)(?:[,:]?\s+(.+))?$/i.exec(text.trim())
  if(addressed){
   const mode=addressed[1].toLowerCase()==='guide me'?'preview':addressed[1]
   text='Gemini '+mode+' '+(addressed[2]||'')
  }
  const natural=/^gemini[, :]\s*(?:(?:could|would|can) you\s+)?(?:please\s+)?((?:zoom (?:in|out)|scroll (?:up|down)|click|double click|right click|go back|go forward|open a new tab)\b.*)$/i.exec(text.trim())
  if(natural)text='Gemini task '+natural[1]
  const task=/^gemini task(?:\s+(flash|helium))?(?:\s+(.+))?$/i.exec(text.trim())
  if(task)return {mode:task[1]?.toLowerCase()||'live',execute:true,task:true,command:(task[2]||'').trim()}
  const act=/^gemini act(?:\s+(flash|helium))?(?:\s+(.+))?$/i.exec(text.trim())
  if(act)return {mode:act[1]?.toLowerCase()||'live',execute:true,command:(act[2]||'').trim()}
  const m=/^gemini (demo|preview|flash|helium|desktop)(?:\s+(.+))?$/i.exec(text.trim())
  if(!m)return null
  const mode=m[1].toLowerCase()
  if(mode==='desktop')return {mode:'live',desktop:true,command:(m[2]||'').trim()}
  return {mode:mode==='preview'?'live':mode,command:mode==='demo'?'':(m[2]||'').trim()}
 }
 // Final, confident speech only. An address requests a consent dialog, never a grant.
 function spoken(raw){
  const text=raw.trim().replace(/^(?:hey[, ]+)?sky *glide[ ,:.!]+/i,'').replace(/[.!?]+$/,'')
  if(!/^gemini[ ,:]/i.test(text))return null
  const request=parse(text)
  if(!request||request.desktop||request.mode!=='live'||!request.command)return null
  if(/\b(?:stop|cancel|never|without|avoid|do not|don['’]?t)\b/i.test(request.command))return null
  if(/\b(?:guide me|show me|point to|where is)\b/i.test(request.command))
   return {mode:'live',command:request.command}
  return request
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
 // The screen, model rationale and speak_text never supply permission.
 const chords=new Map([
  ['ctrl f','find'],['ctrl a','select all'],['ctrl c','copy'],['ctrl z','undo'],
  ['ctrl t','new tab'],['ctrl w','close tab'],['ctrl l','address bar'],
  ['ctrl plus','zoom in'],['ctrl +','zoom in'],['ctrl minus','zoom out'],['ctrl -','zoom out'],
  ['ctrl 0','reset zoom'],['tab','tab'],['shift tab','shift tab'],['enter','enter'],
  ['esc','escape'],['space','space'],['alt left','go back'],['alt right','go forward']
 ])
 const pointer=t=>['click','right_click','double_click','scroll'].includes(t)
 const normal=s=>s.normalize('NFKC').trim().toLowerCase().replace(/\s+/g,' ').replace(/[.!?]+$/,'')
 const forbidden=/\b(?:cancel|stop|never|avoid|without|do not|don['’]t|unless|instead|then|guide me|point to|show me|where is)\b|^(?:hey )?(?:sky ?)?glide$/i
 function plan(proposal,typed,labels,policy){
  const a=proposal.action,command=(typed||proposal.transcribed_command).trim()
  const q=normal(command).replace(/^(?:(?:can|could|would) you )?(?:please )?/,'')
   .replace(/^(?:click|tap) on /,'click ').replace(/^open a new tab$/,'new tab')
  if(proposal.status!=='continue'||!q||policy.noise(command)||forbidden.test(q)||
     policy.challenge.test(command)||policy.secrets.test(a.text)||policy.challenge.test(a.text)||
     /(?:AIza|AQ\.)[\w.-]{12,}/.test(command+' '+a.text))throw Error('Use one clear, public action. Nothing sent.')
  let value='',point=null,routine=false
  const kind=a.type
  if(pointer(kind)){
   if(kind==='scroll'){
    if(!['up','down','left','right'].includes(a.scroll_direction))throw Error('Unknown scroll direction.')
    value=a.scroll_direction
    routine=q==='scroll '+value
   }else{
    const verb=kind.replace('_',' ')
    const name=normal(a.text)
    const named=kind==='click'?q.replace(/^(?:open|select|choose|visit|go to|navigate to|tap) /,'click '):q
    routine=!!name&&!!matchLabel(name,labels)&&named.startsWith(verb+' ')&&
     normal(label(named.slice(verb.length+1)))===name&&policy.neutral.test(name)
   }
   point=target(a,labels)
  }else if(kind==='type'){
   value=a.text
   if(!value||value.length>240||/[\r\n\t]/.test(value))throw Error('Use one short line.')
   // A webpage must never supply the text to paste.
   if(command.replace(/^(?:type|write|enter)\s+/i,'')!==value||!/^(?:type|write|enter)\s+/i.test(command))
    throw Error('Ask to type the exact text. Nothing pasted.')
   routine=true
  }else if(kind==='hotkey'||kind==='zoom_in'||kind==='zoom_out'){
   value=kind==='hotkey'?chords.get(a.keys.map(s=>s.toLowerCase()).join(' ')):kind.replace('_',' ')
   if(!value)throw Error('Unsupported shortcut. Nothing sent.')
   routine=['zoom in','zoom out','reset zoom','find','tab','shift tab','new tab','address bar','go back','go forward'].includes(value)&&
    [value,'press '+value].includes(q)
  }else if(kind==='wait')routine=true
  else throw Error('Unknown action. Nothing sent.')
  return {kind,value,point,command,routine,review:proposal.needs_confirmation===true,expected:a.text}
 }
 function assess(step,actual,title,policy){
  if(!actual||typeof actual.label!=='string'||typeof actual.review!=='boolean')throw Error('Cannot verify the target.')
  if(step.field&&actual.label!==step.field)throw Error('The named field changed. Nothing entered.')
  const name=actual.label,context=[title,name,step.command,step.expected,step.value].join(' ')
  if(policy.secrets.test(context)||policy.challenge.test(context)||policy.privateView.test(name))
   throw Error('Protected control. Complete this step yourself.')
  const risks=policy.risks({kind:'click',value:context},title)
  if(step.kind==='hotkey'&&step.value==='enter'&&!risks.includes('send'))risks.push('send')
  const mismatch=pointer(step.kind)&&step.kind!=='scroll'&&(!name||normal(name)!==normal(step.expected))
  const review=actual.review||step.review||!step.routine||mismatch||!!risks.length||
   policy.sensitive.test(context)||policy.privateView.test(context)||/\b(settings|preferences|confirm|submit|allow|install)\b/i.test(context)
  return {review,risks}
 }
 // Parse a user-authored draft contract once. The model may choose a route
 // to a field, but never its name or content. Do not bind task text from
 // the screen, generated transcripts, comments or quoted instructions.
 // Only after local routing declines. This produces a review, never a grant.
 function ordinary(raw,policy){
  const command=raw.trim()
  if(!command||command.length>500||policy.noise(command)||policy.secrets.test(command)||
     policy.privateView.test(command)||policy.challenge.test(command)||policy.sensitive.test(command)||
     /@|\d{5,}|:\/\/|\b(?:stop|cancel|don't|don’t|do not|never|without|avoid|unless|instead)\b/i.test(command)||
     /^(?:(?:hey|ok|okay) )?(?:sky ?)?glide[.!?]*$/i.test(command)||
     /^(?:type|write|dictate|paste|note)\b/i.test(command))return null
  if(/\b(guide me|show me|where is|point to|explain|how do i|how can i)\b/i.test(command))
   return {mode:'live',command}
  if(!/\s/u.test(command)||/^(?:why|what|when|who|is|are|does|did|tell me)\b/i.test(command))return null
  return {mode:'live',command,task:true,execute:true}
 }
 function draftContract(command,policy){
  if(!command||command.length>500)return []
  const clauses=command.trim().split(/\s+(?:and\s+)?then\s+/i)
  const drafts=[]
  for(const clause of clauses){
   const match=clause.match(/^(?:please )?(?:fill|set) (?:the )?(?:field )?"([^"\\]{1,60})" (?:with|to) "([^"\\]{1,120})"[.!]?$/iu)
   const reverse=clause.match(/^(?:please )?(?:put|type|enter|write) "([^"\\]{1,120})" (?:in|into) (?:the )?(?:field )?"([^"\\]{1,60})"[.!]?$/iu)
   const direct=match||clause.match(/^(?:(?:can|could|would) you )?(?:please )?fill (?:the )?([\p{L}\p{M}0-9 ]{1,60}?) field with ([\p{L}\p{M}0-9 -]{1,120})[.!?]?$/iu)
   const inverse=reverse||clause.match(/^(?:(?:can|could|would) you )?(?:please )?put ([\p{L}\p{M}0-9 -]{1,120}?) (?:in|into) (?:the )?([\p{L}\p{M}0-9 ]{1,60}) field[.!?]?$/iu)
   if(!direct&&!inverse){
    if(drafts.length)throw Error('Keep the draft at the end of this task.')
    continue
   }
   const field=direct?direct[1]:inverse[2],value=direct?direct[2]:inverse[1]
   if(!match&&!reverse&&/\b(and|or|if|unless|instead|except|without|not|never|from|click|tap|copy|paste|screen|this|that|there|it|into|in|with|field|stop|cancel)\b/i.test(field+' '+value))
    throw Error('Use quotes around the field and exact draft.')
   if(!field.trim()||field.trim()!==field||!value.trim()||value.trim()!==value||
      !/^[\p{L}\p{M}][\p{L}\p{M}\p{N} ._()-]*$/u.test(field)||
      /[\x00-\x1f\u202a-\u202e\u2066-\u2069@]|:\/\/|\d{5}|\b(?:card|bank|key|pin|cvv|verification|token|account|login|payment|address|phone|secret|credentials|install|upload|submit|send|pay|delete)\b/i.test(clause)||
      policy.secrets.test(clause)||policy.challenge.test(clause)||policy.privateView.test(clause)||policy.sensitive.test(clause)||
      drafts.some(d=>normal(d.field)===normal(field)))throw Error('Use unique public fields and non-private values.')
   drafts.push({field,value})
  }
  return drafts
 }
 // Only an explicit task grant can advance. Never replace the original goal
 // with a later transcript, rationale, page label or response.
 function taskPlan(turn,p,labels,policy){
  if(!turn.task)return plan(p,turn.command,labels,policy)
  if(!turn.goal){
   const goal=(turn.command||p.transcribed_command).trim()
   const parts=goal.split(/\s+(?:and\s+)?then\s+/i)
   if(!goal||goal.length>500||policy.secrets.test(goal)||policy.privateView.test(goal)||
      parts.some(q=>!q.trim()||policy.noise(q)||forbidden.test(normal(q))||policy.challenge.test(q)))
    throw Error('Use a clear public task. Nothing sent.')
   turn.goal=goal
   turn.parts=parts
   turn.drafts=draftContract(turn.command,policy)
   turn.written=0
   turn.completed=[]
  }
  const n=turn.completed.length-(turn.implicitWaits||0)
  // A draft alone grants no navigation. After the first write, even a
  // previously permitted navigation could submit or abandon this form.
  if(turn.drafts.length&&(turn.written||turn.parts.length===turn.drafts.length)&&
     !['type','wait','scroll'].includes(p.action.type))
   throw Error('Stopped before an unrelated action in a draft. Check the form.')
  if(turn.drafts.length&&p.action.type==='type'){
   const pending=turn.parts.slice(n,turn.parts.length-turn.drafts.length)
   if(pending.some(part=>/^(?:(?:can|could|would) you )?(?:please )?(?:click|open|tap|select|choose|visit|navigate to|go to)\s/i.test(part)))
    throw Error('Requested navigation has not run. No draft entered.')
   const draft=turn.drafts[turn.written]
   if(!draft||draft.value!==p.action.text)throw Error('The proposed draft does not match the next requested value. Nothing entered.')
   const step=plan(p,'type '+draft.value,[],policy)
   step.field=draft.field
   step.expected=draft.field
   step.signature=JSON.stringify(['type',draft.field])
   return step
  }
  // Beyond explicit clauses only reviewed navigation may be proposed.
  // Never replay literal typing using an earlier clause.
  if(n>=turn.parts.length&&p.action.type==='type')throw Error('Ask to type the exact text. Nothing pasted.')
  const part=turn.parts[n]||turn.parts[turn.parts.length-1]
  // An exact terminal condition narrows an explicitly requested navigation.
  // Only strip it on a click, never from a literal, shortcut or a negation.
  const instruction=p.action.type==='click'&&visibleGoal(part)&&!forbidden.test(normal(part))
    ?part.replace(/\s+until\s+.+$/iu,''):part
  const step=plan(p,instruction,labels,policy)
  step.implicitWait=step.kind==='wait'&&!/^(?:please )?wait\b/i.test(part)
  // A broader goal is not a reusable grant for an unrequested click.
  if(n>=turn.parts.length&&step.kind!=='wait')step.routine=false
  // Scroll, wait and shortcuts have no target label. Never let unused model
  // fields or minor coordinate drift reset the repetition counter.
  const click=pointer(step.kind)&&step.kind!=='scroll'
  const name=click?normal(step.expected):''
  const region=click&&!name?step.point.map(n=>Math.round(n/50)):null
  step.signature=JSON.stringify([step.kind,normal(step.value),name,region])
  if(turn.completed.slice(-6).filter(x=>x===step.signature).length>=2)
   throw Error('Stopped before repeating the same action a third time.')
  return step
 }
 // A user-specified stopping condition has no input authority. Screen
 // content can only stop the session. It cannot supply another instruction.
 function visibleGoal(command){
  if(!command||command.length>500||/^(?:type|write|enter|dictate)\b/i.test(command.trim()))return ''
  const m=command.match(/\buntil\s+(?:"([^"]{1,80})"|“([^”]{1,80})”|([\p{L}\p{M}0-9 _()-]{1,80}?))\s+(?:appears|is visible|is shown)[.!?]?$/iu)
  return (m?.[1]||m?.[2]||m?.[3]||'').trim()
 }
 // Parse only the original user request. No planner output is accepted
 // as the next application, action or literal. Never share the local tail.
 function handoff(raw,policy,tasks){
  const match=raw.trim().match(/^(.+?\buntil\s+(?:"[^"]{1,80}"|“[^”]{1,80}”|[\p{L}\p{M}0-9 _()-]{1,80}?)\s+(?:appears|is visible|is shown))[,\s]+(?:and\s+)?then\s+((?:open|launch)\s+.+)$/iu)
  if(!match)return null
  const [,command,local]=match
  const fail=()=>{throw Error('Use a public target and an explicit safe local app action.')}
  if(raw.length>500||!visibleGoal(command)||!ordinary(raw,policy)?.task||
     /^(?:type|write|dictate|paste|fill|set|enter|note)\b/i.test(command)||
     /["“”]/.test(command.split(/\buntil\s+/i)[0])||tasks.blocked.test(raw))fail()
  const actions=tasks.compile(tasks.parts(local),local)
  const [first,...tail]=actions
  if(first.kind!=='open'||!['notepad','calculator','paint','chrome','edge','browser','firefox','explorer'].includes(first.value))fail()
  for(const step of tail){
   if(step.kind==='type'&&first.value==='notepad'&&tail.length===1){
    step.blankNoteOnly=true
    continue
   }
   if(step.kind==='window'&&step.value!=='minimize'||step.kind==='scroll'||
      step.kind==='key'&&['zoom in','zoom out','reset zoom','next tab','previous tab'].includes(step.value))continue
   fail()
  }
  return {command,local,actions}
 }
 function observed(goal,labels){
  if(!goal||!Array.isArray(labels))return false
  const normalize=s=>s.normalize('NFC').trim().replace(/\s+/g,' ').toLowerCase()
  return labels.filter(row=>Array.isArray(row)&&typeof row[0]==='string'&&
   normalize(row[0])===normalize(goal)&&row.length>=3&&row.slice(1,3).every(n=>Number.isInteger(n)&&n>=0&&n<=1000)).length===1
 }
 // A provider cannot certify its own effects. Use only local receipts.
 function receipt(result,kind){
  if(result==='verified'&&kind==='type')return 'Text verified in the field.'
  if(result==='waited'&&kind==='wait')return 'Wait complete.'
  if(result==='sent')return 'Input sent. Check the result on screen.'
  throw Error('Unexpected input receipt. Check the window before retrying.')
 }
 function outcome(status,steps,verified){
  if(status==='error')return 'Task stopped. Check the screen before retrying.'
  if(!steps)return 'No input was sent. Check the target and try again.'
  if(verified===steps)return 'Text verified in the field.'
  return 'I sent input but could not verify the whole task. Check the screen.'
 }
 return {handoff,ordinary,draftContract,visibleGoal,observed,receipt,outcome,parse,spoken,label,matchLabel,target,plan,taskPlan,assess,pointer}
})()
if(typeof module!=='undefined')module.exports=GeminiGuide
