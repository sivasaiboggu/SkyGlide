const edit = document.querySelector('#edit')
const fields = document.querySelector('#fields')
const city = document.querySelector('#city')
const statusLine = document.querySelector('#status')
const mode = document.querySelector('#mode')
const country = document.querySelector('#country')
const extra = document.querySelector('#extra')
const prompt = document.querySelector('blockquote')
const single = prompt.textContent
const examples = new Map([
  ['wait',['In this website wait for Edit then tap it and set City to Hyderabad','Hyderabad']],
  ['hi',['शहर में जयपुर लिखो','जयपुर']],
  ['te',['నగరంలో హైదరాబాద్ రాయి','హైదరాబాద్']]
])
const key = new URLSearchParams(location.search).get('example')
const exercise = examples.get(key)
let timer
function setupExample(){
  clearTimeout(timer)
  if (!exercise) return
  document.querySelector('.switcher').hidden = true
  prompt.textContent = '“' + exercise[0] + '”'
  if (key==='wait'){
    edit.hidden = true
    statusLine.textContent = 'Edit will appear in four seconds.'
    timer = setTimeout(()=>{ edit.hidden=false;check() },4000)
  } else {
    prompt.lang = key
    document.querySelector('.hint').textContent = 'Try typing this in the SkyGlide bar first. Hindi and Telugu voice recognition is experimental. Use an empty City field.'
    fields.hidden=false
    edit.disabled=true
    edit.setAttribute('aria-expanded','true')
    check()
  }
}
mode.addEventListener('click', () => {
  extra.hidden = !extra.hidden
  mode.setAttribute('aria-pressed', String(!extra.hidden))
  mode.textContent = extra.hidden ? 'Try two fields instead' : 'Try one field instead'
  prompt.textContent = extra.hidden ? single : '“Tap Edit then fill form city Hyderabad, country India”'
  reset()
})
function check(){
  if (!extra.hidden) {
    const cityOK = city.value.trim().toLowerCase() === 'hyderabad'
    const countryOK = country.value.trim().toLowerCase() === 'india'
    const ok = !fields.hidden && cityOK && countryOK
    statusLine.classList.toggle('matched',ok)
    statusLine.textContent = fields.hidden ? '1 of 3 · Waiting for Edit'
      : ok ? '✓ Both fields match · Hyderabad, India'
      : cityOK ? '3 of 3 · Waiting for India' : '2 of 3 · Waiting for Hyderabad'
    return
  }
  if (exercise && key !== 'wait'){
    const match = city.value.trim().normalize('NFC') === exercise[1].normalize('NFC')
    statusLine.classList.toggle('matched',match)
    statusLine.textContent = (match ? '✓ City matches ' : 'Waiting for ') + exercise[1]
    return
  }
  const correct = !fields.hidden && city.value.trim().toLowerCase() === 'hyderabad'
  statusLine.classList.toggle('matched',correct)
  statusLine.textContent = fields.hidden ? '1 of 2 · Waiting for Edit'
    : correct ? '✓ Both steps complete · City matches Hyderabad'
    : city.value ? '2 of 2 · Check the spelling of Hyderabad' : '2 of 2 · Waiting for Hyderabad'
}
edit.addEventListener('click',()=>{
  fields.hidden = false
  edit.setAttribute('aria-expanded','true')
  edit.disabled = true
  city.focus({preventScroll:true})
  check()
})
city.addEventListener('input',check)
city.addEventListener('change',check)
country.addEventListener('input',check)
country.addEventListener('change',check)
document.querySelector('#again').addEventListener('click',reset)
function reset(){
  country.value=''
  fields.hidden = true
  city.value = ''
  edit.disabled = false
  edit.setAttribute('aria-expanded','false')
  if(!exercise)edit.focus()
  check()
  setupExample()
}

// Exercise the installed app against a real, delayed accessible control.
// The page has no access to the client and cannot verify an OS overlay.
const watch = document.querySelector('#watch')
const arrival = document.querySelector('#arrival')
const notebook = document.querySelector('#notebook')
const pass = document.querySelector('#pass')
const notice = document.querySelector('#notice')
const restart = document.querySelector('#restart')
let arrivalTimer
function startArrival(){
  clearTimeout(arrivalTimer)
  pass.hidden = true
  notice.textContent = 'Give SkyGlide the command now. A button will appear in 12 seconds and stay here until you reset.'
  arrivalTimer = setTimeout(()=>{
    pass.hidden = false
    notice.textContent = 'The button is ready. Look for the circle from SkyGlide. No click is needed.'
  },12000)
}
watch.addEventListener('click',()=>{
  const active = arrival.hidden
  clearTimeout(arrivalTimer)
  arrival.hidden = !active
  notebook.hidden = active
  mode.hidden = active
  watch.setAttribute('aria-pressed',String(active))
  watch.textContent = active ? 'Return to the notebook' : 'Try a delayed button'
  prompt.textContent = active ? '“Watch for Boarding pass”' : extra.hidden ? single : '“Tap Edit then fill form city Hyderabad, country India”'
  if(active)startArrival()
})
restart.addEventListener('click',startArrival)
pass.addEventListener('click',()=>{
  notice.textContent = 'You opened the sample pass. No trip was booked. Restart to practise highlighting it without clicking.'
})

setupExample()
