// Integer microdollars. Never infer a price from a model name.
// Daily ledger shared by all text providers, with rates scoped to the active model.
const Spending=(()=>{
 const day=()=>new Date().toISOString().slice(0,10)
 const dollars=n=>'$'+(n/1e6).toFixed(6)
 function amount(text){
  if(!/^\d{1,5}(?:\.\d{1,6})?$/.test(String(text)))throw Error('Enter a USD amount with up to six decimals.')
  return Math.round(Number(text)*1e6)
 }
 function ledger(saved,today=day()){
  if(!saved)return {date:today,spent:0,reserved:0}
  if(!/^\d{4}-\d\d-\d\d$/.test(saved.date)||saved.date>today||
     ![saved.spent,saved.reserved].every(n=>Number.isSafeInteger(n)&&n>=0))
   throw Error('Check the Windows clock and spending record before sending requests.')
  return saved.date===today?{...saved}:{date:today,spent:0,reserved:0}
 }
 function charge(prices,input,output){
  if(![prices.input,prices.output,input,output].every(n=>Number.isSafeInteger(n)&&n>=0))throw Error('Invalid price or usage.')
  const cost=(BigInt(prices.input)*BigInt(input)+BigInt(prices.output)*BigInt(output)+999999n)/1000000n
  if(cost>BigInt(Number.MAX_SAFE_INTEGER))throw Error('Usage exceeds the meter range.')
  return Number(cost)
 }
 function settings(id,model,limit,input,output){
  return {id,model,limit:amount(limit),input:amount(input),output:amount(output)}
 }
 function reserve(config,provider,prev,body,today=day()){
  const row=ledger(prev,today)
  if(!config||config.id!==provider.id||config.model!==provider.model||!config.input||!config.output)
   throw Error('Set input and output prices for this model in Settings. Local commands are free.')
  // Treat every encoded byte as one token and allow extra prompt framing.
  const amount=charge(config,new TextEncoder().encode(JSON.stringify(body)).length+512,800)
  if(!Number.isSafeInteger(config.limit)||row.spent+row.reserved+amount>config.limit)
   throw Error('Daily text budget reached. No request sent.')
  row.reserved+=amount
  return {row,amount,config}
 }
 function settle(ticket,raw){
  let usage=null,done=false
  for(const line of raw.split('\n')){
   if(!line.startsWith('data:'))continue
   const payload=line.slice(5).trim()
   if(payload==='[DONE]'){done=true;break}
   try{usage=JSON.parse(payload).usage||usage}catch{return ticket.row}
  }
  if(!done||!usage||!Number.isSafeInteger(usage.prompt_tokens)||usage.prompt_tokens<=0||
     !Number.isSafeInteger(usage.completion_tokens)||usage.completion_tokens<0)return ticket.row
  const spent=charge(ticket.config,usage.prompt_tokens,usage.completion_tokens)
  return {...ticket.row,reserved:ticket.row.reserved-ticket.amount,spent:ticket.row.spent+spent}
 }
 return {amount,ledger,charge,settings,reserve,settle,dollars}
})()
if(typeof module!=='undefined')module.exports=Spending
