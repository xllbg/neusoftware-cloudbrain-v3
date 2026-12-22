import { http } from '../../../api/http'
import type { ApiResponse, PageResult, DiagnosisDTO, PrescriptionDTO, PrescriptionItemDTO,
  DrugDTO, ClinicalInfoDTO, EncounterDTO, PatientDTO, HealthProfileDTO, components } from '../../../types/shared'

type Model = components['schemas']
export type Check = Model['SafetyResult']
export type AiReview = {decision:'PASS'|'WARNING'|'BLOCK'|'UNKNOWN';findings:{drugs:string[];reason:string}[]}
export type Match = Model['DrugMatch']
export type Suggestion = Model['DiagnosisSuggestion']

async function call<T>(url:string, method='GET', data?:unknown, key?:string):Promise<T> {
  const response=await http.request<ApiResponse<T>>({
    url, method, data, headers:key?{'Idempotency-Key':key}:undefined,
  })
  if(response.data.code!==0 || response.data.data==null) throw Error(response.data.message || '未能读取结果')
  return response.data.data
}
const base='/prescriptions'
async function list<T>(url:string, encounterId:string){
  const records:T[]=[]
  for(let page=1;;page++){
    const data=await call<PageResult<T>>(url+'?encounterId='+encounterId+'&pageNum='+page+'&pageSize=100')
    records.push(...data.records)
    if(!data.records.length || records.length>=data.total) return records
  }
}
export type Trace = {risk:Check['risk']; paths:{risk:Check['risk']; nodes:string[]; reason:string; source:string}[]}
export type Revision = {action:string; prescription:PrescriptionDTO; evidence:Trace}
type CaseInput={clinical:ClinicalInfoDTO;diagnosisId:string;drugIds?:string[]}
export type Usage={source:string;doses:string[];route:string;counts:number[];minDays:number;maxDays:number}
export type Review={assessment:string;reviewPoints:string;days?:number|null;route?:string|null}
export const rx={
  summary:(id:string)=>call<Model['TriageSummaryDTO']>('/triage/encounters/'+id+'/summary'),
  archived:(patient:string,page:number)=>call<PageResult<Model['MedicalRecordSummaryDTO']>>(
    '/records?patientId='+patient+'&status=ARCHIVED&pageNum='+page+'&pageSize=10'),
  record:(id:string)=>call<Model['RecordResult']>('/records/'+id),
  manual:(body:{encounterId:string;diagnosisId:string;drugIds:string[]},key:string)=>call<PrescriptionDTO>(base+'/manual-drafts','POST',body,key),
  rank:(body:CaseInput)=>call<Match[]>(base+'/ai-recommendations','POST',body),
  compose:(body:CaseInput,key:string)=>call<{prescription:PrescriptionDTO;decision:Review|null;usage?:Usage}>(base+'/ai-plan','POST',body,key),
  recompose:(id:string,version:number,input:CaseInput,key:string)=>call<{prescription:PrescriptionDTO;decision:Review|null;usage?:Usage}>(base+'/'+id+'/ai-plan','POST',{version,input},key),
  evidence:(id:string,version:number)=>call<Trace>(base+'/'+id+'/evidence?version='+version),
  history:(id:string)=>call<Revision[]>(base+'/'+id+'/revisions'),
  encounter:(id:string)=>call<EncounterDTO>('/encounters/'+id),
  patient:(id:string)=>call<PatientDTO>('/patients/'+id),
  profile:(id:string)=>call<HealthProfileDTO>('/records/health-profiles/'+id),
  diagnoses:(id:string)=>list<DiagnosisDTO>(base+'/diagnoses',id),
  prescriptions:(id:string)=>list<PrescriptionDTO>(base,id),
  suggest:(info:ClinicalInfoDTO)=>call<Suggestion[]>(base+'/diagnosis-suggestions','POST',info),
  confirmDiagnosis:(body:Model['DiagnosisRequest'],key:string)=>call<DiagnosisDTO>(base+'/diagnoses','POST',body,key),
  recommend:(body:Model['DrugRequest'])=>call<Match[]>(base+'/drug-recommendations','POST',body),
  draft:(body:Model['DrugRequest'],key:string)=>call<PrescriptionDTO>(base+'/drafts','POST',body,key),
  drugs:(keyword:string)=>call<DrugDTO[]>(base+'/drugs?keyword='+encodeURIComponent(keyword)),
  check:(body:Model['ItemsRequest'])=>call<Check>(base+'/safety-checks','POST',body),
  aiReview:(id:string,version:number,clinical:Model['ClinicalInfoDTO'])=>call<AiReview>(base+'/'+id+'/ai-review','POST',{version,clinical}),
  edit:(id:string,version:number,items:PrescriptionItemDTO[])=>call<PrescriptionDTO>(base+'/'+id,'PUT',{version,items}),
  save:(id:string,version:number,key:string)=>call<PrescriptionDTO>(base+'/'+id+'/confirm','POST',{version,confirmed:true},key),
}
