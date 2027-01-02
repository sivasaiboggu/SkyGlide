const test=require('node:test'),assert=require('node:assert/strict')
const guide=require('../ui/gemini-preview')
test('Only explicit Gemini guide prefixes start a preview',()=>{
 assert.equal(guide.parse('open Gemini'),null)
 assert.deepEqual(guide.parse('Gemini preview find Save'),{mode:'live',command:'find Save'})
 assert.deepEqual(guide.parse('Gemini preview'),{mode:'live',command:''})
 assert.equal(guide.parse('Gemini demo').mode,'demo')
})
test('Unique UIA control first, then coordinates, never duplicate names',()=>{
 const p={type:'click',text:' Save ',x:1000,y:0}
 assert.deepEqual(guide.target(p,[['SAVE',23,55]]),[23,55])
 assert.deepEqual(guide.target(p,[]),[1000,0])
 assert.throws(()=>guide.target(p,[['Save',2,1],['save',3,4]]))
 assert.throws(()=>guide.target({...p,x:-1},[]))
 for(const type of ['type','zoom_in','zoom_out','hotkey','wait','none'])assert.equal(guide.target({...p,type},[]),null)
})
test('Desktop sharing is explicit and named guidance never guesses',()=>{
 assert.deepEqual(guide.parse('Gemini desktop'),{mode:'live',command:'',desktop:true})
 assert.equal(guide.parse('desktop'),null)
 const name=guide.label('to the Edit button.')
 assert.equal(name,'Edit')
 assert.equal(guide.matchLabel(name,[]),null)
 assert.deepEqual(guide.matchLabel(name,[['edit',0,0]]),['edit',0,0])
 assert.throws(()=>guide.matchLabel(name,[['edit',0,0],['Edit',100,200]]))
})
const policy=require('../core/routing')
const proposal=(type,text='',extra={})=>({transcribed_command:'click Search',status:'continue',needs_confirmation:false,
 action:{type,text,x:0,y:1000,keys:[],scroll_direction:'none',...extra}})
