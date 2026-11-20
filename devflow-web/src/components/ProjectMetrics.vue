<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Status='TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE'
type Kind='TASK'|'DEFECT'
type Item={id:{value:string};type:Kind;status:Status}
type Page={items:Item[];nextCursor:string|null}
type Count={type:Kind;status:Status;count:number}
const props=defineProps<{accessToken:string;active:boolean;selection:ProjectSelection;summaryEnabled?:boolean}>()
const emit=defineEmits<{'session-expired':[];'scope-denied':[];'open-items':[type:Kind,status:Status|'ALL']}>()
const statuses:Status[]=['TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE']
const labels:Record<Status,string>={TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待复测',DONE:'已完成'}
const data=ref<Count[]|null>(null),busy=ref(false),error=ref('');let generation=0
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/work-items/page`)
function count(type:Kind,status?:Status):number{return (data.value??[]).filter(row=>row.type===type && (!status || row.status===status)).reduce((total,row)=>total+row.count,0)}
async function load():Promise<void>{
 if(!props.active || !props.accessToken || busy.value)return
 const seq=++generation,token=props.accessToken,base=path.value;busy.value=true;error.value='';data.value=null
 const rows:Item[]=[],ids=new Set<string>(),cursors=new Set<string>();let cursor:string|null=null
 try{
  if(props.summaryEnabled){
   const result=await workflowRequest<Count[]>(token,`${base.replace(/\/page$/,'')}/summary/status`)
   if(seq!==generation || token!==props.accessToken || base!==path.value)return
   const groups=new Set<string>();let total=0
   if(!Array.isArray(result) || result.some(row=>{const key=`${row?.type}:${row?.status}`;if(!['TASK','DEFECT'].includes(row?.type) || !statuses.includes(row?.status) || !Number.isSafeInteger(row?.count) || row.count<=0 || groups.has(key))return true;groups.add(key);total+=row.count;return !Number.isSafeInteger(total)}))throw new Error('统计数据不完整，请稍后重试。')
   data.value=result;return
  }
  for(let page=0;page<100;page++){
   const query=new URLSearchParams({limit:'100'});if(cursor)query.set('before',cursor)
   const result=await workflowRequest<Page>(token,`${base}?${query}`)
   if(seq!==generation || token!==props.accessToken || base!==path.value)return
   if(!Array.isArray(result?.items) || !(result.nextCursor===null || (typeof result.nextCursor==='string' && result.nextCursor.length>0)))throw new Error('统计数据不完整，请稍后重试。')
   for(const row of result.items){const id=row?.id?.value;if(typeof id!=='string' || !id || ids.has(id) || !['TASK','DEFECT'].includes(row.type) || !statuses.includes(row.status))throw new Error('统计数据不完整，请稍后重试。');ids.add(id);rows.push(row)}
   const next=result.nextCursor;if(!next){const groups=new Map<string,Count>();for(const row of rows){const key=`${row.type}:${row.status}`,group=groups.get(key) ?? {type:row.type,status:row.status,count:0};group.count++;groups.set(key,group)}data.value=[...groups.values()];return}if(cursors.has(next) || !result.items.length)throw new Error('统计数据不完整，请稍后重试。');cursors.add(next);cursor=next
  }
  throw new Error('数据量超过当前统计上限，暂不显示统计。')
 }catch(e){if(seq!==generation)return;data.value=null;if(e instanceof WorkflowError && e.status===401)emit('session-expired');else if(e instanceof WorkflowError && e.status===403)emit('scope-denied');else error.value=e instanceof Error?e.message:'统计暂不可用。'}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken,path.value,props.summaryEnabled],()=>{generation++;busy.value=false;data.value=null;error.value='';if(props.active && props.accessToken)void load()},{immediate:true})
</script>
<template>
 <section class="content-panel project-metrics" aria-label="交付统计">
  <h1 class="sr-only">交付统计</h1>
  <div class="section-heading"><h2>工作项状态</h2><button class="button button-secondary" type="button" :disabled="busy" @click="load">刷新</button></div>
  <p class="workspace-meta">{{ summaryEnabled ? '当前项目工作项，按查询时状态统计。' : '当前项目全部工作项；数据在读取期间可能变化。' }}</p>
  <p v-if="busy" role="status">正在加载统计…</p><p v-if="error" class="workspace-alert" role="alert">{{error}}</p>
  <div v-if="data" class="personal-table-wrap"><table class="personal-table project-metrics-table"><thead><tr><th scope="col">类型</th><th scope="col">全部</th><th v-for="status in statuses" :key="status" scope="col">{{labels[status]}}</th></tr></thead><tbody><tr v-for="type in (['TASK','DEFECT'] as const)" :key="type"><th scope="row">{{type==='TASK'?'任务':'缺陷'}}</th><td :data-testid="type==='TASK'?'project-task-total':'project-defect-total'"><button class="project-metric-link" type="button" :aria-label="`查看全部${type==='TASK'?'任务':'缺陷'}`" @click="emit('open-items',type,'ALL')">{{count(type)}}</button></td><td v-for="status in statuses" :key="status" :data-testid="`project-${type.toLowerCase()}-${status.toLowerCase()}`"><button class="project-metric-link" type="button" :aria-label="`查看${labels[status]}${type==='TASK'?'任务':'缺陷'}`" @click="emit('open-items',type,status)">{{count(type,status)}}</button></td></tr></tbody></table></div>
 </section>
</template>
