const quantityPattern=/^\d{1,9}(\.\d{1,3})?$/

export function normalizeQuantity(value:string):string {
  let text=value.trim().replace(/[０-９]/g,c=>String(c.charCodeAt(0)-0xff10)).replace(/．/g,'.')
  if(text.startsWith('.'))text='0'+text
  if(!/^\d{1,9}(\.\d{0,3})?$/.test(text))return text
  const [integer,fraction='']=text.split('.')
  const whole=integer.replace(/^0+(?=\d)/,'')
  const decimal=fraction.replace(/0+$/,'')
  return decimal?whole+'.'+decimal:whole
}

function thousandths(value:string):bigint {
  const [whole,fraction='']=value.split('.')
  return BigInt(whole)*1000n+BigInt((fraction+'000').slice(0,3))
}

function formatThousandths(value:bigint):string {
  const fraction=(value%1000n).toString().padStart(3,'0').replace(/0+$/,'')
  return (value/1000n).toString()+(fraction?'.'+fraction:'')
}

export function validQuantity(value:string):boolean {
  return quantityPattern.test(value)&&thousandths(value)>0n
}

export function calculateQuantity(dose:string,frequency:string,days:string):string|null {
  if(!validQuantity(dose)||!/^\d{1,9}$/.test(frequency)||!/^\d{1,9}$/.test(days))return null
  const total=thousandths(dose)*BigInt(frequency)*BigInt(days)
  const result=formatThousandths(total)
  return validQuantity(result)?result:null
}

export function sumQuantities(values:string[]):string|null {
  let total=0n
  for(const value of values){
    if(!validQuantity(value))return null
    total+=thousandths(value)
  }
  return formatThousandths(total)
}
