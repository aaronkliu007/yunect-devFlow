<script setup lang="ts">
import { ref, watch } from 'vue'
import type { ProjectSelection } from '../types'
import { readMsgFlowRecovery,saveMsgFlowRecovery,clearMsgFlowRecovery } from '../msgFlowRecovery'
import { WorkflowError,workflowRequest } from '../api/workflow'
import { workItemLink } from '../objectLink'
import MsgFlowDiscussionSource from './MsgFlowDiscussionSource.vue'
const props=defineProps<{accessToken:string;selection:ProjectSelection|null;grant:{id:string;secret:string;mode?:'link'}}>()
const emit=defineEmits<{close:[];'choose-project':[];'session-expired':[];'open-item':[id:string];'recovery-changed':[locked:boolean]}>()
const text=ref(''),title=ref(''),type=ref<'TASK'|'DEFECT'>('TASK'),status=ref('请选择目标项目。'),busy=ref(false),ready=ref(false),created=ref(''),itemConfirmed=ref(false)
const mode=ref<'create'|'link'>(props.grant.mode==='link'?'link':'create'),keyword=ref(''),matches=ref<{id:{value:string};title:string;type:string;code:string}[]>([]),selected=ref(''),linkPending=ref(false)
const linked=ref(false),shareStatus=ref(''),shareLink=ref(''),shareFailed=ref(false)
const publication=ref<'idle'|'sending'|'sent'|'failed'>('idle')
const msgFlowOrigin=(import.meta.env.VITE_MSGFLOW_ORIGIN as string | undefined) ?? ''
let generation=0, pending:{grantId:string;secret:string;workItemId:string;title:string;type:string;description:string}|null=null
const base=()=>`/api/v1/tenants/${encodeURIComponent(props.selection!.tenant)}/projects/${encodeURIComponent(props.selection!.project)}/msgflow-discussions`
class RequestFailure extends Error { constructor(readonly status:number){super('request failed')} }
async function withDeadline<T>(action:(signal:AbortSignal)=>Promise<T>):Promise<T>{
 const controller=new AbortController();let timer:ReturnType<typeof setTimeout>|undefined
 try{return await Promise.race([action(controller.signal),new Promise<never>((_,reject)=>{timer=setTimeout(()=>{controller.abort();reject(new Error('request timed out'))},15000)})])}finally{if(timer!==undefined)clearTimeout(timer)}
}
async function request(path:string,body:unknown){return withDeadline(async signal=>{const response=await fetch(path,{method:'POST',cache:'no-store',signal,headers:{Authorization:`Bearer ${props.accessToken}`,'Content-Type':'application/json',Accept:'application/json'},body:JSON.stringify(body)});if(response.status===401)emit('session-expired');if(!response.ok)throw new RequestFailure(response.status);return response.json()})}
watch(()=>[props.selection?.tenant,props.selection?.project,props.accessToken,mode.value],async()=>{
 const current=++generation;ready.value=false;created.value='';itemConfirmed.value=false;linked.value=false;publication.value='idle';shareStatus.value='';shareLink.value='';shareFailed.value=false;pending=null;emit('recovery-changed',false);text.value='';title.value=''
 if(!props.selection){status.value='请选择目标项目。';return}
 busy.value=true;status.value='正在读取授权的讨论…'
 matches.value=[];selected.value='';keyword.value=''
 try{const draft=await request(base()+'/preview',{id:props.grant.id,secret:props.grant.secret,mode:mode.value}) as {editableText?:unknown};if(current!==generation)return;if(typeof draft.editableText!=='string')throw new Error('invalid');text.value=draft.editableText;ready.value=true;status.value=mode.value==='link'?'搜索并选择要关联的工作项。':'检查内容后创建工作项。'}catch{if(current===generation)status.value='无法读取讨论，请检查项目权限或重新发起交接。'}finally{if(current===generation)busy.value=false}
},{immediate:true})
defineExpose({canSwitchProject:()=>!busy.value && !pending && !linkPending.value && publication.value!=='sending'})
async function searchItems(){if(!props.selection||!keyword.value.trim()||busy.value||linkPending.value)return;const current=generation;busy.value=true;matches.value=[];selected.value='';status.value='正在搜索…'
 try{const basePath=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/work-items`;const page=await workflowRequest<{items:{id:{value:string};title:string;type:string}[];nextCursor?:string|null}>(props.accessToken,basePath+'/page?'+new URLSearchParams({keyword:keyword.value.trim(),limit:'25'}));if(current!==generation)return;
  const params=new URLSearchParams();page.items.forEach(item=>params.append('ids',item.id.value));const numbers=page.items.length?await workflowRequest<Record<string,number>>(props.accessToken,basePath+'/public-numbers?'+params):{};if(current!==generation)return;
  matches.value=page.items.map(item=>{const number=numbers[item.id.value];return {...item,code:typeof number==='number'&&Number.isSafeInteger(number)&&number>0?`${item.type==='DEFECT'?'BUG':'TASK'}-${String(number).padStart(5,'0')}`:item.id.value}});status.value=page.nextCursor?'结果较多，请输入更精确的编号或标题。':page.items.length?'选择要关联的工作项。':'没有找到匹配的工作项。'}catch(cause){if(current===generation){if(cause instanceof WorkflowError&&cause.status===401)emit('session-expired');status.value='搜索失败，请检查项目权限后重试。'}}finally{if(current===generation)busy.value=false}}
async function linkExisting(){if(!props.selection||!selected.value||busy.value)return;linkPending.value=true;emit('recovery-changed',true);busy.value=true;status.value='正在关联…';const current=generation
 try{const result=await request(base()+'/link-existing',{grantId:props.grant.id,secret:props.grant.secret,workItemId:selected.value}) as {workItemId?:string;state?:string};if(current!==generation)return;if(result.workItemId!==selected.value||!['LINKED','LINK_PENDING'].includes(result.state??''))throw new Error('invalid');if(result.state==='LINKED'){clearMsgFlowRecovery({tenant:props.selection!.tenant,project:props.selection!.project,id:selected.value},props.accessToken);created.value=selected.value;linked.value=true;ready.value=false;linkPending.value=false;emit('recovery-changed',false);status.value='已关联原讨论。';void publishResult()}else status.value='关联尚未完成，请重试。'}catch(cause){if(current===generation){if(cause instanceof RequestFailure&&cause.status===409){linkPending.value=false;emit('recovery-changed',false);status.value='该工作项已关联其他讨论，请选择其他工作项。'}else status.value='关联结果未确认，请重试或核对工作项。'}}finally{if(current===generation)busy.value=false}}
async function publishResult(){
 if(!linked.value||!props.selection||!created.value||publication.value==='sending')return
 const current=generation;publication.value='sending'
 try{await withDeadline(async signal=>{const response=await fetch(base()+'/publish',{method:'POST',cache:'no-store',signal,headers:{Authorization:`Bearer ${props.accessToken}`,'Content-Type':'application/json'},body:JSON.stringify({grantId:props.grant.id,secret:props.grant.secret,workItemId:created.value})});if(response.status===401)emit('session-expired');if(response.status!==204)throw new Error('publication unavailable')});if(current===generation)publication.value='sent'}catch{if(current===generation)publication.value='failed'}
}
async function copyWorkItem(){if(!linked.value||!props.selection||!created.value)return;const current=generation;shareLink.value='';shareFailed.value=false;shareStatus.value='';try{const url=workItemLink(`${window.location.origin}${window.location.pathname}`,props.selection.tenant,props.selection.project,created.value);shareLink.value=url;await navigator.clipboard.writeText(url);if(current===generation)shareStatus.value='工作项链接已复制，可粘贴到聊天。'}catch{if(current!==generation)return;shareFailed.value=!!shareLink.value;shareStatus.value=shareLink.value?'请复制显示的工作项链接。':'工作项链接暂不可用。'}}
function abandonLink(){if(!linkPending.value||busy.value||!window.confirm('关联结果可能已生效，请先核对工作项。是否放弃重试？'))return;linkPending.value=false;ready.value=false;created.value=selected.value;emit('recovery-changed',false);status.value='请打开工作项核对关联结果。'}
function abandonRetry():void {
 if(!pending||busy.value)return
 if(!window.confirm('工作项可能已经创建。放弃重试后请先核对工作项，避免重复创建。是否继续？'))return
 const confirmed=itemConfirmed.value;created.value=pending.workItemId;pending=null;ready.value=false;emit('recovery-changed',false)
 status.value=confirmed?'工作项已创建，原讨论尚未关联。':'未确认工作项是否创建，可先核对后再重新操作。'
}
async function confirm(){if(!ready.value||busy.value||!props.selection||!title.value.trim())return
 if(!pending){
  const request={grantId:props.grant.id,secret:props.grant.secret,workItemId:crypto.randomUUID(),title:title.value.trim(),type:type.value,description:text.value}
  const locator={tenant:props.selection.tenant,project:props.selection.project,id:request.workItemId}
  if(!saveMsgFlowRecovery(locator,props.accessToken)){
   if(readMsgFlowRecovery(props.accessToken)){status.value='请先核对或移除上一次交接的记录。';return}
   if(!window.confirm('浏览器无法保存核对入口，关闭或刷新后可能无法核对本次结果。是否继续？'))return
  }
  pending=request;emit('recovery-changed',true)
 }
 busy.value=true;status.value='正在创建…';const current=generation
 try{const result=await request(base()+'/confirm',pending) as {workItemId?:string;state?:string};if(current!==generation)return;if(result.workItemId!==pending.workItemId||!['LINKED','CREATED_PENDING'].includes(result.state??''))throw new Error('invalid');created.value=result.workItemId;itemConfirmed.value=true;status.value=result.state==='LINKED'?'工作项已创建并关联原讨论。':'工作项已创建，关联尚未完成，请重试。';if(result.state==='LINKED'){linked.value=true;clearMsgFlowRecovery({tenant:props.selection!.tenant,project:props.selection!.project,id:pending.workItemId},props.accessToken);ready.value=false;pending=null;emit('recovery-changed',false);void publishResult()}}catch(cause){if(current===generation){if(cause instanceof RequestFailure&&cause.status===400)status.value='交接内容或目标无效，请先核对工作项是否已创建。';else if(cause instanceof RequestFailure&&cause.status===404)status.value='讨论授权已失效或不可访问，请先核对工作项是否已创建。';else if(cause instanceof RequestFailure&&cause.status===403)status.value='项目权限已变化，请先核对工作项是否已创建。';else if(cause instanceof RequestFailure&&cause.status===409)status.value='工作项或讨论关联发生冲突，请先核对已有工作项。';else status.value='结果未确认，请保持内容不变并重试。'}}finally{if(current===generation)busy.value=false}
}
</script>
<template><section class="content-panel msgflow-import" aria-label="来自 msgFlow 的讨论"><div class="section-heading"><h2>交接讨论</h2><button class="button button-secondary" type="button" :disabled="busy || !!pending || linkPending || publication === 'sending'" @click="emit('close')">关闭</button></div><p role="status">{{ status }}</p><button v-if="!selection" class="button button-primary" type="button" @click="emit('choose-project')">选择项目</button><div v-else class="workspace-form"><template v-if="!linked"><label>处理方式<select v-model="mode" :disabled="busy || !!pending || linkPending"><option value="create" :disabled="grant.mode==='link'">创建工作项</option><option value="link">关联已有工作项</option></select></label><template v-if="mode==='link'"><label>编号或标题<input v-model="keyword" maxlength="120" :disabled="busy || linkPending || !ready" @keyup.enter="searchItems"></label><button class="button button-secondary" type="button" :disabled="busy || linkPending || !ready || !keyword.trim()" @click="searchItems">搜索</button><label v-if="matches.length">选择工作项<select v-model="selected" :disabled="busy || linkPending"><option value="">请选择</option><option v-for="item in matches" :key="item.id.value" :value="item.id.value">{{ item.code }} · {{ item.title }}</option></select></label><button v-if="ready" class="button button-primary" type="button" :disabled="busy || !selected" @click="linkExisting">{{ linkPending ? '重试关联' : '关联讨论' }}</button><button v-if="linkPending && !busy" class="button button-secondary" type="button" @click="abandonLink">放弃重试</button><button v-if="created && !ready" class="button button-primary" type="button" @click="emit('open-item',created)">打开工作项</button></template><template v-else><label>标题<input v-model="title" maxlength="255" :disabled="busy || !!pending || !ready"></label><label>类型<select v-model="type" :disabled="busy || !!pending || !ready"><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label><label>内容<textarea v-model="text" rows="8" maxlength="16384" :disabled="busy || !!pending || !ready"></textarea></label><button v-if="ready" class="button button-primary" type="button" :disabled="busy || !title.trim()" @click="confirm">{{ pending ? '重试创建或关联' : '创建工作项' }}</button><button v-if="pending && !busy" class="button button-secondary" type="button" @click="abandonRetry">放弃重试</button><button v-if="created && !ready" class="button button-primary" type="button" @click="emit('open-item',created)">{{ itemConfirmed ? '打开工作项' : '核对工作项' }}</button><p v-if="created">工作项编号：{{ created }}</p></template></template><p v-if="linked && mode === 'create'"><strong>{{ title }}</strong></p><div v-if="linked && created" class="review-actions"><button class="button button-primary" type="button" :disabled="publication === 'sending'" @click="emit('open-item',created)">打开工作项</button><button class="button button-secondary" type="button" @click="copyWorkItem">复制工作项链接</button><MsgFlowDiscussionSource :origin="msgFlowOrigin" :access-token="accessToken" :tenant="selection.tenant" :project="selection.project" :work-item-id="created" @session-expired="emit('session-expired')" /></div><p v-if="publication !== 'idle'" class="workspace-meta" role="status">{{ publication === 'sending' ? '正在发送到原讨论…' : publication === 'sent' ? '已发送到原讨论。' : '工作项已关联，发送结果未确认。' }}</p><button v-if="publication === 'failed'" class="button button-secondary" type="button" @click="publishResult">重试发送</button><p v-if="shareStatus" class="workspace-meta" role="status">{{ shareStatus }}</p><label v-if="shareFailed">工作项链接<input :value="shareLink" aria-label="工作项链接" readonly @focus="($event.target as HTMLInputElement).select()"></label></div></section></template>

<style scoped>
.msgflow-import { min-width: 0; overflow-wrap: anywhere; }
.msgflow-import .section-heading { align-items: center; }
.msgflow-import .section-heading h2 { margin: 0; font-size: 1.05rem; }
.msgflow-import .workspace-form > .button { justify-self: start; }
.msgflow-import .button:disabled { color: #526171; background: #e9edf2; border-color: #cbd6e0; opacity: 1; }
</style>
