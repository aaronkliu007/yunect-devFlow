<script setup lang="ts">
import { onBeforeUnmount,ref,watch } from 'vue'
const props=defineProps<{origin:string;accessToken:string;tenant:string;project:string;workItemId:string}>()
const emit=defineEmits<{ 'session-expired':[] }>()
const link=ref(''),error=ref('');let generation=0,controller:AbortController|null=null
const valid=(value:unknown):value is string=>typeof value==='string'&&value.trim().length>0&&value.length<=128&&!/[\u0000-\u001f\u007f]/.test(value)
async function load():Promise<void>{
  const current=++generation;controller?.abort();controller=new AbortController();link.value='';error.value=''
  try{
    if(!props.accessToken||!valid(props.tenant)||!valid(props.project))return
    const path=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/msgflow-discussions/${encodeURIComponent(props.workItemId)}/source`
    const response=await fetch(path,{headers:{Accept:'application/json',Authorization:`Bearer ${props.accessToken}`},cache:'no-store',signal:controller.signal});if(current!==generation)return
    if(response.status===401){emit('session-expired');return}if(response.status===403||response.status===404)return;if(!response.ok)throw new Error('unavailable')
    const source=await response.json() as {conversationId?:unknown;messageIds?:unknown;publicOrigin?:unknown};if(current!==generation)return
    if(!valid(source.conversationId)||!Array.isArray(source.messageIds)||!source.messageIds.length||source.messageIds.length>20||source.messageIds.some(value=>!valid(value))||new Set(source.messageIds).size!==source.messageIds.length)throw new Error('invalid source')
    const destination=source.publicOrigin==null?props.origin:source.publicOrigin;if(destination==='')return;if(typeof destination!=='string')throw new Error('invalid origin')
    const origin=new URL(destination),local=['localhost','127.0.0.1','[::1]'].includes(origin.hostname.toLowerCase())
    if(!(origin.protocol==='https:'||local&&origin.protocol==='http:')||origin.username||origin.password||origin.pathname!=='/'||origin.search||origin.hash)throw new Error('invalid origin')
    const params=new URLSearchParams({conversation:source.conversationId});for(const id of source.messageIds as string[])params.append('message',id)
    origin.hash=`/conversation-source?${params}`;link.value=origin.toString()
  }catch(cause){if(current!==generation||cause instanceof DOMException&&cause.name==='AbortError')return;error.value='关联讨论暂不可用。'}
}
watch(()=>[props.origin,props.accessToken,props.tenant,props.project,props.workItemId],()=>{void load()},{immediate:true})
onBeforeUnmount(()=>{generation++;controller?.abort()})
</script>
<template><a v-if="link" class="button button-secondary" :href="link" target="_blank" rel="noopener noreferrer">查看关联讨论</a><span v-else-if="error" class="workspace-meta" role="status">{{ error }}</span></template>
