<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'
import ManualDecomposition from './ManualDecomposition.vue'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null; manualDecompositionEnabled?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; 'tasks-may-have-changed': [scope: { tenant: string; project: string }] }>()
type Requirement = { id: string; version: number; title: string; description: string }
const tenant = ref(''); const project = ref(''); const title = ref(''); const description = ref('')
const editing = ref<Requirement | null>(null); const requestId = ref<string | null>(null)
const decomposing = ref<Requirement | null>(null)
const items = ref<Requirement[] | null>(null); const versions = ref<Requirement[] | null>(null)
const busy = ref(false); const error = ref(''); const notice = ref('')
const conflict = ref(false); const latest = ref<Requirement | null>(null)
const previewing = ref(false)
const recoveredDraft = ref(''); const reauthenticationRequired = ref(false)
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/requirements`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value && !reauthenticationRequired.value)
const canEdit = computed(() => !props.selection?.permissions || props.selection.permissions.includes('EDIT_REQUIREMENT'))
const canDecompose = computed(() => !!props.manualDecompositionEnabled && (!props.selection?.permissions || (props.selection.permissions.includes('CREATE_WORK_ITEM') && props.selection.permissions.includes('UPDATE_WORK_ITEM'))))
const dirty = computed(() => !!requestId.value || !!editing.value || !!decomposing.value || !!title.value.trim() || !!description.value.trim())
const changed = computed(() => !!editing.value && (title.value !== editing.value.title || description.value !== editing.value.description))
defineExpose({ canSwitchProject: () => !busy.value && !dirty.value })
watch([tenant, project], () => { items.value = null; versions.value = null })
watch([title, description], () => { previewing.value = false })
watch(() => props.selection, value => {
  if (!value) return
  if (dirty.value) { notice.value = '当前需求尚未保存，项目未切换。'; return }
  tenant.value = value.tenant; project.value = value.project; notice.value = `已选择项目：${value.name}`
}, { immediate: true })
function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) {
    if (!dirty.value) { emit('session-expired'); return }
    recoveredDraft.value = JSON.stringify({ tenant: tenant.value, project: project.value, title: title.value, description: description.value, editing: editing.value, requestId: requestId.value }, null, 2)
    reauthenticationRequired.value = true
  }
  if (cause instanceof WorkflowError && cause.status === 403) { items.value = null; versions.value = null }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function load(): Promise<void> {
  if (!canQuery.value || requestId.value || decomposing.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { items.value = await workflowRequest<Requirement[]>(props.accessToken, path.value) } catch (cause) { failed(cause) } finally { busy.value = false }
}
function edit(item: Requirement): void {
  if (dirty.value) { error.value = '请先保存或清空当前需求内容。'; return }
  editing.value = item; title.value = item.title; description.value = item.description; versions.value = null; error.value = ''
}
function clear(): void { if (requestId.value) return; editing.value = null; title.value = ''; description.value = ''; error.value = ''; conflict.value = false; latest.value = null; previewing.value = false }
async function save(): Promise<void> {
  if (!canQuery.value || !canEdit.value || decomposing.value || !title.value.trim() || conflict.value || (editing.value && (!previewing.value || !changed.value))) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    if (editing.value) {
      await workflowRequest<Requirement>(props.accessToken, `${path.value}/${encodeURIComponent(editing.value.id)}`, 'PUT', { expectedVersion: editing.value.version, title: title.value, description: description.value })
    } else {
      requestId.value ??= crypto.randomUUID()
      await workflowRequest<Requirement>(props.accessToken, path.value, 'POST', { id: requestId.value, title: title.value, description: description.value })
    }
    requestId.value = null; editing.value = null; title.value = ''; description.value = ''; previewing.value = false; notice.value = '需求已保存'
    try { items.value = await workflowRequest<Requirement[]>(props.accessToken, path.value) } catch (cause) { failed(cause) }
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status)) requestId.value = null
    if (cause instanceof WorkflowError && cause.status === 409 && editing.value) { previewing.value = false; conflict.value = true; error.value = '需求已发生变化，请保留当前内容并查看最新版本。' }
    else failed(cause)
  } finally { busy.value = false }
}
async function loadLatest(): Promise<void> {
  if (!canQuery.value || !editing.value) return
  busy.value = true; error.value = ''
  try {
    const history = await workflowRequest<Requirement[]>(props.accessToken, `${path.value}/${encodeURIComponent(editing.value.id)}/versions`)
    latest.value = history.reduce<Requirement | null>((best, item) => !best || item.version > best.version ? item : best, null)
    if (!latest.value) error.value = '未找到最新版本，请稍后重试。'
  } catch (cause) { failed(cause) } finally { busy.value = false }
}
function rebase(): void {
  if (!editing.value || !latest.value) return
  if (title.value === editing.value.title) title.value = latest.value.title
  if (description.value === editing.value.description) description.value = latest.value.description
  editing.value = latest.value; latest.value = null; conflict.value = false; error.value = ''
}
async function showVersions(item: Requirement): Promise<void> {
  if (!canQuery.value || requestId.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { versions.value = await workflowRequest<Requirement[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id)}/versions`) } catch (cause) { failed(cause) } finally { busy.value = false }
}
</script>

