<script setup lang="ts">
import {computed,ref,watch,nextTick,onUnmounted} from 'vue'
import {layout,route,type Vertex,type Point} from './riskLayout'
import {rx,type Trace,type AiReview} from '../api/rx'
import type {PrescriptionDTO,PrescriptionItemDTO} from '../../../types/shared'
import {showEvidencePath} from './evidenceDisplay'

const props=defineProps<{order:PrescriptionDTO;patient:string;diagnosis:string;dirty:boolean;lines:PrescriptionItemDTO[];refresh:number;aiReview?:AiReview}>()
const emit=defineEmits<{locate:[name:string];summary:[risk:Trace['risk']|undefined]}>()
const trace=ref<Trace>(), failure=ref(false), folded=ref(false)
const labels={PASS:'已核对',UNKNOWN:'待核对',BLOCK:'拦截',WARNING:'警告'}
watch(()=>[props.order.prescriptionId,props.order.version,props.dirty,props.refresh],async(_,__,onCleanup)=>{
  let valid=true
  onCleanup(()=>{valid=false})
  emit('summary',undefined)
  trace.value=undefined
  failure.value=false

  if(props.dirty)return
  try{
    const data=await rx.evidence(props.order.prescriptionId,props.order.version)
    if(valid)trace.value=data
  }catch{if(valid)failure.value=true}
},{immediate:true})

