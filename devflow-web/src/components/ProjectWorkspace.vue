<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string; allowSelection?: () => boolean }>()
const emit = defineEmits<{ 'session-expired': []; select: [value: { tenant: string; project: string; name: string }] }>()
type Action = 'VIEW' | 'CREATE_WORK_ITEM' | 'UPDATE_WORK_ITEM' | 'EDIT_REQUIREMENT' | 'MANAGE_PROJECT'
type Project = { project: { localId: string }; name: string }
type Member = { issuer: string; subject: string; permissions: Action[]; revision: number }
type Change = { actorSubject: string; targetSubject: string; previousPermissions: Action[]; permissions: Action[]; occurredAt: string }
const options: { value: Action; label: string }[] = [
  { value: 'VIEW', label: '查看项目' }, { value: 'CREATE_WORK_ITEM', label: '创建工作项' },
  { value: 'UPDATE_WORK_ITEM', label: '更新工作项' }, { value: 'EDIT_REQUIREMENT', label: '编辑需求' },
  { value: 'MANAGE_PROJECT', label: '管理项目成员' },
]
const tenant = ref(''); const projectId = ref(''); const name = ref('')
const projects = ref<Project[] | null>(null); const selected = ref<Project | null>(null)
const issuer = ref(''); const subject = ref(''); const member = ref<Member | null>(null); const actions = ref<Action[]>([])
const changes = ref<Change[] | null>(null); const busy = ref(false); const error = ref(''); const notice = ref('')
const pendingCreate = ref(false)
const memberConflict = ref(false)
const memberDirty = computed(() => memberConflict.value || (!!member.value && (actions.value.length !== member.value.permissions.length || actions.value.some(action => !member.value?.permissions.includes(action)))))
const base = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects`)
const selectedPath = computed(() => `${base.value}/${encodeURIComponent(selected.value?.project.localId ?? '')}`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !busy.value && !pendingCreate.value)
watch(tenant, () => { projects.value = null; selected.value = null; member.value = null; memberConflict.value = false; changes.value = null })
watch([issuer, subject], () => { member.value = null; memberConflict.value = false })

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
function select(project: Project): boolean {
  if (memberDirty.value) { error.value = '成员权限尚未保存，请先保存或撤销更改。'; return false }
  if (props.allowSelection && !props.allowSelection()) { error.value = '需求或工作项尚有未保存内容，请处理后再切换项目。'; return false }
  error.value = ''
  selected.value = project; member.value = null; memberConflict.value = false; actions.value = []; changes.value = null
  emit('select', { tenant: tenant.value.trim(), project: project.project.localId, name: project.name })
  return true
}
async function load(): Promise<void> {
  if (!canQuery.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { projects.value = await workflowRequest<Project[]>(props.accessToken, base.value) }
  catch (cause) { failed(cause) }
  finally { busy.value = false }
}
async function create(): Promise<void> {
  if (!props.accessToken || !tenant.value.trim() || !projectId.value.trim() || !name.value.trim() || busy.value) return
  busy.value = true; pendingCreate.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Project>(props.accessToken, base.value, 'POST', { projectId: projectId.value.trim(), name: name.value })
    pendingCreate.value = false; projectId.value = ''; name.value = ''
    notice.value = select(result) ? '项目已创建' : '项目已创建，但当前表单有未保存内容，暂未切换。'
    try { projects.value = await workflowRequest<Project[]>(props.accessToken, base.value) } catch (cause) { failed(cause) }
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) pendingCreate.value = false
    failed(cause)
  } finally { busy.value = false }
}
async function queryMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !issuer.value.trim() || !subject.value.trim()) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    member.value = await workflowRequest<Member>(props.accessToken, `${selectedPath.value}/members/permissions/query`, 'POST', { issuer: issuer.value, subject: subject.value })
    actions.value = [...member.value.permissions]; memberConflict.value = false
  } catch (cause) { failed(cause) }
  finally { busy.value = false }
}
async function saveMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !member.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    member.value = await workflowRequest<Member>(props.accessToken, `${selectedPath.value}/members/permissions`, 'PUT', {
      issuer: member.value.issuer, subject: member.value.subject, permissions: actions.value, expectedRevision: member.value.revision,
    })
    actions.value = [...member.value.permissions]; notice.value = '成员权限已保存'; changes.value = null
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) { member.value = null; memberConflict.value = true; error.value = '成员权限已发生变化，请重新查询并核对后保存。' }
    else failed(cause)
  } finally { busy.value = false }
}
async function loadHistory(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { changes.value = await workflowRequest<Change[]>(props.accessToken, `${selectedPath.value}/permission-history`) }
  catch (cause) { failed(cause) }
  finally { busy.value = false }
}
const actionText = (values: Action[]): string => values.length ? values.map(value => options.find(option => option.value === value)?.label ?? value).join('、') : '无权限'
function discardMemberEdits(): void { actions.value = member.value ? [...member.value.permissions] : []; memberConflict.value = false; error.value = '' }
</script>

<template>
  <section id="project-workspace" class="content-panel ai-workspace" aria-labelledby="projects-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="projects-title">项目</h3><p>选择有权访问的项目，或由租户管理员创建项目。</p></div></div>
    <div class="workspace-form">
      <label>租户标识<input v-model="tenant" aria-label="项目目录租户标识" :disabled="busy || pendingCreate || memberDirty" /></label>
      <button class="button button-secondary" type="button" :disabled="!canQuery" @click="load">查看我的项目</button>
      <div v-if="projects" class="workspace-history"><p>最多显示 100 个项目</p><p v-if="!projects.length">没有可查看的项目。</p>
        <ul v-else><li v-for="project in projects" :key="project.project.localId"><span><strong>{{ project.name }}</strong> · {{ project.project.localId }}</span><button class="button button-secondary" type="button" :disabled="busy" :aria-label="`选择 ${project.name}`" @click="select(project)">选择</button></li></ul>
      </div>
      <details><summary>创建项目</summary><div class="workspace-form project-create">
        <label>项目标识<input v-model="projectId" aria-label="新项目标识" :disabled="busy || pendingCreate" placeholder="小写字母、数字、横线或下划线" /></label>
        <label>项目名称<input v-model="name" aria-label="新项目名称" :disabled="busy || pendingCreate" maxlength="160" /></label>
        <button class="button button-primary" type="button" :disabled="busy || !accessToken || !tenant.trim() || !projectId.trim() || !name.trim()" @click="create">{{ pendingCreate ? '重试创建项目' : '创建项目' }}</button>
        <p v-if="pendingCreate" class="workspace-meta">结果尚未确认，请重试以核对，避免重复创建。</p>
      </div></details>
      <div v-if="selected" class="project-members">
        <h4>成员权限 · {{ selected.name }}</h4>
        <p>仅项目管理员可管理当前租户中的有效成员；跨中心邀请尚未开放。</p>
        <div class="workspace-row"><label>身份签发方<input v-model="issuer" aria-label="成员身份签发方" :disabled="busy || memberDirty" /></label><label>账号标识<input v-model="subject" aria-label="成员账号标识" :disabled="busy || memberDirty" /></label></div>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !issuer.trim() || !subject.trim() || (memberDirty && !memberConflict)" @click="queryMember">查询成员权限</button>
        <fieldset class="project-permissions" :disabled="!member || busy"><legend>权限</legend><label v-for="option in options" :key="option.value"><input v-model="actions" type="checkbox" :value="option.value" /> {{ option.label }}</label></fieldset>
        <p class="workspace-meta">选择任何权限时需包含“查看项目”；全部取消表示移除该成员的项目权限。</p>
        <div class="review-actions"><button class="button button-primary" type="button" :disabled="!member || !canQuery" @click="saveMember">保存成员权限</button><button v-if="memberDirty" class="button button-secondary" type="button" :disabled="busy" @click="discardMemberEdits">撤销未保存的更改</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadHistory">查看授权记录</button></div>
        <div v-if="changes" class="workspace-history"><p>最近 100 条授权记录</p><p v-if="!changes.length">暂无授权变更记录。</p><ul v-else><li v-for="(change,index) in changes" :key="index"><span>{{ new Date(change.occurredAt).toLocaleString() }} · {{ change.actorSubject }} → {{ change.targetSubject }}：{{ actionText(change.previousPermissions) }} → {{ actionText(change.permissions) }}</span></li></ul></div>
      </div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
  </section>
</template>