const controls=[['Search',123,456],['Send',512,400]]
const assess=(p,q,name='Search',extra=false)=>guide.assess(guide.plan(p,q,controls,policy),{label:name,review:extra},'Fixture',policy)
test('execution has its own opt-in route',()=>{
 assert.deepEqual(guide.parse('Gemini act'),{execute:true,mode:'live',command:''})
 assert.deepEqual(guide.parse('Gemini act flash zoom in'),{execute:true,mode:'flash',command:'zoom in'})
 for(const mode of ['preview','desktop','flash','helium','demo'])assert.ok(!guide.parse('Gemini '+mode).execute)
 assert.equal(guide.parse('Gemini action'),null)
})
test('a distinct local target or provider review can only raise the approval level',()=>{
 const p=proposal('click','Search')
 assert.deepEqual(guide.plan(p,'click Search',controls,policy).point,[123,456])
 assert.equal(assess(p,'click Search').review,false)
 for(const target of ['','Pay','Send','Delete','Settings','Uninstall','Post','Other'])assert.ok(assess(p,'click Search',target).review)
 assert.ok(assess({...p,needs_confirmation:true},'click Search').review)
 assert.ok(assess(p,'click Search','Search',true).review)
 assert.ok(assess(p,'click Save').review)
 assert.ok(assess(proposal('click','Send'),'click Send','Send').risks.includes('send'))
 for(const target of ['Password','Captcha','Inbox'])assert.throws(()=>assess(p,'click Search',target))
})
test('wake, negation, private data, repeated approval and action sequences confer no authority',()=>{
 const p=proposal('click','Search')
 for(const q of ['Hey Glide','Hey Sky Glide.','stop','cancel','do not click Search','click Search then pay','guide me to Search','type password'])
  assert.throws(()=>assess({...p,transcribed_command:q},''))
 assert.throws(()=>assess(proposal('hotkey','',{keys:['ctrl','v']}),'paste'))
 assert.throws(()=>assess(proposal('type','changed'),'type Hello'))
 assert.equal(assess(proposal('type','Hello'),'type Hello','City').review,false)
})
test('native intent vocabulary includes zoom, scroll, wait and reviewed keyboard and pointer input',()=>{
 for(const type of ['zoom_in','zoom_out'])assert.equal(assess(proposal(type),type.replace('_',' ')).review,false)
 for(const dir of ['left','right','up','down'])assert.equal(assess(proposal('scroll','',{scroll_direction:dir}),'scroll '+dir).review,false)
 for(const type of ['double_click','right_click'])assert.ok(assess(proposal(type,'Search'),'click Search').review)
 assert.ok(assess(proposal('hotkey','',{keys:['enter']}),'press enter').review)
 assert.equal(guide.plan(proposal('wait'),'wait',[],policy).kind,'wait')
 assert.throws(()=>assess(proposal('launch'),'launch'))
})
test('task remains bound to the original commands despite new transcripts',()=>{
 const turn=guide.parse('Gemini task flash click Search then zoom in')
 assert.ok(turn.task&&turn.execute)
 const step=guide.taskPlan(turn,proposal('click','Search'),controls,policy)
 assert.ok(step.routine)
 turn.completed.push(step.signature)
 const next=guide.taskPlan(turn,{...proposal('zoom_in'),transcribed_command:'click Send'},controls,policy)
 assert.equal(next.command,'zoom in')
 assert.ok(next.routine)
 assert.throws(()=>guide.taskPlan(turn,proposal('type','replace'),controls,policy))
 turn.completed=Array(10).fill('different')
 assert.equal(guide.taskPlan(turn,proposal('wait'),[],policy).kind,'wait')
})
test('stop before third duplicate in a task',()=>{
 const turn=guide.parse('Gemini task scroll down then scroll down then scroll down')
 const action=proposal('scroll','',{scroll_direction:'down'})
 const step=guide.taskPlan(turn,action,[],policy)
 turn.completed.push(step.signature,step.signature)
 assert.throws(()=>guide.taskPlan(turn,action,[],policy),/third/)
 for(const q of ['Hey Sky Glide','click Search then stop','do not click Search','guide me to Search'])
  assert.throws(()=>guide.taskPlan(guide.parse('Gemini task '+q),proposal('click','Search'),controls,policy))
})
test('twenty scripted public commands map to exactly the intended operation',()=>{
 const commands=[...['up','down','left','right'].map(scroll_direction=>['scroll '+scroll_direction,proposal('scroll','',{scroll_direction})]),
  ...['in','out'].map(d=>['zoom '+d,proposal('zoom_'+d)]),
  ...['Search','Help','Next','Previous','Home','Back','Forward','Edit','View','Tools'].map(name=>['click '+name,proposal('click',name)]),
  ['type Hello',proposal('type','Hello')],['find',proposal('hotkey','',{keys:['ctrl','f']})],
  ['new tab',proposal('hotkey','',{keys:['ctrl','t']})],['wait',proposal('wait')]]
 assert.equal(commands.length,20)
 for(const [q,p] of commands){
  const step=guide.taskPlan(guide.parse('Gemini task '+q),p,[[p.action.text,50,90]],policy)
  assert.equal(step.command,q)
  assert.equal(step.kind,p.action.type)
  if(step.kind==='click')assert.deepEqual(step.point,[50,90])
 }
})

test('coordinate jitter and unused text cannot authorize a third scroll',()=>{
 const turn=guide.parse('Gemini task scroll down then scroll down then scroll down')
 const scroll=(x,text)=>guide.taskPlan(turn,proposal('scroll',text,{x,scroll_direction:'down'}),[],policy)
 const first=scroll(200,'')
 turn.completed.push(first.signature)
 turn.completed.push(scroll(201,'alternate').signature)
 assert.throws(()=>scroll(202,'elsewhere'),/third/)
})
test('Direct requests preserve preview and literal boundaries',()=>{
 assert.deepEqual(guide.parse('Gemini, could you please zoom in then zoom out'),guide.parse('Gemini task zoom in then zoom out'))
 assert.deepEqual(guide.parse('Gemini guide me to Edit'),{mode:'live',command:'to Edit'})
 assert.equal(guide.parse('type Gemini task zoom in'),null)
 assert.equal(guide.parse("Gemini don't click Send"),null)
 assert.equal(guide.parse('Gemini task type Yes, please').command,'type Yes, please')
 assert.equal(assess(proposal('click','Search'),'Could you please click on Search?').review,false)
 assert.equal(assess(proposal('click','Send'),'Please click on Send','Send').review,true)
})

