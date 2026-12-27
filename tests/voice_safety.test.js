const test=require('node:test'),assert=require('node:assert/strict')
const routing=require('../core/routing.js'),engine=require('../ui/engine.js')
test('stop for vetoes even when embedded in a longer instruction',()=>{
 for(const text of ["don't send it","draft it, don’t submit","without sending","DO NOT click Send","never submit", "avoid posting"])assert.ok(routing.veto.test(text),text)
 for(const text of ['send an email','a sender','click subscription'])assert.ok(!routing.veto.test(text),text)
})
test('stop robot challenges in requests, titles and control names',()=>{
 for(const text of ['CAPTCHA','hCaptcha','reCAPTCHA','Verify you’re human',"I'm not a robot",'Robot check'])assert.ok(routing.challenge.test(text),text)
})
test('classify named controls independently of model recommendations',()=>{
 for(const [value,key] of Object.entries({Reply:'send',Discard:'delete',Buy:'purchase',Pay:'payment',Password:'password',Install:'settings'}))
   assert.deepEqual(routing.risks({kind:'click',value}),[key])
 assert.deepEqual(routing.risks({kind:'click',value:'Wi-Fi'},'Settings'),['settings'])
 assert.deepEqual(routing.risks({kind:'click',value:'Buy and pay'}),['payment','purchase'])
 assert.deepEqual(routing.risks({kind:'type',value:'I can pay tomorrow'}),[])
})
test('short navigation names stay local',()=>{
 for(const [text,key] of [['back','go back'],['reload','refresh']])assert.equal(engine.direct(text)?.value,key)
})
test('localized controls and private browser titles are reviewed even without English labels',()=>{
 for(const [value,key] of [['भुगतान करें','payment'],['అనుమతించు','settings'],['పంపు','send'],['अनुमति दें','settings']])
  assert.deepEqual(routing.risks({kind:'click',value}),[key])
 for(const title of ['InPrivate','Incognito','Private browsing','भुगतान करें','ఇన్‌బాక్స్'])
  assert.ok(routing.privateView.test(title),title)
})
