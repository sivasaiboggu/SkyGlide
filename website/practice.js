const edit = document.querySelector('#edit')
const fields = document.querySelector('#fields')
const city = document.querySelector('#city')
const statusLine = document.querySelector('#status')
function check(){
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
  check()
})
city.addEventListener('input',check)
city.addEventListener('change',check)
document.querySelector('#again').addEventListener('click',()=>{
  fields.hidden = true
  city.value = ''
  edit.disabled = false
  edit.setAttribute('aria-expanded','false')
  edit.focus()
  check()
})
