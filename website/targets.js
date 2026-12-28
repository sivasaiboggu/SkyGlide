'use strict'
const arena=document.querySelector('#arena')
const target=document.querySelector('#target')
const begin=document.querySelector('#begin')
const count=document.querySelector('#count')
const result=document.querySelector('#result')
const samples=document.querySelector('#samples')
// Fixed, balanced order across a six-by-five grid. CSS pixels, independent of DPI.
const order=[14,1,27,11,24,4,19,9,29,6,16,0,22,8,25,5,13,23,2,18,10,26,3,20,12,28,7,21,17,15]
let times=[],misses=0,running=false,started=null,frame=0,width,height
function missText(n){return n===1?'1 miss':n+' misses'}
function finish(reason){
 running=false
 cancelAnimationFrame(frame)
 started=null
 target.hidden=true
 begin.textContent='Start run'
 if(reason){
  count.textContent='Stopped'
  result.textContent=reason+' · Run discarded'
  return
 }
 const sorted=[...times].sort((a,b)=>a-b)
 const median=(sorted[14]+sorted[15])/2
 const p95=sorted[Math.ceil(.95*sorted.length)-1]
 count.textContent='30 of 30'
 result.textContent='Median '+Math.round(median)+' ms · p95 '+Math.round(p95)+' ms · '+missText(misses)
 samples.hidden=false
 samples.querySelector('p').textContent=width+' × '+height+' CSS px · Time in ms · '+times.map(Math.round).join(', ')
}
function stable(){
 if(document.hidden||width!==arena.clientWidth||height!==arena.clientHeight){
  finish('View changed')
  return false
 }
 return true
}
function next(){
 started=null
 target.hidden=true
 count.textContent=times.length+' of 30'
 result.textContent=missText(misses)
 frame=requestAnimationFrame(()=>{
  if(!running||!stable())return
  const cell=order[times.length]
  target.style.left=(8+cell%6*(width-84)/5)+'px'
  target.style.top=(8+Math.floor(cell/6)*(height-84)/4)+'px'
  target.hidden=false
  started=performance.now()
 })
}
begin.addEventListener('click',()=>{
 if(running)return finish('Stopped by user')
 times=[]
 misses=0
 width=arena.clientWidth
 height=arena.clientHeight
 samples.hidden=true
 samples.open=false
 samples.querySelector('p').textContent=''
 running=true
 begin.textContent='Stop run'
 next()
})
arena.addEventListener('click',event=>{
 const now=performance.now()
 if(!running||started===null||!stable())return
 if(event.target!==target){
  result.textContent=missText(++misses)
  return
 }
 times.push(now-started)
 if(times.length===order.length)finish()
 else next()
})
document.addEventListener('visibilitychange',()=>{if(running&&document.hidden)finish('Tab hidden')})
document.addEventListener('keydown',event=>{if(running&&event.key==='Escape')finish('Stopped by user')})
new ResizeObserver(()=>{if(running)stable()}).observe(arena)
