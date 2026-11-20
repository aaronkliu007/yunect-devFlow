<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string; tenant: string; project: string; requirement: { id: string; version: number; title: string }; planningEnabled?: boolean }>()
const emit = defineEmits<{ close: []; 'session-expired': []; 'login-requested': []; 'tasks-may-have-changed': [scope: { tenant: string; project: string }] }>()
type Planning = { assigneeIssuer: string | null; assigneeSubject: string | null; startDate: string | null; dueDate: string | null }
type Task = { id: string; title: string; planning?: Planning }
type Member = { issuer:string;subject:string }
type Result = { id: string; outcome: 'LINKED' | 'LINK_PENDING' | 'LINK_CONFLICT' | 'CREATE_FAILED' | 'CREATE_CONFLICT' | 'CREATE_REJECTED' | 'ASSIGNEE_UNAVAILABLE' | 'LINKED_SOURCE_CHANGED' | 'SOURCE_CHANGED' | 'LINKED_SOURCE_UNVERIFIED' | 'SOURCE_UNVERIFIED' }
const text = ref(''); const candidates = ref<Task[]>([]); const results = ref<Result[] | null>(null)
const frozen = ref(false); const busy = ref(false); const error = ref(''); const expired = ref(false); const stale = ref(false); const storageWarning = ref(false)
const selecting=ref<string|null>(null), memberQuery=ref(''), members=ref<Member[]|null>(null), membersIncomplete=ref(false)
const editingId=ref<string|null>(null), editingTitle=ref(''), adding=ref(false)
const titleInput=ref<HTMLInputElement|null>(null)
const savedVersion = ref(props.requirement.version); let generation = 0
const outcomes = new Set(['LINKED', 'LINK_PENDING', 'LINK_CONFLICT', 'CREATE_FAILED', 'CREATE_CONFLICT', 'CREATE_REJECTED', 'ASSIGNEE_UNAVAILABLE', 'LINKED_SOURCE_CHANGED', 'SOURCE_CHANGED', 'LINKED_SOURCE_UNVERIFIED', 'SOURCE_UNVERIFIED'])
function validPlanning(value:unknown):boolean{if(value===undefined)return true;if(!value || typeof value!=='object')return false;const p=value as Record<string,unknown>;const identity=(x:unknown)=>typeof x==='string' && !!x.trim() && x.length<=255;const date=(x:unknown)=>x===null || (typeof x==='string' && /^\d{4}-\d{2}-\d{2}$/.test(x) && x>='1000-01-01' && !Number.isNaN(Date.parse(`${x}T00:00:00Z`)) && new Date(`${x}T00:00:00Z`).toISOString().slice(0,10)===x);return ((p.assigneeIssuer===null && p.assigneeSubject===null) || (identity(p.assigneeIssuer) && identity(p.assigneeSubject))) && date(p.startDate) && date(p.dueDate) && (!(typeof p.startDate==='string' && typeof p.dueDate==='string') || p.startDate<=p.dueDate)}
function storageKey(): string | null {
  try { const part=props.accessToken.split('.')[1]; if(!part)return null; const bytes=Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0)); const identity=JSON.parse(new TextDecoder().decode(bytes)); if(typeof identity.iss!=='string' || !identity.iss || typeof identity.sub!=='string' || !identity.sub)return null; return `devflow:manual-tasks:${JSON.stringify([identity.iss,identity.sub,props.tenant,props.project,props.requirement.id])}` } catch { return null }
}
function persist(): void { try { const key=storageKey(); if(!key)throw new Error(); sessionStorage.setItem(key,JSON.stringify({version:savedVersion.value,tasks:candidates.value,results:results.value,stale:stale.value})); storageWarning.value=false } catch { storageWarning.value=true } }
function clearSaved(): void { try { const key=storageKey();if(key)sessionStorage.removeItem(key) } catch { /* 当前会话无法访问存储 */ } }
function close(): void { if(busy.value)return; clearSaved();emit('close') }
watch(()=>[props.accessToken,props.tenant,props.project,props.requirement.id,props.requirement.version],()=>{
  generation++;text.value='';candidates.value=[];results.value=null;frozen.value=false;busy.value=false;error.value='';expired.value=false;stale.value=false;storageWarning.value=false;selecting.value=null;memberQuery.value='';members.value=null;membersIncomplete.value=false;editingId.value=null;editingTitle.value='';adding.value=false;savedVersion.value=props.requirement.version
  try { const key=storageKey(), raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!Number.isSafeInteger(value.version) || value.version<1 || !Array.isArray(value.tasks) || !value.tasks.length || value.tasks.length>50 || value.tasks.some((item:Task)=>typeof item?.id!=='string' || !item.id || typeof item.title!=='string' || !item.title.trim() || item.title.length>255 || !validPlanning(item.planning)) || new Set(value.tasks.map((item:Task)=>item.id)).size!==value.tasks.length || (value.results!==null && (!Array.isArray(value.results) || value.results.length!==value.tasks.length || new Set(value.results.map((item:Result)=>item.id)).size!==value.tasks.length || value.results.some((item:Result)=>!value.tasks.some((task:Task)=>task.id===item.id) || !outcomes.has(item.outcome)))) || typeof value.stale!=='boolean')return
    savedVersion.value=value.version;candidates.value=value.tasks;results.value=value.results;text.value=value.tasks.map((task:Task)=>task.title).join('\n');frozen.value=true;stale.value=value.stale || value.version!==props.requirement.version;error.value=stale.value?'需求版本已变化，请复制草稿并核对已创建任务。':'已恢复上次未确认的分解，请核对后重试。'
  } catch { storageWarning.value=true }
},{immediate:true})
onBeforeUnmount(()=>{generation++})
const canSwitch = computed(() => !busy.value && !frozen.value && !text.value.trim())
defineExpose({ canSwitch: () => canSwitch.value })
const outcomeLabel = (outcome: Result['outcome']): string => ({ LINKED: '已创建并关联', LINK_PENDING: '已创建，关联待重试', LINK_CONFLICT: '关联冲突，请检查现有工作项', CREATE_FAILED: '创建未确认，请检查后重试', CREATE_CONFLICT: '任务编号或创建内容冲突，请核对现有工作项', CREATE_REJECTED: '任务信息不符合要求，请核对后重新分解', ASSIGNEE_UNAVAILABLE: '负责人当前不可用，请先核对任务是否已创建', LINKED_SOURCE_CHANGED: '已创建并关联，但需求版本已变化', SOURCE_CHANGED: '本次未处理：需求版本已变化，请核对已有任务', LINKED_SOURCE_UNVERIFIED: '已创建并关联，需求版本核验待重试', SOURCE_UNVERIFIED: '本次未处理：需求版本暂无法核验，请核对已有任务' })[outcome]
function preview(): void {
  if (busy.value || frozen.value) return
  const lines = text.value.split(/\r?\n/).map(value => value.trim()).filter(Boolean)
  if (!lines.length || lines.length > 50 || lines.some(value => value.length > 255)) { error.value = '请输入 1 至 50 项任务，每项不超过 255 字。'; return }
  selecting.value=null;members.value=null;memberQuery.value='';membersIncomplete.value=false
  candidates.value = lines.map(title => ({ id: crypto.randomUUID(), title, ...(props.planningEnabled ? {planning:{assigneeIssuer:null,assigneeSubject:null,startDate:null,dueDate:null}} : {}) })); error.value = ''
}
function beginEdit(item:Task):void{if(busy.value||frozen.value||selecting.value)return;editingId.value=item.id;editingTitle.value=item.title;adding.value=false;error.value='';void nextTick(()=>titleInput.value?.focus())}
function beginAdd():void{if(busy.value||frozen.value||selecting.value||candidates.value.length>=50)return;editingId.value=null;editingTitle.value='';adding.value=true;error.value='';void nextTick(()=>titleInput.value?.focus())}
function cancelEdit():void{editingId.value=null;editingTitle.value='';adding.value=false;error.value=''}
function saveTitle():void{const title=editingTitle.value.trim();if(!title || title.length>255 || /[\r\n]/.test(title)){error.value='请输入不超过 255 字的单行任务标题。';return}if(adding.value){if(candidates.value.length>=50)return;candidates.value.push({id:crypto.randomUUID(),title,...(props.planningEnabled?{planning:{assigneeIssuer:null,assigneeSubject:null,startDate:null,dueDate:null}}:{})})}else{const task=candidates.value.find(item=>item.id===editingId.value);if(!task)return;task.title=title}text.value=candidates.value.map(item=>item.title).join('\n');cancelEdit()}
function removeTask(item:Task):void{if(busy.value||frozen.value||editingId.value||adding.value||selecting.value)return;candidates.value=candidates.value.filter(candidate=>candidate.id!==item.id);text.value=candidates.value.map(candidate=>candidate.title).join('\n');error.value=''}
async function searchMembers():Promise<void>{if(!selecting.value||busy.value||frozen.value)return;const seq=generation,token=props.accessToken,path=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/members/choices?query=${encodeURIComponent(memberQuery.value.trim())}`;busy.value=true;error.value='';try{const result=await workflowRequest<{members:Member[];incomplete:boolean}>(token,path);if(seq!==generation||token!==props.accessToken)return;members.value=result.members;membersIncomplete.value=result.incomplete}catch(e){if(seq===generation){if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else error.value='负责人暂时无法查询，请重试。'}}finally{if(seq===generation)busy.value=false}}
function chooseMember(member:Member|null):void{const task=candidates.value.find(item=>item.id===selecting.value);if(!task?.planning || frozen.value)return;task.planning.assigneeIssuer=member?.issuer ?? null;task.planning.assigneeSubject=member?.subject ?? null;selecting.value=null;members.value=null}
async function submit(): Promise<void> {
  if (busy.value || expired.value || stale.value || selecting.value || editingId.value || adding.value || !candidates.value.length) return
  if (candidates.value.some(item=>item.planning && item.planning.startDate && item.planning.dueDate && item.planning.startDate>item.planning.dueDate)) { error.value='计划完成日期不能早于开始日期。';return }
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
    if (cause instanceof WorkflowError && cause.status === 401) expired.value = true
    if (cause instanceof WorkflowError && cause.status === 409) stale.value = true
    error.value = stale.value ? '需求版本已变化，请复制草稿，重新查看最新需求后再分解。' : cause instanceof WorkflowError && cause.status === 403 ? '当前账号无权继续处理。请保留草稿并联系项目管理员。' : '结果暂未确认；请保留草稿，使用相同任务编号重试核对。'
    persist()
  } finally { if(seq===generation){busy.value = false; emit('tasks-may-have-changed', { tenant: props.tenant, project: props.project })} }
}
</script>

<template>
  <div class="workspace-form" aria-label="需求任务分解">
    <p>为「{{ requirement.title }}」第 {{ savedVersion }} 版手工分解任务，每行一项。提交前请核对需求版本。</p>
    <label v-if="!frozen && !candidates.length">候选任务<textarea v-model="text" aria-label="候选任务" rows="4" :disabled="busy" /></label>
    <div class="review-actions"><button v-if="!frozen && !candidates.length" class="button button-secondary" type="button" :disabled="busy || !text.trim()" @click="preview">预览候选任务</button><button v-if="!frozen" class="button button-secondary" type="button" :disabled="busy" @click="close">取消分解</button></div>
    <div v-if="candidates.length" class="workspace-history"><p>候选任务 · {{ candidates.length }} 项</p><ul><li v-for="item in candidates" :key="item.id" class="manual-task-row"><span>{{ item.title }}</span><span v-if="results">{{ outcomeLabel(results.find(result => result.id === item.id)?.outcome ?? 'CREATE_FAILED') }}</span><div v-if="!frozen" class="review-actions"><button class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding" :aria-label="`编辑任务 ${item.title}`" @click="beginEdit(item)">编辑</button><button class="button button-secondary" type="button" :disabled="busy || !!selecting || !!editingId || adding" :aria-label="`移除任务 ${item.title}`" @click="removeTask(item)">移除</button></div><div v-if="item.planning && !frozen" class="review-actions"><button class="button button-secondary" type="button" :disabled="busy || !!editingId || adding" :aria-label="`为 ${item.title} 选择负责人`" :title="item.planning.assigneeIssuer || ''" @click="selecting=item.id;memberQuery='';members=null">{{ item.planning.assigneeSubject || '选择负责人' }}</button><label>计划开始<input type="date" :aria-label="`${item.title} 计划开始`" :value="item.planning.startDate || ''" :disabled="busy || !!editingId || adding" @input="item.planning.startDate=($event.target as HTMLInputElement).value || null" /></label><label>计划完成<input type="date" :aria-label="`${item.title} 计划完成`" :value="item.planning.dueDate || ''" :disabled="busy || !!editingId || adding" @input="item.planning.dueDate=($event.target as HTMLInputElement).value || null" /></label></div><span v-if="item.planning && frozen">{{ item.planning.assigneeSubject ? `${item.planning.assigneeSubject}（${item.planning.assigneeIssuer}）` : '未指定负责人' }} · {{ item.planning.startDate || '未设开始' }} — {{ item.planning.dueDate || '未设完成' }}</span></li></ul>
      <div v-if="(editingId || adding) && !frozen" class="workspace-form"><label>{{ adding ? '新增任务标题' : '修改任务标题' }}<input ref="titleInput" v-model="editingTitle" :aria-label="adding ? '新增候选任务标题' : '编辑候选任务标题'" maxlength="255" :disabled="busy" @keydown.enter.prevent="saveTitle" /></label><div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="saveTitle">{{ adding ? '确认添加任务' : '保存任务标题' }}</button><button class="button button-secondary" type="button" :disabled="busy" @click="cancelEdit">取消编辑</button></div></div>
      <div v-if="selecting && !frozen" class="workspace-form"><label>搜索负责人<input v-model="memberQuery" aria-label="搜索任务负责人" maxlength="120" :disabled="busy" @keydown.enter.prevent="searchMembers" /></label><div class="review-actions"><button class="button button-secondary" type="button" :disabled="busy" @click="searchMembers">搜索任务负责人</button><button class="button button-secondary" type="button" :disabled="busy" @click="chooseMember(null)">不指定</button><button class="button button-secondary" type="button" :disabled="busy" @click="selecting=null">取消</button></div><p v-if="membersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="members && !members.length && !membersIncomplete">没有可选择的项目成员。</p><div v-if="members" class="review-actions"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" type="button" :disabled="busy" :aria-label="`选择任务负责人 ${member.subject}（${member.issuer}）`" @click="chooseMember(member)">{{ member.subject }} · {{ member.issuer }}</button></div></div>
      <p v-if="frozen" class="workspace-meta">结果以逐项状态为准；重试会沿用相同任务编号，不会覆盖不同的需求关联。</p>
      <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy || expired || stale || !!selecting || !!editingId || adding || !!results?.every(result => result.outcome === 'LINKED')" @click="submit">{{ frozen ? '重试核对结果' : '确认创建任务' }}</button><button v-if="!frozen && !adding && !editingId" class="button button-secondary" type="button" :disabled="busy || !!selecting || candidates.length>=50" @click="beginAdd">添加候选任务</button><button v-if="results" class="button button-secondary" type="button" :disabled="busy" @click="close">结束并关闭</button></div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="storageWarning" class="workspace-alert">当前会话无法保存重试信息，请在刷新前复制草稿并核对结果。</p>
    <div v-if="frozen && (error || results?.some(result => result.outcome !== 'LINKED'))" class="workspace-form"><p>部分任务可能已经创建，请先复制编号和结果，核对后再结束。</p><textarea :value="JSON.stringify({ tenant, project, requirement: requirement.id, version: savedVersion, tasks: candidates, results }, null, 2)" aria-label="分解草稿备份" readonly rows="6" /><button v-if="expired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else-if="!results" class="button button-secondary" type="button" :disabled="busy" @click="close">放弃重试并关闭</button></div>
  </div>
</template>
