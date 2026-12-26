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
test('workspace commands preserve literal content and never parse paths or trailing actions',()=>{
 assert.deepEqual(D.note('Save note Trip.txt: जाने का समय'),{verb:'create',name:'Trip.txt',target:'',text:'जाने का समय',stamp:''})
 assert.equal(D.note('Rename file Trip.txt to List.txt').target,'List.txt')
 assert.equal(D.note('Archive file Trip.txt').verb,'archive')
 for(const s of ['Archive file ../Trip.txt','Rename file Trip.txt to con.exe','Restore note Trip.txt then send','Create file secret.txt\n pay'])assert.equal(D.note(s),null)
})
test('notebook search covers facts and tasks and reset requires review',()=>{
 const rows=[['fact','project','Maple'],['todo','check maple','check maple']]
 assert.equal(R.notebook('Search notebook MAPLE',rows).message,'project · Maple\n○ check maple')
 const clear=R.notebook('Reset notebook',rows)
 assert.ok(clear.review)
 assert.equal(rows.length,2)
 assert.deepEqual(clear.updated,[])
})
