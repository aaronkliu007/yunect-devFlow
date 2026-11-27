<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'

type Kind = 'TASK' | 'DEFECT'
type Status = 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'
type Count = { type: Kind; status: Status | 'UNKNOWN'; count: number }
const props = defineProps<{ accessToken:string; selection:ProjectSelection; active:boolean; unknownStatusEnabled?:boolean }>()
const emit = defineEmits<{ 'session-expired':[]; 'scope-denied':[]; 'open-items':[type:Kind,status:Status] }>()
const cards: { type:Kind; status:Status; label:string }[] = [
 {type:'TASK',status:'IN_PROGRESS',label:'进行中任务'}, {type:'TASK',status:'BLOCKED',label:'已阻塞任务'},
 {type:'DEFECT',status:'IN_PROGRESS',label:'进行中缺陷'}, {type:'DEFECT',status:'READY_FOR_TEST',label:'待复测缺陷'}
]
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/work-items/summary/${props.unknownStatusEnabled ? 'status-v2' : 'status'}`)
const data = ref<Count[] | null>(null), busy = ref(false), error = ref('')
let generation = 0
function count(type:Kind,status:Status):number { return data.value?.find(row=>row.type===type && row.status===status)?.count ?? 0 }
async function load():Promise<void> {
 if (!props.active || !props.accessToken || busy.value) return
 const seq=++generation, token=props.accessToken, url=path.value
 busy.value=true; data.value=null; error.value=''
 try {
  const rows=await workflowRequest<Count[]>(token,url)
  if(seq!==generation || token!==props.accessToken || url!==path.value)return
  const seen=new Set<string>(), statuses=['TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE']
  if(!Array.isArray(rows) || rows.some(row=>{const key=`${row?.type}:${row?.status}`;if(!['TASK','DEFECT'].includes(row?.type) || !statuses.includes(row?.status) && !(props.unknownStatusEnabled && row?.status==='UNKNOWN') || !Number.isSafeInteger(row?.count) || row.count<=0 || seen.has(key))return true;seen.add(key);return false}))throw new Error('invalid summary')
  data.value=rows
 } catch(e) {
  if(seq!==generation)return
  if(e instanceof WorkflowError && e.status===401)emit('session-expired')
  else if(e instanceof WorkflowError && e.status===403)emit('scope-denied')
  else error.value='数据暂不可用，请刷新重试。'
 } finally { if(seq===generation)busy.value=false }
}
watch(()=>[props.active,props.accessToken,path.value],()=>{generation++;data.value=null;busy.value=false;error.value='';if(props.active && props.accessToken)void load()},{immediate:true})
</script>
<template>
 <section class="overview-status" aria-label="项目工作状态">
  <p v-if="busy" role="status">正在加载项目状态…</p>
  <div v-else-if="error" class="overview-error"><p class="workspace-alert" role="alert">{{error}}</p><button class="button button-secondary" type="button" @click="load">重试</button></div>
  <template v-else-if="data"><p v-if="data.some(row=>row.status==='UNKNOWN')" class="workspace-alert" role="status">部分工作项状态未知，相关类型的下钻暂不可用。</p><div class="overview-status-grid">
   <button v-for="card in cards" :key="card.type+card.status" class="overview-status-card" type="button" :aria-label="`${card.label} ${count(card.type,card.status)}`" :disabled="data.some(row=>row.type===card.type && row.status==='UNKNOWN')" @click="emit('open-items',card.type,card.status)"><span>{{card.label}}</span><strong>{{count(card.type,card.status)}}</strong></button>
  </div></template>
 </section>
</template>
