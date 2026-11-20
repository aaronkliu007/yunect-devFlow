<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string; allowSelection?: () => boolean; discoverTenants?: boolean; active?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; select: [value: { tenant: string; project: string; name: string; permissions?: string[] }] }>()
type Action = 'VIEW' | 'CREATE_WORK_ITEM' | 'UPDATE_WORK_ITEM' | 'VERIFY_DEFECT' | 'MANAGE_TEST_CASES' | 'EXECUTE_TESTS' | 'EDIT_REQUIREMENT' | 'MANAGE_PROJECT' | 'LOG_TIME' | 'VIEW_PROJECT_TIME' | 'MANAGE_PROJECT_TIME'
type Project = { project: { localId: string }; name: string }
type ProjectPage = { items: Project[]; nextCursor: string | null }
type Member = { issuer: string; subject: string; permissions: Action[]; revision: number }
type Change = { actorIssuer?: string; actorSubject: string; targetIssuer?: string; targetSubject: string; previousPermissions: Action[]; permissions: Action[]; occurredAt: string }
type Invitation = { id: string; project: { tenantId: { value: string }; localId: string }; homeTenant: { value: string }; targetIssuer: string; targetSubject: string; permissions: Action[]; status: 'PENDING' | 'ACCEPTED' | 'REVOKED'; expiresAt: string }
type InvitationCursor = { ownerTenant: string; projectId: string; id: string }
type InvitationPage = { items: Invitation[]; nextCursor: InvitationCursor | null }
type InvitationEvent = { type: string; actorIssuer?: string; actorSubject: string; occurredAt: string }
const options: { value: Action; label: string }[] = [
  { value: 'VIEW', label: '查看项目' }, { value: 'CREATE_WORK_ITEM', label: '创建工作项' },
  { value: 'UPDATE_WORK_ITEM', label: '更新工作项' }, { value: 'EDIT_REQUIREMENT', label: '编辑需求' },
  { value: 'VERIFY_DEFECT', label: '复测缺陷' }, { value: 'MANAGE_TEST_CASES', label: '维护测试用例' }, { value: 'EXECUTE_TESTS', label: '执行测试用例' },
  { value: 'LOG_TIME', label: '登记工时' },
  { value: 'VIEW_PROJECT_TIME', label: '查看项目工时' },
  { value: 'MANAGE_PROJECT_TIME', label: '代为更正项目工时（需同时授予查看项目工时）' },
  { value: 'MANAGE_PROJECT', label: '管理项目成员' },
]
const tenant = ref(''); const projectId = ref(''); const name = ref('')
type TenantChoices = { items: { id: { value: string }; name: string }[]; incomplete: boolean }
const tenants = ref<TenantChoices | null>(null)
const duplicateTenantNames = computed(() => { const counts = new Map<string, number>(); for (const item of tenants.value?.items ?? []) counts.set(item.name, (counts.get(item.name) ?? 0) + 1); return counts })
const loadingTenants = ref(false); const loadingDirectory = ref(false); const loadingIncoming = ref(false); const acceptingInvitation = ref(false); let tenantLookupAttempted = false; let tenantGeneration = 0
onBeforeUnmount(() => { tenantGeneration++ })
const projects = ref<Project[] | null>(null); const selected = ref<Project | null>(null)
const projectCursor = ref<string | null>(null)
const issuer = ref(''); const subject = ref(''); const member = ref<Member | null>(null); const actions = ref<Action[]>([])
const changes = ref<Change[] | null>(null); const busy = ref(false); const error = ref(''); const notice = ref('')
const pendingCreate = ref(false)
const selecting = ref(false)
const selectedTenant = ref(''); const selectedCanManage = ref(true)
const incoming = ref<Invitation[] | null>(null); const sent = ref<Invitation[] | null>(null); const invitationHistory = ref<InvitationEvent[] | null>(null)
const incomingCursor = ref<InvitationCursor | null>(null)
const inviteIssuer = ref(''); const inviteSubject = ref(''); const inviteHome = ref(''); const inviteExpiry = ref(''); const inviteActions = ref<Action[]>(['VIEW'])
const pendingInvite = ref<{ id: string; issuer: string; subject: string; homeTenant: string; permissions: Action[]; expiresAt: string } | null>(null)
const inviteDirty = computed(() => !!pendingInvite.value || !!inviteIssuer.value || !!inviteSubject.value || !!inviteHome.value || !!inviteExpiry.value || inviteActions.value.length !== 1 || inviteActions.value[0] !== 'VIEW')
const memberConflict = ref(false)
const memberDirty = computed(() => memberConflict.value || (!!member.value && (actions.value.length !== member.value.permissions.length || actions.value.some(action => !member.value?.permissions.includes(action)))))
const base = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects`)
const selectedPath = computed(() => `/api/v1/tenants/${encodeURIComponent(selectedTenant.value)}/projects/${encodeURIComponent(selected.value?.project.localId ?? '')}`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !busy.value && !pendingCreate.value)
watch(tenant, () => { projects.value = null; projectCursor.value = null; selected.value = null; member.value = null; memberConflict.value = false; changes.value = null; incoming.value = null; incomingCursor.value = null; sent.value = null })
watch(() => props.accessToken, () => { tenantGeneration++; tenants.value = null; tenant.value = ''; projects.value = null; projectCursor.value = null; selected.value = null; selectedTenant.value = ''; member.value = null; memberConflict.value = false; issuer.value = ''; subject.value = ''; actions.value = []; changes.value = null; incoming.value = null; incomingCursor.value = null; sent.value = null; invitationHistory.value = null; projectId.value = ''; name.value = ''; pendingCreate.value = false; pendingInvite.value = null; inviteIssuer.value = ''; inviteSubject.value = ''; inviteHome.value = ''; inviteExpiry.value = ''; inviteActions.value = ['VIEW']; error.value = ''; notice.value = ''; tenantLookupAttempted = false; loadingTenants.value = false; selecting.value = false; loadingDirectory.value = false; loadingIncoming.value = false; acceptingInvitation.value = false; busy.value = false })
watch([issuer, subject], () => { member.value = null; memberConflict.value = false })

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function loadTenants(): Promise<void> {
  if (!props.accessToken || busy.value || pendingCreate.value || memberDirty.value || inviteDirty.value) return
  const generation = tenantGeneration; const token = props.accessToken
  tenantLookupAttempted = true; loadingTenants.value = true; busy.value = true; error.value = ''; notice.value = ''
  try {
    const choices = await workflowRequest<TenantChoices>(token, '/api/v1/my/tenants')
    if (generation !== tenantGeneration) return
    tenants.value = choices
    if (tenants.value.items.length === 1) tenant.value = tenants.value.items[0]!.id.value
    else if (!tenants.value.items.some(item => item.id.value === tenant.value)) tenant.value = ''
  } catch (cause) { if (generation === tenantGeneration) { tenants.value = null; tenant.value = ''; failed(cause) } } finally { if (generation === tenantGeneration) { loadingTenants.value = false; busy.value = false } }
}
watch(() => [props.active, props.discoverTenants, props.accessToken, busy.value], () => { if (props.active && props.discoverTenants && props.accessToken && !busy.value && !tenantLookupAttempted) void loadTenants() }, { immediate: true })
async function select(project: Project, ownerTenant = tenant.value.trim()): Promise<boolean> {
  if (memberDirty.value) { error.value = '成员权限尚未保存，请先保存或撤销更改。'; return false }
  if (inviteDirty.value) { error.value = '邀请内容尚未处理，请先创建或清空。'; return false }
  if (props.allowSelection && !props.allowSelection()) { error.value = '需求或工作项尚有未保存内容，请处理后再切换项目。'; return false }
  const token = props.accessToken; const generation = tenantGeneration; const home = tenant.value; const inheritedBusy = busy.value
  busy.value = true; selecting.value = true; error.value = ''
  try {
    const path = `/api/v1/tenants/${encodeURIComponent(ownerTenant)}/projects/${encodeURIComponent(project.project.localId)}/my-permissions`
    const permissions = await workflowRequest<Action[]>(token, path)
    if (token !== props.accessToken || generation !== tenantGeneration || tenant.value !== home) return false
    if (!permissions.includes('VIEW')) throw new WorkflowError(403)
    if (memberDirty.value || inviteDirty.value || (props.allowSelection && !props.allowSelection())) { error.value = '需求或工作项尚有未保存内容，请处理后再切换项目。'; return false }
    selected.value = project; selectedTenant.value = ownerTenant; selectedCanManage.value = permissions.includes('MANAGE_PROJECT'); member.value = null; memberConflict.value = false; actions.value = []; changes.value = null; sent.value = null; invitationHistory.value = null
    emit('select', { tenant: ownerTenant, project: project.project.localId, name: project.name, permissions: [...permissions] })
    return true
  } catch (cause) {
    if (token === props.accessToken && generation === tenantGeneration) {
      if (cause instanceof WorkflowError && cause.status === 403) {
        if (ownerTenant === tenant.value.trim() && projects.value) projects.value = projects.value.filter(value => value.project.localId !== project.project.localId)
        if (incoming.value) incoming.value = incoming.value.filter(value => value.project.tenantId.value !== ownerTenant || value.project.localId !== project.project.localId)
      }
      failed(cause)
    }
    return false
  }
  finally { if (token === props.accessToken && generation === tenantGeneration) { selecting.value = false; if (!inheritedBusy) busy.value = false } }
}
async function load(more = false): Promise<void> {
  if (!canQuery.value || (more && !projectCursor.value)) return
  const generation = tenantGeneration; const token = props.accessToken; const path = base.value
  const cursor = more ? projectCursor.value : null
  busy.value = true; loadingDirectory.value = true; error.value = ''; notice.value = ''
  try {
    const query = new URLSearchParams({ limit: '100' }); if (cursor) query.set('after', cursor)
    const result = await workflowRequest<ProjectPage>(token, `${path}/page?${query}`)
    if (generation !== tenantGeneration || path !== base.value) return
    const existing = more ? projects.value ?? [] : []
    const ids = new Set(existing.map(value => value.project.localId))
    projects.value = [...existing, ...result.items.filter(value => !ids.has(value.project.localId))]
    projectCursor.value = result.nextCursor === cursor ? null : result.nextCursor
    if (result.nextCursor && result.nextCursor === cursor) error.value = '项目列表分页异常，请刷新重试。'
  } catch (cause) {
    if (generation === tenantGeneration && path === base.value) { if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { projects.value = null; projectCursor.value = null }; failed(cause) }
  } finally { if (generation === tenantGeneration) { loadingDirectory.value = false; busy.value = false } }
}
async function create(): Promise<void> {
  if (!props.accessToken || !tenant.value.trim() || !projectId.value.trim() || !name.value.trim() || busy.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = base.value; const owner = tenant.value.trim()
  busy.value = true; pendingCreate.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Project>(token, path, 'POST', { projectId: projectId.value.trim(), name: name.value })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    pendingCreate.value = false; projectId.value = ''; name.value = ''
    const entered = await select(result, owner)
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    notice.value = entered ? '项目已创建' : '项目已创建，但未能进入，请检查权限或未保存内容。'
    try { const page = await workflowRequest<ProjectPage>(token, `${path}/page?limit=100`); if (generation === tenantGeneration && token === props.accessToken && path === base.value) { projects.value = page.items; projectCursor.value = page.nextCursor } } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === base.value) failed(cause) }
  } catch (cause) {
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) pendingCreate.value = false
    failed(cause)
  } finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function queryMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !issuer.value.trim() || !subject.value.trim()) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Member>(token, `${path}/members/permissions/query`, 'POST', { issuer: issuer.value, subject: subject.value })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    member.value = result; actions.value = [...result.permissions]; memberConflict.value = false
  } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) failed(cause) }
  finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function saveMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !member.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Member>(token, `${path}/members/permissions`, 'PUT', {
      issuer: member.value.issuer, subject: member.value.subject, permissions: actions.value, expectedRevision: member.value.revision,
    })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    member.value = result; actions.value = [...result.permissions]; notice.value = '成员权限已保存'; changes.value = null
  } catch (cause) {
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    if (cause instanceof WorkflowError && cause.status === 409) { member.value = null; memberConflict.value = true; error.value = '成员权限已发生变化，请重新查询并核对后保存。' }
    else failed(cause)
  } finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function loadHistory(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try { const result = await workflowRequest<Change[]>(token, `${path}/permission-history`); if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) changes.value = result }
  catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) failed(cause) }
  finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
const actionText = (values: Action[]): string => values.length ? values.map(value => options.find(option => option.value === value)?.label ?? value).join('、') : '无权限'
const identityText = (subject: string, issuer?: string): string => `${subject}（${issuer || '身份来源未记录'}）`
function discardMemberEdits(): void { actions.value = member.value ? [...member.value.permissions] : []; memberConflict.value = false; error.value = '' }
function clearInvite(): void { if (pendingInvite.value) return; inviteIssuer.value = ''; inviteSubject.value = ''; inviteHome.value = ''; inviteExpiry.value = ''; inviteActions.value = ['VIEW']; error.value = '' }
async function loadIncoming(more = false): Promise<void> {
  if (!canQuery.value || (more && !incomingCursor.value)) return
  const generation = tenantGeneration; const token = props.accessToken; const home = tenant.value.trim()
  const cursor = more ? incomingCursor.value : null
  busy.value = true; loadingIncoming.value = true; error.value = ''; notice.value = ''
  try {
    const query = new URLSearchParams({ limit: '100' })
    if (cursor) { query.set('afterTenant', cursor.ownerTenant); query.set('afterProject', cursor.projectId); query.set('afterId', cursor.id) }
    const result = await workflowRequest<InvitationPage>(token, `/api/v1/tenants/${encodeURIComponent(home)}/invitations/page?${query}`)
    if (generation !== tenantGeneration || tenant.value.trim() !== home) return
    const existing = more ? incoming.value ?? [] : []
    const keys = new Set(existing.map(value => JSON.stringify([value.project.tenantId.value, value.project.localId, value.id])))
    incoming.value = [...existing, ...result.items.filter(value => !keys.has(JSON.stringify([value.project.tenantId.value, value.project.localId, value.id])))]
    incomingCursor.value = JSON.stringify(result.nextCursor) === JSON.stringify(cursor) ? null : result.nextCursor
    if (result.nextCursor && JSON.stringify(result.nextCursor) === JSON.stringify(cursor)) error.value = '邀请列表分页异常，请刷新重试。'
  } catch (cause) {
    if (generation === tenantGeneration && tenant.value.trim() === home) { if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { incoming.value = null; incomingCursor.value = null }; failed(cause) }
  } finally { if (generation === tenantGeneration) { loadingIncoming.value = false; busy.value = false } }
}
async function acceptInvite(invitation: Invitation): Promise<void> {
  if (!canQuery.value) return
  const token = props.accessToken; const generation = tenantGeneration; const home = tenant.value.trim()
  busy.value = true; acceptingInvitation.value = true; error.value = ''; notice.value = ''
  try {
    const path = `/api/v1/tenants/${encodeURIComponent(home)}/invitations/${encodeURIComponent(invitation.project.tenantId.value)}/${encodeURIComponent(invitation.project.localId)}/${encodeURIComponent(invitation.id)}/accept`
    const accepted = await workflowRequest<Invitation>(token, path, 'POST')
    if (generation !== tenantGeneration || token !== props.accessToken || home !== tenant.value.trim()) return
    incoming.value = incoming.value?.map(item => item.id === accepted.id && item.project.tenantId.value === accepted.project.tenantId.value && item.project.localId === accepted.project.localId ? accepted : item) ?? null
    notice.value = '邀请已接受，可以进入项目。'
  } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && home === tenant.value.trim()) failed(cause) }
  finally { if (generation === tenantGeneration) { acceptingInvitation.value = false; busy.value = false } }
}
async function loadSent(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value=true; error.value=''; notice.value=''
  try { const result=await workflowRequest<Invitation[]>(token,`${path}/invitations`); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value) sent.value=result }
  catch(cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value) failed(cause) }
  finally { if(generation===tenantGeneration && token===props.accessToken) busy.value=false }
}
async function createInvite(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  if (!pendingInvite.value) {
    const expiry = new Date(inviteExpiry.value)
    if (!inviteIssuer.value.trim() || !inviteSubject.value.trim() || !inviteHome.value.trim() || !Number.isFinite(expiry.getTime()) || expiry.getTime() <= Date.now() || !inviteActions.value.includes('VIEW')) { error.value = '请填写受邀人、所属租户和未来的有效期，并保留查看项目权限。'; return }
    pendingInvite.value = { id: crypto.randomUUID(), issuer: inviteIssuer.value.trim(), subject: inviteSubject.value.trim(), homeTenant: inviteHome.value.trim(), permissions: [...inviteActions.value], expiresAt: expiry.toISOString() }
  }
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    await workflowRequest<Invitation>(token, `${path}/invitations`, 'POST', pendingInvite.value)
    if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return
    pendingInvite.value = null; clearInvite(); notice.value = '邀请已创建，请将项目入口告知受邀人。'
    const result=await workflowRequest<Invitation[]>(token, `${path}/invitations`)
    if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)sent.value=result
  } catch (cause) { if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return; if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) pendingInvite.value = null; failed(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
async function revokeInvite(invitation: Invitation): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try { await workflowRequest(token, `${path}/invitations/${encodeURIComponent(invitation.id)}/revoke`, 'POST'); if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return; const result=await workflowRequest<Invitation[]>(token, `${path}/invitations`); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value){sent.value=result;notice.value='邀请已撤销。'} } catch (cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)failed(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
async function loadInviteHistory(invitation: Invitation): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value = true; error.value = ''
  try { const result=await workflowRequest<InvitationEvent[]>(token, `${path}/invitations/${encodeURIComponent(invitation.id)}/history`); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)invitationHistory.value=result } catch (cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)failed(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
const isValidInvite = (item: Invitation): boolean => new Date(item.expiresAt).getTime() > Date.now()
</script>

<template>
  <section id="project-workspace" class="content-panel ai-workspace" aria-labelledby="projects-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="projects-title">项目</h3><p>选择有权访问的项目，或由租户管理员创建项目。</p></div></div>
    <div class="workspace-form">
      <template v-if="discoverTenants"><div class="project-organization"><label>所属组织<select v-model="tenant" aria-label="选择所属组织" :disabled="busy || pendingCreate || memberDirty || inviteDirty || !tenants"><option value="">请选择组织</option><option v-for="item in tenants?.items" :key="item.id.value" :value="item.id.value">{{ item.name }}{{ (duplicateTenantNames.get(item.name) ?? 0) > 1 ? `（${item.id.value}）` : '' }}</option></select></label><button class="button button-secondary" type="button" :disabled="busy || !accessToken || memberDirty || inviteDirty" @click="loadTenants">{{ tenants ? '刷新所属组织' : '加载所属组织' }}</button></div><p v-if="loadingTenants" role="status">正在加载所属组织…</p><p v-if="tenants && !tenants.items.length">当前账号没有可用的所属组织。</p><p v-if="tenants?.incomplete">所属组织超过 100 个，请联系管理员协助查找。</p></template>
      <label v-else>租户标识<input v-model="tenant" aria-label="项目目录租户标识" :disabled="busy || pendingCreate || memberDirty || inviteDirty" /></label>
      <div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery" @click="load()">查看我的项目</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadIncoming()">查看收到的邀请</button></div>
      <div v-if="incoming" class="workspace-history"><p>收到的项目邀请</p><p v-if="!incoming.length">暂无邀请。</p><ul v-else>
        <li v-for="item in incoming" :key="JSON.stringify([item.project.tenantId.value, item.project.localId, item.id])"><span><strong>{{ item.project.localId }}</strong> · 所属租户 {{ item.project.tenantId.value }} · {{ isValidInvite(item) ? (item.status === 'ACCEPTED' ? '已接受' : '待接受') : '已过期' }} · {{ actionText(item.permissions) }} · 有效期至 {{ new Date(item.expiresAt).toLocaleString() }}</span>
          <button v-if="item.status === 'PENDING' && isValidInvite(item)" class="button button-secondary" type="button" :disabled="busy" @click="acceptInvite(item)">接受邀请</button>
          <button v-if="item.status === 'ACCEPTED' && isValidInvite(item)" class="button button-secondary" type="button" :disabled="busy" @click="select({ project: { localId: item.project.localId }, name: item.project.localId }, item.project.tenantId.value)">进入受邀项目</button>
        </li></ul><button v-if="incomingCursor" class="button button-secondary" type="button" :disabled="busy" @click="loadIncoming(true)">加载更多邀请</button></div>
      <div v-if="projects" class="workspace-history"><p>我的项目</p><p v-if="!projects.length">没有可查看的项目。</p>
        <ul v-else><li v-for="project in projects" :key="project.project.localId"><span><strong>{{ project.name }}</strong> · {{ project.project.localId }}</span><button class="button button-secondary" type="button" :disabled="busy" :aria-label="`选择 ${project.name}`" @click="select(project)">选择</button></li></ul>
        <button v-if="projectCursor" class="button button-secondary" type="button" :disabled="busy" @click="load(true)">加载更多项目</button>
      </div>
      <details><summary>创建项目</summary><div class="workspace-form project-create">
        <label>项目标识<input v-model="projectId" aria-label="新项目标识" :disabled="busy || pendingCreate" placeholder="小写字母、数字、横线或下划线" /></label>
        <label>项目名称<input v-model="name" aria-label="新项目名称" :disabled="busy || pendingCreate" maxlength="160" /></label>
        <button class="button button-primary" type="button" :disabled="busy || !accessToken || !tenant.trim() || !projectId.trim() || !name.trim()" @click="create">{{ pendingCreate ? '重试创建项目' : '创建项目' }}</button>
        <p v-if="pendingCreate" class="workspace-meta">结果尚未确认，请重试以核对，避免重复创建。</p>
      </div></details>
      <div v-if="selected && selectedCanManage" class="project-members">
        <h4>成员权限 · {{ selected.name }}</h4>
        <p>项目管理员可管理项目所属租户中的有效成员；跨中心协作请使用邀请。</p>
        <div class="workspace-row"><label>身份签发方<input v-model="issuer" aria-label="成员身份签发方" :disabled="busy || memberDirty" /></label><label>账号标识<input v-model="subject" aria-label="成员账号标识" :disabled="busy || memberDirty" /></label></div>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !issuer.trim() || !subject.trim() || (memberDirty && !memberConflict)" @click="queryMember">查询成员权限</button>
        <fieldset class="project-permissions" :disabled="!member || busy"><legend>权限</legend><label v-for="option in options" :key="option.value"><input v-model="actions" type="checkbox" :value="option.value" /> {{ option.label }}</label></fieldset>
        <p class="workspace-meta">选择任何权限时需包含“查看项目”；全部取消表示移除该成员的项目权限。</p>
        <div class="review-actions"><button class="button button-primary" type="button" :disabled="!member || !canQuery" @click="saveMember">保存成员权限</button><button v-if="memberDirty" class="button button-secondary" type="button" :disabled="busy" @click="discardMemberEdits">撤销未保存的更改</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadHistory">查看授权记录</button></div>
        <div v-if="changes" class="workspace-history"><p>最近 100 条授权记录</p><p v-if="!changes.length">暂无授权变更记录。</p><ul v-else><li v-for="(change,index) in changes" :key="index"><span>{{ new Date(change.occurredAt).toLocaleString() }} · {{ identityText(change.actorSubject, change.actorIssuer) }} → {{ identityText(change.targetSubject, change.targetIssuer) }}：{{ actionText(change.previousPermissions) }} → {{ actionText(change.permissions) }}</span></li></ul></div>
        <details><summary>跨中心邀请</summary><div class="workspace-form">
          <p>受邀人须属于有效的其他租户。邀请只授权当前项目，系统不会自动发送通知。</p>
          <div class="workspace-row"><label>身份签发方<input v-model="inviteIssuer" aria-label="受邀人身份签发方" :disabled="busy || !!pendingInvite" /></label><label>账号标识<input v-model="inviteSubject" aria-label="受邀人账号标识" :disabled="busy || !!pendingInvite" /></label></div>
          <div class="workspace-row"><label>所属租户<input v-model="inviteHome" aria-label="受邀人所属租户" :disabled="busy || !!pendingInvite" /></label><label>有效期至<input v-model="inviteExpiry" aria-label="邀请有效期至" type="datetime-local" :disabled="busy || !!pendingInvite" /></label></div>
          <fieldset class="project-permissions" :disabled="busy || !!pendingInvite"><legend>授予的项目权限</legend><label v-for="option in options" :key="option.value"><input v-model="inviteActions" type="checkbox" :aria-label="`邀请权限：${option.label}`" :value="option.value" :disabled="option.value === 'VIEW'" /> {{ option.label }}</label></fieldset>
          <div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery" @click="createInvite">{{ pendingInvite ? '重试创建邀请' : '创建邀请' }}</button><button v-if="inviteDirty && !pendingInvite" class="button button-secondary" type="button" :disabled="busy" @click="clearInvite">清空邀请内容</button><button class="button button-secondary" type="button" :disabled="!canQuery || !!pendingInvite" @click="loadSent">查看已发邀请</button></div>
          <p v-if="pendingInvite" class="workspace-meta">创建结果尚未确认，请重试核对；确认前无法切换项目。</p>
          <div v-if="sent" class="workspace-history"><p>已发邀请（最多 100 条）</p><p v-if="!sent.length">暂无邀请。</p><ul v-else><li v-for="item in sent" :key="item.id"><span>{{ identityText(item.targetSubject, item.targetIssuer) }} · {{ item.homeTenant.value }} · {{ item.status }} · {{ actionText(item.permissions) }} · {{ new Date(item.expiresAt).toLocaleString() }}</span><button v-if="item.status !== 'REVOKED'" class="button button-secondary" type="button" :disabled="busy" @click="revokeInvite(item)">撤销邀请</button><button class="button button-secondary" type="button" :disabled="busy" @click="loadInviteHistory(item)">查看邀请记录</button></li></ul></div>
          <div v-if="invitationHistory" class="workspace-history"><p>邀请操作记录</p><ul><li v-for="(event,index) in invitationHistory" :key="index"><span>{{ new Date(event.occurredAt).toLocaleString() }} · {{ identityText(event.actorSubject, event.actorIssuer) }} · {{ event.type }}</span></li></ul></div>
        </div></details>
      </div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
  </section>
</template>
