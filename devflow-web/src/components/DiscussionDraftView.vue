<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { workItemLink } from '../objectLink'
import { workflowRequest } from '../api/workflow'
import { draftCompletionLink } from '../discussionLink'

const props=defineProps<{accessToken:string;tenant:string;project:string;draftId:string}>()
const emit=defineEmits<{ 'session-expired':[]; 'close':[] }>()
type Confirmation={title:string;type:'TASK'|'DEFECT';description:string}
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const title=ref(''),description=ref(''),type=ref<'TASK'|'DEFECT'>('TASK'),loading=ref(true),busy=ref(false),available=ref(false)
const error=ref(''),pending=ref<Confirmation|null>(null),created=ref(''),projectName=ref(''),initialDescription=ref('')
let generation=0,timer:ReturnType<typeof setInterval>|null=null
const base=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/discussion-drafts/${encodeURIComponent(props.draftId)}`)
const itemUrl=computed(()=>created.value?workItemLink(`${window.location.origin}/`,props.tenant,props.project,created.value):'')
const completionUrl=computed(()=>{
  const origin=import.meta.env.VITE_MSGFLOW_ORIGIN as string|undefined
  if(!origin||!created.value)return ''
  try{return draftCompletionLink(origin,props.project,props.draftId)}catch{return ''}
})
function clearSensitive(){available.value=false;title.value='';description.value='';initialDescription.value='';projectName.value='';pending.value=null}
function dirty():boolean{return available.value&&!created.value&&(!!title.value||type.value!=='TASK'||description.value!==initialDescription.value)}
function close():void{if(dirty()&&!window.confirm('草稿已有修改，返回将丢弃这些修改。是否继续？'))return;emit('close')}
function beforeUnload(event:BeforeUnloadEvent):void{if(dirty()||pending.value){event.preventDefault();event.returnValue=''}}
async function read(initial:boolean):Promise<void>{
  const version=generation,token=props.accessToken,path=base.value
  try {
    if(!token || !uuid.test(props.draftId))throw new Error('invalid')
    if(initial){
      const completion=await fetch(path+'/completion',{headers:{Accept:'application/json',Authorization:`Bearer ${token}`},cache:'no-store'})
      if(version!==generation)return
      if(completion.status===401)emit('session-expired')
      if(completion.status!==404){
        if(!completion.ok)throw new Error('unavailable')
        const receipt=await completion.json() as {workItemId?:unknown;conversationId?:unknown;messageIds?:unknown}
        if(version!==generation)return
        if(typeof receipt?.workItemId!=='string'||!uuid.test(receipt.workItemId)||typeof receipt.conversationId!=='string'||!receipt.conversationId||receipt.conversationId.length>128||!Array.isArray(receipt.messageIds)||!receipt.messageIds.length||receipt.messageIds.length>20||receipt.messageIds.some(id=>typeof id!=='string'||!id||id.length>128)||new Set(receipt.messageIds).size!==receipt.messageIds.length)throw new Error('invalid')
        created.value=receipt.workItemId;error.value='';return
      }
    }
    const response=await fetch(path,{headers:{Accept:'application/json',Authorization:`Bearer ${token}`},cache:'no-store'})
    if(version!==generation)return
    if(!initial && (busy.value||pending.value||created.value))return
    if(!response.ok){if(response.status===401)emit('session-expired');throw new Error('unavailable')}
    const value=await response.json() as {id?:unknown;project?:{tenantId?:{value?:unknown};localId?:unknown};text?:unknown;conversationId?:unknown;messageIds?:unknown}
    if(version!==generation)return
    if(!initial && (busy.value||pending.value||created.value))return
    if(!value||value.id!==props.draftId||value.project?.tenantId?.value!==props.tenant||value.project?.localId!==props.project||typeof value.text!=='string'||value.text.length>16384||typeof value.conversationId!=='string'||!value.conversationId||!Array.isArray(value.messageIds)||!value.messageIds.length||value.messageIds.length>20||value.messageIds.some(id=>typeof id!=='string'||!id)||new Set(value.messageIds).size!==value.messageIds.length)throw new Error('invalid')
    if(initial){
      const project=await workflowRequest<{name?:unknown;project?:{tenantId?:{value?:unknown};localId?:unknown}}>(token,`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/summary`)
      if(version!==generation)return
      if(typeof project?.name!=='string'||!project.name.trim()||project.name.length>255||project.project?.tenantId?.value!==props.tenant||project.project?.localId!==props.project)throw new Error('invalid')
      projectName.value=project.name;description.value=value.text;initialDescription.value=value.text;available.value=true;error.value=''
    }
  } catch {if(version!==generation||(!initial&&(busy.value||pending.value||created.value)))return;clearSensitive();error.value='无法查看草稿，可能已过期、权限已变化或服务暂不可用。'}
  finally {if(version===generation)loading.value=false}
}
async function confirm():Promise<void>{
  if(busy.value||!available.value||created.value)return
  if(!pending.value){
    const normalized=title.value.trim()
    if(!normalized||normalized.length>255||new TextEncoder().encode(normalized).length>1020||description.value.length>16384||new TextEncoder().encode(description.value).length>65532){error.value='请填写有效的标题和工作说明。';return}
    pending.value={title:normalized,type:type.value,description:description.value}
  }
  const request=pending.value,version=generation,token=props.accessToken,path=base.value
  busy.value=true;error.value=''
  try {
    const response=await fetch(path+'/confirm',{method:'POST',headers:{Accept:'application/json',Authorization:`Bearer ${token}`,'Content-Type':'application/json'},body:JSON.stringify(request),cache:'no-store'})
    if(version!==generation)return
    if(!response.ok){if(response.status===401)emit('session-expired');if(response.status===400)pending.value=null;throw new Error('unavailable')}
    const result=await response.json() as {workItemId?:unknown}
    if(version!==generation)return
    if(typeof result?.workItemId!=='string'||!uuid.test(result.workItemId))throw new Error('invalid')
    created.value=result.workItemId;pending.value=null
  } catch {if(version===generation)error.value=pending.value?'创建结果尚未确认，请原样重试。':'内容不符合要求，请检查后重试。'}
  finally {if(version===generation)busy.value=false}
}
function reload(){generation++;clearSensitive();created.value='';loading.value=true;error.value='';void read(true)}
watch(()=>[props.accessToken,props.tenant,props.project,props.draftId],reload)
onMounted(()=>{window.addEventListener('beforeunload',beforeUnload);reload();timer=setInterval(()=>{if(document.visibilityState==='visible'&&available.value&&!busy.value&&!created.value)void read(false)},15000)})
onBeforeUnmount(()=>{generation++;window.removeEventListener('beforeunload',beforeUnload);if(timer)clearInterval(timer)})
</script>

<template>
  <main class="discussion-draft-view">
    <header class="discussion-draft-header"><span>讨论转工作项</span><button type="button" class="button button-secondary" :disabled="busy || !!pending" @click="close">返回工作空间</button></header>
    <section class="discussion-draft-card" aria-label="工作项草稿">
      <p v-if="loading" role="status">正在加载草稿…</p>
      <p v-if="error" class="workspace-alert" role="alert">{{error}}</p>
      <template v-if="available && !created">
        <p class="discussion-draft-project"><span>目标项目</span><strong :title="projectName">{{projectName}}</strong></p>
        <p class="workspace-meta">请检查从讨论带入的内容，再创建工作项。</p>
        <form class="discussion-draft-form" @submit.prevent="confirm">
          <label>工作项标题<input v-model="title" aria-label="工作项标题" maxlength="255" :disabled="busy || !!pending" /></label>
          <label>类型<select v-model="type" aria-label="类型" :disabled="busy || !!pending"><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
          <label>工作说明<textarea v-model="description" aria-label="工作说明" rows="7" maxlength="16384" :disabled="busy || !!pending" /></label>
          <p v-if="pending" class="workspace-meta">请勿刷新页面；重试会使用相同内容，避免重复创建。</p>
          <button class="button button-primary" type="submit" :disabled="busy || (!pending && !title.trim())">{{busy?'处理中…':pending?'重试确认':'创建工作项'}}</button>
        </form>
      </template>
      <div v-if="created" role="status"><p>工作项已创建。关联原讨论尚未完成。</p><div class="discussion-draft-actions"><a v-if="completionUrl" class="button button-primary" :href="completionUrl">关联并返回讨论</a><a :class="['button',completionUrl?'button-secondary':'button-primary']" :href="itemUrl">查看工作项</a></div><p v-if="!completionUrl" class="workspace-meta">关联入口暂不可用，请稍后返回消息工作空间处理。</p></div>
      <button v-if="!loading && !available && !created" class="button button-secondary" type="button" @click="reload">重新加载</button>
    </section>
  </main>
</template>
