<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
const props=defineProps<{accessToken:string;selection:ProjectSelection;kind:'REQ'|'TASK'|'BUG'|'CASE';objectId:string}>()
const emit=defineEmits<{ 'access-denied':[status:number] }>()
const value=ref<number|null>(null),error=ref(false),copyStatus=ref('');let generation=0
const code=computed(()=>value.value===null?'':`${props.kind}-${String(value.value).padStart(5,'0')}`)
async function copy():Promise<void>{const current=code.value,seq=generation;if(!current)return;try{await navigator.clipboard.writeText(current);if(seq===generation)copyStatus.value='编号已复制'}catch{if(seq===generation)copyStatus.value='无法自动复制，请选择编号手动复制'}}
async function load():Promise<void>{const seq=++generation;value.value=null;error.value=false;copyStatus.value='';const resource=props.kind==='REQ'?'requirements':props.kind==='CASE'?'test-cases':'work-items';const base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`;try{const n=await workflowRequest<number>(props.accessToken,`${base}/${resource}/${encodeURIComponent(props.objectId)}/public-number`);if(seq!==generation)return;if(!Number.isSafeInteger(n)||n<1)throw new Error('invalid number');value.value=n}catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&[401,403].includes(e.status))emit('access-denied',e.status);else error.value=true}}
watch(()=>[props.accessToken,props.selection.tenant,props.selection.project,props.kind,props.objectId],()=>void load(),{immediate:true})
onBeforeUnmount(()=>generation++)
</script>
<template><span v-if="code" class="object-number"><span :aria-label="`编号 ${code}`">{{code}}</span> <button type="button" class="record-title-button" :aria-label="`复制编号 ${code}`" @click="copy">复制</button><span v-if="copyStatus" role="status" class="workspace-meta"> · {{copyStatus}}</span></span><button v-else-if="error" type="button" class="record-title-button" @click="load">重试编号</button></template>
