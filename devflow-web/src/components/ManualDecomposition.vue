<script setup lang="ts">
import {recoveryIdentity} from '../recoveryIdentity'
import { computed, nextTick, onBeforeUnmount, ref, useId, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { useObjectNumbers } from '../useObjectNumbers'

const props = defineProps<{ accessToken: string; tenant: string; project: string; requirement: { id: string; version: number; title: string }; planningEnabled?: boolean; priorityEnabled?: boolean; publicNumberEnabled?:boolean }>()
const emit = defineEmits<{ close: []; 'open-work-item':[id:string]; 'session-expired': []; 'login-requested': []; 'access-denied':[status:number,copy:string]; 'tasks-may-have-changed': [scope: { tenant: string; project: string }] }>()
type Planning = { assigneeIssuer: string | null; assigneeSubject: string | null; startDate: string | null; dueDate: string | null; priority?: 'LOW'|'NORMAL'|'HIGH'|'URGENT' }
type Task = { id: string; title: string; planning?: Planning }
type Member = { issuer:string;subject:string; displayName?:string|null }
type Result = { id: string; outcome: 'LINKED' | 'LINK_PENDING' | 'LINK_CONFLICT' | 'CREATE_FAILED' | 'CREATE_CONFLICT' | 'CREATE_REJECTED' | 'ASSIGNEE_UNAVAILABLE' | 'LINKED_SOURCE_CHANGED' | 'SOURCE_CHANGED' | 'LINKED_SOURCE_UNVERIFIED' | 'SOURCE_UNVERIFIED' }
const descriptionPrefix=useId()
const text = ref(''); const candidates = ref<Task[]>([]); const results = ref<Result[] | null>(null)
const frozen = ref(false); const busy = ref(false); const error = ref(''); const expired = ref(false); const stale = ref(false); const storageWarning = ref(false)
const recoveryLocked=ref(false);const recoveryError=ref('');let recoveryValue:{version:number;tasks:Task[];results:Result[]|null;stale:boolean}|null=null
const selecting=ref<string|null>(null), memberQuery=ref(''), members=ref<Member[]|null>(null), membersIncomplete=ref(false),memberBusy=ref(false)
let memberGeneration=0
const memberNames=ref<Record<string,string>>({})
function assigneeLabel(planning:Planning):string {
 if(!planning.assigneeSubject || !planning.assigneeIssuer)return '未指定负责人'
 return memberNames.value[JSON.stringify([planning.assigneeIssuer,planning.assigneeSubject])] || (/^[0-9a-f]{8}-[0-9a-f-]{27,}$/i.test(planning.assigneeSubject) ? '已指定负责人' : planning.assigneeSubject)
}
const editingId=ref<string|null>(null), editingTitle=ref(''), adding=ref(false)
const bulkDueDate=ref('')
const checks=ref<Record<string,string>>({})
const titleInput=ref<HTMLInputElement|null>(null)
const savedVersion = ref(props.requirement.version); let generation = 0
function validPlanDate(value:string):boolean{return /^\d{4}-\d{2}-\d{2}$/.test(value) && value>='1000-01-01' && !Number.isNaN(Date.parse(`${value}T00:00:00Z`)) && new Date(`${value}T00:00:00Z`).toISOString().slice(0,10)===value}
const outcomes = new Set(['LINKED', 'LINK_PENDING', 'LINK_CONFLICT', 'CREATE_FAILED', 'CREATE_CONFLICT', 'CREATE_REJECTED', 'ASSIGNEE_UNAVAILABLE', 'LINKED_SOURCE_CHANGED', 'SOURCE_CHANGED', 'LINKED_SOURCE_UNVERIFIED', 'SOURCE_UNVERIFIED'])
function validPlanning(value:unknown):boolean{if(value===undefined)return true;if(!value || typeof value!=='object')return false;const p=value as Record<string,unknown>;const identity=(x:unknown)=>typeof x==='string' && !!x.trim() && x.length<=255;const date=(x:unknown)=>x===null || (typeof x==='string' && validPlanDate(x));return (p.priority===undefined || ['LOW','NORMAL','HIGH','URGENT'].includes(String(p.priority))) && ((p.assigneeIssuer===null && p.assigneeSubject===null) || (identity(p.assigneeIssuer) && identity(p.assigneeSubject))) && date(p.startDate) && date(p.dueDate) && (!(typeof p.startDate==='string' && typeof p.dueDate==='string') || p.startDate<=p.dueDate)}
function storageKey():string|null{const id=recoveryIdentity(props.accessToken);return id ? `devflow:manual-tasks:${JSON.stringify([id.issuer,id.subject,props.tenant,props.project,props.requirement.id])}` : null}
function persist(): void { try { const key=storageKey(); if(!key)throw new Error(); sessionStorage.setItem(key,JSON.stringify({version:savedVersion.value,tasks:candidates.value,results:results.value,stale:stale.value})); storageWarning.value=false } catch { storageWarning.value=true } }
function clearSaved(): void { try { const key=storageKey();if(key)sessionStorage.removeItem(key) } catch { /* 当前会话无法访问存储 */ } }
function close(): void { if(busy.value)return; clearSaved();emit('close') }
async function restoreSaved(value:{version:number;tasks:Task[];results:Result[]|null;stale:boolean}):Promise<void>{
 const seq=generation,token=props.accessToken,base=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}`;recoveryLocked.value=true;recoveryError.value='';busy.value=true
 try{const permissions=await workflowRequest<string[]>(token,`${base}/my-permissions`);if(seq!==generation)return;if(!Array.isArray(permissions)||!permissions.includes('VIEW')||!permissions.includes('CREATE_WORK_ITEM')||!permissions.includes('UPDATE_WORK_ITEM'))throw new WorkflowError(403)
 const page=await workflowRequest<{items:{version:number}[]}>(token,`${base}/requirements/${encodeURIComponent(props.requirement.id)}/versions/page?limit=1`);if(seq!==generation)return;const latest=page?.items?.[0]?.version;if(typeof latest!=='number'||!Number.isSafeInteger(latest)||latest<1)throw new Error('invalid requirement version');savedVersion.value=value.version;candidates.value=value.tasks;results.value=value.results;text.value=value.tasks.map(task=>task.title).join('\n');frozen.value=true;stale.value=value.stale||value.version!==latest||value.version!==props.requirement.version;error.value=stale.value?'需求版本已变化，请复制草稿并核对已创建任务。':'已恢复上次未确认的分解，请核对后重试。';recoveryLocked.value=false
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status)){expired.value=true;emit('access-denied',cause.status,'');recoveryError.value='当前账号无权恢复分解请求。'}else recoveryError.value='暂时无法核对权限和需求版本，请重试。'}finally{if(seq===generation)busy.value=false}
}
function retryRestore():void{if(!busy.value && !expired.value && recoveryValue)void restoreSaved(recoveryValue)}
function deferRecovery():void{generation++;busy.value=false;emit('close')}
function denied(status:number):void{const copy=JSON.stringify({tenant:props.tenant,project:props.project,requirement:props.requirement.id,version:savedVersion.value,text:text.value,tasks:candidates.value,results:results.value},null,2);generation++;members.value=null;membersIncomplete.value=false;selecting.value=null;emit('access-denied',status,copy);text.value='';candidates.value=[];results.value=null;frozen.value=false;busy.value=false;expired.value=true;error.value='当前账号无权继续处理。'}
watch(()=>[props.accessToken,props.tenant,props.project,props.requirement.id,props.requirement.version],()=>{
  generation++;memberGeneration++;memberBusy.value=false;text.value='';candidates.value=[];results.value=null;checks.value={};memberNames.value={};frozen.value=false;busy.value=false;error.value='';expired.value=false;stale.value=false;storageWarning.value=false;selecting.value=null;memberQuery.value='';members.value=null;membersIncomplete.value=false;editingId.value=null;editingTitle.value='';adding.value=false;bulkDueDate.value='';recoveryLocked.value=false;recoveryError.value='';recoveryValue=null;savedVersion.value=props.requirement.version
  try { const key=storageKey(), raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!Number.isSafeInteger(value.version) || value.version<1 || !Array.isArray(value.tasks) || !value.tasks.length || value.tasks.length>50 || value.tasks.some((item:Task)=>typeof item?.id!=='string' || !item.id || typeof item.title!=='string' || !item.title.trim() || item.title.length>255 || !validPlanning(item.planning)) || new Set(value.tasks.map((item:Task)=>item.id)).size!==value.tasks.length || (value.results!==null && (!Array.isArray(value.results) || value.results.length!==value.tasks.length || new Set(value.results.map((item:Result)=>item.id)).size!==value.tasks.length || value.results.some((item:Result)=>!value.tasks.some((task:Task)=>task.id===item.id) || !outcomes.has(item.outcome)))) || typeof value.stale!=='boolean')return
    recoveryValue=value;void restoreSaved(value)
  } catch { storageWarning.value=true }
},{immediate:true})
onBeforeUnmount(()=>{generation++})
const canSwitch = computed(() => !busy.value && !recoveryLocked.value && !frozen.value && !text.value.trim())
const completed = computed(() => !busy.value && !expired.value && !stale.value && !!results.value?.length && results.value.every(result=>result.outcome==='LINKED'))
const {numbers}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled && completed.value,token:()=>props.accessToken,selection:()=>({tenant:props.tenant,project:props.project,name:''}),ids:()=>completed.value?candidates.value.map(item=>item.id):[],resource:'work-items',denied})
function canOpenTask(id:string):boolean {
  if(busy.value || expired.value || !candidates.value.some(item=>item.id===id) || (!completed.value && storageWarning.value))return false
  const outcome=results.value?.find(result=>result.id===id)?.outcome
  return outcome==='LINKED' || outcome==='LINKED_SOURCE_CHANGED' || outcome==='LINKED_SOURCE_UNVERIFIED'
}
function openTask(id:string):void { if(!canOpenTask(id))return;if(completed.value)clearSaved();emit('open-work-item',id) }
function draftSnapshot():string{return text.value.trim() || candidates.value.length ? JSON.stringify({tenant:props.tenant,project:props.project,requirement:props.requirement.id,version:savedVersion.value,text:text.value,tasks:candidates.value,results:results.value},null,2) : ''}
defineExpose({ canSwitch: () => canSwitch.value, draftSnapshot })
const outcomeLabel = (outcome: Result['outcome']): string => ({ LINKED: '已创建并关联', LINK_PENDING: '已创建，关联待重试', LINK_CONFLICT: '关联冲突，请检查现有工作项', CREATE_FAILED: '创建未确认，请检查后重试', CREATE_CONFLICT: '任务编号或创建内容冲突，请核对现有工作项', CREATE_REJECTED: '任务信息不符合要求，请核对后重新分解', ASSIGNEE_UNAVAILABLE: '负责人当前不可用，请先核对任务是否已创建', LINKED_SOURCE_CHANGED: '已创建并关联，但需求版本已变化', SOURCE_CHANGED: '本次未处理：需求版本已变化，请核对已有任务', LINKED_SOURCE_UNVERIFIED: '已创建并关联，需求版本核验待重试', SOURCE_UNVERIFIED: '本次未处理：需求版本暂无法核验，请核对已有任务' })[outcome]
function preview(): void {
  if (busy.value || frozen.value) return
  const lines = text.value.split(/\r?\n/).map(value => value.trim()).filter(Boolean)
  if (!lines.length || lines.length > 50 || lines.some(value => value.length > 255)) { error.value = '请输入 1 至 50 项任务，每项不超过 255 字。'; return }
  selecting.value=null;members.value=null;memberQuery.value='';membersIncomplete.value=false
  candidates.value = lines.map(title => ({ id: crypto.randomUUID(), title, ...(props.planningEnabled ? {planning:{assigneeIssuer:null,assigneeSubject:null,startDate:null,dueDate:null,...(props.priorityEnabled?{priority:'NORMAL' as const}:{})}} : {}) })); error.value = ''
}
function beginEdit(item:Task):void{if(busy.value||frozen.value||selecting.value)return;editingId.value=item.id;editingTitle.value=item.title;adding.value=false;error.value='';void nextTick(()=>titleInput.value?.focus())}
function beginAdd():void{if(busy.value||frozen.value||selecting.value||candidates.value.length>=50)return;editingId.value=null;editingTitle.value='';adding.value=true;error.value='';void nextTick(()=>titleInput.value?.focus())}
function cancelEdit():void{editingId.value=null;editingTitle.value='';adding.value=false;error.value=''}
function saveTitle():void{const title=editingTitle.value.trim();if(!title || title.length>255 || /[\r\n]/.test(title)){error.value='请输入不超过 255 字的单行任务标题。';return}if(adding.value){if(candidates.value.length>=50)return;candidates.value.push({id:crypto.randomUUID(),title,...(props.planningEnabled?{planning:{assigneeIssuer:null,assigneeSubject:null,startDate:null,dueDate:null,...(props.priorityEnabled?{priority:'NORMAL' as const}:{})}}:{})})}else{const task=candidates.value.find(item=>item.id===editingId.value);if(!task)return;task.title=title}text.value=candidates.value.map(item=>item.title).join('\n');cancelEdit()}
function removeTask(item:Task):void{if(busy.value||frozen.value||editingId.value||adding.value||selecting.value)return;candidates.value=candidates.value.filter(candidate=>candidate.id!==item.id);text.value=candidates.value.map(candidate=>candidate.title).join('\n');error.value=''}
function fillMissingDueDates():void{if(busy.value||frozen.value||editingId.value||adding.value||selecting.value||!bulkDueDate.value)return;if(!validPlanDate(bulkDueDate.value)){error.value='请输入 1000-01-01 至 9999-12-31 的有效日期。';return}const targets=candidates.value.filter(item=>item.planning && !item.planning.dueDate);if(targets.some(item=>item.planning!.startDate && item.planning!.startDate>bulkDueDate.value)){error.value='批量完成日期不能早于任务的计划开始日期，请先调整。';return}for(const task of targets)task.planning!.dueDate=bulkDueDate.value;error.value=''}
function closeMemberPicker():void{memberGeneration++;memberBusy.value=false;selecting.value=null;members.value=null;membersIncomplete.value=false;error.value=''}
function openMemberPicker(target:string):void{if(busy.value||frozen.value||selecting.value)return;selecting.value=target;memberQuery.value='';members.value=null;membersIncomplete.value=false;void searchMembers()}
async function searchMembers():Promise<void>{if(!selecting.value||busy.value||frozen.value)return;const seq=generation,memberSeq=++memberGeneration,token=props.accessToken,target=selecting.value,path=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/members/choices?query=${encodeURIComponent(memberQuery.value.trim())}`;memberBusy.value=true;members.value=null;membersIncomplete.value=false;error.value='';const current=()=>seq===generation&&memberSeq===memberGeneration&&token===props.accessToken&&target===selecting.value;try{const result=await workflowRequest<{members:Member[];incomplete:boolean}>(token,path);if(!current())return;members.value=result.members;membersIncomplete.value=result.incomplete}catch(e){if(current()){if(e instanceof WorkflowError&&[401,403].includes(e.status))denied(e.status);else error.value='负责人暂时无法查询，请重试。'}}finally{if(current())memberBusy.value=false}}
function chooseMember(member:Member|null):void{if(frozen.value || busy.value || (member && memberBusy.value))return;const tasks=selecting.value==='unassigned'?candidates.value.filter(item=>item.planning && !item.planning.assigneeSubject):candidates.value.filter(item=>item.id===selecting.value && item.planning);if(!tasks.length || (selecting.value==='unassigned' && !member))return;if(member?.displayName?.trim())memberNames.value[JSON.stringify([member.issuer,member.subject])]=member.displayName.trim();for(const task of tasks){task.planning!.assigneeIssuer=member?.issuer ?? null;task.planning!.assigneeSubject=member?.subject ?? null}closeMemberPicker()}
async function checkExisting():Promise<void>{
 if(busy.value||expired.value||!frozen.value||!candidates.value.length)return
 const seq=generation,token=props.accessToken,base=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/work-items`;busy.value=true;checks.value={}
 try{for(const task of candidates.value){
  try{const item=await workflowRequest<{id:{value:string}}>(token,`${base}/${encodeURIComponent(task.id)}`);if(seq!==generation||token!==props.accessToken)return;if(item?.id?.value!==task.id)throw new Error('invalid work item');const result=await workflowRequest<{link:{requirementId:string;requirementVersion:number}|null}>(token,`${base}/${encodeURIComponent(task.id)}/requirement-link`);if(seq!==generation||token!==props.accessToken)return;const link=result?.link;if(link===null)checks.value[task.id]='查询时已存在 · 未关联需求';else if(link && typeof link.requirementId==='string' && Number.isSafeInteger(link.requirementVersion) && link.requirementVersion>0)checks.value[task.id]=link.requirementId===props.requirement.id?`查询时已存在 · 关联当前需求第 ${link.requirementVersion} 版`:'查询时已存在 · 已关联其他需求';else throw new Error('invalid link')}
  catch(e){if(seq!==generation||token!==props.accessToken)return;if(e instanceof WorkflowError&&[401,403].includes(e.status)){denied(e.status);return}checks.value[task.id]='暂无法核实，请稍后重试'}
 }}finally{if(seq===generation)busy.value=false}
}
async function submit(): Promise<void> {
  if (busy.value || expired.value || stale.value || selecting.value || editingId.value || adding.value || !candidates.value.length) return
  if (candidates.value.some(item=>item.planning && [item.planning.startDate,item.planning.dueDate].some(value=>value!==null && !validPlanDate(value)))) { error.value='请输入 1000-01-01 至 9999-12-31 的有效日期。';return }
  if (candidates.value.some(item=>item.planning && item.planning.startDate && item.planning.dueDate && item.planning.startDate>item.planning.dueDate)) { error.value='计划完成日期不能早于开始日期。';return }
  if (candidates.value.some(item=>item.planning?.priority !== undefined) && !props.priorityEnabled) { error.value='当前服务不支持恢复任务优先级，请保留草稿并核对。';return }
  if (candidates.value.some(item=>item.planning) && !props.planningEnabled) { error.value='当前服务不支持恢复任务安排，请复制草稿核对。';return }
  frozen.value = true; busy.value = true; error.value = ''; const seq=generation; persist()
  const path = `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/requirements/${encodeURIComponent(props.requirement.id)}/manual-tasks`
  try {
    const received = await workflowRequest<Result[]>(props.accessToken, path, 'POST', { requirementVersion: savedVersion.value, tasks: candidates.value })
    if(seq!==generation)return
    if (!Array.isArray(received) || received.length !== candidates.value.length || new Set(received.map(value => value.id)).size !== candidates.value.length || received.some(value => !candidates.value.some(item => item.id === value.id) || !outcomes.has(value.outcome))) throw new WorkflowError(0)
    results.value = received
    if (received.some(value => value.outcome === 'LINKED_SOURCE_CHANGED' || value.outcome === 'SOURCE_CHANGED')) {
      stale.value = true; error.value = '需求版本在执行期间发生变化，请核对已创建任务并复制结果，重新查看最新需求。'
    }
    if(received.every(value=>value.outcome==='LINKED'))clearSaved();else persist()
  } catch (cause) {
    if(seq!==generation)return
    if (cause instanceof WorkflowError && [401,403].includes(cause.status)) { persist(); emit('tasks-may-have-changed',{tenant:props.tenant,project:props.project}); denied(cause.status); return }
    if (cause instanceof WorkflowError && cause.status === 409) stale.value = true
    error.value = stale.value ? '需求版本已变化，请复制草稿，重新查看最新需求后再分解。' : cause instanceof WorkflowError && cause.status === 403 ? '当前账号无权继续处理。请保留草稿并联系项目管理员。' : '结果暂未确认；请保留草稿，使用相同任务编号重试核对。'
    persist()
  } finally { if(seq===generation){busy.value = false; emit('tasks-may-have-changed', { tenant: props.tenant, project: props.project })} }
}
</script>

<template>
  <div class="workspace-form" aria-label="需求任务分解">
    <div v-if="recoveryLocked"><p role="status">{{ recoveryError || '正在核对权限和需求版本…' }}</p><div class="review-actions"><button v-if="recoveryError && !expired" class="button button-secondary" type="button" :disabled="busy" @click="retryRestore">重新核对</button><button class="button button-secondary" type="button" @click="deferRecovery">稍后核对</button></div></div>
    <template v-else>
    <p>为「{{ requirement.title }}」第 {{ savedVersion }} 版手工分解任务，每行一项。提交前请核对需求版本。</p>
    <label v-if="!frozen && !candidates.length">候选任务<textarea v-model="text" aria-label="候选任务" rows="4" :disabled="busy" /></label>
    <div class="review-actions"><button v-if="!frozen && !candidates.length" class="button button-secondary" type="button" :disabled="busy || !text.trim()" @click="preview">预览候选任务</button><button v-if="!frozen" class="button button-secondary" type="button" :disabled="busy" @click="close">取消分解</button></div>
    <div v-if="candidates.length" class="workspace-history"><p>候选任务 · {{ candidates.length }} 项</p><ul><li v-for="item in candidates" :key="item.id" class="manual-task-row"><button v-if="canOpenTask(item.id)" type="button" class="record-title-button" :aria-label="`打开任务 ${item.title}`" @click="openTask(item.id)">{{ item.title }}</button><span v-else>{{ item.title }}</span><span v-if="numbers[item.id]" class="workspace-meta">TASK-{{ String(numbers[item.id]).padStart(5, '0') }}</span><span v-if="results">{{ outcomeLabel(results.find(result => result.id === item.id)?.outcome ?? 'CREATE_FAILED') }}</span><span v-if="checks[item.id]" class="workspace-meta">{{ checks[item.id] }}</span><div v-if="!frozen" class="review-actions"><button class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding" :aria-label="`编辑任务 ${item.title}`" @click="beginEdit(item)">编辑</button><button class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding" :aria-label="`移除任务 ${item.title}`" @click="removeTask(item)">移除</button></div><div v-if="item.planning && !frozen" class="review-actions"><label v-if="priorityEnabled">优先级<select :value="item.planning.priority ?? 'NORMAL'" @change="item.planning.priority=($event.target as HTMLSelectElement).value as NonNullable<Planning['priority']>" :aria-label="`${item.title} 优先级`" :disabled="busy || !!editingId || adding"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option><option value="URGENT">紧急</option></select></label><button class="button button-secondary" type="button" :disabled="busy || !!editingId || adding" :aria-label="`为 ${item.title} 选择负责人`" :aria-describedby="`${descriptionPrefix}-assignee-${item.id}`" @click="openMemberPicker(item.id)">{{ item.planning.assigneeSubject ? assigneeLabel(item.planning) : '选择负责人' }}<span class="sr-only" :id="`${descriptionPrefix}-assignee-${item.id}`">当前负责人：{{ assigneeLabel(item.planning) }}</span></button><label>计划开始<input type="date" min="1000-01-01" max="9999-12-31" :aria-label="`${item.title} 计划开始`" :value="item.planning.startDate || ''" :disabled="busy || !!editingId || adding" @input="item.planning.startDate=($event.target as HTMLInputElement).value || null" /></label><label>计划完成<input type="date" min="1000-01-01" max="9999-12-31" :aria-label="`${item.title} 计划完成`" :value="item.planning.dueDate || ''" :disabled="busy || !!editingId || adding" @input="item.planning.dueDate=($event.target as HTMLInputElement).value || null" /></label></div><span v-if="item.planning && frozen">{{ item.planning.priority ? ({LOW:'低',NORMAL:'普通',HIGH:'高',URGENT:'紧急'}[item.planning.priority] + ' · ') : '' }}{{ assigneeLabel(item.planning) }} · {{ item.planning.startDate || '未设开始' }} — {{ item.planning.dueDate || '未设完成' }}</span></li></ul>
      <div v-if="(editingId || adding) && !frozen" class="workspace-form"><label>{{ adding ? '新增任务标题' : '修改任务标题' }}<input ref="titleInput" v-model="editingTitle" :aria-label="adding ? '新增候选任务标题' : '编辑候选任务标题'" maxlength="255" :disabled="busy" @keydown.enter.prevent="saveTitle" /></label><div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="saveTitle">{{ adding ? '确认添加任务' : '保存任务标题' }}</button><button class="button button-secondary" type="button" :disabled="busy" @click="cancelEdit">取消编辑</button></div></div>
      <div v-if="selecting && !frozen" class="workspace-form"><label>搜索负责人<input v-model="memberQuery" aria-label="搜索任务负责人" maxlength="120" :disabled="busy" @keydown.enter.prevent="searchMembers" /></label><div class="review-actions"><button class="button button-secondary" type="button" :disabled="busy" @click="searchMembers">搜索任务负责人</button><button v-if="selecting!=='unassigned'" class="button button-secondary" type="button" :disabled="busy" @click="chooseMember(null)">不指定</button><button class="button button-secondary" type="button" :disabled="busy" @click="closeMemberPicker">取消</button></div><p v-if="memberBusy" role="status">正在加载成员…</p><p v-if="membersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="members && !members.length && !membersIncomplete">没有可选择的项目成员。</p><div v-if="members" class="review-actions"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" type="button" :disabled="busy" :aria-label="`选择任务负责人 ${member.displayName || member.subject}（${member.issuer}）`" @click="chooseMember(member)">{{ member.displayName || member.subject }}</button></div></div>
      <p v-if="frozen && !completed" class="workspace-meta">结果以逐项状态为准；重试会沿用相同任务编号，不会覆盖不同的需求关联。</p><button v-if="frozen && (error || results?.some(result => result.outcome !== 'LINKED'))" class="button button-secondary" type="button" :disabled="busy || expired" @click="checkExisting">核对已有任务</button>
      <div v-if="!frozen && planningEnabled" class="review-actions manual-bulk-date"><label>批量计划完成日期<input v-model="bulkDueDate" type="date" min="1000-01-01" max="9999-12-31" aria-label="批量计划完成日期" :disabled="busy || !!selecting || !!editingId || adding" /></label><button class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding || !bulkDueDate || !candidates.some(item=>item.planning && !item.planning.dueDate)" @click="fillMissingDueDates">填充未设置的完成日期</button></div>
      <div class="review-actions"><button v-if="!completed" class="button button-primary" type="button" :disabled="busy || expired || stale || !!selecting || !!editingId || adding || !!results?.every(result => result.outcome === 'LINKED')" @click="submit">{{ frozen ? '重试核对结果' : '确认创建任务' }}</button><button v-if="!frozen && planningEnabled" class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding || !candidates.some(item=>item.planning && !item.planning.assigneeSubject)" @click="openMemberPicker('unassigned')">为未指定任务选择负责人</button><button v-if="!frozen && !adding && !editingId" class="button button-secondary" type="button" :disabled="busy || !!selecting || candidates.length>=50" @click="beginAdd">添加候选任务</button><button v-if="results" class="button button-secondary" type="button" :disabled="busy" @click="close">结束并关闭</button></div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="storageWarning" class="workspace-alert">当前会话无法保存重试信息，请在刷新前复制草稿并核对结果。</p>
    <div v-if="frozen && (error || results?.some(result => result.outcome !== 'LINKED'))" class="workspace-form"><p>部分任务可能已经创建，请先复制编号和结果，核对后再结束。</p><textarea :value="JSON.stringify({ tenant, project, requirement: requirement.id, version: savedVersion, tasks: candidates, results }, null, 2)" aria-label="分解草稿备份" readonly rows="6" /><button v-if="expired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else-if="!results" class="button button-secondary" type="button" :disabled="busy" @click="close">放弃重试并关闭</button></div>
    </template>
  </div>
</template>
