const test=require('node:test'),assert=require('node:assert/strict'),E=require('../ui/engine.js')
test('only allowlisted apps and keys',()=>{
 for(const value of ['cmd.exe','file:///boot','powershell','chrome.exe /C'])assert.throws(()=>E.check({kind:'open',value}))
 assert.throws(()=>E.check({kind:'key',value:'win+r'}))
 assert.equal(E.direct('open Calculator.').value,'calculator')
 assert.equal(E.direct('open file explorer').value,'explorer')
 assert.equal(E.direct('open Slack').value,'slack')
 assert.equal(E.direct('open Twitter').value,'x')
})
test('guide never sends input',()=>{
 for(const kind of ['click','double','scroll','type','open','key'])assert.ok(['point','answer'].includes(E.review({kind},'guide').kind))
})
test('coordinates validated',()=>{
 for(const x of [NaN,1.5,-1,1000,'4',null,undefined])assert.throws(()=>E.check({kind:'click',x,y:55}))
})
test('dictation keeps case and rejects control characters',()=>{
 assert.equal(E.check(E.direct('type Hello, సాయి!')).value,'Hello, సాయి!')
 assert.throws(()=>E.check({kind:'type',value:'test\nenter'}))
})
test('label disambiguation',()=>{
 let a=E.direct('Click save')
 assert.throws(()=>E.locate(a,[['Save',0,1],['Save',1,3]]))
 assert.equal(E.locate(a,[['Save',0,1],['Save as',1,3]]).x,0)
})
test('provider schemas separate the image from instructions',()=>{
 const frame={image:'xyz',labels:[],title:'Sample'}
 for(const p of ['local','cloud']){
 const plan=E.plan('ask',frame,[],[],'assist',p,'model')
 assert.equal(plan.stream,false)
 assert.ok(!plan.messages[0].content.includes('xyz'))
 assert.ok(JSON.stringify(plan.messages[1]).includes('xyz'))
 }
})
test('spoken navigation can chain up to four bounded steps',()=>{
 const seq=E.sequence('Open my Pictures folder, then snap it to the left and switch to Paint and maximize it.')
 assert.deepEqual(seq.map(s=>E.check(E.direct(s)).value),['pictures','snap left','paint','maximize'])
 for(const text of ['type go and stop','Open Pictures then click Delete','open downloads then press enter','scroll down then search for a cat','go home and delete everything'])assert.deepEqual(E.sequence(text),[text])
})
test('desktop controls validate every mode',()=>{
 for(const c of ['Show desktop','restore windows','switch to Explorer','pause music','volume up','list windows','snap right','next desktop','Show grid','open downloads']){
 let act=E.check(E.direct(c));assert.ok(E.quick(act),c);assert.ok(['point','answer'].includes(E.review(act,'guide').kind))
 }
 for(const req of [{kind:'media',value:'custom'},{kind:'window',value:'delete'},{kind:'switch',value:''}])assert.throws(()=>E.check(req))
 for(const c of ['Type OK','click number 5','press enter','paste','open browser','double click File'])assert.equal(E.quick(E.direct(c)),false)
})
test('grid cell centers map to ten columns and six rows',()=>{
 for(let i=1;i<=60;i++){
 const a=E.check(E.direct('point to number '+i));assert.equal(a.x,50+(i-1)%10*100);assert.ok(a.y>0&&a.y<1000)
 }
})
test('spoken cell numbers support English dictation and numeric output',()=>{
 for(const [word,n] of [['twenty-four',24],['thirty five',35],['eight',8],['fifteen',15],['sixty',60]])
 assert.deepEqual(E.direct('click number '+word),E.direct('click number '+n))
 assert.equal(E.direct('click number sixty one').x,undefined)
 assert.equal(E.direct('click File').label,'file')
})
test('numbered buttons are distinct from grid cells and require fresh Windows labels',()=>{
 const action=E.direct('Click button one.')
 const map={windowId:'42',title:'Explorer',labels:[['Downloads',150,220]],expires:800}
 assert.equal(E.direct('show buttons').kind,'buttons')
 assert.equal(E.direct('Point to target number twenty four').button,24)
 assert.equal(E.direct('click number one').x,50)
 assert.equal(E.resolveButton(action,map,map,700).value,'Downloads')
 assert.equal(E.quick(action),false)
 for(const change of [{windowId:'43'},{title:'New'},{labels:[['Delete',150,220]]},{labels:[['Downloads',140,220]]},{labels:[]}]){
  assert.throws(()=>E.resolveButton(action,map,{...map,...change},700))
 }
 assert.throws(()=>E.resolveButton(action,map,map,800))
 assert.throws(()=>E.resolveButton(action,null,map,700))
 assert.throws(()=>E.resolveButton(E.direct('click button 65'),map,map,700))
})
test('vision payload excludes unrelated windows, accessibility labels and past requests',()=>{
 for(const provider of ['cloud','local']){
  const req=E.plan('What do you see?',{title:'private-title',windows:['private-window'],labels:[['private-label',0,0]],image:'image-bytes'},['private-history'],['Snap right'],'assist',provider,'model')
  const wire=JSON.stringify(req)
  assert.doesNotMatch(wire,/private-/)
  assert.match(wire,/Snap right/)
  assert.match(wire,/image-bytes/)
 }
})
test('window placement accepts conversational phrases and stays bounded',()=>{
 for(const text of ['Put this window on the right side of my screen','Send it over to the right','Place the app on the right half of the display']){
  assert.deepEqual(E.direct(text),{kind:'window',value:'snap right'})
 }
 for(const text of ['show grid then maximize','list windows and snap right','type snap left and then snap right','move it to the right then click that']){
  assert.deepEqual(E.sequence(text),[text])
 }
 assert.equal(E.sequence('snap right then show grid').length,2)
})
test('interrupts work through wake gating, replacements respect the wake phrase',()=>{
 for(const phrase of ['Wait','stop.','रुको','ఆగు','hold on!','Cancel']){
  assert.deepEqual(E.speech(phrase,'',true),{body:'',interrupt:true,woke:false})
 }
 assert.equal(E.speech('Hey SkyGlide, wait, Type Hello','',true).body,'Type Hello')
 assert.equal(E.speech('Pilot, open Calculator','Pilot',true).body,'open Calculator')
 assert.equal(E.speech('pilotage, snap left','pilot',true).body,'')
 assert.equal(E.speech('waiter').interrupt,false)
 assert.equal(E.speech('type stop').interrupt,false)
 assert.equal(E.speech('stop listening').body,'stop listening')
})
test('search refinements expire and stay local until approved',()=>{
 const c={query:'laptops',time:100}
 assert.equal(E.redirect('under ₹70,000',c,400),'search for laptops under ₹70,000')
 assert.equal(E.redirect('only gaming laptops',c,400),'search for gaming laptops')
 assert.equal(E.redirect('under ₹70,000',c,91000),'under ₹70,000')
 assert.equal(E.redirect('type under ₹70,000',c,400),'type under ₹70,000')
 assert.equal(E.direct('open Chrome and search for laptops').chrome,true)
})
test('local commands handle mixed languages without changing dictation',()=>{
 for(const cmd of ['Chrome खोलो','क्रोम खोलो','Chrome open cheyyi','క్రోమ్ తెరువు'])
  assert.equal(E.direct(cmd).value,'chrome')
 assert.equal(E.direct('type Chrome खोलो').value,'Chrome खोलो')
 assert.equal(E.direct('नीचे स्क्रॉल करो').value,'down')
 assert.equal(E.direct('గ్రిడ్ చూపించు').kind,'grid')
})
test('routines cannot store arbitrary commands, credentials or hidden control characters',()=>{
 for(const steps of Object.values(E.recipes))assert.deepEqual(E.routine(steps),steps)
 for(const text of ['type password','click send','enter','open cmd','search for test','show desktop','press paste','undo layout'])
  assert.throws(()=>E.routine([text]))
 assert.throws(()=>E.routine(Array(9).fill('scroll up')))
 assert.throws(()=>E.check({kind:'type',value:'hidden\u202Etxt'}))
 assert.equal(E.quick(E.direct('Open Terminal')),false)
 assert.equal(E.direct('undo what you just did').value,'undo layout')
})
test('teaching commands are strictly read-only even with actionable labels',()=>{
 for(const [text,shape] of [['circle number 12','circle'],['draw an arrow to save','arrow'],['highlight button two','highlight']]){
  const aim=E.direct(text)
  assert.equal(aim.kind,'point')
  assert.equal(aim.shape,shape)
  assert.ok(!E.quick(aim))
 }
 assert.equal(E.check({kind:'point',x:1,y:2,shape:'click'}).shape,'')
})
test('project directories reject network paths, option injection and alternate data streams',()=>{
 assert.ok(E.validProject('C:\\Work\\SkyGlide'))
 for(const path of ['\\\\server\\share','-open','C:\\','C:\\docs\\..\\unsafe','C:\\docs" --flags','C:\\file:extra','C:\\x\napp'])
  assert.equal(E.validProject(path),false)
 assert.equal(E.direct('Open my project in VS Code').project,true)
 assert.equal(E.downloadCategory('Invoice.PDF'),'Documents')
 assert.equal(E.downloadCategory('photo.jpg.exe'),'Review')
 assert.equal(E.speech('cancel and open Chrome').redirect,undefined)
 assert.equal(E.speech('wait, open Chrome').redirect,true)
})
test('text context is deliberate, time limited and separate from desktop history',()=>{
 const old=[{question:'Q',answer:'A',time:5}]
 assert.equal(E.conversation('Ask a new question',old,50).length,2)
 assert.deepEqual(E.conversation('Follow up, why?',old,50).slice(1).map(m=>m.content),['Q','A','why?'])
 assert.throws(()=>E.conversation('Follow up, why?',old,300006))
 assert.equal(E.conversation('type ask hello',old,50),null)
})
test('follow-ups expire independently and keep only complete recent exchanges',()=>{
 const turns=[1,2,3,4].map(time=>({question:'Q'+time,answer:'A'+time,time}))
 const context=now=>E.conversation('Follow up next',turns,now).slice(1).map(m=>m.content)
 assert.deepEqual(context(50),['Q2','A2','Q3','A3','Q4','A4','next'])
 assert.deepEqual(context(300003),['Q4','A4','next'])
 for(const t of turns){t.answer='భ'.repeat(2400);t.question='అ'.repeat(800)}
 assert.equal(E.conversation('Follow up '+'అ'.repeat(780),turns,90).length,6)
})
test('streaming parses only visible text and requires a complete reply',()=>{
 const local=E.replyStream(true)
 assert.equal(local('{"message":{"thinking":"private","content":"నమస్కారం"},"done":false}\n'),'నమస్కారం')
 assert.equal(local('{"message":{"content":" 🌎"},"done":true}',true),'నమస్కారం 🌎')
 const cloud=E.replyStream(false)
 assert.equal(cloud(': ping\r\ndata: {"choices":[{"delta":{"role":"assistant"}}]}\r\n'),'')
 assert.equal(cloud('data: {"choices":[{"delta":{"content":"hello | <b>"}}]}\n\n'),'hello | <b>')
 assert.equal(cloud('data: {"choices":[]}\n\ndata: [DONE]\n',true),'hello | <b>')
 assert.throws(()=>cloud('data: [DONE]'))
 for(const line of ['{"message":{"content":"oops"},"done":false}', '{"error":"secret"}','not json']){
 assert.throws(()=>E.replyStream(true)(line,true),/incomplete/)
 }
 assert.throws(()=>E.replyStream(false)('data: {"choices":[{"delta":{"content":"oops"}}]}\n',true))
})
test('routine library upgrades old choices and rejects ambiguous or unsafe shortcuts',()=>{
 const first={name:'My morning',steps:['Snap left']}
 const item={name:'పని మొదలు',steps:['Open Notepad']}
 assert.deepEqual(E.routineLibrary(first),[{...first,name:'my morning'}])
 assert.deepEqual(E.routineLibrary({routines:[first,item]})[1],item)
 for(const extra of [{...first,name:'MY  MORNING'}, {...first,name:'coding mode'}, {...item,steps:['type abc']}, {...item,name:'    '},null]){
  assert.throws(()=>E.routineLibrary({routines:[first,extra]}))
 }
 const routines=Array.from({length:8},(_,i)=>({...first,name:'setup '+i}))
 assert.equal(E.routineLibrary({routines}).length,8)
 assert.throws(()=>E.routineLibrary({routines:[...routines,item]}))
})
test('screen ink resolves grid cells, pointer and unique controls locally',()=>{
 const frame={pointer:{x:190,y:223},labels:[['Save',423,191]]}
 assert.deepEqual(E.placeInk(E.inkRequest('Write Cost, tax at number 23 and underline Save then write Start here.'),frame),[
  {shape:'write',text:'Cost, tax',x:250,y:416},
  {shape:'underline',text:'',x:423,y:191},
  {shape:'write',text:'Start',...frame.pointer}
 ])
 assert.deepEqual(E.inkRequest('Clear annotations.'),[])
 assert.equal(E.inkRequest('Type a new line'),null)
 assert.equal(E.inkRequest('Circle number 22'),null)
 assert.equal(E.inkRequest('Please write Click Send on screen')[0].text,'Click Send')
 assert.throws(()=>E.placeInk(E.inkRequest('Write Note here'),{}))
 assert.throws(()=>E.placeInk(E.inkRequest('Underline Save'),{labels:[['Save',1,3],['Save',55,32]]}))
 assert.throws(()=>E.inkRequest('Write Cost at number 61'))
 assert.throws(()=>E.inkRequest('Write '+'A'.repeat(49)))
})
test('model annotations have bounded positions and no executable fields',()=>{
 const mark={shape:'circle',x:0,y:999,text:'ఉదాహరణ'}
 assert.deepEqual(E.checkInk([mark]),[mark])
 for(const m of [{shape:'click'},{x:0.1},{x:-1},{x:'2'},{y:1000},{text:'ab\ncd'},{text:'\u202e'},{text:'\ud800'},{kind:'type'},{shape:'write',text:' '}])
  assert.throws(()=>E.checkInk([mark,{...mark,...m}]))
 for(const marks of [null,[],Array(6).fill(mark)])assert.throws(()=>E.checkInk(marks))
 assert.ok(E.teaching('Annotate this chart'))
 assert.ok(!E.teaching('Open Photos'))
})
test('Claude and LM Studio receive only the reviewed image and task',()=>{
 for(const provider of ['claude','studio']){
  const plan=E.plan('Explain',{image:'test',title:'secret'},['private'],[],'guide',provider,'selected')
  assert.equal(plan.messages[1].content[1].image_url.url,'data:image/jpeg;base64,test')
  assert.doesNotMatch(JSON.stringify(plan.messages[1]),/secret|private/)
  if(provider==='claude')assert.equal(plan.max_tokens,1300)
 }
})
test('mixed-language control and context stay explicit',()=>{
 assert.equal(E.direct('Chrome open cheyi').value,'chrome')
 assert.equal(E.direct('बाईं ओर लगाओ').value,'snap left')
 assert.equal(E.direct('grid chupinchu').kind,'grid')
 assert.equal(E.speech('ఆగు, Chrome open cheyi').redirect,true)
 assert.equal(E.speech('रुको', 'Hi Sky',true).interrupt,true)
 const last=[{time:100,question:'A',answer:'B'}]
 assert.match(E.conversation('telugu lo cheppu',last,140).at(-1).content,/Telugu/)
 assert.throws(()=>E.conversation('hindi mein batao',last,400100))
})
test('shared routines load as navigation data only',()=>{
 const skill={format:'skyglide/1',name:'Daily',steps:['Open Notepad','Snap left']}
 const read=extras=>E.readSkill(JSON.stringify({...skill,...extras}))
 assert.deepEqual(read({}),{name:'daily',steps:skill.steps})
 for(const extra of [{script:'run'},{steps:['type my password']},{steps:['Snap left\n']},{steps:['click Save']},{steps:['Open Notepad\u202e']},{format:'custom'}])assert.throws(()=>read(extra))
 assert.throws(()=>E.check({kind:'answer',note:'safe\u202etext'}))
})
test('offline navigation requires a wake phrase and a single low-risk command',()=>{
 assert.equal(E.offlineNavigation('Hey SkyGlide, नीचे स्क्रॉल करो'),'scroll down')
 assert.equal(E.offlineNavigation('Hey Pilot, ఎడమ వైపు పెట్టు','Hey Pilot'),'snap left')
 for(const text of ['Snap left','Hey Glide, open chrome','Hey Glide, click 5','Hey Glide, Glide approve','Hey Glide, snap right then maximize','Hey Glide, type hi','Hey Glide, wait, show grid','Hey Glide, undo layout'])assert.equal(E.offlineNavigation(text),'')
})
test('side notes can never become commands, even when they include action names',()=>{
 assert.deepEqual(E.sideNotes('Note Click Send; Review tomorrow'),['Click Send','Review tomorrow'])
 assert.deepEqual(E.sideNotes('नोट लिखो कल मिलेंगे'),['कल मिलेंगे'])
 assert.deepEqual(E.sideNotes('నోట్ రాయి రేపు'),['రేపు'])
 assert.deepEqual(E.sideNotes('Clear notes'),[])
 assert.equal(E.sideNotes('Type Note please'),null)
 for(const cards of [[],[''],['a','b','c','d'],[{kind:'click'}],['A'.repeat(181)],['x\nY'],['\u202e']])
  assert.throws(()=>E.checkNotes(cards))
 assert.ok(E.wantsNotes('What should I prioritize?'))
 assert.ok(E.teaching('Summary cheyi'))
 assert.equal(E.wantsNotes('Type summarize'),false)
})
test('only fixed grid guidance is eligible for tentative speech feedback',()=>{
 assert.deepEqual(E.previewPoint('Circle number twenty three'),[250,416,'circle'])
 for(const q of ['click number 23','type circle number 23','circle Save','circle number 23 and','circle number 61'])
  assert.equal(E.previewPoint(q),null)
})
test('activation needs one exact button name',()=>{
 const a=E.direct('Activate button Save')
 assert.equal(a.invoke,true)
 assert.equal(E.locate(a,[['Save',5,7]]).value,'Save')
 assert.throws(()=>E.locate(a,[['Save as',5,7]]))
 assert.throws(()=>E.locate(a,[['Save',5,7],['Save',8,12]]))
 assert.ok(!E.quick(a))
})
test('only a local watch can preview an exact spoken label',()=>{
 for(const [phrase,label,shape] of [
  ['Circle Details','details','circle'],['Click Search','search','circle'],
  ['Activate button Save','save','circle'],['Draw an arrow to Help','help','arrow'],
  ['Highlight विवरण','विवरण','highlight'],['Point to వివరాలు','వివరాలు','circle']
 ]){
  assert.equal(E.previewPoint(phrase),null)
  assert.deepEqual(E.previewPoint(phrase,true),['named',label,shape])
 }
 for(const phrase of ['click number 23','circle number 23 and','circle Save then','click button two',
  'type click Save','send email','circle \u202eSecret','circle Save; click OK'])
  assert.equal(E.previewPoint(phrase,true),null)
})
test('background moves are explicit local window placements only',()=>{
 assert.deepEqual(E.backgroundMove('Move Atlas to the right in background'),{name:'atlas',move:'snap right'})
 assert.deepEqual(E.backgroundMove('Scroll Atlas down in background'),{name:'atlas',move:'scroll down'})
 assert.deepEqual(E.backgroundMove('Scroll Notes up in the background'),{name:'notes',move:'scroll up'})
 for(const q of ['scroll up in background','scroll Mail and Docs up in background','scroll Mail down in background then send','scroll Mail down'])
  assert.equal(E.backgroundMove(q),null)
 assert.deepEqual(E.backgroundMove('Undo background move'),{name:'',move:'undo'})
 for(const q of ['move mail to left','send in background','move A then B to left in background','move x to delete in background'])
  assert.equal(E.backgroundMove(q),null)
})

