// Only the user channel may call these routines. No labels or model messages.
const Desktop=(()=>{
 const commands=new Map(Object.entries({
  'रुको':'stop','रुक जाओ':'stop','बंद करो':'stop','सुनना बंद करो':'stop',
  'कैलकुलेटर खोलो':'open calculator','कैलकुलेटर खोलें':'open calculator','कैलकुलेटर खोलिए':'open calculator',
  'नोटपैड खोलो':'open notepad','नोटपैड खोलें':'open notepad','पेंट खोलो':'open paint',
  'नीचे स्क्रॉल करो':'scroll down','ऊपर स्क्रॉल करो':'scroll up','नीचे जाओ':'scroll down','ऊपर जाओ':'scroll up',
  'नीचे स्क्रॉल करें':'scroll down','नीचे स्क्रोल करो':'scroll down','ऊपर स्क्रॉल करें':'scroll up','ऊपर स्क्रोल करो':'scroll up',
  'కిందకు స్క్రోల్ చేయండి':'scroll down','కిందకి స్క్రోల్ చేయండి':'scroll down','పైకి స్క్రోల్ చేయండి':'scroll up',
  'క్యాలిక్యులేటర్ తెరవండి':'open calculator','క్రోమ్ తెరవండి':'open chrome','क्रोम खोलें':'open chrome',
  'नया टैब खोलें':'new tab','కొత్త ట్యాబ్ తెరవండి':'new tab',
  'पिछला टैब':'previous tab','अगला टैब':'next tab','नया टैब खोलो':'new tab','नई टैब खोलो':'new tab','nayi tab kholo':'new tab','वापस जाओ':'go back',
  'रुको स्काईग्लाइड':'stop','ruko':'stop','aapu':'stop','aagu':'stop','ఆగు':'stop','వినడం ఆపు':'stop',
  'new tab kholo':'new tab','naya tab kholo':'new tab','new tab open cheyi':'new tab',
  'కొత్త ట్యాబ్ తెరువు':'new tab','తదుపరి ట్యాబ్':'next tab','మునుపటి ట్యాబ్':'previous tab',
  'కిందకి స్క్రోల్ చేయి':'scroll down','పైకి స్క్రోల్ చేయి':'scroll up','వెనక్కి వెళ్ళు':'go back',
  'kinda scroll cheyi':'scroll down','paiki scroll cheyi':'scroll up','neeche scroll karo':'scroll down','upar scroll karo':'scroll up',
  'chrome kholo':'open chrome','chrome open cheyi':'open chrome','क्रोम खोलो':'open chrome','క్రోమ్ తెరువు':'open chrome',
  'ఆపు':'stop','ఆపండి':'stop','sunna band karo':'stop',
  'नीचे scroll करो':'scroll down','ऊपर scroll करो':'scroll up','स्क्रॉल डाउन':'scroll down','स्क्रॉल अप':'scroll up',
  'కిందకి scroll చేయి':'scroll down','పైకి scroll చేయి':'scroll up','scroll down చేయి':'scroll down','scroll up చేయి':'scroll up','క్యాలిక్యులేటర్ తెరువు':'open calculator','నోట్‌ప్యాడ్ తెరువు':'open notepad'
 }))
 // Standby gates *final* transcripts in an already active session. Never
 // turn capture on or keep a wake grant for a later, unrelated utterance.
 function wakeTurn(text,standby){
  const clean=text.trim(),wake=/^(?:(?:hey[, ]+)?sky *glide|hey[, ]+glide)(?=$|[ ,.!?।])(?:[ ,.!?।]*)/i
  const body=clean.replace(wake,'')
  const key=body.toLowerCase().replace(/[.!?।]+$/,'').trim()
  if(/^(?:go to sleep|require (?:the )?wake phrase|go to standby)$/.test(key))return {standby:true}
  if(!standby)return {standby:false,text}
  if(!body||body===clean)return {standby:true}
  if(key==='wake up')return {standby:false}
  return {standby:true,text:body}
 }
 // A named site is mandatory. Never turn the tail of a translated
 // request into another browser step or an implicit approval.
 function spokenSearch(phrase){
  const clean=phrase.replace(/[।.!?]+$/,'')
  const lookup=clean.match(/^(?:open(?: up)?|launch|start|using|in) (?:the )?(google chrome|chrome|firefox|microsoft edge|edge|brave)(?: browser)?[,.]? (?:and then |then |and |to )?(?:look up|find|search for) (.{1,140}?) (?:on|in) (you ?tube|google|git ?hub|reddit)[.!?]?$/iu)
  const scope=clean.match(/^(chrome|edge|firefox|brave|क्रोम|క్రోమ్) (?:mein|में|lo|లో|kholo aur|खोलो और|open cheyi tarvata|తెరువు తర్వాత) (.+)$/iu)
  const target=(scope?scope[2]:clean).match(/^(youtube|google|github|wikipedia|यूट्यूब|गूगल|గూగుల్|యూట్యూబ్|गिटहब|గిట్‌హబ్|विकिपीडिया|వికీపీడియా) (?:pe|par|पर|lo|లో) (.+)$/iu)
  if(!target&&!lookup)return ''
  const body=target?.[2]||''
  const query=lookup?.[2]?.trim()||(body.match(/^(?:search (?:karo|करो|cheyi|చేయి)|ढूंढो|खोजो|खोजें|सर्च कीजिए|వెతుకు|వెతకండి|సెర్చ్ చేయండి) (.+)$/iu)||
    body.match(/^(.+?) (?:search (?:karo|करो|cheyi|చేయి)|सर्च करो|खोजो|खोजें|వెతుకు|వెతకండి|సెర్చ్ చేయి)$/iu))?.[1]?.trim()
  if(!query||query.length>140||/[\x00-\x1f\u202a-\u202e\u2066-\u2069]|\b(?:then|never|don't|do not|mat|nahi|vaddu|kaadu|password|otp|token|pin|send|pay|delete|submit|install|click|tap|open|type|approve|allow|go to|scroll|switch|zoom|in a new tab)\b|मत |नहीं|भेजो|हटाओ|पासवर्ड|क्लिक|చేయకు|వద్దు|పంపు|తొలగించు|పాస్‌వర్డ్|క్లిక్|@|:\/\/|\d{5}/iu.test(query))return ''
  if(lookup)return 'In '+lookup[1].replace(/^(google|microsoft) /i,'')+', Search '+lookup[3].replace(' ','')+' for '+query
  const site=({'गिटहब':'GitHub','గిట్‌హబ్':'GitHub','विकिपीडिया':'Wikipedia','వికీపీడియా':'Wikipedia','यूट्यूब':'YouTube','गूगल':'Google','గూగుల్':'Google','యూట్యూబ్':'YouTube'})[target[1]]||target[1]
  const browser=scope&&(/^(क्रोम|క్రోమ్)$/u.test(scope[1])?'Chrome':scope[1])
  return (browser?'In '+browser+', ':'')+'Search '+site+' for '+query
 }
 function translate(text){
  const key=text.normalize('NFC').trim().replace(/[।.!?]+$/,'').replace(/\s+/g,' ')
  const local=key.toLowerCase().replace(/^(?:(?:hey[, ]+)?sky *glide|hey[, ]+glide)[,!. ]+/,'')
  if(/^(?:please )?(?:stop|stop listening|cancel)$/.test(local))return 'stop'
  // Only complete allowlisted requests. Never rewrite a quoted value or
  // treat the tail of a search, a negation or a draft as a command.
  if(text.length<=200&&!/[\r\n\0]/.test(text)){
   const phrase=text.trim().replace(/^(?:(?:hey[, ]+)?sky *glide|hey[, ]+glide)[,!. ]+/i,'').replace(/^(?:(?:can|could|would) you )?(?:please )?/i,'')
   // Literal values only flow to a named field, note, or a site search.
   // No generic translation of page content or recursive plan generation.
   // Consume an explicit draft as a single literal before plan splitting.
   const draft=phrase.match(/^(?:(?:take|make|create|write) (?:a )?(?:new )?note(?: in (?:the )?notes app)?(?: (?:saying|that says|that reads)|[:,])|(?:open(?: up)?|launch|start|in) (?:the )?(?:notes(?: app)?|note pad|notepad)(?:[,.]? (?:and then|and|then|after that)[,]?|[:,.]) (?:please )?(?:type|write|enter|draft)[:,]?|(?:नोट्स|नोटपैड) में (?:लिखो|लिखें|लिखिए)|నోట్స్ లో (?:రాయి|రాయండి|టైప్ చేయండి)) (.{1,120})$/iu)
   if(draft&&!/पासवर्ड|पिन कोड|ओटीपी|పాస్‌వర్డ్|ఓటీపీ|పిన్ కోడ్/u.test(draft[1])&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/.test(phrase))return 'Open Notepad then type '+draft[1]
   const note=phrase.match(/^(?:notes(?: app)?|note ?pad|नोटपैड|నోట్స్) (?:kholo|खोलो|open (?:karo|cheyi|చేయి)|తెరువు) (?:aur|और|phir|tarvata|తర్వాత|and) (?:type|write|लिखो|టైప్ చేయి) (.+)$/iu)
   if(note)return 'Open Notepad then type '+note[1]
   const named=phrase.match(/^(शहर|देश|शीर्षक|सर्च बॉक्स) में (.{1,100}) (?:लिखो|लिखिए|टाइप करो)$/u)||
     phrase.match(/^(నగరం|దేశం|శీర్షిక|సెర్చ్ బాక్స్) ?లో (.{1,100}) (?:రాయి|రాయండి|టైప్ చేయి|టైప్ చేయండి)$/u)
   if(named&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069@]|पासवर्ड|पिन|ओटीपी|भेजो|పాస్‌వర్డ్|ఓటీపీ|పిన్|పంపు|\d{5}|\b(?:then|password|otp|pin|send|submit|click|tap)\b/iu.test(named[2])){
    const fields={'शहर':'City','देश':'Country','शीर्षक':'Title','सर्च बॉक्स':'Search','నగరం':'City','దేశం':'Country','శీర్షిక':'Title','సెర్చ్ బాక్స్':'Search'}
    return 'fill '+fields[named[1]]+' with '+named[2]
   }
   const search=spokenSearch(phrase)
   if(search)return search
   const launch=local.match(/^(?:please )?(calculator|chrome|notepad|notes|notes app|paint|कैलकुलेटर|క్యాలిక్యులేటర్|नोटपैड|నోట్‌ప్యాడ్) (?:ko |को |ని )?(?:kholo|khol do|खोलो|खोल दो|open (?:karo|करो|cheyi|chey|చేయి|చేయండి)|తెరువు)$/u)
   if(launch){
    const name=launch[1]
    if(/^(?:notes|notepad|नोट|నోట్)/u.test(name))return 'open notepad'
    return 'open '+(['chrome','paint'].includes(name)?name:'calculator')
   }
   const scroll=local.match(/^(?:(?:please|कृपया|దయచేసి) )?(?:((?:upar|oopar|paiki|pai ki|ऊपर|పైకి|పై కి))|(?:neeche|niche|neechey|kinda|kindaki|kindaku|kinda ki|krindaki|नीचे|కిందకి|కిందకు|క్రిందకి|క్రిందకు)) (?:scroll|स्क्रॉल|स्क्रोल|స్క్రోల్) (?:karo|kijiye|karein|cheyi|chey|cheyyi|cheyandi|करो|करें|कीजिए|చేయి|చెయ్యి|చేయండి)$/u)
   if(scroll)return scroll[1]?'scroll up':'scroll down'
   const direction=local.match(/^(?:(?:please|कृपया|దయచేసి) )?(?:scroll|स्क्रॉल|स्क्रोल|స్క్రోల్) (up|down|अप|डाउन|అప్|డౌన్) (?:karo|kijiye|karein|cheyi|chey|cheyyi|cheyandi|करो|करें|कीजिए|చేయి|చెయ్యి|చేయండి)$/u)
   if(direction)return ['up','अप','అప్'].includes(direction[1])?'scroll up':'scroll down'
  }
  return commands.get(local)||text
 }
 function percent(q){
  const m=q.match(/^(\d{1,5})(?:\.(\d{1,3}))? *(?:%|percent|per cent) of (\d{1,9}(?:\.\d{1,5})?)$/)
  if(!m)return null
  const digits=m[1].padStart(3,'0')
  const factor=(digits.slice(0,-2)+'.'+digits.slice(-2)+(m[2]||'')).replace(/^0+(?=\d)/,'').replace(/0+$/,'').replace(/\.$/,'')
  return factor+'*'+m[3]
 }
 function evidence(step,result,launched,changed){
  if(result==='verifiedField')return 'draft verified locally'
  if(step.kind==='open'&&launched)return 'verified foreground app'
  return changed?'input sent, controls changed, goal unverified':'input sent, no change verified'
 }
 function safeReply(reply,turns,finish=false){
  // A planner can request termination. Only the host can attest to an
  // outcome, and its evidence is limited to the step it actually checked.
  const actions=turns.filter(t=>t.action)
  const claim=/\b(done|finished|completed?|success(?:ful(?:ly)?)?|saved|submitted|sent|deleted|paid|verified|installed|booked|purchased|clicked|opened|all set|accomplished|taken care of)\b/i
  if(!finish&&!claim.test(reply))return reply
  if(!actions.length)return 'No further action. Try a more specific task.'
  if(actions.some(t=>t.Output.status.startsWith('input sent')))
   return 'Input sent. I could not verify the result. Check the app before continuing.'
  const last=turns.at(-1)?.Output.status
  if(last==='verified foreground app'||last==='draft verified locally')return last
  return 'Task ended without a final answer. Check the app.'
 }
 function matches(rows,query){
  const needle=query.trim().toLowerCase()
  return rows.filter(row=>row.toLowerCase().includes(needle))
 }
 const queuePrefix=/^(?:queue\b|(?:run|show|clear|undo|list) (?:the )?queue\b)/i
 function enqueue(raw,previous){
  if(previous.length>=12)throw Error('The queue holds up to 12 steps.')
  const step=raw.trim().toLowerCase().replace(/[.!?]$/,'')
  if(!/^(?:open (?:notepad|calculator|paint|explorer|settings)|snap (?:left|right)|maximize|restore|center|scroll (?:up|down)|(?:next|previous|new) tab)$/.test(step))
   throw Error('Queue a local navigation command such as “Open Calculator” or “Snap left”.')
  return [...previous,step]
 }
 const notePrefix=/^(?:(?:create|rename|archive|restore) (?:file|note)|save note|save in notepad)\b/i
 function note(text){
  text=text.replace(/^save in notepad /i,'save note ')
  const match=text.match(/^(create|save|rename|archive|restore) (?:note|file) ([a-z0-9][a-z0-9 _-]{0,47}\.txt)(.*)$/i)
  if(!match)return null
  const [,op,name,tail]=match
  let verb=op.toLowerCase(),target='',body=''
  if(verb==='rename'){
   const m=tail.match(/^ to ([a-z0-9][a-z0-9 _-]{0,47}\.txt)$/i)
   if(!m)return null
   target=m[1]
  }else if(verb==='create'||verb==='save'){
   if(tail&&!/^: .{1,400}$/.test(tail))return null
   verb='create';body=tail.slice(2)
  }else if(tail)return null
  return {verb,name,target,text:body,stamp:''}
 }
 return {translate,wakeTurn,percent,evidence,safeReply,matches,notePrefix,note,queuePrefix,enqueue}
})()
if(typeof module!=='undefined')module.exports=Desktop
