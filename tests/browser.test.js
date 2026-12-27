const test=require('node:test')
const assert=require('node:assert/strict')
const B=require('../core/browser')
test('grouped navigation stays in the named browser and preserves literal query conjunctions',()=>{
 const steps=B.parse('In Chrome, open a new tab then search GitHub for swift and rust then click Issues then scroll down')
 assert.deepEqual(steps.map(a=>a.kind),['open','key','browse','click','scroll'])
 assert.deepEqual(steps[2],{kind:'browse',provider:'github',value:'swift and rust'})
 assert.equal(steps[3].label,'issues')
 assert.equal(B.parse('Open YouTube and search for pandas then scroll down')[0].provider,'youtube')
 assert.equal(B.parse('Search for pandas in Chrome')[0].value,'chrome')
 assert.equal(B.parse('search github for SkyGlide then zoom in')[0].value,'SkyGlide')
 assert.equal(B.parse('open chrome then new tab then search for red pandas then zoom in')[2].value,'red pandas')
 assert.deepEqual(B.parse('find Privacy on this page'),[{kind:'pageFind',value:'Privacy'}])
})
test('open known sites in a specific tab without handing the URL to another app',()=>{
 const steps=B.parse('Open Chrome and go to GitHub in a new tab then click Issues')
 assert.deepEqual(steps.map(s=>s.kind),['open','key','browse','click'])
 assert.deepEqual(steps[2],{kind:'browse',provider:'home',value:'github'})
 assert.equal(B.parse('Search GitHub for SkyGlide in a new tab')[1].provider,'github')
 assert.equal(B.parse('In Chrome go to YouTube then search for jazz')[1].provider,'youtube')
 assert.throws(()=>B.parse('switch to the first tab then visit javascript:alert(1)'))
})
test('bind numbered, last, spoken and named tabs to the actual title',()=>{
 const titles=['Example','GitHub – SkyGlide','Outlook Inbox']
 for(const [q,n] of [['first tab',1],['switch to the second tab',2],['go to tab 2',2],['tab number two',2],['switch to the GitHub tab',2],['switch to tab called GitHub',2],['last tab',3]]){
  assert.deepEqual(B.resolve(B.parse(q)[0],titles),{kind:'browserTab',value:titles[n-1],x:n},q)
 }
 assert.throws(()=>B.resolve(B.tab('switch to the GitHub tab'),[...titles,'GitHub Docs']),/Several/)
 for(const q of ['tab 0','tab 7','switch to the Hub tab'])assert.throws(()=>B.resolve(B.tab(q),titles))
 assert.throws(()=>B.resolve(B.tab('tab 1'),['Password Manager']))
})
test('invalid tails stop the entire plan and typing stays literal',()=>{
 for(const q of ['open Chrome then search for sky then launch a rocket','search github for foo then press enter','search for red then click Buy then enter password','first tab then do not send','tab two then open terminal',Array(65).fill('first tab').join(' then ')])assert.throws(()=>B.parse(q),undefined,q)
 for(const q of ['type search for SkyGlide then click Send','open Notepad then type hello then first tab','open a new tab','close the current tab','search github for alpha','Open YouTube and search for red pandas','open Calculator then snap left'])assert.equal(B.parse(q),null,q)
})
test('wait for an accessible control without interpreting its name as a command',()=>{
 const steps=B.parse('In Chrome click Filters then wait for the button Next to appear then choose the link Next')
 assert.deepEqual(steps.map(a=>a.kind),['open','click','waitControl','click'])
 assert.equal(steps[2].label,'next')
 assert.equal(steps[3].label,'next')
 assert.equal(B.parse('type wait for the link Send then click it'),null)
 assert.equal(B.parse('wait for a train'),null)
})