test('natural speech resolves local goals without changing dictation or literal notes',()=>{
 for(const [q,want] of [
  ['Could you put this on the left half of my screen?', 'snap left'],
  ['Make the text bigger','zoom in'],['Pull up my Pictures','open pictures'],
  ['Can you show me more?','scroll down'],['Where can I find the Save button?', 'point to save'],
  ['కింద చూపించు','scroll down'],['थोड़ा बड़ा करो','zoom in']
 ])assert.equal(E.spokenRequest(q,null,10),want,q)
 for(const text of ['type Make this bigger', 'Note Tap Send', 'Search for how to zoom in','do not go down a bit',
  'I need PowerShell','Click Delete','type again','Open Calculator then send it'])
  assert.equal(E.spokenRequest(text,null,10),text)
})
test('only reversible navigation and a recent local label can be referred to',()=>{
 const ref=E.verbalReference(E.direct('scroll down'),100)
 assert.equal(E.spokenRequest('A little further',ref,120),'scroll down')
 assert.equal(E.spokenRequest('The other way',ref,150),'scroll up')
 assert.equal(E.spokenRequest('again',ref,20100),'')
 assert.equal(E.spokenRequest('फिर से',ref,140),'scroll down')
 const point=E.verbalReference(E.direct('point to Search'),100)
 assert.equal(E.spokenRequest('Circle it',point,101),'circle search')
 assert.equal(E.spokenRequest('underline that',point,16100),'')
 for(const cmd of ['click Send','type Hello','press enter','Open Chrome','search for cats','go back'])
  assert.equal(E.verbalReference(E.direct(cmd),10),null,cmd)
})
test('punctuated speech, orientation and pointing follow-ups',()=>{
 assert.equal(E.speech('Hey, Sky Glide, open Pictures.', '', true).body,'open Pictures.')
 assert.equal(E.speech('సునా', '', true).body,'')
 assert.equal(E.speech('వినడం ఆపు.').body,'stop listening')
 assert.equal(E.spokenRequest('What can you see here?'),'what is on my screen')
 assert.equal(E.spokenRequest('Could you show me where to find the Save button?'),'point to save')
 assert.equal(E.spokenRequest('Can you click that one for me?'),'click that')
 assert.equal(E.spokenRequest('Write What can you see here?'),'Write What can you see here?')
})
test('voice shortcuts cover spoken variants but preserve literal and unsupported requests',()=>{
 for(const [phrase,command] of [
  ['Can you scroll down a little?', 'scroll down'],
  ['Open Pictures. Then snap left.', 'open pictures then snap left'],
  ['Could you show me the grid?', 'show grid'],
  ['थोड़ा नीचे जाओ।','scroll down'],['పైకి స్క్రోల్ చెయ్','scroll up']
 ])assert.equal(E.spokenRequest(phrase),command)
 for(const literal of ['Type Open Pictures. Then snap left.', 'Open Pictures. Then click Buy.',
   'Search for scroll down a bit', 'Do not open my files', 'troops'])
  assert.equal(E.spokenRequest(literal),literal)
})
test('standalone wake words also work across Whisper sentence boundaries',()=>{
 for(const words of ['Hey SkyGlide.', 'Hey, Sky Glide!', 'HEY GLIDE', 'hey sky glide?']){
  assert.deepEqual(E.speech(words,'',true),{interrupt:false,woke:true,body:''})
  assert.equal(E.speech(words+' Scroll down.','',true).body,'Scroll down.')
 }
 for(const text of ['hey glider','they said hey glide','Hey SkyGlide2, scroll down','hey glide_foo']){
  assert.equal(E.speech(text,'',true).woke,false)
 }
 assert.equal(E.speech('Hey SkyGlide','Hey Pilot',true).woke,false)
 assert.equal(E.speech('Hey Pilot.','Hey Pilot',true).woke,true)
})

