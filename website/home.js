// Keep previously published tour bookmarks working.
if (['#film','#demo','#windows','#android','#screens','#features','#faq','#restricted'].includes(location.hash)) {
  location.replace('tour.html'+location.hash)
}
const examples = {
  memory: ['Local notebook', 'What is my project?', 'Only details you choose to save.'],
  math: ['Calculator', 'Multiply 48 by 12 in Calculator', 'Check the answer in Calculator.'],
  form: ['Contact form', 'Fill form first name Maya, city Hyderabad', 'Check both fields and leave the form unsubmitted.'],
  clip: ['YouTube', 'Play clouds at sunrise on YouTube', 'Look for a video. Playback may need a tap.']
}
const byId = id => document.getElementById(id)
const choices = document.querySelectorAll('[data-demo]')
for (const choice of choices) choice.addEventListener('click', () => {
  silenceExample()
  const id = choice.dataset.demo
  const [title, request, caption] = examples[id]
  byId('app').textContent = title
  byId('request').textContent = request
  byId('caption').textContent = 'Example · ' + caption
  for (const button of choices) {
    button.setAttribute('aria-pressed', String(button === choice))
    byId(button.dataset.demo).hidden = button !== choice
  }
  if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
    const bar = document.querySelector('.bar')
    bar.getAnimations().forEach(a => a.cancel())
    bar.animate([{transform:'translateY(7px)',opacity:.65}, {transform:'translateY(0)',opacity:1}], {duration:330, easing:'ease-out'})
  }
})

// Only speak these static samples with an installed English voice.
const replies = {
  math: 'Forty-eight times twelve is five hundred and seventy-six.',
  memory: 'Your project is Maple.',
  form: 'I checked two fields. Nothing was submitted.',
  clip: 'Here is Clouds at sunrise.'
}
const speaker = byId('speak')
const synth = window.speechSynthesis
let playback
function localVoice() {
  return synth?.getVoices().find(voice => voice.localService && /^en(-|_|$)/i.test(voice.lang))
}
function silenceExample() {
  if (!playback) return
  playback = null
  synth.cancel()
  speaker.querySelector('span').textContent = 'Hear a reply'
  document.querySelector('.stage').classList.remove('speaking')
}
function refreshSpeaker() {
  speaker.hidden = !localVoice() || !window.SpeechSynthesisUtterance
}
if (synth) {
  refreshSpeaker()
  synth.addEventListener('voiceschanged',refreshSpeaker)
  speaker.addEventListener('click', () => {
    if (playback) return silenceExample()
    const voice = localVoice()
    if (!voice) return refreshSpeaker()
    const example = document.querySelector('[data-demo][aria-pressed=true]').dataset.demo
    const speech = new SpeechSynthesisUtterance(replies[example])
    speech.voice = voice
    speech.lang = voice.lang
    speech.onend = speech.onerror = () => { if (playback === speech) silenceExample() }
    playback = speech
    speaker.querySelector('span').textContent = 'Stop reply'
    document.querySelector('.stage').classList.add('speaking')
    synth.speak(speech)
    setTimeout(() => { if (playback === speech) silenceExample() }, 12000)
  })
  window.addEventListener('pagehide',silenceExample)
}
