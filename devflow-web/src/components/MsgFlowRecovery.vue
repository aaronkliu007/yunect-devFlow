<script setup lang="ts">
import { onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { WorkflowError,workflowRequest } from '../api/workflow'
import { clearMsgFlowRecovery,readMsgFlowRecovery,type MsgFlowRecovery } from '../msgFlowRecovery'
const props=defineProps<{accessToken:string;revision:number}>()
const emit=defineEmits<{ 'session-expired':[]; 'open-item':[value:{id:{value:string};project:{tenant:string;project:string;name:string}}] }>()
const record=ref<MsgFlowRecovery|null>(null),busy=ref(false),status=ref(''),found=ref<{id:{value:string};project:{tenant:string;project:string;name:string};title:string}|null>(null)
let generation=0
function refresh():void{generation++;record.value=readMsgFlowRecovery(props.accessToken);found.value=null;status.value='';busy.value=false}
function storageChanged(event:StorageEvent):void{if(event.storageArea===localStorage && (!event.key||event.key.startsWith('devflow:msgflow-handoff-recovery:v2:')))refresh()}
watch(()=>[props.accessToken,props.revision],refresh,{immediate:true});onMounted(()=>window.addEventListener('storage',storageChanged));onBeforeUnmount(()=>{generation++;window.removeEventListener('storage',storageChanged)})
async function check():Promise<void>{
 const item=record.value,token=props.accessToken;if(!item||!token||busy.value)return
 const current=++generation;busy.value=true;found.value=null;status.value='正在核对…'
 const stillCurrent=()=>current===generation&&token===props.accessToken&&JSON.stringify(readMsgFlowRecovery(token))===JSON.stringify(item)
 const base=`/api/v1/tenants/${encodeURIComponent(item.tenant)}/projects/${encodeURIComponent(item.project)}`
 try{
  const permissions=await workflowRequest<string[]>(token,`${base}/my-permissions`);if(!stillCurrent())return;if(!Array.isArray(permissions)||!permissions.includes('VIEW'))throw new WorkflowError(403)
  const summary=await workflowRequest<{name:unknown}>(token,`${base}/summary`);if(!stillCurrent())return;if(typeof summary?.name!=='string'||!summary.name.trim())throw new Error('invalid project')
  const work=await workflowRequest<{id:{value:string};project:{tenantId:{value:string};localId:string};title:string}>(token,`${base}/work-items/${encodeURIComponent(item.id)}`);if(!stillCurrent())return
  if(work?.id?.value!==item.id||work.project?.tenantId?.value!==item.tenant||work.project?.localId!==item.project||typeof work.title!=='string'||!work.title.trim())throw new Error('invalid work item')
  const currentPermissions=await workflowRequest<string[]>(token,`${base}/my-permissions`);if(!stillCurrent())return;if(!Array.isArray(currentPermissions)||!currentPermissions.includes('VIEW'))throw new WorkflowError(403)
  found.value={id:{value:item.id},project:{tenant:item.tenant,project:item.project,name:summary.name},title:work.title};status.value='工作项已找到，请检查讨论关联状态。'
 }catch(error){if(!stillCurrent())return;if(error instanceof WorkflowError&&error.status===401){emit('session-expired');status.value='登录已失效，请重新登录后核对。'}else if(error instanceof WorkflowError&&(error.status===403||error.status===404))status.value='工作项不存在或当前无权查看，请检查项目权限。';else status.value='暂时无法核对，请稍后重试。'}
 finally{if(current===generation)busy.value=false}
}
function remove():void{const item=record.value;if(!item||busy.value)return;if(!window.confirm('移除后将不能从这里核对该工作项。是否继续？'))return;if(clearMsgFlowRecovery(item,props.accessToken))refresh();else status.value='记录未能移除，请重试。'}
function open():void{if(!found.value||busy.value)return;emit('open-item',{id:found.value.id,project:found.value.project})}
</script>
<template><section v-if="record" class="content-panel msgflow-recovery" aria-label="交接结果核对"><p>上次交接的工作项结果尚待核对。</p><p v-if="status" role="status">{{ status }}</p><p v-if="found" :title="found.title">{{ found.title }}</p><div class="review-actions"><button class="button" :class="found ? 'button-secondary' : 'button-primary'" type="button" :disabled="busy || !accessToken" @click="check">{{ busy ? '正在核对…' : '核对工作项' }}</button><button v-if="found" class="button button-primary" type="button" :disabled="busy" @click="open">打开工作项</button><button class="button button-secondary" type="button" :disabled="busy" @click="remove">移除核对记录</button></div></section></template>
<style scoped>.msgflow-recovery { overflow-wrap:anywhere; min-width:0; }.msgflow-recovery .button:disabled { color:#526171;background:#e9edf2;border-color:#cbd6e0;opacity:1; }</style>