test('reviewed plans use a short local vocabulary and validate the entire request first',()=>{
 assert.equal(E.reviewedPlan('open Notepad'),null)
 assert.deepEqual(E.reviewedPlan('Walk me through opening Notepad, then snapping it right.'),['Open Notepad','Snap right'])
 assert.deepEqual(E.reviewedPlan('Walk me through zoom in. And then scroll down.'),['Zoom in','Scroll down'])
 for(const name of E.planSteps)assert.equal(E.reviewedStep(name),name)
 for(const step of ['type Send now','send','open Terminal','delete','click Save','open https://example.com',
   'press enter','open my project in VS Code','zoom in; open terminal','snap left\n'])assert.equal(E.reviewedStep(step),'')
 for(const request of ['walk me through scroll up','walk me through scroll up then click save',
   'walk me through scroll up then scroll up then scroll up then scroll up then scroll up',
   'walk me through zoom in then open Calculator\nthen press enter'])
  assert.throws(()=>E.reviewedPlan(request))
})

test('screen writing is a single center annotation with literal text',()=>{
 assert.deepEqual(E.inkRequest('Write on screen: Save then Send; do not click.'),[
  {shape:'write',text:'Save then Send; do not click.',x:500,y:425}])
 assert.deepEqual(E.inkRequest('Clear screen writing.'),[])
 assert.throws(()=>E.inkRequest('Write on screen:'))
 assert.throws(()=>E.inkRequest('Write on screen: a\u202eb'))
})
test('Notepad dictation cannot become ordinary navigation or generic typing',()=>{
 assert.equal(E.notepadDraft('Dictate in Notepad: One line; keep punctuation.'),'One line; keep punctuation.')
 assert.equal(E.notepadDraft('Dictate in Notepad, Open Terminal'), 'Open Terminal')
 assert.equal(E.notepadDraft('Dictate into Notepad Hello.'),'Hello.')
 assert.equal(E.notepadDraft('Open Notepad'),null)
 for(const text of ['Dictate in Notepad:', 'Dictate in Notepad: A\nB', 'Dictate in Notepad: A\u202eB',
 'Dictate in Notepad: '+ 'a'.repeat(241)])assert.throws(()=>E.notepadDraft(text))
})

