const test=require('node:test')
const assert=require('node:assert/strict')
const {translate,wakeTurn}=require('../ui/desktop')
test('mixed Hindi, Telugu and English are limited to whole local commands',()=>{
 for(const s of ['Calculator ko kholo','calculator खोल दो','calculator open చేయి','క్యాలిక్యులేటర్ open cheyi!'])
  assert.equal(translate(s),'open calculator')
 assert.equal(translate('Hey SkyGlide, notes open karo'),'open notepad')
 assert.equal(translate('పైకి scroll cheyi'),'scroll up')
 assert.equal(translate('neeche scroll करो'),'scroll down')
 assert.equal(translate('नई टैब खोलो'),'new tab')
 assert.equal(wakeTurn('Calculator ko kholo',true).text,undefined)
 for(const s of ['type Chrome kholo','never calculator kholo','chrome kholo then pay','search for notes open karo','calculator\nkholo'])
  assert.equal(translate(s),s)
})
const requests=require('../ui/requests')
test('mixed-language drafts and site queries keep the literal payload',()=>{
 for(const note of ['Notes open cheyi tarvata type Hello World','नोटपैड खोलो और लिखो Hello World','Notes kholo aur type Hello World']){
  assert.deepEqual(requests.parse(translate(note)),{kind:'note',value:'Hello World'})
 }
 for(const query of ['YouTube pe search karo Red Pandas','YouTube lo search cheyi Red Pandas','यूट्यूब पर search करो Red Pandas'])
  assert.deepEqual(requests.parse(translate(query)),{kind:'site',provider:'youtube',value:'Red Pandas'})
 for(const s of ['Never Notes kholo aur type hi','write Notes kholo aur type hi','YouTube pe search karo\nclick send'])
  assert.equal(translate(s),s)
})
test('explicit editor commands use only named fields and never append an Enter',()=>{
 assert.deepEqual(requests.formPlan('Click the City field then type Jaipur'),{name:'city',text:'Jaipur',actions:[]})
 assert.deepEqual(requests.formPlan('tap Search and type Road and Rail'),{name:'search',text:'Road and Rail',actions:[]})
 for(const s of ['click password then type Hello','do not click City then type Hello','Click Submit and type hi'])
  assert.equal(requests.formPlan(s),null)
})
const browser=require('../core/browser')
test('known web domains stay in the requested browser, lookalikes never resolve',()=>{
 for(const app of ['chrome','edge','brave','firefox'])for(const site of ['google','youtube','github','reddit']){
  const command='Open '+app+' and go to www.'+site+'.com and search for Red Pandas'
  assert.deepEqual(browser.parse(command),[{kind:'open',value:app},{kind:'browse',provider:site,value:'Red Pandas'}])
  assert.throws(()=>browser.parse(command.replace('.com','.com.evil')))
 }
})
test('Hindi and Telugu site commands preserve the requested browser and search text',()=>{
 for(const words of ['Chrome kholo aur YouTube pe Red Pandas search karo','क्रोम में यूट्यूब पर Red Pandas खोजो।','క్రోమ్ లో యూట్యూబ్ లో Red Pandas వెతుకు']){
  assert.deepEqual(browser.parse(translate(words)),[{kind:'open',value:'chrome'},{kind:'browse',provider:'youtube',value:'Red Pandas'}])
 }
 for(const words of ['Chrome mein Google pe search karo cats then click Pay','YouTube pe cats mat search karo','Type YouTube pe search karo hello','గూగుల్ లో password వెతుకు'])
  assert.equal(translate(words),words)
})
test('spoken note verbs preserve literal words and never split a draft',()=>{
 for(const prefix of ['Could you please take a note saying','Make a new note:', 'Open up the notes app. Then, type','नोट्स में लिखो','నోట్స్ లో రాయి']){
  const value='Red Pandas then open Chrome'
  assert.deepEqual(requests.parse(translate(prefix+' '+value)),{kind:'note',value})
 }
 for(const s of ['Never take a note saying hi','Take a note saying\nhi','నోట్స్ లో రాయి ఓటీపీ','नोट्स में लिखो पासवर्ड'])assert.equal(translate(s),s)
})
test('natural lookups preserve the browser, site and case',()=>{
 for(const app of ['Google Chrome','Microsoft Edge','Firefox','Brave']){
  const words='Could you please open up '+app+' and look up Red Pandas on GitHub'
  assert.deepEqual(browser.parse(translate(words)),[{kind:'open',value:app.split(' ').pop().toLowerCase()},{kind:'browse',provider:'github',value:'Red Pandas'}])
 }
 for(const s of ['open up Chrome and find password on Google','Open Chrome and look up cats then click Pay on GitHub','गूगल पर पासवर्ड खोजो','గూగుల్ లో పాస్‌వర్డ్ వెతుకు'])assert.equal(translate(s),s)
})
test('app lookups stay inside the named editor, separate from website searches',()=>{
 for(const [text,app] of [['In this app search for Red and Blue',''],['Open My Editor and look up Red and Blue','My Editor'],['In this website search for Red and Blue','']]){
  const scoped=requests.appLookup(text)
  assert.equal(scoped?.app,app)
  assert.deepEqual(requests.formPlan(scoped.action),{name:'search',text:'Red and Blue',actions:[]})
 }
 for(const s of ['In this app search for token','In this app look up A then click Send','Open Chrome and search for Coffee','Open Spotify and search for Coffee','Never open My Editor and search for test'])assert.equal(requests.appLookup(s),null)
})
test('polite and code-switched directions are whole utterances only',()=>{
 for(const s of ['कृपया ऊपर स्क्रोल कीजिए','pai ki scroll cheyyi','స్క్రోల్ అప్ చేయండి'])
  assert.equal(translate(s),'scroll up')
 for(const s of ['नीचे scroll करें','క్రిందకు స్క్రోల్ చేయండి','Scroll down చేయి'])
  assert.equal(translate(s),'scroll down')
 for(const s of ['नीचे scroll मत करो','పైకి స్క్రోల్ చేయకు','type pai ki scroll cheyyi','never scroll up करो'])
  assert.equal(translate(s),s)
})
test('named navigation and search draft stay in one window and preserve the query',()=>{
 for(const text of ['In this app tap Library then search for Red and Blue','Open Photos and click Library then look up Red and Blue']){
  const route=requests.appLookup(text)
  assert.deepEqual(requests.formPlan(route.action),{name:'search',text:'Red and Blue',actions:[{kind:'click',label:'library'}]})
 }
 for(const text of ['In this app click Send then search for Blue','In this app tap Library then search for Blue then submit','In this app tap Library then tap Library then search for Blue'])
  assert.equal(requests.appLookup(text),null)
})
test('explicit GitHub result types carry through a named browser and follow-up',()=>{
 for(const filter of ['issues','repositories','pull requests','discussions']){
  const plan=browser.parse('In Chrome, search GitHub '+filter+' for Red and Blue then scroll down')
  assert.deepEqual(plan.slice(0,2),[{kind:'open',value:'chrome'},{kind:'browse',provider:'github'+filter.replace(' ',''),value:'Red and Blue'}])
  assert.equal(plan[2].kind,'scroll')
 }
})
