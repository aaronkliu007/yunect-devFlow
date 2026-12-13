<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { formatRecoveryDraft } from '../formatRecoveryDraft'
const props = withDefaults(defineProps<{ accessToken: string; tenant: string; project: string; workItemId: string; status: string; version: number; assigneeIssuer?: string | null; assigneeSubject?: string | null; canVerify: boolean; canUpdate: boolean; blocked?: boolean; allowPass?:boolean; allowReturn?:boolean }>(),{allowPass:true,allowReturn:true})
const emit = defineEmits<{ 'session-expired': []; 'workflow-stale': []; 'dirty-change': [value: boolean]; 'draft-change': [value: string | null]; changed: [value: { id: { value: string }; status: string; version: number }] }>()
type Verification = { version: number; result: 'PASS' | 'FAIL'; notes: string; actorIssuer?: string; actorSubject: string; occurredAt: string }
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/work-items/${encodeURIComponent(props.workItemId)}`)
const notes = ref(''); const busy = ref(false); const error = ref(''); const notice = ref(''); const history = ref<Verification[] | null>(null); const conflict = ref(false); const recovery = ref('')
const names=ref<Record<string,string>>({});const localIssuer='https://devflow.local.invalid';const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function actorName(row:Verification):string{if(!row.actorSubject)return '复测人未知';if(row.actorIssuer===localIssuer)return names.value[row.actorSubject]||'成员名称暂不可用';return uuid.test(row.actorSubject)?'成员名称暂不可用':row.actorSubject}
const dirty = computed(() => busy.value || !!notes.value.trim() || !!recovery.value)
watch(dirty, value => emit('dirty-change', value), { immediate: true, flush: 'sync' })
watch([notes, recovery], () => emit('draft-change', recovery.value || (notes.value.trim() ? JSON.stringify({ workItemId: props.workItemId, verificationNotes: notes.value }) : null)), { immediate: true, flush: 'sync' })
let generation = 0
onBeforeUnmount(() => { generation++ })
watch(() => [props.accessToken, props.tenant, props.project, props.workItemId], () => { generation++; notes.value = ''; busy.value = false; error.value = ''; notice.value = ''; history.value = null; names.value={}; conflict.value = false; recovery.value = '' },{flush:'sync'})
function fail(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 403) { if (notes.value.trim()) recovery.value = JSON.stringify({ workItemId: props.workItemId, verificationNotes: notes.value }); notes.value = ''; history.value = null }
  if (cause instanceof WorkflowError && cause.status === 401) {history.value=null;names.value={};emit('session-expired')}
  if (cause instanceof WorkflowError && cause.status === 403) names.value={}
  error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
}
async function submit(action: 'PASS' | 'FAIL' | 'WITHDRAW'): Promise<void> {
  if (busy.value || props.blocked || conflict.value || props.status !== 'READY_FOR_TEST' || !notes.value.trim() || notes.value.trim().length > 1000 || (action === 'PASS' ? props.allowPass===false : props.allowReturn===false) || (action === 'WITHDRAW' ? !props.canUpdate : !props.canVerify)) return
  const token = props.accessToken; const expectedVersion = props.version; const request = ++generation; busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ id: { value: string }; status: string; version: number; assigneeIssuer?: string | null; assigneeSubject?: string | null }>(token, `${path.value}/${action === 'WITHDRAW' ? 'status' : 'verification'}`, action === 'WITHDRAW' ? 'PATCH' : 'POST', action === 'WITHDRAW' ? { expectedVersion, status: 'IN_PROGRESS', reason: notes.value.trim() } : { expectedVersion, result: action, notes: notes.value.trim() })
    if (request !== generation || token !== props.accessToken) return
    if (result?.id?.value !== props.workItemId || result.status !== (action === 'PASS' ? 'DONE' : 'IN_PROGRESS') || result.version !== expectedVersion + 1) { conflict.value = true; error.value = '操作结果尚未确认，请查看最新状态后核对复测说明。'; return }
    const unchanged = action !== 'PASS' && result.assigneeSubject !== undefined && result.assigneeSubject === props.assigneeSubject && result.assigneeIssuer === props.assigneeIssuer
    const unassigned = action !== 'PASS' && result.assigneeIssuer === null && result.assigneeSubject === null
    notes.value = ''; history.value = null; conflict.value = false; notice.value = unassigned ? '结果已记录，未找到可用的原负责人，缺陷待重新分派。' : unchanged ? '结果已记录，负责人未自动变更，请确认是否需要重新分派。' : action === 'WITHDRAW' ? '已撤回修复。' : '复测结果已记录。'; emit('changed', result)
  } catch (cause) { if (request !== generation || token !== props.accessToken) return; if (cause instanceof WorkflowError && cause.status === 409) { conflict.value = true; error.value = '工作项已被更新，请核对最新状态。' } else if(cause instanceof WorkflowError && cause.status===400){error.value='操作未能执行，请核对最新状态与流程规则。';emit('workflow-stale')} else fail(cause) }
  finally { if (request === generation) busy.value = false }
}
async function refresh(): Promise<void> {
  if (busy.value || !conflict.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''
  try { const item = await workflowRequest<{ id: { value: string }; status: string; version: number }>(token, path.value); if (request === generation && token === props.accessToken) { if (item?.id?.value !== props.workItemId || !['TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE'].includes(item.status) || !Number.isSafeInteger(item.version) || item.version < 1) throw new Error('最新状态暂无法确认，请重试。'); emit('changed', item); conflict.value = false; notice.value = '已更新状态，请核对说明后继续。' } }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
async function loadHistory(): Promise<void> {
  if (busy.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''
  try { const rows = await workflowRequest<Verification[]>(token, `${path.value}/verification`);if(request!==generation || token!==props.accessToken)return;const ids=[...new Set(rows.filter(row=>row.actorIssuer===localIssuer && uuid.test(row.actorSubject)).map(row=>row.actorSubject))];const resolved:Record<string,string>={};const base=`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}`;for(let i=0;i<ids.length;i+=100){try{Object.assign(resolved,await workflowRequest<Record<string,string>>(token,`${base}/members/local-names`,'POST',{ids:ids.slice(i,i+100)}))}catch(e){if(e instanceof WorkflowError && [401,403].includes(e.status))throw e}if(request!==generation || token!==props.accessToken)return}if(request===generation && token===props.accessToken){names.value=resolved;history.value=rows} }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
</script>
<template>
  <section class="workspace-form defect-verification" aria-label="缺陷复测">
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="recovery"><p>权限已变化，请复制未保存的说明。</p><label>未保存的复测说明<textarea :value="formatRecoveryDraft(recovery)" aria-label="未保存的复测说明" readonly rows="3" /></label><button class="button button-secondary" type="button" @click="recovery = ''">清除已复制内容</button></div>
    <template v-if="status === 'READY_FOR_TEST' && (canVerify || canUpdate) && !recovery"><label>复测说明<textarea v-model="notes" aria-label="复测说明" maxlength="1000" rows="3" :disabled="busy || blocked" /></label><div class="review-actions"><button v-if="canVerify && allowPass !== false" class="button button-primary" type="button" :disabled="busy || blocked || !notes.trim() || conflict" @click="submit('PASS')">复测通过</button><button v-if="canVerify && allowReturn !== false" class="button button-secondary" type="button" :disabled="busy || blocked || !notes.trim() || conflict" @click="submit('FAIL')">复测未通过</button><button v-if="canUpdate && allowReturn !== false" class="button button-secondary" type="button" :disabled="busy || blocked || !notes.trim() || conflict" @click="submit('WITHDRAW')">撤回修复</button><button v-if="notes.trim()" class="button button-secondary" type="button" :disabled="busy" @click="notes = ''; conflict = false; error = ''">放弃说明</button><button v-if="conflict" class="button button-secondary" type="button" :disabled="busy" @click="refresh">查看最新状态</button></div></template>
    <div v-if="notes.trim() && (status !== 'READY_FOR_TEST' || (!canVerify && !canUpdate))"><label>未提交的复测说明<textarea v-model="notes" aria-label="未提交的复测说明" readonly rows="3" /></label><button class="button button-secondary" type="button" @click="notes = ''">清除已复制内容</button></div>
    <div class="review-actions"><button class="button button-secondary" type="button" :disabled="busy" @click="loadHistory">查看复测记录</button></div>
    <div v-if="history"><p v-if="!history.length">暂无复测记录。</p><p v-for="event in history" :key="event.version">{{ event.result === 'PASS' ? '通过' : '未通过' }} · {{ actorName(event) }} · {{ new Date(event.occurredAt).toLocaleString() }} · {{ event.notes }}</p></div>
  </section>
</template>
