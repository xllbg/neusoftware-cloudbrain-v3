import type {Trace} from '../api/rx'

type Evidence=Trace['paths'][number]
type Risk=Trace['risk']
export type Point={x:number;y:number}
export type Vertex=Point & {id:string;text:string;drug:boolean;risk:Risk;related:Set<string>}
type Link={a:Vertex;b:Vertex;label:string;risk:Risk;related:Set<string>;pair:boolean;lane:number;ai:boolean}
const rank={PASS:0,UNKNOWN:1,WARNING:2,BLOCK:3}
export function layout(paths:Evidence[], patient:string, diagnosis:string, drugs:string[]){
  const nodes=new Map<string,Vertex>(), edges=new Map<string,Link>()
  const columns=[0,0,0,0]
  const warnings=new Set(paths.filter(p=>p.risk!=='PASS').flatMap(p=>p.nodes))
  const names=[...new Set(paths.flatMap(p=>p.nodes).filter(n=>drugs.includes(n)))]
  const allergies=[...new Set(paths.filter(p=>p.nodes.length===4&&p.nodes[3]==='过敏史').map(p=>p.nodes[2]))].filter(n=>!names.includes(n))
  const rows=[...allergies,...names]
  const row=(i:number)=>22+i*58
  let lane=0
  // Keep ingredients in the same vertical order as their prescription drugs.
  const order=(p:Evidence)=>p.reason==='成分关系'?rows.indexOf(p.nodes[0]):-1
  for(const p of [...paths].sort((a,b)=>order(a)-order(b))){
    const [a,b,c]=p.nodes
    const related=p.nodes.filter(n=>drugs.includes(n))
    function node(type:string,text:string,col:number,risk:Risk='PASS',slot?:number){
      const id=type+':'+text
      let v=nodes.get(id)
      if(!v){
        const index=type==='drug'&&slot!==undefined&&slot>=0?slot:Math.max(columns[col],slot??0)
        columns[col]=Math.max(columns[col],index+1)
        v={id,text,x:[95,425,815,1160][col],y:row(index),drug:type==='drug'&&drugs.includes(text),risk,related:new Set()}
        nodes.set(id,v)
      }
      if(rank[risk]>rank[v.risk])v.risk=risk
      for(const name of related)v.related.add(name)
      return v
    }
    function link(from:Vertex,to:Vertex,label:string,risk:Risk='PASS',pair=false,ai=false){
      const key=JSON.stringify([from.id,to.id,label])
      let e=edges.get(key)
      if(!e){
        e={a:from,b:to,label,risk,pair,related:new Set(),lane:pair?lane++:0,ai}
        edges.set(key,e)
      }
      if(rank[risk]>rank[e.risk])e.risk=risk
      for(const name of related)e.related.add(name)
    }
    const root=node('patient',patient,0)
    function drug(name:string){
      const d=node('drug',name,2,drugs.includes(name)&&warnings.has(name)?'WARNING':'PASS',rows.indexOf(name))
      if(drugs.includes(name)){
        const dx=node('dx',diagnosis,1)
        link(root,dx,'诊断')
        link(dx,d,'本次开具',b===name?p.risk:'PASS')
      }
      return d
    }
    if(p.nodes.length>=3&&p.nodes.at(-1)==='过敏史'){
      const d=drug(a), ingredient=node('ingredient',b,3,p.risk)
      link(d,ingredient,'含有',p.risk)
      if(p.nodes.length===4){
        const prior=drug(c)
        link(root,prior,'过敏记录')
        link(prior,ingredient,'含有',p.risk)
      }else link(root,ingredient,'过敏记录',p.risk)
    }else if(p.nodes.length===3&&(b==='同方药品'||b==='当前用药')){
      const d=drug(a)
      if(a===c)link(d,node('duplicate','重复用药',3,p.risk),'核对',p.risk)
      else if(b==='当前用药')link(d,node('existing',c,3,p.risk),b,p.risk)
      else link(d,drug(c),'同方',p.risk,true)
    }else if(p.nodes.length===3&&b==='AI审核'){
      const d=drug(a),other=drugs.includes(c)?drug(c):node('ai',c,3,p.risk)
      link(d,other,'AI审核',p.risk,drugs.includes(c),true)
    }else if(p.reason==='成分关系'){
      const d=drug(a)
      link(d,node('ingredient',b,3),'含有')
    }else if(p.nodes.length===2&&drugs.includes(b))drug(b)
    else link(root,node('other',p.reason,3,p.risk),'核对',p.risk)
  }
  const height=Math.max(160,row(Math.max(...columns)-1)+22)
  for(const v of nodes.values()){
    if(v.id.startsWith('patient:'))v.y=allergies.length?row(0)+26:height/2
    if(v.id.startsWith('dx:'))v.y=(row(allergies.length)+row(rows.length-1))/2
  }
  return {nodes:[...nodes.values()],edges:[...edges.values()],height}
}

export function route(e:Link,positions:Record<string,Point>,bend?:Point){
  const a=positions[e.a.id]??e.a,b=positions[e.b.id]??e.b
  if(bend){
    // Intersect the ray towards the dragged label with each node's outline.
    const anchor=(v:Point)=>{
      const dx=bend.x-v.x,dy=bend.y-v.y
      const k=1/Math.max(Math.abs(dx)/74,Math.abs(dy)/16,1)
      return (v.x+k*dx)+' '+(v.y+k*dy)
    }
    return {d:`M${anchor(a)} L${bend.x} ${bend.y} L${anchor(b)}`,x:bend.x,y:bend.y}
  }
  const y=(a.y+b.y)/2
  if(Math.abs(a.x-b.x)<145&&(!e.pair||Math.abs(a.y-b.y)<=70)){
    const side=Math.sign(b.y-a.y)
    return {d:`M${a.x} ${a.y+16*side} L${b.x} ${b.y-16*side}`,x:(a.x+b.x)/2+(e.pair?34:0),y}
  }
  if(e.pair&&Math.abs(a.x-b.x)<150){
    const x=Math.max(a.x,b.x)+112+e.lane%5*30
    return {d:`M${a.x+74} ${a.y+9} Q${x} ${a.y+9} ${x} ${y} Q${x} ${b.y-9} ${b.x+74} ${b.y-9}`,x,y}
  }
  const side=Math.sign(b.x-a.x)||1
  const start=a.x+side*74,end=b.x-side*78,x=(start+end)/2
  const t=e.label==='本次开具' ? .72 : e.label==='当前用药'||(e.label==='含有'&&Math.abs(a.y-b.y)>70) ? .72 : .5
  const f=t*t*(3-2*t)
  return {d:`M${start} ${a.y} C${x} ${a.y} ${x} ${b.y} ${end} ${b.y}`,
    x:start+(end-start)*(1.5*t*(1-t)+t*t*t),y:a.y+(b.y-a.y)*f}
}
