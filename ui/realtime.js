// One connection per explicit microphone session. Never reconnect with a spent secret.
function openVoice(secret, hooks, Socket=WebSocket){
 if(secret.startsWith('auth_tokens/'))return geminiVoice(secret,hooks,Socket)
 if(!/^ek_[A-Za-z0-9._~-]{8,2048}$/.test(secret))throw Error('Enter a temporary Realtime client secret (ek_…) in Settings.')
 const socket=new Socket('wss://api.openai.com/v1/realtime?model=gpt-realtime-2.1',['realtime','openai-insecure-api-key.'+secret])
 let phase='connecting',turn=null,watch=setTimeout(()=>fail('Realtime did not start. Check your connection and use a fresh client secret.'),12000)
 const desktop=typeof module==='undefined'?Desktop:require('./desktop')
 const isStop=text=>desktop.translate(text)==='stop'
 function discard(){
  clearTimeout(turn?.timer)
  turn=null
 }
 function close(){
  phase='closed';discard();clearTimeout(watch)
  socket.onmessage=socket.onerror=socket.onclose=null
  socket.close()
 }
 function fail(message){if(phase!=='closed'){close();hooks.error(message)}}
 function send(type,body){
  if(phase==='closed')return
  if(socket.readyState!==1||socket.bufferedAmount>32768)return fail('Realtime connection too slow. Listening stopped.')
  try{socket.send(JSON.stringify({type,...body}))}catch{fail('Realtime disconnected.')}
 }
 function deliver(){
  if(!turn?.result||turn.words===undefined)return
  const {words,result}=turn
  discard()
  const canonical=s=>s.trim().toLowerCase().replace(/[.!?]+$/,'').replace(/\s+/g,' ')
  let command
  try{command=JSON.parse(result.arguments).command}catch{}
  // Only dispatch the original transcript, never model-substituted targets or values.
  const ok=typeof command==='string'&&words.length<=512&&!!words.trim()&&!/[\x00-\x1f]/.test(words)&&canonical(words)===canonical(command)
  if(phase==='live')hooks.heard(ok?words.trim():'')
 }
 socket.onerror=socket.onclose=()=>fail('Realtime disconnected. Check your network and use a fresh client secret.')
 socket.onmessage=({data})=>{
  if(phase==='closed')return
  let e
  try{e=JSON.parse(data)}catch{return fail('Invalid Realtime response.')}
  if(!e||typeof e.type!=='string')return fail('Invalid Realtime response. Check the connection and restart.')
  if(e.type==='error'||e.response?.status==='failed'){
   const code=e.error?.code||e.response?.status_details?.error?.code||''
   return fail(/quota|rate_limit/.test(code)?'Realtime API limit reached. Check your API usage.':'Realtime session failed. Check model access and start with a fresh client secret.')
  }
  if(e.type==='session.created'&&phase==='connecting'){
   phase='configuring'
   return send('session.update',{session:{
    type:'realtime',output_modalities:['text'],tool_choice:'required',
    instructions:'For a clear user command call control once, copying only the current spoken request exactly, in its original language. Never add, plan, translate, or execute steps. For background noise or ambiguous speech use an empty string.',
    tools:[{type:'function',name:'control',description:'Submit the literal command for local checks',parameters:{type:'object',properties:{command:{type:'string'}},required:['command'],additionalProperties:false}}],
    audio:{input:{format:{type:'audio/pcm',rate:24000},transcription:{model:'gpt-transcribe'},turn_detection:{type:'server_vad',silence_duration_ms:480,prefix_padding_ms:300,interrupt_response:true,create_response:false}}}
   }})
  }
  if(e.type==='session.updated'&&phase==='configuring'){
   clearTimeout(watch);phase='live';hooks.ready();return
  }
  if(phase!=='live')return
  if(e.type==='input_audio_buffer.speech_started'&&e.item_id){
   discard()
   turn={id:e.item_id};hooks.interrupt();return
  }
  if(!turn)return
  if(e.type==='input_audio_buffer.committed'&&e.item_id===turn.id&&!turn.committed){
   turn.committed=true
   const pending=turn
   pending.timer=setTimeout(()=>{
    if(turn!==pending)return
    const stage=pending.words===undefined?'transcript':'command check'
    discard()
    if(hooks.timeout)hooks.timeout('No '+stage+' in 12 seconds. Please repeat or type the command.')
    else hooks.heard('')
   },12000)
   return send('response.create',{response:{conversation:'none',metadata:{utterance:turn.id},input:[{type:'item_reference',id:turn.id}]}})
  }
  // A partial can revoke the current turn, never authorize an action.
  if(e.type==='conversation.item.input_audio_transcription.delta'&&e.item_id===turn.id&&typeof e.delta==='string'){
   turn.draft=((turn.draft||'')+e.delta).slice(0,256)
   if(isStop(turn.draft)){discard();hooks.heard('stop')}
   else hooks.partial?.(turn.draft)
   return
  }
  if(e.type==='conversation.item.input_audio_transcription.failed'&&e.item_id===turn.id){discard();hooks.heard('');return}
  if(e.type==='conversation.item.input_audio_transcription.completed'&&e.item_id===turn.id){
   if(typeof e.transcript!=='string'||turn.words!==undefined){discard();hooks.heard('');return}
   turn.words=e.transcript
   if(isStop(turn.words)){discard();hooks.heard('stop');return}
   deliver()
  }
  if(e.type==='response.done'&&turn?.committed&&e.response?.metadata?.utterance===turn.id){
   const r=e.response,item=r.output?.[0]
   if(r.status!=='completed'||r.output?.length!==1||item?.type!=='function_call'||item.name!=='control'||!item.call_id){discard();hooks.heard('');return}
   if(turn.result){discard();hooks.heard('');return}
   turn.result=item;deliver()
  }
 }
 return {close,discard,append(audio){if(phase==='live'&&audio.length===2560)send('input_audio_buffer.append',{audio})}}
}
if(typeof module!=='undefined')module.exports=openVoice
