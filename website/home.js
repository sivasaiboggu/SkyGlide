// Keep previously published tour bookmarks working.
if (['#film','#demo','#windows','#android','#screens','#features','#faq','#restricted'].includes(location.hash)) {
  location.replace('tour.html'+location.hash)
}
const examples = {
  math: ['Calculator', 'Multiply 48 by 12 in Calculator', 'Check the answer in Calculator.'],
  form: ['Contact form', 'Fill form first name Maya, city Hyderabad', 'Check both fields and leave the form unsubmitted.'],
  clip: ['YouTube', 'Play clouds at sunrise on YouTube', 'Look for a video. Playback may need a tap.']
}
const byId = id => document.getElementById(id)
const choices = document.querySelectorAll('[data-demo]')
for (const choice of choices) choice.addEventListener('click', () => {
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
