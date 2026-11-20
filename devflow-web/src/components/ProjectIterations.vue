<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Iteration={id:string;name:string;startDate:string;endDate:string;status:'PLANNED'|'ACTIVE'|'COMPLETED'|'CANCELLED';revision:number}
type History={requestId:string;revision:number;action:string;name:string;startDate:string;endDate:string;status:string;actorSubject:string;occurredAt:string}
type RequirementRef={id:string;version:number;title:string}
type WorkItemRef={id:string;title:string;type:string;status:string}
type WorkSummary={type:string;status:string;count:number}
type Page<T,C>={items:T[];nextCursor:C|null}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;requirementReferencesEnabled?:boolean;requirementSummaryEnabled?:boolean;workItemReferencesEnabled?:boolean;workItemFilterEnabled?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number,draft:string];'open-requirement':[item:RequirementRef];'open-work-item':[id:string];'open-work-filter':[iteration:{id:string;name:string},type:'TASK'|'DEFECT',status:'TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE']}>()
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/iterations`)
const canManage=computed(()=>props.selection.permissions?.includes('MANAGE_PROJECT')===true)
const rows=ref<Iteration[]|null>(null),cursor=ref<string|null>(null),busy=ref(false),error=ref(''),notice=ref('')
const creating=ref(false),editing=ref<Iteration|null>(null),name=ref(''),start=ref(''),end=ref(''),requestId=ref<string|null>(null),changing=ref<{row:Iteration;target:'ACTIVE'|'COMPLETED'|'CANCELLED'}|null>(null)
const history=ref<History[]|null>(null),historyId=ref(''),historyCursor=ref<number|null>(null);let generation=0
const references=ref<RequirementRef[]|null>(null),referencesId=ref(''),referencesName=ref(''),referencesCursor=ref<string|null>(null)
const workReferences=ref<WorkItemRef[]|null>(null),workReferencesId=ref(''),workReferencesName=ref(''),workReferencesCursor=ref<string|null>(null)
let summaryGeneration=0
const summaryLoading=ref<'requirement'|'work'|null>(null)
function invalidateSummary():void{summaryGeneration++;summaryLoading.value=null}
const workSummary=ref<WorkSummary[]|null>(null),workSummaryError=ref(false)
const requirementSummary=ref<Record<string,number>|null>(null),requirementSummaryError=ref(false)
const requirementStatus:Record<string,string>={PLANNED:"规划中",IN_PROGRESS:"进行中",READY_FOR_ACCEPTANCE:"待验收",ACCEPTED:"已验收",REJECTED:"验收未通过",STALE:"需重新验收",UNKNOWN:"状态未知"}
const workStatus:Record<string,string>={TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待复测',DONE:'已完成'}
const dirty=computed(()=>creating.value || !!editing.value || !!changing.value || !!requestId.value)
defineExpose({canSwitchProject:()=>!busy.value && !dirty.value})
const labels:Record<string,string>={PLANNED:'计划中',ACTIVE:'进行中',COMPLETED:'已完成',CANCELLED:'已取消'}
const actions:Record<string,string>={CREATED:'创建',UPDATED:'修改',TRANSITION:'状态变更'}
function draft():string{return (creating.value || editing.value)?JSON.stringify({name:name.value,startDate:start.value,endDate:end.value,requestId:requestId.value},null,2):''}
function fail(e:unknown):void{if(e instanceof WorkflowError && [401,403].includes(e.status)){const copy=draft();generation++;invalidateSummary();busy.value=false;rows.value=null;history.value=null;references.value=null;referencesCursor.value=null;workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null;workSummaryError.value=false;requirementSummary.value=null;requirementSummaryError.value=false;creating.value=false;editing.value=null;changing.value=null;requestId.value=null;name.value='';start.value='';end.value='';emit('access-denied',e.status,copy)}else error.value=e instanceof WorkflowError && e.status===409?'内容已变化或名称重复，请刷新后重试。':'迭代暂不可用，请重试。'}
async function load(more=false):Promise<void>{
 if(!props.active||!props.accessToken||busy.value||dirty.value||(more&&!cursor.value))return
 const token=props.accessToken,base=path.value,seq=generation,before=more?cursor.value:null;busy.value=true;error.value=''
 try{const page=await workflowRequest<Page<Iteration,string>>(token,`${base}${before?`?after=${encodeURIComponent(before)}`:''}`);if(seq!==generation||token!==props.accessToken||base!==path.value)return
  if(!Array.isArray(page?.items)||!(page.nextCursor===null||(typeof page.nextCursor==='string'&&!!page.nextCursor&&page.nextCursor!==before)))throw new Error('invalid page')
  const previous=more?rows.value??[]:[],seen=new Set(previous.map(row=>row.id));if(page.items.some(row=>!row.id||seen.has(row.id)||!row.name||!labels[row.status]||!Number.isSafeInteger(row.revision)||row.revision<1||!row.startDate||!row.endDate||(seen.add(row.id),false)))throw new Error('invalid page')
  rows.value=[...previous,...page.items];cursor.value=page.nextCursor
 }catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.accessToken,path.value],()=>{generation++;invalidateSummary();rows.value=null;cursor.value=null;history.value=null;historyId.value='';references.value=null;referencesCursor.value=null;workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null;workSummaryError.value=false;requirementSummary.value=null;requirementSummaryError.value=false;creating.value=false;editing.value=null;changing.value=null;requestId.value=null;name.value='';start.value='';end.value='';busy.value=false;error.value='';notice.value='';if(props.active)void load()},{immediate:true})
watch(()=>props.active,value=>{if(!value){generation++;invalidateSummary();busy.value=false;history.value=null;historyCursor.value=null;references.value=null;referencesCursor.value=null;workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null;workSummaryError.value=false;requirementSummary.value=null;requirementSummaryError.value=false}if(value && rows.value===null)void load()})
function begin(row?:Iteration):void{if(busy.value||dirty.value||!canManage.value)return;creating.value=!row;editing.value=row??null;name.value=row?.name??'';start.value=row?.startDate??'';end.value=row?.endDate??'';error.value='';notice.value=''}
function cancel():void{if(busy.value||requestId.value)return;creating.value=false;editing.value=null;changing.value=null;name.value='';start.value='';end.value='';error.value=''}
async function save():Promise<void>{
 if(busy.value||!canManage.value||(!creating.value&&!editing.value)||!name.value.trim()||!start.value||!end.value)return
 if(start.value>end.value){error.value='结束日期不能早于开始日期。';return}
 const token=props.accessToken,base=path.value,seq=generation,editingRow=editing.value;requestId.value??=crypto.randomUUID();const id=requestId.value;busy.value=true;error.value=''
 const body=editingRow?{requestId:id,expectedRevision:editingRow.revision,name:name.value.trim(),startDate:start.value,endDate:end.value}:{id,name:name.value.trim(),startDate:start.value,endDate:end.value}
 try{await workflowRequest(token,editingRow?`${base}/${encodeURIComponent(editingRow.id)}`:base,editingRow?'PUT':'POST',body);if(seq!==generation||token!==props.accessToken||base!==path.value)return;creating.value=false;editing.value=null;requestId.value=null;name.value='';start.value='';end.value='';notice.value='迭代已保存。'}
 catch(e){if(seq===generation){if(e instanceof WorkflowError && [400,409].includes(e.status))requestId.value=null;fail(e)}}finally{if(seq===generation)busy.value=false}
 if(seq===generation&&!dirty.value)await load()
}
async function transition():Promise<void>{
 if(busy.value||!changing.value||!canManage.value)return
 const token=props.accessToken,base=path.value,seq=generation,change=changing.value;requestId.value??=crypto.randomUUID();busy.value=true;error.value=''
 try{await workflowRequest(token,`${base}/${encodeURIComponent(change.row.id)}/transition`,'POST',{requestId:requestId.value,expectedRevision:change.row.revision,target:change.target});if(seq!==generation||token!==props.accessToken||base!==path.value)return;changing.value=null;requestId.value=null;notice.value='迭代状态已更新。'}catch(e){if(seq===generation){if(e instanceof WorkflowError && [400,409].includes(e.status))requestId.value=null;fail(e)}}finally{if(seq===generation)busy.value=false}
 if(seq===generation&&!dirty.value)await load()
}
async function showHistory(row:Iteration,more=false):Promise<void>{
 if(busy.value||dirty.value||(more&&(!historyCursor.value||historyId.value!==row.id)))return
 if(!more)invalidateSummary()
 const token=props.accessToken,base=path.value,seq=generation;busy.value=true;error.value=''
 try{const page=await workflowRequest<Page<History,number>>(token,`${base}/${encodeURIComponent(row.id)}/history${more?`?before=${historyCursor.value}`:''}`);if(seq!==generation||token!==props.accessToken||base!==path.value||!props.active)return;history.value=more?[...(history.value??[]),...page.items]:page.items;historyId.value=row.id;historyCursor.value=page.nextCursor;references.value=null;referencesCursor.value=null;workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}
}
function validRequirementSummary(value:unknown):value is Record<string,number>{return !!value && typeof value==='object' && !Array.isArray(value) && Object.entries(value).every(([key,count])=>Object.prototype.hasOwnProperty.call(requirementStatus,key) && Number.isSafeInteger(count) && (count as number)>=0)}
function validWorkSummary(value:unknown):value is {items:WorkSummary[]}{if(!value || typeof value!=='object' || !('items' in value) || !Array.isArray(value.items))return false;const seen=new Set<string>();return value.items.every((entry:WorkSummary)=>{const key=`${entry?.type}-${entry?.status}`;if(!entry || !['TASK','DEFECT'].includes(entry.type) || !Object.prototype.hasOwnProperty.call(workStatus,entry.status) || !Number.isSafeInteger(entry.count) || entry.count<0 || seen.has(key))return false;seen.add(key);return true})}
async function retrySummary(kind:'requirement'|'work'):Promise<void>{
 if(summaryLoading.value||dirty.value||!props.active)return
 const id=kind==='requirement'?referencesId.value:workReferencesId.value;if(!id || (kind==='requirement'?!references.value:!workReferences.value))return
 const token=props.accessToken,base=path.value,seq=generation,request=++summaryGeneration,root=base.slice(0,-'/iterations'.length);summaryLoading.value=kind
 try{const value=await workflowRequest<unknown>(token,`${root}/${kind==='requirement'?'requirements':'work-items'}/by-iteration/${encodeURIComponent(id)}/summary`);if(seq!==generation||request!==summaryGeneration||token!==props.accessToken||base!==path.value||!props.active)return
  if(kind==='requirement'){if(!validRequirementSummary(value))throw new Error('invalid summary');if(references.value&&referencesId.value===id){requirementSummary.value=value;requirementSummaryError.value=false}}
  else{if(!validWorkSummary(value))throw new Error('invalid summary');if(workReferences.value&&workReferencesId.value===id){workSummary.value=value.items;workSummaryError.value=false}}
 }catch(e){if(seq===generation&&request===summaryGeneration){if(e instanceof WorkflowError&&[401,403].includes(e.status))fail(e);else if(kind==='requirement')requirementSummaryError.value=true;else workSummaryError.value=true}}finally{if(seq===generation&&request===summaryGeneration)summaryLoading.value=null}
}
async function showReferences(row:Iteration,more=false):Promise<void>{
 if(busy.value||dirty.value||(more&&(!referencesCursor.value||referencesId.value!==row.id)))return
 if(!more){invalidateSummary();references.value=null;referencesCursor.value=null;requirementSummary.value=null;requirementSummaryError.value=false}
 const token=props.accessToken,base=path.value,seq=generation;busy.value=true;error.value='';let loadSummary=false
 try{const root=base.slice(0,-'/iterations'.length),url=`${root}/requirements/by-iteration/${encodeURIComponent(row.id)}`;const page=await workflowRequest<Page<RequirementRef,string>>(token,`${url}${more?`?after=${encodeURIComponent(referencesCursor.value!)}`:''}`)
  if(seq===generation&&token===props.accessToken&&base===path.value&&props.active){references.value=more?[...(references.value??[]),...page.items]:page.items;referencesId.value=row.id;referencesName.value=row.name;referencesCursor.value=page.nextCursor;history.value=null;workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null;loadSummary=!more&&!!props.requirementSummaryEnabled}}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}
 if(loadSummary&&seq===generation)void retrySummary('requirement')
}
async function showWorkReferences(row:Iteration,more=false):Promise<void>{
 if(busy.value||dirty.value||(more&&(!workReferencesCursor.value||workReferencesId.value!==row.id)))return
 if(!more){invalidateSummary();workReferences.value=null;workReferencesCursor.value=null;workSummary.value=null;workSummaryError.value=false}
 const token=props.accessToken,base=path.value,seq=generation;busy.value=true;error.value='';let loadSummary=false
 try{const root=base.slice(0,-'/iterations'.length),url=`${root}/work-items/by-iteration/${encodeURIComponent(row.id)}`;const page=await workflowRequest<Page<WorkItemRef,string>>(token,`${url}${more?`?after=${encodeURIComponent(workReferencesCursor.value!)}`:''}`)
  if(seq===generation&&token===props.accessToken&&base===path.value&&props.active){workReferences.value=more?[...(workReferences.value??[]),...page.items]:page.items;workReferencesId.value=row.id;workReferencesName.value=row.name;workReferencesCursor.value=page.nextCursor;history.value=null;references.value=null;loadSummary=!more}}catch(e){if(seq===generation)fail(e)}finally{if(seq===generation)busy.value=false}
 if(loadSummary&&seq===generation)void retrySummary('work')
}
</script>
<template>
 <section class="content-panel iterations" aria-label="迭代">
  <h1 class="sr-only">迭代</h1>
  <div class="section-heading"><div></div><button v-if="canManage" class="button button-primary" type="button" :disabled="busy||dirty" @click="begin()">新建迭代</button></div>
  <p v-if="error" role="alert" class="workspace-alert">{{error}}</p><p v-if="notice" role="status">{{notice}}</p>
  <form v-if="creating||editing" class="workspace-form" @submit.prevent="save"><label>迭代名称<input v-model="name" aria-label="迭代名称" maxlength="255" required :disabled="busy||!!requestId" /></label><div class="workspace-row"><label>开始日期<input v-model="start" aria-label="开始日期" type="date" required :disabled="busy||!!requestId" /></label><label>结束日期<input v-model="end" aria-label="结束日期" type="date" required :disabled="busy||!!requestId" /></label></div><div class="review-actions"><button class="button button-primary" type="submit" :disabled="busy">{{requestId?'重试保存':'保存迭代'}}</button><button class="button button-secondary" type="button" :disabled="busy||!!requestId" @click="cancel">取消</button></div><p v-if="requestId" role="status">保存结果尚未确认，可重试原请求。</p></form>
  <div v-if="changing" class="workspace-form"><p>确认将“{{changing.row.name}}”{{changing.target==='ACTIVE'?'开始':changing.target==='COMPLETED'?'完成':'取消'}}？</p><button class="button button-primary" type="button" :disabled="busy" @click="transition">{{requestId?'重试':'确认'}}</button> <button class="button button-secondary" type="button" :disabled="busy||!!requestId" @click="cancel">返回</button><p v-if="requestId" role="status">操作结果尚未确认，可重试原请求。</p></div>
  <p v-if="busy && !rows" role="status">正在加载迭代…</p><p v-if="rows && !rows.length && !busy">暂无迭代。</p>
  <div v-if="rows?.length" class="personal-table-wrap"><table class="personal-table iterations-table"><thead><tr><th scope="col">迭代</th><th scope="col">状态</th><th scope="col">开始日期</th><th scope="col">结束日期</th><th scope="col">操作</th></tr></thead><tbody><tr v-for="row in rows" :key="row.id"><td :title="row.name">{{row.name}}</td><td><span class="personal-status">{{labels[row.status]}}</span></td><td>{{row.startDate}}</td><td>{{row.endDate}}</td><td><div class="iterations-actions"><button v-if="canManage && ['PLANNED','ACTIVE'].includes(row.status)" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`编辑${row.name}`" @click="begin(row)">编辑</button><button v-if="canManage && row.status==='PLANNED'" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`开始${row.name}`" @click="changing={row,target:'ACTIVE'}">开始</button><button v-if="canManage && row.status==='ACTIVE'" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`完成${row.name}`" @click="changing={row,target:'COMPLETED'}">完成</button><button v-if="canManage && ['PLANNED','ACTIVE'].includes(row.status)" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`取消${row.name}`" @click="changing={row,target:'CANCELLED'}">取消</button><button v-if="workItemReferencesEnabled" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`查看${row.name}关联工作项`" @click="showWorkReferences(row)">工作项</button><button v-if="requirementReferencesEnabled" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`查看${row.name}关联需求`" @click="showReferences(row)">需求</button><button class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`查看${row.name}历史`" @click="showHistory(row)">历史</button></div></td></tr></tbody></table></div>
  <button v-if="cursor" class="button button-secondary" type="button" :disabled="busy||dirty" @click="load(true)">加载更多</button>
  <section v-if="workReferences" class="requirement-linked" aria-label="迭代关联工作项"><div class="section-heading"><strong>{{workReferencesName}} · 关联工作项</strong><button class="button button-secondary" type="button" @click="invalidateSummary();workReferences=null">关闭</button></div><div v-if="workSummary?.length" class="iteration-summary" aria-label="按类型和状态统计"><span v-for="entry in workSummary" :key="`${entry.type}-${entry.status}`"><button v-if="workItemFilterEnabled" class="project-metric-link" type="button" :disabled="busy||dirty" :aria-label="`查看${workReferencesName}${workStatus[entry.status]}${entry.type==='TASK'?'任务':'缺陷'}`" @click="emit('open-work-filter',{id:workReferencesId,name:workReferencesName},entry.type as 'TASK'|'DEFECT',entry.status as 'TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE')">{{entry.type==='TASK'?'任务':'缺陷'}} · {{workStatus[entry.status]}} <strong>{{entry.count}}</strong></button><template v-else><span>{{entry.type==='TASK'?'任务':'缺陷'}} · {{workStatus[entry.status]}}</span> <strong>{{entry.count}}</strong></template></span></div><p v-if="summaryLoading==='work'" role="status">正在加载统计…</p><p v-if="workSummaryError" class="workspace-alert" role="status">工作项统计暂不可用。 <button class="button button-secondary" type="button" :disabled="!!summaryLoading||dirty" @click="retrySummary('work')">重试工作项统计</button></p><p v-if="!workReferences.length">暂无关联工作项。</p><ul v-else class="requirement-linked-list"><li v-for="entry in workReferences" :key="entry.id"><button class="record-title-button" type="button" :title="entry.title" :disabled="busy||dirty" @click="emit('open-work-item',entry.id)">{{entry.title}}</button><span>{{entry.type==='DEFECT'?'缺陷':'任务'}} · {{workStatus[entry.status]||entry.status}}</span></li></ul><button v-if="workReferencesCursor" class="button button-secondary" type="button" :disabled="busy||dirty" @click="showWorkReferences(rows!.find(row=>row.id===workReferencesId)!,true)">加载更多</button></section>
  <section v-if="references" class="requirement-linked" aria-label="迭代关联需求"><div class="section-heading"><strong>{{referencesName}} · 关联需求</strong><button class="button button-secondary" type="button" @click="invalidateSummary();references=null">关闭</button></div><div v-if="requirementSummary && Object.keys(requirementSummary).length" class="iteration-summary" aria-label="需求状态统计"><span v-for="(count,status) in requirementSummary" :key="status"><span>{{requirementStatus[status]}}</span> <strong>{{count}}</strong></span></div><p v-if="summaryLoading==='requirement'" role="status">正在加载统计…</p><p v-if="requirementSummaryError" class="workspace-alert" role="status">需求状态统计暂不可用。 <button class="button button-secondary" type="button" :disabled="!!summaryLoading||dirty" @click="retrySummary('requirement')">重试需求统计</button></p><p v-if="!references.length">暂无关联需求。</p><ul v-else class="requirement-linked-list"><li v-for="entry in references" :key="entry.id"><button class="record-title-button" type="button" :title="entry.title" :disabled="busy||dirty" @click="emit('open-requirement',entry)">{{entry.title}}</button><span>第 {{entry.version}} 版</span></li></ul><button v-if="referencesCursor" class="button button-secondary" type="button" :disabled="busy||dirty" @click="showReferences(rows!.find(row=>row.id===referencesId)!,true)">加载更多</button></section>
  <section v-if="history" class="workspace-history" aria-label="迭代历史"><div class="section-heading"><h2>迭代历史</h2><button class="button button-secondary" type="button" @click="history=null">收起</button></div><p v-for="event in history" :key="event.requestId">{{actions[event.action] ?? event.action}} · {{event.name}} · {{labels[event.status] ?? event.status}} · {{event.startDate}} 至 {{event.endDate}} · {{event.actorSubject}} · {{event.occurredAt}}</p><button v-if="historyCursor" class="button button-secondary" type="button" :disabled="busy" @click="showHistory(rows!.find(row=>row.id===historyId)!,true)">加载更多</button></section>
 </section>
</template>
