<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null; requirementLinksEnabled?: boolean }>()
const emit = defineEmits<{ 'session-expired': [] }>()
type Status = 'TODO' | 'IN_PROGRESS' | 'DONE'
type ItemType = 'TASK' | 'DEFECT'
type Item = { id: { value: string }; title: string; status: Status; version: number; type?: ItemType; assigneeIssuer?: string | null; assigneeSubject?: string | null }
type Event = { version: number; from: Status; to: Status; actorSubject: string; occurredAt: string }
type AssignmentEvent = { version: number; oldSubject: string | null; newSubject: string | null; actorSubject: string; occurredAt: string }
type RequirementChoice = { id: string; version: number; title: string }
type RequirementLink = { requirementId: string; requirementVersion: number; title?: string }
type LinkEvent = { version: number; oldRequirementId: string | null; oldRequirementVersion: number | null; newRequirementId: string | null; newRequirementVersion: number | null; actorSubject: string; occurredAt: string }
type Details = { description: string; reproduction: string; expected: string; actual: string }
type DetailView = { version: number; details: Details }
type DetailEvent = { version: number; previous: Details; current: Details; actorSubject: string; occurredAt: string }
const tenant = ref('')
const project = ref('')
const title = ref('')
const itemType = ref<ItemType>('TASK'); const typeFilter = ref<'ALL' | ItemType>('ALL')
const requestId = ref<string | null>(null)
const items = ref<Item[] | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const historyId = ref<string | null>(null)
const events = ref<Event[]>([])
const assigningId = ref<string | null>(null); const assigneeIssuer = ref(''); const assigneeSubject = ref('')
const assignmentHistoryId = ref<string | null>(null); const assignmentEvents = ref<AssignmentEvent[]>([])
const linkingId = ref<string | null>(null); const requirementChoices = ref<RequirementChoice[]>([]); const chosenRequirement = ref('')
const links = ref<Record<string, RequirementLink | null>>({}); const linkHistoryId = ref<string | null>(null); const linkEvents = ref<LinkEvent[]>([])
const detailsId = ref<string | null>(null); const detailVersion = ref(0); const originalDetails = ref<Details | null>(null); const editDetails = ref<Details | null>(null)
const detailHistoryId = ref<string | null>(null); const detailEvents = ref<DetailEvent[]>([])
const detailsDirty = computed(() => !!editDetails.value && !!originalDetails.value && JSON.stringify(editDetails.value) !== JSON.stringify(originalDetails.value))
const statusLabel = (status: Status): string => ({ TODO: '待处理', IN_PROGRESS: '进行中', DONE: '已完成' }[status] ?? '未知')
const actionLabel = (status: Status): string => ({ TODO: '开始处理', IN_PROGRESS: '完成', DONE: '重新打开' }[status] ?? '状态不可用')
const nextStatus = (status: Status): Status => status === 'IN_PROGRESS' ? 'DONE' : 'IN_PROGRESS'
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/work-items`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value)
const canCreate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('CREATE_WORK_ITEM'))
const canUpdate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('UPDATE_WORK_ITEM'))
const filteredItems = computed(() => items.value?.filter(item => typeFilter.value === 'ALL' || (item.type ?? 'TASK') === typeFilter.value) ?? [])
defineExpose({ canSwitchProject: () => !busy.value && !requestId.value && !title.value.trim() && !assigningId.value && !linkingId.value && !detailsDirty.value })
watch([tenant, project], () => { items.value = null; historyId.value = null; assignmentHistoryId.value = null; links.value = {}; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null })
watch(() => props.selection, value => {
  if (!value) return
  if (requestId.value || title.value.trim() || assigningId.value || linkingId.value || detailsDirty.value) { notice.value = '当前工作项尚未保存，项目未切换。'; return }
  tenant.value = value.tenant; project.value = value.project; notice.value = `已选择项目：${value.name}`
}, { immediate: true })

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  if (cause instanceof WorkflowError && cause.status === 403) { items.value = null; historyId.value = null; events.value = []; assigningId.value = null; assignmentHistoryId.value = null; assignmentEvents.value = []; linkingId.value = null; links.value = {}; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function refresh(): Promise<void> {
  if (!canQuery.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value); links.value = {}; linkHistoryId.value = null }
  catch (cause) { failed(cause) }
  finally { busy.value = false }
}
async function create(): Promise<void> {
  if (!canQuery.value || !canCreate.value || !title.value.trim() || assigningId.value || linkingId.value || detailsDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  requestId.value ??= crypto.randomUUID()
  try {
    await workflowRequest<Item>(props.accessToken, path.value, 'POST', { id: requestId.value, title: title.value, type: itemType.value })
    requestId.value = null; title.value = ''; itemType.value = 'TASK'; notice.value = '工作项已创建'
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
  if (linkingId.value) { error.value = '请先保存或取消当前关联。'; return }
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
const requirementPath = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/requirements`)
const linkPath = (item: Item): string => `${path.value}/${encodeURIComponent(item.id.value)}/requirement-link`
async function editLink(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || assigningId.value || (linkingId.value && linkingId.value !== item.id.value)) { error.value = '请先处理当前未保存的操作。'; return }
  linkingId.value = item.id.value; chosenRequirement.value = ''; busy.value = true; error.value = ''; notice.value = ''
  try { requirementChoices.value = await workflowRequest<RequirementChoice[]>(props.accessToken, requirementPath.value) }
  catch (cause) { linkingId.value = null; failed(cause) } finally { busy.value = false }
}
async function showLink(item: Item): Promise<void> {
  if (!canQuery.value || linkingId.value || assigningId.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ link?: RequirementLink | null }>(props.accessToken, linkPath(item))
    const link = result.link ?? null
    if (link) {
      const source = await workflowRequest<RequirementChoice>(props.accessToken, `${requirementPath.value}/${encodeURIComponent(link.requirementId)}/versions/${link.requirementVersion}`)
      link.title = source.title
    }
    links.value = { ...links.value, [item.id.value]: link }
  }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
