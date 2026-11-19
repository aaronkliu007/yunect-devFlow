<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'

type Case = { id: string; version: number; title: string; steps: string; expected: string; requirementId: string | null; requirementVersion: number | null }
type Requirement = { id: string; version: number; title: string }
type Run = { id: string; caseVersion: number; result: string; notes: string; actorSubject: string; actorIssuer: string; executedAt: string }
type RunRequest = { id: string; caseVersion: number; result: string; notes: string }
const props = defineProps<{ accessToken: string; selection: ProjectSelection | null; active?: boolean; requirementEnabled?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; 'login-requested': [] }>()
const items = ref<Case[] | null>(null); const details = ref<Case | null>(null); const runs = ref<Run[] | null>(null); const selected = ref<Case | null>(null)
const editing = ref<Case | null>(null); const creating = ref(false); const title = ref(''); const steps = ref(''); const expected = ref(''); const requirementId = ref(''); const requirementVersion = ref('')
const requirementChoices = ref<Requirement[] | null>(null); const requirementTitle = ref('')
const createId = ref<string | null>(null); const pendingRun = ref<RunRequest | null>(null); const executing = ref<Case | null>(null); const result = ref(''); const notes = ref('')
let automaticAttempt = ''
const busy = ref(false); const error = ref(''); const notice = ref(''); const recovered = ref(''); const reauthenticationRequired = ref(false)
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.selection?.tenant ?? '')}/projects/${encodeURIComponent(props.selection?.project ?? '')}/test-cases`)
const canManage = computed(() => !!props.selection?.permissions?.includes('MANAGE_TEST_CASES'))
const canExecute = computed(() => !!props.selection?.permissions?.includes('EXECUTE_TESTS'))
const dirty = computed(() => creating.value || !!editing.value || !!executing.value || !!pendingRun.value || !!createId.value)
defineExpose({ canSwitchProject: () => !busy.value && !dirty.value && !recovered.value })
function reset(): void { automaticAttempt = ''; requirementChoices.value = null; requirementTitle.value = ''; items.value = null; details.value = null; runs.value = null; selected.value = null; editing.value = null; creating.value = false; executing.value = null; pendingRun.value = null; createId.value = null; title.value = ''; steps.value = ''; expected.value = ''; requirementId.value = ''; requirementVersion.value = ''; notes.value = ''; error.value = ''; notice.value = ''; recovered.value = ''; reauthenticationRequired.value = false }
function draftSnapshot(): string {
  const draft = creating.value ? { title: title.value, steps: steps.value, expected: expected.value, requirementId: requirementId.value, requirementVersion: requirementVersion.value, createId: createId.value } : editing.value ? { caseId: editing.value.id, title: title.value !== editing.value.title ? title.value : undefined, steps: steps.value !== editing.value.steps ? steps.value : undefined, expected: expected.value !== editing.value.expected ? expected.value : undefined, requirementId: requirementId.value !== (editing.value.requirementId ?? '') ? requirementId.value : undefined, requirementVersion: requirementVersion.value !== String(editing.value.requirementVersion ?? '') ? requirementVersion.value : undefined } : { caseId: executing.value?.id, execution: pendingRun.value ?? { result: result.value, notes: notes.value } }
  return JSON.stringify(draft, null, 2)
}
watch(() => [props.accessToken, props.selection?.tenant, props.selection?.project], (current, previous) => {
  const retain = !!previous?.[0] && !current[0] && dirty.value ? draftSnapshot() : ''
  reset()
  if (retain) { recovered.value = retain; reauthenticationRequired.value = true }
})
function fail(cause: unknown): void {
  if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) {
    if (dirty.value) { recovered.value = draftSnapshot(); reauthenticationRequired.value = cause.status === 401 }
    requirementChoices.value = null; requirementTitle.value = ''; items.value = null; details.value = null; runs.value = null; selected.value = null; editing.value = null; creating.value = false; executing.value = null; pendingRun.value = null; createId.value = null
    title.value = ''; steps.value = ''; expected.value = ''; notes.value = ''
    if (cause.status === 401 && !recovered.value) emit('session-expired')
  }
  error.value = cause instanceof Error ? cause.message : '操作失败，请稍后重试。'
}
async function load(): Promise<void> {
  if (!props.active || !props.accessToken || !props.selection || busy.value || dirty.value) return
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try { const value=await workflowRequest<Case[]>(token,url); if (props.accessToken===token && path.value===url) items.value=value }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
watch(() => [props.active, props.accessToken, props.selection?.tenant, props.selection?.project, busy.value], () => { if (!props.active || !props.accessToken || !props.selection || items.value || busy.value || dirty.value) return; const key=JSON.stringify([props.accessToken,path.value]); if (key === automaticAttempt) return; automaticAttempt=key; void load() }, { immediate: true })
function edit(item?: Case): void { if (busy.value || dirty.value || !canManage.value) return; editing.value=item ?? null; creating.value=!item; title.value=item?.title ?? ''; steps.value=item?.steps ?? ''; expected.value=item?.expected ?? ''; requirementId.value=item?.requirementId ?? ''; requirementVersion.value=item?.requirementVersion ? String(item.requirementVersion) : ''; requirementTitle.value=''; requirementChoices.value=null; error.value='' }
function cancelEdit(): void { if (busy.value || createId.value) return; editing.value=null; creating.value=false; title.value=''; steps.value=''; expected.value=''; requirementId.value=''; requirementVersion.value='' }
async function chooseRequirements(): Promise<void> {
  if (busy.value || !props.requirementEnabled || !props.selection || !canManage.value) return
  const token=props.accessToken; const url=path.value; const base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/requirements`
  busy.value=true; error.value=''
  try { const rows=await workflowRequest<Requirement[]>(token,base); if (props.accessToken===token && path.value===url) requirementChoices.value=rows }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
