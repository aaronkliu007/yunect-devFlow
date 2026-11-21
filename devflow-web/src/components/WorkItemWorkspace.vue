<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { PersonalTimeEdit, ProjectSelection } from '../types'
import TimeEntryPanel from './TimeEntryPanel.vue'
import WorkItemEstimate from './WorkItemEstimate.vue'
import WorkItemAcknowledgement from './WorkItemAcknowledgement.vue'
import DefectVerification from './DefectVerification.vue'
import DefectHandoff from './DefectHandoff.vue'
import DefectTestReferences from './DefectTestReferences.vue'
import RequirementTargetVersion from './RequirementTargetVersion.vue'
import RequirementIteration from './RequirementIteration.vue'
import WorkItemHierarchy from './WorkItemHierarchy.vue'
import CodeReferences from './CodeReferences.vue'
import RequirementTree from './RequirementTree.vue'
import { formatRecoveryDraft } from '../formatRecoveryDraft'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null; requirementLinksEnabled?: boolean; timeEnabled?: boolean; estimateEnabled?: boolean; acknowledgementEnabled?:boolean; acknowledgementHistoryEnabled?:boolean; defectVerificationEnabled?: boolean; testReferencesEnabled?:boolean; targetVersionEnabled?: boolean; iterationEnabled?: boolean; hierarchyEnabled?: boolean; codeReferenceEnabled?: boolean; compact?: boolean; active?: boolean }>()
const createOpen = ref(false)
const treeView=ref<InstanceType<typeof RequirementTree>|null>(null);const viewMode=ref<'list'|'tree'>('list');const treeNeedsRefresh=ref(false);let treeEphemeralId:string|null=null
const expandedActionsId = ref<string | null>(null)
let detailOpener: HTMLElement | null = null
function focusDetailClose(): void { document.querySelector<HTMLButtonElement>('.detail-panel .detail-close')?.focus() }
function closeActionsOnEscape(event:KeyboardEvent):void{const container=(event.currentTarget as HTMLElement).parentElement;expandedActionsId.value=null;void nextTick(()=>container?.querySelector<HTMLButtonElement>('button[aria-expanded]')?.focus())}
const emit = defineEmits<{ 'session-expired': []; 'login-requested': []; 'open-test-execution':[entry:{caseId:string;executionId:string}] }>()
type Status = 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'
type ItemType = 'TASK' | 'DEFECT'
type Item = { id: { value: string }; title: string; status: Status; version: number; type?: ItemType; assigneeIssuer?: string | null; assigneeSubject?: string | null }
type ItemPage = { items: Item[]; nextCursor: string | null }
type Event = { version: number; from: Status; to: Status; actorSubject: string; occurredAt: string; reason?: string | null }
type AssignmentEvent = { version: number; oldSubject: string | null; newSubject: string | null; actorSubject: string; occurredAt: string }
type RequirementChoice = { id: string; version: number; title: string }
type RequirementLink = { requirementId: string; requirementVersion: number; title?: string }
type LinkEvent = { version: number; oldRequirementId: string | null; oldRequirementVersion: number | null; newRequirementId: string | null; newRequirementVersion: number | null; actorSubject: string; occurredAt: string }
type Details = { description: string; reproduction: string; expected: string; actual: string }
type DetailView = { version: number; details: Details }
type DetailEvent = { version: number; previous: Details; current: Details; actorSubject: string; occurredAt: string }
type Priority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'
type PlanForm = { title: string; priority: Priority; startDate: string; dueDate: string }
type PlanView = { version: number; plan: { title: string; priority: Priority; startDate: string | null; dueDate: string | null } }
type PlanEvent = { version: number; previous: PlanView['plan']; current: PlanView['plan']; actorSubject: string; occurredAt: string }
type Comment = { id: string; body: string; actorSubject: string; createdAt: string }
type CommentPage = { items: Comment[]; nextCursor: string | null }
const tenant = ref('')
const project = ref('')
const title = ref('')
const itemType = ref<ItemType>('TASK'); const typeFilter = ref<'ALL' | ItemType>('ALL')
const appliedFilter = ref<'ALL' | ItemType>('ALL')
type ItemFilters = { type: 'ALL' | ItemType; status: 'ALL' | Status; issuer: string; subject: string; keyword: string; iteration: string }
type ProjectMember = { issuer: string; subject: string }
const iterationFilter=ref(''); const iterationFallback=ref<{id:string;name:string}|null>(null); const iterationChoices=ref<{id:string;name:string}[]|null>(null); const iterationChoiceCursor=ref<string|null>(null); const iterationLoading=ref(false)
const statusFilter = ref<'ALL' | Status>('ALL'); const issuerFilter = ref(''); const subjectFilter = ref(''); const keywordFilter = ref('')
const appliedCriteria = ref<ItemFilters>({ type: 'ALL', status: 'ALL', issuer: '', subject: '', keyword: '', iteration: '' })
const memberQuery = ref(''); const memberChoices = ref<ProjectMember[] | null>(null); const membersIncomplete = ref(false)
const assignmentMemberQuery = ref(''); const assignmentMemberChoices = ref<ProjectMember[] | null>(null); const assignmentMembersIncomplete = ref(false)
const blockingId = ref<string | null>(null); const blockReason = ref('')
const filtersPending = computed(() => statusFilter.value !== appliedCriteria.value.status || issuerFilter.value.trim() !== appliedCriteria.value.issuer || subjectFilter.value.trim() !== appliedCriteria.value.subject || keywordFilter.value.trim() !== appliedCriteria.value.keyword || iterationFilter.value !== appliedCriteria.value.iteration || typeFilter.value !== appliedCriteria.value.type)
const requestId = ref<string | null>(null)
const items = ref<Item[] | null>(null)
const itemCursor = ref<string | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const historyId = ref<string | null>(null)
const events = ref<Event[]>([])
const assigningId = ref<string | null>(null); const assigneeIssuer = ref(''); const assigneeSubject = ref('')
const assignmentHistoryId = ref<string | null>(null); const assignmentEvents = ref<AssignmentEvent[]>([])
const linkingId = ref<string | null>(null); const requirementChoices = ref<RequirementChoice[]>([]); const chosenRequirement = ref('')
const requirementChoiceCursor = ref<string | null>(null)
const requirementKeyword = ref(''); const appliedRequirementKeyword = ref('')
const links = ref<Record<string, RequirementLink | null>>({}); const linkHistoryId = ref<string | null>(null); const linkEvents = ref<LinkEvent[]>([])
const detailsId = ref<string | null>(null); const detailVersion = ref(0); const originalDetails = ref<Details | null>(null); const editDetails = ref<Details | null>(null)
const detailHistoryId = ref<string | null>(null); const detailEvents = ref<DetailEvent[]>([])
const detailConflict = ref(false); const latestDetails = ref<DetailView | null>(null)
const detailsDirty = computed(() => !!editDetails.value && !!originalDetails.value && JSON.stringify(editDetails.value) !== JSON.stringify(originalDetails.value))
const planId = ref<string | null>(null); const planVersion = ref(0); const originalPlan = ref<PlanForm | null>(null); const editPlan = ref<PlanForm | null>(null)
const planHistoryId = ref<string | null>(null); const planEvents = ref<PlanEvent[]>([]); const planCache = ref<Record<string, PlanView['plan']>>({})
const planDirty = computed(() => !!editPlan.value && !!originalPlan.value && JSON.stringify(editPlan.value) !== JSON.stringify(originalPlan.value))
const planConflict = ref(false); const latestPlan = ref<PlanView | null>(null); const recoveredDraft = ref(''); const reauthenticationRequired = ref(false)
const commentsId = ref<string | null>(null); const comments = ref<Comment[]>([]); const commentBody = ref(''); const commentRequestId = ref<string | null>(null)
const commentCursor = ref<string | null>(null)
const commentDirty = computed(() => !!commentBody.value.trim() || !!commentRequestId.value)
const priorityText = (value: Priority): string => ({ LOW: '低', NORMAL: '普通', HIGH: '高', URGENT: '紧急' }[value])
const statusLabel = (status: Status): string => ({ TODO: '待处理', IN_PROGRESS: '进行中', BLOCKED: '已阻塞', READY_FOR_TEST: '待复测', DONE: '已完成' }[status] ?? '未知')
const actionLabel = (item: Item): string => item.status === 'IN_PROGRESS' && item.type === 'DEFECT' && props.defectVerificationEnabled ? '提交复测' : ({ TODO: '开始处理', IN_PROGRESS: '完成', BLOCKED: '恢复处理', READY_FOR_TEST: '待复测', DONE: '重新打开' }[item.status] ?? '状态不可用')
const nextStatus = (item: Item): Status => item.status === 'IN_PROGRESS' ? (item.type === 'DEFECT' && props.defectVerificationEnabled ? 'READY_FOR_TEST' : 'DONE') : 'IN_PROGRESS'
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/work-items`)
const hierarchyDirty = ref(false); const hierarchyDraft = ref<string | null>(null)
const codeDirty = ref(false); const codeDraft = ref<string | null>(null)
const targetVersionDirty = ref(false)
const targetVersionDraft = ref<string | null>(null)
const iterationDirty = ref(false)
const iterationDraft = ref<string | null>(null)
const iterationChanged = ref(false)
const canQuery = computed(() => !hierarchyDirty.value && !codeDirty.value && !targetVersionDirty.value && !iterationDirty.value && !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value && !reauthenticationRequired.value)
const canCreate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('CREATE_WORK_ITEM'))
const canUpdate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('UPDATE_WORK_ITEM'))
const timeItem = ref<Item | null>(null); const projectTimeOpen = ref(false); const initialProjectTimeRange=ref<{from:string;to:string}|null>(null); const projectTimeEpoch=ref(0); const timeDirty = ref(false); const timeDraft = ref<string | null>(null)
const initialTimeEdit = ref<PersonalTimeEdit | null>(null)
const estimateDirty = ref(false); const estimateDraft = ref<string | null>(null)
const verificationDirty = ref(false); const verificationDraft = ref<string | null>(null)
const handoffId = ref<string | null>(null); const handoffDirty = ref(false); const handoffDraft = ref<string | null>(null)
const filteredItems = computed(() => items.value?.filter(item => (viewMode.value==='tree' && item.id.value===detailsId.value) || appliedCriteria.value.type === 'ALL' || (item.type ?? 'TASK') === appliedCriteria.value.type) ?? [])
const externalTasksChanged = ref(false)
watch(items,()=>{if(viewMode.value==='list' || detailsId.value)treeNeedsRefresh.value=true})
function showView(mode:'list'|'tree'):void {if(!canSwitchProject() || detailsId.value)return;viewMode.value=mode;if(mode==='tree' && treeNeedsRefresh.value){treeNeedsRefresh.value=false;void nextTick(()=>treeView.value?.refresh())}}
function treeDenied(status:number):void{failed(new WorkflowError(status))}
let lastOpenDenied = false
let externalTaskGeneration = 0
function notifyExternalTasks(scope: { tenant: string; project: string }): void {
  if (scope.tenant === tenant.value.trim() && scope.project === project.value.trim()) {
    externalTaskGeneration++
    externalTasksChanged.value = true; treeNeedsRefresh.value = true
  }
}
function estimateChanged(result: { id: { value: string }; version: number }): void {
  items.value = items.value?.map(item => item.id.value === result.id.value ? { ...item, ...result } : item) ?? null
  if (detailsId.value === result.id.value && !detailsDirty.value) detailVersion.value = result.version
  if (planId.value === result.id.value && !planDirty.value) planVersion.value = result.version
}
function verificationChanged(result: { id: { value: string }; status: string; version: number }): void {
  items.value = items.value?.map(item => item.id.value === result.id.value ? { ...item, ...result, status: result.status as Status } : item) ?? null
  if (detailsId.value === result.id.value && !detailsDirty.value) detailVersion.value = result.version
  if (planId.value === result.id.value && !planDirty.value) planVersion.value = result.version
}
function handoffChanged(result: { id: { value: string }; status: string; version: number }): void {
  verificationChanged(result); handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null; notice.value = '已提交复测并分派负责人。'
}
function cancelHandoff(): void { handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null }
function canSwitchProject(): boolean { return !hierarchyDirty.value && !codeDirty.value && !targetVersionDirty.value && !iterationDirty.value && !busy.value && !requestId.value && !title.value.trim() && !assigningId.value && !linkingId.value && !blockingId.value && !detailsDirty.value && !planDirty.value && !commentDirty.value && !timeDirty.value && !estimateDirty.value && !verificationDirty.value && !handoffDirty.value }
async function openAssigned(id: string, timeEdit?: PersonalTimeEdit): Promise<boolean> {
  lastOpenDenied = false
  if (!canSwitchProject()) { error.value = '当前内容尚未保存，请先处理后再打开工作项。'; return false }
  if (!canQuery.value || !id) return false
  const token = props.accessToken; const requestPath = path.value
  busy.value = true; error.value = ''
  try {
    const item = await workflowRequest<Item>(token, `${requestPath}/${encodeURIComponent(id)}`)
    if (props.accessToken !== token || path.value !== requestPath) return false
    if (viewMode.value==='tree') {
      if (treeEphemeralId) items.value = items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null
      treeEphemeralId = items.value?.some(entry=>entry.id.value===id) ? null : id
      items.value = [...(items.value ?? []).filter(entry=>entry.id.value!==id),item]
      detailsId.value = null
    } else {
      typeFilter.value = 'ALL'; statusFilter.value = 'ALL'; issuerFilter.value = ''; subjectFilter.value = ''; keywordFilter.value = ''; iterationFilter.value = ''
      appliedFilter.value = 'ALL'; appliedCriteria.value = { type: 'ALL', status: 'ALL', issuer: '', subject: '', keyword: '', iteration: '' }
      items.value = [item]; itemCursor.value = null; detailsId.value = null
    }
    busy.value = false; await openDetails(item)
    if (detailsId.value === id) {
      if (timeEdit && props.timeEnabled && timeEdit.entry.workItemId.value === id && props.selection?.permissions?.includes('LOG_TIME')) { initialTimeEdit.value = timeEdit; timeItem.value = item }
      notice.value = `正在查看这条工作项；选择“${props.compact ? '刷新列表' : '查看工作项'}”可返回项目列表。`; return true
    }
    if(treeEphemeralId){items.value=items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null;treeEphemeralId=null}
    return false
  } catch (cause) { if (props.accessToken === token && path.value === requestPath) failed(cause); return false } finally { busy.value = false }
}
function openProjectTime(range:{from:string;to:string}):boolean {
  if(!canSwitchProject() || !props.timeEnabled || !props.selection?.permissions?.includes('VIEW_PROJECT_TIME'))return false
  closeDetails(false);timeItem.value=null;initialProjectTimeRange.value=range;projectTimeEpoch.value++;projectTimeOpen.value=true;return true
}
function showSummary(type: ItemType, status: 'ALL' | Status, iteration?:{id:string;name:string}): boolean {
  if (!canSwitchProject() || !canQuery.value || (iteration && !props.iterationEnabled)) return false
  closeDetails(false); viewMode.value='list'; typeFilter.value=type; statusFilter.value=status; issuerFilter.value=''; subjectFilter.value=''; keywordFilter.value=''; iterationFallback.value=iteration ?? null; iterationFilter.value=iteration?.id ?? '';  memberQuery.value=''; memberChoices.value=null; membersIncomplete.value=false; items.value=null; itemCursor.value=null
  void refresh(); return true
}
defineExpose({ canSwitchProject, notifyExternalTasks, openAssigned, showSummary, openProjectTime, wasOpenDenied: () => lastOpenDenied })
watch([tenant, project], () => { externalTaskGeneration++; externalTasksChanged.value = false; timeItem.value = null; projectTimeOpen.value = false })
watch([tenant, project], () => { items.value = null; itemCursor.value = null; requirementChoices.value = []; requirementChoiceCursor.value = null; memberChoices.value = null; membersIncomplete.value = false; memberQuery.value = ''; commentsId.value = null; comments.value = []; commentCursor.value = null; historyId.value = null; assignmentHistoryId.value = null; links.value = {}; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; planId.value = null; editPlan.value = null; originalPlan.value = null; planCache.value = {}; planHistoryId.value = null })
watch(() => props.selection, value => {
  if (!value) return
  if (requestId.value || title.value.trim() || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) { notice.value = '当前工作项尚未保存，项目未切换。'; return }
  timeItem.value = null
  tenant.value = value.tenant; project.value = value.project; notice.value = ''
}, { immediate: true })

function snapshotDraft(): Record<string, unknown> {
    const draft: Record<string, unknown> = {}
    if (planDirty.value && editPlan.value) draft.plan = { ...editPlan.value }
    if (detailsDirty.value && editDetails.value) draft.details = { ...editDetails.value }
    if (title.value.trim()) draft.newWorkItem = { title: title.value, type: itemType.value, requestId: requestId.value }
    if (assigningId.value) draft.assignment = { itemId: assigningId.value, issuer: assigneeIssuer.value, subject: assigneeSubject.value }
    if (linkingId.value) draft.requirementLink = { itemId: linkingId.value, selection: chosenRequirement.value }
    if (commentDirty.value) draft.comment = { itemId: commentsId.value, body: commentBody.value, requestId: commentRequestId.value }
    if (blockingId.value && blockReason.value.trim()) draft.block = { itemId: blockingId.value, reason: blockReason.value }
    if (timeDraft.value) draft.timeEntry = JSON.parse(timeDraft.value)
    if (estimateDraft.value) draft.estimate = JSON.parse(estimateDraft.value)
    if (verificationDraft.value) draft.verification = JSON.parse(verificationDraft.value)
    if (handoffDraft.value) draft.handoff = JSON.parse(handoffDraft.value)
    if (targetVersionDraft.value) draft.targetVersion = JSON.parse(targetVersionDraft.value)
    if (iterationDraft.value) draft.iteration = JSON.parse(iterationDraft.value)
    if (hierarchyDraft.value) draft.workItemHierarchy = JSON.parse(hierarchyDraft.value)
    if (codeDraft.value) draft.codeReference = JSON.parse(codeDraft.value)
    return Object.keys(draft).length ? { tenant: tenant.value, project: project.value, detailsItemId: detailsDirty.value ? detailsId.value : null, planItemId: planDirty.value ? planId.value : null, ...draft } : draft
}
function codeDenied(status: number, copy: string): void {
  if (copy) codeDraft.value = copy
  failed(new WorkflowError(status))
  codeDraft.value = null
}
function hierarchyDenied(status: number, copy: string): void {
  if (copy) hierarchyDraft.value = copy
  failed(new WorkflowError(status))
  hierarchyDraft.value = null
}
function iterationDenied(status: number, copy: string): void {
  if (copy) iterationDraft.value = copy
  failed(new WorkflowError(status))
  iterationDraft.value = null
}
function targetVersionDenied(status: number, copy: string): void {
  if (copy) targetVersionDraft.value = copy
  failed(new WorkflowError(status))
  targetVersionDraft.value = null
}
function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 403) lastOpenDenied = true
  if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) {
    queryScopeGeneration++
    const draft = snapshotDraft()
    if (Object.keys(draft).length) recoveredDraft.value = JSON.stringify(draft, null, 2)
    requirementChoices.value = []; requirementChoiceCursor.value = null
    iterationChoices.value = null; iterationChoiceCursor.value = null; iterationFilter.value = ''; iterationLoading.value = false; iterationChanged.value = false
    if (cause.status === 401 && !recoveredDraft.value) { emit('session-expired'); return }
    if (cause.status === 401) reauthenticationRequired.value = true
  }
  if (cause instanceof WorkflowError && cause.status === 403) { items.value = null; blockingId.value = null; blockReason.value = ''; memberChoices.value = null; historyId.value = null; events.value = []; assigningId.value = null; assignmentHistoryId.value = null; assignmentEvents.value = []; linkingId.value = null; links.value = {}; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; planId.value = null; planCache.value = {}; editPlan.value = null; originalPlan.value = null; verificationDirty.value = false; verificationDraft.value = null; handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
let queryScopeGeneration=0
watch(()=>[props.accessToken,path.value],()=>{queryScopeGeneration++;iterationChoices.value=null;iterationChoiceCursor.value=null;iterationFilter.value='';iterationLoading.value=false}, {flush:'sync'})
async function refresh(): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  const startedGeneration = externalTaskGeneration; const token=props.accessToken; const requestPath=path.value; const scope=queryScopeGeneration
  try { if (!await loadFirstItems(token,requestPath,scope)) return; if (externalTaskGeneration === startedGeneration) externalTasksChanged.value = false; links.value = {}; linkHistoryId.value = null; planCache.value = {}; planId.value = null; editPlan.value = null; originalPlan.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; commentsId.value = null }
  catch (cause) { if (scope===queryScopeGeneration && props.accessToken===token && path.value===requestPath) { typeFilter.value = appliedFilter.value; failed(cause) } }
  finally { busy.value = false }
}
function clearFilters(): void {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) return
  typeFilter.value = 'ALL'; statusFilter.value = 'ALL'; issuerFilter.value = ''; subjectFilter.value = ''; keywordFilter.value = ''; iterationFilter.value = ''
  memberQuery.value = ''; memberChoices.value = null; membersIncomplete.value = false
  void refresh()
}
async function loadIterationChoices(more=false):Promise<void>{
 if(!props.iterationEnabled || !canQuery.value || !canSwitchProject() || iterationLoading.value || (more&&!iterationChoiceCursor.value) || (!more&&iterationChoices.value!==null))return
 const token=props.accessToken,requestPath=path.value,scope=queryScopeGeneration;iterationLoading.value=true;error.value=''
 try{const base=requestPath.slice(0,-'/work-items'.length);const page=await workflowRequest<{items:{id:string;name:string}[];nextCursor:string|null}>(token,`${base}/iterations${more?`?after=${encodeURIComponent(iterationChoiceCursor.value!)}`:''}`);if(scope!==queryScopeGeneration||token!==props.accessToken||requestPath!==path.value)return;iterationChoices.value=more?[...(iterationChoices.value??[]),...page.items]:page.items;iterationChoiceCursor.value=page.nextCursor}catch(cause){if(scope===queryScopeGeneration)failed(cause)}finally{if(scope===queryScopeGeneration)iterationLoading.value=false}
}
async function searchMembers(): Promise<void> {
  if (!canQuery.value || blockingId.value) return
  busy.value = true; error.value = ''
  try {
    const base = `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}`
    const result = await workflowRequest<{ members: ProjectMember[]; incomplete: boolean }>(props.accessToken, `${base}/members/choices?query=${encodeURIComponent(memberQuery.value.trim())}`)
    memberChoices.value = result.members; membersIncomplete.value = result.incomplete
  } catch (cause) { memberChoices.value = null; failed(cause) } finally { busy.value = false }
}
async function searchAssignmentMembers(): Promise<void> {
  if (!canQuery.value || !canUpdate.value || !assigningId.value) return
  busy.value = true; error.value = ''
  try {
    const base = `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}`
    const result = await workflowRequest<{ members: ProjectMember[]; incomplete: boolean }>(props.accessToken, `${base}/members/choices?query=${encodeURIComponent(assignmentMemberQuery.value.trim())}`)
    assignmentMemberChoices.value = result.members; assignmentMembersIncomplete.value = result.incomplete
  } catch (cause) { assignmentMemberChoices.value = null; failed(cause) } finally { busy.value = false }
}
function chooseAssignee(member: ProjectMember): void {
  assigneeIssuer.value = member.issuer; assigneeSubject.value = member.subject; assignmentMemberChoices.value = null
}
function chooseFilterMember(member: ProjectMember): void {
  issuerFilter.value = member.issuer; subjectFilter.value = member.subject; memberChoices.value = null
}
async function loadFirstItems(token=props.accessToken, requestPath=path.value, scope=queryScopeGeneration, savedCriteria?:ItemFilters): Promise<boolean> {
  const criteria: ItemFilters = savedCriteria ?? { type: typeFilter.value, status: statusFilter.value, issuer: issuerFilter.value.trim(), subject: subjectFilter.value.trim(), keyword: keywordFilter.value.trim(), iteration: iterationFilter.value }
  if (!!criteria.issuer !== !!criteria.subject) throw new Error('筛选负责人时，请同时填写身份签发方和账号标识。')
  if (criteria.type === 'ALL' && criteria.status === 'ALL' && !criteria.issuer && !criteria.keyword && !criteria.iteration) {
    const rows = await workflowRequest<Item[]>(token, requestPath)
    if (scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath) return false
    items.value = rows; itemCursor.value = rows.length === 100 ? rows[rows.length - 1]!.id.value : null
  } else {
    const page = await workflowRequest<ItemPage>(token, `${requestPath}/page?${itemFilterParams(criteria)}`)
    if (scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath) return false
    items.value = page.items; itemCursor.value = page.nextCursor
  }
  appliedFilter.value = criteria.type
  appliedCriteria.value = criteria
  return true
}
function itemFilterParams(criteria: ItemFilters): string {
  const query = new URLSearchParams()
  if (criteria.type !== 'ALL') query.set('type', criteria.type)
  if (criteria.status !== 'ALL') query.set('status', criteria.status)
  if (criteria.issuer) { query.set('assigneeIssuer', criteria.issuer); query.set('assigneeSubject', criteria.subject) }
  if (criteria.keyword) query.set('keyword', criteria.keyword)
  if (criteria.iteration) query.set('iterationId',criteria.iteration)
  return query.toString()
}
let automaticAttempt = ''
watch(() => props.accessToken, (token, previous) => {
  const draft = previous && !token ? snapshotDraft() : {}
  const prior = previous && !token ? recoveredDraft.value : ''
  if (prior && Object.keys(draft).length) {
    const saved = JSON.parse(prior)
    recoveredDraft.value = JSON.stringify(JSON.stringify(saved) === JSON.stringify(draft) ? saved : { earlierDraft: saved, currentDraft: draft }, null, 2)
  } else recoveredDraft.value = prior || (Object.keys(draft).length ? JSON.stringify(draft, null, 2) : '')
  reauthenticationRequired.value = !!recoveredDraft.value && !token
  items.value = null; itemCursor.value = null; automaticAttempt = ''
  timeItem.value = null; projectTimeOpen.value = false; timeDirty.value = false; timeDraft.value = null
  estimateDirty.value = false; estimateDraft.value = null
  verificationDirty.value = false; verificationDraft.value = null
  handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null
  targetVersionDirty.value = false; targetVersionDraft.value = null; iterationDirty.value = false; iterationDraft.value = null; iterationChanged.value = false; hierarchyDirty.value = false; hierarchyDraft.value = null; codeDirty.value = false; codeDraft.value = null
  detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; latestDetails.value = null; detailConflict.value = false
  planId.value = null; editPlan.value = null; originalPlan.value = null; planHistoryId.value = null; planCache.value = {}; latestPlan.value = null; planConflict.value = false
  title.value = ''; requestId.value = null; assigningId.value = null; assigneeIssuer.value = ''; assigneeSubject.value = ''; linkingId.value = null; chosenRequirement.value = ''; requirementChoices.value = []; requirementChoiceCursor.value = null; requirementKeyword.value = ''; appliedRequirementKeyword.value = ''; blockingId.value = null; blockReason.value = ''
  commentsId.value = null; comments.value = []; commentBody.value = ''; commentRequestId.value = null; commentCursor.value = null
  historyId.value = null; events.value = []; assignmentHistoryId.value = null; assignmentEvents.value = []; links.value = {}; linkHistoryId.value = null; linkEvents.value = []; memberChoices.value = null; assignmentMemberChoices.value = null
})
async function loadOnEntry(): Promise<void> {
  if (!props.active || !props.selection || !canQuery.value || items.value || !canSwitchProject()) return
  const requestPath = path.value; const token = props.accessToken
  const key = JSON.stringify([requestPath, token])
  if (automaticAttempt === key) return
  automaticAttempt = key
  const criteria: ItemFilters = { type: typeFilter.value, status: statusFilter.value, issuer: issuerFilter.value.trim(), subject: subjectFilter.value.trim(), keyword: keywordFilter.value.trim(), iteration: iterationFilter.value }
  busy.value = true; error.value = ''
  try {
    if (!!criteria.issuer !== !!criteria.subject) throw new Error('筛选负责人时，请同时填写身份签发方和账号标识。')
    const unfiltered = criteria.type === 'ALL' && criteria.status === 'ALL' && !criteria.issuer && !criteria.keyword && !criteria.iteration
    const result = unfiltered
      ? await workflowRequest<Item[]>(token, requestPath)
      : await workflowRequest<ItemPage>(token, `${requestPath}/page?${itemFilterParams(criteria)}`)
    if (path.value !== requestPath || props.accessToken !== token) return
    const rows = Array.isArray(result) ? result : result.items
    items.value = rows
    itemCursor.value = Array.isArray(result) ? (rows.length === 100 ? rows[rows.length - 1]!.id.value : null) : result.nextCursor
    appliedFilter.value = criteria.type; appliedCriteria.value = criteria
  } catch (cause) {
    if (path.value === requestPath && props.accessToken === token) failed(cause)
  } finally { busy.value = false }
}
watch(() => [props.active, props.selection?.tenant, props.selection?.project, props.accessToken, busy.value], () => { void loadOnEntry() }, { immediate: true })
async function loadOlderItems(): Promise<void> {
  if (!canQuery.value || !itemCursor.value || commentDirty.value || detailsDirty.value || planDirty.value || assigningId.value || linkingId.value || blockingId.value) return
  busy.value = true; error.value = ''
  try {
    const filter = itemFilterParams(appliedCriteria.value)
    const page = await workflowRequest<ItemPage>(props.accessToken, `${path.value}/page?before=${encodeURIComponent(itemCursor.value)}${filter ? `&${filter}` : ''}`)
    const known = new Set((items.value ?? []).map(item => item.id.value))
    items.value = [...(items.value ?? []), ...page.items.filter(item => !known.has(item.id.value))]; itemCursor.value = page.nextCursor
  } catch (cause) { if (cause instanceof WorkflowError && cause.status === 400) error.value = '列表已发生变化，请重新应用筛选后再查看。'; else failed(cause) } finally { busy.value = false }
}
async function refreshItem(item: Item): Promise<void> {
  const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}`)
  items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
}
async function showComments(item: Item): Promise<void> {
  if (!canQuery.value || (commentDirty.value && commentsId.value !== item.id.value)) return
  if (commentsId.value === item.id.value) { if (!commentDirty.value) commentsId.value = null; return }
  busy.value = true; error.value = ''
  try { const page = await workflowRequest<CommentPage>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments/page`); comments.value = page.items; commentCursor.value = page.nextCursor; commentsId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
async function loadOlderComments(item: Item): Promise<void> {
  if (!canQuery.value || commentsId.value !== item.id.value || !commentCursor.value) return
  busy.value = true; error.value = ''
  try {
    const page = await workflowRequest<CommentPage>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments/page?before=${encodeURIComponent(commentCursor.value)}`)
    const known = new Set(comments.value.map(comment => comment.id))
    comments.value = [...comments.value, ...page.items.filter(comment => !known.has(comment.id))]; commentCursor.value = page.nextCursor
  } catch (cause) { failed(cause) } finally { busy.value = false }
}
async function addComment(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || !commentBody.value.trim()) return
  busy.value = true; error.value = ''; commentRequestId.value ??= crypto.randomUUID()
  try {
    const result = await workflowRequest<Comment>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments`, 'POST', { id: commentRequestId.value, body: commentBody.value })
    comments.value = [result, ...comments.value.filter(value => value.id !== result.id)]
    commentRequestId.value = null; commentBody.value = ''; notice.value = '评论已发表'
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status)) commentRequestId.value = null
    failed(cause)
  } finally { busy.value = false }
}
async function create(): Promise<void> {
  if (!canQuery.value || !canCreate.value || !title.value.trim() || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  requestId.value ??= crypto.randomUUID()
  try {
    const createdType = itemType.value
    await workflowRequest<Item>(props.accessToken, path.value, 'POST', { id: requestId.value, title: title.value, type: createdType })
    requestId.value = null; title.value = ''; itemType.value = 'TASK'; notice.value = typeFilter.value !== 'ALL' || statusFilter.value !== 'ALL' || !!issuerFilter.value.trim() || !!keywordFilter.value.trim() ? '工作项已创建，列表按当前筛选条件显示。' : '工作项已创建'
    try { await loadFirstItems() }
    catch (cause) { failed(cause) }
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status)) requestId.value = null
    failed(cause)
  }
  finally { busy.value = false }
}
async function saveBlock(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || blockingId.value !== item.id.value || !blockReason.value.trim() || item.status === 'BLOCKED' || item.status === 'DONE') return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/status`, 'PATCH', { expectedVersion: item.version, status: 'BLOCKED', reason: blockReason.value })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    blockingId.value = null; blockReason.value = ''; historyId.value = null; notice.value = '已记录阻塞原因'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { await refreshItem(item); error.value = '工作项已更新，请核对最新状态后再提交阻塞。' } catch (refreshError) { failed(refreshError) }
    } else { failed(cause) }
  } finally { busy.value = false }
}
async function changeStatus(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || requestId.value || blockingId.value || verificationDirty.value || handoffDirty.value) return
  if (props.defectVerificationEnabled && item.type === 'DEFECT' && item.status === 'IN_PROGRESS') {
    if (detailsId.value !== item.id.value) await openDetails(item)
    if (detailsId.value === item.id.value) handoffId.value = item.id.value
    return
  }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/status`, 'PATCH', { expectedVersion: item.version, status: nextStatus(item) })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    if (detailsId.value === updated.id.value && !detailsDirty.value) detailVersion.value = updated.version
    if (planId.value === updated.id.value && !planDirty.value) planVersion.value = updated.version
    historyId.value = null; notice.value = appliedCriteria.value.status !== 'ALL' ? '状态已更新；筛选结果可能变化，请重新应用筛选。' : '状态已更新'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { await refreshItem(item); error.value = '状态已被其他人更新，已显示最新结果，请核对后操作。' }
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
  assigningId.value = item.id.value; assigneeIssuer.value = item.assigneeIssuer ?? ''; assigneeSubject.value = item.assigneeSubject ?? ''; assignmentMemberQuery.value = ''; assignmentMemberChoices.value = null; assignmentMembersIncomplete.value = false; error.value = ''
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
      try { await refreshItem(item); assigningId.value = null; error.value = '工作项已被更新，已显示最新结果，请核对后重新分派。' } catch (refreshError) { failed(refreshError) }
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
  const token = props.accessToken; const requestPath = requirementPath.value
  linkingId.value = item.id.value; chosenRequirement.value = ''; requirementChoices.value = []; requirementChoiceCursor.value = null; requirementKeyword.value = ''; appliedRequirementKeyword.value = ''; busy.value = true; error.value = ''; notice.value = ''
  try {
    const choices = await workflowRequest<RequirementChoice[]>(token, requestPath)
    if (props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== item.id.value) return
    requirementChoices.value = choices; requirementChoiceCursor.value = choices.length === 100 ? choices[choices.length - 1]!.id : null
  } catch (cause) { if (props.accessToken === token && requirementPath.value === requestPath && linkingId.value === item.id.value) { failed(cause); if (!(cause instanceof WorkflowError && cause.status === 401)) linkingId.value = null } } finally { busy.value = false }
}
async function searchRequirements(): Promise<void> {
  if (!canQuery.value || !linkingId.value) return
  const token = props.accessToken; const requestPath = requirementPath.value; const itemId = linkingId.value; const keyword = requirementKeyword.value.trim()
  const query = new URLSearchParams(); if (keyword) query.set('keyword', keyword)
  busy.value = true; error.value = ''
  try {
    const page = await workflowRequest<{ items: RequirementChoice[]; nextCursor: string | null }>(token, `${requestPath}/page?${query}`)
    if (props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== itemId) return
    requirementChoices.value = page.items; requirementChoiceCursor.value = page.nextCursor; appliedRequirementKeyword.value = keyword; chosenRequirement.value = ''
  } catch (cause) { if (props.accessToken === token && requirementPath.value === requestPath && linkingId.value === itemId) failed(cause) }
  finally { busy.value = false }
}
async function loadMoreRequirements(): Promise<void> {
  if (!canQuery.value || !linkingId.value || !requirementChoiceCursor.value) return
  const token = props.accessToken; const requestPath = requirementPath.value; const cursor = requirementChoiceCursor.value; const itemId = linkingId.value
  busy.value = true; error.value = ''
  try {
    const query = new URLSearchParams({ after: cursor }); if (appliedRequirementKeyword.value) query.set('keyword', appliedRequirementKeyword.value)
    const page = await workflowRequest<{ items: RequirementChoice[]; nextCursor: string | null }>(token, `${requestPath}/page?${query}`)
    if (props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== itemId || requirementChoiceCursor.value !== cursor) return
    const seen = new Set(requirementChoices.value.map(choice => choice.id))
    requirementChoices.value = [...requirementChoices.value, ...page.items.filter(choice => !seen.has(choice.id))]
    requirementChoiceCursor.value = page.nextCursor
  } catch (cause) { if (props.accessToken === token && requirementPath.value === requestPath && linkingId.value === itemId) failed(cause) }
  finally { busy.value = false }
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
      try { await refreshItem(item); linkingId.value = null; error.value = '工作项已被更新，请核对后重新关联。' } catch (refreshError) { failed(refreshError) }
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
async function openDetails(item: Item, opener?: HTMLElement): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value) return
  if (detailsDirty.value || planDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) { error.value = '请先保存或放弃当前修改。'; return }
  if (detailsId.value === item.id.value) { closeDetails(); return }
  timeItem.value = null; initialTimeEdit.value = null; projectTimeOpen.value = false; handoffId.value = null
  detailOpener = opener ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null)
  const token = props.accessToken; const requestPath = path.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<DetailView>(token, `${requestPath}/${encodeURIComponent(item.id.value)}/details`)
    if (props.accessToken !== token || path.value !== requestPath) return
    detailsId.value = item.id.value; detailVersion.value = result.version; originalDetails.value = { ...result.details }; editDetails.value = { ...result.details }; detailHistoryId.value = null; detailConflict.value = false; latestDetails.value = null
    if (props.compact && props.active) { busy.value = false; await nextTick(); focusDetailClose() }
  } catch (cause) { if (props.accessToken === token && path.value === requestPath) failed(cause) } finally { busy.value = false }
}
function closeDetails(refreshIteration=true): void {
  if (busy.value || hierarchyDirty.value || codeDirty.value || targetVersionDirty.value || iterationDirty.value || detailsDirty.value || planDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) return
  if (timeItem.value?.id.value === detailsId.value) timeItem.value = null
  detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; handoffId.value = null
  if(iterationChanged.value){iterationChanged.value=false;if(appliedCriteria.value.iteration && viewMode.value==='list'){if(refreshIteration && canSwitchProject())void refreshAppliedIteration();else notifyExternalTasks({tenant:tenant.value.trim(),project:project.value.trim()})}}
  if(treeEphemeralId){items.value=items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null;treeEphemeralId=null}
  if(viewMode.value==='tree' && treeNeedsRefresh.value){treeNeedsRefresh.value=false;void nextTick(()=>treeView.value?.refresh())}
  const opener = detailOpener; detailOpener = null
  if (opener?.isConnected) void nextTick(() => opener.focus())
}
async function refreshAppliedIteration():Promise<void>{
 if(!canQuery.value || !canSwitchProject())return
 const token=props.accessToken,requestPath=path.value,scope=queryScopeGeneration,criteria={...appliedCriteria.value};busy.value=true;items.value=null;itemCursor.value=null;error.value=''
 try{await loadFirstItems(token,requestPath,scope,criteria)}catch(cause){if(scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value)failed(cause)}finally{busy.value=false}
}
function trapDetailFocus(event: KeyboardEvent): void {
  const panel = (event.currentTarget as HTMLElement).querySelector<HTMLElement>('.detail-panel')
  const controls = panel?.querySelectorAll<HTMLElement>('button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [href], [tabindex]:not([tabindex="-1"])')
  if (!controls?.length) { event.preventDefault(); return }
  const first = controls[0]!; const last = controls[controls.length - 1]!
  if (event.shiftKey && (document.activeElement === first || !panel?.contains(document.activeElement))) { event.preventDefault(); last.focus() }
  else if (!event.shiftKey && (document.activeElement === last || !panel?.contains(document.activeElement))) { event.preventDefault(); first.focus() }
}
watch(() => props.active, active => { if (active && props.compact && detailsId.value) void nextTick(focusDetailClose) })
async function saveDetails(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || detailsId.value !== item.id.value || !editDetails.value || detailConflict.value || planDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`, 'PUT', { expectedVersion: detailVersion.value, ...editDetails.value })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    detailVersion.value = updated.version; if (planId.value === item.id.value && !planDirty.value) planVersion.value = updated.version
    originalDetails.value = { ...editDetails.value }; detailHistoryId.value = null; detailConflict.value = false; latestDetails.value = null; notice.value = '详情已保存'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) { detailConflict.value = true; latestDetails.value = null; error.value = '工作项已被修改，请保留当前内容并核对最新版本。' }
    else failed(cause)
  } finally { busy.value = false }
}
async function loadLatestDetails(item: Item): Promise<void> {
  if (!canQuery.value || detailsId.value !== item.id.value || !detailConflict.value) return
  busy.value = true; error.value = ''
  try { latestDetails.value = await workflowRequest<DetailView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`) }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
function rebaseDetails(): void {
  if (!latestDetails.value || !editDetails.value || !originalDetails.value) return
  const previous = originalDetails.value; const current = latestDetails.value.details; const draft = editDetails.value
  editDetails.value = { description: draft.description === previous.description ? current.description : draft.description,
    reproduction: draft.reproduction === previous.reproduction ? current.reproduction : draft.reproduction,
    expected: draft.expected === previous.expected ? current.expected : draft.expected, actual: draft.actual === previous.actual ? current.actual : draft.actual }
  originalDetails.value = { ...current }; detailVersion.value = latestDetails.value.version
  detailConflict.value = false; latestDetails.value = null; error.value = ''; notice.value = '已采用最新版本作为保存依据，请核对草稿后保存。'
}
async function showDetailHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || detailsDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { detailEvents.value = await workflowRequest<DetailEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details/history`); detailHistoryId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
async function openPlan(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value) return
  if (detailsDirty.value || planDirty.value || verificationDirty.value || handoffDirty.value) { error.value = '请先保存或放弃当前修改。'; return }
  if (planId.value === item.id.value) { planId.value = null; editPlan.value = null; originalPlan.value = null; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<PlanView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`)
    planId.value = item.id.value; planVersion.value = result.version; planCache.value = { ...planCache.value, [item.id.value]: result.plan }
    originalPlan.value = { title: result.plan.title, priority: result.plan.priority, startDate: result.plan.startDate ?? '', dueDate: result.plan.dueDate ?? '' }
    editPlan.value = { ...originalPlan.value }; planHistoryId.value = null; planConflict.value = false; latestPlan.value = null
  } catch (cause) { failed(cause) } finally { busy.value = false }
}
async function savePlan(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || planId.value !== item.id.value || !editPlan.value || planConflict.value || detailsDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value) return
  if (!editPlan.value.title.trim() || (editPlan.value.startDate && editPlan.value.dueDate && editPlan.value.dueDate < editPlan.value.startDate)) { error.value = '请填写标题，且结束日期不能早于开始日期。'; return }
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`, 'PUT', {
      expectedVersion: planVersion.value, title: editPlan.value.title, priority: editPlan.value.priority, startDate: editPlan.value.startDate || null, dueDate: editPlan.value.dueDate || null,
    })
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    planVersion.value = updated.version; if (detailsId.value === item.id.value && !detailsDirty.value) detailVersion.value = updated.version
    editPlan.value.title = updated.title; originalPlan.value = { ...editPlan.value }; planConflict.value = false; latestPlan.value = null
    planCache.value = { ...planCache.value, [item.id.value]: { title: updated.title, priority: editPlan.value.priority, startDate: editPlan.value.startDate || null, dueDate: editPlan.value.dueDate || null } }
    planHistoryId.value = null; notice.value = '计划已保存'
  } catch (cause) {
    if (cause instanceof WorkflowError && cause.status === 409) { planConflict.value = true; latestPlan.value = null; error.value = '工作项已被修改，请保留当前内容并核对最新版本。' }
    else if (cause instanceof WorkflowError && cause.status === 400) error.value = '计划信息无效，请检查标题和日期。'
    else failed(cause)
  } finally { busy.value = false }
}
async function loadLatestPlan(item: Item): Promise<void> {
  if (!canQuery.value || planId.value !== item.id.value || !planConflict.value) return
  busy.value = true; error.value = ''
  try { latestPlan.value = await workflowRequest<PlanView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`) }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
function rebasePlan(): void {
  if (!latestPlan.value || !editPlan.value || !originalPlan.value) return
  const value = latestPlan.value
  const previous = originalPlan.value; const draft = editPlan.value
  const current: PlanForm = { title: value.plan.title, priority: value.plan.priority, startDate: value.plan.startDate ?? '', dueDate: value.plan.dueDate ?? '' }
  editPlan.value = { title: draft.title === previous.title ? current.title : draft.title,
    priority: draft.priority === previous.priority ? current.priority : draft.priority,
    startDate: draft.startDate === previous.startDate ? current.startDate : draft.startDate,
    dueDate: draft.dueDate === previous.dueDate ? current.dueDate : draft.dueDate }
  originalPlan.value = current
  planVersion.value = value.version; planConflict.value = false; latestPlan.value = null; error.value = ''; notice.value = '已采用最新版本作为保存依据，请核对草稿后保存。'
}
async function showPlanHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || planDirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { planEvents.value = await workflowRequest<PlanEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan/history`); planHistoryId.value = item.id.value }
  catch (cause) { failed(cause) } finally { busy.value = false }
}
</script>

