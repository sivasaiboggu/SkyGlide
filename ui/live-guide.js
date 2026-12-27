// Local, read-only observation. Store no screenshots, page text or action tickets.
const LiveGuide=(()=>{
 const E=typeof module==='undefined'?Engine:require('./engine.js')
 const A=typeof module==='undefined'?Assisted:require('./assisted.js')
 const P=typeof module==='undefined'?Routing:require('../core/routing.js')
 const watch=/^(?:(?:watch|wait) for|(?:tell|let) me (?:know )?when)\s+(.+?)(?: (?:appears|shows up|is visible))?[.!?]*$/i
 const follow=/^(?:again|once more|do that again|a little more|a bit further|the other way|go the other way|other direction|(?:now )?(?:highlight|circle|point to) (?:it|that|that one)|फिर से|थोड़ा और|दूसरी तरफ|మళ్ళీ|మళ్లీ|ఇంకా కొంచెం|మరో వైపు)[.!?।]*$/i
 // An explicit role belongs to the browser sequence parser. A plain
 // "watch for" request remains a read-only observation even with a role.
 const accepts=q=>follow.test(q)||watch.test(q)&&!/^wait for (?:the )?(?:button|link) +/i.test(q)
 const safe=s=>typeof s==='string'&&s.trim()&&s.length<=70&&!A.blocked(s)&&!P.privateView.test(s)&&
    !P.sensitive.test(s)&&!/@|\d{5,}|\b(?:then|password|pin|code|secret|private|incognito|wallet|bank)\b/i.test(s)
 function identity(frame){
  if(!frame?.id||!frame.windowId||!frame.pid||!frame.title?.trim()||P.privateView.test(frame.title)||A.blocked(frame.title)||
     /\b(?:private|incognito|bank|wallet|password|payment|medical)\b/i.test(frame.title))throw Error('Choose a non-private window first.')
  return JSON.stringify([frame.windowId,frame.pid,frame.title])
 }
 function label(q){
  const m=q.match(watch)
  if(!m)return ''
  const name=m[1].trim()
  if(!safe(name)||!E.norm(name))throw Error('Watch for one non-private label, for example “Watch for Downloads”.')
  return name
 }
 function hit(frame,wanted){
  // Filter before the model-facing list is capped at 60 items.
  const name=E.norm(wanted)
  const labels=frame.labels.filter(row=>typeof row?.[0]==='string'&&E.norm(row[0])===name)
  const rows=A.observe({...frame,labels},0).controls
  if(rows.length>1)throw Error('Several controls have that name. Use a unique label.')
  return rows[0]
 }
 // Require consecutive readings in the same place. Do not click a match.
 function watcher(wanted){
  let bound='',previous=''
  return frame=>{
   const key=identity(frame)
   if(bound&&key!==bound)throw Error('Window changed. Watch stopped.')
   bound=key
   const row=hit(frame,wanted)
   const stamp=row?JSON.stringify([row.name,row.x,row.y]):''
   const ready=stamp&&stamp===previous
   previous=stamp
   return ready?point(row,'circle'):null
  }
 }
 function point(row,shape){
  return E.check({kind:'point',value:row.name,x:row.x,y:row.y,shape,note:'Found '+row.name+'.'})
 }
 // Save an intent, never the previous coordinates or an executable click.
 function remember(a,frame,now){
  if(!(a.kind==='scroll'&&['up','down'].includes(a.value))&&
      !(a.kind==='point'&&safe(a.value)&&!/^cell \d+$/i.test(a.value)))return null
  try{
   const key=identity(frame)
   if(a.kind==='point'&&!hit(frame,a.value))return null
   return {key,until:now+20000,name:a.kind==='scroll'?'scroll '+a.value:'point to '+a.value,label:a.kind==='point'?a.value:''}
  }catch{return null}
 }
 function repeat(q,ref,frame,now){
  if(!follow.test(q)||!ref||now>=ref.until||ref.key!==identity(frame))throw Error('No recent guide or scroll in this window. Name the control or direction.')
  const request=E.spokenRequest(q,ref,now)
  if(!request)throw Error('Name a control to highlight or a direction to scroll.')
  if(ref.label){
   const row=hit(frame,ref.label)
   if(!row)throw Error('That control is no longer visible.')
   return point(row,request.startsWith('highlight ')?'highlight':'circle')
  }
  const a=E.direct(request)
  if(a?.kind!=='scroll')throw Error('Try “Scroll down” first.')
  return E.check(a)
 }
 // Only an explicit new request can transition from pointing to a reviewed click.
 const activate=/^(?:now )?(?:click|open|activate) (?:it|that|that one)[.!?]*$/i
 function resolveClick(ref,frame,now){
  if(!ref?.label||now>=ref.until||ref.key!==identity(frame)||!safe(ref.label))
   throw Error('Point to one control in this window first.')
  const row=hit(frame,ref.label)
  if(!row)throw Error('That control is no longer visible.')
  return E.check({kind:'click',value:row.name,x:row.x,y:row.y})
 }
 const drawing=/^(?:(?:draw )?(?:a |an )?(?:circle|arrow|box|highlight|underline) |write .+ (?:here|(?:at|near|beside|above|below) .+)|(?:erase|clear|hide|remove) (?:the |all )?(?:ink|drawings?|annotations?|screen notes|screen writing|pointer|marks?|labels?)$)/i
 function scene(raw){
  let q=raw.trim().replace(/[.!?]+$/,'')
  if(!drawing.test(q))return null
  if(/^(clear|erase|hide|remove) /i.test(q))return []
  // The body of a callout is always literal, even if it looks like a command.
  const note=q.match(/^write (.+?) (?:at|near|beside|above|below) (.+)$/i)
  if(note&&!/^(?:number |cell |the (?:cursor|pointer)$)/i.test(note[2])){
   const text=note[1].replace(/^["“](.*)["”]$/,'$1')
   E.checkInk([{shape:'write',text,x:0,y:0}])
   return [{shape:'write',text,label:E.norm(note[2]).replace(/^the /,'')}]
  }
  if(/^write /i.test(q))return E.inkRequest(q)
  q=q.replace(/^(?:draw )?(?:a |an )?(circle|box) (?:around |on )?/i,(_,s)=>s.toLowerCase()==='box'?'highlight ':'circle ')
     .replace(/^(?:draw )?(?:an? )?arrow (?:to |at |towards? )?/i,'draw an arrow to ')
     .replace(/ (here|at my (?:pointer|cursor))$/i,' the pointer')
  if(/^(?:circle|highlight|draw an arrow to) (?:button|target|link) (?:number )?\d+$/i.test(q))return null
  const multi=E.inkRequest(q)
  if(multi)return multi
  // The legacy parser leaves single circles and arrows to the short marker.
  const match=q.match(/^(circle|highlight|draw an arrow to) (.+)$/i)
  if(!match)throw Error('Name a control, a grid cell or the pointer.')
  const shape=match[1].toLowerCase().replace('draw an arrow to','arrow')
  const item=E.inkRequest('underline '+match[2])[0]
  return [{...item,shape}]
 }
 function place(items,frame){
  if(!frame.id||P.challenge.test(frame.title)||frame.labels.some(row=>P.challenge.test(row[0])))throw Error('Choose an unlocked window without a robot check.')
  for(const item of items){
   if(item.label&&(P.secrets.test(item.label)||frame.labels.filter(row=>E.norm(row[0])===E.norm(item.label)).length!==1))
    throw Error('Name one exact visible control, or use a grid number.')
  }
  const marks=E.placeInk(items,frame)
  return marks.map((m,i)=>[m.x,m.y,(items[i].label?'@':'')+m.shape,m.text].join(','))
 }
 const noteRequest=/^(?:(?:side note|show a note|write a note|नोट लिखो|నోట్ రాయి)[ :]|(?:hide|clear|erase) (?:all |the )?side notes[.!?]*$|(?:pin|show) (?:the |that |last )?answer(?: on screen)?[.!?]*$|(?:notes hatao|notes teesey|नोट हटाओ|నోట్స్ తీసేయి)$)/iu
 function cards(q,answer){
  if(!noteRequest.test(q))return null
  if(!/^(?:pin|show) (?:the |that |last )?answer/i.test(q))return E.sideNotes(q)
  let remaining=answer.replace(/\s+/gu,' ').trim()
  if(!remaining||P.secrets.test(remaining))throw Error('Ask a question before pinning its answer.')
  const lines=[]
  while(remaining){
   let end=Math.min(180,remaining.length)
   if(end<remaining.length){
    const boundary=remaining.lastIndexOf(' ',end)
    if(boundary>90)end=boundary
    if(/[\uD800-\uDBFF]/.test(remaining[end-1]))end--
   }
   lines.push(remaining.slice(0,end));remaining=remaining.slice(end).trimStart()
  }
  return E.checkNotes(lines)
 }
 return {accepts,label,watcher,remember,repeat,activate,resolveClick,drawing,scene,place,noteRequest,cards}
})()
if(typeof module!=='undefined')module.exports=LiveGuide
