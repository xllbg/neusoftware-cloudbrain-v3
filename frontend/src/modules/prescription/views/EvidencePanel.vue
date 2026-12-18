<script setup lang="ts">
import {computed,ref} from 'vue'
import type {PrescriptionDTO, PrescriptionItemDTO} from '../../../types/shared'
import {rx,type Revision,type Trace} from '../api/rx'

const props=defineProps<{order:PrescriptionDTO;dirty:boolean}>()
const panel=ref<HTMLDialogElement>()
const revisions=ref<Revision[]>([])
const live=ref<Trace>()
const selected=ref(-1)
const fetching=ref(false), error=ref('')
const labels={PASS:'已核对',UNKNOWN:'资料不足',BLOCK:'拦截',WARNING:'警告'}
const trace=computed(()=>selected.value<0?live.value:revisions.value[selected.value]?.evidence)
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
async function open(){
  selected.value=-1
  live.value=undefined
  revisions.value=[]
  error.value=''
  fetching.value=true
  panel.value?.showModal()
  const {prescriptionId,version}=props.order
  try{
    const [graph,list]=await Promise.all([rx.evidence(prescriptionId,version),rx.history(prescriptionId)])
    if(list.some(x=>x.prescription.prescriptionId!==prescriptionId || x.prescription.version>version))
      throw Error('stale')
    live.value=graph
    revisions.value=list
  }catch{error.value='无法核对该版本，请刷新处方后重试'}
  finally{fetching.value=false}
}
</script>

<template>
  <button class="evidence-button" :disabled="dirty||fetching" :title="dirty?'保存修改后可查看对应版本':'查看风险路径和版本记录'" @click="open">审核依据与版本</button>
  <dialog ref="panel" aria-label="审核依据与版本">
    <div class="heading">
      <strong>处方 {{order.prescriptionId}} · 审核依据与版本</strong>
      <button @click="panel?.close()">关闭</button>
    </div>
    <p v-if="fetching">正在核对…</p>
    <p v-else-if="error" role="alert">{{error}}</p>
    <template v-else-if="trace">
      <div class="actions">
        <button :class="{selected:selected===-1}" @click="selected=-1">当前复查</button>
        <button v-for="(r,i) in revisions" :key="r.prescription.version" :class="{selected:selected===i}" @click="selected=i">V{{r.prescription.version}} · {{r.action}}</button>
      </div>
      <div class="delta" v-if="current&&older&&current.prescription.version===older.prescription.version+1">
        <b>V{{older.prescription.version}} → V{{current.prescription.version}}</b>
        <div v-for="(line,i) in changes(older.prescription.items,current.prescription.items)" :key="i">{{line}}</div>
      </div>
      <p v-if="!revisions.length">此处方暂无历史快照</p>
      <div v-if="current" class="snapshot">
        <div v-for="row in current.prescription.items" :key="row.drugId">{{row.drugName}}　{{row.route}} · {{row.dosage}} · {{row.frequency}} · {{row.duration}}　{{row.quantity}} {{row.unit}}</div>
      </div>
      <h3>{{current?'保存时的依据':'按当前资料重新核对'}} · {{labels[trace.risk]}}</h3>
      <div v-for="(path,i) in trace.paths" :key="i" class="path" :class="path.risk">
        <div class="chain">
          <template v-for="(node,j) in path.nodes" :key="j">
            <span v-if="j" aria-hidden="true">→</span><b>{{node}}</b>
          </template>
        </div>
        <div>{{labels[path.risk]}} · {{path.reason}}</div>
        <small>{{path.source.replace(/^rx_interaction /,'组合规则 ').split(' / ').filter((s,i,a)=>a.indexOf(s)===i).join(' / ')}}</small>
      </div>
    </template>
  </dialog>
</template>

<style scoped>
.rx48 .evidence-button{font-size:13px;margin-left:auto;padding:4px 10px}
dialog{border:1px solid #dbe5f1;color:#172b47;border-radius:14px;padding:20px;width:min(710px,94vw);max-height:85dvh;overflow:auto;font-size:14px;font-weight:400}
dialog::backdrop{background:#142c5055}
.heading,.chain{display:flex;gap:10px;align-items:center;flex-wrap:wrap}
.heading{justify-content:space-between;font-size:16px}
.path,.delta,.snapshot{margin-top:10px;padding:11px 14px;border-radius:8px;background:#f3f7fc;overflow-wrap:anywhere}
.path.BLOCK{background:#fff0ed;color:#963e2d}
.path.UNKNOWN,.path.WARNING{background:#fff7e8;color:#96520c}
.chain{margin-bottom:6px}
.chain b{background:white;border:1px solid #d4dfee;padding:4px 9px;border-radius:6px}
.rx48 dialog small{margin:0}
.delta{background:#eaf4ff;color:#1253a9}
</style>
