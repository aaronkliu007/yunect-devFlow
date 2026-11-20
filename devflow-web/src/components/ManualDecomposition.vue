<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string; tenant: string; project: string; requirement: { id: string; version: number; title: string } }>()
const emit = defineEmits<{ close: []; 'session-expired': []; 'login-requested': []; 'tasks-may-have-changed': [scope: { tenant: string; project: string }] }>()
type Task = { id: string; title: string }
type Result = { id: string; outcome: 'LINKED' | 'LINK_PENDING' | 'LINK_CONFLICT' | 'CREATE_FAILED' | 'LINKED_SOURCE_CHANGED' | 'SOURCE_CHANGED' | 'LINKED_SOURCE_UNVERIFIED' | 'SOURCE_UNVERIFIED' }
const text = ref(''); const candidates = ref<Task[]>([]); const results = ref<Result[] | null>(null)
const frozen = ref(false); const busy = ref(false); const error = ref(''); const expired = ref(false); const stale = ref(false); const storageWarning = ref(false)
const savedVersion = ref(props.requirement.version); let generation = 0
const outcomes = new Set(['LINKED', 'LINK_PENDING', 'LINK_CONFLICT', 'CREATE_FAILED', 'LINKED_SOURCE_CHANGED', 'SOURCE_CHANGED', 'LINKED_SOURCE_UNVERIFIED', 'SOURCE_UNVERIFIED'])
function storageKey(): string | null {
  try { const part=props.accessToken.split('.')[1]; if(!part)return null; const bytes=Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0)); const identity=JSON.parse(new TextDecoder().decode(bytes)); if(typeof identity.iss!=='string' || !identity.iss || typeof identity.sub!=='string' || !identity.sub)return null; return `devflow:manual-tasks:${JSON.stringify([identity.iss,identity.sub,props.tenant,props.project,props.requirement.id])}` } catch { return null }
}
function persist(): void { try { const key=storageKey(); if(!key)throw new Error(); sessionStorage.setItem(key,JSON.stringify({version:savedVersion.value,tasks:candidates.value,results:results.value,stale:stale.value})); storageWarning.value=false } catch { storageWarning.value=true } }
function clearSaved(): void { try { const key=storageKey();if(key)sessionStorage.removeItem(key) } catch { /* 当前会话无法访问存储 */ } }
function close(): void { if(busy.value)return; clearSaved();emit('close') }
watch(()=>[props.accessToken,props.tenant,props.project,props.requirement.id,props.requirement.version],()=>{
  generation++;text.value='';candidates.value=[];results.value=null;frozen.value=false;busy.value=false;error.value='';expired.value=false;stale.value=false;storageWarning.value=false;savedVersion.value=props.requirement.version
  try { const key=storageKey(), raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!Number.isSafeInteger(value.version) || value.version<1 || !Array.isArray(value.tasks) || !value.tasks.length || value.tasks.length>50 || value.tasks.some((item:Task)=>typeof item?.id!=='string' || !item.id || typeof item.title!=='string' || !item.title.trim() || item.title.length>255) || new Set(value.tasks.map((item:Task)=>item.id)).size!==value.tasks.length || (value.results!==null && (!Array.isArray(value.results) || value.results.length!==value.tasks.length || new Set(value.results.map((item:Result)=>item.id)).size!==value.tasks.length || value.results.some((item:Result)=>!value.tasks.some((task:Task)=>task.id===item.id) || !outcomes.has(item.outcome)))) || typeof value.stale!=='boolean')return
    savedVersion.value=value.version;candidates.value=value.tasks;results.value=value.results;text.value=value.tasks.map((task:Task)=>task.title).join('\n');frozen.value=true;stale.value=value.stale || value.version!==props.requirement.version;error.value=stale.value?'需求版本已变化，请复制草稿并核对已创建任务。':'已恢复上次未确认的分解，请核对后重试。'
  } catch { storageWarning.value=true }
},{immediate:true})
onBeforeUnmount(()=>{generation++})
const canSwitch = computed(() => !busy.value && !frozen.value && !text.value.trim())
defineExpose({ canSwitch: () => canSwitch.value })
const outcomeLabel = (outcome: Result['outcome']): string => ({ LINKED: '已创建并关联', LINK_PENDING: '已创建，关联待重试', LINK_CONFLICT: '关联冲突，请检查现有工作项', CREATE_FAILED: '创建未确认，请检查后重试', LINKED_SOURCE_CHANGED: '已创建并关联，但需求版本已变化', SOURCE_CHANGED: '本次未处理：需求版本已变化，请核对已有任务', LINKED_SOURCE_UNVERIFIED: '已创建并关联，需求版本核验待重试', SOURCE_UNVERIFIED: '本次未处理：需求版本暂无法核验，请核对已有任务' })[outcome]
function preview(): void {
  if (busy.value || frozen.value) return
  const lines = text.value.split(/\r?\n/).map(value => value.trim()).filter(Boolean)
  if (!lines.length || lines.length > 50 || lines.some(value => value.length > 255)) { error.value = '请输入 1 至 50 项任务，每项不超过 255 字。'; return }
  candidates.value = lines.map(title => ({ id: crypto.randomUUID(), title })); error.value = ''
}
async function submit(): Promise<void> {
  if (busy.value || expired.value || stale.value || !candidates.value.length) return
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
    <label v-if="!frozen">候选任务<textarea v-model="text" aria-label="候选任务" rows="4" :disabled="busy" @input="candidates = []" /></label>
    <div class="review-actions"><button v-if="!frozen" class="button button-secondary" type="button" :disabled="busy || !text.trim()" @click="preview">预览候选任务</button><button v-if="!frozen" class="button button-secondary" type="button" :disabled="busy" @click="close">取消分解</button></div>
    <div v-if="candidates.length" class="workspace-history"><p>候选任务 · {{ candidates.length }} 项</p><ul><li v-for="item in candidates" :key="item.id"><span>{{ item.title }}</span><span v-if="results">{{ outcomeLabel(results.find(result => result.id === item.id)?.outcome ?? 'CREATE_FAILED') }}</span></li></ul>
      <p v-if="frozen" class="workspace-meta">结果以逐项状态为准；重试会沿用相同任务编号，不会覆盖不同的需求关联。</p>
      <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy || expired || stale || !!results?.every(result => result.outcome === 'LINKED')" @click="submit">{{ frozen ? '重试核对结果' : '确认创建任务' }}</button><button v-if="results" class="button button-secondary" type="button" :disabled="busy" @click="close">结束并关闭</button></div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="storageWarning" class="workspace-alert">当前会话无法保存重试信息，请在刷新前复制草稿并核对结果。</p>
    <div v-if="frozen && (error || results?.some(result => result.outcome !== 'LINKED'))" class="workspace-form"><p>部分任务可能已经创建，请先复制编号和结果，核对后再结束。</p><textarea :value="JSON.stringify({ tenant, project, requirement: requirement.id, version: savedVersion, tasks: candidates, results }, null, 2)" aria-label="分解草稿备份" readonly rows="6" /><button v-if="expired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else-if="!results" class="button button-secondary" type="button" :disabled="busy" @click="close">放弃重试并关闭</button></div>
  </div>
</template>