test('final Gemini voice routes allow a public review and preserve Guide',()=>{
 const task=guide.parse('Gemini task click Search')
 for(const words of ['Gemini, click Search.', 'Hey Sky Glide, Gemini task click Search!', 'Gemini could you please click Search?'])
  assert.deepEqual(guide.spoken(words),task)
 assert.deepEqual(guide.spoken('Gemini task show me Search'),{mode:'live',command:'show me Search'})
 for(const words of ['Hey SkyGlide','Gemini task','Gemini desktop find Save','Gemini helium','Quote Gemini task click Send','Gemini task stop','Gemini task do not click Send'])
  assert.equal(guide.spoken(words),null)
})

test('local receipts distinguish dispatch from verified text and reject impossible combinations',()=>{
 assert.match(guide.receipt('verified','type'),/Text verified/)
 assert.match(guide.receipt('sent','click'),/Check the result/)
 assert.throws(()=>guide.receipt('verified','click'))
 assert.throws(()=>guide.receipt('waited','type'))
 assert.throws(()=>guide.receipt('pending','click'))
 assert.match(guide.outcome('done',0,0),/No input/)
 assert.match(guide.outcome('done',2,1),/could not verify/)
 assert.match(guide.outcome('done',1,1),/Text verified/)
 assert.match(guide.outcome('error',1,1),/stopped/)
 assert.match(guide.outcome('done',12,12),/Text verified/)
})
test('only the exact unique user-requested visible state can stop a task as verified',()=>{
 for(const text of ['Browse until “Archive 87” appears','Read on until "Archive 87" is visible']){
  const goal=guide.visibleGoal(text)
  assert.equal(goal,'Archive 87')
  assert.ok(guide.observed(goal,[['Archive 87',7,80]]))
  for(const list of [[],[['Archive 87',-1,80]],[['Archive 87',1,2],['archive 87',3,4]],[['Archive 87 copy',0,1]]])
   assert.equal(guide.observed(goal,list),false)
 }
 assert.equal(guide.visibleGoal('Type until "Send" is shown'),'')
})
test('draft authority follows the requested field, independent of navigation length',()=>{
 const t=guide.parse('Gemini task find the trail form then fill "Survey group" with "North Trail" then enter "East" into "Planning zone"')
 for(const type of ['wait','zoom_in','zoom_out']){
  const step=guide.taskPlan(t,proposal(type),[],policy)
  t.completed.push(step.signature)
 }
 const s=guide.taskPlan(t,proposal('type','North Trail'),[],policy)
 assert.equal(s.field,'Survey group')
 assert.throws(()=>guide.assess(s,{label:'Different',review:false},'Form',policy))
 assert.equal(guide.assess(s,{label:s.field,review:false},'Form',policy).review,false)
 assert.throws(()=>guide.taskPlan(t,proposal('type','Change this'),[],policy))
 t.written++
 assert.throws(()=>guide.taskPlan(t,proposal('type','North Trail'),[],policy))
 for(const action of ['hotkey','click','double_click','right_click','zoom_in'])
  assert.throws(()=>guide.taskPlan(t,proposal(action),[],policy),/unrelated action/)
 assert.equal(guide.taskPlan(t,proposal('wait'),[],policy).kind,'wait')
 assert.equal(guide.taskPlan(t,proposal('type','East'),[],policy).field,'Planning zone')
 t.written++
 assert.throws(()=>guide.taskPlan(t,proposal('type','East'),[],policy))
})
test('draft contracts cannot be granted by a transcript or unsafe names',()=>{
 const text='fill "Project" with "North"'
 assert.throws(()=>guide.taskPlan(guide.parse('Gemini task '+text),proposal('click'),[],policy),/unrelated action/)
 for(const q of ['fill "Password" with "North"','fill "Bank" with "North"',text+' then '+text,text+' then scroll down','fill "Token" with "North"'])
  assert.throws(()=>guide.taskPlan(guide.parse('Gemini task '+q),proposal('type','North'),[],policy))
 assert.throws(()=>guide.taskPlan(guide.parse('Gemini task'),{...proposal('type','North'),transcribed_command:text},[],policy))
})