function selectRequirement(item: Requirement): void { requirementId.value=item.id; requirementVersion.value=String(item.version); requirementTitle.value=item.title; requirementChoices.value=null }
function clearRequirement(): void { requirementId.value=''; requirementVersion.value=''; requirementTitle.value=''; requirementChoices.value=null }
async function saveCase(): Promise<void> {
  if (busy.value || !canManage.value || !title.value.trim() || !steps.value.trim() || !expected.value.trim() || (!!requirementId.value.trim() !== !!requirementVersion.value.trim())) return
  const token=props.accessToken; const url=path.value; const item=editing.value; busy.value=true; error.value=''
  const content={ title:title.value.trim(), steps:steps.value, expected:expected.value, requirementId:requirementId.value.trim() || null, requirementVersion:requirementVersion.value ? Number(requirementVersion.value) : null }
  try {
    if (item) await workflowRequest(token,`${url}/${encodeURIComponent(item.id)}`,'PUT',{ ...content, expectedVersion:item.version })
    else { createId.value ??= crypto.randomUUID(); await workflowRequest(token,url,'POST',{ ...content,id:createId.value }) }
    if (props.accessToken!==token || path.value!==url) return
    createId.value=null; editing.value=null; creating.value=false; title.value=''; steps.value=''; expected.value=''; notice.value='用例已保存。'
  } catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) createId.value=null; fail(cause) } }
  finally { busy.value=false }
  if (props.accessToken===token && path.value===url && !dirty.value) await load()
}
async function showRuns(item: Case): Promise<void> {
  if (busy.value || dirty.value) return
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try { const value=await workflowRequest<Run[]>(token,`${url}/${encodeURIComponent(item.id)}/executions`); if (props.accessToken===token && path.value===url) { selected.value=item; runs.value=value } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function showRunVersion(item: Case, version: number): Promise<void> {
  if (busy.value || dirty.value) return
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try { const value=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(item.id)}/versions/${version}`); if (props.accessToken===token && path.value===url) details.value=value }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
function startRun(item: Case): void { if (busy.value || dirty.value || !canExecute.value) return; executing.value=item; result.value=''; notes.value=''; error.value='' }
function cancelRun(): void { if (!busy.value && !pendingRun.value) { executing.value=null; notes.value='' } }
async function saveRun(): Promise<void> {
  if (busy.value || !canExecute.value || !executing.value || !result.value || (result.value !== 'PASS' && !notes.value.trim())) return
  const token=props.accessToken; const url=path.value; const item=executing.value; busy.value=true; error.value=''
  pendingRun.value ??= { id:crypto.randomUUID(), caseVersion:item.version, result:result.value, notes:notes.value }
  try { await workflowRequest(token,`${url}/${encodeURIComponent(item.id)}/executions`,'POST',pendingRun.value); if (props.accessToken!==token || path.value!==url) return; pendingRun.value=null; executing.value=null; notes.value=''; notice.value='执行结果已记录。' }
  catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) pendingRun.value=null; fail(cause) } }
  finally { busy.value=false }
  if (props.accessToken===token && path.value===url && !dirty.value) await showRuns(item)
}
</script>
<template>
  <section class="content-panel" aria-label="测试用例">
    <div class="work-item-toolbar"><button class="button button-secondary" :disabled="busy || dirty" @click="load">刷新列表</button><button v-if="canManage" class="button button-primary" :disabled="busy || dirty" @click="edit()">新建用例</button></div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="recovered" class="workspace-form"><label>未保存内容<textarea :value="recovered" aria-label="未保存测试草稿" readonly rows="5" /></label><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" type="button" @click="recovered = ''">清除本地草稿</button></div>
    <div v-if="creating || editing" class="workspace-form requirement-editor">
      <label>用例标题<input v-model="title" aria-label="用例标题" maxlength="255" :disabled="busy || !!createId" /></label>
      <label>测试步骤<textarea v-model="steps" aria-label="测试步骤" rows="3" :disabled="busy || !!createId" /></label>
      <label>预期结果<textarea v-model="expected" aria-label="预期结果" rows="3" :disabled="busy || !!createId" /></label>
      <div class="workspace-form"><div class="section-heading"><strong>关联需求（选填）</strong><button v-if="requirementEnabled" class="button button-secondary" :disabled="busy || !!createId" @click="chooseRequirements">选择需求</button></div><p v-if="requirementId" class="requirement-detail-description">{{ requirementTitle || requirementId }} · 第 {{ requirementVersion }} 版 <button class="button button-secondary" :disabled="busy || !!createId" @click="clearRequirement">解除关联</button></p><p v-else class="workspace-meta">尚未关联需求。</p><div v-if="requirementChoices"><p v-if="!requirementChoices.length">当前项目暂无需求。</p><p v-if="requirementChoices.length === 100">仅显示前 100 条需求。</p><div class="review-actions"><button v-for="requirement in requirementChoices" :key="requirement.id" class="button button-secondary" :title="requirement.title" :aria-label="`关联${requirement.title} 第 ${requirement.version} 版`" @click="selectRequirement(requirement)">{{ requirement.title }} · 第 {{ requirement.version }} 版</button></div></div></div>
      <div class="review-actions"><button class="button button-primary" :disabled="busy || !title.trim() || !steps.trim() || !expected.trim()" @click="saveCase">{{ createId ? '重试创建' : '保存用例' }}</button><button v-if="!createId" class="button button-secondary" :disabled="busy" @click="cancelEdit">取消</button></div>
      <p v-if="createId" class="workspace-meta">创建结果尚未确认，请重试同一请求。</p>
    </div>
    <div v-if="executing" class="workspace-form requirement-editor"><p><strong>{{ executing.title }}</strong> · 第 {{ executing.version }} 版</p><p class="requirement-detail-description">步骤：{{ executing.steps }}</p><p class="requirement-detail-description">预期：{{ executing.expected }}</p>
      <label>执行结果<select v-model="result" aria-label="执行结果" :disabled="busy || !!pendingRun"><option value="" disabled>请选择结果</option><option value="PASS">通过</option><option value="FAIL">失败</option><option value="BLOCKED">阻塞</option><option value="SKIPPED">跳过</option></select></label>
      <label>执行说明<textarea v-model="notes" aria-label="执行说明" :disabled="busy || !!pendingRun" rows="3" /></label>
      <div class="review-actions"><button class="button button-primary" :disabled="busy || !result || (result !== 'PASS' && !notes.trim())" @click="saveRun">{{ pendingRun ? '重试记录' : '记录执行' }}</button><button v-if="!pendingRun" class="button button-secondary" :disabled="busy" @click="cancelRun">取消</button></div>
      <p v-if="pendingRun" class="workspace-meta">执行结果尚未确认，请重试同一请求。</p>
    </div>
    <div v-if="items" class="workspace-history record-list" role="table" aria-label="项目测试用例"><div class="record-head record-requirement" role="row"><span>用例</span><span>版本</span><span>操作</span></div><p v-if="!items.length">当前项目暂无测试用例。</p><ul><li v-for="item in items" :key="item.id" class="record-summary record-requirement" role="row"><span class="record-title"><button class="record-title-button" :disabled="busy || dirty" :title="item.title" :aria-label="`查看用例 ${item.title}`" @click="details = item">{{ item.title }}</button></span><span>第 {{ item.version }} 版</span><div class="record-actions"><button v-if="canManage" class="button button-secondary" :disabled="busy || dirty" :aria-label="`编辑 ${item.title}`" @click="edit(item)">编辑</button><button v-if="canExecute" class="button button-secondary" :disabled="busy || dirty" :aria-label="`执行 ${item.title}`" @click="startRun(item)">执行</button><button class="button button-secondary" :disabled="busy || dirty" :aria-label="`执行记录 ${item.title}`" @click="showRuns(item)">执行记录</button></div></li></ul><p v-if="items.length === 100">当前仅显示前 100 个用例。</p></div>
    <div v-if="details" class="workspace-history" aria-label="用例详情"><div class="section-heading"><strong>{{ details.title }} · 第 {{ details.version }} 版</strong><button class="button button-secondary" :disabled="busy || dirty" @click="details = null">关闭详情</button></div><p>测试步骤</p><p class="requirement-detail-description">{{ details.steps }}</p><p>预期结果</p><p class="requirement-detail-description">{{ details.expected }}</p><p v-if="details.requirementId" class="requirement-detail-description">关联需求：{{ details.requirementId }} · 第 {{ details.requirementVersion }} 版</p></div>
    <div v-if="runs && selected" class="workspace-history"><p>{{ selected.title }} · 执行记录</p><p v-if="!runs.length">暂无执行记录。</p><div v-for="run in runs" :key="run.id"><p>第 {{ run.caseVersion }} 版 · {{ ({ PASS:'通过', FAIL:'失败', BLOCKED:'阻塞', SKIPPED:'跳过' } as Record<string,string>)[run.result] ?? run.result }} · {{ run.actorSubject }} · {{ run.executedAt }} UTC</p><p class="requirement-detail-description">{{ run.notes || '无说明' }}</p><button class="button button-secondary" :disabled="busy || dirty" :aria-label="`查看执行用例第 ${run.caseVersion} 版`" @click="showRunVersion(selected, run.caseVersion)">查看执行用例</button></div><p v-if="runs.length === 100">当前仅显示最近 100 条执行记录。</p></div>
  </section>
</template>
