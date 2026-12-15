<script setup lang="ts">
import { CalendarDays } from '@lucide/vue'
import {computed,ref,watch} from 'vue'
import {workflowRequest,WorkflowError} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Entry={project:{project:{tenantId:{value:string};localId:string};name:string};progress:{state:string}}
const props=defineProps<{accessToken:string;active:boolean;opening:boolean}>()
const emit=defineEmits<{'session-expired':[];open:[project:ProjectSelection,week:string]}>()
const week=ref(''),applied=ref(''),rows=ref<Entry[]|null>(null),busy=ref(false),incomplete=ref(false),error=ref('');let generation=0
const names:Record<string,string>={MISSING_SNAPSHOT:'等待快照',NO_REPORT:'待生成',DRAFT:'待提交',SUBMITTED:'已提交'}
const statusFilter=ref('all')
const filtered=computed(()=>(rows.value??[]).filter(row=>statusFilter.value==='all'||(statusFilter.value==='pending'?['MISSING_SNAPSHOT','NO_REPORT','DRAFT'].includes(row.progress.state):row.progress.state===statusFilter.value)))
const unknown=computed(()=>(rows.value??[]).some(row=>!Object.prototype.hasOwnProperty.call(names,row.progress.state)))
async function load():Promise<void>{
 if(!props.active||!props.accessToken||busy.value)return
 const seq=++generation,token=props.accessToken;busy.value=true;error.value=''
 try{
  let chosen=week.value
  if(!chosen){const period=await workflowRequest<{week:string;timezone:string}>(token,'/api/v1/weekly-period');if(seq!==generation)return;chosen=period.week;if(!/^\d{4}-\d{2}-\d{2}$/.test(chosen))throw new Error('invalid period');week.value=chosen}
  const date=new Date(`${chosen}T12:00:00`);if(Number.isNaN(date.getTime())||date.getDay()!==1){error.value='请选择周一作为周期开始日期。';return}
  const data=await workflowRequest<{items:Entry[];incomplete:boolean}>(token,`/api/v1/my/weekly-reports?week=${encodeURIComponent(chosen)}`)
  if(seq===generation){rows.value=data.items;incomplete.value=data.incomplete;applied.value=chosen}
 }catch(e){if(seq===generation){rows.value=null;error.value='周报暂不可用，请重试。';if(e instanceof WorkflowError&&e.status===401)emit('session-expired')}}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken] as const,(current,previous)=>{generation++;rows.value=null;busy.value=false;error.value='';incomplete.value=false;if(!previous||current[1]!==previous[1]){week.value='';applied.value='';statusFilter.value='all'}if(current[0]&&current[1]){if(applied.value)week.value=applied.value;void load()}},{immediate:true})
function open(row:Entry):void{if(busy.value||props.opening||week.value!==applied.value)return;emit('open',{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},applied.value)}
function shiftWeek(days:number):void{
 if(busy.value||!applied.value)return
 const date=new Date(`${applied.value}T00:00:00Z`)
 if(Number.isNaN(date.getTime())||date.toISOString().slice(0,10)!==applied.value)return
 date.setUTCDate(date.getUTCDate()+days)
 week.value=date.toISOString().slice(0,10);void load()
}
</script>
<template><section class="content-panel" aria-label="我的周报"><div class="section-heading"><h2><CalendarDays :size="18" aria-hidden="true" />我的周报</h2><div class="weekly-controls"><button class="button button-secondary" :disabled="busy || !applied" @click="shiftWeek(-7)">上一周</button><label><span class="sr-only">周报周期开始</span><input v-model="week" type="date" aria-label="我的周报周期" :disabled="busy"></label><button class="button button-secondary" :disabled="busy || !applied" @click="shiftWeek(7)">下一周</button><button class="button button-secondary" :disabled="busy" @click="load">查询</button><label><span class="sr-only">周报状态筛选</span><select v-model="statusFilter" aria-label="周报状态筛选"><option value="all">全部状态</option><option value="pending">未提交</option><option value="MISSING_SNAPSHOT">等待快照</option><option value="NO_REPORT">待生成</option><option value="DRAFT">待提交</option><option value="SUBMITTED">已提交</option></select></label></div></div><p v-if="error" role="alert" class="workspace-alert">{{error}}</p><p v-if="incomplete" role="status" class="workspace-alert">部分项目数据暂不可用，列表可能不完整。</p><p v-if="busy" role="status">正在加载周报…</p><p v-if="rows && !rows.length && !busy">本周期没有需要你负责的周报。</p><p v-if="unknown && statusFilter!=='all'" role="status">部分周报状态未知，可选择全部状态查看。</p><p v-if="rows?.length && !filtered.length && !busy && !incomplete && !unknown">当前筛选条件下没有周报。</p><div v-if="filtered.length" class="personal-table-wrap"><table class="personal-table"><thead><tr><th>项目</th><th>进度</th></tr></thead><tbody><tr v-for="row in filtered" :key="`${row.project.project.tenantId.value}:${row.project.project.localId}`"><td><button class="record-title-button" :title="row.project.name" :disabled="busy || opening || week!==applied" @click="open(row)">{{row.project.name}}</button></td><td>{{names[row.progress.state]??'状态未知'}}</td></tr></tbody></table></div></section></template>
<style scoped>.weekly-controls{display:flex;align-items:center;gap:8px;flex-wrap:wrap}td:first-child{overflow-wrap:anywhere}</style>