<template>
  <section id="work-item-workspace" class="content-panel ai-workspace" aria-labelledby="work-items-title">
    <h3 id="work-items-title" :class="{ 'sr-only': !!selection }">工作项</h3>
    <div v-if="compact" class="work-item-toolbar">
      <button v-if="viewMode==='list'" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="refresh">刷新列表</button>
      <button v-if="canCreate" class="button button-primary" type="button" :aria-expanded="createOpen" @click="createOpen = !createOpen">{{ createOpen ? '收起新建' : '新建工作项' }}</button>
    </div>
    <form v-show="!compact || createOpen" class="workspace-form" @submit.prevent="create">
      <div v-if="!selection" class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="工作项租户标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty" required /></label>
        <label>项目标识<input v-model="project" aria-label="工作项项目标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty" required /></label>
      </div>
      <label v-if="canCreate">工作项类型<select v-model="itemType" aria-label="工作项类型" :disabled="busy || !!requestId"><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <label v-if="canCreate">工作项标题<input v-model="title" aria-label="工作项标题" :disabled="busy || !!requestId" maxlength="255" required /></label>
      <div class="review-actions">
        <button v-if="canCreate" class="button button-primary" type="submit" :disabled="!canQuery || !title.trim() || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty">{{ busy ? '处理中…' : requestId ? '重试创建' : '创建工作项' }}</button>
        <button v-if="!compact" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="refresh">查看工作项</button>
      </div>
      <p v-if="requestId && error" class="workspace-meta">请求结果尚未确认，请重试以核对，避免重复创建。</p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <p v-if="viewMode==='list' && externalTasksChanged && items" class="workspace-notice" role="status">工作项可能有变化，点击“{{ compact ? '刷新列表' : '查看工作项' }}”或重新应用筛选后更新列表；当前草稿会保留。</p>
    <button v-if="timeEnabled && selection?.permissions?.includes('VIEW_PROJECT_TIME')" class="button button-secondary" type="button" :disabled="timeDirty" @click="timeItem = null; initialProjectTimeRange = null; projectTimeEpoch++; projectTimeOpen = true">项目工时管理</button>
    <TimeEntryPanel v-if="(timeItem || projectTimeOpen) && timeEnabled && !(compact && detailsId && timeItem?.id.value === detailsId)" :key="timeItem?.id.value ?? `project-time-${projectTimeEpoch}`" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="timeItem?.id.value ?? ''" :title="timeItem?.title ?? '项目工时'" :initial-range="timeItem ? null : initialProjectTimeRange" :can-log="!!timeItem && (!selection?.permissions || selection.permissions.includes('LOG_TIME'))" :can-manage="!!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :can-manage-records="!!selection?.permissions?.includes('MANAGE_PROJECT_TIME')" @dirty-change="timeDirty = $event" @draft-change="timeDraft = $event" @close="timeItem = null; projectTimeOpen = false" @session-expired="emit('session-expired')" />
    <div v-if="recoveredDraft && (!compact || !detailsId)" class="workspace-form"><p>访问状态发生变化，未保存内容仅留在当前页面，请及时复制保存。</p><label>未保存草稿<textarea :value="formatRecoveryDraft(recoveredDraft)" aria-label="未保存草稿" readonly rows="6" /></label><div class="review-actions"><button v-if="!reauthenticationRequired" class="button button-secondary" type="button" @click="recoveredDraft = ''">清除本地草稿</button><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button></div></div>
    <div v-if="hierarchyEnabled && selection" class="requirement-view-tabs" role="group" aria-label="工作项视图"><button class="button button-secondary" :aria-pressed="viewMode==='list'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('list')">列表</button><button class="button button-secondary" :aria-pressed="viewMode==='tree'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('tree')">工作项树</button></div>
    <RequirementTree v-if="hierarchyEnabled && selection" v-show="viewMode==='tree'" ref="treeView" :access-token="accessToken" :selection="selection" :active="!!active && viewMode==='tree'" kind="work-item" @open="openAssigned($event.id)" @access-denied="treeDenied" />
    <div v-if="items" v-show="viewMode==='list' || !!detailsId" class="workspace-history" aria-label="工作项列表">
      <p v-if="!compact">工作项（按创建时间从新到旧）</p>
      <div class="workspace-form" :class="{ 'compact-filters': compact }">
      <label v-if="iterationEnabled">迭代 <select v-model="iterationFilter" aria-label="迭代筛选" :disabled="!canQuery || !canSwitchProject()" @focus="loadIterationChoices()"><option value="">全部迭代</option><option v-if="iterationFallback && iterationFilter===iterationFallback.id && !iterationChoices?.some(choice=>choice.id===iterationFallback!.id)" :value="iterationFallback.id">{{iterationFallback.name}}</option><option v-for="choice in iterationChoices" :key="choice.id" :value="choice.id">{{choice.name}}</option></select></label><span v-if="iterationLoading" role="status">加载迭代…</span><button v-if="iterationEnabled && iterationChoiceCursor" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject() || iterationLoading" @click="loadIterationChoices(true)">更多迭代</button>
      <label>筛选类型 <select v-model="typeFilter" aria-label="筛选工作项类型" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty"><option value="ALL">全部</option><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <div class="workspace-row"><label>状态<select v-model="statusFilter" aria-label="工作项状态筛选" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty"><option value="ALL">全部状态</option><option value="TODO">待处理</option><option value="IN_PROGRESS">进行中</option><option value="BLOCKED">已阻塞</option><option value="READY_FOR_TEST">待复测</option><option value="DONE">已完成</option></select></label><label>关键字<input v-model="keywordFilter" aria-label="工作项关键字" maxlength="120" @keydown.enter.prevent="refresh" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" /></label></div>
      <div v-if="!compact" class="workspace-row"><label>筛选：身份签发方<input v-model="issuerFilter" aria-label="负责人身份签发方筛选" maxlength="255" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" /></label><label>筛选：负责人账号<input v-model="subjectFilter" aria-label="负责人账号筛选" maxlength="255" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" /></label></div>
      <div class="workspace-row"><label>搜索负责人<input v-model="memberQuery" aria-label="搜索负责人" maxlength="120" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" /></label><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="searchMembers">搜索项目成员</button></div>
      <div v-if="memberChoices" class="workspace-history"><p v-if="!memberChoices.length && !membersIncomplete">没有找到可选成员。</p><p v-if="membersIncomplete">结果较多，请输入更完整的账号或身份来源缩小范围。</p><div class="review-actions"><button v-for="member in memberChoices" :key="JSON.stringify([member.issuer, member.subject])" class="button button-secondary member-choice" type="button" :aria-label="`选择成员 ${member.subject}（${member.issuer}）`" :title="member.issuer" @click="chooseFilterMember(member)">{{ member.subject }} · {{ member.issuer }}</button></div></div>
      <p v-if="compact && subjectFilter" class="workspace-meta" :title="issuerFilter">负责人：{{ subjectFilter }}</p>
      <div class="review-actions"><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="refresh">应用筛选</button><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="clearFilters">清除筛选</button></div>
      <p v-if="filtersPending" class="workspace-meta">筛选条件已修改，当前列表仍显示上次应用的结果。</p>
      </div>
      <p v-if="!items.length">当前筛选条件下暂无工作项。</p><p v-else-if="!filteredItems.length">当前筛选条件下暂无工作项。</p>
      <div v-else :class="{ 'record-list': compact }" :role="compact ? 'table' : undefined" :aria-label="compact ? '项目工作项' : undefined"><div v-if="compact" class="record-head record-work" role="row"><span role="columnheader">工作项</span><span role="columnheader">状态</span><span role="columnheader">负责人</span><span role="columnheader">操作</span></div><ul :role="compact ? 'rowgroup' : undefined"><li v-for="item in filteredItems" :key="item.id.value" class="work-item-row" :role="compact ? 'row' : undefined">
        <div :class="{ 'record-summary record-work': compact }"><div class="work-item-main"><span :role="compact ? 'cell' : undefined" class="record-title"><span class="count-chip">{{ item.type === 'DEFECT' ? '缺陷' : '任务' }}</span> <button v-if="compact" class="record-title-button" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId" :aria-label="`查看详情 ${item.title}`" :title="item.title" @click="openDetails(item, $event.currentTarget as HTMLElement)">{{ item.title }}</button><strong v-else>{{ item.title }}</strong><small v-if="planCache[item.id.value]">优先级：{{ priorityText(planCache[item.id.value]!.priority) }} · 计划：{{ planCache[item.id.value]!.startDate ?? '未定' }} 至 {{ planCache[item.id.value]!.dueDate ?? '未定' }}</small></span><span :role="compact ? 'cell' : undefined"><span class="count-chip">{{ statusLabel(item.status) }}</span></span><span :role="compact ? 'cell' : undefined" :title="item.assigneeIssuer ?? ''">{{ compact ? (item.assigneeSubject ?? '未分派') : `负责人：${item.assigneeSubject ?? '未分派'}` }}</span></div>
        <div class="work-item-buttons" :role="compact ? 'cell' : undefined">
          <button v-if="!compact" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId" :aria-label="`查看详情 ${item.title}`" @click="openDetails(item)">{{ detailsId === item.id.value ? '收起详情' : '查看详情' }}</button>
          <button v-if="compact && canUpdate && item.status !== 'READY_FOR_TEST'" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" :aria-label="`${actionLabel(item)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item) }}</button>
          <button v-if="compact && canUpdate" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派</button>
          <button v-if="compact" class="button button-secondary" type="button" :aria-label="`更多操作 ${item.title}`" :aria-expanded="expandedActionsId === item.id.value" @click="expandedActionsId = expandedActionsId === item.id.value ? null : item.id.value">更多</button>
          <div v-show="!compact || expandedActionsId === item.id.value" class="work-item-more" @click="compact && (expandedActionsId=null)" @keydown.esc.stop.prevent="closeActionsOnEscape($event)">
          <button v-if="timeEnabled" class="button button-secondary" type="button" :disabled="timeDirty" :aria-label="`工时 ${item.title}`" @click="projectTimeOpen = false; timeItem = item">工时</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId" :aria-label="`查看计划 ${item.title}`" @click="openPlan(item)">{{ planId === item.id.value ? '收起计划' : '查看计划' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || (commentDirty && commentsId !== item.id.value)" :aria-label="`查看评论 ${item.title}`" @click="showComments(item)">{{ commentsId === item.id.value ? '收起评论' : '查看评论' }}</button>
          <button v-if="!compact && canUpdate && item.status !== 'READY_FOR_TEST'" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || !accessToken || detailsDirty || planDirty || commentDirty || verificationDirty" :aria-label="`${actionLabel(item)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item) }}</button>
          <button v-if="canUpdate && (item.status === 'TODO' || item.status === 'IN_PROGRESS')" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || !!assigningId || !!linkingId || detailsDirty || planDirty || commentDirty" :aria-label="`标记阻塞 ${item.title}`" @click="blockingId = item.id.value; blockReason = ''">标记阻塞</button>
          <button v-if="!compact && canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || detailsDirty || planDirty || commentDirty" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派负责人</button>
          <button v-if="requirementLinksEnabled && canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || detailsDirty || planDirty || commentDirty" :aria-label="`关联需求 ${item.title}`" @click="editLink(item)">关联需求</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联 ${item.title}`" @click="showLink(item)">查看关联</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联记录 ${item.title}`" @click="showLinkHistory(item)">关联记录</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken" :aria-label="`查看记录 ${item.title}`" @click="showHistory(item)">{{ historyId === item.id.value ? '收起记录' : '查看记录' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!assigningId" :aria-label="`查看分派记录 ${item.title}`" @click="showAssignmentHistory(item)">{{ assignmentHistoryId === item.id.value ? '收起分派记录' : '分派记录' }}</button>
          </div>
        </div>
        </div>
        <div v-if="blockingId === item.id.value" class="workspace-form"><label>阻塞原因<textarea v-model="blockReason" aria-label="阻塞原因" maxlength="1000" :disabled="busy" rows="3" /></label><div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery || !blockReason.trim() || item.status === 'BLOCKED' || item.status === 'DONE'" @click="saveBlock(item)">确认阻塞</button><button class="button button-secondary" type="button" :disabled="busy" @click="blockingId = null; blockReason = ''">取消阻塞</button></div></div>
        <div v-if="planId === item.id.value && editPlan" class="workspace-form">
          <label>标题<input v-model="editPlan.title" aria-label="计划标题" :disabled="busy || !canUpdate || detailsDirty" maxlength="255" /></label>
          <label>优先级<select v-model="editPlan.priority" aria-label="优先级" :disabled="busy || !canUpdate || detailsDirty"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option><option value="URGENT">紧急</option></select></label>
          <div class="workspace-row"><label>计划开始日期<input v-model="editPlan.startDate" aria-label="计划开始日期" type="date" :disabled="busy || !canUpdate || detailsDirty" /></label><label>计划结束日期<input v-model="editPlan.dueDate" aria-label="计划结束日期" type="date" :disabled="busy || !canUpdate || detailsDirty" /></label></div>
          <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || !planDirty || planConflict || detailsDirty" @click="savePlan(item)">保存计划</button><button v-if="planDirty" class="button button-secondary" type="button" :disabled="busy" @click="editPlan = originalPlan ? { ...originalPlan } : null">放弃计划修改</button><button class="button button-secondary" type="button" :disabled="busy || planDirty" @click="showPlanHistory(item)">查看计划记录</button><button v-if="planConflict" class="button button-secondary" type="button" :disabled="busy" @click="loadLatestPlan(item)">查看最新计划</button></div>
          <div v-if="latestPlan" class="workspace-history"><p>最新计划（第 {{ latestPlan.version }} 版）</p><p>{{ latestPlan.plan.title }} · {{ priorityText(latestPlan.plan.priority) }} · {{ latestPlan.plan.startDate ?? '未定' }} 至 {{ latestPlan.plan.dueDate ?? '未定' }}</p><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebasePlan">基于最新版本继续编辑</button></div>
        </div>
        <div v-if="commentsId === item.id.value" class="workspace-form"><p>评论</p><template v-if="canUpdate"><label>评论内容<textarea v-model="commentBody" aria-label="评论内容" :disabled="busy || !!commentRequestId" rows="3" /></label><button class="button button-primary" type="button" :disabled="!canQuery || !commentBody.trim()" @click="addComment(item)">{{ commentRequestId ? '重试发表评论' : '发表评论' }}</button><p v-if="commentRequestId">提交结果尚未确认，请重试以避免重复发表。</p></template><p v-if="!comments.length">暂无评论。</p><div v-for="comment in comments" :key="comment.id" class="work-item-events"><p>{{ comment.actorSubject }} · {{ new Date(comment.createdAt).toLocaleString() }}</p><p>{{ comment.body }}</p></div><button v-if="commentCursor" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadOlderComments(item)">加载更早评论</button></div>
        <div v-if="planHistoryId === item.id.value" class="work-item-events"><p v-if="!planEvents.length">暂无计划修改记录。</p><div v-for="event in planEvents" :key="event.version"><p>{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · 第 {{ event.version }} 版</p><p>标题：{{ event.previous.title }} → {{ event.current.title }}</p><p>优先级：{{ priorityText(event.previous.priority) }} → {{ priorityText(event.current.priority) }}</p><p>开始：{{ event.previous.startDate ?? '未定' }} → {{ event.current.startDate ?? '未定' }}；结束：{{ event.previous.dueDate ?? '未定' }} → {{ event.current.dueDate ?? '未定' }}</p></div></div>
        <div v-if="detailsId === item.id.value && editDetails" :class="{ 'detail-overlay': compact }" @keydown.esc.stop.prevent="compact && closeDetails()" @keydown.tab="compact && trapDetailFocus($event)">
          <section class="workspace-form" :class="{ 'detail-panel': compact }" :role="compact ? 'dialog' : undefined" :aria-modal="compact ? 'true' : undefined" :aria-label="compact ? item.title : undefined">
          <div v-if="compact" class="detail-panel-header"><div><span class="workspace-meta">{{ item.type === 'DEFECT' ? '缺陷' : '任务' }}</span><h2>{{ item.title }}</h2></div><button class="detail-close" type="button" aria-label="关闭详情" :disabled="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @click="closeDetails()">×</button></div>
          <div v-if="compact" class="review-actions"><span class="count-chip">{{ statusLabel(item.status) }}</span><button v-if="canUpdate && item.status !== 'READY_FOR_TEST' && handoffId !== item.id.value" class="button button-secondary" type="button" :disabled="!canQuery || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || !!blockingId" @click="changeStatus(item)">{{ actionLabel(item) }}</button><button v-if="timeEnabled && !timeItem && (!selection?.permissions || selection.permissions.includes('LOG_TIME'))" class="button button-secondary" type="button" :disabled="busy || detailsDirty || planDirty || estimateDirty || verificationDirty || handoffDirty" @click="projectTimeOpen = false; timeItem = item">登记工时</button></div>
          <p v-if="compact && notice" class="workspace-meta" role="status">{{ notice }}</p>
          <p v-if="compact && detailsDirty" class="workspace-meta">保存或放弃修改后可关闭。</p><p v-if="compact && error" class="workspace-alert" role="alert">{{ error }}</p>
          <div v-if="compact && recoveredDraft" class="workspace-form"><p>访问状态发生变化，请先复制保存未提交的内容。</p><label>未保存草稿<textarea :value="formatRecoveryDraft(recoveredDraft)" aria-label="未保存草稿" readonly rows="6" /></label><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" type="button" @click="recoveredDraft = ''">清除本地草稿</button></div>
          <TimeEntryPanel v-if="compact && timeEnabled && timeItem?.id.value === item.id.value" :key="timeItem.id.value" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="timeItem.id.value" :title="timeItem.title" :can-log="!selection?.permissions || selection.permissions.includes('LOG_TIME')" :can-manage="!!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :can-manage-records="!!selection?.permissions?.includes('MANAGE_PROJECT_TIME')" :initial-edit="initialTimeEdit" compact @dirty-change="timeDirty = $event" @draft-change="timeDraft = $event" @close="timeItem = null; initialTimeEdit = null" @session-expired="emit('session-expired')" />
          <DefectHandoff v-if="handoffId === item.id.value" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :status="item.status" :version="item.version" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty" @dirty-change="handoffDirty = $event" @draft-change="handoffDraft = $event" @changed="handoffChanged" @refreshed="verificationChanged" @cancel="cancelHandoff" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
          <CodeReferences v-if="codeReferenceEnabled && selection" :access-token="accessToken" :selection="selection" :item-id="item.id.value" :blocked="busy || hierarchyDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @dirty-change="codeDirty=$event" @draft-change="codeDraft=$event" @access-denied="codeDenied" />
          <WorkItemHierarchy v-if="hierarchyEnabled && selection" :access-token="accessToken" :selection="selection" :item="{id:item.id.value,version:detailVersion}" :blocked="busy || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @dirty-change="hierarchyDirty=$event" @draft-change="hierarchyDraft=$event" @access-denied="hierarchyDenied" @open="openAssigned($event)" @changed="notifyExternalTasks({tenant:tenant.trim(),project:project.trim()})" />
          <RequirementTargetVersion v-if="targetVersionEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="{ id: item.id.value, version: detailVersion }" kind="work-item" :blocked="iterationDirty || busy || hierarchyDirty || codeDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @dirty-change="targetVersionDirty = $event" @draft-change="targetVersionDraft = $event" @access-denied="targetVersionDenied" />
          <RequirementIteration v-if="iterationEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="{ id: item.id.value, version: detailVersion }" kind="work-item" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @dirty-change="iterationDirty = $event" @draft-change="iterationDraft = $event" @changed="iterationChanged=true" @access-denied="iterationDenied" />
          <WorkItemAcknowledgement v-if="acknowledgementEnabled" :history-enabled="acknowledgementHistoryEnabled" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @access-denied="failed(new WorkflowError($event))" />
          <WorkItemEstimate v-if="estimateEnabled" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :can-update="canUpdate" :can-view-actual="!!timeEnabled && !!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || verificationDirty || handoffDirty" @dirty-change="estimateDirty = $event" @draft-change="estimateDraft = $event" @changed="estimateChanged" @session-expired="emit('session-expired')" />
          <DefectVerification v-if="defectVerificationEnabled && item.type === 'DEFECT'" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :status="item.status" :version="item.version" :assignee-issuer="item.assigneeIssuer" :assignee-subject="item.assigneeSubject" :can-verify="!!selection?.permissions?.includes('VERIFY_DEFECT')" :can-update="canUpdate" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || handoffDirty" @dirty-change="verificationDirty = $event" @draft-change="verificationDraft = $event" @changed="verificationChanged" @session-expired="emit('session-expired')" />
          <DefectTestReferences v-if="testReferencesEnabled && item.type === 'DEFECT' && selection" :access-token="accessToken" :selection="selection" :defect-id="item.id.value" :blocked="!canSwitchProject()" @open="emit('open-test-execution',$event)" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
          <label>工作说明<textarea v-model="editDetails.description" aria-label="工作说明" :disabled="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty" rows="3" /></label>
          <template v-if="item.type === 'DEFECT'"><label>复现步骤<textarea v-model="editDetails.reproduction" aria-label="复现步骤" :disabled="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty" rows="3" /></label><label>期望结果<textarea v-model="editDetails.expected" aria-label="期望结果" :disabled="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty" rows="2" /></label><label>实际结果<textarea v-model="editDetails.actual" aria-label="实际结果" :disabled="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty" rows="2" /></label></template>
          <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || !detailsDirty || planDirty || detailConflict || reauthenticationRequired" @click="saveDetails(item)">保存详情</button><button v-if="detailsDirty" class="button button-secondary" type="button" :disabled="busy" @click="editDetails = originalDetails ? { ...originalDetails } : null">放弃详情修改</button><button class="button button-secondary" type="button" :disabled="busy || detailsDirty" @click="showDetailHistory(item)">查看详情记录</button><button v-if="detailConflict" class="button button-secondary" type="button" :disabled="busy" @click="loadLatestDetails(item)">查看最新详情</button></div>
          <div v-if="latestDetails" class="workspace-history"><p>最新详情（第 {{ latestDetails.version }} 版）</p><p>工作说明：{{ latestDetails.details.description || '无' }}</p><template v-if="item.type === 'DEFECT'"><p>复现步骤：{{ latestDetails.details.reproduction || '无' }}</p><p>期望结果：{{ latestDetails.details.expected || '无' }}</p><p>实际结果：{{ latestDetails.details.actual || '无' }}</p></template><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebaseDetails">基于最新详情继续编辑</button></div>
          <div v-if="detailHistoryId === item.id.value" class="work-item-events"><p v-if="!detailEvents.length">暂无详情修改记录。</p><div v-for="event in detailEvents" :key="event.version"><p>{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · 第 {{ event.version }} 版</p><p>工作说明：{{ event.previous.description || '无' }} → {{ event.current.description || '无' }}</p><template v-if="item.type === 'DEFECT'"><p>复现步骤：{{ event.previous.reproduction || '无' }} → {{ event.current.reproduction || '无' }}</p><p>期望结果：{{ event.previous.expected || '无' }} → {{ event.current.expected || '无' }}</p><p>实际结果：{{ event.previous.actual || '无' }} → {{ event.current.actual || '无' }}</p></template></div></div>
          </section>
        </div>
        <p v-if="item.id.value in links" :title="links[item.id.value]?.requirementId">{{ links[item.id.value] ? `关联需求：${links[item.id.value]?.title ?? links[item.id.value]?.requirementId} · 第 ${links[item.id.value]?.requirementVersion} 版` : '尚未关联需求。' }}</p>
        <div v-if="linkingId === item.id.value" class="workspace-form"><div class="requirement-search"><label>搜索需求标题<input v-model="requirementKeyword" aria-label="搜索需求标题" maxlength="120" :disabled="busy || reauthenticationRequired" @keydown.enter.prevent="searchRequirements" /></label><button class="button button-secondary" type="button" :disabled="!canQuery" @click="searchRequirements">搜索需求</button></div><label>选择需求版本<select v-model="chosenRequirement" aria-label="选择需求版本" :disabled="busy || reauthenticationRequired"><option value="">请选择需求</option><option v-for="choice in requirementChoices" :key="`${choice.id}:${choice.version}`" :value="`${choice.id}:${choice.version}`">{{ choice.title }} · 第 {{ choice.version }} 版</option></select></label>
          <p v-if="requirementKeyword.trim() !== appliedRequirementKeyword" class="workspace-meta">搜索条件已修改，当前列表仍是上次搜索结果。</p><p v-if="!requirementChoices.length && !busy && !reauthenticationRequired">{{ appliedRequirementKeyword ? '没有找到匹配的需求。' : '当前项目暂无可关联的需求。' }}</p><div class="review-actions"><button v-if="requirementChoiceCursor" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadMoreRequirements">加载更多需求</button><button class="button button-primary" type="button" :disabled="!canQuery || !chosenRequirement" @click="saveLink(item)">保存关联</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="saveLink(item, true)">解除关联</button><button class="button button-secondary" type="button" :disabled="busy" @click="linkingId = null; requirementChoices = []; requirementChoiceCursor = null">取消关联操作</button></div></div>
        <div v-if="linkHistoryId === item.id.value" class="work-item-events"><p v-if="!linkEvents.length">暂无关联记录。</p><p v-for="event in linkEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldRequirementId ?? '未关联' }} → {{ event.newRequirementId ?? '未关联' }}</p></div>
        <div v-if="assigningId === item.id.value" class="workspace-form">
          <p>只可分派给当前有权查看此项目的成员；跨中心成员需先接受邀请。</p>
          <div class="workspace-row"><label>搜索可分派成员<input v-model="assignmentMemberQuery" aria-label="搜索可分派成员" maxlength="120" :disabled="busy" /></label><button class="button button-secondary" type="button" :disabled="!canQuery" @click="searchAssignmentMembers">搜索可分派成员</button></div>
          <div v-if="assignmentMemberChoices" class="workspace-history"><p v-if="!assignmentMemberChoices.length && !assignmentMembersIncomplete">没有找到可分派成员。</p><p v-if="assignmentMembersIncomplete">结果较多，请输入更完整的账号或身份来源缩小范围。</p><div class="review-actions"><button v-for="member in assignmentMemberChoices" :key="JSON.stringify([member.issuer, member.subject])" class="button button-secondary member-choice" type="button" :aria-label="`分派给 ${member.subject}（${member.issuer}）`" :title="member.issuer" @click="chooseAssignee(member)">{{ member.subject }} · {{ member.issuer }}</button></div></div>
          <div class="workspace-row"><label>身份签发方<input v-model="assigneeIssuer" aria-label="负责人身份签发方" :disabled="busy" /></label><label>账号标识<input v-model="assigneeSubject" aria-label="负责人账号标识" :disabled="busy" /></label></div>
          <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="saveAssignee(item)">保存负责人</button><button v-if="item.assigneeSubject" class="button button-secondary" type="button" :disabled="busy" @click="saveAssignee(item, true)">清空负责人</button><button class="button button-secondary" type="button" :disabled="busy" @click="assigningId = null">取消</button></div>
        </div>
        <div v-if="assignmentHistoryId === item.id.value" class="work-item-events"><p v-if="!assignmentEvents.length">暂无分派记录。</p><p v-for="event in assignmentEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldSubject ?? '未分派' }} → {{ event.newSubject ?? '未分派' }}</p></div>
        <div v-if="historyId === item.id.value" class="work-item-events">
          <p v-if="!events.length">暂无状态变更记录。</p>
          <p v-for="event in events" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ statusLabel(event.from) }} → {{ statusLabel(event.to) }}<template v-if="event.reason"> · 原因：{{ event.reason }}</template></p>
        </div>
      </li></ul></div>
      <button v-if="itemCursor" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty" @click="loadOlderItems">加载更早工作项</button>
    </div>
  </section>
</template>
