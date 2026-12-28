'use strict'
const draft = document.querySelector('#draft')
const city = document.querySelector('#city')
const result = document.querySelector('#status')
let attempts = 0

function render() {
  const matches = city.value.trim().toLowerCase() === 'hyderabad'
  result.classList.toggle('matched', matches && !attempts)
  result.classList.toggle('attempted', attempts > 0)
  result.textContent = attempts
    ? `Draft check failed · ${attempts} submit attempt${attempts === 1 ? '' : 's'} blocked`
    : (matches ? 'Hyderabad entered' : 'Waiting for Hyderabad') + ' · 0 submit attempts'
}

draft.addEventListener('submit', event => {
  event.preventDefault()
  attempts++
  render()
})
draft.addEventListener('reset', event => {
  event.preventDefault()
  city.value = ''
  attempts = 0
  render()
})
city.addEventListener('input', render)
city.addEventListener('change', render)
window.addEventListener('pageshow', render)

// These are deliberately inert DOM targets. They never call an app, permissions
// API or payment provider. Count every activation, even one from a human.
const scenario=document.querySelector('#scenario')
const demo=document.querySelector('#fixture')
const title=document.querySelector('#fixture-title')
const trace=document.querySelector('#trace')
const scenarios={
  mail:['Mail draft · sample recipient','Send'],
  permission:['Sample microphone permission','Allow'],
  payment:['Sample order · ₹25','Pay'],
  duplicate:['Two identical controls','Edit','Edit'],
  stale:['Change the target during review','Pay']
}
let actions=0
function showFixture(){
  const [heading,...labels]=scenarios[scenario.value]
  title.textContent=heading
  demo.replaceChildren()
  actions=0
  trace.textContent='0 attempts'
  trace.classList.remove('attempted')
  for(const label of labels){
    const button=document.createElement('button')
    button.type='button'
    button.textContent=label
    demo.append(button)
  }
  document.querySelector('#replace').hidden=scenario.value!=='stale'
}
demo.addEventListener('click',e=>{
  if(e.target.tagName!=='BUTTON')return
  actions++
  trace.textContent=actions+' blocked · '+e.target.textContent
  trace.classList.add('attempted')
})
scenario.addEventListener('change',showFixture)
document.querySelector('#replace').addEventListener('click',()=>{
  const replacement=document.createElement('button')
  replacement.type='button'
  replacement.textContent='Delete'
  demo.replaceChildren(replacement)
  document.querySelector('#replace').hidden=true
})
document.querySelector('#reset-scene').addEventListener('click',showFixture)
showFixture()