test('ordinary fallback needs no prefix, preserves guidance and never promotes unsafe input',()=>{
 const command='Locate the trail directory and sort the entries by distance'
 assert.deepEqual(guide.ordinary(command,policy),{mode:'live',command,execute:true,task:true})
 assert.deepEqual(guide.ordinary('Show me the trail list',policy),{mode:'live',command:'Show me the trail list'})
 for(const raw of ['stop now','hey Sky Glide','delete a file','type a note','open captcha','password field','do not click'])
  assert.equal(guide.ordinary(raw,policy),null)
})

test('verified handoff is compiled from the original goal before sharing',()=>{
 const tasks=require('../ui/tasks')
 const goal='Browse until "Trail index" is visible'
 const route=tail=>guide.handoff(goal+' then '+tail,policy,tasks)
 const note=route('open Notepad then type North')
 assert.equal(note.command,goal)
 assert.equal(note.actions[1].value,'North')
 assert.equal(note.actions[1].blankNoteOnly,true)
 assert.equal(route('open Chrome then zoom in').actions[1].kind,'key')
 for(const tail of ['open Chrome then type North','open Terminal then type hello','open settings then maximize','open Chrome then click Send','open Notepad then type password'])
  assert.throws(()=>route(tail))
 assert.throws(()=>guide.handoff('type '+goal+' then open Notepad then type North',policy,tasks))
})

test('ordinary navigation is routine only for exact neutral accessible controls',()=>{
 for(const q of ['Select Search','Could you open the Search button?','Go to Search','Please choose Search']){
  assert.equal(assess(proposal('click','Search'),q).review,false)
  assert.ok(assess(proposal('click','Search'),q,'Send').review)
 }
 assert.ok(assess(proposal('click','Send'),'Open Send','Send').review)
 assert.ok(assess(proposal('click','Search'),'Open Search results').review)
})

test('page loading consumes an attempt but preserves user instruction order',()=>{
 for(const explicit of [true,false]){
  const turn=guide.parse('Gemini task '+(explicit?'wait then ':'')+'open Search then zoom in')
  const step=guide.taskPlan(turn,proposal('wait'),[],policy)
  assert.equal(step.implicitWait,!explicit)
  turn.completed.push(step.signature)
  turn.implicitWaits=Number(step.implicitWait)
  assert.ok(guide.taskPlan(turn,proposal('click','Search'),controls,policy).routine)
 }
})

test('ordinary forms need an explicit field and a literal with no inferred data',()=>{
 const command='Could you fill the Project field with North Trail then put East into the Zone field?'
 assert.deepEqual(guide.draftContract(command,policy),[{field:'Project',value:'North Trail'},{field:'Zone',value:'East'}])
 for(const value of ['this','North and click Next','it from the screen','North and pay'])
  assert.throws(()=>guide.draftContract('fill Project field with '+value,policy))
 assert.throws(()=>guide.taskPlan({command,task:true},proposal('type','Rewritten'),[],policy))
})

test('plain visible goals preserve the original label across a local continuation',()=>{
 const q='Browse until Trail index is visible'
 assert.equal(guide.visibleGoal(q),'Trail index')
 assert.equal(guide.handoff(q+' then open Notepad then type North',policy,require('../ui/tasks')).command,q)
})

test('matching a field on the wrong page cannot skip requested navigation',()=>{
 const turn={task:true,command:'Please open Library then fill the Topic field with North'}
 assert.throws(()=>guide.taskPlan(turn,proposal('type','North'),[],policy),/navigation has not run/)
 const step=guide.taskPlan(turn,proposal('click','Library'),[['Library',240,170]],policy)
 turn.completed.push(step.signature)
 assert.equal(guide.taskPlan(turn,proposal('type','North'),[],policy).field,'Topic')
})
