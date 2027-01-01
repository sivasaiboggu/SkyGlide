const {test}=require('node:test')
const assert=require('node:assert/strict')
const R=require('../ui/requests.js')
const Engine=require('../ui/engine.js')
const Tasks=require('../ui/tasks.js')
test('spoken and typed calculator expressions stay numeric',()=>{
 for(const q of ['in calculator add 7+6','In Calculator add seven plus six.', 'open calculator then add 7 and 6','add 7 to 6 in calculator']){
  const {value}=R.parse(q)
  assert.equal(value,'7+6')
  assert.match(Engine.direct(value).note,/= 13$/)
 }
 for(const text of ['In Calculator calculate eighteen percent of two thousand four hundred and fifty','In Calculator 18% of 2,450']){
  assert.equal(R.math(text).value,'0.18*2450')
  assert.match(Engine.direct(R.math(text).value).note,/= 441$/)
 }
 assert.equal(R.math('in calculator 18 percent of two thousand then pay'),null)
 assert.equal(R.parse('in calculator subtract 4 from 9').value,'9-4')
 for(const q of ['in calculator add 7+6 then pay','in calculator multiply 5+6','in calculator add 7;alert(1)'])assert.equal(R.parse(q),null)
})
test('fixed sites, never URLs supplied by a transcript',()=>{
 for(const name of ['You Tube','Google','Maps','Git Hub','Reddit','Wikipedia','Bing','Duck Duck Go','Spotify','Amazon','Stack Overflow','Hacker News','MDN','arXiv','X']){
  for(const q of ['Open '+name+' and search for A & B','search '+name+' for A & B','find A & B on '+name]){
   assert.deepEqual(R.parse(q),{kind:'site',provider:name.toLowerCase().replaceAll(' ',''),value:'A & B'})
  }
 }
 assert.equal(R.parse('search https://bad.example for demo'),null)
 assert.equal(R.parse('search xbox for demo'),null)
 assert.equal(R.parse('search github for hello\nworld'),null)
})
test('requests bind the app, preserve literal tails and reject unsafe plans',()=>{
 assert.deepEqual(R.context('In Spotify tap Search'),{app:'Spotify',action:'click Search'})
 assert.deepEqual(R.context('on this website scroll down'),{app:'',action:'scroll down'})
 assert.equal(R.context('Open a new tab'),null)
 assert.equal(R.parse('In Notepad write orange, then apple').value,'orange, then apple')
 assert.deepEqual(Engine.appMatches('Xelegram',['Telegram Desktop']),['Telegram Desktop'])
 const steps=['open Telegram Desktop','scroll down','click search']
 assert.equal(Tasks.compile(steps,steps.join(' then '),null,'Telegram Desktop')[0].kind,'installed')
 assert.throws(()=>Tasks.compile(['open Telegram Desktop','click pay'],'open Telegram Desktop then click pay',null,'Telegram Desktop'))
})

test('literal form drafts can follow navigation but no other capability',()=>{
 const {formPlan,context,taskIntent}=require('../ui/requests.js')
 for(const text of ['In this website fill City with Hyderabad','In Chrome click menu then fill City with Hyderabad']){
  const result=formPlan(context(text).action)
  assert.equal(result.name,'city')
  assert.equal(result.text,'Hyderabad')
  assert.equal(result.actions.length,text.includes('Chrome')?1:0)
 }
 assert.equal(formPlan('Fill Title with Birds and cats then open Clock').text,'Birds and cats then open Clock')
 assert.equal(formPlan('tap Filter then scroll down and fill Search with shoes').actions.length,2)
 for(const q of ['fill password with x','tap Pay then fill Title with x','enter then fill City with x','Fill title with \nx','fill City with '])assert.equal(formPlan(q),null)
 assert.ok(taskIntent('Filter results by price'))
 assert.equal(taskIntent('What is the price?'),false)
})

test('named drafts preserve values and reject duplicate and private targets',()=>{
 const values=[{name:'first name',text:'Ada'},{name:'city',text:'London'}]
 assert.deepEqual(R.fields("Fill form first name Ada, city London, don't submit"),values)
 assert.deepEqual(R.fields('fill in this form first name: Ada and city London'),values)
 for(const s of ['city Paris, city Rome','password 123','city London then submit','country US, last name A@B','company Test, click Send'])assert.equal(R.fields('fill form '+s),null)
 assert.equal(R.field('fill city with A, country B').text,'A, country B')
})

