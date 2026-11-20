<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Status='PLANNED'|'IN_PROGRESS'|'READY_FOR_ACCEPTANCE'|'ACCEPTED'|'REJECTED'
type Event={id:string;version:number;title:string;revision:number;from:Status;to:Status;actorSubject:string;occurredAt:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean}>()
const emit=defineEmits<{open:[item:{id:string;version:number;title:string}];'scope-denied':[];'session-expired':[]}>()
const labels:Record<Status,string>={PLANNED:'规划中',IN_PROGRESS:'进行中',READY_FOR_ACCEPTANCE:'待验收',ACCEPTED:'已验收',REJECTED:'已退回'}
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/requirements/activity/status?limit=20`)
const rows=ref<Event[]|null>(null),busy=ref(false),error=ref('');let generation=0
function formatDate(value:string):string {const date=new Date(value);return Number.isNaN(date.valueOf())?'时间未知':new Intl.DateTimeFormat('zh-CN',{year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit'}).format(date)}
async function load():Promise<void>{
 if(!props.active||!props.accessToken||busy.value)return
 const seq=++generation,token=props.accessToken,url=path.value;busy.value=true;rows.value=null;error.value=''
 try{const result=await workflowRequest<Event[]>(token,url);if(seq!==generation||token!==props.accessToken||url!==path.value)return
  if(!Array.isArray(result)||result.some(row=>!row?.id||!Number.isSafeInteger(row.version)||row.version<1||!row.title||!labels[row.from]||!labels[row.to]||!row.actorSubject||!row.occurredAt))throw new Error('invalid activity')
  rows.value=result
 }catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else if(e instanceof WorkflowError&&e.status===403)emit('scope-denied');else error.value='需求状态记录暂不可用，请重试。'}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken,path.value],()=>{generation++;busy.value=false;rows.value=null;error.value='';if(props.active&&props.accessToken)void load()},{immediate:true})
</script>
<template>
 <section class="content-panel overview-activity" aria-label="最近需求状态变更">
  <div class="section-heading"><h2>最近需求状态变更</h2><button class="button button-secondary" type="button" :disabled="busy" @click="load">刷新</button></div>
  <p v-if="busy" role="status">正在加载状态记录…</p><p v-else-if="error" class="workspace-alert" role="alert">{{error}}</p><p v-else-if="rows && !rows.length">暂无需求状态变更记录。</p>
  <ul v-else-if="rows" class="overview-activity-list"><li v-for="row in rows" :key="`${row.id}:${row.revision}`"><div><button class="project-metric-link overview-activity-title" type="button" :aria-label="`查看需求 ${row.title}`" :title="row.title" @click="emit('open',{id:row.id,version:row.version,title:row.title})">{{row.title}}</button><span class="overview-activity-change">{{labels[row.from]}} → {{labels[row.to]}}</span></div><small :title="row.actorSubject">{{row.actorSubject}} · {{formatDate(row.occurredAt)}}</small></li></ul>
 </section>
</template>