<template>
  <section id="requirement-workspace" class="content-panel ai-workspace" aria-labelledby="requirements-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="requirements-title">需求</h3><p>记录和维护项目需求，历史版本可查。</p></div></div>
    <div class="workspace-form">
      <div class="workspace-row"><label>租户标识<input v-model="tenant" aria-label="需求管理租户标识" :disabled="busy || dirty || !!selection" /></label><label>项目标识<input v-model="project" aria-label="需求管理项目标识" :disabled="busy || dirty || !!selection" /></label></div>
      <button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!decomposing" @click="load">查看需求</button>
      <div v-if="canEdit" class="workspace-form">
        <label>需求标题<input v-model="title" aria-label="需求管理标题" :disabled="busy || !!requestId || !!decomposing" maxlength="255" /></label>
        <label>需求内容<textarea v-model="description" aria-label="需求管理内容" :disabled="busy || !!requestId || !!decomposing" rows="4" /></label>
        <div class="review-actions"><button v-if="!editing" class="button button-primary" type="button" :disabled="!canQuery || !title.trim() || !!decomposing" @click="save">{{ requestId ? '重试创建' : '创建需求' }}</button><button v-else-if="!previewing" class="button button-primary" type="button" :disabled="!canQuery || !title.trim() || conflict || !changed" @click="previewing = true">预览修改</button><button v-if="dirty && !requestId && !decomposing" class="button button-secondary" type="button" :disabled="busy" @click="clear">清空内容</button><button v-if="conflict" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadLatest">查看最新需求</button></div>
        <div v-if="previewing && editing" class="workspace-history requirement-preview" aria-label="需求修改预览"><p>修改预览 · 基于第 {{ editing.version }} 版</p><p>原标题：{{ editing.title }}</p><p>修改后标题：{{ title }}</p><p>原内容：{{ editing.description }}</p><p>修改后内容：{{ description }}</p><div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery || conflict" @click="save">确认保存修改</button><button class="button button-secondary" type="button" :disabled="busy" @click="previewing = false">继续编辑</button></div></div>
        <p v-if="requestId" class="workspace-meta">创建结果尚未确认，请重试核对。</p>
        <div v-if="latest" class="workspace-history"><p>最新需求（第 {{ latest.version }} 版）</p><p>{{ latest.title }}</p><p>{{ latest.description }}</p><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebase">基于最新版本继续编辑</button></div>
      </div>
      <div v-if="items" class="workspace-history"><p>项目需求（最多 100 条）</p><p v-if="!items.length">当前项目暂无需求。</p><ul v-else><li v-for="item in items" :key="item.id"><span><strong>{{ item.title }}</strong> · 第 {{ item.version }} 版</span><button v-if="canEdit" class="button button-secondary" type="button" :disabled="busy || !!decomposing" :aria-label="`编辑 ${item.title}`" @click="edit(item)">编辑</button><button class="button button-secondary" type="button" :disabled="busy || !!requestId || !!decomposing" :aria-label="`查看版本 ${item.title}`" @click="showVersions(item)">查看版本</button><button v-if="canDecompose" class="button button-secondary" type="button" :disabled="busy || dirty" :aria-label="`分解任务 ${item.title}`" @click="decomposing = item">分解任务</button></li></ul></div>
      <ManualDecomposition v-if="decomposing" :access-token="accessToken" :tenant="tenant" :project="project" :requirement="decomposing" @close="decomposing = null" @session-expired="emit('session-expired')" @tasks-may-have-changed="emit('tasks-may-have-changed', $event)" />
      <div v-if="versions" class="workspace-history"><p>需求版本</p><ul><li v-for="version in versions" :key="version.version"><span><strong>第 {{ version.version }} 版 · {{ version.title }}</strong><br />{{ version.description }}</span></li></ul></div>
    </div>
    <div v-if="recoveredDraft" class="workspace-form"><p>登录已过期，未保存内容仅留在当前页面，请先复制保存。</p><label>未保存草稿<textarea :value="recoveredDraft" aria-label="未保存需求草稿" readonly rows="6" /></label><button class="button button-primary" type="button" @click="emit('session-expired')">重新登录</button></div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
  </section>
</template>
