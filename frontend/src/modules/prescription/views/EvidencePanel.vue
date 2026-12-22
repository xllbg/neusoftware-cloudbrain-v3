<script setup lang="ts">
import {computed,ref} from 'vue'
import type {PrescriptionDTO, PrescriptionItemDTO} from '../../../types/shared'
import {rx,type Revision} from '../api/rx'
import {showEvidencePath} from './evidenceDisplay'

const props=defineProps<{order:PrescriptionDTO;dirty:boolean}>()
const panel=ref<HTMLDialogElement>()
const revisions=ref<Revision[]>([])

const selected=ref(0)
const fetching=ref(false), error=ref('')
const labels={PASS:'已核对',UNKNOWN:'资料不足',BLOCK:'拦截',WARNING:'警告'}
const current=computed(()=>revisions.value[selected.value])
const older=computed(()=>revisions.value[selected.value+1])
const fields={dosage:'单次用量',frequency:'频次',route:'途径',duration:'疗程',quantity:'总量',unit:'单位',drugName:'药名'}
function changes(before:PrescriptionItemDTO[],after:PrescriptionItemDTO[]){
  const diff:string[]=[]
  for(const row of before){
    const next=after.find(i=>i.drugId===row.drugId)
    if(!next) diff.push('移除　'+row.drugName)
    else for(const key of Object.keys(fields) as (keyof typeof fields)[]){
      if(row[key]!==next[key])diff.push(row.drugName+' · '+fields[key]+'　'+row[key]+' → '+next[key])
    }
  }
  for(const row of after)if(!before.some(i=>i.drugId===row.drugId))diff.push('新增　'+row.drugName)
  return diff.length?diff:['药品明细未变更']
}
function risks(revision?:Revision){
  return revision?.evidence.paths.filter(p=>p.risk!=='PASS'&&showEvidencePath(p)).map(p=>
    labels[p.risk]+' · '+(p.nodes[1]==='同方药品'?[p.nodes[0],p.nodes[2]].join('、'):p.nodes[0])+' · '+p.reason
  )??[]
}
const previous=computed(()=>older.value&&current.value.prescription.version===older.value.prescription.version+1?older.value:undefined)
const resolved=computed(()=>risks(previous.value).filter(r=>!risks(current.value).includes(r)))
async function open(){
  selected.value=0
  revisions.value=[]
  error.value=''
  fetching.value=true
  panel.value?.showModal()
  const {prescriptionId,version}=props.order
  try{
    const list=await rx.history(prescriptionId)
    if(list.some(x=>x.prescription.prescriptionId!==prescriptionId || x.prescription.version>version))
      throw Error('stale')
    revisions.value=list.slice().sort((a,b)=>b.prescription.version-a.prescription.version)
  }catch{error.value='无法核对该版本，请刷新处方后重试'}
  finally{fetching.value=false}
}
</script>

<template>
  <button class="evidence-button" :disabled="dirty||fetching" :title="dirty?'保存修改后可查看对应版本':'对比药品与审核结果'" @click="open">修改记录</button>
  <dialog ref="panel" aria-label="修改记录">
    <div class="heading">
      <strong>处方 {{order.prescriptionId}} · 修改记录</strong>
      <button @click="panel?.close()">关闭</button>
    </div>
    <p v-if="fetching">正在读取修改记录…</p>
    <p v-else-if="error" role="alert">{{error}}</p>
    <p v-else-if="!current">暂无修改记录</p>
    <template v-else>
      <div class="actions" v-if="revisions.length>1">
        <button v-for="(r,i) in revisions" :key="r.prescription.version" :class="{selected:selected===i}" @click="selected=i">第 {{r.prescription.version}} 版 · {{r.action}}</button>
      </div>
      <div class="delta" v-if="previous">
        <b>第 {{previous.prescription.version}} 版 → 第 {{current.prescription.version}} 版</b>
        <div v-for="(line,i) in changes(previous.prescription.items,current.prescription.items)" :key="i">{{line}}</div>
      </div>
      <h3 v-else>第 {{current.prescription.version}} 版 · {{current.action}}</h3>
      <h3 v-if="resolved.length||risks(current).length">规则提示</h3>
      <div class="removed" v-for="(line,i) in resolved" :key="'old'+i">本版不再触发　{{line}}</div>
      <div class="finding" v-for="(line,i) in risks(current)" :key="i">{{line}}</div>
      <details :open="!previous">
        <summary>本版处方 · {{current.prescription.items.length}} 种药品</summary>
        <div class="snapshot" v-for="row in current.prescription.items" :key="row.drugId">{{row.drugName}}　{{row.route}} · {{row.dosage}} · {{row.frequency}} · {{row.duration}}　{{row.quantity}} {{row.unit}}</div>
      </details>
    </template>
  </dialog>
</template>

<style scoped>
.rx48 .evidence-button{font-size:13px;margin-left:auto;padding:4px 10px}
dialog{border:1px solid #dbe5f1;color:#172b47;border-radius:14px;padding:20px;width:min(710px,94vw);max-height:85dvh;overflow:auto;font-size:14px;font-weight:400}
dialog::backdrop{background:#142c5055}
.heading{display:flex;gap:10px;align-items:center;flex-wrap:wrap}
.heading{justify-content:space-between;font-size:16px}
.delta,.snapshot{margin-top:10px;padding:11px 14px;border-radius:8px;background:#f3f7fc;overflow-wrap:anywhere}
.removed,.finding,.delta,.snapshot{line-height:1.9}
.removed{color:#167451}
.finding{color:#955018}
h3,details{margin:16px 0 6px;font-size:14px}
summary{cursor:pointer;color:#225da2}
.delta{background:#eaf4ff;color:#1253a9}
</style>
