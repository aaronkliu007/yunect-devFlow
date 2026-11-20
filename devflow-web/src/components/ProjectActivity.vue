<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Source='work'|'requirement'|'test'
type Event={source:Source;id:string;version:number;revision:number;title:string;change:string;actor:string;occurredAt:string;caseId?:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;workEnabled:boolean;requirementEnabled:boolean;testEnabled?:boolean}>()
const emit=defineEmits<{'open-work':[id:string];'open-requirement':[item:{id:string;version:number;title:string}];'open-test':[entry:{caseId:string;executionId:string}];'scope-denied':[];'session-expired':[]}>()
const labels:Record<'work'|'requirement',Record<string,string>>={work:{TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待复测',DONE:'已完成'},requirement:{PLANNED:'规划中',IN_PROGRESS:'进行中',READY_FOR_ACCEPTANCE:'待验收',ACCEPTED:'已验收',REJECTED:'已退回'}}
const testLabels:Record<string,string>={PASS:'通过',FAIL:'失败',BLOCKED:'阻塞',SKIPPED:'跳过'}
const base=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`)
const rows=ref<Event[]|null>(null),busy=ref(false),failed=ref<Source[]>([]);let generation=0
const sourceName=(source:Source)=>source==='work'?'工作项':source==='requirement'?'需求':'测试'
function formatDate(value:string):string {const date=new Date(value);return new Intl.DateTimeFormat('zh-CN',{year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'}).format(date)}
function normalize(source:Source,input:unknown):Event[]{
 if(source==='test'){
  const page=input as {items?:unknown;nextCursor?:unknown}|null
  if(!page || !Array.isArray(page.items) || !(page.nextCursor===null || typeof page.nextCursor==='string'))throw new Error('invalid execution page')
  return page.items.map(row=>{
   if(typeof row?.id!=='string'||!row.id||typeof row.caseId!=='string'||!row.caseId||!Number.isSafeInteger(row.caseVersion)||row.caseVersion<1||typeof row.caseTitle!=='string'||!row.caseTitle||typeof row.result!=='string'||typeof row.executedAt!=='string'||!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?$/.test(row.executedAt)||!Number.isFinite(Date.parse(`${row.executedAt}Z`)))throw new Error('invalid execution')
   return {source,id:row.id,caseId:row.caseId,version:row.caseVersion,revision:1,title:row.caseTitle,change:`执行${testLabels[row.result]??'结果异常'}`,actor:'',occurredAt:`${row.executedAt}Z`}
  })
 }
 if(!Array.isArray(input))throw new Error('invalid activity')
 return input.map(value=>{const row=value as Record<string,any>;const id=source==='work'?row?.itemId?.value:row?.id,version=row?.version,revision=source==='work'?version:row?.revision
  if(typeof id!=='string'||!id||!Number.isSafeInteger(version)||version<1||!Number.isSafeInteger(revision)||revision<1||typeof row.title!=='string'||!row.title||!labels[source][row.from]||!labels[source][row.to]||typeof row.actorSubject!=='string'||!row.actorSubject||typeof row.occurredAt!=='string'||!Number.isFinite(Date.parse(row.occurredAt)))throw new Error('invalid activity')
  return {source,id,version,revision,title:row.title,change:`${labels[source][row.from]} → ${labels[source][row.to]}`,actor:row.actorSubject,occurredAt:row.occurredAt}
 })
}
async function load():Promise<void>{
 if(!props.active||!props.accessToken||busy.value)return
 const token=props.accessToken,url=base.value,seq=++generation,sources:Source[]=[]
 if(props.workEnabled)sources.push('work');if(props.requirementEnabled)sources.push('requirement')
 if(props.testEnabled)sources.push('test')
 busy.value=true;rows.value=null;failed.value=[]
 const results=await Promise.allSettled(sources.map(async source=>normalize(source,await workflowRequest<unknown>(token,`${url}/${source==='work'?'work-items/activity/status?limit=20':source==='requirement'?'requirements/activity/status?limit=20':'test-cases/executions/project-page?result=ALL&limit=20'}`))))
 if(seq!==generation||token!==props.accessToken||url!==base.value)return
 const errors=results.filter((result):result is PromiseRejectedResult=>result.status==='rejected')
 if(errors.some(result=>result.reason instanceof WorkflowError && result.reason.status===401)){busy.value=false;emit('session-expired');return}
 if(errors.some(result=>result.reason instanceof WorkflowError && result.reason.status===403)){busy.value=false;emit('scope-denied');return}
 const combined:Event[]=[]
 results.forEach((result,index)=>{if(result.status==='fulfilled')combined.push(...result.value);else failed.value.push(sources[index]!)})
 rows.value=combined.sort((a,b)=>Date.parse(b.occurredAt)-Date.parse(a.occurredAt)||a.source.localeCompare(b.source)||a.id.localeCompare(b.id)||b.revision-a.revision).slice(0,20)
 busy.value=false
}
watch(()=>[props.active,props.accessToken,base.value,props.workEnabled,props.requirementEnabled,props.testEnabled],()=>{generation++;busy.value=false;rows.value=null;failed.value=[];if(props.active&&props.accessToken)void load()},{immediate:true})
function open(row:Event):void{if(row.source==='work')emit('open-work',row.id);else if(row.source==='requirement')emit('open-requirement',{id:row.id,version:row.version,title:row.title});else if(row.caseId)emit('open-test',{caseId:row.caseId,executionId:row.id})}
</script>
<template>
 <section class="content-panel overview-activity" aria-label="项目动态">
  <div class="section-heading"><h2>项目动态</h2><button class="button button-secondary" type="button" :disabled="busy" @click="load">刷新</button></div>
  <p v-if="busy" role="status">正在加载项目动态…</p>
  <p v-if="failed.length" class="workspace-alert" role="alert">{{failed.map(sourceName).join('、')}}动态暂不可用，请刷新重试。</p>
  <p v-if="rows && !rows.length && !failed.length">暂无动态记录。</p>
  <ul v-if="rows?.length" class="overview-activity-list"><li v-for="row in rows" :key="`${row.source}:${row.id}:${row.revision}`"><div><span class="personal-type">{{sourceName(row.source)}}</span><button class="project-metric-link overview-activity-title" type="button" :aria-label="`查看${row.source==='test'?'测试执行':sourceName(row.source)} ${row.title}`" :title="row.title" @click="open(row)">{{row.title}}</button><span class="overview-activity-change">{{row.change}}</span></div><small :title="row.actor">{{row.actor ? `${row.actor} · ` : ''}}{{formatDate(row.occurredAt)}}</small></li></ul>
 </section>
</template>