async function saveLink(item: Item, unlink = false): Promise<void> {
  if (!canQuery.value || !canUpdate.value || linkingId.value !== item.id.value) return
  const selected = requirementChoices.value.find(choice => `${choice.id}:${choice.version}` === chosenRequirement.value)
  if (!unlink && !selected) { error.value = '请选择需求版本。'; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, linkPath(item), unlink ? 'DELETE' : 'PUT', unlink ? { expectedVersion: item.version } : { expectedVersion: item.version, requirementId: selected!.id, requirementVersion: selected!.version })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    linkingId.value = null; linkHistoryId.value = null; notice.value = unlink ? '需求关联已解除' : '需求关联已保存'
    const result = await workflowRequest<{ link?: RequirementLink | null }>(props.accessToken, linkPath(item))
    links.value = { ...links.value, [item.id.value]: result.link ? { ...result.link, title: selected?.title } : null }
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value); linkingId.value = null; error.value = '工作项已被更新，请核对后重新关联。' } catch (refreshError) { failed(refreshError) }
    } else if (cause instanceof WorkflowError && cause.status === 400) { error.value = '需求版本不可用，请重新查看需求后选择。' }
    else failed(cause)
  } finally { busy.value = false }
}
async function showLinkHistory(item: Item): Promise<void> {
  if (!canQuery.value || linkingId.value || assigningId.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { linkEvents.value = await workflowRequest<LinkEvent[]>(props.accessToken, `${linkPath(item)}/history`); linkHistoryId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
async function openDetails(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value) return
  if (detailsDirty.value) { error.value = '请先保存或放弃当前详情修改。'; return }
  if (detailsId.value === item.id.value) { detailsId.value = null; editDetails.value = null; originalDetails.value = null; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<DetailView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`)
    detailsId.value = item.id.value; detailVersion.value = result.version; originalDetails.value = { ...result.details }; editDetails.value = { ...result.details }; detailHistoryId.value = null
  } catch (cause) { failed(cause) } finally { busy.value = false }
}
async function saveDetails(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || detailsId.value !== item.id.value || !editDetails.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`, 'PUT', { expectedVersion: detailVersion.value, ...editDetails.value })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    detailVersion.value = updated.version; originalDetails.value = { ...editDetails.value }; detailHistoryId.value = null; notice.value = '详情已保存'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) error.value = '工作项已被修改，请保留当前内容并核对最新版本。'
    else failed(cause)
  } finally { busy.value = false }
}
async function showDetailHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || detailsDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { detailEvents.value = await workflowRequest<DetailEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details/history`); detailHistoryId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
</script>

<template>
  <section id="work-item-workspace" class="content-panel ai-workspace" aria-labelledby="work-items-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="work-items-title">工作项</h3><p>创建和查看当前项目的工作项。</p></div></div>
    <form class="workspace-form" @submit.prevent="create">
      <div class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="工作项租户标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || detailsDirty" required /></label>
        <label>项目标识<input v-model="project" aria-label="工作项项目标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || detailsDirty" required /></label>
      </div>
      <label v-if="canCreate">工作项类型<select v-model="itemType" aria-label="工作项类型" :disabled="busy || !!requestId"><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <label v-if="canCreate">工作项标题<input v-model="title" aria-label="工作项标题" :disabled="busy || !!requestId" maxlength="255" required /></label>
      <div class="review-actions">
        <button v-if="canCreate" class="button button-primary" type="submit" :disabled="!canQuery || !title.trim() || !!assigningId || !!linkingId || detailsDirty">{{ busy ? '处理中…' : requestId ? '重试创建' : '创建工作项' }}</button>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || detailsDirty" @click="refresh">查看工作项</button>
      </div>
      <p v-if="requestId && error" class="workspace-meta">请求结果尚未确认，请重试以核对，避免重复创建。</p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="items" class="workspace-history" aria-label="工作项列表">
      <p>最近 100 条工作项</p>
      <label>筛选类型 <select v-model="typeFilter" aria-label="筛选工作项类型" :disabled="busy || !!assigningId || !!linkingId || detailsDirty"><option value="ALL">全部</option><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <p v-if="!items.length">当前项目暂无工作项。</p><p v-else-if="!filteredItems.length">已加载的工作项中没有匹配类型。</p>
      <ul v-else><li v-for="item in filteredItems" :key="item.id.value" class="work-item-row">
        <div class="work-item-main"><strong>{{ item.title }}</strong><span class="count-chip">{{ item.type === 'DEFECT' ? '缺陷' : '任务' }}</span><span class="count-chip">{{ statusLabel(item.status) }}</span><span :title="item.assigneeIssuer ?? ''">负责人：{{ item.assigneeSubject ?? '未分派' }}</span></div>
        <div class="work-item-buttons">
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId" :aria-label="`查看详情 ${item.title}`" @click="openDetails(item)">{{ detailsId === item.id.value ? '收起详情' : '查看详情' }}</button>
          <button v-if="canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken || detailsDirty" :aria-label="`${actionLabel(item.status)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item.status) }}</button>
          <button v-if="canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || detailsDirty" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派负责人</button>
          <button v-if="requirementLinksEnabled && canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || detailsDirty" :aria-label="`关联需求 ${item.title}`" @click="editLink(item)">关联需求</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联 ${item.title}`" @click="showLink(item)">查看关联</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联记录 ${item.title}`" @click="showLinkHistory(item)">关联记录</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken" :aria-label="`查看记录 ${item.title}`" @click="showHistory(item)">{{ historyId === item.id.value ? '收起记录' : '查看记录' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!assigningId" :aria-label="`查看分派记录 ${item.title}`" @click="showAssignmentHistory(item)">{{ assignmentHistoryId === item.id.value ? '收起分派记录' : '分派记录' }}</button>
        </div>
        <div v-if="detailsId === item.id.value && editDetails" class="workspace-form">
          <label>工作说明<textarea v-model="editDetails.description" aria-label="工作说明" :disabled="busy || !canUpdate" rows="3" /></label>
          <template v-if="item.type === 'DEFECT'"><label>复现步骤<textarea v-model="editDetails.reproduction" aria-label="复现步骤" :disabled="busy || !canUpdate" rows="3" /></label><label>期望结果<textarea v-model="editDetails.expected" aria-label="期望结果" :disabled="busy || !canUpdate" rows="2" /></label><label>实际结果<textarea v-model="editDetails.actual" aria-label="实际结果" :disabled="busy || !canUpdate" rows="2" /></label></template>
          <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || !detailsDirty" @click="saveDetails(item)">保存详情</button><button v-if="detailsDirty" class="button button-secondary" type="button" :disabled="busy" @click="editDetails = originalDetails ? { ...originalDetails } : null">放弃详情修改</button><button class="button button-secondary" type="button" :disabled="busy || detailsDirty" @click="showDetailHistory(item)">查看详情记录</button></div>
        </div>
        <div v-if="detailHistoryId === item.id.value" class="work-item-events"><p v-if="!detailEvents.length">暂无详情修改记录。</p><div v-for="event in detailEvents" :key="event.version"><p>{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · 第 {{ event.version }} 版</p><p>工作说明：{{ event.previous.description || '无' }} → {{ event.current.description || '无' }}</p><template v-if="item.type === 'DEFECT'"><p>复现步骤：{{ event.previous.reproduction || '无' }} → {{ event.current.reproduction || '无' }}</p><p>期望结果：{{ event.previous.expected || '无' }} → {{ event.current.expected || '无' }}</p><p>实际结果：{{ event.previous.actual || '无' }} → {{ event.current.actual || '无' }}</p></template></div></div>
        <p v-if="item.id.value in links" :title="links[item.id.value]?.requirementId">{{ links[item.id.value] ? `关联需求：${links[item.id.value]?.title ?? links[item.id.value]?.requirementId} · 第 ${links[item.id.value]?.requirementVersion} 版` : '尚未关联需求。' }}</p>
        <div v-if="linkingId === item.id.value" class="workspace-form"><label>选择需求版本<select v-model="chosenRequirement" aria-label="选择需求版本" :disabled="busy"><option value="">请选择需求</option><option v-for="choice in requirementChoices" :key="`${choice.id}:${choice.version}`" :value="`${choice.id}:${choice.version}`">{{ choice.title }} · 第 {{ choice.version }} 版</option></select></label>
          <p v-if="!requirementChoices.length">当前项目暂无可关联的需求。</p><div class="review-actions"><button class="button button-primary" type="button" :disabled="busy || !chosenRequirement" @click="saveLink(item)">保存关联</button><button class="button button-secondary" type="button" :disabled="busy" @click="saveLink(item, true)">解除关联</button><button class="button button-secondary" type="button" :disabled="busy" @click="linkingId = null">取消关联操作</button></div></div>
        <div v-if="linkHistoryId === item.id.value" class="work-item-events"><p v-if="!linkEvents.length">暂无关联记录。</p><p v-for="event in linkEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldRequirementId ?? '未关联' }} → {{ event.newRequirementId ?? '未关联' }}</p></div>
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
