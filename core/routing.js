// Local routing only. A hypothesis never holds a native ticket or submits text.
const Routing=(()=>{
 const privateView=/\b(outlook|mail|email|messages?|inbox|gmail|whats ?app|teams|discord|slack|telegram|signal|messenger|chats?|direct messages?|banking|security|windows defender|inprivate|incognito|private (?:window|browsing|tab)|wallet|payment|checkout)\b|इनबॉक्स|भुगतान|ईमेल|गुप्त टैब|ఇన్‌బాక్స్|చెల్లింపు|ఈమెయిల్|అజ్ఞాత ట్యాబ్/i
 const secrets=/\b(pass(?:word|phrase|code)|credentials?|api[ _-]?key|one.time (?:password|code)|otp|pin code|secret|auth(?:orization)? token|private key|security code|recovery (?:key|phrase)|bearer |sk-[\w-]{8}|gh[pousr]_[\w]{8}|github_pat_|AKIA[A-Z0-9]{12})|(?:\d[ -]?){13,19}/i
 const sensitive=/\b(send|post|publish|share|upload|order|subscribe|donate|bid|book|erase|empty|wipe|execute|approve|authorize|apply changes|update account|save changes|change password|buy|pay|purchase|checkout|transfer|subscribe|delete|remove|overwrite|replace|discard|format disk|install|uninstall|allow|reset|sign in|login|submit|confirm|accept|run as|grant|security|firewall|permissions?)\b/i
 const neutral=/^(issues|pull requests|repositories|documentation|readme|code|results|videos|images|edit|file|settings|open|new|new document|new file|new folder|downloads|browse|next|previous|search|home|back|next page|previous page|help|zoom in|zoom out|refresh|library|history tab|view|sort|menu|more options|expand|collapse|next tab|previous tab|find|play|pause|filter|filters|close menu|cancel|new tab|address bar|search box|clear search|more|show more|show less|overview|details|sort by|favorites|bookmarks|all apps|documents|pictures|videos|music|this pc|desktop|folders|up one level|zoom|full screen|exit full screen|mute|unmute|restart playback)$/i
 const directSend=/^send (?:this |the )?(?:email|mail|message)[.!?]*$/i
 function timer(text){
  const value=text.toLowerCase().replace(/[.!?]+$/,'').match(/^(?:(?:set|start) (?:a |an )?)?(?:timer (?:for )?)?(\d{1,5}|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty|sixty)[ -](second|minute|hour)s?(?: timer)?$/)
  if(!value||!/(?:^| )timer\b/i.test(text))return 0
  const n=Number(value[1])||({one:1,two:2,three:3,four:4,five:5,six:6,seven:7,eight:8,nine:9,ten:10,fifteen:15,twenty:20,thirty:30,sixty:60})[value[1]]
  const seconds=n*({second:1,minute:60,hour:3600})[value[2]]
  return seconds>=1&&seconds<=86400?seconds:0
 }
 function steer(text){
  const m=text.trim().match(/^(?:(?:wait|actually|instead|no)[, .!]+)?(?:(?:put|move|do|snap) (?:it |this |that )?)?(?:(?:to|on) )?(?:the )?(left|right)(?: side)?[.!?]*$/i)
  return m?'snap '+m[1].toLowerCase():''
 }
 function normal(text){
  if(/^(?:type|write|search for|google|label|note) /i.test(text))return text
  if(directSend.test(text))return 'click Send'
  return text.replace(/^where['’]s /i,'where is ').replace(/^where can i find /i,'where is ')
 }
 // A decoder can repeat a high-confidence phrase long after a short sound.
 // Screen and keyboard input never go through this speech-only filter.
 function looped(q){
  const words=q.toLowerCase().match(/[\p{L}\p{N}]+/gu)||[]
  for(let size=1;size<=8&&size*3<=words.length;size++){
   let repeated=0
   for(let i=size;i<words.length;i++){
    repeated=words[i]===words[i-size]?repeated+1:0
    if(repeated>=size*2)return true
   }
  }
  return false
 }
 function noise(text){
  const q=text.trim()
  return !q||q.length>4096||(q.length>500&&!/ then /i.test(q))||q.split(/\bthen\b/i).some(looped)||secrets.test(q)||/^(?:\[.*\]|\(.*\)|[♪♫]+|thank you(?: for watching)?|subtitles by .*)[.!?]*$/i.test(q)||
   /\b(\w+)(?: +\1){4,}\b/i.test(q)||/[\u0000-\u001f\u202a-\u202e\u2066-\u2069]/.test(q)
 }
 const challenge=/\b(?:(?:re|h)?captcha|robot check|(?:i am|i['’]?m) not a robot|verify (?:that )?you(?: are|['’]re) (?:a )?human|human verification)\b/i
 const veto=/\b(?:do\s+not|don['’]?t|never|without|avoid|no)\s+(?:(?:ever|actually|please|also|press|click|hit|automatically)\s+)*(?:send(?:ing)?|submit(?:ting)?|post(?:ing)?|publish(?:ing)?)\b/i
 const categories={
  send:/\b(send|submit|reply|post|publish|share|upload|forward message)\b|भेजें|भेजो|जमा करें|పంపు|పంపండి|సమర్పించు/i,
  delete:/\b(delete|erase|remove|discard|wipe|empty trash|move to trash|overwrite)\b|हटाएं|हटाएँ|मिटाएँ|తొలగించు|తొలగించండి/i,
  payment:/\b(pay|payment|transfer|donate|authorize|wire money)\b|भुगतान|पैसे भेजें|చెల్లించు|చెల్లింపు/i,
  purchase:/\b(purchase|buy|order|subscribe|checkout|place bid|book now)\b|खरीदें|खरीदो|కొనండి|కొనుగోలు/i,
  password:/\b(passcode|password|pin code|security code|sign in|log in)\b|पासवर्ड|పాస్‌వర్డ్/i,
  settings:/\b(lock pc|lock computer|change settings|save changes|enable|disable|turn on|turn off|install|uninstall|allow|grant|permissions?|reset device|apply changes)\b|अनुमति दें|स्वीकार करें|अनुमतियां|అనుమతించు|అనుమతులు/i
 }
 function risks(action,title=''){
  if(!action||!['click','key','lock','installed','type'].includes(action.kind))return []
  const value=action.kind==='type'?action.fieldName||'':action.value||''
  const result=Object.keys(categories).filter(k=>categories[k].test(value))
  if(action.kind==='click'&&/\b(settings|control panel)\b/i.test(title)&&!result.includes('settings'))result.push('settings')
  if(action.kind==='key'&&/^(enter|paste)$/.test(value))result.push('send')
  return result
 }
 return {challenge,veto,categories,risks,privateView,sensitive,secrets,neutral,directSend,normal,steer,timer,noise}
})()
if(typeof module!=='undefined')module.exports=Routing
