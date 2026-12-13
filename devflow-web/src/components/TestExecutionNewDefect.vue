<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
import {recoveryIdentity} from '../recoveryIdentity'

type Severity='CRITICAL'|'MAJOR'|'NORMAL'|'MINOR'
type Detail={description:string;reproduction:string;expected:string;actual:string}
type Intent={defectId:string;requestId:string;title:string;details?:Detail;detailsDone?:boolean;atomic?:boolean;severity?:Severity}
const props=defineProps<{accessToken:string;selection:ProjectSelection;caseId:string;executionId:string;initialSeverityEnabled?:boolean;caseVersion?:number|null;testContext?:{version:number;steps:string;expected:string}|null}>()
const emit=defineEmits<{created:[id:string];check:[id:string];'dirty-change':[dirty:boolean];'session-expired':[];'access-denied':[status:number]}>()
const base=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`)
const execution=computed(()=>`${base.value}/test-cases/${encodeURIComponent(props.caseId)}/executions/${encodeURIComponent(props.executionId)}`)
const severity=ref<Severity|''>('');const title=ref(''),reproduction=ref(''),expected=ref(''),actual=ref(''),pending=ref<Intent|null>(null),stored=ref<Intent|null>(null),busy=ref(false),error=ref(''),warning=ref(false),sessionLost=ref(false),verifiedDefect=ref(false),detailConflict=ref(false),confirmExisting=ref(false);let generation=0
const dirty=computed(()=>busy.value || !!pending.value || !!title.value.trim() || !!reproduction.value || !!expected.value || !!actual.value || !!severity.value)
watch(dirty,value=>emit('dirty-change',value),{immediate:true})
function draftSnapshot():string{return pending.value ? JSON.stringify({caseId:props.caseId,executionId:props.executionId,...pending.value},null,2) : dirty.value ? JSON.stringify({caseId:props.caseId,executionId:props.executionId,title:title.value,severity:severity.value,reproduction:reproduction.value,expected:expected.value,actual:actual.value},null,2) : ''}
defineExpose({draftSnapshot})
function key():string|null{const identity=recoveryIdentity(props.accessToken);return identity ? `devflow:test-defect-create:${JSON.stringify([identity.issuer,identity.subject,props.selection.tenant,props.selection.project,props.caseId,props.executionId])}` : null}
function read(k:string|null):Intent|null{if(!k)return null;try{const v=JSON.parse(sessionStorage.getItem(k)||'null') as Intent|null;const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;return v && uuid.test(v.defectId) && uuid.test(v.requestId) && typeof v.title==='string' && !!v.title.trim() && v.title.length<=255 && (v.details===undefined || (v.details && ['description','reproduction','expected','actual'].every(x=>typeof v.details?.[x as keyof Detail]==='string' && v.details[x as keyof Detail].length<=10000))) && (v.severity===undefined || ['CRITICAL','MAJOR','NORMAL','MINOR'].includes(v.severity)) && (v.detailsDone===undefined || typeof v.detailsDone==='boolean') && (v.atomic===undefined || (v.atomic===true && !!v.details)) ? v:null}catch{return null}}
function write(k:string|null,value:Intent):boolean{if(!k)return false;try{const raw=sessionStorage.getItem(k),previous=read(k);if(raw && (!previous || previous.defectId!==value.defectId || previous.requestId!==value.requestId || previous.title!==value.title || JSON.stringify(previous.details)!==JSON.stringify(value.details) || previous.atomic!==value.atomic || previous.severity!==value.severity))return false;sessionStorage.setItem(k,JSON.stringify(value));return true}catch{return false}}
function remove(k:string|null,value:Intent):boolean{if(!k)return true;try{const raw=sessionStorage.getItem(k),previous=read(k);if(raw && (!previous || previous.defectId!==value.defectId || previous.requestId!==value.requestId))return false;sessionStorage.removeItem(k);return true}catch{return false}}
async function authorize(token:string,root:string,target:string,seq:number,needsUpdate=false):Promise<boolean>{const check=async()=>{const permissions=await workflowRequest<string[]>(token,`${root}/my-permissions`);if(seq!==generation || token!==props.accessToken || target!==execution.value)return false;if(!Array.isArray(permissions) || !['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM',...(needsUpdate?['UPDATE_WORK_ITEM']:[])].every(x=>permissions.includes(x)))throw new WorkflowError(403);return true};if(!await check())return false;const record=await workflowRequest<{id:string}>(token,target);if(seq!==generation || token!==props.accessToken || target!==execution.value)return false;if(record?.id!==props.executionId)throw new Error('执行记录不匹配，请重新打开。');return check()}
function fail(e:unknown){if(e instanceof WorkflowError && [401,403].includes(e.status) && stored.value && !warning.value){pending.value=null;title.value='';reproduction.value='';expected.value='';actual.value=''}if(e instanceof WorkflowError && e.status===401){if(warning.value && pending.value)sessionLost.value=true;else emit('session-expired')}error.value=e instanceof Error?e.message:'操作暂不可用，请稍后重试。'}
async function restore():Promise<void>{if(busy.value || !stored.value)return;const seq=generation,token=props.accessToken,root=base.value,target=execution.value,intent=stored.value;busy.value=true;error.value='';try{if(!await authorize(token,root,target,seq,!!intent.details && !intent.detailsDone && !intent.atomic))return;pending.value=intent;title.value=intent.title;severity.value=intent.severity??'';reproduction.value=intent.details?.reproduction ?? '';expected.value=intent.details?.expected ?? '';actual.value=intent.details?.actual ?? '';warning.value=false}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}}
async function submit():Promise<void>{
 if(busy.value || !title.value.trim() || title.value.length>255)return
 if((pending.value?.severity || severity.value) && !props.initialSeverityEnabled){error.value='当前服务不支持创建时设置严重程度，请恢复服务后重试。';return}
 const seq=generation,token=props.accessToken,root=base.value,target=execution.value,k=key();const current=()=>seq===generation && token===props.accessToken && target===execution.value
 let intent=pending.value
 if(!intent){if(stored.value){error.value='请先恢复当前执行中未确认的缺陷。';return}verifiedDefect.value=false;const details:Detail={description:'',reproduction:reproduction.value,expected:expected.value,actual:actual.value};intent={defectId:crypto.randomUUID(),requestId:crypto.randomUUID(),title:title.value.trim(),...(Object.values(details).some(x=>x.trim()) || severity.value ? {details,atomic:true}: {}),...(severity.value?{severity:severity.value}:{})};pending.value=intent;title.value=intent.title}
 warning.value=!write(k,intent);if(!warning.value)stored.value=intent;busy.value=true;error.value='';detailConflict.value=false;confirmExisting.value=false
 try{
  if(!await authorize(token,root,target,seq,!!intent.details && !intent.detailsDone && !intent.atomic))return
  const item=await workflowRequest<{id:{value:string};type:string}>(token,intent.atomic?`${root}/work-items/with-details`:`${root}/work-items`,'POST',intent.atomic?{id:intent.defectId,title:intent.title,...intent.details,...(intent.severity?{severity:intent.severity}:{})}:{id:intent.defectId,title:intent.title,type:'DEFECT'});if(!current())return
  if(item?.id?.value!==intent.defectId || item.type!=='DEFECT')throw new Error('创建结果不匹配，请核对后重试。');verifiedDefect.value=true
  if(intent.details && !intent.detailsDone && !intent.atomic){
   const detailPath=`${root}/work-items/${encodeURIComponent(intent.defectId)}/details`
   const saved=await workflowRequest<{version:number;details:Detail}>(token,detailPath);if(!current())return
   const fields:(keyof Detail)[]=['description','reproduction','expected','actual']
   if(!Number.isSafeInteger(saved?.version) || saved.version<1 || !saved.details || !fields.every(f=>typeof saved.details[f]==='string'))throw new Error('详情读取结果异常，请核对后重试。')
   const same=fields.every(f=>saved.details[f]===intent!.details![f]);const empty=fields.every(f=>saved.details[f]==='')
   if(!same && !empty){detailConflict.value=true;throw new Error('缺陷详情已发生变化，请打开缺陷核对；不会覆盖现有内容。')}
   if(!same){await workflowRequest(token,detailPath,'PUT',{expectedVersion:saved.version,...intent.details});if(!current())return}
   intent.detailsDone=true;warning.value=!write(k,intent);if(!warning.value)stored.value=intent
  }
  const link=await workflowRequest<{requestId:string;defectId:string}>(token,`${target}/defects`,'POST',{requestId:intent.requestId,defectId:intent.defectId});if(!current())return
  if(link?.requestId!==intent.requestId || link.defectId!==intent.defectId)throw new Error('关联结果不匹配，请核对后重试。')
  if(!remove(k,intent)){error.value='已关联缺陷，但本地恢复记录未能清除，请检查浏览器存储。';return}stored.value=null;pending.value=null;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';warning.value=false;emit('created',intent.defectId)
 }catch(e){if(current())fail(e)}finally{if(current())busy.value=false}
}
function keepExisting():void{if(busy.value || !pending.value || !verifiedDefect.value || !detailConflict.value || !confirmExisting.value)return;pending.value={...pending.value,detailsDone:true};confirmExisting.value=false;void submit()}
function defer():void{if(busy.value || !pending.value || warning.value)return;stored.value=pending.value;pending.value=null;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value='';verifiedDefect.value=false;detailConflict.value=false;confirmExisting.value=false}
function check():void{if(busy.value || !pending.value || warning.value || !verifiedDefect.value)return;const id=pending.value.defectId;defer();emit('check',id)}
const requestedVersion=computed(()=>props.caseVersion ?? props.testContext?.version ?? null)
const canPrefill=computed(()=>!!props.selection.permissions?.includes('CREATE_WORK_ITEM') && Number.isSafeInteger(requestedVersion.value) && requestedVersion.value!>0)
function applyContext(context:{version:number;steps:string;expected:string}):void{if(typeof context.steps!=='string'||context.steps.length>10000||typeof context.expected!=='string'||context.expected.length>10000)throw new Error('测试步骤或预期超过缺陷字段长度，请手工填写。');if(!reproduction.value.trim())reproduction.value=context.steps;if(!expected.value.trim())expected.value=context.expected}
async function prefill():Promise<void>{
 if(!canPrefill.value || busy.value || pending.value || !requestedVersion.value)return
 const version=requestedVersion.value,context=props.testContext
 if(context && context.version===version){try{applyContext(context)}catch(e){fail(e)}return}
 const seq=generation,token=props.accessToken,target=execution.value,root=base.value,caseId=props.caseId;const current=()=>seq===generation && token===props.accessToken && target===execution.value && caseId===props.caseId && version===requestedVersion.value
 busy.value=true;error.value=''
 try{const run=await workflowRequest<{id:string;caseVersion:number}>(token,target);if(!current())return;if(run?.id!==props.executionId || run.caseVersion!==version)throw new Error('测试执行版本已变化，请重新打开。');const item=await workflowRequest<{id:string;version:number;steps:string;expected:string}>(token,`${root}/test-cases/${encodeURIComponent(caseId)}/versions/${version}`);if(!current())return;if(item?.id!==caseId || item.version!==version)throw new Error('测试用例版本不匹配，请重新打开。');applyContext(item)}catch(e){if(current()){if(e instanceof WorkflowError && [401,403].includes(e.status))emit('access-denied',e.status);else fail(e)}}finally{if(current())busy.value=false}
}
function cancel():void{if(busy.value || pending.value)return;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value=''}
onBeforeUnmount(()=>{generation++})
watch(()=>[props.accessToken,execution.value,props.caseVersion],()=>{generation++;busy.value=false;pending.value=null;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value='';warning.value=false;sessionLost.value=false;verifiedDefect.value=false;detailConflict.value=false;confirmExisting.value=false;stored.value=read(key())},{immediate:true})
</script>
<template>
 <section class="workspace-form" aria-label="创建并关联缺陷">
  <div v-if="sessionLost"><label>未确认缺陷草稿<textarea :value="draftSnapshot()" aria-label="未确认缺陷草稿" readonly rows="5" /></label><p>浏览器无法保存恢复记录，请先复制草稿，重新登录后核对缺陷是否已创建。</p><button class="button button-primary" @click="emit('session-expired')">确认后重新登录</button></div>
  <template v-else>
  <p v-if="stored && !pending">本次执行有未确认的缺陷创建与关联。</p>
  <div v-if="stored && !pending" class="review-actions"><button class="button button-secondary" :disabled="busy" @click="restore">恢复未确认缺陷</button><slot name="actions" /></div>
  <template v-else><button v-if="canPrefill" class="button button-secondary" type="button" :disabled="busy || !!pending" :aria-label="`带入第 ${requestedVersion} 版测试步骤和预期`" @click="prefill">带入测试步骤和预期</button><label>缺陷标题<input v-model="title" aria-label="新缺陷标题" maxlength="255" :disabled="busy" :readonly="!!pending" /></label><label v-if="initialSeverityEnabled || severity">严重程度<select v-model="severity" aria-label="新缺陷严重程度" :disabled="busy || !!pending || !initialSeverityEnabled"><option value="">未设置</option><option value="CRITICAL">致命</option><option value="MAJOR">严重</option><option value="NORMAL">一般</option><option value="MINOR">轻微</option></select></label><label>复现步骤<textarea v-model="reproduction" aria-label="新缺陷复现步骤" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><label>预期结果<textarea v-model="expected" aria-label="新缺陷预期结果" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><label>实际结果<textarea v-model="actual" aria-label="新缺陷实际结果" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><div v-if="!confirmExisting" class="review-actions"><button class="button button-primary" :disabled="busy || !title.trim()" @click="submit">{{pending?'重试创建并关联':'创建并关联缺陷'}}</button><button v-if="!pending" class="button button-secondary" :disabled="busy || !dirty" @click="cancel">清空</button><button v-if="pending && !warning" class="button button-secondary" :disabled="busy" @click="defer">稍后处理</button><button v-if="pending && !warning && verifiedDefect" class="button button-secondary" :disabled="busy" @click="check">核对已创建缺陷</button><button v-if="detailConflict && !confirmExisting" class="button button-secondary" :disabled="busy" @click="confirmExisting=true">保留现有详情并关联</button><slot name="actions" /></div><div v-if="confirmExisting" class="workspace-alert"><p>你填写的详情不会写入；请先复制需要保留的内容，再确认关联。</p><div class="review-actions"><button class="button button-primary" :disabled="busy" @click="keepExisting">确认使用现有详情</button><button class="button button-secondary" :disabled="busy" @click="confirmExisting=false">取消</button></div></div><p v-if="busy && pending" role="status">正在创建并关联缺陷…</p><p v-if="pending && !busy && !detailConflict">缺陷可能已创建，关联可能尚未完成；请使用原请求重试。</p><p v-if="pending && warning" class="workspace-alert">无法保存恢复记录，请保持当前页面并重试。</p></template>
  </template><p v-if="error && !confirmExisting" class="workspace-alert" role="alert">{{error}}</p>
 </section>
</template>
