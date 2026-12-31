const test=require('node:test')
const assert=require('node:assert/strict')
const openVoice=require('../ui/realtime')
function setup(){
 let socket
 const sent=[],heard=[],errors=[],timeouts=[]
 let starts=0,interrupts=0
 class Mock{
  constructor(url,protocols){
   assert.equal(new URL(url).hostname,'api.openai.com')
   assert.ok(protocols[1].endsWith('ek_dummy_session'))
   socket=this;this.readyState=1;this.bufferedAmount=0
  }
  send(data){sent.push(JSON.parse(data))}
  close(){this.readyState=3}
 }
 const live=openVoice('ek_dummy_session',{ready(){starts++},interrupt(){interrupts++},heard:v=>heard.push(v),timeout:v=>timeouts.push(v),error:v=>errors.push(v)},Mock)
 const emit=(type,fields)=>socket.onmessage?.({data:JSON.stringify({type,...fields})})
 const frame='A'.repeat(2560)
 live.append(frame)
 assert.equal(sent.length,0)
 emit('session.created')
 assert.equal(sent[0].session.audio.input.format.rate,24000)
 assert.equal(sent[0].session.audio.input.transcription.model,'gpt-transcribe')
 assert.equal(sent[0].session.audio.input.turn_detection.type,'server_vad')
 assert.equal(starts,0)
 emit('session.updated')
 assert.equal(starts,1)
 const begin=item_id=>{
  emit('input_audio_buffer.speech_started',{item_id})
  emit('input_audio_buffer.committed',{item_id})
  assert.equal(sent.at(-1).response.metadata.utterance,item_id)
 }
 const words=(item_id,transcript)=>emit('conversation.item.input_audio_transcription.completed',{item_id,transcript})
 const done=(utterance,command,status='completed')=>emit('response.done',{response:{metadata:{utterance},status,output:[{type:'function_call',name:'control',call_id:'one',arguments:JSON.stringify({command})}]}})
 return {live,frame,socket,sent,heard,errors,timeouts,begin,done,words,emit,interrupts:()=>interrupts}
}
test('live audio starts after negotiation, stops on overload and never retries',()=>{
 const {live,frame,socket,sent,errors}=setup()
 live.append(frame)
 assert.equal(sent.at(-1).audio,frame)
 socket.bufferedAmount=40000;live.append(frame);live.append(frame)
 assert.equal(errors.length,1)
 assert.equal(socket.readyState,3)
 assert.equal(sent.length,2)
})
test('require a matching transcript and completed command in either event order',()=>{
 const {live,begin,done,words,heard}=setup()
 begin('a');words('a','Open Calculator.');done('a','Open calculator');done('a','Open calculator')
 begin('b');done('b','Click Pay');words('b','Click Search')
 begin('c');done('c','Open Paint');words('c','open paint')
 begin('d');words('d','Click Search');done('d','Click Search','cancelled')
 assert.deepEqual(heard,['Open Calculator.','','open paint',''])
 live.close()
})
test('new speech, foreground change, and stop invalidate older results',()=>{
 const {live,begin,done,words,heard,interrupts}=setup()
 begin('a');words('a','Click Search');begin('b');done('a','Click Search')
 words('b','Stop!');done('b','Click Search')
 begin('c');live.discard();words('c','Open Paint');done('c','Open Paint')
 begin('d');live.close();words('d','Open Paint');done('d','Open Paint')
 assert.deepEqual(heard,['stop'])
 assert.equal(interrupts(),4)
})
test('reject permanent keys and keep server error data private',()=>{
 assert.throws(()=>openVoice('sk_example',{},class {}),/temporary/)
 const {emit,errors}=setup()
 emit('error',{error:{code:'insufficient_quota',message:'private data'}})
 assert.match(errors[0],/limit reached/)
 assert.ok(!errors[0].includes('private'))
})
test('a streaming Stop cancels without waiting for a tool, other partials never dispatch',()=>{
 const {live,begin,done,words,heard,emit}=setup()
 const delta=(item_id,delta)=>emit('conversation.item.input_audio_transcription.delta',{item_id,delta})
 begin('a');delta('a','type stop');delta('z','stop');assert.deepEqual(heard,[])
 begin('b');delta('b','Hey SkyGlide ');delta('b','stop!')
 done('b','Open Paint');words('b','Open Paint')
 begin('c');words('c','रुको')
 begin('d');delta('d','ఆపు')
 assert.deepEqual(heard,['stop','stop','stop'])
 live.close()
})
test('reject duplicate and malformed final transcripts before any tool can run',()=>{
 const {begin,words,done,heard,live}=setup()
 begin('a');words('a','Open Notes');words('a','Click Pay');done('a','Click Pay')
 begin('b');words('b',['Open Notes']);done('b','Open Notes')
 begin('c');done('c','Open Notes');done('c','Click Pay');words('c','Click Pay')
 assert.deepEqual(heard,['','',''])
 live.close()
})
test('expired speech cannot dispatch late or cancel a replacement turn', t=>{
 t.mock.timers.enable({apis:['setTimeout']})
 const {begin,words,done,heard,timeouts,live}=setup()
 begin('a');words('a','Open Notes')
 t.mock.timers.tick(12001)
 done('a','Open Notes')
 assert.deepEqual(heard,[])
 assert.equal(timeouts.length,1)
 assert.match(timeouts[0],/command check/)
 begin('b');words('b','Open Calculator');done('b','Open Calculator')
 assert.deepEqual(heard,['Open Calculator'])
 live.close()
})
test('replacement and discarded turns revoke pending deadlines', t=>{
 t.mock.timers.enable({apis:['setTimeout']})
 const {begin,words,done,heard,timeouts,live}=setup()
 begin('a');t.mock.timers.tick(11000)
 begin('b');t.mock.timers.tick(1500)
 words('b','Open Notes');done('b','Open Notes')
 begin('c');live.discard();t.mock.timers.tick(30000)
 assert.deepEqual(heard,['Open Notes'])
 assert.deepEqual(timeouts,[])
 live.close()
})
test('missing speech and malformed events fail with actionable diagnostics', t=>{
 t.mock.timers.enable({apis:['setTimeout']})
 const a=setup()
 a.begin('a');a.done('a','Open Notes')
 t.mock.timers.tick(12001)
 assert.match(a.timeouts[0],/transcript/)
 const b=setup()
 b.socket.onmessage({data:'null'})
 assert.match(b.errors[0],/Invalid/)
})
