<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import type { ProjectSelection } from '../types'
import type { TestAssignment } from '../testAssignments'
type Plan = { id:string; title:string; status:string; version:number }
type PlanItem = { caseId:string; caseVersion:number; title:string }
type TestCase = { id:string; version:number; title:string }
type Member = { issuer:string; subject:string }
type Closure = { requestId:string;actorIssuer:string;actorSubject:string;closedAt:string }
type Page<T> = { items:T[]; nextCursor:string|null }
const props=defineProps<{accessToken:string;selection:ProjectSelection|null;active:boolean}>()
const emit=defineEmits<{ 'session-expired':[]; 'login-requested':[]; 'assignments-changed':[] }>()
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection?.tenant ?? '')}/projects/${encodeURIComponent(props.selection?.project ?? '')}/test-cases`)
const manage=computed(()=>!!props.selection?.permissions?.includes('MANAGE_TEST_CASES'))
const closure=ref<Closure[]|null>(null); const progress=ref<TestAssignment[]|null>(null); const progressCursor=ref<string|null>(null);
const plans=ref<Plan[]|null>(null); const cursor=ref<string|null>(null); const plan=ref<Plan|null>(null); const planItems=ref<PlanItem[]>([])
const cases=ref<TestCase[]|null>(null); const casesCursor=ref<string|null>(null); const creating=ref(false); const title=ref(''); const createId=ref<string|null>(null)
const closing=ref(false); const pendingClose=ref<{requestId:string;expectedVersion:number}|null>(null);
const dispatching=ref(false); const memberQuery=ref(''); const members=ref<Member[]|null>(null); const membersIncomplete=ref(false); const targets=ref<Member[]>([]); const dueDate=ref('')
const pendingDispatch=ref<{requestId:string;expectedVersion:number;assigneeIssuer?:string;assigneeSubject?:string;assignees?:Member[];dueDate:string|null}|null>(null)
const reauthenticationRequired=ref(false); const uncertain=ref(false); const busy=ref(false); const error=ref(''); const notice=ref(''); const recovery=ref(''); let attempt=''
const dirty=computed(()=>creating.value || !!createId.value || dispatching.value || !!pendingDispatch.value || closing.value || !!pendingClose.value)
defineExpose({canSwitchProject:()=>!busy.value && !dirty.value && !recovery.value})
function reset():void { closure.value=null; closing.value=false; pendingClose.value=null; reauthenticationRequired.value=false; progress.value=null; progressCursor.value=null; uncertain.value=false; plans.value=null; cursor.value=null; plan.value=null; planItems.value=[]; cases.value=null; casesCursor.value=null; creating.value=false; title.value=''; createId.value=null; dispatching.value=false; memberQuery.value=''; members.value=null; membersIncomplete.value=false; targets.value=[]; dueDate.value=''; pendingDispatch.value=null; error.value=''; notice.value=''; recovery.value=''; attempt='' }
function toggleTarget(member:Member):void { const index=targets.value.findIndex(x=>x.issuer===member.issuer && x.subject===member.subject); if(index>=0) targets.value.splice(index,1); else if(targets.value.length<50) targets.value.push(member) }
function capture():string { return JSON.stringify({title:title.value || undefined,createId:createId.value,closure:pendingClose.value ?? (closing.value ? {planId:plan.value?.id} : undefined),dispatch:pendingDispatch.value ?? (dispatching.value ? {assignees:targets.value,dueDate:dueDate.value} : undefined)},null,2) }
watch(()=>[props.accessToken,props.selection?.tenant,props.selection?.project],(current,old)=>{const copy=old?.[0] && !current[0] && dirty.value ? capture() : ''; reset(); if(copy) { recovery.value=copy; reauthenticationRequired.value=true }})
function fail(cause:unknown):void { if(cause instanceof WorkflowError && (cause.status===401 || cause.status===403)) { const copy=dirty.value ? capture() : ''; const lastAttempt=attempt; reset(); attempt=lastAttempt; recovery.value=copy; reauthenticationRequired.value=cause.status===401 && !!copy; if(cause.status===401 && !copy) emit('session-expired') } error.value=cause instanceof Error ? cause.message : '操作失败。' }
async function load(more=false):Promise<void> {
 if(!props.active || !props.accessToken || !props.selection || busy.value || (more && !cursor.value)) return
 const token=props.accessToken,url=path.value,after=more ? cursor.value : null; busy.value=true; error.value=''
 try { const page=await workflowRequest<Page<Plan>>(token,`${url}/plans/page${after ? `?after=${encodeURIComponent(after)}` : ''}`); if(props.accessToken===token && path.value===url) { const previous=more ? plans.value ?? [] : []; const seen=new Set(previous.map(x=>x.id)); plans.value=[...previous,...page.items.filter(x=>!seen.has(x.id))]; cursor.value=page.nextCursor } }
 catch(e){if(props.accessToken===token && path.value===url) fail(e)} finally {busy.value=false}
}
watch(()=>[props.active,props.accessToken,props.selection?.tenant,props.selection?.project,busy.value],()=>{if(!props.active || !props.accessToken || !props.selection || plans.value || busy.value) return; const key=JSON.stringify([props.accessToken,path.value]); if(attempt===key)return; attempt=key; void load()},{immediate:true})
async function create():Promise<void> {
 if(busy.value || !manage.value || !title.value.trim()) return
 const token=props.accessToken,url=path.value; createId.value ??= crypto.randomUUID(); busy.value=true; error.value=''
 try { await workflowRequest(token,`${url}/plans`,'POST',{id:createId.value,title:title.value.trim()}); if(props.accessToken!==token || path.value!==url)return; creating.value=false; createId.value=null; title.value=''; notice.value='计划已创建。' }
 catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status)) createId.value=null; fail(e)}} finally {busy.value=false}
 if(props.accessToken===token && path.value===url && !dirty.value) await load()
}
async function open(item:Plan):Promise<void> {
 if(busy.value || dirty.value)return
 const token=props.accessToken,url=path.value; busy.value=true; error.value=''
 try { const rows=await workflowRequest<PlanItem[]>(token,`${url}/plans/${encodeURIComponent(item.id)}/cases`); if(props.accessToken===token && path.value===url){plan.value=item;planItems.value=rows;closure.value=null;progress.value=null;progressCursor.value=null;cases.value=null;casesCursor.value=null;uncertain.value=false} }
 catch(e){if(props.accessToken===token && path.value===url)fail(e)} finally{busy.value=false}
}
async function chooseCases(more=false):Promise<void> {
 if(busy.value || uncertain.value || !plan.value || !manage.value || (more && !casesCursor.value))return
 const token=props.accessToken,url=path.value,id=plan.value.id,after=more ? casesCursor.value : null; busy.value=true;error.value=''
 try{const page=await workflowRequest<Page<TestCase>>(token,`${url}/page${after ? `?after=${encodeURIComponent(after)}` : ''}`); if(props.accessToken===token && path.value===url && plan.value?.id===id){const previous=more ? cases.value ?? [] : [];const seen=new Set(previous.map(x=>x.id));cases.value=[...previous,...page.items.filter(x=>!seen.has(x.id))];casesCursor.value=page.nextCursor}}
 catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function changeCase(item:TestCase|PlanItem, remove=false):Promise<void> {
 if(busy.value || uncertain.value || !plan.value || !manage.value || plan.value.status!=='DRAFT')return
 const token=props.accessToken,url=path.value,current=plan.value; busy.value=true;error.value=''
 try{ const result=remove ? await workflowRequest<Plan>(token,`${url}/plans/${encodeURIComponent(current.id)}/cases/${encodeURIComponent((item as PlanItem).caseId)}?expectedVersion=${current.version}`,'DELETE') : await workflowRequest<Plan>(token,`${url}/plans/${encodeURIComponent(current.id)}/cases`,'POST',{caseId:(item as TestCase).id,caseVersion:(item as TestCase).version,expectedVersion:current.version}); if(props.accessToken!==token || path.value!==url)return; plan.value=result; if(plans.value) plans.value=plans.value.map(x=>x.id===result.id ? result : x); const rows=await workflowRequest<PlanItem[]>(token,`${url}/plans/${encodeURIComponent(current.id)}/cases`); if(props.accessToken===token && path.value===url){planItems.value=rows;cases.value=null} }
 catch(e){if(props.accessToken===token && path.value===url){fail(e); if(!(e instanceof WorkflowError) || ![401,403].includes(e.status)) { uncertain.value=true; error.value+=' 请刷新计划后核对。' }}} finally{busy.value=false}
}
async function refreshSelected():Promise<void> {
 if(busy.value || !plan.value || dirty.value)return
 const token=props.accessToken,url=path.value,id=plan.value.id; busy.value=true;error.value=''
 try { const latest=await workflowRequest<Plan>(token,`${url}/plans/${encodeURIComponent(id)}`); const rows=await workflowRequest<PlanItem[]>(token,`${url}/plans/${encodeURIComponent(id)}/cases`); if(props.accessToken===token && path.value===url && plan.value?.id===id){plan.value=latest;if(plans.value)plans.value=plans.value.map(x=>x.id===latest.id ? latest : x);planItems.value=rows;progress.value=null;progressCursor.value=null;cases.value=null;uncertain.value=false} }
 catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function loadClosure():Promise<void> {
 if(busy.value || !plan.value || plan.value.status!=='CLOSED')return
 const token=props.accessToken,url=path.value,id=plan.value.id;busy.value=true;error.value=''
 try{const rows=await workflowRequest<Closure[]>(token,`${url}/plans/${encodeURIComponent(id)}/closure`);if(props.accessToken===token && path.value===url && plan.value?.id===id)closure.value=rows}
 catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function loadProgress(more=false):Promise<void> {
 if(busy.value || !plan.value || !manage.value || (more && !progressCursor.value))return
 const token=props.accessToken,url=path.value,id=plan.value.id,after=more ? progressCursor.value : null;busy.value=true;error.value=''
 try{const page=await workflowRequest<Page<TestAssignment>>(token,`${url}/plans/${encodeURIComponent(id)}/assignments/page${after ? `?after=${encodeURIComponent(after)}` : ''}`);if(props.accessToken===token && path.value===url && plan.value?.id===id){const previous=more ? progress.value ?? [] : [];const seen=new Set(previous.map(x=>x.id));progress.value=[...previous,...page.items.filter(x=>!seen.has(x.id))];progressCursor.value=page.nextCursor}}
 catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function searchMembers():Promise<void>{
 if(busy.value || !props.selection || !dispatching.value)return
 const token=props.accessToken,url=path.value,base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`;busy.value=true;error.value=''
 try{const data=await workflowRequest<{members:Member[];incomplete:boolean}>(token,`${base}/members/choices?purpose=testing&query=${encodeURIComponent(memberQuery.value.trim())}`); if(props.accessToken===token && path.value===url){members.value=data.members;membersIncomplete.value=data.incomplete}}
 catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function closePlan():Promise<void>{
 if(busy.value || !plan.value || !manage.value || plan.value.status!=='ACTIVE')return
 const token=props.accessToken,url=path.value,current=plan.value;pendingClose.value ??= {requestId:crypto.randomUUID(),expectedVersion:current.version};busy.value=true;error.value=''
 try{const updated=await workflowRequest<Plan>(token,`${url}/plans/${encodeURIComponent(current.id)}/close`,'POST',pendingClose.value);if(props.accessToken!==token || path.value!==url)return;plan.value=updated;pendingClose.value=null;closing.value=false;notice.value='计划已结束。';progress.value=null;progressCursor.value=null}
 catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingClose.value=null;fail(e);if(e instanceof WorkflowError && e.status===409)error.value+=' 请确认所有待办已处理，并刷新计划详情。'}}finally{busy.value=false}
 if(props.accessToken===token && path.value===url && !dirty.value)await load()
}
async function dispatch():Promise<void>{
 if(busy.value || uncertain.value || !plan.value || !targets.value.length || !manage.value || !planItems.value.length)return
 const token=props.accessToken,url=path.value,current=plan.value;pendingDispatch.value ??= {requestId:crypto.randomUUID(),expectedVersion:current.version,...(targets.value.length===1 ? {assigneeIssuer:targets.value[0]!.issuer,assigneeSubject:targets.value[0]!.subject} : {assignees:targets.value.map(x=>({...x}))}),dueDate:dueDate.value || null};busy.value=true;error.value=''
 try{const updated=await workflowRequest<Plan>(token,`${url}/plans/${encodeURIComponent(current.id)}/${pendingDispatch.value.assignees ? 'dispatch-batch' : 'dispatch'}`,'POST',pendingDispatch.value);if(props.accessToken!==token || path.value!==url)return;plan.value=updated;pendingDispatch.value=null;dispatching.value=false;targets.value=[];members.value=null;notice.value=current.status==='DRAFT' ? '计划已发起，测试待办已生成。' : '已追加执行人，测试待办已生成。';progress.value=null;progressCursor.value=null;emit('assignments-changed')}
 catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingDispatch.value=null;fail(e);if(e instanceof WorkflowError && e.status===409) error.value+=' 执行人可能已在计划中，或计划已更新；请取消并刷新计划详情。'}}finally{busy.value=false}
 if(props.accessToken===token && path.value===url && !dirty.value)await load()
}
</script>
<template>
<section aria-label="测试计划">
 <div class="work-item-toolbar"><button class="button button-secondary" :disabled="busy || dirty" @click="load()">刷新计划</button><button v-if="manage" class="button button-primary" :disabled="busy || dirty" @click="creating=true">新建测试计划</button></div>
 <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
 <div v-if="recovery" class="workspace-form"><label>未保存内容<textarea :value="recovery" aria-label="未保存计划草稿" readonly rows="4" /></label><button class="button button-secondary" @click="recovery=''">清除本地草稿</button><button v-if="reauthenticationRequired" class="button button-primary" @click="emit('login-requested')">重新登录</button></div>
 <div v-if="creating" class="workspace-form"><label>计划名称<input v-model="title" aria-label="计划名称" maxlength="255" :disabled="busy || !!createId" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !title.trim()" @click="create">{{ createId ? '重试创建' : '创建计划' }}</button><button v-if="!createId" class="button button-secondary" :disabled="busy" @click="creating=false;title=''">取消</button></div><p v-if="createId">结果尚未确认，请重试同一请求。</p></div>
 <div v-if="plans" class="workspace-history record-list test-plan-list"><p v-if="!plans.length">暂无测试计划。</p><div v-else class="test-plan-header"><span>计划</span><span>状态</span><span>版本</span></div><div v-for="entry in plans" :key="entry.id" class="test-plan-row" :class="{ 'is-selected': plan?.id === entry.id }"><span class="record-title"><button class="record-title-button" :title="entry.title" :aria-label="`打开计划 ${entry.title}`" :disabled="busy || dirty" @click="open(entry)">{{ entry.title }}</button></span><span>{{ entry.status==='DRAFT' ? '草稿' : entry.status==='CLOSED' ? '已结束' : '已发起' }}</span><span>第 {{ entry.version }} 版</span></div><button v-if="cursor" class="button button-secondary" :disabled="busy || dirty" @click="load(true)">加载更多计划</button></div>
 <div v-if="plan" class="workspace-history"><div class="section-heading"><strong>{{ plan.title }} · {{ plan.status==='DRAFT' ? '草稿' : plan.status==='CLOSED' ? '已结束' : '已发起' }}</strong><div class="review-actions"><button class="button button-secondary" :disabled="busy || dirty" @click="refreshSelected">刷新计划详情</button><button v-if="plan.status==='CLOSED'" class="button button-secondary" :disabled="busy || dirty" @click="loadClosure">查看结束记录</button><button v-if="manage && plan.status!=='DRAFT'" class="button button-secondary" :disabled="busy || dirty" @click="loadProgress()">查看计划执行</button><button v-if="manage && plan.status==='ACTIVE'" class="button button-primary" :disabled="busy || dirty || uncertain" @click="dispatching=true">追加执行人</button><button v-if="manage && plan.status==='ACTIVE'" class="button button-secondary" :disabled="busy || dirty || uncertain" @click="closing=true">结束计划</button><button v-if="manage && plan.status==='DRAFT'" class="button button-secondary" :disabled="busy || dirty || uncertain || planItems.length >= 100" @click="chooseCases()">选择用例</button><button v-if="manage && plan.status==='DRAFT'" class="button button-primary" :disabled="busy || dirty || uncertain || !planItems.length" @click="dispatching=true">发起测试计划</button></div></div><p v-if="!planItems.length">暂无用例。</p><p v-if="planItems.length >= 100 && plan.status === 'DRAFT'">单次计划最多包含 100 个用例。</p><p v-for="item in planItems" :key="item.caseId" :title="item.title" class="requirement-detail-description">{{ item.title }} · 第 {{ item.caseVersion }} 版 <button v-if="manage && plan.status==='DRAFT'" class="button button-secondary" :disabled="busy || dirty || uncertain" :aria-label="`移除用例 ${item.title}`" @click="changeCase(item,true)">移除</button></p>
 <div v-if="cases" class="workspace-form"><p v-if="!cases.length">暂无用例。</p><div class="review-actions"><button v-for="item in cases" :key="item.id" class="button button-secondary" :title="item.title" :disabled="busy || planItems.some(x=>x.caseId===item.id)" :aria-label="`加入用例 ${item.title} 第 ${item.version} 版`" @click="changeCase(item)">{{ item.title }} · 第 {{ item.version }} 版</button></div><button v-if="casesCursor" class="button button-secondary" :disabled="busy" @click="chooseCases(true)">加载更多用例</button></div></div>
 <div v-if="closure" class="workspace-history"><strong>结束记录</strong><p v-if="!closure.length">暂无结束记录。</p><p v-for="entry in closure" :key="entry.requestId">{{ entry.actorSubject }}（{{ entry.actorIssuer }}） · {{ entry.closedAt }} UTC</p></div>
 <div v-if="progress" class="workspace-history"><strong>计划执行</strong><p v-if="!progress.length">暂无执行待办。</p><p v-for="row in progress" :key="row.id" :title="row.title" class="requirement-detail-description">{{ row.title }} · 第 {{ row.caseVersion }} 版 · {{ row.assigneeSubject }} · {{ row.status === 'CANCELLED' ? '已取消或交接' : row.status === 'COMPLETED' ? ({PASS:'通过',FAIL:'失败',SKIPPED:'跳过'} as Record<string,string>)[row.outcome ?? ''] ?? '已完成' : row.outcome === 'BLOCKED' ? '阻塞' : '待执行' }}</p><button v-if="progressCursor" class="button button-secondary" :disabled="busy || dirty" @click="loadProgress(true)">加载更多执行待办</button></div>
 <div v-if="closing" class="workspace-form"><p>结束后不能再追加执行人。请先完成或取消所有待处理的测试；结束不代表所有测试通过。</p><div class="review-actions"><button class="button button-primary" :disabled="busy" @click="closePlan">{{ pendingClose ? '重试结束' : '确认结束计划' }}</button><button v-if="!pendingClose" class="button button-secondary" :disabled="busy" @click="closing=false">返回</button></div><p v-if="pendingClose">结果尚未确认，请重试同一请求。</p></div>
 <div v-if="dispatching" class="workspace-form test-plan-dispatch"><p>{{ plan?.status === 'ACTIVE' ? '将按计划的固定用例版本，为所选执行人分别生成测试待办。' : '发起后计划用例版本固定，并生成个人测试待办。' }}</p><div class="workspace-row"><label>搜索执行人<input v-model="memberQuery" aria-label="搜索执行人" :disabled="busy || !!pendingDispatch" /></label><button class="button button-secondary" :disabled="busy || !!pendingDispatch" @click="searchMembers">搜索执行人</button></div><p v-if="membersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="members && !members.length && !membersIncomplete">没有可分派的测试人员。</p><div v-if="members" class="review-actions test-plan-members"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :title="member.issuer" :disabled="busy || !!pendingDispatch" :aria-label="`选择执行人 ${member.subject}（${member.issuer}）`" @click="toggleTarget(member)" :aria-pressed="targets.some(x=>x.issuer===member.issuer && x.subject===member.subject)">{{ member.subject }}</button></div><div v-if="targets.length" class="review-actions"><span>已选执行人（{{ targets.length }}/50）</span><button v-for="member in targets" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :title="member.issuer" :aria-label="`移除执行人 ${member.subject}（${member.issuer}）`" :disabled="busy || !!pendingDispatch" @click="toggleTarget(member)">{{ member.subject }} ×</button></div><label>截止日期（选填）<input v-model="dueDate" type="date" aria-label="计划截止日期" :disabled="busy || !!pendingDispatch" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !targets.length" @click="dispatch">{{ pendingDispatch ? '重试提交' : plan?.status === 'ACTIVE' ? '确认追加执行人' : '确认发起计划' }}</button><button v-if="!pendingDispatch" class="button button-secondary" :disabled="busy" @click="dispatching=false;targets=[];members=null">取消</button></div><p v-if="pendingDispatch">结果尚未确认，请重试同一请求。</p></div>
</section>
</template>
