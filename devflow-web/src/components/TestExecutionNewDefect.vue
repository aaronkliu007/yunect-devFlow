<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
import {recoveryIdentity} from '../recoveryIdentity'
import {validDueDate} from '../planDates'

type Severity='CRITICAL'|'MAJOR'|'NORMAL'|'MINOR'
type Detail={description:string;reproduction:string;expected:string;actual:string}
type SourceRequirement={id:string;version:number}
type Member={issuer:string;subject:string;displayName?:string|null}
type Intent={defectId:string;requestId:string;title:string;details?:Detail;detailsDone?:boolean;atomic?:boolean;severity?:Severity;sourceRequested?:boolean;caseVersion?:number;source?:SourceRequirement|null;assignee?:Member;dueDate?:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;caseId:string;executionId:string;initialSeverityEnabled?:boolean;requirementEnabled?:boolean;caseVersion?:number|null;testContext?:{version:number;steps:string;expected:string;failureNotes?:string}|null}>()
const emit=defineEmits<{created:[id:string,source:'linked'|'none'|'skipped'];check:[id:string];'dirty-change':[dirty:boolean];'session-expired':[];'access-denied':[status:number]}>()
const base=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`)
const execution=computed(()=>`${base.value}/test-cases/${encodeURIComponent(props.caseId)}/executions/${encodeURIComponent(props.executionId)}`)
const dueDate=ref('');const assignee=ref<Member|null>(null),memberQuery=ref(''),members=ref<Member[]|null>(null),memberIncomplete=ref(false),selectingMember=ref(false);const linkSource=ref(true);const severity=ref<Severity|''>('');const title=ref(''),reproduction=ref(''),expected=ref(''),actual=ref(''),pending=ref<Intent|null>(null),stored=ref<Intent|null>(null),busy=ref(false),error=ref(''),warning=ref(false),sessionLost=ref(false),verifiedDefect=ref(false),detailConflict=ref(false),confirmExisting=ref(false);let generation=0
const dirty=computed(()=>busy.value || !!pending.value || !!title.value.trim() || !!reproduction.value || !!expected.value || !!actual.value || !!severity.value || !!assignee.value || !!dueDate.value)
watch(dirty,value=>emit('dirty-change',value),{immediate:true})
function draftSnapshot():string{return pending.value ? JSON.stringify({caseId:props.caseId,executionId:props.executionId,...pending.value},null,2) : dirty.value ? JSON.stringify({caseId:props.caseId,executionId:props.executionId,title:title.value,severity:severity.value,reproduction:reproduction.value,expected:expected.value,actual:actual.value,assignee:assignee.value,dueDate:dueDate.value},null,2) : ''}
defineExpose({draftSnapshot})
function key():string|null{const identity=recoveryIdentity(props.accessToken);return identity ? `devflow:test-defect-create:${JSON.stringify([identity.issuer,identity.subject,props.selection.tenant,props.selection.project,props.caseId,props.executionId])}` : null}
function read(k:string|null):Intent|null{if(!k)return null;try{const v=JSON.parse(sessionStorage.getItem(k)||'null') as Intent|null;const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;return v && uuid.test(v.defectId) && uuid.test(v.requestId) && typeof v.title==='string' && !!v.title.trim() && v.title.length<=255 && (v.details===undefined || (v.details && ['description','reproduction','expected','actual'].every(x=>typeof v.details?.[x as keyof Detail]==='string' && v.details[x as keyof Detail].length<=10000))) && (v.severity===undefined || ['CRITICAL','MAJOR','NORMAL','MINOR'].includes(v.severity)) && (v.detailsDone===undefined || typeof v.detailsDone==='boolean') && (v.atomic===undefined || (v.atomic===true && !!v.details)) && (v.sourceRequested===undefined || typeof v.sourceRequested==='boolean') && (!v.sourceRequested || Number.isSafeInteger(v.caseVersion) && v.caseVersion!>0) && (v.source===undefined || v.source===null || (typeof v.source.id==='string' && uuid.test(v.source.id) && Number.isSafeInteger(v.source.version) && v.source.version>0)) && (v.assignee===undefined || (typeof v.assignee.issuer==='string' && !!v.assignee.issuer.trim() && v.assignee.issuer.length<=255 && typeof v.assignee.subject==='string' && !!v.assignee.subject.trim() && v.assignee.subject.length<=255)) && (v.dueDate===undefined || validDueDate(v.dueDate)) ? v:null}catch{return null}}
function write(k:string|null,value:Intent):boolean{if(!k)return false;try{const raw=sessionStorage.getItem(k),previous=read(k);if(raw && (!previous || previous.defectId!==value.defectId || previous.requestId!==value.requestId || previous.title!==value.title || JSON.stringify(previous.details)!==JSON.stringify(value.details) || previous.atomic!==value.atomic || previous.severity!==value.severity || previous.sourceRequested!==value.sourceRequested || previous.caseVersion!==value.caseVersion || JSON.stringify(previous.assignee)!==JSON.stringify(value.assignee) || previous.dueDate!==value.dueDate || (previous.source!==undefined && JSON.stringify(previous.source)!==JSON.stringify(value.source))))return false;sessionStorage.setItem(k,JSON.stringify(value));return true}catch{return false}}
function remove(k:string|null,value:Intent):boolean{if(!k)return true;try{const raw=sessionStorage.getItem(k),previous=read(k);if(raw && (!previous || previous.defectId!==value.defectId || previous.requestId!==value.requestId))return false;sessionStorage.removeItem(k);return true}catch{return false}}
async function authorize(token:string,root:string,target:string,seq:number,needsUpdate=false):Promise<boolean>{const check=async()=>{const permissions=await workflowRequest<string[]>(token,`${root}/my-permissions`);if(seq!==generation || token!==props.accessToken || target!==execution.value)return false;if(!Array.isArray(permissions) || !['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM',...(needsUpdate?['UPDATE_WORK_ITEM']:[])].every(x=>permissions.includes(x)))throw new WorkflowError(403);return true};if(!await check())return false;const record=await workflowRequest<{id:string}>(token,target);if(seq!==generation || token!==props.accessToken || target!==execution.value)return false;if(record?.id!==props.executionId)throw new Error('执行记录不匹配，请重新打开。');return check()}
function fail(e:unknown){if(e instanceof WorkflowError && [401,403].includes(e.status) && stored.value && !warning.value){pending.value=null;assignee.value=null;dueDate.value='';members.value=null;title.value='';reproduction.value='';expected.value='';actual.value=''}if(e instanceof WorkflowError && e.status===401){if(warning.value && pending.value)sessionLost.value=true;else emit('session-expired')}error.value=e instanceof Error?e.message:'操作暂不可用，请稍后重试。'}
async function restore():Promise<void>{if(busy.value || !stored.value)return;const seq=generation,token=props.accessToken,root=base.value,target=execution.value,intent=stored.value;busy.value=true;error.value='';try{if(!await authorize(token,root,target,seq,(!!intent.details && !intent.detailsDone && !intent.atomic) || !!intent.sourceRequested || !!intent.assignee || !!intent.dueDate))return;pending.value=intent;linkSource.value=!!intent.sourceRequested;assignee.value=intent.assignee??null;dueDate.value=intent.dueDate??'';title.value=intent.title;severity.value=intent.severity??'';reproduction.value=intent.details?.reproduction ?? '';expected.value=intent.details?.expected ?? '';actual.value=intent.details?.actual ?? '';warning.value=false}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}}
async function submit():Promise<void>{
 if(busy.value || !title.value.trim() || title.value.length>255)return
 if(pending.value?.sourceRequested && !props.requirementEnabled){error.value='当前服务不支持恢复需求关联，请恢复服务后重试。';return}
 if(dueDate.value && !validDueDate(dueDate.value)){error.value='请输入有效的计划完成日期。';return}
 if((pending.value?.severity || severity.value) && !props.initialSeverityEnabled){error.value='当前服务不支持创建时设置严重程度，请恢复服务后重试。';return}
 const seq=generation,token=props.accessToken,root=base.value,target=execution.value,k=key();const current=()=>seq===generation && token===props.accessToken && target===execution.value
 let intent=pending.value
 if(!intent){if(stored.value){error.value='请先恢复当前执行中未确认的缺陷。';return}verifiedDefect.value=false;const details:Detail={description:'',reproduction:reproduction.value,expected:expected.value,actual:actual.value};intent={defectId:crypto.randomUUID(),requestId:crypto.randomUUID(),title:title.value.trim(),...(Object.values(details).some(x=>x.trim()) || severity.value ? {details,atomic:true}: {}),...(severity.value?{severity:severity.value}:{}),...(canLinkSource.value && linkSource.value?{sourceRequested:true,caseVersion:requestedVersion.value!}:{}),...(assignee.value?{assignee:assignee.value}:{}),...(dueDate.value?{dueDate:dueDate.value}:{})};pending.value=intent;title.value=intent.title}
 warning.value=!write(k,intent);if(!warning.value)stored.value=intent;busy.value=true;error.value='';detailConflict.value=false;confirmExisting.value=false
 try{
  if(!await authorize(token,root,target,seq,(!!intent.details && !intent.detailsDone && !intent.atomic) || !!intent.sourceRequested || !!intent.assignee || !!intent.dueDate))return
  if(intent.sourceRequested && intent.source===undefined){
   const run=await workflowRequest<{id:string;caseVersion:number}>(token,target);if(!current())return
   if(run?.id!==props.executionId || run.caseVersion!==intent.caseVersion)throw new Error('测试执行版本已变化，请重新打开。')
   const sourceCase=await workflowRequest<{id:string;version:number;requirementId:string|null;requirementVersion:number|null}>(token,`${root}/test-cases/${encodeURIComponent(props.caseId)}/versions/${intent.caseVersion}`);if(!current())return
   if(sourceCase?.id!==props.caseId || sourceCase.version!==intent.caseVersion || (sourceCase.requirementId===null)!==(sourceCase.requirementVersion===null) || (sourceCase.requirementId!==null && (typeof sourceCase.requirementId!=='string'||!sourceCase.requirementId||!Number.isSafeInteger(sourceCase.requirementVersion)||sourceCase.requirementVersion!<1)))throw new Error('测试用例的需求信息不可用，请重试。')
   intent.source=sourceCase.requirementId===null?null:{id:sourceCase.requirementId,version:sourceCase.requirementVersion!};warning.value=!write(k,intent);if(!warning.value)stored.value=intent
  }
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
  if(intent.source){
   const defectPath=`${root}/work-items/${encodeURIComponent(intent.defectId)}`
   const existing=await workflowRequest<{link:{requirementId:string;requirementVersion:number}|null}>(token,`${defectPath}/requirement-link`);if(!current())return
   if(existing?.link){if(existing.link.requirementId!==intent.source.id || existing.link.requirementVersion!==intent.source.version)throw new Error('缺陷已关联其他需求，请打开缺陷核对。')}
   else {
    if(existing?.link!==null)throw new Error('需求关联状态不可用，请重试。')
    const history=await workflowRequest<unknown[]>(token,`${defectPath}/requirement-link/history`);if(!current())return
    if(!Array.isArray(history)||history.length)throw new Error('缺陷需求关联已有变更，请打开缺陷核对。')
    const defect=await workflowRequest<{id:{value:string};version:number}>(token,defectPath);if(!current())return
    if(defect?.id?.value!==intent.defectId||!Number.isSafeInteger(defect.version)||defect.version<1)throw new Error('缺陷状态不可用，请重试。')
    const updated=await workflowRequest<{id:{value:string};version:number}>(token,`${defectPath}/requirement-link`,'PUT',{expectedVersion:defect.version,requirementId:intent.source.id,requirementVersion:intent.source.version});if(!current())return
    if(updated?.id?.value!==intent.defectId || !Number.isSafeInteger(updated.version) || updated.version<=defect.version)throw new Error('需求关联结果未确认，请重试。')
    const confirmed=await workflowRequest<{link:{requirementId:string;requirementVersion:number}|null}>(token,`${defectPath}/requirement-link`);if(!current())return
    if(confirmed?.link?.requirementId!==intent.source.id || confirmed.link.requirementVersion!==intent.source.version)throw new Error('需求关联结果未确认，请重试。')
   }
  }
  if(intent.assignee){
   const defectPath=`${root}/work-items/${encodeURIComponent(intent.defectId)}`
   const defect=await workflowRequest<{id:{value:string};version:number;assigneeIssuer:string|null;assigneeSubject:string|null}>(token,defectPath);if(!current())return
   if(defect?.id?.value!==intent.defectId||!Number.isSafeInteger(defect.version)||defect.version<1)throw new Error('缺陷状态不可用，请重试。')
   if(defect.assigneeIssuer!==intent.assignee.issuer || defect.assigneeSubject!==intent.assignee.subject){
    if(defect.assigneeIssuer!==null || defect.assigneeSubject!==null)throw new Error('缺陷已分派给其他人，请打开缺陷核对。')
    const history=await workflowRequest<unknown[]>(token,`${defectPath}/assignment-history`);if(!current())return
    if(!Array.isArray(history)||history.length)throw new Error('缺陷负责人已有变更，请打开缺陷核对。')
    const assigned=await workflowRequest<{id:{value:string};assigneeIssuer:string;assigneeSubject:string}>(token,`${defectPath}/assignee`,'PUT',{expectedVersion:defect.version,issuer:intent.assignee.issuer,subject:intent.assignee.subject});if(!current())return
    if(assigned?.id?.value!==intent.defectId || assigned.assigneeIssuer!==intent.assignee.issuer || assigned.assigneeSubject!==intent.assignee.subject)throw new Error('负责人分派结果未确认，请重试。')
   }
  }
  if(intent.dueDate){
   const planPath=`${root}/work-items/${encodeURIComponent(intent.defectId)}/plan`
   const plan=await workflowRequest<{version:number;plan:{title:string;priority:string;startDate:string|null;dueDate:string|null}}>(token,planPath);if(!current())return
   if(!Number.isSafeInteger(plan?.version)||plan.version<1||!plan.plan||typeof plan.plan.title!=='string'||!['LOW','NORMAL','HIGH','URGENT'].includes(plan.plan.priority)||(plan.plan.startDate!==null && !validDueDate(plan.plan.startDate))||(plan.plan.dueDate!==null && !validDueDate(plan.plan.dueDate)))throw new Error('计划信息不可用，请重试。')
   if(plan.plan.dueDate!==intent.dueDate){
    if(plan.plan.dueDate!==null)throw new Error('缺陷已有其他计划完成日期，请打开缺陷核对。')
    if(plan.plan.startDate && plan.plan.startDate>intent.dueDate)throw new Error('计划完成日期早于当前开始日期，请打开缺陷核对。')
    const history=await workflowRequest<{previous:{dueDate:string|null};current:{dueDate:string|null}}[]>(token,`${planPath}/history`);if(!current())return
    if(!Array.isArray(history)||history.some(event=>!event?.previous||!event.current||(event.previous.dueDate!==null&&!validDueDate(event.previous.dueDate))||(event.current.dueDate!==null&&!validDueDate(event.current.dueDate))||event.previous.dueDate!==event.current.dueDate))throw new Error('缺陷计划完成日期已有变更，请打开缺陷核对。')
    const updated=await workflowRequest<{id:{value:string};version:number}>(token,planPath,'PUT',{expectedVersion:plan.version,title:plan.plan.title,priority:plan.plan.priority,startDate:plan.plan.startDate,dueDate:intent.dueDate});if(!current())return
    if(updated?.id?.value!==intent.defectId || !Number.isSafeInteger(updated.version) || updated.version<=plan.version)throw new Error('计划日期结果未确认，请重试。')
   }
  }
  if(!remove(k,intent)){error.value='已关联缺陷，但本地恢复记录未能清除，请检查浏览器存储。';return}stored.value=null;pending.value=null;assignee.value=null;dueDate.value='';members.value=null;selectingMember.value=false;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';warning.value=false;emit('created',intent.defectId,intent.source?'linked':intent.sourceRequested?'none':'skipped')
 }catch(e){if(current())fail(e)}finally{if(current())busy.value=false}
}
function keepExisting():void{if(busy.value || !pending.value || !verifiedDefect.value || !detailConflict.value || !confirmExisting.value)return;pending.value={...pending.value,detailsDone:true};confirmExisting.value=false;void submit()}
function defer():void{if(busy.value || !pending.value || warning.value)return;stored.value=pending.value;pending.value=null;assignee.value=null;dueDate.value='';members.value=null;selectingMember.value=false;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value='';verifiedDefect.value=false;detailConflict.value=false;confirmExisting.value=false}
function check():void{if(busy.value || !pending.value || warning.value || !verifiedDefect.value)return;const id=pending.value.defectId;defer();emit('check',id)}
const requestedVersion=computed(()=>props.caseVersion ?? props.testContext?.version ?? null)
const canLinkSource=computed(()=>!!props.requirementEnabled && !!props.selection.permissions?.includes('UPDATE_WORK_ITEM') && Number.isSafeInteger(requestedVersion.value) && requestedVersion.value!>0)
const canPrefill=computed(()=>!!props.selection.permissions?.includes('CREATE_WORK_ITEM') && Number.isSafeInteger(requestedVersion.value) && requestedVersion.value!>0)
function applyContext(context: {steps:string;expected:string;failureNotes?:string}): void {
 const {steps, expected: expectedResult, failureNotes} = context
 if (typeof steps !== 'string' || steps.length > 10000 || typeof expectedResult !== 'string' || expectedResult.length > 10000) {
  throw new Error('测试步骤或预期超过缺陷字段长度，请手工填写。')
 }
 if (failureNotes !== undefined && (typeof failureNotes !== 'string' || failureNotes.length > 10000)) {
  throw new Error('执行说明无法带入实际结果，请手工填写。')
 }
 if (!reproduction.value.trim()) reproduction.value = steps
 if (!expected.value.trim()) expected.value = expectedResult
 if (!actual.value.trim() && failureNotes?.trim()) actual.value = failureNotes
}
async function prefill():Promise<void>{
 if(!canPrefill.value || busy.value || pending.value || !requestedVersion.value)return
 const version=requestedVersion.value,context=props.testContext
 if(context && context.version===version){try{applyContext(context)}catch(e){fail(e)}return}
 const seq=generation,token=props.accessToken,target=execution.value,root=base.value,caseId=props.caseId;const current=()=>seq===generation && token===props.accessToken && target===execution.value && caseId===props.caseId && version===requestedVersion.value
 busy.value=true;error.value=''
 try{const run=await workflowRequest<{id:string;caseVersion:number;result:string;notes:string}>(token,target);if(!current())return;if(run?.id!==props.executionId || run.caseVersion!==version)throw new Error('测试执行版本已变化，请重新打开。');const item=await workflowRequest<{id:string;version:number;steps:string;expected:string}>(token,`${root}/test-cases/${encodeURIComponent(caseId)}/versions/${version}`);if(!current())return;if(item?.id!==caseId || item.version!==version)throw new Error('测试用例版本不匹配，请重新打开。');applyContext({...item, failureNotes:run.result === 'FAIL' ? run.notes : undefined})}catch(e){if(current()){if(e instanceof WorkflowError && [401,403].includes(e.status))emit('access-denied',e.status);else fail(e)}}finally{if(current())busy.value=false}
}
async function searchMembers():Promise<void>{if(busy.value||pending.value||!selectingMember.value)return;const seq=generation,token=props.accessToken,root=base.value;busy.value=true;error.value='';members.value=null;memberIncomplete.value=false;try{const result=await workflowRequest<{members:Member[];incomplete:boolean}>(token,`${root}/members/choices?query=${encodeURIComponent(memberQuery.value.trim())}`);if(seq!==generation||token!==props.accessToken)return;if(!Array.isArray(result?.members)||typeof result.incomplete!=='boolean'||result.members.some(member=>!member?.issuer||!member.subject))throw Error('invalid members');members.value=result.members;memberIncomplete.value=result.incomplete}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}}
function chooseMember(member:Member|null):void{if(busy.value||pending.value)return;assignee.value=member;members.value=null;selectingMember.value=false;memberQuery.value=''}
function cancel():void{if(busy.value || pending.value)return;assignee.value=null;dueDate.value='';members.value=null;selectingMember.value=false;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value=''}
onBeforeUnmount(()=>{generation++})
watch(()=>[props.accessToken,execution.value,props.caseVersion],()=>{generation++;busy.value=false;pending.value=null;assignee.value=null;dueDate.value='';members.value=null;memberQuery.value='';selectingMember.value=false;title.value='';severity.value='';reproduction.value='';expected.value='';actual.value='';error.value='';warning.value=false;sessionLost.value=false;linkSource.value=true;verifiedDefect.value=false;detailConflict.value=false;confirmExisting.value=false;stored.value=read(key())},{immediate:true})
</script>
<template>
 <section class="workspace-form" aria-label="创建并关联缺陷">
  <div v-if="sessionLost"><label>未确认缺陷草稿<textarea :value="draftSnapshot()" aria-label="未确认缺陷草稿" readonly rows="5" /></label><p>浏览器无法保存恢复记录，请先复制草稿，重新登录后核对缺陷是否已创建。</p><button class="button button-primary" @click="emit('session-expired')">确认后重新登录</button></div>
  <template v-else>
  <p v-if="stored && !pending">本次执行有未确认的缺陷创建与关联。</p>
  <div v-if="stored && !pending" class="review-actions"><button class="button button-secondary" :disabled="busy" @click="restore">恢复未确认缺陷</button><slot name="actions" /></div>
  <template v-else><button v-if="canPrefill" class="button button-secondary" type="button" :disabled="busy || !!pending" :aria-label="`带入第 ${requestedVersion} 版测试记录`" @click="prefill">带入测试记录</button><label v-if="canLinkSource || pending?.sourceRequested"><input v-model="linkSource" type="checkbox" :disabled="busy || !!pending" />同时关联执行版本对应的需求</label><div v-if="selection.permissions?.includes('UPDATE_WORK_ITEM') || assignee"><button type="button" class="button button-secondary" :disabled="busy || !!pending" @click="selectingMember=!selectingMember;members=null">{{assignee ? `负责人：${assignee.displayName || assignee.subject}` : '选择负责人（可选）'}}</button><div v-if="selectingMember && !pending" class="workspace-form"><label>搜索负责人<input v-model="memberQuery" aria-label="搜索缺陷负责人" maxlength="120" :disabled="busy" @keydown.enter.prevent="searchMembers" /></label><button type="button" class="button button-secondary" :disabled="busy" @click="searchMembers">搜索负责人</button><button v-if="assignee" type="button" class="button button-secondary" :disabled="busy" @click="chooseMember(null)">不指定负责人</button><p v-if="memberIncomplete">结果可能不完整，请输入更精确的名称。</p><p v-if="members && !members.length && !memberIncomplete">没有匹配的项目成员。</p><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" type="button" class="button button-secondary" :disabled="busy" :aria-label="`选择缺陷负责人 ${member.displayName || member.subject}（${member.issuer}）`" @click="chooseMember(member)">{{member.displayName || member.subject}}</button></div></div><label v-if="selection.permissions?.includes('UPDATE_WORK_ITEM') || dueDate">计划完成<input v-model="dueDate" type="date" min="1000-01-01" max="9999-12-31" aria-label="新缺陷计划完成" :disabled="busy || !!pending" /></label><label>缺陷标题<input v-model="title" aria-label="新缺陷标题" maxlength="255" :disabled="busy" :readonly="!!pending" /></label><label v-if="initialSeverityEnabled || severity">严重程度<select v-model="severity" aria-label="新缺陷严重程度" :disabled="busy || !!pending || !initialSeverityEnabled"><option value="">未设置</option><option value="CRITICAL">致命</option><option value="MAJOR">严重</option><option value="NORMAL">一般</option><option value="MINOR">轻微</option></select></label><label>复现步骤<textarea v-model="reproduction" aria-label="新缺陷复现步骤" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><label>预期结果<textarea v-model="expected" aria-label="新缺陷预期结果" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><label>实际结果<textarea v-model="actual" aria-label="新缺陷实际结果" rows="2" maxlength="10000" :disabled="busy" :readonly="!!pending" /></label><div v-if="!confirmExisting" class="review-actions"><button class="button button-primary" :disabled="busy || !title.trim()" @click="submit">{{pending?'重试创建并关联':'创建并关联缺陷'}}</button><button v-if="!pending" class="button button-secondary" :disabled="busy || !dirty" @click="cancel">清空</button><button v-if="pending && !warning" class="button button-secondary" :disabled="busy" @click="defer">稍后处理</button><button v-if="pending && !warning && verifiedDefect" class="button button-secondary" :disabled="busy" @click="check">核对已创建缺陷</button><button v-if="detailConflict && !confirmExisting" class="button button-secondary" :disabled="busy" @click="confirmExisting=true">保留现有详情并关联</button><slot name="actions" /></div><div v-if="confirmExisting" class="workspace-alert"><p>你填写的详情不会写入；请先复制需要保留的内容，再确认关联。</p><div class="review-actions"><button class="button button-primary" :disabled="busy" @click="keepExisting">确认使用现有详情</button><button class="button button-secondary" :disabled="busy" @click="confirmExisting=false">取消</button></div></div><p v-if="busy && pending" role="status">正在创建并关联缺陷…</p><p v-if="pending && !busy && !detailConflict">缺陷可能已创建，关联可能尚未完成；请使用原请求重试。</p><p v-if="pending && warning" class="workspace-alert">无法保存恢复记录，请保持当前页面并重试。</p></template>
  </template><p v-if="error && !confirmExisting" class="workspace-alert" role="alert">{{error}}</p>
 </section>
</template>
