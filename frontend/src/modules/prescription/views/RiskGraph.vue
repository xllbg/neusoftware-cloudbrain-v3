<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {rx,type Trace} from '../api/rx'
import type {PrescriptionDTO,PrescriptionItemDTO} from '../../../types/shared'

const props=defineProps<{order:PrescriptionDTO;patient:string;diagnosis:string;dirty:boolean;lines:PrescriptionItemDTO[];refresh:number}>()
const emit=defineEmits<{locate:[name:string];summary:[risk:Trace['risk']|undefined]}>()
const trace=ref<Trace>(), index=ref(0), failure=ref(false), folded=ref(false)
const labels={PASS:'已核对',UNKNOWN:'资料不足',BLOCK:'拦截',WARNING:'警告'}
watch(()=>[props.order.prescriptionId,props.order.version,props.dirty,props.refresh],async(_,__,onCleanup)=>{
  let valid=true
  onCleanup(()=>{valid=false})
  emit('summary',undefined)
  trace.value=undefined
  failure.value=false
  index.value=0
  if(props.dirty)return
  try{
    const data=await rx.evidence(props.order.prescriptionId,props.order.version)
    if(valid){trace.value=data;emit('summary',data.risk)}
  }catch{if(valid)failure.value=true}
},{immediate:true})

const paths=computed(()=>trace.value?.paths??[])
const path=computed(()=>paths.value[index.value])
const warnings=computed(()=>paths.value.filter(p=>p.risk!=='PASS'))
const drugs=computed(()=>props.lines.map(i=>i.drugName))
function pick(name:string){
  const found=paths.value.findIndex(p=>p.nodes.includes(name))
  if(found>=0){index.value=found;folded.value=false}
}
defineExpose({pick})
function step(delta:number){
  index.value=(index.value+delta+paths.value.length)%paths.value.length
}
const source=computed(()=>[...new Set(path.value?.source.split(' / '))].join(' / ').replace('rx_interaction #','组合规则 #'))
type Node={x:number;y:number;text:string;style:string}
type Edge={d:string;text:string;x:number;y:number;risk:boolean}
const graph=computed(()=>{
  const nodes:Node[]=[],edges:Edge[]=[]
  const add=(x:number,y:number,text:string,style='')=>{
    const n={x,y,text,style}
    nodes.push(n)
    return n
  }
  function connect(a:Node,b:Node,text:string,risk=false){
    const start=a.x+82,end=b.x-86
    const mid=(start+end)/2
    const d=a.y===b.y ? `M${start} ${a.y}H${end}` :
      `M${start} ${a.y} C${mid} ${a.y} ${mid} ${b.y} ${end} ${b.y}`
    edges.push({d,text,x:mid,y:(a.y+b.y)/2,risk})
  }
  const p=path.value
  if(!p)return {nodes,edges}
  const [a,b,c]=p.nodes
  const patient=add(96,p.nodes.length===3&&c==='过敏史'?32:72,props.patient,'patient')
  const blocked=p.risk==='BLOCK'
  const tone=blocked?'block':p.risk==='PASS'?'':'warn'
  if(p.nodes.at(-1)==='过敏史' && p.nodes.length>=3){
    const diagnosis=add(420,111,props.diagnosis)
    const candidate=add(744,111,a,'warn')
    const ingredient=add(1068,p.nodes.length===3?32:72,b,tone)
    connect(patient,diagnosis,'诊断')
    connect(diagnosis,candidate,'本次开具')
    connect(candidate,ingredient,'含有',blocked)
    if(p.nodes.length===4){
      const history=add(744,32,c)
      connect(patient,history,'过敏记录')
      connect(history,ingredient,'含有',blocked)
    }else connect(patient,ingredient,'过敏记录',true)
  }else if(p.nodes.length===3 && ['同方药品','当前用药'].includes(b)){
    const candidate=add(420,72,a,'patient')
    const other=add(744,72,c)
    const state=add(1068,72,labels[p.risk],tone)
    connect(patient,candidate,'本次开具')
    connect(candidate,other,b)
    connect(other,state,'组合核对',blocked)
  }else{
    const drug=p.nodes.find(n=>drugs.value.includes(n))
    if(drug){
      const dx=add(420,72,props.diagnosis)
      const item=add(744,72,drug,tone)
      connect(patient,dx,'诊断')
      connect(dx,item,'本次开具')
      connect(item,add(1068,72,p.reason==='成分关系'?b:labels[p.risk],tone),p.reason==='成分关系'?'含有':'核对结果',blocked)
    }else{
      let prev=patient
      p.nodes.forEach((n,i)=>{const next=add(420+i*324,72,n);connect(prev,next,i?'记录':'核对');prev=next})
      connect(prev,add(1068,72,labels[p.risk],tone),'结果',blocked)
    }
  }
  return {nodes,edges}
})
</script>

