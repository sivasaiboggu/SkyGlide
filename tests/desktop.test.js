const {test}=require('node:test')
const assert=require('node:assert/strict')
const D=require('../ui/desktop')
const R=require('../ui/requests')
const Engine=require('../ui/engine')
test('percentage requests drive the real Calculator route',()=>{
 for(const q of ['Calculate 18% of 2450 in Calculator','In Calculator eighteen percent of 2450']){
  assert.equal(R.parse(q).value,'0.18*2450')
  assert.match(Engine.direct(R.parse(q).value).note,/ = 441$/)
 }
 assert.equal(D.percent('0.5% of 100'),'0.005*100')
 assert.equal(D.percent('100 percent of 77'),'1*77')
 assert.equal(D.percent('10% of 10 then send'),null)
})
test('localized phrases must match the whole request',()=>{
 assert.equal(D.translate('कैलकुलेटर खोलो।'),'open calculator')
 assert.equal(D.translate('रुक जाओ'),'stop')
 assert.equal(D.translate('ఆపు'),'stop')
 for(const q of ['type रुको','कैलकुलेटर खोलो then buy','do not stop'])assert.equal(D.translate(q),q)
})
test('a settled control tree cannot verify an agent success claim',()=>{
 const status=D.evidence({kind:'click'},true,'123',true)
 assert.equal(D.safeReply('Done',[{action:'click',Output:{status}}]).startsWith('Input sent.'),true)
 assert.equal(D.evidence({kind:'open'},null,'7:4',false),'verified foreground app')
 assert.equal(D.evidence({kind:'type'},'verifiedField',null,true),'draft verified locally')
 assert.deepEqual(D.matches(['Click · sent','scroll · sent'],'CLICK'),['Click · sent'])
})
