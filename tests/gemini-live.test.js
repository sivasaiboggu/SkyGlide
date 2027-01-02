const test=require('node:test'),assert=require('node:assert/strict')
const open=require('../ui/gemini-live')
test('Gemini Live rejects permanent keys and isolates final mic transcripts',()=>{
 const heard=[],packets=[],errors=[],partial=[]
 let socket,active=0
 class Mock{
  constructor(url){
   assert.equal(new URL(url).hostname,'generativelanguage.googleapis.com')
   socket=this;this.bufferedAmount=0;this.readyState=1
  }
  send(data){packets.push(JSON.parse(data))}
  close(){this.readyState=3}
 }
 assert.throws(()=>open('permanent-key',{},Mock))
 const client=open('auth_tokens/dummyfixture',{ready(){active++},interrupt(){},
  partial:s=>partial.push(s),heard:s=>heard.push(s),error:m=>errors.push(m)},Mock)
 socket.onopen()
 assert.ok(packets[0].setup.inputAudioTranscription)
 assert.equal(packets[0].setup.model,'models/gemini-transcribe-live-1')
 assert.deepEqual(packets[0].setup.generationConfig.responseModalities,['TEXT'])
 assert.deepEqual(packets[0].setup.inputAudioTranscription,{languageCodes:[],mode:'VERBATIM',
  customVocabulary:['SkyGlide','Gemini','Notepad','Chrome','Microsoft Edge','Calculator','File Explorer','Paint','Firefox','browser','tab','tabs','scroll','zoom','window','desktop','folder','bookmark','address bar','search box','नोटपैड','क्रोम','टैब','स्क्रॉल','నోట్‌ప్యాడ్','క్రోమ్','ట్యాబ్','స్క్రోల్']})
 const send=o=>socket.onmessage({data:JSON.stringify(o)})
 const speech=part=>send({serverContent:part})
 const audio='A'.repeat(1708)
 client.append(audio);assert.equal(packets.length,1)
 send({setupComplete:{}})
 client.append(audio)
 assert.equal(packets.at(-1).realtimeInput.audio.mimeType,'audio/pcm;rate=16000')
 speech({modelTurn:{parts:[{text:'Click Send'}]},turnComplete:true})
 speech({interimInputTranscription:{text:'Click Pay'}})
 speech({turnComplete:true})
 assert.deepEqual(partial,['Click Pay'])
 assert.deepEqual(heard,[])
 speech({inputTranscription:{text:'open '}})
 assert.deepEqual(heard,[])
 speech({inputTranscription:{text:'Calculator',finished:true}})
 speech({turnComplete:true})
 client.discard()
 speech({inputTranscription:{text:'Pay'},turnComplete:true})
 assert.deepEqual(heard,['open Calculator'])
 speech({inputTranscription:{text:'Hey Sky Glide, '}})
 speech({inputTranscription:{text:'ఆపండి!'}})
 assert.deepEqual(heard,['open Calculator','stop'])
 speech({inputTranscription:{text:'Open Paint',finished:true}})
 speech({inputTranscription:{text:'type stop',finished:true}})
 assert.deepEqual(heard,['open Calculator','stop','type stop'])
 for(const text of ['नीचे स्क्रॉल करो','పైకి స్క్రోల్ చేయి','Chrome లో search చేయి']){
  speech({interimInputTranscription:{text:'partial'}})
  speech({inputTranscription:{text}})
  speech({generationComplete:true})
  speech({turnComplete:true})
 }
 assert.deepEqual(heard.slice(3),['नीचे स्क्रॉल करो','పైకి స్క్రోల్ చేయి','Chrome లో search చేయి'])
 speech({inputTranscription:{text:'Click'}})
 speech({interrupted:true})
 speech({inputTranscription:{text:' Send'},turnComplete:true})
 assert.equal(heard.length,6)
 socket.bufferedAmount=65536
 client.append(audio)
 assert.equal(errors.length,1);assert.equal(socket.readyState,3)
})

test('single-language speech uses the same hint as the constrained grant',()=>{
 for(const language of ['hi-IN','te-IN','en-IN','en-US']){
  let socket,setup
  class Fake {
   constructor(){socket=this;this.readyState=1;this.bufferedAmount=0}
   send(packet){setup=JSON.parse(packet).setup}
   close(){}
  }
  const client=open('auth_tokens/mocksession',{language},Fake)
  socket.onopen()
  assert.deepEqual(setup.inputAudioTranscription.languageCodes,[language])
  client.close()
 }
})

test('hinted speech keeps onset, closes on silence and reopens on the next utterance',()=>{
 let socket
 const messages=[]
 class Fake{
  constructor(){socket=this;this.readyState=1;this.bufferedAmount=0}
  send(data){messages.push(JSON.parse(data))}
  close(){}
 }
 const client=open('auth_tokens/mocksession',{language:'hi-IN',ready(){},error:assert.fail},Fake)
 socket.onopen()
 assert.equal(messages.shift().setup.realtimeInputConfig.automaticActivityDetection.disabled,true)
 socket.onmessage({data:'{"setupComplete":{}}'})
 const quiet=Buffer.alloc(1280).toString('base64'),speech=Buffer.alloc(1280,5).toString('base64')
 for(let i=0;i<2;i++){
  for(let k=0;k<25;k++)client.append(quiet)
  assert.equal(messages.length,0)
  client.append(speech);client.append(speech)
  assert.ok(messages.shift().realtimeInput.activityStart)
  assert.equal(messages.filter(m=>m.realtimeInput.audio?.data===speech).length,2)
  for(let k=0;k<17;k++)client.append(quiet)
  assert.ok(messages.pop().realtimeInput.activityEnd)
  messages.length=0
 }
 client.close()
})