test('browser commands distinguish tabs from windows and questions',()=>{
 for(const s of ['Close this tab','close the current tab','close my tab','close tab','Ctrl+W'])assert.equal(E.direct(s).value,'close tab')
 for(const s of ['close everything','close current window','how do I close this tab?','do not close this tab','close this tab and pay'])assert.notEqual(E.direct(s)?.value,'close tab')
 assert.equal(E.direct('open a new tab').value,'new tab')
 assert.equal(E.direct('go to the next tab').value,'next tab')
 assert.equal(E.direct('reopen the last closed tab').value,'reopen tab')
 assert.equal(E.direct('refresh this page').value,'refresh')
 assert.equal(E.direct('scroll to the bottom').value,'end')
})
test('ambient fragments stay off the command and model paths',()=>{
 for(const s of ['But Neil them a long','some background words','  ','SkyGlide, '])assert.equal(E.voiceRequest(s),'')
 for(const s of ['Open Chrome','Close this tab','What time is it','Write thank you on my screen'])assert.equal(E.voiceRequest(s),s)
 assert.equal(E.voiceRequest('Hey Sky Glide, plan a trip'),'plan a trip')
})
test('structured provider replies reject tool deltas, truncation and non-stop finish reasons',()=>{
 const data=choice=>'data: '+JSON.stringify({choices:[choice]})+'\ndata: [DONE]\n'
 const word='{"command":"open calculator"}'
 for(const extra of [{refusal:'no'},{tool_calls:[{}]},{function_call:{}}])
  assert.throws(()=>E.replyStream(false,true)(data({delta:{content:word,...extra}}),true))
 for(const reason of ['length','content_filter','tool_calls']){
  assert.throws(()=>E.replyStream(false,true)(data({delta:{content:word},finish_reason:reason}),true))
  assert.throws(()=>E.replyStream(true,true)(JSON.stringify({message:{content:word},done:true,done_reason:reason}),true))
 }
 const full='x'.repeat(3600)
 assert.equal(E.replyStream(false,true)(data({delta:{content:full},finish_reason:'stop'}),true),full)
 assert.throws(()=>E.replyStream(false,true)(data({delta:{content:word.padEnd(3601)}}),true))
})
test('Tab and zoom phrases are exact and never replace a draft',()=>{
 for(const [phrase,value] of [['go back one tab','previous tab'],['కొత్త ట్యాబ్ తెరువు','new tab'],['अगले टैब पर जाओ','next tab'],['zoom out cheyi','zoom out'],['zoom in karo','zoom in']]){
  assert.deepEqual(E.direct(phrase),{kind:'key',value})
  assert.equal(E.direct('type '+phrase).value,phrase)
 }
})
