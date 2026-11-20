<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { formatRecoveryDraft } from '../formatRecoveryDraft'
import type { PersonalTimeEdit } from '../types'
const props = defineProps<{ accessToken: string; tenant: string; project: string; workItemId: string; title: string; canLog: boolean; canManage?: boolean; canManageRecords?: boolean; compact?: boolean; initialEdit?: PersonalTimeEdit | null; initialRange?: {from:string;to:string} | null }>()
const emit = defineEmits<{ 'session-expired': []; 'dirty-change': [value: boolean]; 'draft-change': [value: string | null]; close: [] }>()
type Entry = { id: string; workItemId: { value: string }; workDate: string; hours: number; activity: string; description: string; version: number; voided: boolean }
type Row = { entry: Entry; actorIssuer: string; actorSubject: string }
type Page = { items: Row[]; nextCursor: string | null }
type History = { version: number; action: string; actorSubject: string; reason: string; previousHours: number; currentHours: number; previousDate: string; currentDate: string; previousActivity: string; currentActivity: string; previousDescription: string; currentDescription: string; changedAt: string }
type Summary = { entryCount: number; hours: number; people: { actorIssuer: string; actorSubject: string; hours: number; entryCount: number }[]; workItems: { workItemId: string; hours: number; entryCount: number }[]; activities: { activity: string; hours: number; entryCount: number }[] }
type Request = { id: string; workItemId: string; workDate: string; hours: number; activity: string; description: string }
function storageKey(token: string): string | null {
  try {
    const encoded = token.split('.')[1]; if (!encoded) return null
    const bytes = Uint8Array.from(atob(encoded.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0))
    const identity = JSON.parse(new TextDecoder().decode(bytes)) as { iss?: unknown; sub?: unknown }
    if (typeof identity.iss !== 'string' || typeof identity.sub !== 'string' || !identity.iss || !identity.sub) return null
    return `devflow:time-pending:${JSON.stringify([identity.iss, identity.sub, props.tenant, props.project, props.workItemId])}`
  } catch { return null }
}
let pendingKey = storageKey(props.accessToken)
let pendingToken = props.accessToken
function readPending(): Request | null {
  if (!pendingKey) return null
  try { const raw = sessionStorage.getItem(pendingKey); if (!raw) return null; const value = JSON.parse(raw) as Request; return typeof value.id === 'string' && value.workItemId === props.workItemId && typeof value.workDate === 'string' && typeof value.hours === 'number' && typeof value.activity === 'string' && typeof value.description === 'string' ? value : null } catch { return null }
}
function persistPending(value: Request | null) { if (!pendingKey) return; try { if (value) sessionStorage.setItem(pendingKey, JSON.stringify(value)); else sessionStorage.removeItem(pendingKey) } catch { /* session may be unavailable; retain in-memory retry */ } }
const date = ref(''); const hours = ref(''); const activity = ref('研发'); const description = ref('')
const pending = ref<Request | null>(readPending()); const busy = ref(false); const error = ref(''); const notice = ref(''); const entries = ref<Entry[] | null>(null)
if (pending.value) { date.value = pending.value.workDate; hours.value = String(pending.value.hours); activity.value = pending.value.activity; description.value = pending.value.description }
const cursor = ref<string | null>(null); const from = ref(props.initialRange?.from ?? ''); const to = ref(props.initialRange?.to ?? ''); const appliedFilters = ref('')
const currentItemOnly = ref(false); const projectPerson = ref('')
const edit = ref<Entry | null>(null); const editHours = ref(''); const editReason = ref(''); const editMode = ref<'correct' | 'void'>('correct')
const editOwner = ref<{ issuer: string; subject: string } | null>(null)
const revokedCorrection = ref<string | null>(null)
const history = ref<History[] | null>(null); const historyId = ref(''); const summary = ref<Summary | null>(null); const projectRows = ref<Row[] | null>(null)
const projectCursor = ref<string | null>(null); const projectFilters = ref('')
const managerHistory = ref<History[] | null>(null); const managerHistoryKey = ref('')
const projectPeople = ref<Summary['people']>([])
const dirty = computed(() => busy.value || !!pending.value || !!date.value || !!hours.value || !!description.value || activity.value !== '研发' || !!edit.value || !!revokedCorrection.value)
watch(dirty, value => emit('dirty-change', value), { immediate: true, flush: 'sync' })
watch([date, hours, activity, description, pending, edit, editHours, editReason, editMode, editOwner, revokedCorrection], () => {
  const hasDraft = !!pending.value || !!date.value || !!hours.value || !!description.value || activity.value !== '研发' || !!edit.value || !!revokedCorrection.value
  emit('draft-change', hasDraft ? JSON.stringify({ workItemId: props.workItemId, date: date.value, hours: hours.value, activity: activity.value, description: description.value, pending: pending.value ? { id: pending.value.id } : null, correction: edit.value ? { entry: edit.value, hours: editHours.value, reason: editReason.value, mode: editMode.value, owner: editOwner.value } : revokedCorrection.value ? JSON.parse(revokedCorrection.value) : null }) : null)
}, { immediate: true, deep: true, flush: 'sync' })
watch(() => props.accessToken, (token, previous) => { if (token && token !== previous) revokedCorrection.value = null })
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/time-entries`)
const valid = computed(() => !!date.value && !!activity.value.trim() && Number(hours.value) > 0 && Number(hours.value) <= 24 && /^\d+(\.\d{1,2})?$/.test(hours.value))
function fail(cause: unknown) {
  if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) {
    entries.value = null; cursor.value = null; summary.value = null; projectRows.value = null; projectPeople.value = []; projectPerson.value = ''
    history.value = null; historyId.value = ''; managerHistory.value = null; managerHistoryKey.value = ''
    if (cause.status === 403) {
      if (edit.value) revokedCorrection.value = JSON.stringify({ entry: { ...edit.value }, hours: editHours.value, reason: editReason.value, mode: editMode.value, owner: editOwner.value }, null, 2)
      edit.value = null; editOwner.value = null
    }
    if (cause.status === 401) emit('session-expired')
  }
  error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
}
async function save() {
  if (busy.value || !props.canLog || (!pending.value && !valid.value)) return
  if (pending.value && (pendingKey ? storageKey(props.accessToken) !== pendingKey : props.accessToken !== pendingToken)) { error.value = '当前登录账号已变化，请切回原账号核对登记结果。'; return }
  if (!pending.value) { pendingKey = storageKey(props.accessToken); pendingToken = props.accessToken }
  pending.value ??= { id: crypto.randomUUID(), workItemId: props.workItemId, workDate: date.value, hours: Number(hours.value), activity: activity.value.trim(), description: description.value.trim() }
  persistPending(pending.value)
  busy.value = true; error.value = ''; notice.value = ''
  try { await workflowRequest(props.accessToken, path.value, 'POST', pending.value); persistPending(null); pending.value = null; date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; entries.value = null; notice.value = '工时已登记。' }
  catch (cause) { fail(cause) } finally { busy.value = false }
}
const filters = computed(() => { const q = new URLSearchParams(); if (from.value) q.set('from', from.value); if (to.value) q.set('to', to.value); if (currentItemOnly.value) q.set('workItemId', props.workItemId); return q.toString() })
const projectQuery = computed(() => { const q = new URLSearchParams(filters.value); if (projectPerson.value) { const [issuer, subject] = JSON.parse(projectPerson.value) as string[]; if (issuer && subject) { q.set('actorIssuer', issuer); q.set('actorSubject', subject) } } return q.toString() })
const withQuery = (url: string, query: string) => query ? `${url}?${query}` : url
async function load(more = false) {
  if (busy.value) return
  if (more && (!cursor.value || filters.value !== appliedFilters.value)) return
  busy.value = true; error.value = ''
  try {
    const query = new URLSearchParams(more ? appliedFilters.value : filters.value); if (more && cursor.value) query.set('before', cursor.value)
    const result = await workflowRequest<Page>(props.accessToken, withQuery(`${path.value}/page`, query.toString()))
    entries.value = [...(more ? entries.value ?? [] : []), ...result.items.map(row => row.entry)]; cursor.value = result.nextCursor
    if (!more) appliedFilters.value = filters.value
  } catch (cause) { fail(cause) } finally { busy.value = false }
}
function startEdit(entry: Entry, mode: 'correct' | 'void', owner: { issuer: string; subject: string } | null = null) { edit.value = { ...entry }; editOwner.value = owner; editHours.value = String(entry.hours); editReason.value = ''; editMode.value = mode; error.value = ''; notice.value = '' }
if (props.initialEdit && props.canLog && !props.initialEdit.entry.voided && props.initialEdit.entry.workItemId.value === props.workItemId) startEdit(props.initialEdit.entry, props.initialEdit.mode)
async function saveEdit() {
  if (!edit.value || !editReason.value.trim() || busy.value) return
  const e = edit.value; const invalidHours = !(Number(editHours.value) > 0 && Number(editHours.value) <= 24 && /^\d+(\.\d{1,2})?$/.test(editHours.value))
  if (editMode.value === 'correct' && (!e.workDate || !e.activity.trim() || invalidHours)) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const base = editMode.value === 'void' ? { expectedVersion: e.version, reason: editReason.value.trim() } : { expectedVersion: e.version, workDate: e.workDate, hours: Number(editHours.value), activity: e.activity, description: e.description, reason: editReason.value.trim() }
    const data = editOwner.value ? { ...base, actorIssuer: editOwner.value.issuer, actorSubject: editOwner.value.subject } : base
    const suffix = editOwner.value ? (editMode.value === 'void' ? '/project-void' : '/project-correction') : (editMode.value === 'void' ? '/void' : '')
    const updated = await workflowRequest<Entry>(props.accessToken, `${path.value}/${encodeURIComponent(e.id)}${suffix}`, editMode.value === 'void' ? 'POST' : 'PUT', data)
    entries.value = null; cursor.value = null
    edit.value = null; editOwner.value = null; summary.value = null; projectRows.value = null
    notice.value = updated.voided ? '工时已作废。' : '工时已更正。'
  } catch (cause) { fail(cause) } finally { busy.value = false }
}
async function showHistory(e: Entry) {
  if (busy.value) return; busy.value = true; error.value = ''
  try { history.value = await workflowRequest<History[]>(props.accessToken, `${path.value}/${encodeURIComponent(e.id)}/history`); historyId.value = e.id } catch (cause) { fail(cause) } finally { busy.value = false }
}
onMounted(()=>{if(props.initialRange && props.canManage) void loadProject()})
async function loadProject() {
  if (busy.value || !props.canManage) return; busy.value = true; error.value = ''; summary.value = null; projectRows.value = null
  try { const query = projectQuery.value; const [total, page] = await Promise.all([workflowRequest<Summary>(props.accessToken, withQuery(`${path.value}/summary`, query)), workflowRequest<Page>(props.accessToken, withQuery(`${path.value}/project-page`, query))]); summary.value = total; projectRows.value = page.items; projectCursor.value = page.nextCursor; projectFilters.value = query; if (!projectPerson.value) projectPeople.value = total.people }
  catch (cause) { fail(cause) } finally { busy.value = false }
}
async function loadMoreProject() {
  if (busy.value || !projectCursor.value || projectQuery.value !== projectFilters.value) return
  busy.value = true; error.value = ''
  try { const query = new URLSearchParams(projectFilters.value); query.set('before', projectCursor.value); const page = await workflowRequest<Page>(props.accessToken, withQuery(`${path.value}/project-page`, query.toString())); projectRows.value = [...projectRows.value ?? [], ...page.items]; projectCursor.value = page.nextCursor }
  catch (cause) { fail(cause) } finally { busy.value = false }
}
async function showProjectHistory(row: Row) {
  if (busy.value || !props.canManage) return; busy.value = true; error.value = ''
  try { const query = new URLSearchParams({ actorIssuer: row.actorIssuer, actorSubject: row.actorSubject }); managerHistory.value = await workflowRequest<History[]>(props.accessToken, `${path.value}/${encodeURIComponent(row.entry.id)}/project-history?${query}`); managerHistoryKey.value = JSON.stringify([row.actorIssuer, row.actorSubject, row.entry.id]) }
  catch (cause) { fail(cause) } finally { busy.value = false }
}
async function exportCsv(projectWide: boolean) {
  if (busy.value || !props.accessToken || (projectWide && !props.canManage)) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const response = await fetch(withQuery(`${path.value}/${projectWide ? 'project-export' : 'export'}`, projectWide ? projectQuery.value : filters.value), { headers: { Authorization: `Bearer ${props.accessToken}`, Accept: 'text/csv' } })
    if (!response.ok) { if (response.status === 400) throw new Error('导出失败，请检查筛选条件或缩小日期范围（最多 10000 条）。'); throw new WorkflowError(response.status) }
    const blob = await response.blob(); const url = URL.createObjectURL(blob); const link = document.createElement('a')
    try { link.href = url; link.download = projectWide ? '项目工时.csv' : '我的工时.csv'; document.body.appendChild(link); link.click() } finally { link.remove(); URL.revokeObjectURL(url) }
    notice.value = '工时明细已导出，作废记录已标注。'
  } catch (cause) { fail(cause) } finally { busy.value = false }
}
function discard() {
  if (busy.value || pending.value) return
  date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; emit('close')
}
function abandonPending() {
  if (busy.value || !pending.value) return
  if (window.confirm('登记可能已经成功。请先记录编号并核对个人工时记录，确认放弃本次核对吗？')) {
    persistPending(null); pending.value = null; date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; emit('close')
  }
}
</script>
<template>
  <section class="workspace-form time-entry-panel" aria-label="工时登记">
    <h4>{{ compact ? '工时登记' : `工时 · ${title}` }}</h4>
    <p v-if="!compact" class="workspace-meta">登记当前工作项的实际工时，可查询本项目的个人记录。</p>
    <p v-if="error" role="alert">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="revokedCorrection" class="workspace-form"><p>权限已变化，请复制未保存的更正内容。</p><label>未保存的工时更正<textarea :value="formatRecoveryDraft(revokedCorrection)" aria-label="未保存的工时更正" readonly rows="4" /></label><button class="button button-secondary" type="button" @click="revokedCorrection = null">清除已复制内容</button></div>
    <template v-if="!initialEdit || !edit">
    <form v-if="canLog" class="workspace-form" @submit.prevent="save">
      <div class="workspace-row"><label>工作日期<input v-model="date" aria-label="工作日期" type="date" :disabled="busy || !!pending" required /></label><label>登记小时<input v-model="hours" aria-label="登记小时" type="number" min="0.01" max="24" step="0.01" :disabled="busy || !!pending" required /></label></div>
      <label>工作类型<input v-model="activity" aria-label="工作类型" maxlength="80" :disabled="busy || !!pending" required /></label>
      <label>工作内容<textarea v-model="description" aria-label="工作内容" maxlength="1000" :disabled="busy || !!pending" rows="2" /></label>
      <p v-if="pending">登记结果尚未确认，重试将使用同一记录编号，避免重复登记。登记编号：{{ pending.id }}</p>
      <div class="review-actions"><button class="button button-primary" type="submit" :disabled="busy || (!pending && !valid)">{{ pending ? '重试登记' : '登记工时' }}</button></div>
    </form>
    <div class="workspace-row"><label>开始日期<input v-model="from" aria-label="工时开始日期" type="date" :disabled="busy" /></label><label>结束日期<input v-model="to" aria-label="工时结束日期" type="date" :disabled="busy" /></label></div>
    <label v-if="workItemId" class="time-entry-checkbox"><input v-model="currentItemOnly" aria-label="仅当前工作项" type="checkbox" :disabled="busy" />仅当前工作项</label>
    <label v-if="canManage && (summary || projectPeople.length)">项目工时人员筛选<select v-model="projectPerson" aria-label="项目工时人员筛选" :disabled="busy"><option value="">全部人员</option><option v-for="person in projectPeople" :key="JSON.stringify([person.actorIssuer,person.actorSubject])" :value="JSON.stringify([person.actorIssuer,person.actorSubject])">{{ person.actorSubject }}（{{ person.actorIssuer }}）</option></select></label>
    <div class="review-actions"><button class="button button-secondary" type="button" :disabled="busy" @click="load()">查看我的登记记录</button><button class="button button-secondary" type="button" :disabled="busy" @click="exportCsv(false)">导出我的工时</button><button v-if="canManage" class="button button-secondary" type="button" :disabled="busy" @click="loadProject">查看项目汇总</button><button v-if="canManage" class="button button-secondary" type="button" :disabled="busy" @click="exportCsv(true)">导出项目工时</button><button class="button button-secondary" type="button" :disabled="dirty" @click="emit('close')">关闭</button><button v-if="dirty && !pending && !busy && !edit && !revokedCorrection" class="button button-secondary" type="button" @click="discard">放弃未提交内容</button><button v-if="pending" class="button button-secondary" type="button" :disabled="busy" @click="abandonPending">放弃核对并关闭</button></div>
    <template v-if="entries"><p v-if="!entries.length">当前项目暂无登记记录。</p><ul v-else><li v-for="entry in entries" :key="entry.id"><p>{{ entry.workDate }} · {{ entry.hours }} 小时 · {{ entry.activity }} · {{ entry.description || '无说明' }} <span :title="entry.workItemId.value">（工作项 {{ entry.workItemId.value }}）</span> <strong v-if="entry.voided">已作废</strong></p><div class="review-actions"><button v-if="canLog && !entry.voided" class="button button-secondary" type="button" :disabled="busy || !!edit" :aria-label="`更正工时 ${entry.id}`" @click="startEdit(entry, 'correct')">更正</button><button v-if="canLog && !entry.voided" class="button button-secondary" type="button" :disabled="busy || !!edit" :aria-label="`作废工时 ${entry.id}`" @click="startEdit(entry, 'void')">作废</button><button class="button button-secondary" type="button" :disabled="busy" :aria-label="`工时历史 ${entry.id}`" @click="showHistory(entry)">变更记录</button></div><div v-if="historyId === entry.id && history"><p v-if="!history.length">暂无变更记录。</p><p v-for="event in history" :key="event.version">第 {{ event.version }} 版 · {{ event.action === 'VOID' ? '作废' : '更正' }} · {{ event.actorSubject }} · {{ event.previousDate }} → {{ event.currentDate }} · {{ event.previousHours }} → {{ event.currentHours }} 小时 · {{ event.previousActivity }} → {{ event.currentActivity }} · {{ event.previousDescription || '无说明' }} → {{ event.currentDescription || '无说明' }} · 原因：{{ event.reason }} · {{ event.changedAt }}</p></div></li></ul><button v-if="cursor" class="button button-secondary" type="button" :disabled="busy || filters !== appliedFilters" @click="load(true)">加载更多工时</button></template>
    </template>
    <form v-if="edit" class="workspace-form" @submit.prevent="saveEdit"><h5>{{ editMode === 'void' ? '作废工时' : '更正工时' }}<span v-if="editOwner"> · {{ editOwner.subject }}</span></h5><template v-if="editMode === 'correct'"><label>更正后日期<input v-model="edit.workDate" aria-label="更正后日期" type="date" required /></label><label>更正后小时<input v-model="editHours" aria-label="更正后小时" type="number" min="0.01" max="24" step="0.01" required /></label><label>更正后类型<input v-model="edit.activity" aria-label="更正后类型" maxlength="80" required /></label><label>更正后内容<textarea v-model="edit.description" aria-label="更正后内容" maxlength="1000" /></label></template><label>{{ editMode === 'void' ? '作废原因' : '更正原因' }}<textarea v-model="editReason" :aria-label="editMode === 'void' ? '作废原因' : '更正原因'" maxlength="500" required /></label><div class="review-actions"><button class="button button-primary" type="submit" :disabled="busy || !editReason.trim()">{{ editMode === 'void' ? '确认作废' : '保存更正' }}</button><button class="button button-secondary" type="button" :disabled="busy" @click="edit = null; editOwner = null">取消</button></div></form>
    <div v-if="summary"><p>项目有效工时：{{ summary.hours }} 小时 · {{ summary.entryCount }} 条（不含已作废记录）</p><p v-if="projectQuery !== projectFilters">筛选条件已变更，汇总仍显示上次查询结果。</p><h5>按人员</h5><p v-for="person in summary.people" :key="JSON.stringify([person.actorIssuer,person.actorSubject])" :title="person.actorIssuer">{{ person.actorSubject }} · {{ person.hours }} 小时 · {{ person.entryCount }} 条</p><h5>按工作项</h5><p v-for="item in summary.workItems" :key="item.workItemId">{{ item.workItemId }} · {{ item.hours }} 小时 · {{ item.entryCount }} 条</p><h5>按工作类型</h5><p v-for="activityRow in summary.activities" :key="activityRow.activity">{{ activityRow.activity }} · {{ activityRow.hours }} 小时 · {{ activityRow.entryCount }} 条</p><h5>登记明细</h5><div v-for="row in projectRows" :key="JSON.stringify([row.actorIssuer,row.actorSubject,row.entry.id])" :title="row.actorIssuer"><p>{{ row.actorSubject }} · {{ row.entry.workDate }} · {{ row.entry.hours }} 小时 · {{ row.entry.voided ? '已作废' : row.entry.activity }} · {{ row.entry.description || '无说明' }}</p><button v-if="canManageRecords && !row.entry.voided" class="button button-secondary" type="button" :disabled="busy || !!edit" :aria-label="`代为更正 ${row.actorSubject} ${row.entry.id}`" @click="startEdit(row.entry, 'correct', { issuer: row.actorIssuer, subject: row.actorSubject })">代为更正</button><button v-if="canManageRecords && !row.entry.voided" class="button button-secondary" type="button" :disabled="busy || !!edit" :aria-label="`代为作废 ${row.actorSubject} ${row.entry.id}`" @click="startEdit(row.entry, 'void', { issuer: row.actorIssuer, subject: row.actorSubject })">代为作废</button><button class="button button-secondary" type="button" :disabled="busy" :aria-label="`查看项目工时历史 ${row.actorSubject} ${row.entry.id}`" @click="showProjectHistory(row)">变更记录</button><template v-if="managerHistoryKey === JSON.stringify([row.actorIssuer,row.actorSubject,row.entry.id]) && managerHistory"><p v-if="!managerHistory.length">暂无变更记录。</p><p v-for="event in managerHistory" :key="event.version">第 {{ event.version }} 版 · {{ event.action === 'VOID' ? '作废' : '更正' }} · {{ event.actorSubject }} · {{ event.previousDate }} → {{ event.currentDate }} · {{ event.previousHours }} → {{ event.currentHours }} 小时 · {{ event.previousActivity }} → {{ event.currentActivity }} · {{ event.previousDescription || '无说明' }} → {{ event.currentDescription || '无说明' }} · 原因：{{ event.reason }} · {{ event.changedAt }}</p></template></div><button v-if="projectCursor" class="button button-secondary" type="button" :disabled="busy || projectQuery !== projectFilters" @click="loadMoreProject">加载更多项目工时</button></div>
  </section>
</template>
