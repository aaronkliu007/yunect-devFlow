<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Row={id:string;title:string;rawStatus:string|null;version?:number}
type Page={items:Row[];nextCursor:string|null}
const props=defineProps<{accessToken:string;active:boolean;selection:ProjectSelection;type:'TASK'|'DEFECT';repairEnabled?:boolean;selectedId?:string}>()
const emit=defineEmits<{close:[];repair:[row:Row];'scope-denied':[];'session-expired':[]}>()
const canRepair=computed(()=>!!props.repairEnabled && ['VIEW','UPDATE_WORK_ITEM','MANAGE_PROJECT'].every(p=>props.selection.permissions?.includes(p)))
const rows=ref<Row[]|null>(null),cursor=ref<string|null>(null),busy=ref(false),error=ref('');let generation=0
onBeforeUnmount(()=>{generation++})
async function load(more=false):Promise<void>{
 if(!props.active||!props.accessToken||busy.value||(more&&!cursor.value))return
 const token=props.accessToken,tenant=props.selection.tenant,project=props.selection.project,type=props.type,seq=++generation,prior=more?(rows.value??[]):[]
 busy.value=true;error.value='';if(!more){rows.value=null;cursor.value=null}
 const q=new URLSearchParams({type,limit:'50'});if(more&&cursor.value)q.set('after',cursor.value)
 try{const result=await workflowRequest<Page>(token,`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/work-items/summary/status-v2/unknown?${q}`)
  if(seq!==generation||token!==props.accessToken||!props.active||tenant!==props.selection.tenant||project!==props.selection.project||type!==props.type)return
  const seen=new Set(prior.map(row=>row.id));if(!Array.isArray(result?.items)||!(result.nextCursor===null||typeof result.nextCursor==='string'&&result.nextCursor.length>0)||result.items.some(row=>{if(typeof row?.id!=='string'||!row.id||seen.has(row.id)||typeof row.title!=='string'||!(row.rawStatus===null||typeof row.rawStatus==='string'))return true;seen.add(row.id);return false})||result.nextCursor&&(!result.items.length||result.nextCursor===cursor.value))throw new Error('异常清单不完整，请重试。')
  rows.value=[...prior,...result.items];cursor.value=result.nextCursor
 }catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&[401,403].includes(e.status)){rows.value=null;cursor.value=null;if(e.status===401)emit('session-expired');else emit('scope-denied')}else error.value=e instanceof Error?e.message:'异常清单暂不可用。'}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.type],()=>{generation++;rows.value=null;cursor.value=null;busy.value=false;error.value='';if(props.active&&props.accessToken)void load()},{immediate:true})
</script>
<template>
 <section aria-label="状态异常工作项">
  <div class="section-heading"><h3>状态异常{{type==='TASK'?'任务':'缺陷'}}</h3><button class="button button-secondary" type="button" @click="emit('close')">收起</button></div>
  <p v-if="busy" role="status">正在加载异常工作项…</p><p v-if="error" class="workspace-alert" role="alert">{{error}} <button class="button button-secondary" type="button" :disabled="busy" @click="load(!!rows)">重试</button></p>
  <p v-if="rows && !rows.length">当前没有状态异常的工作项。</p>
  <div v-if="rows?.length" class="personal-table-wrap"><table class="personal-table unknown-table" :class="{'has-actions':canRepair}"><thead><tr><th scope="col">工作项</th><th scope="col">编号</th><th scope="col">原始状态</th><th v-if="canRepair" scope="col">操作</th></tr></thead><tbody><tr v-for="row in rows" :key="row.id" :class="{'unknown-selected':row.id===selectedId}"><td><span class="unknown-title" :title="row.title">{{row.title}}</span><span v-if="row.id===selectedId" class="sr-only">（正在更正）</span></td><td :title="row.id">{{row.id}}</td><td :title="row.rawStatus || undefined">{{row.rawStatus || '空值'}}</td><td v-if="canRepair"><button v-if="typeof row.rawStatus==='string' && Number.isSafeInteger(row.version) && row.version!>0" type="button" class="button button-secondary" @click="emit('repair',row)">更正状态</button></td></tr></tbody></table></div>
  <button v-if="cursor" class="button button-secondary" type="button" :disabled="busy" @click="load(true)">加载更多异常工作项</button>
 </section>
</template>
<style scoped>
.unknown-table { table-layout:fixed; width:100%; }
.unknown-table th:first-child { width:55%; }
.unknown-table th:nth-child(2) { width:25%; }
.unknown-table th:nth-child(3) { width:20%; }
.unknown-table.has-actions th:first-child { width:45%; }
.unknown-table.has-actions th:nth-child(2) { width:25%; }
.unknown-table.has-actions th:nth-child(3) { width:18%; }
.unknown-table.has-actions th:last-child { width:12%; }
.unknown-table td { overflow-wrap:anywhere; }
.unknown-title { display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical; overflow:hidden; overflow-wrap:anywhere; }
.unknown-selected { background:#eef5ff; }
</style>
