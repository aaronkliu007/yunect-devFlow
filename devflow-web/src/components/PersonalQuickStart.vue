<script setup lang="ts">
import {nextTick,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import {recoveryIdentity} from '../recoveryIdentity'
import type {PortfolioItem} from '../api/personalPortfolio'

const props=defineProps<{accessToken:string;item:PortfolioItem;blocked:boolean;workflowEnabled:boolean}>()
const emit=defineEmits<{changed:[];'session-expired':[]}>()
type QuickStatus = 'IN_PROGRESS' | 'DONE'
const busy=ref(false),message=ref(''),pending=ref<{expectedVersion:number;status:QuickStatus;requestId:string;reason?:string}|null>(null),storageWarning=ref(false),resumeOpen=ref(false),resumeReason=ref('')
const resumeInput=ref<HTMLTextAreaElement|null>(null),draftWarning=ref(false),conflictReason=ref('')
function draftKey():string|null{const identity=recoveryIdentity(props.accessToken);return identity?`devflow:resume-draft:${JSON.stringify([identity.issuer,identity.subject,props.item.project.tenant,props.item.project.project,props.item.id.value])}`:null}
function readDraft():string|null{try{const key=draftKey();if(!key)return null;const value=sessionStorage.getItem(key);return value && value.length<=1000 ? value : null}catch{return null}}
function clearDraft():void{try{const key=draftKey();if(key)sessionStorage.removeItem(key)}catch{/* Existing request remains authoritative. */}draftWarning.value=false}
function persistDraft(value:string):void{try{const key=draftKey();if(!key)throw Error();if(value)sessionStorage.setItem(key,value);else sessionStorage.removeItem(key);draftWarning.value=false}catch{draftWarning.value=true}}
function saveDraft(event:Event):void{persistDraft((event.target as HTMLTextAreaElement).value)}
function showResume():void{resumeOpen.value=true;void nextTick(()=>resumeInput.value?.focus())}
async function openResume():Promise<void>{
 if(busy.value||props.blocked)return
 const savedPending=pending.value;const draft=savedPending?.reason ?? readDraft();if(!draft){showResume();return}
 const seq=generation,token=props.accessToken,item=props.item,identity=recoveryIdentity(token);if(!identity){message.value='无法确认当前用户，请打开工作项处理。';return}
 const base=`/api/v1/tenants/${encodeURIComponent(item.project.tenant)}/projects/${encodeURIComponent(item.project.project)}`;busy.value=true;message.value=''
 try{const [permissions,current]=await Promise.all([workflowRequest<string[]>(token,`${base}/my-permissions`),workflowRequest<{status:string;type:string;assigneeIssuer:string|null;assigneeSubject:string|null}>(token,`${base}/work-items/${encodeURIComponent(item.id.value)}`)])
  if(seq!==generation)return;if(!permissions.includes('UPDATE_WORK_ITEM')||current.assigneeIssuer!==identity.issuer||current.assigneeSubject!==identity.subject||(current.status!=='BLOCKED' && (!savedPending || current.status!==savedPending.status))||current.type!==item.type){message.value='权限或处理人已变化，请刷新工作台。';return}
  if(savedPending ? pending.value?.requestId!==savedPending.requestId : readDraft()!==draft){message.value='恢复说明已变化，请重新打开。';return}resumeReason.value=draft;showResume()
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&cause.status===401)emit('session-expired');else message.value=cause instanceof WorkflowError&&cause.status===403?'权限或处理人已变化，请刷新工作台。':'暂时无法核对恢复说明，请重试。'}finally{if(seq===generation)busy.value=false}
}
function targetStatus():QuickStatus|null{if((props.item.status==='TODO'||props.item.status==='BLOCKED')&&(props.item.type==='TASK'||props.item.type==='DEFECT'))return 'IN_PROGRESS';if(props.item.status==='IN_PROGRESS'&&props.item.type==='TASK')return 'DONE';return null}
function actionLabel():string{return pending.value?.reason||props.item.status==='BLOCKED'?'恢复处理':(pending.value?.status ?? targetStatus())==='DONE'?'完成任务':'开始处理'}
let generation=0
function storageKey():string|null{const identity=recoveryIdentity(props.accessToken);return identity?`devflow.quick-status.v2:${JSON.stringify([identity.issuer,identity.subject,props.item.project.tenant,props.item.project.project,props.item.id.value])}`:null}
function legacyStorageKey():string|null{const identity=recoveryIdentity(props.accessToken);return identity?`devflow.quick-status.v1:${JSON.stringify([identity.issuer,identity.subject,props.item.project.tenant,props.item.project.project])}`:null}
function stored():{itemId:string;request:{expectedVersion:number;status:string;requestId:string;reason?:string}}|null{const key=storageKey(),legacy=legacyStorageKey();if(!key)return null;try{for(const k of [key,legacy]){if(!k)continue;const value=JSON.parse(sessionStorage.getItem(k)||'null');if(value?.itemId===props.item.id.value&&value.request&&typeof value.request.requestId==='string')return value}return null}catch{return null}}
function clearStored(requestId:string):void{try{for(const key of [storageKey(),legacyStorageKey()]){if(!key)continue;const value=JSON.parse(sessionStorage.getItem(key)||'null');if(value?.request?.requestId===requestId)sessionStorage.removeItem(key)}}catch{/* current request remains resolved */}}
function restore():void{const value=stored(),request=value?.request;if(value?.itemId===props.item.id.value&&request&&['IN_PROGRESS','DONE'].includes(request.status)&&Number.isSafeInteger(request.expectedVersion)&&request.expectedVersion>0&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(request.requestId)&&(request.reason===undefined || typeof request.reason==='string' && !!request.reason.trim() && request.reason.length<=1000)){pending.value={expectedVersion:request.expectedVersion,status:request.status as QuickStatus,requestId:request.requestId,...(request.reason?{reason:request.reason}:{})};message.value='操作结果未确认，请重试。'}}
watch(()=>[props.accessToken,props.item.project.tenant,props.item.project.project,props.item.id.value,props.item.status,props.item.type],()=>{generation++;pending.value=null;busy.value=false;message.value='';conflictReason.value='';storageWarning.value=false;resumeOpen.value=false;resumeReason.value='';draftWarning.value=false;restore()},{immediate:true})
async function start():Promise<void>{
 if(busy.value||props.blocked)return
 const seq=generation,token=props.accessToken,item=props.item,identity=recoveryIdentity(token),target=targetStatus()
 if((!target && !pending.value) || (item.status==='BLOCKED' && !pending.value && !resumeReason.value.trim()))return
 const base=`/api/v1/tenants/${encodeURIComponent(item.project.tenant)}/projects/${encodeURIComponent(item.project.project)}`
 if(!identity){message.value='无法确认当前用户，请打开工作项处理。';return}
 busy.value=true;message.value=''
 try{
  {
   const prior=stored();if(prior&&(!pending.value||prior.request.requestId!==pending.value.requestId)){
    if(stored()){message.value='该项目有待确认的状态操作，请先打开工作项处理。';return}
   }
   const [permissions,current]=await Promise.all([workflowRequest<string[]>(token,`${base}/my-permissions`),workflowRequest<{version:number;status:string;type:string;assigneeIssuer:string|null;assigneeSubject:string|null}>(token,`${base}/work-items/${encodeURIComponent(item.id.value)}`)])
   if(seq!==generation)return
   if(!permissions.includes('UPDATE_WORK_ITEM')||current.assigneeIssuer!==identity.issuer||current.assigneeSubject!==identity.subject){message.value='权限或处理人已变化，请刷新工作台。';return}
   if(pending.value){await workflowRequest(token,`${base}/work-items/${encodeURIComponent(item.id.value)}/status`,'PATCH',pending.value);if(seq!==generation)return;clearStored(pending.value.requestId);clearDraft();pending.value=null;emit('changed');return}
   if(current.status!==item.status||!Number.isSafeInteger(current.version)||current.version<1||current.type!==item.type){message.value='工作项状态已变化，请刷新工作台。';return}
   if(props.workflowEnabled){const rules=await workflowRequest<{edges:{from:string;to:string}[]}>(token,`${base}/work-item-workflows/${current.type}`);if(seq!==generation)return;if(!Array.isArray(rules.edges)||!rules.edges.some(edge=>edge.from===item.status&&edge.to===target)){message.value=`当前流程不允许${actionLabel()}，请打开工作项查看。`;return}}
   if(!pending.value && target){if(stored()){message.value='该项目有待确认的状态操作，请先打开工作项处理。';return}pending.value={expectedVersion:current.version,status:target,requestId:crypto.randomUUID(),...(item.status==='BLOCKED'?{reason:resumeReason.value.trim()}:{})};try{const key=storageKey();if(!key)throw Error();sessionStorage.setItem(key,JSON.stringify({itemId:item.id.value,request:pending.value}));if(item.status==='BLOCKED')clearDraft();storageWarning.value=false}catch{storageWarning.value=true}}
  }
  const request=pending.value;if(!request)return
  await workflowRequest(token,`${base}/work-items/${encodeURIComponent(item.id.value)}/status`,'PATCH',request)
  if(seq!==generation)return
  clearStored(request.requestId);clearDraft();pending.value=null;emit('changed')
}catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&cause.status===401){emit('session-expired')}else if(cause instanceof WorkflowError&&[400,403,409].includes(cause.status)){if(pending.value){if(pending.value.reason){persistDraft(pending.value.reason);if(cause.status===409)conflictReason.value=pending.value.reason}clearStored(pending.value.requestId)}pending.value=null;message.value='工作项状态或权限已变化，请刷新后重试。'}else message.value=pending.value?'操作结果未确认，请重试。':'暂时无法检查工作项，请重试。'}finally{if(seq===generation)busy.value=false}
}
</script>
<template><span v-if="targetStatus() || pending || conflictReason" class="personal-quick-start"><button v-if="(targetStatus() || pending) && item.status!=='BLOCKED'" class="button button-secondary" type="button" :disabled="blocked || busy" :aria-label="`${pending ? '重试' : ''}${actionLabel()} ${item.title}`" @click="start">{{busy?'处理中…':pending?'确认上次操作':actionLabel()}}</button><button v-else-if="!resumeOpen" class="button button-secondary" type="button" :disabled="blocked || busy" :aria-label="`恢复处理 ${item.title}`" @click="openResume">恢复处理</button><span v-if="item.status==='BLOCKED' && resumeOpen" class="personal-resume"><label>恢复说明<textarea ref="resumeInput" v-model="resumeReason" aria-label="恢复说明" @input="saveDraft" maxlength="1000" rows="2" :disabled="blocked || busy || !!pending" /></label><button class="button button-primary" type="button" :disabled="blocked || busy || !resumeReason.trim()" @click="start">{{busy?'处理中…':pending?'重试恢复':'确认恢复'}}</button><button class="button button-secondary" type="button" :disabled="busy || !!pending" @click="clearDraft();resumeOpen=false;resumeReason=''">取消</button></span><span v-if="conflictReason" class="workspace-alert">未提交的恢复说明：{{conflictReason}}</span><span v-if="message" class="workspace-alert" role="status">{{message}}</span><span v-if="draftWarning && resumeReason" class="workspace-alert" role="status">浏览器无法保存说明，请在离开前提交或复制。</span><span v-if="storageWarning && pending" class="workspace-alert" role="status">浏览器无法保存重试信息，请在离开前重试。</span></span></template>
<style scoped>.personal-quick-start{display:inline-flex;align-items:center;flex-wrap:wrap;gap:4px;min-width:0}.personal-resume{display:flex;align-items:end;flex-wrap:wrap;gap:4px;min-width:0}.personal-resume label{display:flex;flex-direction:column;gap:4px;min-width:0}.personal-resume textarea{width:14rem;max-width:100%;min-height:3rem;padding:.5rem;border:1px solid #cbd6e0;border-radius:6px;color:var(--ink-900);background:#fff;font:inherit;resize:vertical}.personal-resume textarea:disabled{color:#68798a;background:#f2f5f8}.personal-quick-start .workspace-alert{max-width:18rem;overflow-wrap:anywhere}</style>
