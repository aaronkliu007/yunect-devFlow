<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Summary={total:number;todo:number;inProgress:number;blocked:number;readyForTest:number;done:number;unknown:number;older:number;current:number;newer:number;unknownVersion:number}
type Status='TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE'
const props=defineProps<{accessToken:string;selection:ProjectSelection;requirementId:string;version:number;active:boolean;filterEnabled?:boolean;filterDisabled?:boolean;selected?:Status|null}>()
const emit=defineEmits<{'access-denied':[status:number];filter:[status:Status|null]}>()
const summary=ref<Summary|null>(null),busy=ref(false),error=ref('');let generation=0
async function load(){
 if(!props.active||!props.accessToken||!props.requirementId)return
 const seq=++generation,token=props.accessToken,root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
 busy.value=true;summary.value=null;error.value=''
 try{const value=await workflowRequest<Summary>(token,`${root}/requirements/${encodeURIComponent(props.requirementId)}/work-items/summary?version=${props.version}`);if(seq!==generation)return
  const fields=['total','todo','inProgress','blocked','readyForTest','done','unknown','older','current','newer','unknownVersion'] as const
  if(!value||!fields.every(k=>Number.isSafeInteger(value[k])&&value[k]>=0)||value.todo+value.inProgress+value.blocked+value.readyForTest+value.done+value.unknown!==value.total||value.older+value.current+value.newer+value.unknownVersion!==value.total)throw Error('invalid summary')
  summary.value=value
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&[401,403].includes(cause.status))emit('access-denied',cause.status);else error.value='工作项进展暂不可用。'}finally{if(seq===generation)busy.value=false}
}
defineExpose({load})
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.requirementId,props.version],()=>{generation++;summary.value=null;busy.value=false;error.value='';void load()},{immediate:true})
onBeforeUnmount(()=>{generation++})
</script>
<template><div class="work-summary" aria-label="需求工作项进展"><template v-if="summary"><button v-if="filterEnabled" type="button" class="summary-filter" :disabled="filterDisabled" :aria-pressed="selected===null" @click="emit('filter',null)">关联 {{summary.total}}</button><span v-else>关联 {{summary.total}}</span><template v-for="entry in [{status:'TODO',label:'待处理',count:summary.todo},{status:'IN_PROGRESS',label:'进行中',count:summary.inProgress},{status:'BLOCKED',label:'阻塞',count:summary.blocked},{status:'READY_FOR_TEST',label:'待复测',count:summary.readyForTest},{status:'DONE',label:'已完成',count:summary.done}] as {status:Status;label:string;count:number}[]" :key="entry.status"><button v-if="filterEnabled && entry.count" type="button" class="summary-filter" :disabled="filterDisabled" :aria-pressed="selected===entry.status" @click="emit('filter',entry.status)">{{entry.label}} {{entry.count}}</button><span v-else-if="entry.count || entry.status!=='BLOCKED'">{{entry.label}} {{entry.count}}</span></template><span v-if="summary.unknown">状态待核对 {{summary.unknown}}</span><span v-if="summary.older || summary.newer || summary.unknownVersion">关联版本：当前 {{summary.current}} · 较早 {{summary.older}} · 较新 {{summary.newer}}<template v-if="summary.unknownVersion"> · 未知 {{summary.unknownVersion}}</template></span></template><span v-if="busy" role="status">正在读取工作项进展…</span><span v-if="error" role="status">{{error}} <button type="button" class="button button-secondary" @click="load">重试</button></span></div></template>
<style scoped>.work-summary{display:flex;align-items:center;gap:8px 16px;flex-wrap:wrap;color:#536781;font-size:13px;margin:8px 0}.work-summary:empty{display:none}.summary-filter{border:0;padding:0;background:none;color:#286be5;font:inherit;cursor:pointer}.summary-filter:disabled{opacity:.5;cursor:not-allowed}.summary-filter:focus-visible{outline:2px solid #286be5;outline-offset:3px}</style>
