<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null }>()
const emit = defineEmits<{ 'session-expired': [] }>()
type Requirement = { id: string; version: number }
type Run = { id: string; status: string }
type HistoricalRun = Run & { createdAt: string; request: { skillId: string; sources: { type: string; id: string; version: string }[] } }
type Review = { revision: number; content: string; decision: 'DRAFT' | 'CONFIRMED' }
type RunView = { run: Run; draft: string | null; review: Review | null }

const tenant = ref('')
const project = ref('')
const title = ref('')
const description = ref('')
const skill = ref('requirements-check')
const requirement = ref<Requirement | null>(null)
const run = ref<Run | null>(null)
const modelDraft = ref('')
const editedDraft = ref('')
const review = ref<Review | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const runMayHaveStarted = ref(false)
const reviewConflict = ref(false)
const requirementRequestId = ref<string | null>(null)
const runRequestId = ref<string | null>(null)
const history = ref<HistoricalRun[] | null>(null)
watch([tenant, project], () => { history.value = null })
const basePath = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}`)
const valid = computed(() => !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !!title.value.trim() && !!description.value.trim())
const confirmed = computed(() => review.value?.decision === 'CONFIRMED')
defineExpose({ canSwitchProject: () => !busy.value && !requirementRequestId.value && !title.value.trim() && !description.value.trim() })
watch(() => props.selection, value => {
  if (!value) return
  if (requirementRequestId.value || title.value.trim() || description.value.trim()) { notice.value = '当前需求尚未清空，项目未切换。'; return }
  tenant.value = value.tenant; project.value = value.project; notice.value = `已选择项目：${value.name}`
})
const skillName = (value: string): string => ({ 'requirements-check': '需求完整性检查', 'acceptance-draft': '验收标准', 'task-breakdown': '任务拆分' }[value] ?? value)
const statusName = (value: string): string => ({ PENDING: '待生成', RUNNING: '生成中', SUCCEEDED: '已生成', FAILED: '生成失败', CANCELLED: '已取消' }[value] ?? value)

async function refreshRun(): Promise<RunView> {
  if (!run.value) throw new Error('运行记录不存在')
  return workflowRequest<RunView>(props.accessToken, `${basePath.value}/ai-runs/${encodeURIComponent(run.value.id)}`)
}

async function loadHistory(): Promise<void> {
  if (!props.accessToken || !tenant.value.trim() || !project.value.trim() || busy.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { history.value = await workflowRequest<HistoricalRun[]>(props.accessToken, `${basePath.value}/ai-runs`) }
  catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
    error.value = cause instanceof Error ? cause.message : '无法读取生成记录。'
  } finally { busy.value = false }
}

async function openHistory(item: HistoricalRun): Promise<void> {
  if (busy.value) return
  if ((title.value || description.value || editedDraft.value) && !window.confirm('打开记录会替换页面上的内容，请确认已保存或复制。继续吗？')) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const view = await workflowRequest<RunView & { run: HistoricalRun }>(props.accessToken, `${basePath.value}/ai-runs/${encodeURIComponent(item.id)}`)
    const source = view.run.request.sources.find(value => value.type === 'requirement')
    if (!source) throw new Error('记录缺少需求来源，无法打开。')
    const saved = await workflowRequest<Requirement & { title: string; description: string }>(props.accessToken, `${basePath.value}/requirements/${encodeURIComponent(source.id)}/versions/${encodeURIComponent(source.version)}`)
    title.value = saved.title; description.value = saved.description; skill.value = view.run.request.skillId
    requirement.value = saved; requirementRequestId.value = saved.id; runRequestId.value = view.run.id
    modelDraft.value = ''; editedDraft.value = ''; review.value = null; reviewConflict.value = false
    runMayHaveStarted.value = view.run.status !== 'PENDING'; applyView(view); history.value = null
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
    error.value = cause instanceof Error ? cause.message : '无法打开生成记录。'
  } finally { busy.value = false }
}

async function recoverRun(): Promise<void> {
  if (!props.accessToken || !run.value || run.value.status !== 'RUNNING' || busy.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ recovered: boolean; run: Run }>(props.accessToken, `${basePath.value}/ai-runs/${encodeURIComponent(run.value.id)}/recover`, 'POST')
    run.value = result.run
    notice.value = result.recovered ? '已结束中断的运行，可以重新生成。' : '运行尚未达到恢复条件或状态已变化，请稍后查看。'
    if (result.run.status === 'SUCCEEDED') applyView(await refreshRun())
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
    error.value = cause instanceof Error ? cause.message : '暂时无法检查运行状态。'
  } finally { busy.value = false }
}

function applyView(view: RunView): void {
  run.value = view.run
  if (view.draft != null) {
    modelDraft.value = view.draft
    review.value = view.review
    editedDraft.value = view.review?.content ?? view.draft
  }
}

async function generate(): Promise<void> {
  if (!valid.value || busy.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    if (!requirement.value) {
      requirementRequestId.value ??= crypto.randomUUID()
      requirement.value = await workflowRequest<Requirement>(props.accessToken, `${basePath.value}/requirements`, 'POST', { id: requirementRequestId.value, title: title.value, description: description.value })
    }
    if (run.value && runMayHaveStarted.value) {
      const existing = await refreshRun()
      applyView(existing)
      if (existing.run.status === 'SUCCEEDED') return
      if (existing.run.status === 'RUNNING') { notice.value = '建议仍在生成，请稍后查看。'; return }
      if (existing.run.status === 'FAILED' || existing.run.status === 'CANCELLED') { run.value = null; runRequestId.value = null }
    }
    if (!run.value) {
      runRequestId.value ??= crypto.randomUUID()
      run.value = await workflowRequest<Run>(props.accessToken, `${basePath.value}/ai-runs`, 'POST', { id: runRequestId.value, requirementId: requirement.value.id, version: requirement.value.version, skillId: skill.value })
      runMayHaveStarted.value = false
    }
    runMayHaveStarted.value = true
    await workflowRequest<Run>(props.accessToken, `${basePath.value}/ai-runs/${encodeURIComponent(run.value.id)}/execute`, 'POST')
    applyView(await refreshRun())
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
    error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后再试。'
  } finally { busy.value = false }
}

async function saveReview(decision: 'DRAFT' | 'CONFIRMED'): Promise<void> {
  if (!props.accessToken || !run.value || busy.value || confirmed.value || reviewConflict.value || !editedDraft.value.trim()) return
  if (decision === 'CONFIRMED' && !window.confirm('确认后本次修订将只读。确定要确认吗？')) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    review.value = await workflowRequest<Review>(props.accessToken, `${basePath.value}/ai-runs/${encodeURIComponent(run.value.id)}/reviews`, 'POST', {
      expectedRevision: review.value?.revision ?? 0, content: editedDraft.value, decision,
    })
    notice.value = decision === 'CONFIRMED' ? '已确认，本次修订只读。' : '草稿已保存'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
    if (cause instanceof WorkflowError && cause.status === 409) {
      try {
        const latest = await refreshRun()
        if (latest.review && latest.review.revision === (review.value?.revision ?? 0) + 1 && latest.review.content === editedDraft.value && latest.review.decision === decision) {
          review.value = latest.review
          notice.value = decision === 'CONFIRMED' ? '已确认，本次修订只读。' : '草稿已保存'
          return
        }
        reviewConflict.value = true
        error.value = '修订已发生变化，请先复制当前内容，并联系项目负责人核对已保存版本。'
        return
      } catch (refreshError) {
        if (refreshError instanceof WorkflowError && refreshError.status === 401) { emit('session-expired'); return }
        error.value = '暂时无法核对保存结果，请保留当前内容后重试。'
        return
      }
    }
    error.value = cause instanceof Error ? cause.message : '保存失败，请稍后再试。'
  }
  finally { busy.value = false }
}

function startNew(): void {
  requirement.value = null; run.value = null; modelDraft.value = ''; editedDraft.value = ''
  review.value = null; error.value = ''; notice.value = ''; runMayHaveStarted.value = false; reviewConflict.value = false
  requirementRequestId.value = null; runRequestId.value = null
}

function chooseAnotherSkill(): void {
  run.value = null; runRequestId.value = null; runMayHaveStarted.value = false
  modelDraft.value = ''; editedDraft.value = ''; review.value = null; error.value = ''; notice.value = ''; reviewConflict.value = false
}
</script>

<template>
  <section id="ai-workspace" class="ai-workspace content-panel" aria-labelledby="ai-workspace-title">
    <div class="section-heading">
      <div><p class="panel-kicker">AI 协作</p><h3 id="ai-workspace-title">从需求到行动建议</h3><p>先保存需求版本，再生成建议；内容由你检查、修改和确认。</p></div>
      <button v-if="requirementRequestId" class="button button-secondary" type="button" :disabled="busy" @click="startNew">新建一份</button>
    </div>
    <p v-if="!accessToken" class="workspace-message">请先登录，才能使用 AI 协作。</p>
    <form class="workspace-form" @submit.prevent="generate">
      <div class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="租户标识" :disabled="!!requirementRequestId || busy || !!selection" autocomplete="off" required /></label>
        <label>项目标识<input v-model="project" aria-label="项目标识" :disabled="!!requirementRequestId || busy || !!selection" autocomplete="off" required /></label>
      </div>
      <button class="button button-secondary" type="button" :disabled="!accessToken || !tenant.trim() || !project.trim() || busy" @click="loadHistory">查看我的生成记录</button>
      <div v-if="history" class="workspace-history" aria-label="我的生成记录">
        <p>最近 50 条记录</p>
        <p v-if="!history.length">该项目暂无我的生成记录。</p>
        <ul v-else><li v-for="item in history" :key="item.id"><span>{{ new Date(item.createdAt).toLocaleString() }} · {{ skillName(item.request.skillId) }} · {{ statusName(item.status) }}</span><button class="button button-secondary" type="button" :aria-label="`打开 ${item.id}`" :disabled="busy" @click="openHistory(item)">打开</button></li></ul>
      </div>
      <label>需求标题<input v-model="title" aria-label="需求标题" :disabled="!!requirementRequestId || busy" maxlength="255" required /></label>
      <label>需求内容<textarea v-model="description" aria-label="需求内容" :disabled="!!requirementRequestId || busy" rows="5" required></textarea></label>
      <div class="workspace-row workspace-actions">
        <label>建议类型<select v-model="skill" :disabled="!!runRequestId || busy"><option value="requirements-check">需求完整性检查</option><option value="acceptance-draft">生成验收标准</option><option value="task-breakdown">任务拆分预览</option></select></label>
        <button class="button button-primary" type="submit" :disabled="!valid || busy || !!modelDraft">{{ busy ? '处理中…' : requirement ? '继续生成建议' : '保存需求并生成建议' }}</button>
      </div>
      <p v-if="requirement" class="workspace-meta">需求版本 {{ requirement.version }} · {{ requirement.id }}</p>
      <div v-if="run?.status === 'RUNNING'" class="workspace-meta">运行仍在处理中；超过 11 分钟且未完成时，可检查并结束中断的运行。 <button class="button button-secondary" type="button" :disabled="busy || !accessToken" @click="recoverRun">检查并恢复中断的生成</button></div>
      <p class="workspace-meta">生成时，当前需求内容会发送给管理员配置的模型服务。</p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="modelDraft" class="workspace-result">
      <div class="workspace-result-heading"><div><h4>模型建议</h4><p>以下内容来自模型，请结合项目实际核实。</p></div><span class="count-chip">原始草稿</span></div>
      <div class="model-draft">{{ modelDraft }}</div>
      <label>人工修订<textarea v-model="editedDraft" aria-label="人工修订" :disabled="busy || confirmed" rows="7"></textarea></label>
      <div class="review-actions">
        <button class="button button-secondary" type="button" :disabled="!accessToken || busy || confirmed || reviewConflict || !editedDraft.trim()" @click="saveReview('DRAFT')">保存草稿</button>
        <button class="button button-primary" type="button" :disabled="!accessToken || busy || confirmed || reviewConflict || !editedDraft.trim()" @click="saveReview('CONFIRMED')">确认修订</button>
      </div>
      <p v-if="review" class="workspace-meta">修订版本 {{ review.revision }} · {{ confirmed ? '已确认，只读' : '草稿' }}</p>
      <button class="button button-secondary" type="button" :disabled="busy" @click="chooseAnotherSkill">基于同一需求生成其他建议</button>
    </div>
  </section>
</template>