test('first name is a literal field even beside a Name field',()=>{
 const labels=[['Name',20,30],['First name',40,50]]
 const target={kind:'click',invoke:true,label:'first name'}
 assert.equal(Engine.locate({...target,fieldTarget:true},labels).value,'First name')
 assert.equal(Engine.locate(target,labels).value,'Name')
})
test('playback requests keep one literal public search or a fixed board',()=>{
 assert.equal(R.parse('play 2048 until the 128 tile').value,'128')
 for(const phrase of ['play 2048','Play twenty forty eight.', 'play 20 48 to 300'])
  assert.deepEqual(R.parse(phrase),{kind:'play',value:'2048',provider:'board'})
 for(const phrase of ['play rain on YouTube','play video about rain'])
  assert.deepEqual(R.parse(phrase),{kind:'play',value:'rain',provider:'video'})
 for(const phrase of ['play video of password','play 2048 then close','play video https://example.org','play video rain then click'])
  assert.equal(R.parse(phrase),null)
})
test('diagrams stay literal even with navigation language',()=>{
 for(const value of ['flowchart Plan then Review then Finish','bar chart Apples 2, Pears 3']){
  assert.deepEqual(R.parse('Draw a '+value),{kind:'play',provider:'studio',value})
 }
 assert.equal(R.parse('type flowchart into a form'),null)
})

test('the notebook is local data with exact keys, bounded storage and no executable output',()=>{
 let rows=[]
 const run=q=>{
  const result=R.notebook(q,rows)
  assert.ok(result && !result.command && !result.plan)
  if(result.updated)rows=result.updated
  return result.message
 }
 assert.equal(R.notebook('Remember routine study as open Calculator'),null)
 assert.match(run('Remember that my project is Maple.'),/Remembered/)
 assert.equal(run('What is my project?'),'project · Maple')
 run('Remember my project is Other')
 assert.equal(run('Recall project'),'project · Maple')
 run('Add task Open Calculator')
 run('Add task review slides')
 assert.equal(run('Next task'),'open calculator')
 run('Finish task open calculator')
 assert.equal(run('Next task'),'review slides')
 run('Reopen task Open Calculator')
 assert.equal(run('Next task'),'open calculator')
 run('Forget task open calculator')
 run('Forget project')
 assert.equal(run('List memories'),'Nothing saved yet.')
 for(const q of ['Remember my password is abc','Remember that my token is red','Add task 1234567','Remember my note is a@b.com'])run(q)
 assert.equal(rows.length,1)
 for(let i=0;i<25;i++)run('Add task item '+i)
 assert.equal(rows.length,20)
})

test('natural field order stays a single literal in the target app',()=>{
 assert.deepEqual(R.context('In Chrome put Hyderabad into the City field'),{app:'Chrome',action:'fill City with Hyderabad'})
 assert.deepEqual(R.formPlan('Type blue sky in the Search box'),{name:'search',text:'blue sky',actions:[]})
 assert.equal(R.formPlan('put 123 into password'),null)
 assert.equal(R.formPlan('put tea then tap edit in the title').actions.length,0)
})
test('named placement keeps navigation separate from the draft',()=>{
 const route=R.placement('In this website tap Filters then type Jaipur into City')
 assert.equal(route.app,'')
 assert.deepEqual(R.formPlan(route.action),{name:'city',text:'Jaipur',actions:[{kind:'click',label:'filters'}]})
 assert.equal(R.formPlan(R.placement('In Photos tap Library and scroll down then write Red and Blue into Title').action).text,'Red and Blue')
 for(const value of ['tap Send','12345','password','Blue then click Home'])
  assert.equal(R.placement('In this app tap Library then type '+value+' into City'),null)
})
test('guided app routes wait only for an explicitly requested tap',()=>{
 const route=R.guided('In this website wait for Filters then tap it and set City to Jaipur')
 assert.equal(route.wait,true)
 assert.equal(R.formPlan(route.action).text,'Jaipur')
 const library=R.guided('In this app go to Library and find Red and Blue')
 assert.equal(R.formPlan(library.action).text,'Red and Blue')
 for(const q of ['wait for Filters then set City to Jaipur','open Library and find birds then click Send','open Pay and find Blue','go to Library then set Password to foo'])
  assert.equal(R.guided('In this app '+q),null)
})
test('Indic field goals preserve the literal and exclude private values',()=>{
 const D=require('../ui/desktop')
 assert.equal(D.translate('शहर में जयपुर लिखो'),'fill City with जयपुर')
 assert.equal(D.translate('నగరంలో హైదరాబాద్ రాయి'),'fill City with హైదరాబాద్')
 assert.equal(D.translate('शहर में पासवर्ड लिखो'),'शहर में पासवर्ड लिखो')
})
