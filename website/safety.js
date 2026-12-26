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
