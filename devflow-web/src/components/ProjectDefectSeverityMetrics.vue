<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Severity='CRITICAL'|'MAJOR'|'NORMAL'|'MINOR'|'UNSET'|'UNKNOWN'
type Row={severity:Severity;open:number;done:number;unknownStatus:number}
const props=defineProps<{accessToken:string;active:boolean;selection:ProjectSelection}>()
const emit=defineEmits<{'open':[severity:Exclude<Severity,'UNKNOWN'>,status:'ALL'|'UNFINISHED'|'DONE'];'access-denied':[status:number]}>()
const labels:Record<Severity,string>={CRITICAL:'致命',MAJOR:'严重',NORMAL:'一般',MINOR:'轻微',UNSET:'未设置',UNKNOWN:'不可用'}
const order:Severity[]=['CRITICAL','MAJOR','NORMAL','MINOR','UNSET','UNKNOWN']
const rows=ref<Row[]|null>(null),busy=ref(false),error=ref('');let generation=0
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/work-items/summary/defect-severity`)
const display=computed(()=>{const data=new Map((rows.value??[]).map(row=>[row.severity,row]));return order.filter(key=>key!=='UNKNOWN' || data.has(key)).map(key=>data.get(key)??{severity:key,open:0,done:0,unknownStatus:0})})
async function load():Promise<void>{
 if(!props.active||!props.accessToken||busy.value)return
 const seq=++generation,token=props.accessToken,url=path.value;busy.value=true;rows.value=null;error.value=''
 try{
  const result=await workflowRequest<Row[]>(token,url);if(seq!==generation||token!==props.accessToken||url!==path.value)return
  const seen=new Set<string>()
  if(!Array.isArray(result)||result.some(row=>{if(!row||!order.includes(row.severity)||seen.has(row.severity)||![row.open,row.done,row.unknownStatus].every(n=>Number.isSafeInteger(n)&&n>=0)||!Number.isSafeInteger(row.open+row.done+row.unknownStatus))return true;seen.add(row.severity);return false}))throw Error('统计数据不完整，请重试。')
  rows.value=result
 }catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&[401,403].includes(e.status)){rows.value=null;emit('access-denied',e.status)}else error.value=e instanceof Error?e.message:'严重程度统计暂不可用。'}finally{if(seq===generation)busy.value=false}
}
function refresh():void{generation++;busy.value=false;void load()}
defineExpose({refresh})
function open(row:Row,status:'ALL'|'UNFINISHED'|'DONE'){if(row.severity==='UNKNOWN'||status==='ALL'&&row.unknownStatus>0)return;emit('open',row.severity,status)}
watch(()=>[props.active,props.accessToken,path.value],()=>{generation++;rows.value=null;busy.value=false;error.value='';if(props.active&&props.accessToken)void load()},{immediate:true})
onBeforeUnmount(()=>{generation++})
</script>
<template>
 <section class="severity-summary" aria-label="缺陷严重程度统计">
  <div class="section-heading"><h2>缺陷严重程度</h2><button type="button" class="button button-secondary" :disabled="busy" @click="load">刷新严重程度</button></div>
  <p v-if="busy" role="status">正在加载严重程度统计…</p><p v-if="error" class="workspace-alert" role="alert">{{error}}</p>
  <template v-if="rows">
   <p v-if="rows.some(row=>row.unknownStatus>0 || row.severity==='UNKNOWN')" class="workspace-alert" role="status">部分缺陷状态或严重程度不可用，请先核对。</p>
   <div class="personal-table-wrap"><table class="personal-table" aria-label="缺陷严重程度分布"><thead><tr><th scope="col">严重程度</th><th scope="col">全部</th><th scope="col">未完成</th><th scope="col">已完成</th><th scope="col">状态未知</th></tr></thead>
    <tbody><tr v-for="row in display" :key="row.severity"><th scope="row">{{labels[row.severity]}}</th>
     <td><button v-if="row.severity!=='UNKNOWN' && !row.unknownStatus" class="project-metric-link" type="button" :aria-label="`查看全部${labels[row.severity]}缺陷`" @click="open(row,'ALL')">{{row.open+row.done}}</button><span v-else>{{row.open+row.done+row.unknownStatus}}</span></td>
     <td><button v-if="row.severity!=='UNKNOWN'" class="project-metric-link" type="button" :aria-label="`查看未完成${labels[row.severity]}缺陷`" @click="open(row,'UNFINISHED')">{{row.open}}</button><span v-else>{{row.open}}</span></td>
     <td><button v-if="row.severity!=='UNKNOWN'" class="project-metric-link" type="button" :aria-label="`查看已完成${labels[row.severity]}缺陷`" @click="open(row,'DONE')">{{row.done}}</button><span v-else>{{row.done}}</span></td><td>{{row.unknownStatus}}</td>
    </tr></tbody></table></div>
  </template>
 </section>
</template>
<style scoped>
.severity-summary { margin-top: 1.25rem; }
.severity-summary th, .severity-summary td { width: 20%; }
</style>
