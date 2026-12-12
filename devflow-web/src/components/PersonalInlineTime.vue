<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection,PersonalTimeEdit} from '../types'
import TimeEntryPanel from './TimeEntryPanel.vue'
import {recoveryIdentity} from '../recoveryIdentity'
const props=defineProps<{accessToken:string;project:ProjectSelection;workItemId:string;registrationDate?:string|null;periodLockEnabled?:boolean;activityDirectoryEnabled?:boolean;changeRetryEnabled?:boolean;initialEdit?:PersonalTimeEdit|null}>()
const emit=defineEmits<{'access-denied':[status:number];'scope-denied':[];'dirty-change':[dirty:boolean];saved:[];close:[]}>()
const title=ref(''),loading=ref(false),error=ref(''),draft=ref<string|null>(null),sessionExpired=ref(false);let generation=0
function expired():void{if(draft.value)sessionExpired.value=true;else emit('access-denied',401)}
async function load(preserve=false):Promise<void>{
 const seq=++generation,token=props.accessToken,project=props.project,id=props.workItemId
 const root=`/api/v1/tenants/${encodeURIComponent(project.tenant)}/projects/${encodeURIComponent(project.project)}`
 if(!preserve)title.value='';loading.value=true;error.value=''
 try{
  const permissions=await workflowRequest<string[]>(token,`${root}/my-permissions`);if(seq!==generation)return
  if(!Array.isArray(permissions)||!permissions.includes('VIEW')||!permissions.includes('LOG_TIME'))throw new WorkflowError(403)
  const item=await workflowRequest<{id:{value:string};title:string;type:string}>(token,`${root}/work-items/${encodeURIComponent(id)}`);if(seq!==generation)return
  if(item?.id?.value!==id||typeof item.title!=='string'||!item.title.trim()||!['TASK','DEFECT'].includes(item.type))throw new Error('invalid item')
  title.value=item.title
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&cause.status===401)expired();else if(cause instanceof WorkflowError&&cause.status===403){title.value='';draft.value=null;emit('access-denied',403)}else error.value='工作项暂不可用，请重试。'}finally{if(seq===generation)loading.value=false}
}
watch(()=>[props.accessToken,props.project.tenant,props.project.project,props.workItemId],(current,previous)=>{let preserve=false;if(previous){const before=recoveryIdentity(previous[0]!),after=recoveryIdentity(current[0]!);preserve=!!before&&!!after&&before.issuer===after.issuer&&before.subject===after.subject&&!current.slice(1).some((value,index)=>value!==previous[index+1]);if(!preserve)draft.value=null;sessionExpired.value=false}void load(preserve)},{immediate:true,flush:'sync'})
onBeforeUnmount(()=>{generation++})
</script>
<template><section class="content-panel inline-time"  :aria-label="initialEdit ? (initialEdit.mode==='void' ? '快速作废工时' : '快速更正工时') : '快速登记工时'"><div class="section-heading"><strong>{{initialEdit ? project.name : `登记工时 · ${project.name}`}}</strong><button v-if="!title" type="button" class="button button-secondary" :disabled="loading" @click="emit('close')">关闭</button></div><p v-if="loading" role="status">正在核对工作项…</p><p v-if="error" class="workspace-alert" role="alert">{{error}} <button type="button" class="button button-secondary" @click="load(!!title)">重试</button></p><div v-if="sessionExpired" class="workspace-alert" role="alert"><p>登录已失效，请先复制未保存内容，再重新登录核对工时。</p><label>未保存的工时<textarea :value="draft" readonly rows="4" aria-label="未保存的工时" /></label><button type="button" class="button button-secondary" @click="emit('access-denied',401)">重新登录</button></div><TimeEntryPanel v-if="title" v-show="!loading && !error && !sessionExpired" :access-token="accessToken" :tenant="project.tenant" :project="project.project" :work-item-id="workItemId" :title="title" :can-log="true" :registration-only="true" :compact="false" :period-lock-enabled="periodLockEnabled" :activity-directory-enabled="activityDirectoryEnabled" :initial-registration-date="registrationDate" :initial-edit="initialEdit" :change-retry-enabled="changeRetryEnabled" @dirty-change="emit('dirty-change',$event)" @draft-change="draft=$event" @saved="emit('saved')" @close="emit('close')" @session-expired="expired" @scope-denied="emit('scope-denied')" /></section></template>

<style scoped>.inline-time :deep(.time-entry-panel){border:0;padding:0;box-shadow:none}</style>
