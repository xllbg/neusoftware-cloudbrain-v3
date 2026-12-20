<script setup lang="ts">
import {ref} from 'vue'
import type {MedicalRecordSummaryDTO} from '../../../types/shared'
import {rx} from '../api/rx'

const props=defineProps<{patient:string;encounter:string}>()
const emit=defineEmits<{cite:[text:string]}>()
const rows=ref<MedicalRecordSummaryDTO[]>([])
const page=ref(0),more=ref(false),pending=ref(false),error=ref(''),excerpt=ref('')
function valid(r:MedicalRecordSummaryDTO){
  return r.patientId===props.patient && r.status==='ARCHIVED' && r.encounterId!==props.encounter
}
async function next(){
  if(pending.value)return
  pending.value=true
  error.value=''
  try{
    const res=await rx.archived(props.patient,page.value+1)
    rows.value.push(...res.records.filter(valid))
    page.value++
    more.value=res.records.length>0 && page.value*10<res.total
  }catch{error.value='无法读取历史病历，请稍后重试'}
  finally{pending.value=false}
}
async function view(row:MedicalRecordSummaryDTO){
  pending.value=true
  error.value=excerpt.value=''
  try{
    const r=await rx.record(row.recordId)
    if(!valid(r.summary)||r.summary.recordId!==row.recordId||r.summary.encounterId!==row.encounterId||
       r.summary.version!==row.version||r.clinicalInfo.encounterId!==row.encounterId||
       [...r.diagnoses,...r.prescriptions].some(x=>x.encounterId!==row.encounterId||x.status!=='CONFIRMED'))
      throw Error()
    const dx=r.diagnoses.map(x=>x.diagnosisName).join('、')
    const drugs=r.prescriptions.flatMap(x=>x.items.map(i=>i.drugName)).join('、')
    if(!dx&&!drugs){error.value='本次记录没有可引用的诊断或处方';return}
    excerpt.value=[row.archivedAt?.slice(0,10),dx&&'既往诊断：'+dx,drugs&&'历史处方：'+drugs].filter(Boolean).join('，')
  }catch{error.value='病历详情无法核实，已停止引用'}
  finally{pending.value=false}
}
</script>
<template>
  <details @toggle="!page&&($event.target as HTMLDetailsElement).open&&next()">
    <summary>历史病历</summary>
    <button v-for="row in rows" :key="row.recordId" type="button" :disabled="pending" @click="view(row)">
      {{row.archivedAt?.slice(0,10)}} · 病历 {{row.recordId}}
    </button>
    <button v-if="more||(!page&&error)" type="button" :disabled="pending" @click="next">{{error?'重试':'加载更多'}}</button>
    <p v-if="pending">读取中…</p>
    <p v-else-if="error" role="alert">{{error}}</p>
    <p v-else-if="page&&!rows.length&&!more">暂无已归档病历</p>
    <p v-if="excerpt">{{excerpt}} <button type="button" @click="emit('cite',excerpt)">引用到相关诊疗史</button></p>
  </details>
</template>
<style scoped>
summary{cursor:pointer;color:#1762bf;font-size:14px}
details{margin-bottom:10px}
button{margin:6px 6px 0 0}
</style>
