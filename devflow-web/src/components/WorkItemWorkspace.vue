<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null }>()
const emit = defineEmits<{ 'session-expired': [] }>()
type Status = 'TODO' | 'IN_PROGRESS' | 'DONE'
type Item = { id: { value: string }; title: string; status: Status; version: number; assigneeIssuer?: string | null; assigneeSubject?: string | null }
type Event = { version: number; from: Status; to: Status; actorSubject: string; occurredAt: string }
type AssignmentEvent = { version: number; oldSubject: string | null; newSubject: string | null; actorSubject: string; occurredAt: string }
const tenant = ref('')
const project = ref('')
const title = ref('')
const requestId = ref<string | null>(null)
const items = ref<Item[] | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const historyId = ref<string | null>(null)
const events = ref<Event[]>([])
const assigningId = ref<string | null>(null); const assigneeIssuer = ref(''); const assigneeSubject = ref('')
const assignmentHistoryId = ref<string | null>(null); const assignmentEvents = ref<AssignmentEvent[]>([])
const statusLabel = (status: Status): string => ({ TODO: '待处理', IN_PROGRESS: '进行中', DONE: '已完成' }[status] ?? '未知')
const actionLabel = (status: Status): string => ({ TODO: '开始处理', IN_PROGRESS: '完成', DONE: '重新打开' }[status] ?? '状态不可用')
const nextStatus = (status: Status): Status => status === 'IN_PROGRESS' ? 'DONE' : 'IN_PROGRESS'
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/work-items`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value)
const canCreate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('CREATE_WORK_ITEM'))
const canUpdate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('UPDATE_WORK_ITEM'))
defineExpose({ canSwitchProject: () => !busy.value && !requestId.value && !title.value.trim() && !assigningId.value })
watch([tenant, project], () => { items.value = null; historyId.value = null; assignmentHistoryId.value = null })
watch(() => props.selection, value => {
  if (!value) return
  if (requestId.value || title.value.trim() || assigningId.value) { notice.value = '当前工作项尚未保存，项目未切换。'; return }
  tenant.value = value.tenant; project.value = value.project; notice.value = `已选择项目：${value.name}`
}, { immediate: true })

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  if (cause instanceof WorkflowError && cause.status === 403) { items.value = null; historyId.value = null; events.value = []; assigningId.value = null; assignmentHistoryId.value = null; assignmentEvents.value = [] }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function refresh(): Promise<void> {
  if (!canQuery.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value) }
  catch (cause) { failed(cause) }
  finally { busy.value = false }
}
async function create(): Promise<void> {
  if (!canQuery.value || !canCreate.value || !title.value.trim()) return
  busy.value = true; error.value = ''; notice.value = ''
  requestId.value ??= crypto.randomUUID()
  try {
    await workflowRequest<Item>(props.accessToken, path.value, 'POST', { id: requestId.value, title: title.value })
    requestId.value = null; title.value = ''; notice.value = '工作项已创建'
    try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value) }
    catch (cause) { failed(cause) }
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) requestId.value = null
    failed(cause)
  }
  finally { busy.value = false }
}
async function changeStatus(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || requestId.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/status`, 'PATCH', { expectedVersion: item.version, status: nextStatus(item.status) })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    historyId.value = null; notice.value = '状态已更新'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value); error.value = '状态已被其他人更新，已显示最新结果，请核对后操作。' }
      catch (refreshError) { failed(refreshError) }
    } else { failed(cause) }
  } finally { busy.value = false }
}
async function showHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value) return
  if (historyId.value === item.id.value) { historyId.value = null; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    events.value = await workflowRequest<Event[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/history`)
    historyId.value = item.id.value
  } catch (cause) { failed(cause) }
  finally { busy.value = false }
}
function editAssignee(item: Item): void {
  if (assigningId.value && assigningId.value !== item.id.value) { error.value = '请先保存或取消当前分派。'; return }
  assigningId.value = item.id.value; assigneeIssuer.value = item.assigneeIssuer ?? ''; assigneeSubject.value = item.assigneeSubject ?? ''; error.value = ''
}
async function saveAssignee(item: Item, clear = false): Promise<void> {
  if (!canQuery.value || !canUpdate.value || assigningId.value !== item.id.value) return
  if (!clear && (!assigneeIssuer.value.trim() || !assigneeSubject.value.trim())) { error.value = '请填写负责人身份签发方和账号标识。'; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/assignee`, 'PUT', {
      expectedVersion: item.version, issuer: clear ? null : assigneeIssuer.value.trim(), subject: clear ? null : assigneeSubject.value.trim(),
    })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    assigningId.value = null; assignmentHistoryId.value = null; notice.value = '负责人已更新'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value); assigningId.value = null; error.value = '工作项已被更新，已显示最新结果，请核对后重新分派。' } catch (refreshError) { failed(refreshError) }
    } else if (cause instanceof WorkflowError && cause.status === 400) { error.value = '无法分派，请确认账号当前有权查看此项目。' }
    else failed(cause)
  } finally { busy.value = false }
}
async function showAssignmentHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value) return
  if (assignmentHistoryId.value === item.id.value) { assignmentHistoryId.value = null; return }
  busy.value = true; error.value = ''; notice.value = ''
  try { assignmentEvents.value = await workflowRequest<AssignmentEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/assignment-history`); assignmentHistoryId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
</script>

<template>
  <section id="work-item-workspace" class="content-panel ai-workspace" aria-labelledby="work-items-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="work-items-title">工作项</h3><p>创建和查看当前项目的工作项。</p></div></div>
    <form class="workspace-form" @submit.prevent="create">
      <div class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="工作项租户标识" :disabled="busy || !!requestId || !!selection || !!assigningId" required /></label>
        <label>项目标识<input v-model="project" aria-label="工作项项目标识" :disabled="busy || !!requestId || !!selection || !!assigningId" required /></label>
      </div>
      <label v-if="canCreate">工作项标题<input v-model="title" aria-label="工作项标题" :disabled="busy || !!requestId" maxlength="255" required /></label>
      <div class="review-actions">
        <button v-if="canCreate" class="button button-primary" type="submit" :disabled="!canQuery || !title.trim()">{{ busy ? '处理中…' : requestId ? '重试创建' : '创建工作项' }}</button>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId" @click="refresh">查看工作项</button>
      </div>
      <p v-if="requestId && error" class="workspace-meta">请求结果尚未确认，请重试以核对，避免重复创建。</p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="items" class="workspace-history" aria-label="工作项列表">
      <p>最近 100 条工作项</p>
      <p v-if="!items.length">当前项目暂无工作项。</p>
      <ul v-else><li v-for="item in items" :key="item.id.value" class="work-item-row">
        <div class="work-item-main"><strong>{{ item.title }}</strong><span class="count-chip">{{ statusLabel(item.status) }}</span><span :title="item.assigneeIssuer ?? ''">负责人：{{ item.assigneeSubject ?? '未分派' }}</span></div>
        <div class="work-item-buttons">
          <button v-if="canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken" :aria-label="`${actionLabel(item.status)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item.status) }}</button>
          <button v-if="canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派负责人</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken" :aria-label="`查看记录 ${item.title}`" @click="showHistory(item)">{{ historyId === item.id.value ? '收起记录' : '查看记录' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!assigningId" :aria-label="`查看分派记录 ${item.title}`" @click="showAssignmentHistory(item)">{{ assignmentHistoryId === item.id.value ? '收起分派记录' : '分派记录' }}</button>
        </div>
        <div v-if="assigningId === item.id.value" class="workspace-form">
          <p>只可分派给当前有权查看此项目的成员；跨中心成员需先接受邀请。</p>
          <div class="workspace-row"><label>身份签发方<input v-model="assigneeIssuer" aria-label="负责人身份签发方" :disabled="busy" /></label><label>账号标识<input v-model="assigneeSubject" aria-label="负责人账号标识" :disabled="busy" /></label></div>
          <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="saveAssignee(item)">保存负责人</button><button v-if="item.assigneeSubject" class="button button-secondary" type="button" :disabled="busy" @click="saveAssignee(item, true)">清空负责人</button><button class="button button-secondary" type="button" :disabled="busy" @click="assigningId = null">取消</button></div>
        </div>
        <div v-if="assignmentHistoryId === item.id.value" class="work-item-events"><p v-if="!assignmentEvents.length">暂无分派记录。</p><p v-for="event in assignmentEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldSubject ?? '未分派' }} → {{ event.newSubject ?? '未分派' }}</p></div>
        <div v-if="historyId === item.id.value" class="work-item-events">
          <p v-if="!events.length">暂无状态变更记录。</p>
          <p v-for="event in events" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ statusLabel(event.from) }} → {{ statusLabel(event.to) }}</p>
        </div>
      </li></ul>
    </div>
  </section>
</template>
