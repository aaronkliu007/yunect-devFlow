<script setup lang="ts">
import { Activity, RefreshCw } from '@lucide/vue'

import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Source='work'|'requirement'|'test'
type Event={source:Source;id:string;version:number;revision:number;title:string;change:string;actor:string;actorIssuer?:string;occurredAt:string;caseId?:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;workEnabled:boolean;requirementEnabled:boolean;testEnabled?:boolean}>()
const emit=defineEmits<{'open-work':[id:string];'open-requirement':[item:{id:string;version:number;title:string}];'open-test':[entry:{caseId:string;executionId:string}];'scope-denied':[];'session-expired':[]}>()
const labels:Record<'work'|'requirement',Record<string,string>>={work:{TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待复测',DONE:'已完成'},requirement:{PLANNED:'规划中',IN_PROGRESS:'进行中',READY_FOR_ACCEPTANCE:'待验收',ACCEPTED:'已验收',REJECTED:'已退回'}}
const testLabels:Record<string,string>={PASS:'通过',FAIL:'失败',BLOCKED:'阻塞',SKIPPED:'跳过'}
const base=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`)
const rows=ref<Event[]|null>(null),busy=ref(false),failed=ref<Source[]>([]);let generation=0
const actorNames=ref<Record<string,string>>({})
const actorNamesStatus=ref<'loading'|'ready'|'error'>('ready')
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function actorName(row:Event):string {if(!row.actor)return '';if(row.actorIssuer==='https://devflow.local.invalid'){const name=actorNames.value[row.actor];if(name)return name;return actorNamesStatus.value==='loading'?'成员名称加载中':actorNamesStatus.value==='error'?'成员名称暂不可用':'成员不可用'}return !row.actorIssuer && uuid.test(row.actor)?'成员不可用':row.actor}
watch(()=>[props.active,props.accessToken,base.value,JSON.stringify((rows.value??[]).map(row=>[row.actorIssuer,row.actor]))],async(_value,_previous,onCleanup)=>{
 let current=true;onCleanup(()=>{current=false});actorNames.value={};actorNamesStatus.value='ready';const token=props.accessToken,url=base.value
 if(!props.active || !token)return
 const ids=[...new Set((rows.value??[]).filter(row=>row.actorIssuer==='https://devflow.local.invalid' && uuid.test(row.actor)).map(row=>row.actor))]
 if(!ids.length)return
 actorNamesStatus.value='loading'
 try{const result=await workflowRequest<Record<string,string>>(token,`${url}/members/local-names`,'POST',{ids});if(current){actorNames.value=result;actorNamesStatus.value='ready'}}catch(error){if(!current)return;if(error instanceof WorkflowError && (error.status===401 || error.status===403)){generation++;rows.value=null;failed.value=[];busy.value=false;if(error.status===401)emit('session-expired');else emit('scope-denied')}else actorNamesStatus.value='error'}
})
const sourceFilter=ref<Source|'all'>('all'),keyword=ref('')
const visibleRows=computed(()=>{const term=keyword.value.trim().toLocaleLowerCase();return (rows.value??[]).filter(row=>(sourceFilter.value==='all'||row.source===sourceFilter.value)&&(!term||`${row.title} ${actorName(row)}`.toLocaleLowerCase().includes(term))).slice(0,20)})
const sourceName=(source:Source)=>source==='work'?'工作项':source==='requirement'?'需求':'测试'
function formatDate(value:string):string {const date=new Date(value);return new Intl.DateTimeFormat('zh-CN',{year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'}).format(date)}
function normalize(source:Source,input:unknown):Event[]{
 if(source==='test'){
  const page=input as {items?:unknown;nextCursor?:unknown}|null
  if(!page || !Array.isArray(page.items) || !(page.nextCursor===null || typeof page.nextCursor==='string'))throw new Error('invalid execution page')
  return page.items.map(row=>{
   if(typeof row?.id!=='string'||!row.id||typeof row.caseId!=='string'||!row.caseId||!Number.isSafeInteger(row.caseVersion)||row.caseVersion<1||typeof row.caseTitle!=='string'||!row.caseTitle||typeof row.result!=='string'||typeof row.executedAt!=='string'||!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?$/.test(row.executedAt)||!Number.isFinite(Date.parse(`${row.executedAt}Z`)))throw new Error('invalid execution')
   return {source,id:row.id,caseId:row.caseId,version:row.caseVersion,revision:1,title:row.caseTitle,change:`执行${testLabels[row.result]??'结果异常'}`,actor:typeof row.actorSubject==='string'?row.actorSubject:'',actorIssuer:typeof row.actorIssuer==='string'?row.actorIssuer:undefined,occurredAt:`${row.executedAt}Z`}
  })
 }
 if(!Array.isArray(input))throw new Error('invalid activity')
 return input.map(value=>{const row=value as Record<string,any>;const id=source==='work'?row?.itemId?.value:row?.id,version=row?.version,revision=source==='work'?version:row?.revision
  if(typeof id!=='string'||!id||!Number.isSafeInteger(version)||version<1||!Number.isSafeInteger(revision)||revision<1||typeof row.title!=='string'||!row.title||!labels[source][row.from]||!labels[source][row.to]||typeof row.actorSubject!=='string'||!row.actorSubject||typeof row.occurredAt!=='string'||!Number.isFinite(Date.parse(row.occurredAt)))throw new Error('invalid activity')
  return {source,id,version,revision,title:row.title,change:`${labels[source][row.from]} → ${labels[source][row.to]}`,actor:row.actorSubject,actorIssuer:typeof row.actorIssuer==='string'?row.actorIssuer:undefined,occurredAt:row.occurredAt}
 })
}
async function load():Promise<void>{
 if(!props.active||!props.accessToken)return
 const token=props.accessToken,url=base.value,seq=++generation,sources:Source[]=[]
 if(props.workEnabled)sources.push('work');if(props.requirementEnabled)sources.push('requirement')
 if(props.testEnabled)sources.push('test')
 busy.value=true;rows.value=[];failed.value=[]
 const combined:Event[]=[]
 const current=()=>seq===generation && token===props.accessToken && url===base.value
 await Promise.all(sources.map(async source=>{
  try {
   const values=normalize(source,await workflowRequest<unknown>(token,`${url}/${source==='work'?'work-items/activity/status?limit=20':source==='requirement'?'requirements/activity/status?limit=20':'test-cases/executions/project-page?result=ALL&limit=20'}`))
   if(!current())return
   combined.push(...values)
   rows.value=combined.slice().sort((a,b)=>Date.parse(b.occurredAt)-Date.parse(a.occurredAt)||a.source.localeCompare(b.source)||a.id.localeCompare(b.id)||b.revision-a.revision)
  } catch(error) {
   if(!current())return
   if(error instanceof WorkflowError && (error.status===401 || error.status===403)){
    generation++;rows.value=null;failed.value=[];busy.value=false
    if(error.status===401)emit('session-expired');else emit('scope-denied')
   } else failed.value=[...failed.value,source].sort((a,b)=>sources.indexOf(a)-sources.indexOf(b))
  }
 }))
 if(current())busy.value=false
}
watch(()=>[props.active,props.accessToken,base.value,props.workEnabled,props.requirementEnabled,props.testEnabled],()=>{generation++;busy.value=false;rows.value=null;failed.value=[];if(props.active&&props.accessToken)void load()},{immediate:true})
watch(base,()=>{sourceFilter.value='all';keyword.value=''})
onBeforeUnmount(()=>{generation++})
function open(row:Event):void{if(row.source==='work')emit('open-work',row.id);else if(row.source==='requirement')emit('open-requirement',{id:row.id,version:row.version,title:row.title});else if(row.caseId)emit('open-test',{caseId:row.caseId,executionId:row.id})}
</script>
<template>
 <section class="content-panel overview-activity" aria-label="项目动态">
  <div class="section-heading"><h2><Activity :size="18" aria-hidden="true" />项目动态</h2><button class="button button-secondary" type="button" @click="load" data-refresh title="刷新" aria-label="刷新"><RefreshCw :size="15" aria-hidden="true" /></button></div>
  <div class="overview-activity-filters"><select v-model="sourceFilter" aria-label="动态类型"><option value="all">全部类型</option><option v-if="workEnabled" value="work">工作项</option><option v-if="requirementEnabled" value="requirement">需求</option><option v-if="testEnabled" value="test">测试</option></select><input v-model="keyword" aria-label="搜索动态" placeholder="搜索标题或操作人" maxlength="120"><span>最近 20 条</span></div>
  <p v-if="busy" role="status">正在加载项目动态…</p>
  <p v-if="failed.length" class="workspace-alert" role="alert">{{failed.map(sourceName).join('、')}}动态暂不可用，请刷新重试。</p>
  <p v-if="rows && !rows.length && !failed.length && !busy">暂无动态记录。</p>
  <p v-if="rows?.length && !visibleRows.length && !busy">最近动态中没有符合条件的记录。</p>
  <ul v-if="visibleRows.length" class="overview-activity-list"><li v-for="row in visibleRows" :key="`${row.source}:${row.id}:${row.revision}`"><div><span class="personal-type">{{sourceName(row.source)}}</span><button class="project-metric-link overview-activity-title" type="button" :aria-label="`查看${row.source==='test'?'测试执行':sourceName(row.source)} ${row.title}`" :title="row.title" @click="open(row)">{{row.title}}</button><span class="overview-activity-change">{{row.change}}</span></div><small :title="actorName(row)">{{row.actor ? `${actorName(row)} · ` : ''}}{{formatDate(row.occurredAt)}}</small></li></ul>
 </section>
</template>
