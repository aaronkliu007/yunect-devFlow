<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import {beijingDate} from '../planDates'
import PersonalCapacityRecord from './PersonalCapacityRecord.vue'
const props=defineProps<{accessToken:string;active:boolean;recordsEnabled?:boolean;plansEnabled?:boolean;registerEnabled?:boolean;registrationBlocked?:boolean}>()
const emit=defineEmits<{'session-expired':[];'register-date':[date:string,project:{tenant:string;project:string;name:string}]}>()
type Day={date:string;reportedHours:number;scopeIncomplete:boolean;attendanceAvailable:boolean;reportingComplete:boolean;projects:{project:{project:{tenantId:{value:string};localId:string};name:string};reportedHours:number}[]}
type Project=Day['projects'][number]['project']
type Plan={project:Project;plannedHours:number}
type Declaration={date:string;standardHours:number|null;leaveHours:number|null;overtimeHours:number|null}
const recordEditing=ref(false);defineExpose({canClose:()=>!recordEditing.value})
const expanded=ref(false),date=ref(beijingDate(Date.now())),day=ref<Day|null>(null),plans=ref<Plan[]|null>(null),planIncomplete=ref(false),busy=ref(false),error=ref('');let generation=0
const declaration=ref<Declaration|null>(null)
function cents(value:unknown):number|null{if(typeof value!=='number'||!Number.isFinite(value)||value<0||value>24||Math.abs(value*100-Math.round(value*100))>0.000001)return null;return Math.round(value*100)}
const reportedDifference=computed(()=>{if(!day.value||day.value.scopeIncomplete||recordEditing.value||!declaration.value||declaration.value.date!==date.value)return null;const standard=cents(declaration.value.standardHours),leave=cents(declaration.value.leaveHours),overtime=cents(declaration.value.overtimeHours),reported=day.value.reportedHours;if(standard===null||leave===null||overtime===null||leave>standard||standard-leave+overtime>2400||typeof reported!=='number'||!Number.isFinite(reported)||reported<0||reported>10000||Math.abs(reported*100-Math.round(reported*100))>0.000001)return null;return (standard-leave+overtime-Math.round(reported*100))/100})
const comparison=computed(()=>{if(!props.plansEnabled||!plans.value||planIncomplete.value||recordEditing.value||!declaration.value||declaration.value.date!==date.value)return null;const standard=cents(declaration.value.standardHours),leave=cents(declaration.value.leaveHours),overtime=cents(declaration.value.overtimeHours);if(standard===null||leave===null||overtime===null||leave>standard||standard-leave+overtime>2400)return null;let total=0;for(const item of plans.value){const amount=cents(item.plannedHours);if(amount===null)return null;total+=amount}return {available:(standard-leave+overtime)/100,planned:total/100,over:Math.max(0,total-(standard-leave+overtime))/100}})
const key=(project:Project)=>JSON.stringify([project.project.tenantId.value,project.project.localId])
const rows=computed(()=>{const values=new Map<string,{project:Project;reported:number|null;planned:number|null}>();for(const row of day.value?.projects??[])values.set(key(row.project),{project:row.project,reported:row.reportedHours,planned:null});for(const plan of plans.value??[]){const prior=values.get(key(plan.project));values.set(key(plan.project),{project:plan.project,reported:prior?.reported??null,planned:plan.plannedHours})}return [...values.values()]})
async function load():Promise<void>{if(!props.active||!props.accessToken||!date.value||busy.value)return;const seq=++generation,token=props.accessToken,requested=date.value;busy.value=true;error.value='';day.value=null;plans.value=null;planIncomplete.value=false
 const query=encodeURIComponent(requested);const [timeResult,planResult]=await Promise.allSettled([workflowRequest<Day>(token,`/api/v1/my/capacity/day?date=${query}`),props.plansEnabled?workflowRequest<{items:Plan[];incomplete:boolean}>(token,`/api/v1/my/capacity/plans?date=${query}`):Promise.resolve(null)])
 if(seq!==generation||token!==props.accessToken||requested!==date.value)return;busy.value=false
 if([timeResult,planResult].some(result=>result.status==='rejected'&&result.reason instanceof WorkflowError&&result.reason.status===401)){emit('session-expired');return}
 if(timeResult.status==='fulfilled')day.value=timeResult.value;else error.value='项目工时暂不可用，请重试。'
 if(planResult.status==='fulfilled'&&planResult.value){plans.value=planResult.value.items;planIncomplete.value=planResult.value.incomplete}else if(planResult.status==='rejected')planIncomplete.value=true
}
watch(()=>[props.active,props.accessToken],()=>{generation++;day.value=null;plans.value=null;declaration.value=null;planIncomplete.value=false;busy.value=false;error.value='';expanded.value=false})
watch(date,()=>{generation++;day.value=null;plans.value=null;declaration.value=null;planIncomplete.value=false;busy.value=false;error.value=''})
watch(expanded,value=>{if(!value)declaration.value=null})
</script>
<template>
<section class="content-panel capacity-facts" aria-label="当天项目工时">
 <button type="button" class="button button-secondary" :disabled="recordEditing" @click="expanded=!expanded">{{expanded?'收起当天项目工时':'查看当天项目工时'}}</button>
 <template v-if="expanded">
  <div class="capacity-filter"><input v-model="date" type="date" aria-label="项目工时日期" :disabled="recordEditing"><button class="button button-secondary" type="button" :disabled="busy || !date" @click="load">查询</button></div>
  <PersonalCapacityRecord v-if="recordsEnabled" :access-token="accessToken" :date="date" :active="active && expanded" @record-change="declaration=$event" @editing-change="recordEditing=$event" @session-expired="emit('session-expired')" />
  <p v-if="busy" role="status">正在查询…</p><p v-if="error" class="workspace-alert" role="alert">{{error}}</p><p v-if="planIncomplete" class="workspace-alert" role="status">部分项目计划不可用，计划列表可能不完整。</p>
  <template v-if="day || plans"><p v-if="day">可见项目已登记：{{day.reportedHours}} 小时</p><p v-if="comparison">自填可用估算：{{comparison.available}} 小时 · 可见项目计划：{{comparison.planned}} 小时 <span v-if="comparison.over>0" class="workspace-alert" role="status">可见项目计划超过自填估算 {{comparison.over}} 小时</span></p><p v-if="reportedDifference !== null">自填可用估算与可见登记相差 {{reportedDifference}} 小时<span class="workspace-meta">（自填可用估算减可见登记，仅供核对，不代表漏报或实际成本）</span></p><p class="workspace-meta">计划和登记仅供核对；考勤及项目归属尚未接入，无法计算实际容量或基线消耗。</p><p v-if="day?.scopeIncomplete" class="workspace-alert" role="status">部分项目读取失败，已登记工时可能不完整。</p>
   <p v-if="!rows.length">该日期没有可查看的项目计划或工时记录。</p><div v-else class="personal-table-wrap"><table class="personal-table"><thead><tr><th>项目</th><th v-if="plansEnabled">计划工时</th><th>登记工时</th><th v-if="registerEnabled"><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="row in rows" :key="key(row.project)"><td :title="row.project.name">{{row.project.name}}</td><td v-if="plansEnabled">{{row.planned!==null ? `${row.planned} 小时` : (planIncomplete ? '未知' : '未安排')}}</td><td>{{row.reported!==null ? `${row.reported} 小时` : (!day || day.scopeIncomplete ? '未知' : '无登记')}}</td><td v-if="registerEnabled"><button type="button" class="button button-secondary" :disabled="recordEditing || busy || registrationBlocked" :aria-label="`登记 ${row.project.name} 的工时`" @click="emit('register-date',date,{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name})">登记工时</button></td></tr></tbody></table></div>
  </template>
 </template>
</section>
</template>
<style scoped>.capacity-filter{display:flex;flex-wrap:wrap;align-items:center;gap:8px;margin-top:12px}.capacity-facts td:first-child{overflow-wrap:anywhere}</style>
