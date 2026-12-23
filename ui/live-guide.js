// Local, read-only observation. Store no screenshots, page text or action tickets.
const LiveGuide=(()=>{
 const E=typeof module==='undefined'?Engine:require('./engine.js')
 const A=typeof module==='undefined'?Assisted:require('./assisted.js')
 const P=typeof module==='undefined'?Routing:require('../core/routing.js')
 const watch=/^(?:(?:watch|wait) for|(?:tell|let) me (?:know )?when)\s+(.+?)(?: (?:appears|shows up|is visible))?[.!?]*$/i
 const follow=/^(?:again|once more|do that again|a little more|a bit further|the other way|go the other way|other direction|(?:now )?(?:highlight|circle|point to) (?:it|that|that one)|फिर से|थोड़ा और|दूसरी तरफ|మళ్ళీ|మళ్లీ|ఇంకా కొంచెం|మరో వైపు)[.!?।]*$/i
 const accepts=q=>watch.test(q)||follow.test(q)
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
 return {accepts,label,watcher,remember,repeat}
})()
if(typeof module!=='undefined')module.exports=LiveGuide