const risksOnly=ref(false),selected=ref('')
const positions=ref<Record<string,Point>>({})
const paths=computed<ReadonlyArray<Trace['paths'][number]>>(()=>{
  const rule=(trace.value?.paths??[]).filter(showEvidencePath)
  const reviewed=rule
  if(props.aiReview?.decision!=='WARNING' && props.aiReview?.decision!=='BLOCK')return reviewed
  const severity=props.aiReview.decision
  const ai=props.aiReview.findings.flatMap(f=>{
    const drugs=f.drugs.filter(name=>props.lines.some(x=>x.drugName===name))
    if(!drugs.length)return []
    return [{risk:severity,nodes:drugs.length>1?[drugs[0],'AI审核',drugs[1]]:[drugs[0],'AI审核',f.reason],
      reason:f.reason,source:'AI 复核'}]
  })
  return [...reviewed,...ai]
})
const warnings=computed(()=>paths.value.filter(p=>p.risk!=='PASS'))
const overallRisk=computed(()=>{
  if(props.aiReview?.decision==='PASS')return 'PASS' as const
  if(props.aiReview?.decision==='WARNING')return 'WARNING' as const
  if(props.aiReview?.decision==='BLOCK')return 'BLOCK' as const
  if(props.aiReview?.decision==='UNKNOWN')return 'UNKNOWN' as const
  if(warnings.value.some(p=>p.risk==='BLOCK'))return 'BLOCK' as const
  if(warnings.value.some(p=>p.risk==='UNKNOWN'))return 'UNKNOWN' as const
  if(warnings.value.some(p=>p.risk==='WARNING'))return 'WARNING' as const
  return undefined
})
watch(overallRisk,risk=>emit('summary',risk),{immediate:true})
const drugs=computed(()=>props.lines.map(i=>i.drugName))
const windowHeight=ref(window.innerHeight)
const customHeight=ref<number>()
const defaultHeight=computed(()=>windowHeight.value<=760?128:Math.min(190,Math.round(windowHeight.value*.19)))
const maximum=computed(()=>Math.max(160,windowHeight.value-364))
const panelHeight=computed(()=>Math.min(maximum.value,customHeight.value??defaultHeight.value))
function resizeWindow(){windowHeight.value=window.innerHeight}
window.addEventListener('resize',resizeWindow)
onUnmounted(()=>window.removeEventListener('resize',resizeWindow))
function resize(value:number){
  customHeight.value=Math.max(100,Math.min(maximum.value,Math.round(value)))
}
let grip:{id:number;y:number;height:number}|undefined
function startResize(e:PointerEvent){
  if(e.button!==0)return
  ;(e.currentTarget as HTMLElement).setPointerCapture(e.pointerId)
  grip={id:e.pointerId,y:e.clientY,height:panelHeight.value}
}
function resizePanel(e:PointerEvent){
  if(grip?.id===e.pointerId)resize(grip.height+grip.y-e.clientY)
}
// The viewBox and canvas grow together. Only node centres move apart.
const scale=computed(()=>defaultHeight.value/160)
const graph=computed(()=>{
  const visible=(risksOnly.value?warnings.value:paths.value).filter(p=>!(p.risk==='UNKNOWN'&&p.nodes[1]==='同方药品'))
  const data=layout(visible,props.patient,props.diagnosis,drugs.value)
  const height=Math.max(data.height,panelHeight.value/scale.value)
  for(const n of data.nodes)n.y=20+(n.y-20)*(height-40)/(data.height-40)
  return {...data,height}
})
watch(()=>graph.value.height,(height,old)=>{
  for(const point of Object.values(positions.value))point.y=18+(point.y-18)*(height-36)/(old-36)
})
const links=computed(()=>graph.value.edges.map((e,i)=>{
  const key='edge:'+i
  return {...e,key,...route(e,positions.value,positions.value[key])}
}))
const plot=ref<HTMLDivElement>()
function reset(){
  positions.value={}
  selected.value=''
  plot.value?.scrollTo(0,0)
}
watch(trace,()=>{risksOnly.value=false;reset()})
watch(risksOnly,reset)
function pick(name:string){
  if(!warnings.value.some(p=>p.nodes.includes(name)))risksOnly.value=false
  folded.value=false
  nextTick(()=>{
    selected.value=name
    reveal(name)
  })
}
function reveal(name:string){
  const v=graph.value.nodes.find(n=>n.drug&&n.text===name)
  if(v)plot.value?.querySelectorAll('g.vertex')[graph.value.nodes.indexOf(v)]?.scrollIntoView({block:'nearest',inline:'nearest'})
}
defineExpose({pick})
function choose(v:Vertex){
  if(!v.drug)return
  selected.value=selected.value===v.text?'':v.text
  emit('locate',v.text)
}
let drag:{id:number;start:Point;origin:Point;key:string;node?:Vertex;moved:boolean}|undefined
function down(event:PointerEvent,point:Point,key:string,node?:Vertex){
  if(event.button!==0||drag)return
  const target=event.currentTarget as SVGGElement
  target.setPointerCapture(event.pointerId)
  drag={id:event.pointerId,start:{x:event.clientX,y:event.clientY},origin:positions.value[key]??point,key,node,moved:false}
}
function move(event:PointerEvent){
  if(!drag||drag.id!==event.pointerId)return
  const dx=event.clientX-drag.start.x,dy=event.clientY-drag.start.y
  if(!drag.moved&&Math.hypot(dx,dy)<4)return
  drag.moved=true
  const matrix=(event.currentTarget as SVGGElement).getScreenCTM()
  if(!matrix)return
  const x=Math.max(76,Math.min(1184,drag.origin.x+dx/matrix.a))
  const y=Math.max(18,Math.min(graph.value.height-18,drag.origin.y+dy/matrix.d))
  positions.value[drag.key]={x,y}
}
function up(event:PointerEvent){
  if(drag?.id!==event.pointerId)return
  if(!drag.moved&&drag.node)choose(drag.node)
  drag=undefined
}
const colors={PASS:'#829bb8',BLOCK:'#db544a',UNKNOWN:'#cd8b23',WARNING:'#cd8b23'}
const findings=computed(()=>warnings.value.map(p=>({
  ...p,description:(p.source==='AI 复核'?p.nodes.filter(n=>props.lines.some(x=>x.drugName===n)).join('、'):
    p.nodes[1]==='同方药品'?[p.nodes[0],p.nodes[2]].join('、'):p.nodes[0])+' · '+p.reason
})))
</script>
<template>
<section class="card risk-graph">
  <div v-if="!folded&&graph.nodes.length" class="resize-bar" role="separator" tabindex="0"
       aria-label="调整用药关系图高度" aria-orientation="horizontal" :aria-valuenow="panelHeight" :aria-valuemin="100" :aria-valuemax="maximum"
       title="上下拖动调整高度，双击恢复默认高度"
       @pointerdown.prevent="startResize" @pointermove="resizePanel" @lostpointercapture="grip=undefined"
       @dblclick="customHeight=undefined" @keydown.up.prevent="resize(panelHeight+20)" @keydown.down.prevent="resize(panelHeight-20)"
       @keydown.home.prevent="customHeight=undefined"></div>
  <div class="graph-head">
    <h2>用药关系图</h2>
    <span v-if="trace" :class="overallRisk">{{warnings.length?warnings.length+' 项待核对':aiReview?.decision==='PASS'?'AI 检查通过':aiReview?.decision==='UNKNOWN'?'待核对':'关系展示'}}</span>
    <div class="controls">
      <template v-if="paths.length && !folded">
        <div class="switch">
          <button :aria-pressed="!risksOnly" @click="risksOnly=false">全部关系</button>
          <button :aria-pressed="risksOnly" @click="risksOnly=true">仅看待核对项</button>
        </div>
        <button @click="reset">复位</button>
      </template>
      <button @click="folded=!folded">{{folded?'展开':'收起'}}</button>
    </div>
  </div>
  <template v-if="!folded">
    <p v-if="dirty">处方已修改，保存并复查后更新关系图。</p>
    <p v-else-if="failure">暂时无法读取关系，请重新检查。</p>
    <p v-else-if="!paths.length">{{trace?'暂无关联记录':'正在读取审核依据…'}}</p>
    <div v-else-if="!graph.nodes.length" class="explain">
      <span v-for="(p,i) in findings" :key="i"><b :class="p.risk">{{labels[p.risk]}}</b>{{p.description}}</span>
      <span v-if="!findings.length">暂无待核对项</span>
    </div>
    <template v-else>
      <div ref="plot" class="plot" :style="{height:panelHeight+'px'}">
        <svg :viewBox="'0 0 1260 '+graph.height" :style="{height:graph.height*scale+'px',width:1260*scale+'px'}" aria-label="用药关系图" @click.self="selected=''">
          <defs>
            <marker v-for="(color,key) in colors" :key="key" :id="'arrow-'+key" markerWidth="8" markerHeight="8" refX="6" refY="4" orient="auto">
              <path d="M1 1L6 4L1 7" fill="none" :stroke="color"/>
            </marker>
          </defs>
          <g v-for="(e,i) in links" :key="i" :class="{dim:selected&&!e.related.has(selected)}">
            <path :d="e.d" fill="none" :stroke="colors[e.risk]" :stroke-width="selected&&e.related.has(selected)?2.4:1.5" :stroke-dasharray="e.ai?'6 4':undefined" :marker-end="e.pair?undefined:'url(#arrow-'+e.risk+')'"/>
            <g v-if="!e.pair||links.length<12||selected&&e.related.has(selected)" class="edge-label"
                @pointerdown="down($event,e,e.key)" @pointermove="move" @pointerup="up" @lostpointercapture="drag=undefined">
              <title>{{e.label}}</title>
              <rect :x="e.x-e.label.length*7-11" :y="e.y-11" :width="e.label.length*14+22" height="22" rx="11" fill="#f5f9fe" stroke="#d4e1ef"/>
              <text :x="e.x" :y="e.y" class="relation">{{e.label}}</text>
            </g>
          </g>
          <g v-for="n in graph.nodes" :key="n.id" class="vertex"
              :class="{patient:n.id.startsWith('patient:'),block:n.risk==='BLOCK',warn:n.risk==='WARNING'||n.risk==='UNKNOWN',dim:selected&&!n.related.has(selected),chosen:selected===n.text}"
              :transform="'translate('+(positions[n.id]??n).x+' '+(positions[n.id]??n).y+')'" :role="n.drug?'button':undefined"
              :tabindex="n.drug?0:undefined" @pointerdown="down($event,n,n.id,n)" @pointermove="move" @pointerup="up" @lostpointercapture="drag=undefined"
              @keydown.enter="choose(n)" @keydown.space.prevent="choose(n)">
            <title>{{n.text}}</title>
            <rect class="node" x="-74" y="-16" width="148" height="32" rx="9"/>
            <text>{{n.text.length>9?n.text.slice(0,8)+'…':n.text}}</text>
          </g>
        </svg>
      </div>
      <div v-if="findings.length" class="explain">
        <span v-for="(p,i) in findings" :key="i" :title="p.source"><b :class="p.risk">{{labels[p.risk]}}</b>{{p.description}}</span>
      </div>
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
.rx48 .controls .switch button[aria-pressed=true]{background:#eaf3ff;color:#0764cf;border-color:#86b9fa}
.switch button:first-child{border-radius:7px 0 0 7px}
.switch button:last-child{border-radius:0 7px 7px 0}
.risk-graph{position:relative}
.resize-bar{position:absolute;inset:-6px 0 auto;height:13px;cursor:ns-resize;touch-action:none;user-select:none;display:grid;place-items:center;z-index:1}
.resize-bar::after{content:'';width:56px;height:4px;border-radius:4px;background:#a7bed8}
.resize-bar:hover::after,.resize-bar:focus-visible::after,.resize-bar:active::after{background:#377deb}
.plot{overflow:auto}
svg{display:block;margin:auto;user-select:none}
.edge-label,.vertex{cursor:grab;touch-action:none}
.edge-label:active,.vertex:active{cursor:grabbing}
.dim{opacity:.22}
.vertex:hover rect,.vertex:focus-visible rect,.vertex.chosen rect{stroke:#1872e5;stroke-width:2}
@media(min-width:851px) and (max-height:760px){.rx48 .risk-graph{padding:6px 16px}}
.node{fill:#edf5ff;stroke:#c3d6ec;stroke-width:1.3}
.patient rect{fill:#dfeeff;stroke:#689ff4}
.warn rect{fill:#fff4d4;stroke:#edb649}
.block rect{fill:#ffebe9;stroke:#e36b61}
text{font:600 16px 'Microsoft YaHei',sans-serif;text-anchor:middle;dominant-baseline:central;fill:#164674}
.relation{font-weight:500;font-size:14px;fill:#42658a}
.block text{fill:#b1322a}
.explain{display:flex;gap:6px 24px;max-height:52px;overflow:auto;border-top:1px solid #edf1f7;padding-top:4px;font-size:13px;color:#385673}
.explain b{margin-right:7px}
.BLOCK{color:#b53630}.UNKNOWN,.WARNING{color:#975500}.PASS{color:#087858}
@media(max-width:850px){.rx48 .risk-graph{margin-top:12px}}
</style>