<template>
<section class="card risk-graph">
  <div class="graph-head">
    <h2>用药关系图</h2>
    <span v-if="trace" :class="trace.risk">{{warnings.length?warnings.length+' 项待核对':'已核对'}}</span>
    <div class="controls">
      <template v-if="paths.length>1 && !folded">
        <select aria-label="选择关系" :value="index" @change="index=Number(($event.target as HTMLSelectElement).value)">
          <option v-for="(p,i) in paths" :key="i" :value="i">{{i+1}} / {{paths.length}}　{{p.nodes.at(-1)==='过敏史'?'过敏关联':p.nodes[1]==='同方药品'?'同方组合':p.reason}} · {{p.nodes[0]}}</option>
        </select>
        <button aria-label="上一条关系" @click="step(-1)">‹</button>
        <button aria-label="下一条关系" @click="step(1)">›</button>
      </template>
      <button @click="folded=!folded">{{folded?'展开':'收起'}}</button>
    </div>
  </div>
  <template v-if="!folded">
    <p v-if="dirty">处方已修改，保存并复查后更新关系图。</p>
    <p v-else-if="failure">暂时无法读取关系，请重新检查。</p>
    <p v-else-if="!path">{{trace?'暂无关联记录':'正在读取审核依据…'}}</p>
    <template v-else>
      <div class="plot">
        <svg viewBox="0 0 1164 144" :aria-label="path.nodes.join('，')">
          <defs>
            <marker v-for="m in ['normal','alert']" :id="'arrow-'+m" :key="m" markerWidth="8" markerHeight="8" refX="6" refY="4" orient="auto">
              <path d="M1 1L6 4L1 7" fill="none" :stroke="m==='alert'?'#d95b51':'#8198b3'"/>
            </marker>
          </defs>
          <g v-for="(e,i) in graph.edges" :key="i">
            <path :d="e.d" fill="none" :stroke="e.risk?'#d95b51':'#8198b3'" stroke-width="1.5" :marker-end="e.risk?'url(#arrow-alert)':'url(#arrow-normal)'"/>
            <rect :x="e.x-41" :y="e.y-13" width="82" height="26" rx="13" fill="#f5f9fe" stroke="#d4e1ef"/>
            <text :x="e.x" :y="e.y" class="relation">{{e.text}}</text>
          </g>
          <g v-for="(n,i) in graph.nodes" :key="i" :class="[n.style,{clickable:drugs.includes(n.text)}]"
              :transform="'translate('+n.x+' '+n.y+')'" :role="drugs.includes(n.text)?'button':undefined"
              :tabindex="drugs.includes(n.text)?0:undefined" @click="drugs.includes(n.text)&&emit('locate',n.text)"
              @keydown.enter="drugs.includes(n.text)&&emit('locate',n.text)">
            <title>{{n.text}}</title>
            <rect class="node" x="-82" y="-23" width="164" height="46" rx="11"/>
            <text y="1">{{n.text.length>10?n.text.slice(0,9)+'…':n.text}}</text>
          </g>
        </svg>
      </div>
      <div class="explain"><b :class="path.risk">{{labels[path.risk]}}</b>{{path.reason}}<small>{{source}}</small></div>
    </template>
  </template>
</section>
</template>

<style scoped>
.rx48 .risk-graph{padding:10px 18px;overflow:visible;min-width:0}
.graph-head,.controls,.explain{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
.rx48 .graph-head h2{border:none;margin:0;padding:0;font-size:16px}
.controls{margin-left:auto;gap:6px}
.rx48 .controls button,.controls select{font:inherit;font-size:13px;background:white;border:1px solid #d5e1ee;border-radius:7px;height:29px;color:#275886;padding:0 10px}
.controls select{max-width:min(270px,52vw)}
.rx48 .controls button[aria-label]{font-size:20px;line-height:1}
.plot{overflow-x:auto}
@media(min-width:851px) and (max-height:760px){.rx48 .risk-graph{padding:6px 16px}.explain{padding-top:3px}}
svg{display:block;width:100%;min-width:780px;height:clamp(128px,17vh,176px)}
.node{fill:#edf5ff;stroke:#c3d6ec;stroke-width:1.3}
.patient rect{fill:#dfeeff;stroke:#689ff4}
.warn rect{fill:#fff4d4;stroke:#edb649}
.block rect{fill:#ffebe9;stroke:#e36b61}
text{font:600 16px 'Microsoft YaHei',sans-serif;text-anchor:middle;dominant-baseline:central;fill:#164674}
.relation{font-weight:500;font-size:14px;fill:#42658a}
.block text{fill:#b1322a}
.clickable{cursor:pointer}
.clickable:hover rect,.clickable:focus rect{stroke:#1872e5;stroke-width:2}
.explain{border-top:1px solid #edf1f7;padding-top:7px;font-size:13px;color:#385673}
.explain small{margin-left:auto;font-size:12px}
.BLOCK{color:#b53630}.UNKNOWN,.WARNING{color:#975500}.PASS{color:#087858}
@media(max-width:850px){.rx48 .risk-graph{margin-top:12px}}
</style>
