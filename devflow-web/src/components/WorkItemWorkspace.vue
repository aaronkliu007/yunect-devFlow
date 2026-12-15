<script setup lang="ts">
import { List, ListTree, Clock3, Download, ListFilter, RefreshCw, Plus } from '@lucide/vue'
import {recoveryIdentity} from '../recoveryIdentity'
import {memberLabel} from '../projectMemberLabel'
import {workItemLink} from '../objectLink'
import { discussionLink } from '../discussionLink'
import MsgFlowDiscussionSource from './MsgFlowDiscussionSource.vue'
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { PersonalTimeEdit, ProjectSelection } from '../types'
import TimeEntryPanel from './TimeEntryPanel.vue'
import WorkItemEstimate from './WorkItemEstimate.vue'
import WorkItemAcknowledgement from './WorkItemAcknowledgement.vue'
import UnknownStatusRepairHistory from './UnknownStatusRepairHistory.vue'
import WorkItemReturn from './WorkItemReturn.vue'
import DefectVerification from './DefectVerification.vue'
import DefectHandoff from './DefectHandoff.vue'
import DefectTestReferences from './DefectTestReferences.vue'
import RequirementTargetVersion from './RequirementTargetVersion.vue'
import WorkItemMilestone from './WorkItemMilestone.vue'
import RequirementIteration from './RequirementIteration.vue'
import WorkItemHierarchy from './WorkItemHierarchy.vue'
import CodeReferences from './CodeReferences.vue'
import ObjectNumber from './ObjectNumber.vue'
import {useObjectNumbers} from '../useObjectNumbers'
import WorkItemAttachments from './WorkItemAttachments.vue'
import WorkItemCustomFields from './WorkItemCustomFields.vue'
import DefectSeverity from './DefectSeverity.vue'
import WorkItemBulkPlan from './WorkItemBulkPlan.vue'
import RequirementTree from './RequirementTree.vue'
import { formatRecoveryDraft } from '../formatRecoveryDraft'
import { validDueDate } from '../planDates'

const props = defineProps<{ accessToken: string; selection?: ProjectSelection | null; msgFlowSourceEnabled?:boolean; localNamesEnabled?:boolean; requirementLinksEnabled?: boolean; autoRequirementCheck?:boolean; requirementCriteriaEnabled?:boolean; customFieldsEnabled?:boolean; severityEnabled?:boolean; initialSeverityEnabled?:boolean; customFieldFilterEnabled?:boolean; customFieldExportEnabled?:boolean; timeEnabled?: boolean; timeActivityFilterEnabled?:boolean; timeActivityDirectoryEnabled?:boolean; timeChangeRetryEnabled?:boolean; timePeriodLockEnabled?:boolean; timeApprovalEnabled?:boolean; timeApprovalQueueEnabled?:boolean; estimateEnabled?: boolean; acknowledgementEnabled?:boolean; acknowledgementAutoDueEnabled?:boolean; acknowledgementHistoryEnabled?:boolean; statusRepairEnabled?:boolean; returnEnabled?:boolean; returnHandoffDetailsEnabled?:boolean; transferEnabled?:boolean; defectVerificationEnabled?: boolean; testReferencesEnabled?:boolean; targetVersionEnabled?: boolean; milestoneEnabled?:boolean; iterationEnabled?: boolean; hierarchyEnabled?: boolean; dependencyEnabled?:boolean; childInitialPlanEnabled?:boolean; childInitialPriorityEnabled?:boolean; childReceiptEnabled?:boolean; returnToPersonalTime?:boolean; standaloneInitialPlanEnabled?:boolean; standaloneInitialPriorityEnabled?:boolean; publicNumberEnabled?: boolean; codeReferenceEnabled?: boolean; repositoryCatalogEnabled?:boolean; repositorySearchEnabled?:boolean; repositoryHistoryEnabled?:boolean; referenceMarkerEnabled?:boolean; pipelineEnabled?:boolean; attachmentsEnabled?: boolean; resumeReasonEnabled?:boolean; statusRetryEnabled?:boolean; workflowConfigurationEnabled?:boolean; compact?: boolean; active?: boolean; plannedListEnabled?:boolean; exportEnabled?:boolean; priorityFilterEnabled?:boolean; dueDateFilterEnabled?:boolean }>()
const msgFlowOrigin=(import.meta.env.VITE_MSGFLOW_ORIGIN as string | undefined) ?? ''
function discussionUrl(id:string):string | undefined {
  if(!msgFlowOrigin || !props.selection || props.msgFlowSourceEnabled) return
  try { return discussionLink(msgFlowOrigin,props.selection.project,id) } catch { return }
}
const bulkSelected=ref<string[]>([]),bulkDirty=ref(false)
const createOpen = ref(false)
const treeView=ref<InstanceType<typeof RequirementTree>|null>(null);const viewMode=ref<'list'|'tree'>('list');const treeNeedsRefresh=ref(false);let treeEphemeralId:string|null=null
const expandedActionsId = ref<string | null>(null)
let detailOpener: HTMLElement | null = null
const shareLink=ref(''),shareLinkItem=ref(''),shareFailed=ref(false)
async function shareWorkItem(id:string):Promise<void>{if(!props.selection)return;shareLink.value='';shareLinkItem.value=JSON.stringify([props.selection.tenant,props.selection.project,id]);shareFailed.value=false;try{shareLink.value=workItemLink(`${window.location.origin}${window.location.pathname}`,props.selection.tenant,props.selection.project,id);await navigator.clipboard.writeText(shareLink.value);notice.value='工作项链接已复制。'}catch{shareFailed.value=!!shareLink.value;notice.value=shareLink.value?'请复制显示的工作项链接。':'工作项链接暂不可用。'}}
function focusDetailClose(): void { document.querySelector<HTMLButtonElement>('.detail-panel .detail-close')?.focus() }
function closeActionsOnEscape(event:KeyboardEvent):void{const container=(event.currentTarget as HTMLElement).parentElement;expandedActionsId.value=null;void nextTick(()=>container?.querySelector<HTMLButtonElement>('button[aria-expanded]')?.focus())}
const emit = defineEmits<{ 'session-expired': []; 'login-requested': []; 'open-test-execution':[entry:{caseId:string;executionId:string;defectId:string}]; 'open-requirement':[entry:{id:string;version:number;title:string}]; 'detail-closed':[]; 'project-time-closed':[] }>()
type Status = 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'
type ItemType = 'TASK' | 'DEFECT'
type Item = { id: { value: string }; title: string; status: Status; version: number; type?: ItemType; assigneeIssuer?: string | null; assigneeSubject?: string | null }
type ItemPage = { items: Item[]; nextCursor: string | null }
type PlannedPage = {items:{item:Item;priority:Priority;startDate:string|null;dueDate:string|null;severity?:Severity|null}[];nextCursor:string|null}
type Event = { version: number; from: Status; to: Status; actorSubject: string; occurredAt: string; reason?: string | null }
type AssignmentEvent = { version: number; oldSubject: string | null; newSubject: string | null; actorSubject: string; occurredAt: string }
type RequirementChoice = { id: string; version: number; title: string }
type RequirementComparisonVersion = RequirementChoice & {description:string}
type RequirementLink = { requirementId: string; requirementVersion: number; title?: string }
type LinkEvent = { version: number; oldRequirementId: string | null; oldRequirementVersion: number | null; newRequirementId: string | null; newRequirementVersion: number | null; actorSubject: string; occurredAt: string }
type Details = { description: string; reproduction: string; expected: string; actual: string }
type DetailView = { version: number; details: Details }
type DetailEvent = { version: number; previous: Details; current: Details; actorSubject: string; occurredAt: string }
type Severity = 'CRITICAL' | 'MAJOR' | 'NORMAL' | 'MINOR'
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
type ItemFilters = { type: 'ALL' | ItemType; priority: 'ALL' | Priority; status: 'ALL' | 'UNFINISHED' | Status; issuer: string; subject: string; keyword: string; iteration: string; dueFrom: string; dueTo: string; unassigned?: boolean; customFieldId?:string; customFieldValue?:string; customFieldEmpty?:boolean; severity?:'ALL'|'UNSET'|Severity }
type ProjectMember = { issuer: string; subject: string; displayName?:string|null }
type MemberSearchKind='filter'|'assignment'|'new'
const memberPages=reactive<Record<MemberSearchKind,{query:string;cursor:string|null;done:boolean}>>({filter:{query:'',cursor:null,done:false},assignment:{query:'',cursor:null,done:false},new:{query:'',cursor:null,done:false}})
function resetMemberPage(kind:MemberSearchKind,query:string):void{memberPages[kind]={query:query.trim(),cursor:null,done:false}}
const newSeverity=ref<Severity|''>('');watch(itemType,type=>{if(type!=='DEFECT' && !requestId.value)newSeverity.value=''})
const newPriority=ref<Priority>('NORMAL');const newAssignee=ref<ProjectMember|null>(null),newStart=ref(''),newDue=ref(''),newMemberQuery=ref(''),newMembers=ref<ProjectMember[]|null>(null),newMembersIncomplete=ref(false),choosingNewMember=ref(false),createPlanned=ref<boolean|null>(null)
const iterationFilter=ref(''); const iterationFallback=ref<{id:string;name:string}|null>(null); const iterationChoices=ref<{id:string;name:string}[]|null>(null); const iterationChoiceCursor=ref<string|null>(null); const iterationLoading=ref(false)
type CustomFilterField={id:string;name:string;type:'TEXT'|'NUMBER'|'DATE'|'BOOLEAN'|'SELECT';enabled:boolean;options?:string[]}
const customExportOpen=ref(false),customExportFields=ref<string[]>([])
const customFieldId=ref(''),customFieldValue=ref(''),customFieldEmpty=ref(false),customFilterFields=ref<CustomFilterField[]|null>(null),customFieldsLoading=ref(false),customFieldsError=ref('')
const selectedCustomFilterField=computed(()=>customFilterFields.value?.find(field=>field.id===customFieldId.value))
let customFieldsGeneration=0
watch(()=>[props.accessToken,props.selection?.tenant,props.selection?.project],()=>{customFieldsGeneration++;customExportOpen.value=false;customExportFields.value=[];customFieldId.value='';customFieldValue.value='';customFieldEmpty.value=false;customFilterFields.value=null;customFieldsLoading.value=false;customFieldsError.value=''})
watch(()=>props.active,(active,previous)=>{if(active && previous===false){customFieldsGeneration++;customFilterFields.value=null;customFieldsLoading.value=false;customFieldsError.value='';if(customFieldId.value)void loadCustomFilterFields()}})
async function loadCustomFilterFields():Promise<void>{
 if((!props.customFieldFilterEnabled && !props.customFieldExportEnabled) || !canQuery.value || customFieldsLoading.value || customFilterFields.value)return
 const seq=customFieldsGeneration,token=props.accessToken,url=path.value;customFieldsLoading.value=true;customFieldsError.value=''
 try{const rows=await workflowRequest<CustomFilterField[]>(token,`${url.slice(0,-'/work-items'.length)}/work-item-custom-fields`);if(seq!==customFieldsGeneration)return;if(!Array.isArray(rows))throw Error('invalid fields');customFilterFields.value=rows}
 catch(e){if(seq!==customFieldsGeneration)return;if(e instanceof WorkflowError && [401,403].includes(e.status))failed(e);else customFieldsError.value='字段列表加载失败。'}finally{if(seq===customFieldsGeneration)customFieldsLoading.value=false}
}
const priorityFilter=ref<'ALL'|Priority>('ALL'); const severityFilter=ref<'ALL'|'UNSET'|Severity>('ALL'); const severityCache=ref<Record<string,Severity|null>>({});
const severityLabels:Record<Severity,string>={CRITICAL:'致命',MAJOR:'严重',NORMAL:'一般',MINOR:'轻微'}
const dueFromFilter=ref(''); const dueToFilter=ref('')
const statusFilter = ref<'ALL' | 'UNFINISHED' | Status>('ALL'); const issuerFilter = ref(''); const subjectFilter = ref(''); const keywordFilter = ref(''); const unassignedFilter = ref(false)
const appliedCriteria = ref<ItemFilters>({ type: 'ALL', priority: 'ALL', status: 'ALL', issuer: '', subject: '', keyword: '', iteration: '', dueFrom: '', dueTo: '' })
const memberQuery = ref(''); const memberChoices = ref<ProjectMember[] | null>(null); const membersIncomplete = ref(false)
const selectedFilterMember=ref<ProjectMember|null>(null),selectedFilterText=ref('')
const selectedFilterLabel=computed(()=>{const member=selectedFilterMember.value;if(member && member.issuer===issuerFilter.value.trim() && member.subject===subjectFilter.value.trim())return selectedFilterText.value;return issuerFilter.value.trim()==='https://devflow.local.invalid'?'成员名称不可用':subjectFilter.value.trim()})
function filterMemberLabel(member:ProjectMember):string{return memberLabel(member,memberChoices.value)}
const newAssigneeLabel=ref('')
function chooseNewAssignee(member:ProjectMember):void{newAssigneeLabel.value=memberLabel(member,newMembers.value);newAssignee.value=member;choosingNewMember.value=false}
watch(()=>[props.accessToken,tenant.value,project.value],()=>{selectedFilterMember.value=null})
const assignmentMemberQuery = ref(''); const assignmentMemberChoices = ref<ProjectMember[] | null>(null); const assignmentMembersIncomplete = ref(false)
watch(memberQuery,()=>{memberChoices.value=null;membersIncomplete.value=false},{flush:'sync'})
watch(assignmentMemberQuery,()=>{assignmentMemberChoices.value=null;assignmentMembersIncomplete.value=false},{flush:'sync'})
watch(newMemberQuery,()=>{newMembers.value=null;newMembersIncomplete.value=false},{flush:'sync'})
const selectedAssignment = ref<{member:ProjectMember;label:string}|null>(null)
const selectedAssignmentLabel = computed(() => {
 const selected=selectedAssignment.value
 return selected && selected.member.issuer===assigneeIssuer.value.trim() && selected.member.subject===assigneeSubject.value.trim() ? selected.label : ''
})
const blockingId = ref<string | null>(null); const blockReason = ref(''); const blockMode=ref<'block'|'resume'|'reopen'>('block'); const statusPending=ref<{expectedVersion:number;status:Status;reason?:string;requestId:string}|null>(null);const statusUncertain=ref(false)
const filtersPending = computed(() => (!props.customFieldFilterEnabled && !!appliedCriteria.value.customFieldId) || (props.customFieldFilterEnabled && (customFieldId.value !== (appliedCriteria.value.customFieldId??'') || (customFieldEmpty.value? '':customFieldValue.value.trim()) !== (appliedCriteria.value.customFieldValue??'') || (!!customFieldId.value && customFieldEmpty.value) !== !!appliedCriteria.value.customFieldEmpty)) || severityFilter.value !== (appliedCriteria.value.severity??'ALL') || unassignedFilter.value !== !!appliedCriteria.value.unassigned || dueFromFilter.value !== appliedCriteria.value.dueFrom || dueToFilter.value !== appliedCriteria.value.dueTo || priorityFilter.value !== appliedCriteria.value.priority || statusFilter.value !== appliedCriteria.value.status || issuerFilter.value.trim() !== appliedCriteria.value.issuer || subjectFilter.value.trim() !== appliedCriteria.value.subject || keywordFilter.value.trim() !== appliedCriteria.value.keyword || iterationFilter.value !== appliedCriteria.value.iteration || typeFilter.value !== appliedCriteria.value.type)
const requestId = ref<string | null>(null)
const createUncertain=ref(false),createStorageWarning=ref(false),createRestored=ref(false),createRecoveryBlocked=ref(false)
const items = ref<Item[] | null>(null)
const localNames=ref<Record<string,string>>({});let localNamesGeneration=0
watch([()=>props.localNamesEnabled,()=>props.accessToken,()=>props.selection?.tenant,()=>props.selection?.project,()=>JSON.stringify((items.value??[]).filter(item=>item.assigneeIssuer==='https://devflow.local.invalid' && item.assigneeSubject).map(item=>item.assigneeSubject))],async()=>{
 const current=++localNamesGeneration,selection=props.selection,token=props.accessToken;localNames.value={};
 if(!props.localNamesEnabled||!selection||!token)return
 const ids=[...new Set((items.value??[]).filter(item=>item.assigneeIssuer==='https://devflow.local.invalid' && item.assigneeSubject).map(item=>item.assigneeSubject!))]
 if(!ids.length)return
 try{const results:Record<string,string>[]=[];for(let i=0;i<ids.length;i+=100)results.push(await workflowRequest<Record<string,string>>(token,`/api/v1/tenants/${encodeURIComponent(selection.tenant)}/projects/${encodeURIComponent(selection.project)}/members/local-names`,'POST',{ids:ids.slice(i,i+100)}));if(current===localNamesGeneration)localNames.value=Object.assign({},...results)}catch{if(current===localNamesGeneration)localNames.value={}}
})
function assigneeName(item:Item):string {return item.assigneeIssuer==='https://devflow.local.invalid' && item.assigneeSubject ? localNames.value[item.assigneeSubject] || item.assigneeSubject : item.assigneeSubject || '未分派'}
const {numbers: listNumbers,unavailable: numbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>(items.value??[]).map(item=>item.id.value),resource:'work-items',denied:status=>failed(new WorkflowError(status))})
const itemCursor = ref<string | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const historyId = ref<string | null>(null)
const events = ref<Event[]>([])
const assigningId = ref<string | null>(null); const assigneeIssuer = ref(''); const assigneeSubject = ref('')
const assignmentHistoryId = ref<string | null>(null); const assignmentEvents = ref<AssignmentEvent[]>([])
const linkingId = ref<string | null>(null); const requirementChoices = ref<RequirementChoice[]>([]); const chosenRequirement = ref('')
const {numbers: requirementChoiceNumbers,unavailable: requirementChoiceNumbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled && !!linkingId.value,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>requirementChoices.value.map(item=>item.id),resource:'requirements',denied:status=>failed(new WorkflowError(status))})
const requirementChoiceCursor = ref<string | null>(null)
const requirementKeyword = ref(''); const appliedRequirementKeyword = ref('')
const linkUpgrade=ref<{itemId:string;target:RequirementChoice;expectedVersion:number;uncertain:boolean}|null>(null)
const links = ref<Record<string, RequirementLink | null>>({}); const latestRequirements=ref<Record<string,RequirementChoice|'unavailable'>>({}); const linkHistoryId = ref<string | null>(null); const linkEvents = ref<LinkEvent[]>([])
let autoRequirementGeneration=0
const autoRequirementItem=ref<string|null>(null)
function cancelAutoRequirement():void{autoRequirementGeneration++;autoRequirementItem.value=null}
watch(()=>props.active,active=>{if(!active)cancelAutoRequirement()},{flush:'sync'})
const requirementComparison=ref<{itemId:string;before:RequirementComparisonVersion;after:RequirementComparisonVersion}|null>(null)
const criteriaComparison=ref<{before:string;after:string}|null>(null),criteriaComparisonBusy=ref(false),criteriaComparisonError=ref('');let criteriaComparisonGeneration=0
watch(requirementComparison,()=>{criteriaComparisonGeneration++;criteriaComparison.value=null;criteriaComparisonBusy.value=false;criteriaComparisonError.value=''},{flush:'sync'})
watch(()=>props.requirementCriteriaEnabled,enabled=>{if(!enabled){criteriaComparisonGeneration++;criteriaComparison.value=null;criteriaComparisonBusy.value=false;criteriaComparisonError.value=''}else{const item=items.value?.find(row=>row.id.value===requirementComparison.value?.itemId);if(item)void loadRequirementCriteriaComparison(item)}})
const detailsId = ref<string | null>(null); const detailVersion = ref(0); const originalDetails = ref<Details | null>(null); const editDetails = ref<Details | null>(null)
const detailHistoryId = ref<string | null>(null); const detailEvents = ref<DetailEvent[]>([])
const detailConflict = ref(false); const latestDetails = ref<DetailView | null>(null)
const detailsDirty = computed(() => !!editDetails.value && !!originalDetails.value && JSON.stringify(editDetails.value) !== JSON.stringify(originalDetails.value))
const planId = ref<string | null>(null); const planReturnDetailId=ref<string|null>(null); const planVersion = ref(0); const originalPlan = ref<PlanForm | null>(null); const editPlan = ref<PlanForm | null>(null)
const planHistoryId = ref<string | null>(null); const planEvents = ref<PlanEvent[]>([]); const planCache = ref<Record<string, PlanView['plan']>>({})
const acknowledgementRefreshRequired = ref(false)
const acknowledgementEstimateRefresh = ref(0)
const acknowledgedPlan = ref<{id:string;dueDate:string|null}|null>(null)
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
type WorkflowEdge={from:Status;to:Status}
const workflowRules=ref<Partial<Record<ItemType,WorkflowEdge[]>>>({});const workflowError=ref(false);const workflowLoading=ref(false);let workflowGeneration=0
async function loadWorkflowRules():Promise<void>{
 const serial=++workflowGeneration;workflowRules.value={};workflowError.value=false
 if(!props.workflowConfigurationEnabled||!props.active||!props.accessToken||!tenant.value.trim()||!project.value.trim()){workflowLoading.value=false;return}
 workflowLoading.value=true;const token=props.accessToken;const base=`/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/work-item-workflows`
 try{const [task,defect]=await Promise.all(['TASK','DEFECT'].map(type=>workflowRequest<{edges:WorkflowEdge[]}>(token,`${base}/${type}`)));if(serial!==workflowGeneration)return;if(!Array.isArray(task?.edges)||!Array.isArray(defect?.edges))throw new Error('invalid workflow');workflowRules.value={TASK:task.edges,DEFECT:defect.edges}}
 catch(cause){if(serial!==workflowGeneration)return;workflowError.value=true;if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause)}
 finally{if(serial===workflowGeneration)workflowLoading.value=false}
}
watch(()=>[props.workflowConfigurationEnabled,props.active,props.accessToken,tenant.value,project.value],()=>{void loadWorkflowRules()},{immediate:true})
function allowed(item:Item,to:Status):boolean{if(!props.workflowConfigurationEnabled)return true;const type=item.type;if(type!=='TASK'&&type!=='DEFECT')return false;return !!workflowRules.value[type]?.some(edge=>edge.from===item.status&&edge.to===to)}
const customFieldsDirty=ref(false),customFieldsDraft=ref<string|null>(null),severityDirty=ref(false)
const attachmentDirty=ref(false);const attachmentDraft=ref<string|null>(null);const attachmentView=ref<InstanceType<typeof WorkItemAttachments>|null>(null)
const hierarchyDirty = ref(false); const hierarchyDraft = ref<string | null>(null)
const codeDirty = ref(false); const codeDraft = ref<string | null>(null)
const versionLinkDirty = ref(false), milestoneLinkDirty = ref(false)
const targetVersionDirty = computed(()=>versionLinkDirty.value || milestoneLinkDirty.value)
const targetVersionDraft = ref<string | null>(null), milestoneDraft = ref<string | null>(null)
const iterationDirty = ref(false)
const iterationDraft = ref<string | null>(null)
const iterationChanged = ref(false)
type QuickStatusRequest = {expectedVersion:number; status:Status; requestId:string; reason?:string}
type QuickStatusPending = {itemId:string; request:QuickStatusRequest; verifierReopen?:boolean}
const quickPending = ref<QuickStatusPending | null>(null)
function quickStatusStorageKey(token:string):string|null{const id=recoveryIdentity(token);return id && tenant.value.trim() && project.value.trim() ? `devflow.quick-status.v1:${JSON.stringify([id.issuer,id.subject,tenant.value.trim(),project.value.trim()])}` : null}
function storeQuickStatus(token:string,pending:QuickStatusPending):void {
  const key=quickStatusStorageKey(token);if(!key)return
  try { sessionStorage.setItem(key,JSON.stringify(pending)) } catch { /* Current-page retry remains available. */ }
}
function clearQuickStatus(token:string,requestId:string):void {
  const key=quickStatusStorageKey(token);if(!key)return
  try { const current=JSON.parse(sessionStorage.getItem(key) ?? 'null');if(current?.request?.requestId===requestId)sessionStorage.removeItem(key) } catch { /* Storage can be unavailable. */ }
}
function restoreQuickStatus(token:string):void {
  if(!props.statusRetryEnabled || (!canUpdate.value && !canVerify.value) || quickPending.value)return
  const key=quickStatusStorageKey(token);if(!key)return
  try {
    const value=JSON.parse(sessionStorage.getItem(key) ?? 'null') as QuickStatusPending | null
    if(!value || typeof value.itemId!=='string' || !value.itemId || value.itemId.length>255 || !Number.isSafeInteger(value.request?.expectedVersion) || value.request.expectedVersion<0 || !['IN_PROGRESS','DONE','BLOCKED'].includes(value.request.status) || (value.request.reason !== undefined && (typeof value.request.reason !== 'string' || !value.request.reason.trim() || value.request.reason.length>1000)) || (value.request.status==='BLOCKED' && !value.request.reason) || typeof value.request.requestId!=='string' || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.request.requestId))return
    if(!canUpdate.value && !(canVerify.value && value.verifierReopen===true && value.request.status==='IN_PROGRESS'))return
    quickPending.value={itemId:value.itemId,request:{expectedVersion:value.request.expectedVersion,status:value.request.status,requestId:value.request.requestId,...(value.request.reason === undefined ? {} : {reason:value.request.reason})},...(value.verifierReopen===true?{verifierReopen:true}:{})}
  } catch { /* Ignore malformed or unavailable storage. */ }
}
const canQuery = computed(() => !acknowledgementRefreshRequired.value && !bulkDirty.value && !createRecoveryBlocked.value && !linkUpgrade.value && !quickPending.value && !severityDirty.value && !customFieldsDirty.value && !attachmentDirty.value && !hierarchyDirty.value && !codeDirty.value && !targetVersionDirty.value && !iterationDirty.value && !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value && !reauthenticationRequired.value)
const canCreate = computed(() => !props.selection?.permissions || props.selection.permissions.includes('CREATE_WORK_ITEM'))
const canUpdate = computed(() => !acknowledgementRefreshRequired.value && (!props.selection?.permissions || props.selection.permissions.includes('UPDATE_WORK_ITEM')))
const canVerify = computed(() => !acknowledgementRefreshRequired.value && !!props.selection?.permissions?.includes('VERIFY_DEFECT'))
function canChangeStatus(item:Item):boolean{const identity=recoveryIdentity(props.accessToken);return canUpdate.value || !!(canVerify.value && identity && item.type==='DEFECT' && item.status==='DONE' && item.assigneeIssuer===identity.issuer && item.assigneeSubject===identity.subject)}
const canRetryQuickStatus=computed(()=>canUpdate.value || !!(canVerify.value && quickPending.value?.verifierReopen))
type PendingCreate={id:string;title:string;type:ItemType;planned:boolean;assignee:ProjectMember|null;startDate:string;dueDate:string;priority?:Priority;severity?:Severity}
function createStorageKey(token:string):string|null{const id=recoveryIdentity(token);return id && tenant.value.trim() && project.value.trim() ? `devflow:work-item-create:${JSON.stringify([id.issuer,id.subject,tenant.value.trim(),project.value.trim()])}` : null}
function persistCreate(key:string|null,value:PendingCreate):void { try {if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));createStorageWarning.value=false}catch{createStorageWarning.value=true} }
function clearStoredCreate(key:string|null,id:string):void {try{if(!key)return;const value=JSON.parse(sessionStorage.getItem(key) ?? 'null');if(value?.id===id)sessionStorage.removeItem(key)}catch{/* Preserve the current-page state if storage is unavailable. */}}
async function restoreCreate():Promise<void> {
 if(busy.value || !props.active || !props.accessToken || !props.selection || props.selection.tenant!==tenant.value || props.selection.project!==project.value || requestId.value || title.value.trim())return
 const key=createStorageKey(props.accessToken);if(!key)return
 try {
  const value=JSON.parse(sessionStorage.getItem(key) ?? 'null') as PendingCreate|null
  if(!value || typeof value.id!=='string' || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.id) || typeof value.title!=='string' || !value.title.trim() || value.title.length>255 || !['TASK','DEFECT'].includes(value.type) || typeof value.planned!=='boolean' || typeof value.startDate!=='string' || typeof value.dueDate!=='string' || (value.startDate!=='' && !validDueDate(value.startDate)) || (value.dueDate!=='' && !validDueDate(value.dueDate)) || (value.startDate && value.dueDate && value.startDate>value.dueDate) || (value.assignee!==null && (typeof value.assignee?.issuer!=='string' || !value.assignee.issuer || value.assignee.issuer.length>255 || typeof value.assignee.subject!=='string' || !value.assignee.subject || value.assignee.subject.length>255)) || (value.priority!==undefined && !['LOW','NORMAL','HIGH','URGENT'].includes(value.priority)) || (value.severity!==undefined && (!['CRITICAL','MAJOR','NORMAL','MINOR'].includes(value.severity) || value.type!=='DEFECT')) || (!value.planned && (value.assignee || value.startDate || value.dueDate || (value.priority && value.priority!=='NORMAL'))))return
  const isCurrent=captureRequestScope(),token=props.accessToken,base=path.value.slice(0,-'/work-items'.length);busy.value=true;createRecoveryBlocked.value=true
  try {
   const permissions=await workflowRequest<string[]>(token,`${base}/my-permissions`)
   if(!isCurrent())return
   if(!Array.isArray(permissions) || !permissions.includes('VIEW') || (props.selection?.permissions && !props.selection.permissions.includes('VIEW')) || !permissions.includes('CREATE_WORK_ITEM') || (value.planned && !permissions.includes('UPDATE_WORK_ITEM')) || !canCreate.value || (value.planned && !canUpdate.value)){error.value='项目权限已变化，暂无法恢复创建请求。';return}
   requestId.value=value.id;title.value=value.title;itemType.value=value.type;createPlanned.value=value.planned;newAssigneeLabel.value='';newAssignee.value=value.assignee;newStart.value=value.startDate;newDue.value=value.dueDate;newPriority.value=value.priority ?? 'NORMAL';newSeverity.value=value.severity??'';createUncertain.value=true;createRestored.value=true;createOpen.value=true;createRecoveryBlocked.value=false;error.value=''
  }catch(cause){if(isCurrent()){if(cause instanceof WorkflowError && cause.status===401)emit('session-expired');else error.value=cause instanceof WorkflowError && cause.status===403?'项目权限已变化，暂无法恢复创建请求。':'暂时无法核对项目权限，请重试。'}}finally{if(isCurrent())busy.value=false}
 }catch{/* Ignore malformed storage. */}
}

const timeItem = ref<Item | null>(null); const projectTimeOpen = ref(false); const initialProjectTimeRange=ref<{from:string;to:string;activity?:string;activeOnly?:boolean;actorIssuer?:string;actorSubject?:string;workItemId?:string}|null>(null); const projectTimeEpoch=ref(0); const timeDirty = ref(false); const timeDraft = ref<string | null>(null)
const initialTimeEdit = ref<PersonalTimeEdit | null>(null)
const initialRegistrationDate=ref<string|null>(null)
const timePanel=ref<InstanceType<typeof TimeEntryPanel>|InstanceType<typeof TimeEntryPanel>[]|null>(null);const timeFocusPending=ref(false)
watch(()=>[props.active,timeItem.value?.id.value],()=>{if(!props.active || !timeFocusPending.value || !timeItem.value)return;void nextTick(()=>{if(!props.active || !timeFocusPending.value)return;const panel=Array.isArray(timePanel.value)?timePanel.value[0]:timePanel.value;const field=(panel?.$el as HTMLElement | undefined)?.querySelector<HTMLInputElement>('[aria-label="工作日期"]');if(field){field.scrollIntoView?.({block:'nearest'});field.focus();timeFocusPending.value=false}})},{flush:'post'})
const estimateDirty = ref(false); const estimateDraft = ref<string | null>(null)
const verificationDirty = ref(false); const verificationDraft = ref<string | null>(null)
const returnDirty=ref(false);const returnDraft=ref<string|null>(null);const acknowledgementRefreshKey=ref(0);const acknowledgementPending=ref(false)
const handoffId = ref<string | null>(null); const handoffDirty = ref(false); const handoffDraft = ref<string | null>(null)
const filteredItems = computed(() => items.value?.filter(item => item.id.value===planId.value || item.id.value===detailsId.value || ((appliedCriteria.value.type === 'ALL' || (item.type ?? 'TASK') === appliedCriteria.value.type) && (!appliedCriteria.value.unassigned || (!item.assigneeIssuer && !item.assigneeSubject)))) ?? [])
const externalTasksChanged = ref(false),customFilterChanged=ref(false)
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
function customFieldSaved(fieldId:string):void {
  if(appliedCriteria.value.customFieldId===fieldId){customFilterChanged.value=true;notifyExternalTasks({tenant:tenant.value.trim(),project:project.value.trim()})}
}
function estimateChanged(result: { id: { value: string }; version: number }): void {
  items.value = items.value?.map(item => item.id.value === result.id.value ? { ...item, ...result } : item) ?? null
  if (detailsId.value === result.id.value && !detailsDirty.value) detailVersion.value = result.version
  if (planId.value === result.id.value && !planDirty.value) planVersion.value = result.version
}
async function refreshAfterAcknowledgement(item:Item):Promise<void>{
 if(busy.value || detailsId.value!==item.id.value)return
 acknowledgementRefreshRequired.value=true;busy.value=true;error.value='';const current=captureRequestScope(),token=props.accessToken,base=`${path.value}/${encodeURIComponent(item.id.value)}`,planOpen=planId.value===item.id.value
 try{
  const [updated,details,plan]=await Promise.all([workflowRequest<Item>(token,base),workflowRequest<DetailView>(token,`${base}/details`),workflowRequest<PlanView>(token,`${base}/plan`)])
  if(!current() || detailsId.value!==item.id.value)return
  if(updated?.id?.value!==item.id.value || !Number.isSafeInteger(updated.version) || updated.version<1 || details?.version!==updated.version || !details.details || plan?.version!==updated.version || !plan.plan || (plan.plan.dueDate!==null && !validDueDate(plan.plan.dueDate)))throw Error('inconsistent work item version')
  items.value=items.value?.map(row=>row.id.value===item.id.value?updated:row)??null;detailVersion.value=updated.version;originalDetails.value={...details.details};editDetails.value={...details.details};detailConflict.value=false;latestDetails.value=null
  planCache.value={...planCache.value,[item.id.value]:plan.plan};acknowledgedPlan.value={id:item.id.value,dueDate:plan.plan.dueDate}
  if(planOpen){planVersion.value=plan.version;originalPlan.value={title:plan.plan.title,priority:plan.plan.priority,startDate:plan.plan.startDate??'',dueDate:plan.plan.dueDate??''};editPlan.value={...originalPlan.value};planConflict.value=false;latestPlan.value=null}
  acknowledgementRefreshRequired.value=false;acknowledgementEstimateRefresh.value++
 }catch(cause){if(current() && detailsId.value===item.id.value && cause instanceof WorkflowError && [401,403].includes(cause.status)){acknowledgementRefreshRequired.value=false;failed(cause)}}finally{if(current())busy.value=false}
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
function canSwitchProject(): boolean { return !bulkDirty.value && !linkUpgrade.value && !quickPending.value && !severityDirty.value && !customFieldsDirty.value && !attachmentDirty.value && !hierarchyDirty.value && !codeDirty.value && !targetVersionDirty.value && !iterationDirty.value && !busy.value && !requestId.value && !title.value.trim() && !newSeverity.value && !newAssignee.value && !newStart.value && !newDue.value && newPriority.value==='NORMAL' && !assigningId.value && !linkingId.value && !blockingId.value && !detailsDirty.value && !planDirty.value && !commentDirty.value && !timeDirty.value && !estimateDirty.value && !verificationDirty.value && !handoffDirty.value && !returnDirty.value && !acknowledgementPending.value }
const detailSwitchBlocked=computed(()=>!!linkUpgrade.value || !!quickPending.value || severityDirty.value || customFieldsDirty.value || attachmentDirty.value || hierarchyDirty.value || codeDirty.value || targetVersionDirty.value || iterationDirty.value || detailsDirty.value || planDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value)
const createBlocked = computed(() => customFieldsDirty.value || !!quickPending.value || !!assigningId.value || !!linkingId.value || !!blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value)
async function openAssigned(id: string, timeEdit?: PersonalTimeEdit, timeRegistration=false, fromPersonalTime=false, isCurrentExternal:()=>boolean=()=>true, registrationDate?:string, submitVerification=false, reviewDefect=false): Promise<boolean> {
  lastOpenDenied = false
  if (!canSwitchProject()) { error.value = '当前内容尚未保存，请先处理后再打开工作项。'; return false }
  if (!canQuery.value || !id) return false
  const scopeCurrent=captureRequestScope(),isCurrent=()=>scopeCurrent() && isCurrentExternal()
  const token = props.accessToken; const requestPath = path.value
  busy.value = true; error.value = ''
  try {
    const item = await workflowRequest<Item>(token, `${requestPath}/${encodeURIComponent(id)}`)
    if (!isCurrent() || props.accessToken !== token || path.value !== requestPath) return false
    detailsId.value = null
    busy.value = false; await openDetails(item,undefined,isCurrentExternal); if(!isCurrent())return false
    if (detailsId.value === id) {
      if (viewMode.value==='tree') {
        if (treeEphemeralId) items.value = items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null
        treeEphemeralId = items.value?.some(entry=>entry.id.value===id) ? null : id
        items.value = [...(items.value ?? []).filter(entry=>entry.id.value!==id),item]
      } else {
        typeFilter.value = 'ALL'; priorityFilter.value = 'ALL'; severityFilter.value='ALL'; dueFromFilter.value = ''; dueToFilter.value = ''; statusFilter.value = 'ALL'; issuerFilter.value = ''; subjectFilter.value = ''; unassignedFilter.value = false; keywordFilter.value = ''; iterationFilter.value = ''; customFieldId.value='';customFieldValue.value='';customFieldEmpty.value=false
        appliedFilter.value = 'ALL'; appliedCriteria.value = { type: 'ALL', priority: 'ALL', status: 'ALL', issuer: '', subject: '', keyword: '', iteration: '', dueFrom: '', dueTo: '' }
        items.value = [item]; itemCursor.value = null
      }
      if (props.timeEnabled && props.selection?.permissions?.includes('LOG_TIME') && ((timeEdit && timeEdit.entry.workItemId.value === id) || timeRegistration)) { initialTimeEdit.value = timeEdit ?? null; initialRegistrationDate.value=timeRegistration?registrationDate??null:null; timeFocusPending.value=timeRegistration; timeItem.value = item }
      if(submitVerification && props.defectVerificationEnabled && canUpdate.value && item.type==='DEFECT' && item.status==='IN_PROGRESS') handoffId.value=item.id.value
      notice.value = (submitVerification && handoffId.value!==item.id.value) || (reviewDefect && (!props.defectVerificationEnabled || !props.selection?.permissions?.includes('VERIFY_DEFECT') || item.type!=='DEFECT' || item.status!=='READY_FOR_TEST')) ? '缺陷状态或权限已变化，请核对后处理。' : timeRegistration ? (fromPersonalTime ? '关闭后返回我的工时。' : '关闭后返回工作台。') : ''; if(!props.active)refreshOnReturn=false; return true
    }
    if(treeEphemeralId){items.value=items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null;treeEphemeralId=null}
    return false
  } catch (cause) { if (isCurrent() && props.accessToken === token && path.value === requestPath) failed(cause); return false } finally { if(scopeCurrent())busy.value = false }
}
const timeReturnRange=ref<{from:string;to:string;activity?:string;activeOnly?:boolean;actorIssuer?:string;actorSubject?:string;workItemId?:string}|null>(null)
async function openTimeWorkItem(id:string,range:NonNullable<typeof timeReturnRange.value>):Promise<void>{if(!canSwitchProject())return;if(await openAssigned(id)){projectTimeOpen.value=false;timeItem.value=null;timeReturnRange.value=range}}
function openProjectTime(range:{from:string;to:string;activity?:string;activeOnly?:boolean;actorIssuer?:string;actorSubject?:string;workItemId?:string}):boolean {
  if(!canSwitchProject() || !props.timeEnabled || !props.selection?.permissions?.includes('VIEW_PROJECT_TIME'))return false
  closeDetails(false);timeItem.value=null;initialProjectTimeRange.value=range;projectTimeEpoch.value++;projectTimeOpen.value=true;return true
}
function closeTimePanel():void{const wasProject=projectTimeOpen.value;timeItem.value=null;initialRegistrationDate.value=null;projectTimeOpen.value=false;if(wasProject)emit('project-time-closed')}
function showSummary(type: 'ALL' | ItemType, status: 'ALL' | 'UNFINISHED' | Status, iteration?:{id:string;name:string}, unassigned=false, severity:'ALL'|'CRITICAL'|'MAJOR'|'NORMAL'|'MINOR'|'UNSET'='ALL'): boolean {
  if (!canSwitchProject() || !canQuery.value || (iteration && !props.iterationEnabled) || (severity!=='ALL' && (!props.severityEnabled || !props.plannedListEnabled || type!=='DEFECT'))) return false
  closeDetails(false); viewMode.value='list'; typeFilter.value=type; priorityFilter.value='ALL'; severityFilter.value=severity; dueFromFilter.value=''; dueToFilter.value=''; statusFilter.value=status; issuerFilter.value=''; subjectFilter.value=''; unassignedFilter.value=unassigned; keywordFilter.value='';customFieldId.value='';customFieldValue.value='';customFieldEmpty.value=false; iterationFallback.value=iteration ?? null; iterationFilter.value=iteration?.id ?? '';  memberQuery.value=''; memberChoices.value=null; membersIncomplete.value=false; items.value=null; itemCursor.value=null
  void refresh(); return true
}
function openCreate(type:ItemType='TASK'):boolean { if(!props.selection || !canCreate.value || !canSwitchProject())return false;closeDetails(false);viewMode.value='list';itemType.value=type;createOpen.value=true;return true }
function focusDefectReview():void { document.querySelector<HTMLTextAreaElement>('.detail-panel .defect-verification textarea[aria-label="复测说明"]:not(:disabled)')?.focus() }
defineExpose({ focusDefectReview, openPersonalPlan, canSwitchProject, isBulkRunning:()=>bulkDirty.value, notifyExternalTasks, openAssigned, showSummary, openProjectTime, openCreate, currentDetailId:()=>detailsId.value, wasOpenDenied: () => lastOpenDenied })
watch([tenant, project,()=>props.accessToken], () => { customFilterChanged.value=false; timeReturnRange.value=null; bulkSelected.value=[]; externalTaskGeneration++; externalTasksChanged.value = false; timeItem.value = null; projectTimeOpen.value = false })
watch([tenant, project], () => { timeReturnRange.value=null; bulkSelected.value=[]; if(createRecoveryBlocked.value){createRecoveryBlocked.value=false;busy.value=false;error.value=''} items.value = null; itemCursor.value = null; requirementChoices.value = []; requirementChoiceCursor.value = null; memberChoices.value = null; membersIncomplete.value = false; memberQuery.value = ''; commentsId.value = null; comments.value = []; commentCursor.value = null; historyId.value = null; assignmentHistoryId.value = null; links.value = {}; latestRequirements.value={}; linkUpgrade.value=null; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; planId.value = null; editPlan.value = null; originalPlan.value = null; planCache.value = {}; planHistoryId.value = null })
watch(() => props.selection, value => {
  if (!value) return
  if (!canSwitchProject()) { notice.value = '当前工作项尚未保存，项目未切换。'; return }
  timeItem.value = null
  tenant.value = value.tenant; project.value = value.project; notice.value = ''
}, { immediate: true })

function snapshotDraft(): Record<string, unknown> {
    const draft: Record<string, unknown> = {}
    if (planDirty.value && editPlan.value) draft.plan = { ...editPlan.value }
    if (detailsDirty.value && editDetails.value) draft.details = { ...editDetails.value }
    if (title.value.trim() || newAssignee.value || newStart.value || newDue.value || newPriority.value!=='NORMAL') draft.newWorkItem = { title: title.value, type: itemType.value, requestId: requestId.value, assignee: newAssignee.value, startDate: newStart.value || null, dueDate: newDue.value || null, priority:newPriority.value }
    if (assigningId.value) draft.assignment = { itemId: assigningId.value, issuer: assigneeIssuer.value, subject: assigneeSubject.value }
    if (linkingId.value) draft.requirementLink = { itemId: linkingId.value, selection: chosenRequirement.value }
    if (commentDirty.value) draft.comment = { itemId: commentsId.value, body: commentBody.value, requestId: commentRequestId.value }
    if (blockingId.value && blockReason.value.trim()) draft.block = { itemId: blockingId.value, reason: blockReason.value, action:blockMode.value, pending:statusPending.value }
    if (customFieldsDraft.value) draft.customField = JSON.parse(customFieldsDraft.value)
    if (timeDraft.value) draft.timeEntry = JSON.parse(timeDraft.value)
    if (estimateDraft.value) draft.estimate = JSON.parse(estimateDraft.value)
    if (verificationDraft.value) draft.verification = JSON.parse(verificationDraft.value)
    if (handoffDraft.value) draft.handoff = JSON.parse(handoffDraft.value)
    if (returnDraft.value) draft.workItemReturn = JSON.parse(returnDraft.value)
    if (targetVersionDraft.value) draft.targetVersion = JSON.parse(targetVersionDraft.value)
    if (milestoneDraft.value) draft.milestone = JSON.parse(milestoneDraft.value)
    if (iterationDraft.value) draft.iteration = JSON.parse(iterationDraft.value)
    if (hierarchyDraft.value) draft.workItemHierarchy = JSON.parse(hierarchyDraft.value)
    if (codeDraft.value) draft.codeReference = JSON.parse(codeDraft.value)
    const attachmentCopy=attachmentDraft.value ?? attachmentView.value?.draftSnapshot();if(attachmentCopy)draft.attachment=JSON.parse(attachmentCopy)
    return Object.keys(draft).length ? { tenant: tenant.value, project: project.value, detailsItemId: detailsDirty.value ? detailsId.value : null, planItemId: planDirty.value ? planId.value : null, ...draft } : draft
}
function customFieldsDenied(status:number,copy:string):void{if(copy)customFieldsDraft.value=copy;failed(new WorkflowError(status));customFieldsDraft.value=null}
function attachmentDenied(status:number,copy:string):void{if(copy)attachmentDraft.value=copy;failed(new WorkflowError(status));attachmentDraft.value=null}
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
function milestoneDenied(status: number, copy: string): void {
  if (copy) milestoneDraft.value = copy
  failed(new WorkflowError(status))
  milestoneDraft.value = null
}
function targetVersionDenied(status: number, copy: string): void {
  if (copy) targetVersionDraft.value = copy
  failed(new WorkflowError(status))
  targetVersionDraft.value = null
}
function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 403) lastOpenDenied = true
  if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) {
    requirementComparison.value=null;busy.value = false
    customFieldsGeneration++;customExportOpen.value=false;customExportFields.value=[];customFilterFields.value=null;customFieldsLoading.value=false;customFieldsError.value='';customFieldId.value='';customFieldValue.value='';customFieldEmpty.value=false
    queryScopeGeneration++
    const draft = snapshotDraft()
    if (Object.keys(draft).length) recoveredDraft.value = JSON.stringify(draft, null, 2)
    requirementChoices.value = []; requirementChoiceCursor.value = null
    iterationChoices.value = null; iterationChoiceCursor.value = null; iterationFilter.value = ''; iterationLoading.value = false; iterationChanged.value = false
    if (cause.status === 401 && !recoveredDraft.value) { emit('session-expired'); return }
    if (cause.status === 401) reauthenticationRequired.value = true
  }
  if (cause instanceof WorkflowError && cause.status === 403) { viewMode.value='list'; items.value = null; blockingId.value = null; blockReason.value = ''; statusPending.value=null;statusUncertain.value=false; memberChoices.value = null; historyId.value = null; events.value = []; assigningId.value = null; assignmentHistoryId.value = null; assignmentEvents.value = []; linkingId.value = null; links.value = {}; latestRequirements.value={}; linkUpgrade.value=null; linkHistoryId.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; planId.value = null; planCache.value = {}; editPlan.value = null; originalPlan.value = null; verificationDirty.value = false; verificationDraft.value = null; handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null; returnDirty.value=false; returnDraft.value=null }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
let queryScopeGeneration=0
watch(()=>[props.accessToken,path.value],()=>{requirementComparison.value=null;queryScopeGeneration++;planReturnDetailId.value=null;acknowledgementRefreshRequired.value=false;acknowledgedPlan.value=null;iterationChoices.value=null;iterationChoiceCursor.value=null;iterationFilter.value='';iterationLoading.value=false}, {flush:'sync'})
function captureRequestScope():()=>boolean { const token=props.accessToken, pathAtStart=path.value, generation=queryScopeGeneration; return ()=>generation===queryScopeGeneration && token===props.accessToken && pathAtStart===path.value }
async function refresh(): Promise<void> {
  if (!canQuery.value || detailSwitchBlocked.value || requestId.value || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  busy.value = true; error.value = ''; notice.value = ''
  const startedGeneration = externalTaskGeneration; const token=props.accessToken; const requestPath=path.value; const scope=queryScopeGeneration
  try { if (!await loadFirstItems(token,requestPath,scope)) return; if (externalTaskGeneration === startedGeneration) externalTasksChanged.value = false; links.value = {}; latestRequirements.value={}; linkHistoryId.value = null; if(!props.plannedListEnabled)planCache.value = {}; planId.value = null; editPlan.value = null; originalPlan.value = null; detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; commentsId.value = null }
  catch (cause) { if (scope===queryScopeGeneration && props.accessToken===token && path.value===requestPath) { typeFilter.value = appliedFilter.value; failed(cause) } }
  finally { if(scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value)busy.value = false }
}
function clearFilters(): void {
  if (!canQuery.value || detailSwitchBlocked.value || requestId.value || assigningId.value || linkingId.value || blockingId.value || detailsDirty.value || planDirty.value || commentDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  typeFilter.value = 'ALL'; priorityFilter.value = 'ALL'; severityFilter.value='ALL'; dueFromFilter.value = ''; dueToFilter.value = ''; statusFilter.value = 'ALL'; issuerFilter.value = ''; subjectFilter.value = ''; unassignedFilter.value = false; keywordFilter.value = ''; iterationFilter.value = ''; customFieldId.value='';customFieldValue.value='';customFieldEmpty.value=false
  memberQuery.value = ''; memberChoices.value = null; membersIncomplete.value = false
  void refresh()
}
async function loadIterationChoices(more=false):Promise<void>{
 if(!props.iterationEnabled || !canQuery.value || !canSwitchProject() || iterationLoading.value || (more&&!iterationChoiceCursor.value) || (!more&&iterationChoices.value!==null))return
 const token=props.accessToken,requestPath=path.value,scope=queryScopeGeneration;iterationLoading.value=true;error.value=''
 try{const base=requestPath.slice(0,-'/work-items'.length);const page=await workflowRequest<{items:{id:string;name:string}[];nextCursor:string|null}>(token,`${base}/iterations${more?`?after=${encodeURIComponent(iterationChoiceCursor.value!)}`:''}`);if(scope!==queryScopeGeneration||token!==props.accessToken||requestPath!==path.value)return;iterationChoices.value=more?[...(iterationChoices.value??[]),...page.items]:page.items;iterationChoiceCursor.value=page.nextCursor}catch(cause){if(scope===queryScopeGeneration)failed(cause)}finally{if(scope===queryScopeGeneration)iterationLoading.value=false}
}
async function searchMembers(): Promise<void> {
  if (busy.value || !canQuery.value || blockingId.value) return
  const scopeCurrent=captureRequestScope(), text=memberQuery.value.trim(), isCurrent=()=>scopeCurrent() && memberQuery.value.trim()===text
  busy.value = true; error.value = ''; resetMemberPage('filter',memberQuery.value);memberChoices.value=null;membersIncomplete.value=false
  try {
    const base = `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}`
    const result = await workflowRequest<{ members: ProjectMember[]; incomplete: boolean }>(props.accessToken, `${base}/members/choices?query=${encodeURIComponent(memberQuery.value.trim())}`)
    if(!isCurrent())return
    memberChoices.value = result.members; membersIncomplete.value = result.incomplete
  } catch (cause) { if(!isCurrent())return; memberChoices.value = null; failed(cause) } finally { if(scopeCurrent())busy.value = false }
}
async function searchAssignmentMembers(): Promise<void> {
  if (busy.value || !canQuery.value || !canUpdate.value || !assigningId.value) return
  const scopeCurrent=captureRequestScope(), text=assignmentMemberQuery.value.trim(), item=assigningId.value, isCurrent=()=>scopeCurrent() && assignmentMemberQuery.value.trim()===text && assigningId.value===item
  busy.value = true; error.value = ''; resetMemberPage('assignment',assignmentMemberQuery.value);assignmentMemberChoices.value=null;assignmentMembersIncomplete.value=false
  try {
    const base = `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}`
    const result = await workflowRequest<{ members: ProjectMember[]; incomplete: boolean }>(props.accessToken, `${base}/members/choices?query=${encodeURIComponent(assignmentMemberQuery.value.trim())}`)
    if(!isCurrent())return
    assignmentMemberChoices.value = result.members; assignmentMembersIncomplete.value = result.incomplete
  } catch (cause) { if(!isCurrent())return; assignmentMemberChoices.value = null; failed(cause) } finally { if(scopeCurrent())busy.value = false }
}
async function moreLocalMembers(kind:MemberSearchKind):Promise<void>{
  if(busy.value || !canQuery.value || kind==='assignment' && (!canUpdate.value || !assigningId.value) || kind==='new' && (!choosingNewMember.value || !props.standaloneInitialPlanEnabled || !!requestId.value))return
  const state=memberPages[kind],text=state.query,cursor=state.cursor,query=kind==='filter'?memberQuery:kind==='assignment'?assignmentMemberQuery:newMemberQuery
  if(state.done || query.value.trim()!==text)return
  const currentScope=captureRequestScope(),item=assigningId.value,token=props.accessToken
  const current=()=>currentScope() && memberPages[kind]===state && query.value.trim()===text && (kind!=='assignment'||assigningId.value===item) && (kind!=='new'||choosingNewMember.value)
  busy.value=true;error.value=''
  try{
    const params=new URLSearchParams({query:text});if(cursor!==null)params.set('after',cursor)
    const result=await workflowRequest<{members:ProjectMember[];nextCursor:string|null}>(token,`${path.value.slice(0,-'/work-items'.length)}/members/local-choices?${params}`)
    if(!current())return
    if(!Array.isArray(result.members)||result.members.some(member=>typeof member.issuer!=='string'||typeof member.subject!=='string')||result.nextCursor!==null&&(typeof result.nextCursor!=='string'||!result.nextCursor||result.nextCursor===cursor))throw Error('invalid member page')
    const target=kind==='filter'?memberChoices:kind==='assignment'?assignmentMemberChoices:newMembers
    const combined=new Map((target.value??[]).map(member=>[JSON.stringify([member.issuer,member.subject]),member]));result.members.forEach(member=>combined.set(JSON.stringify([member.issuer,member.subject]),member));target.value=[...combined.values()]
    state.cursor=result.nextCursor;state.done=result.nextCursor===null
  }catch(cause){if(!current())return;if(cause instanceof WorkflowError && [401,403].includes(cause.status)){memberChoices.value=null;assignmentMemberChoices.value=null;newMembers.value=null}failed(cause)}finally{if(currentScope())busy.value=false}
}
function chooseAssignee(member: ProjectMember): void {
  selectedAssignment.value={member,label:memberLabel(member,assignmentMemberChoices.value)}; assigneeIssuer.value = member.issuer; assigneeSubject.value = member.subject; assignmentMemberChoices.value = null
}
function chooseFilterMember(member: ProjectMember): void {
  unassignedFilter.value = false; issuerFilter.value = member.issuer; subjectFilter.value = member.subject; selectedFilterText.value=filterMemberLabel(member);selectedFilterMember.value=member; memberQuery.value='';memberChoices.value = null
}
async function loadFirstItems(token=props.accessToken, requestPath=path.value, scope=queryScopeGeneration, savedCriteria?:ItemFilters): Promise<boolean> {
  const criteria: ItemFilters = savedCriteria ?? { type: typeFilter.value, priority: props.priorityFilterEnabled && props.plannedListEnabled ? priorityFilter.value : 'ALL', severity: props.severityEnabled && props.plannedListEnabled ? severityFilter.value : 'ALL', status: statusFilter.value, issuer: issuerFilter.value.trim(), subject: subjectFilter.value.trim(), unassigned: unassignedFilter.value, keyword: keywordFilter.value.trim(), iteration: iterationFilter.value, dueFrom: props.dueDateFilterEnabled && props.plannedListEnabled ? dueFromFilter.value : '', dueTo: props.dueDateFilterEnabled && props.plannedListEnabled ? dueToFilter.value : '', customFieldId:props.customFieldFilterEnabled?customFieldId.value:'', customFieldValue:props.customFieldFilterEnabled && !customFieldEmpty.value?customFieldValue.value.trim():'', customFieldEmpty:props.customFieldFilterEnabled && !!customFieldId.value && customFieldEmpty.value }
  if (criteria.customFieldId && !props.customFieldFilterEnabled) throw new Error('自定义字段筛选暂不可用，请清除后重试。')
  if (criteria.customFieldEmpty ? !criteria.customFieldId || !!criteria.customFieldValue : !!criteria.customFieldId !== !!criteria.customFieldValue) throw new Error('请选择字段并填写筛选值。')
  if (criteria.dueFrom && criteria.dueTo && criteria.dueFrom > criteria.dueTo) throw new Error('计划完成日期起不能晚于结束日期。')
  if (!!criteria.issuer !== !!criteria.subject) throw new Error('筛选负责人时，请同时填写身份签发方和账号标识。')
  if(props.plannedListEnabled){
    const page=await workflowRequest<PlannedPage>(token,`${requestPath}/planned-page?${itemFilterParams(criteria)}`)
    if(scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath)return false
    items.value=page.items.map(entry=>entry.item);itemCursor.value=page.nextCursor;severityCache.value=Object.fromEntries(page.items.map(entry=>[entry.item.id.value,entry.severity??null]));planCache.value=Object.fromEntries(page.items.map(entry=>[entry.item.id.value,{title:entry.item.title,priority:entry.priority,startDate:entry.startDate,dueDate:entry.dueDate}]))
  } else if (criteria.type === 'ALL' && criteria.status === 'ALL' && !criteria.issuer && !criteria.unassigned && !criteria.keyword && !criteria.iteration && !criteria.customFieldId) {
    const rows = await workflowRequest<Item[]>(token, requestPath)
    if (scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath) return false
    if (!Array.isArray(rows)) throw new Error('工作项列表数据格式异常，请重试。')
    items.value = rows; itemCursor.value = rows.length === 100 ? rows[rows.length - 1]!.id.value : null
  } else {
    const page = await workflowRequest<ItemPage>(token, `${requestPath}/page?${itemFilterParams(criteria)}`)
    if (scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath) return false
    if (!Array.isArray(page?.items)) throw new Error('工作项列表数据格式异常，请重试。')
    items.value = page.items; itemCursor.value = page.nextCursor
  }
  bulkSelected.value = bulkSelected.value.filter(id => items.value?.some(item => item.id.value === id))
  appliedFilter.value = criteria.type
  appliedCriteria.value = criteria
  restoreQuickStatus(token)
  return true
}
function itemFilterParams(criteria: ItemFilters): string {
  if (criteria.customFieldId && !props.customFieldFilterEnabled) throw new Error('自定义字段筛选暂不可用。')
  const query = new URLSearchParams()
  if (criteria.type !== 'ALL') query.set('type', criteria.type)
  if (criteria.severity && criteria.severity !== 'ALL' && props.severityEnabled && props.plannedListEnabled) query.set('severity',criteria.severity)
  if (criteria.priority !== 'ALL' && props.priorityFilterEnabled && props.plannedListEnabled) query.set('priority',criteria.priority)
  if (criteria.status === 'UNFINISHED') query.set('unfinished', 'true')
  else if (criteria.status !== 'ALL') query.set('status', criteria.status)
  if (criteria.unassigned) query.set('unassigned', 'true')
  if (criteria.issuer) { query.set('assigneeIssuer', criteria.issuer); query.set('assigneeSubject', criteria.subject) }
  if (criteria.keyword) query.set('keyword', criteria.keyword)
  if (criteria.iteration) query.set('iterationId',criteria.iteration)
  if (criteria.customFieldId && (criteria.customFieldValue || criteria.customFieldEmpty)) { query.set('customFieldId',criteria.customFieldId);if(criteria.customFieldEmpty)query.set('customFieldEmpty','true');else query.set('customFieldValue',criteria.customFieldValue!) }
  if (props.dueDateFilterEnabled && props.plannedListEnabled) { if (criteria.dueFrom) query.set('dueFrom',criteria.dueFrom); if (criteria.dueTo) query.set('dueTo',criteria.dueTo) }
  return query.toString()
}
async function startExport():Promise<void>{
 if(!props.customFieldExportEnabled){await exportItems();return}
 customExportFields.value=[];customExportOpen.value=true;await loadCustomFilterFields()
}
async function exportItems():Promise<void>{
 if(!props.exportEnabled||!items.value||filtersPending.value||!canQuery.value||!canSwitchProject())return
 const token=props.accessToken,base=path.value,scope=queryScopeGeneration,query=new URLSearchParams(itemFilterParams(appliedCriteria.value));if(props.customFieldExportEnabled)customExportFields.value.forEach(id=>query.append('exportField',id));busy.value=true;error.value='';notice.value=''
 try{const response=await fetch(`${base}/export.csv${query.size?`?${query.toString()}`:''}`,{headers:{Authorization:`Bearer ${token}`,Accept:'text/csv'}});if(scope!==queryScopeGeneration||token!==props.accessToken||base!==path.value)return;if(!response.ok){if(response.status===400)throw new Error('导出失败，请检查字段或缩小筛选范围。');if(response.status===409){customFilterFields.value=null;customExportFields.value=[];customFieldsError.value='字段配置已变化，请重新加载。';throw new Error('字段配置已变化，请重新选择。')}throw new WorkflowError(response.status)}const blob=await response.blob();if(scope!==queryScopeGeneration||token!==props.accessToken||base!==path.value)return;const url=URL.createObjectURL(blob),link=document.createElement('a');try{link.href=url;link.download='工作项.csv';document.body.appendChild(link);link.click()}finally{link.remove();URL.revokeObjectURL(url)}customExportOpen.value=false;notice.value='工作项已导出。'}catch(cause){if(scope===queryScopeGeneration&&token===props.accessToken&&base===path.value)failed(cause)}finally{if(scope===queryScopeGeneration&&token===props.accessToken&&base===path.value)busy.value=false}
}
let automaticAttempt = ''
watch(() => props.accessToken, (token, previous) => {
  busy.value = false; notice.value = ''; quickPending.value = null; linkUpgrade.value=null
  const draft = previous && !token ? snapshotDraft() : {}
  const prior = previous && !token ? recoveredDraft.value : ''
  if (prior && Object.keys(draft).length) {
    const saved = JSON.parse(prior)
    recoveredDraft.value = JSON.stringify(JSON.stringify(saved) === JSON.stringify(draft) ? saved : { earlierDraft: saved, currentDraft: draft }, null, 2)
  } else recoveredDraft.value = prior || (Object.keys(draft).length ? JSON.stringify(draft, null, 2) : '')
  reauthenticationRequired.value = !!recoveredDraft.value && !token
  items.value = null; itemCursor.value = null; automaticAttempt = ''
  timeItem.value = null; timeFocusPending.value=false; projectTimeOpen.value = false; timeDirty.value = false; timeDraft.value = null
  estimateDirty.value = false; estimateDraft.value = null
  verificationDirty.value = false; verificationDraft.value = null
  handoffId.value = null; handoffDirty.value = false; handoffDraft.value = null
  customFieldsDirty.value=false;customFieldsDraft.value=null;severityDirty.value=false;attachmentDirty.value=false;attachmentDraft.value=null;versionLinkDirty.value = false; milestoneLinkDirty.value = false; targetVersionDraft.value = null; milestoneDraft.value=null; iterationDirty.value = false; iterationDraft.value = null; iterationChanged.value = false; hierarchyDirty.value = false; hierarchyDraft.value = null; codeDirty.value = false; codeDraft.value = null
  detailsId.value = null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; latestDetails.value = null; detailConflict.value = false
  planId.value = null; editPlan.value = null; originalPlan.value = null; planHistoryId.value = null; planCache.value = {}; latestPlan.value = null; planConflict.value = false
  title.value = ''; newSeverity.value=''; requestId.value = null; createPlanned.value=null;createUncertain.value=false;createRestored.value=false;createStorageWarning.value=false;createRecoveryBlocked.value=false;newAssignee.value=null;newStart.value='';newDue.value='';newPriority.value='NORMAL';newMembers.value=null;choosingNewMember.value=false; assigningId.value = null; assigneeIssuer.value = ''; assigneeSubject.value = ''; linkingId.value = null; chosenRequirement.value = ''; requirementChoices.value = []; requirementChoiceCursor.value = null; requirementKeyword.value = ''; appliedRequirementKeyword.value = ''; blockingId.value = null; blockReason.value = ''; statusPending.value=null;statusUncertain.value=false
  commentsId.value = null; comments.value = []; commentBody.value = ''; commentRequestId.value = null; commentCursor.value = null
  historyId.value = null; events.value = []; assignmentHistoryId.value = null; assignmentEvents.value = []; links.value = {}; latestRequirements.value={}; linkHistoryId.value = null; linkEvents.value = []; memberChoices.value = null; assignmentMemberChoices.value = null
})
watch(()=>[props.accessToken,tenant.value,project.value,props.active,JSON.stringify(props.selection?.permissions ?? null)],()=>{void restoreCreate()},{immediate:true})
watch(busy,(current,previous)=>{if(previous && !current && !createRecoveryBlocked.value && !requestId.value && !title.value.trim())void restoreCreate()})
async function loadOnEntry(reapply=false): Promise<void> {
  if (!props.active || !props.selection || !canQuery.value || items.value || !canSwitchProject()) return
  const requestPath = path.value; const token = props.accessToken; const scope=queryScopeGeneration
  const key = JSON.stringify([requestPath, token])
  if (automaticAttempt === key) return
  automaticAttempt = key
  const criteria: ItemFilters = reapply ? {...appliedCriteria.value} : { type: typeFilter.value, priority: props.priorityFilterEnabled && props.plannedListEnabled ? priorityFilter.value : 'ALL', severity: props.severityEnabled && props.plannedListEnabled ? severityFilter.value : 'ALL', status: statusFilter.value, issuer: issuerFilter.value.trim(), subject: subjectFilter.value.trim(), unassigned: unassignedFilter.value, keyword: keywordFilter.value.trim(), iteration: iterationFilter.value, dueFrom: props.dueDateFilterEnabled && props.plannedListEnabled ? dueFromFilter.value : '', dueTo: props.dueDateFilterEnabled && props.plannedListEnabled ? dueToFilter.value : '', customFieldId:props.customFieldFilterEnabled?customFieldId.value:'', customFieldValue:props.customFieldFilterEnabled && !customFieldEmpty.value?customFieldValue.value.trim():'', customFieldEmpty:props.customFieldFilterEnabled && !!customFieldId.value && customFieldEmpty.value }
  busy.value = true; error.value = ''
  try {
    if (!!criteria.issuer !== !!criteria.subject) throw new Error('筛选负责人时，请同时填写身份签发方和账号标识。')
    await loadFirstItems(token,requestPath,scope,criteria)
  } catch (cause) {
    if (scope===queryScopeGeneration && path.value === requestPath && props.accessToken === token) failed(cause)
  } finally { if(scope===queryScopeGeneration && path.value===requestPath && props.accessToken===token)busy.value = false }
}
let refreshOnReturn=false
watch(()=>props.active,(active,previous)=>{if(previous && !active)refreshOnReturn=true},{flush:'sync'})
watch(() => [props.active, props.selection?.tenant, props.selection?.project, props.accessToken, busy.value, canSwitchProject()], () => {
  if(props.active && refreshOnReturn && canSwitchProject() && canQuery.value){refreshOnReturn=false;items.value=null;itemCursor.value=null;automaticAttempt='';void loadOnEntry(true);return}
  void loadOnEntry()
}, { immediate: true })
async function loadOlderItems(): Promise<void> {
  if (!canQuery.value || !itemCursor.value || externalTasksChanged.value || detailSwitchBlocked.value || commentDirty.value || detailsDirty.value || planDirty.value || assigningId.value || linkingId.value || blockingId.value) return
  const token=props.accessToken,requestPath=path.value,scope=queryScopeGeneration
  busy.value = true; error.value = ''
  try {
    const filter = itemFilterParams(appliedCriteria.value)
    const query=`before=${encodeURIComponent(itemCursor.value)}${filter ? `&${filter}` : ''}`
    const page = props.plannedListEnabled ? await workflowRequest<PlannedPage>(token,`${requestPath}/planned-page?${query}`) : await workflowRequest<ItemPage>(token,`${requestPath}/page?${query}`)
    if(scope!==queryScopeGeneration || props.accessToken!==token || path.value!==requestPath)return
    const rows:Item[]=props.plannedListEnabled?(page as PlannedPage).items.map(entry=>entry.item):(page as ItemPage).items
    if(props.plannedListEnabled)severityCache.value={...severityCache.value,...Object.fromEntries((page as PlannedPage).items.map(entry=>[entry.item.id.value,entry.severity??null]))}
    if(props.plannedListEnabled)planCache.value={...planCache.value,...Object.fromEntries((page as PlannedPage).items.map(entry=>[entry.item.id.value,{title:entry.item.title,priority:entry.priority,startDate:entry.startDate,dueDate:entry.dueDate}]))}
    const known = new Set((items.value ?? []).map(item => item.id.value))
    items.value = [...(items.value ?? []), ...rows.filter(item => !known.has(item.id.value))]; itemCursor.value = page.nextCursor
  } catch (cause) { if(scope===queryScopeGeneration && props.accessToken===token && path.value===requestPath){if (cause instanceof WorkflowError && cause.status === 400) error.value = '列表已发生变化，请重新应用筛选后再查看。'; else failed(cause)} } finally { if(scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value)busy.value = false }
}
async function refreshItem(item: {id:{value:string}}): Promise<Item> {
  const token=props.accessToken,base=path.value,scope=queryScopeGeneration
  const updated = await workflowRequest<Item>(token, `${base}/${encodeURIComponent(item.id.value)}`)
  if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)throw new DOMException('Scope changed','AbortError')
  items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
  return updated
}
async function returned(item:Item,kind:'RETURN'|'TRANSFER'='RETURN'):Promise<void>{
  const token=props.accessToken,scope=path.value;busy.value=true
  try{const updated=await workflowRequest<Item>(token,`${scope}/${encodeURIComponent(item.id.value)}`);if(token!==props.accessToken || scope!==path.value || detailsId.value!==item.id.value)return;items.value=items.value?.map(value=>value.id.value===updated.id.value?updated:value)??[];detailVersion.value=updated.version;if(planId.value===updated.id.value)planVersion.value=updated.version;acknowledgementRefreshKey.value++;notice.value=kind==='TRANSFER'?'已转交工作项。':'已退回工作项。';treeNeedsRefresh.value=true}
  catch(cause){if(token===props.accessToken && scope===path.value){items.value=null;failed(cause)}}finally{if(token===props.accessToken && scope===path.value)busy.value=false}
}
async function showComments(item: Item): Promise<void> {
  if (!canQuery.value || (commentDirty.value && commentsId.value !== item.id.value)) return
  if (commentsId.value === item.id.value) { if (!commentDirty.value) commentsId.value = null; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''
  try { const page = await workflowRequest<CommentPage>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments/page`); if(!isCurrent())return; comments.value = page.items; commentCursor.value = page.nextCursor; commentsId.value = item.id.value }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
async function loadOlderComments(item: Item): Promise<void> {
  if (!canQuery.value || commentsId.value !== item.id.value || !commentCursor.value) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''
  try {
    const page = await workflowRequest<CommentPage>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments/page?before=${encodeURIComponent(commentCursor.value)}`)
    if(!isCurrent())return
    const known = new Set(comments.value.map(comment => comment.id))
    comments.value = [...comments.value, ...page.items.filter(comment => !known.has(comment.id))]; commentCursor.value = page.nextCursor
  } catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
async function addComment(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || !commentBody.value.trim()) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; commentRequestId.value ??= crypto.randomUUID()
  try {
    const result = await workflowRequest<Comment>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/comments`, 'POST', { id: commentRequestId.value, body: commentBody.value })
    if(!isCurrent())return
    comments.value = [result, ...comments.value.filter(value => value.id !== result.id)]
    commentRequestId.value = null; commentBody.value = ''; notice.value = '评论已发表'
  } catch (cause) { if(!isCurrent())return;
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status)) commentRequestId.value = null
    failed(cause)
  } finally { if(isCurrent())busy.value = false }
}
async function searchNewMembers():Promise<void> {
  if(busy.value || !canQuery.value || !props.standaloneInitialPlanEnabled || requestId.value)return
  choosingNewMember.value=true;const scopeCurrent=captureRequestScope(),text=newMemberQuery.value.trim(),isCurrent=()=>scopeCurrent() && choosingNewMember.value && newMemberQuery.value.trim()===text;busy.value=true;error.value='';resetMemberPage('new',newMemberQuery.value);newMembers.value=null;newMembersIncomplete.value=false
  try { const base=path.value.slice(0,-'/work-items'.length);const result=await workflowRequest<{members:ProjectMember[];incomplete:boolean}>(props.accessToken,`${base}/members/choices?query=${encodeURIComponent(newMemberQuery.value.trim())}`);if(!isCurrent())return;newMembers.value=result.members;newMembersIncomplete.value=result.incomplete }
  catch(cause){if(isCurrent())failed(cause)}finally{if(scopeCurrent())busy.value=false}
}
async function create(): Promise<void> {
  if (!canQuery.value || !canCreate.value || !title.value.trim() || createBlocked.value) return
  if([newStart.value,newDue.value].some(value=>value && !validDueDate(value))){error.value='请输入 1000-01-01 至 9999-12-31 的有效日期。';return}
  if(newStart.value && newDue.value && newDue.value<newStart.value){error.value='计划完成日期不能早于开始日期。';return}
  if(choosingNewMember.value)return
  if(newSeverity.value && (!props.initialSeverityEnabled || itemType.value!=='DEFECT')){error.value='当前服务不支持创建时设置严重程度。';return}
  if(newPriority.value!=='NORMAL' && !props.standaloneInitialPriorityEnabled){error.value='当前服务不支持创建时设置优先级。';return}
  const token=props.accessToken, requestPath=path.value, scope=queryScopeGeneration
  const isCurrent=()=>scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value
  if((createPlanned.value || newAssignee.value || newStart.value || newDue.value || newPriority.value!=='NORMAL') && (!props.standaloneInitialPlanEnabled || !canUpdate.value)){error.value='当前权限或服务能力已变化，无法提交带计划的创建请求。';return}
  busy.value = true; error.value = ''; notice.value = ''
  if(!requestId.value){createPlanned.value=!!(newAssignee.value || newStart.value || newDue.value || newPriority.value!=='NORMAL');requestId.value=crypto.randomUUID()}
  const hadUncertain=createUncertain.value, id=requestId.value, storageKey=createStorageKey(token)
  persistCreate(storageKey,{id,title:title.value,type:itemType.value,planned:!!createPlanned.value,assignee:newAssignee.value,startDate:newStart.value,dueDate:newDue.value,priority:newPriority.value,...(newSeverity.value?{severity:newSeverity.value}:{})})
  try {
    const createdType = itemType.value
    await workflowRequest<Item>(token, createPlanned.value ? `${requestPath}/with-initial-plan` : newSeverity.value ? `${requestPath}/with-details` : requestPath, 'POST', { id: requestId.value, title: title.value, type: createdType, ...(newSeverity.value?{severity:newSeverity.value}:{}), ...(createPlanned.value ? {assigneeIssuer:newAssignee.value?.issuer ?? null,assigneeSubject:newAssignee.value?.subject ?? null,startDate:newStart.value || null,dueDate:newDue.value || null,...(newPriority.value!=='NORMAL'?{priority:newPriority.value}:{})} : {}) })
    if (!isCurrent()) return
    clearStoredCreate(storageKey,id);createUncertain.value=false;createRestored.value=false;createStorageWarning.value=false;requestId.value = null; createPlanned.value=null;title.value = ''; itemType.value = 'TASK';newSeverity.value='';newAssignee.value=null;newStart.value='';newDue.value='';newPriority.value='NORMAL';newMembers.value=null;choosingNewMember.value=false; notice.value = typeFilter.value !== 'ALL' || statusFilter.value !== 'ALL' || !!issuerFilter.value.trim() || !!keywordFilter.value.trim() ? '工作项已创建，列表按当前筛选条件显示。' : '工作项已创建'
    try { await loadFirstItems(token,requestPath,scope) }
    catch (cause) { if(isCurrent())failed(cause) }
  } catch (cause) {
    if (!isCurrent()) return
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status) && !hadUncertain) {clearStoredCreate(storageKey,id);requestId.value = null;createPlanned.value=null;createUncertain.value=false;createStorageWarning.value=false}
    else createUncertain.value=true
    failed(cause)
  }
  finally { if(isCurrent())busy.value = false }
}
async function saveBlock(item: Item): Promise<void> {
  const reopening=blockMode.value==='reopen', target=blockMode.value==='block'?'BLOCKED':'IN_PROGRESS'
  if (!canQuery.value || !(reopening?canChangeStatus(item):canUpdate.value) || (!statusPending.value && !allowed(item,target)) || blockingId.value !== item.id.value || (!reopening && !blockReason.value.trim()) || (reopening ? item.status!=='DONE' || item.type!=='DEFECT' : blockMode.value==='resume' ? item.status!=='BLOCKED' : item.status==='BLOCKED' || item.status==='DONE')) return
  if(!statusPending.value){restoreQuickStatus(props.accessToken);if(quickPending.value)return}
  if(props.statusRetryEnabled && !statusPending.value)statusPending.value={expectedVersion:item.version,status:target,...(blockReason.value.trim()?{reason:blockReason.value.trim()}:{}),requestId:crypto.randomUUID()}
  const request=statusPending.value ?? {expectedVersion:item.version,status:target,...(blockReason.value.trim()?{reason:blockReason.value.trim()}:{})}
  const retried=statusUncertain.value,token=props.accessToken,base=path.value,scope=queryScopeGeneration
  if('requestId' in request && request.requestId)storeQuickStatus(token,{itemId:item.id.value,request:{...request,requestId:request.requestId},...(reopening?{verifierReopen:true}:{})})
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(token, `${base}/${encodeURIComponent(item.id.value)}/status`, 'PATCH', request)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    if('requestId' in request && request.requestId)clearQuickStatus(token,request.requestId)
    const wasResume=blockMode.value==='resume';blockingId.value = null; blockReason.value = ''; blockMode.value='block';statusPending.value=null;statusUncertain.value=false; historyId.value = null; notice.value = reopening ? (updated.assigneeIssuer===null && updated.assigneeSubject===null?'缺陷已重新打开，未找到可用的负责人，请重新分派。':'缺陷已重新打开') : wasResume ? '已恢复并记录说明' : '已记录阻塞原因'
    if(retried){try{await refreshItem(item)}catch(refreshError){if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return;if(refreshError instanceof WorkflowError && [401,403].includes(refreshError.status))failed(refreshError);else error.value='状态操作已确认，但最新工作项暂不可用，请刷新列表。'}}
  } catch (cause) {
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if (cause instanceof WorkflowError && cause.status === 409) {
      if('requestId' in request && request.requestId)clearQuickStatus(token,request.requestId)
      statusPending.value=null;statusUncertain.value=false
      try { await refreshItem(item); error.value = '工作项已更新，请核对最新状态后再提交。' } catch (refreshError) { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)failed(refreshError) }
    } else if(cause instanceof WorkflowError && [400,401,403].includes(cause.status)){statusUncertain.value=false;if(cause.status===400){if('requestId' in request && request.requestId)clearQuickStatus(token,request.requestId);statusPending.value=null;if(props.workflowConfigurationEnabled){error.value='状态操作未能执行，请核对最新流程规则。';void loadWorkflowRules()}else failed(cause)}else failed(cause)}
    else if(props.statusRetryEnabled){statusUncertain.value=true;error.value=''}else failed(cause)
  } finally { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value = false }
}
async function changeStatus(item: Item): Promise<void> {
  if (!canQuery.value || !canChangeStatus(item) || !allowed(item,nextStatus(item)) || requestId.value || blockingId.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  restoreQuickStatus(props.accessToken)
  if (quickPending.value) return
  if(item.type==='DEFECT' && item.status==='DONE'){blockingId.value=item.id.value;blockReason.value='';blockMode.value='reopen';return}
  if (props.defectVerificationEnabled && item.type === 'DEFECT' && item.status === 'IN_PROGRESS') {
    if (detailsId.value !== item.id.value) await openDetails(item)
    if (detailsId.value === item.id.value) handoffId.value = item.id.value
    return
  }
  const request = { expectedVersion: item.version, status: nextStatus(item), ...(props.statusRetryEnabled ? {requestId: crypto.randomUUID()} : {}) }
  await submitQuickStatus(item, request, false, !canUpdate.value)
}
async function retryQuickStatus(): Promise<void> {
  if (!quickPending.value || busy.value || !props.accessToken || !canRetryQuickStatus.value) return
  await submitQuickStatus({id:{value:quickPending.value.itemId}}, quickPending.value.request, true, quickPending.value.verifierReopen===true)
}
async function submitQuickStatus(item: {id:{value:string}}, request: {expectedVersion:number;status:Status;requestId?:string;reason?:string}, retried:boolean, verifierReopen=false): Promise<void> {
  const token=props.accessToken, base=path.value, scope=queryScopeGeneration
  const previous = items.value?.find(value => value.id.value === item.id.value)
  if(request.requestId)storeQuickStatus(token,{itemId:item.id.value,request:{...request,requestId:request.requestId},...(verifierReopen?{verifierReopen:true}:{})})
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(token, `${base}/${encodeURIComponent(item.id.value)}/status`, 'PATCH', request)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if(request.requestId)clearQuickStatus(token,request.requestId)
    quickPending.value = null
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    if (detailsId.value === updated.id.value && !detailsDirty.value) detailVersion.value = updated.version
    if (planId.value === updated.id.value && !planDirty.value) planVersion.value = updated.version
    historyId.value = null; notice.value = (verifierReopen || previous?.type === 'DEFECT' && previous.status === 'DONE') && updated.type === 'DEFECT' && updated.status === 'IN_PROGRESS' && updated.assigneeIssuer === null && updated.assigneeSubject === null ? '缺陷已重新打开，未找到可用的负责人，请重新分派。' : appliedCriteria.value.status !== 'ALL' ? '状态已更新；筛选结果可能变化，请重新应用筛选。' : '状态已更新'
    if(retried){try{const latest=await refreshItem(item);if(detailsId.value===latest.id.value && !detailsDirty.value)detailVersion.value=latest.version;if(planId.value===latest.id.value && !planDirty.value)planVersion.value=latest.version}catch(refreshError){if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return;if(refreshError instanceof WorkflowError && [401,403].includes(refreshError.status))failed(refreshError);else error.value='状态操作已确认，但最新工作项暂不可用，请刷新列表。'}}
  } catch (cause) {
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if (cause instanceof WorkflowError && cause.status === 409) {
      if(request.requestId)clearQuickStatus(token,request.requestId)
      if(request.reason)recoveredDraft.value=JSON.stringify({block:{itemId:item.id.value,reason:request.reason,action:request.status==='BLOCKED'?'标记阻塞':'恢复处理'}},null,2)
      quickPending.value=null
      try { await refreshItem(item); error.value = '状态已被其他人更新，已显示最新结果，请核对后操作。' }
      catch (refreshError) { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)failed(refreshError) }
    } else if(cause instanceof WorkflowError && [400,401,403].includes(cause.status)){if(request.requestId && cause.status===400)clearQuickStatus(token,request.requestId);quickPending.value=null;if(cause.status===400 && props.workflowConfigurationEnabled){error.value='状态操作未能执行，请核对最新流程规则。';void loadWorkflowRules()}else failed(cause)}
    else if(request.requestId){quickPending.value={itemId:item.id.value,request:{...request,requestId:request.requestId},...(verifierReopen?{verifierReopen:true}:{})};error.value=''}
    else failed(cause)
  } finally { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value = false }
}
async function showHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value) return
  if (historyId.value === item.id.value) { historyId.value = null; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const response = await workflowRequest<Event[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/history`); if(!isCurrent())return; events.value = response
    historyId.value = item.id.value
  } catch (cause) { if(!isCurrent())return; failed(cause) }
  finally { if(isCurrent())busy.value = false }
}
function editAssignee(item: Item): void {
  if (linkingId.value) { error.value = '请先保存或取消当前关联。'; return }
  if (assigningId.value && assigningId.value !== item.id.value) { error.value = '请先保存或取消当前分派。'; return }
  selectedAssignment.value=null; assigningId.value = item.id.value; assigneeIssuer.value = item.assigneeIssuer ?? ''; assigneeSubject.value = item.assigneeSubject ?? ''; assignmentMemberQuery.value = ''; assignmentMemberChoices.value = null; assignmentMembersIncomplete.value = false; error.value = ''
}
async function saveAssignee(item: Item, clear = false): Promise<void> {
  if (!canQuery.value || !canUpdate.value || assigningId.value !== item.id.value) return
  if (!clear && (!assigneeIssuer.value.trim() || !assigneeSubject.value.trim())) { error.value = '请填写负责人身份签发方和账号标识。'; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/assignee`, 'PUT', {
      expectedVersion: item.version, issuer: clear ? null : assigneeIssuer.value.trim(), subject: clear ? null : assigneeSubject.value.trim(),
    })
    if(!isCurrent())return
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    assigningId.value = null; assignmentHistoryId.value = null; notice.value = '负责人已更新'
    if (appliedCriteria.value.unassigned && (updated.assigneeIssuer || updated.assigneeSubject)) notifyExternalTasks({tenant:tenant.value.trim(),project:project.value.trim()})
  } catch (cause) { if(!isCurrent())return;
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { await refreshItem(item); if(!isCurrent())return; assigningId.value = null; error.value = '工作项已被更新，已显示最新结果，请核对后重新分派。' } catch (refreshError) { if(isCurrent())failed(refreshError) }
    } else if (cause instanceof WorkflowError && cause.status === 400) { error.value = '无法分派，请确认账号当前有权查看此项目。' }
    else failed(cause)
  } finally { if(isCurrent())busy.value = false }
}
async function showAssignmentHistory(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value) return
  if (assignmentHistoryId.value === item.id.value) { assignmentHistoryId.value = null; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try { const response = await workflowRequest<AssignmentEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/assignment-history`); if(!isCurrent())return; assignmentEvents.value = response; assignmentHistoryId.value = item.id.value }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
const requirementPath = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/requirements`)
const linkPath = (item: Item): string => `${path.value}/${encodeURIComponent(item.id.value)}/requirement-link`
async function editLink(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || assigningId.value || (linkingId.value && linkingId.value !== item.id.value)) { error.value = '请先处理当前未保存的操作。'; return }
  cancelAutoRequirement()
  requirementComparison.value=null;const latestCopy={...latestRequirements.value};delete latestCopy[item.id.value];latestRequirements.value=latestCopy
  const isCurrent=captureRequestScope()
  const token = props.accessToken; const requestPath = requirementPath.value
  linkingId.value = item.id.value; chosenRequirement.value = ''; requirementChoices.value = []; requirementChoiceCursor.value = null; requirementKeyword.value = ''; appliedRequirementKeyword.value = ''; busy.value = true; error.value = ''; notice.value = ''
  try {
    const choices = await workflowRequest<RequirementChoice[]>(token, requestPath)
    if (!isCurrent() || props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== item.id.value) return
    requirementChoices.value = choices; requirementChoiceCursor.value = choices.length === 100 ? choices[choices.length - 1]!.id : null
  } catch (cause) { if (isCurrent() && props.accessToken === token && requirementPath.value === requestPath && linkingId.value === item.id.value) { failed(cause); if (!(cause instanceof WorkflowError && cause.status === 401)) linkingId.value = null } } finally { if(isCurrent())busy.value = false }
}
async function searchRequirements(): Promise<void> {
  if (!canQuery.value || !linkingId.value) return
  const isCurrent=captureRequestScope()
  const token = props.accessToken; const requestPath = requirementPath.value; const itemId = linkingId.value; const keyword = requirementKeyword.value.trim()
  const query = new URLSearchParams(); if (keyword) query.set('keyword', keyword)
  busy.value = true; error.value = ''
  try {
    const page = await workflowRequest<{ items: RequirementChoice[]; nextCursor: string | null }>(token, `${requestPath}/page?${query}`)
    if (!isCurrent() || props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== itemId) return
    requirementChoices.value = page.items; requirementChoiceCursor.value = page.nextCursor; appliedRequirementKeyword.value = keyword; chosenRequirement.value = ''
  } catch (cause) { if (isCurrent() && props.accessToken === token && requirementPath.value === requestPath && linkingId.value === itemId) failed(cause) }
  finally { if(isCurrent())busy.value = false }
}
async function loadMoreRequirements(): Promise<void> {
  if (!canQuery.value || !linkingId.value || !requirementChoiceCursor.value) return
  const isCurrent=captureRequestScope()
  const token = props.accessToken; const requestPath = requirementPath.value; const cursor = requirementChoiceCursor.value; const itemId = linkingId.value
  busy.value = true; error.value = ''
  try {
    const query = new URLSearchParams({ after: cursor }); if (appliedRequirementKeyword.value) query.set('keyword', appliedRequirementKeyword.value)
    const page = await workflowRequest<{ items: RequirementChoice[]; nextCursor: string | null }>(token, `${requestPath}/page?${query}`)
    if (!isCurrent() || props.accessToken !== token || requirementPath.value !== requestPath || linkingId.value !== itemId || requirementChoiceCursor.value !== cursor) return
    const seen = new Set(requirementChoices.value.map(choice => choice.id))
    requirementChoices.value = [...requirementChoices.value, ...page.items.filter(choice => !seen.has(choice.id))]
    requirementChoiceCursor.value = page.nextCursor
  } catch (cause) { if (isCurrent() && props.accessToken === token && requirementPath.value === requestPath && linkingId.value === itemId) failed(cause) }
  finally { if(isCurrent())busy.value = false }
}
async function showLink(item: Item): Promise<void> {
  if (!canQuery.value || linkingId.value || assigningId.value) return
  cancelAutoRequirement()
  const token=props.accessToken,base=path.value,requirements=requirementPath.value,scope=queryScopeGeneration
  requirementComparison.value=null;const copy={...latestRequirements.value};delete copy[item.id.value];latestRequirements.value=copy
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ link?: RequirementLink | null }>(token, `${base}/${encodeURIComponent(item.id.value)}/requirement-link`)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    const link = result.link ?? null
    if (link) {
      const source = await workflowRequest<RequirementChoice>(token, `${requirements}/${encodeURIComponent(link.requirementId)}/versions/${link.requirementVersion}`)
      if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
      link.title = source.title
    }
    links.value = { ...links.value, [item.id.value]: link }
  }
  catch (cause) { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)failed(cause) } finally { if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value = false }
}
async function checkLinkedRequirement(item:Item):Promise<void> {
  const link=links.value[item.id.value]
  if(!canQuery.value || !link)return
  cancelAutoRequirement()
  const token=props.accessToken,base=path.value,requirements=requirementPath.value,scope=queryScopeGeneration
  requirementComparison.value=null;const copy={...latestRequirements.value};delete copy[item.id.value];latestRequirements.value=copy
  busy.value=true
  try {
    const page=await workflowRequest<{items:RequirementChoice[]}>(token,`${requirements}/${encodeURIComponent(link.requirementId)}/versions/page?limit=1`)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value || links.value[item.id.value]!==link)return
    const latest=page.items?.[0]
    latestRequirements.value={...latestRequirements.value,[item.id.value]:latest && latest.id===link.requirementId && Number.isSafeInteger(latest.version) && latest.version>=link.requirementVersion && typeof latest.title==='string' && !!latest.title.trim() ? latest : 'unavailable'}
  } catch(cause) {
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause)
    else latestRequirements.value={...latestRequirements.value,[item.id.value]:'unavailable'}
  } finally {if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value=false}
}
function latestRequirement(id:string):RequirementChoice|null { const value=latestRequirements.value[id];return value && value!=='unavailable' ? value : null }
async function compareLinkedRequirement(item:Item):Promise<void>{
  const link=links.value[item.id.value],latest=latestRequirement(item.id.value)
  if(!canQuery.value || !link || !latest || latest.id!==link.requirementId || latest.version<=link.requirementVersion)return
  const token=props.accessToken,base=path.value,requirements=requirementPath.value,scope=queryScopeGeneration
  const endpoint=`${requirements}/${encodeURIComponent(link.requirementId)}/versions/`;busy.value=true;error.value='';requirementComparison.value=null
  try{
    const [before,after]=await Promise.all([workflowRequest<RequirementComparisonVersion>(token,endpoint+link.requirementVersion),workflowRequest<RequirementComparisonVersion>(token,endpoint+latest.version)])
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value || detailsId.value!==item.id.value || links.value[item.id.value]!==link || latestRequirement(item.id.value)!==latest)return
    if(before.id!==link.requirementId || before.version!==link.requirementVersion || after.id!==link.requirementId || after.version!==latest.version || [before.title,before.description,after.title,after.description].some(value=>typeof value!=='string'))throw new Error('requirement versions unavailable')
    requirementComparison.value={itemId:item.id.value,before,after};if(props.requirementCriteriaEnabled)void loadRequirementCriteriaComparison(item)
  }catch(cause){if(scope===queryScopeGeneration && token===props.accessToken && base===path.value){if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause);else error.value='需求版本比较暂不可用，请重试。'}}finally{if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value=false}
}
async function loadRequirementCriteriaComparison(item:Item):Promise<void>{
 const comparison=requirementComparison.value,link=links.value[item.id.value]
 if(!props.requirementCriteriaEnabled || !comparison || comparison.itemId!==item.id.value || !link || criteriaComparisonBusy.value)return
 const token=props.accessToken,base=path.value,scope=queryScopeGeneration,seq=++criteriaComparisonGeneration,root=`${requirementPath.value}/${encodeURIComponent(link.requirementId)}/acceptance-criteria/`
 criteriaComparisonBusy.value=true;criteriaComparisonError.value=''
 try{const [before,after]=await Promise.all([workflowRequest<{version:number;criteria:string}>(token,root+comparison.before.version),workflowRequest<{version:number;criteria:string}>(token,root+comparison.after.version)])
  if(seq!==criteriaComparisonGeneration || scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value || requirementComparison.value!==comparison || links.value[item.id.value]!==link)return
  if(before?.version!==comparison.before.version || after?.version!==comparison.after.version || typeof before.criteria!=='string' || typeof after.criteria!=='string')throw Error('invalid criteria')
  criteriaComparison.value={before:before.criteria,after:after.criteria}
 }catch(cause){if(seq!==criteriaComparisonGeneration || scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value || requirementComparison.value!==comparison)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause);else criteriaComparisonError.value='验收条件暂不可用，请重试。'}finally{if(seq===criteriaComparisonGeneration)criteriaComparisonBusy.value=false}
}
function openLatestRequirement(item:Item):void {
  const latest=latestRequirements.value[item.id.value]
  if(!canSwitchProject() || !latest || latest==='unavailable')return
  emit('open-requirement',{id:latest.id,version:latest.version,title:latest.title})
}
function openLinkedRequirement(item:Item):void {
  const link=links.value[item.id.value]
  if(!canSwitchProject() || !link || !link.title)return
  emit('open-requirement',{id:link.requirementId,version:link.requirementVersion,title:link.title})
}
function beginLinkUpgrade(item:Item):void {
  const latest=latestRequirement(item.id.value),link=links.value[item.id.value]
  if(!canSwitchProject() || !canUpdate.value || !latest || !link || latest.id!==link.requirementId || latest.version<=link.requirementVersion)return
  linkUpgrade.value={itemId:item.id.value,target:{...latest},expectedVersion:detailsId.value===item.id.value?detailVersion.value:item.version,uncertain:false}
}
async function confirmLinkUpgrade(item:Item):Promise<void> {
  const pending=linkUpgrade.value
  if(!pending || pending.itemId!==item.id.value || pending.uncertain || busy.value || !props.accessToken || !canUpdate.value || detailsDirty.value || planDirty.value || severityDirty.value || customFieldsDirty.value || attachmentDirty.value || hierarchyDirty.value || codeDirty.value || targetVersionDirty.value || iterationDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value)return
  const token=props.accessToken,base=path.value,scope=queryScopeGeneration;busy.value=true;error.value='';notice.value=''
  try {
    const updated=await workflowRequest<Item>(token,`${base}/${encodeURIComponent(item.id.value)}/requirement-link`,'PUT',{expectedVersion:pending.expectedVersion,requirementId:pending.target.id,requirementVersion:pending.target.version})
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    items.value=items.value?.map(value=>value.id.value===updated.id.value?updated:value) ?? []
    if(detailsId.value===updated.id.value)detailVersion.value=updated.version
    if(planId.value===updated.id.value && !planDirty.value)planVersion.value=updated.version
    links.value={...links.value,[item.id.value]:{requirementId:pending.target.id,requirementVersion:pending.target.version,title:pending.target.title}}
    const copy={...latestRequirements.value};delete copy[item.id.value];latestRequirements.value=copy;requirementComparison.value=null;linkUpgrade.value=null;notice.value='需求关联已更新。'
  } catch(cause){
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if(cause instanceof WorkflowError && [401,403].includes(cause.status)){linkUpgrade.value=null;failed(cause)}
    else if(cause instanceof WorkflowError && cause.status===400){linkUpgrade.value=null;error.value='需求版本不可用，请重新核对。'}
    else {pending.uncertain=true;error.value=cause instanceof WorkflowError && cause.status===409?'工作项或需求已变化，请核对当前关联。':'更新结果尚未确认，请核对当前关联。'}
  } finally {if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value=false}
}
async function reconcileLinkUpgrade(item:Item):Promise<void>{
  const pending=linkUpgrade.value;if(!pending || pending.itemId!==item.id.value || !pending.uncertain || busy.value || !props.accessToken)return
  const token=props.accessToken,base=path.value,requirements=requirementPath.value,scope=queryScopeGeneration;busy.value=true;error.value=''
  try{
    const current=await workflowRequest<Item>(token,`${base}/${encodeURIComponent(item.id.value)}`)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    const result=await workflowRequest<{link?:RequirementLink|null}>(token,`${base}/${encodeURIComponent(item.id.value)}/requirement-link`)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    const link=result.link ?? null
    if(link){const version=await workflowRequest<RequirementChoice>(token,`${requirements}/${encodeURIComponent(link.requirementId)}/versions/${link.requirementVersion}`);if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return;link.title=version.title}
    const verified=await workflowRequest<Item>(token,`${base}/${encodeURIComponent(item.id.value)}`)
    if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return
    if(verified.id.value!==current.id.value || verified.version!==current.version)throw new Error('work item changed during reconciliation')
    items.value=items.value?.map(value=>value.id.value===current.id.value?current:value) ?? []
    if(detailsId.value===current.id.value)detailVersion.value=current.version
    if(planId.value===current.id.value && !planDirty.value)planVersion.value=current.version
    links.value={...links.value,[item.id.value]:link};const copy={...latestRequirements.value};delete copy[item.id.value];latestRequirements.value=copy;linkUpgrade.value=null;notice.value='已核对当前关联，请确认后续操作。'
  }catch(cause){if(scope!==queryScopeGeneration || token!==props.accessToken || base!==path.value)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status)){linkUpgrade.value=null;failed(cause)}else error.value='当前关联暂不可用，请重试核对。'}finally{if(scope===queryScopeGeneration && token===props.accessToken && base===path.value)busy.value=false}
}
async function saveLink(item: Item, unlink = false): Promise<void> {
  if (!canQuery.value || !canUpdate.value || linkingId.value !== item.id.value) return
  if (!unlink && requirementKeyword.value.trim() !== appliedRequirementKeyword.value) { error.value = '搜索条件已修改，请重新搜索或恢复原条件后再保存关联。'; return }
  const selected = requirementChoices.value.find(choice => `${choice.id}:${choice.version}` === chosenRequirement.value)
  if (!unlink && !selected) { error.value = '请选择需求版本。'; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, linkPath(item), unlink ? 'DELETE' : 'PUT', unlink ? { expectedVersion: item.version } : { expectedVersion: item.version, requirementId: selected!.id, requirementVersion: selected!.version })
    if(!isCurrent())return
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    linkingId.value = null; linkHistoryId.value = null; notice.value = unlink ? '需求关联已解除' : '需求关联已保存'
    const result = await workflowRequest<{ link?: RequirementLink | null }>(props.accessToken, linkPath(item))
    if(!isCurrent())return
    links.value = { ...links.value, [item.id.value]: result.link ? { ...result.link, title: selected?.title } : null }
  } catch (cause) { if(!isCurrent())return;
    if (cause instanceof WorkflowError && cause.status === 409) {
      try { await refreshItem(item); if(!isCurrent())return; linkingId.value = null; error.value = '工作项已被更新，请核对后重新关联。' } catch (refreshError) { if(isCurrent())failed(refreshError) }
    } else if (cause instanceof WorkflowError && cause.status === 400) { error.value = '需求版本不可用，请重新查看需求后选择。' }
    else failed(cause)
  } finally { if(isCurrent())busy.value = false }
}
async function showLinkHistory(item: Item): Promise<void> {
  if (!canQuery.value || linkingId.value || assigningId.value) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try { const response = await workflowRequest<LinkEvent[]>(props.accessToken, `${linkPath(item)}/history`); if(!isCurrent())return; linkEvents.value = response; linkHistoryId.value = item.id.value }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
async function openDetails(item: Item, opener?: HTMLElement, isCurrentExternal:()=>boolean=()=>true): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value) return
  if (detailSwitchBlocked.value) { error.value = '请先保存或放弃当前修改。'; return }
  if (detailsId.value === item.id.value) { if(timeReturnRange.value)dismissDetails();else closeDetails(); return }
  timeItem.value = null; initialTimeEdit.value = null; projectTimeOpen.value = false; handoffId.value = null
  detailOpener = opener ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null)
  const scopeCurrent=captureRequestScope(),isCurrent=()=>scopeCurrent() && isCurrentExternal()
  const token = props.accessToken; const requestPath = path.value
  let opened=false;busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<DetailView>(token, `${requestPath}/${encodeURIComponent(item.id.value)}/details`)
    if (!isCurrent() || props.accessToken !== token || path.value !== requestPath) return
    detailsId.value = item.id.value; detailVersion.value = result.version; originalDetails.value = { ...result.details }; editDetails.value = { ...result.details }; detailHistoryId.value = null; detailConflict.value = false; latestDetails.value = null
    opened=true
    if (props.compact && props.active) { busy.value = false; await nextTick(); if(isCurrent())focusDetailClose() }
  } catch (cause) { if (isCurrent() && props.accessToken === token && path.value === requestPath) failed(cause) } finally { if(scopeCurrent())busy.value = false }
  if(opened && isCurrent() && props.active && props.compact && props.requirementLinksEnabled && props.autoRequirementCheck && detailsId.value===item.id.value)
    setTimeout(()=>{if(isCurrent() && props.active && detailsId.value===item.id.value)void autoCheckLinkedRequirement(item,isCurrent)},0)
}
async function autoCheckLinkedRequirement(item:Item,isCurrent:()=>boolean):Promise<void>{
  if(!canQuery.value || linkingId.value || assigningId.value)return
  const seq=++autoRequirementGeneration,token=props.accessToken,base=path.value,requirements=requirementPath.value
  autoRequirementItem.value=item.id.value
  const previous={...latestRequirements.value};delete previous[item.id.value];latestRequirements.value=previous
  const current=()=>seq===autoRequirementGeneration && isCurrent() && props.active && detailsId.value===item.id.value && token===props.accessToken && base===path.value && !linkingId.value && !assigningId.value && !linkUpgrade.value
  let linked=false
  try{
    const result=await workflowRequest<{link?:RequirementLink|null}>(token,`${base}/${encodeURIComponent(item.id.value)}/requirement-link`)
    if(!current())return
    const link=result.link ? {...result.link} : null
    if(link){const source=await workflowRequest<RequirementChoice>(token,`${requirements}/${encodeURIComponent(link.requirementId)}/versions/${link.requirementVersion}`);if(!current())return;link.title=source.title}
    links.value={...links.value,[item.id.value]:link};linked=!!link
    if(!link)return
    const storedLink=links.value[item.id.value]
    const page=await workflowRequest<{items:RequirementChoice[]}>(token,`${requirements}/${encodeURIComponent(link.requirementId)}/versions/page?limit=1`)
    if(!current() || links.value[item.id.value]!==storedLink)return
    const latest=page.items?.[0]
    latestRequirements.value={...latestRequirements.value,[item.id.value]:latest && latest.id===link.requirementId && Number.isSafeInteger(latest.version) && latest.version>=link.requirementVersion && typeof latest.title==='string' && !!latest.title.trim()?latest:'unavailable'}
  }catch(cause){
    if(!current())return
    if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause)
    else if(linked)latestRequirements.value={...latestRequirements.value,[item.id.value]:'unavailable'}
    else error.value='关联需求暂时无法读取，请重试。'
  }finally{if(seq===autoRequirementGeneration)autoRequirementItem.value=null}
}
function closeDetails(refreshIteration=true): void {
  if (busy.value || linkUpgrade.value || severityDirty.value || customFieldsDirty.value || attachmentDirty.value || hierarchyDirty.value || codeDirty.value || targetVersionDirty.value || iterationDirty.value || detailsDirty.value || planDirty.value || timeDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  cancelAutoRequirement()
  if(props.compact && detailsId.value){const id=detailsId.value,remainingLinks={...links.value},remainingVersions={...latestRequirements.value};delete remainingLinks[id];delete remainingVersions[id];links.value=remainingLinks;latestRequirements.value=remainingVersions}
  if (timeItem.value?.id.value === detailsId.value) timeItem.value = null
  if(acknowledgementRefreshRequired.value){items.value=items.value?.filter(item=>item.id.value!==detailsId.value)??null;acknowledgementRefreshRequired.value=false;notice.value='已接手，请刷新列表以获取最新工作项。'}
  requirementComparison.value=null;detailsId.value = null; acknowledgedPlan.value=null; editDetails.value = null; originalDetails.value = null; detailHistoryId.value = null; handoffId.value = null
  const refreshFilteredList=viewMode.value==='list' && (customFilterChanged.value || (iterationChanged.value && !!appliedCriteria.value.iteration));customFilterChanged.value=false;iterationChanged.value=false
  if(refreshFilteredList){if(refreshIteration && canSwitchProject())void refreshAppliedIteration();else notifyExternalTasks({tenant:tenant.value.trim(),project:project.value.trim()})}
  if(treeEphemeralId){items.value=items.value?.filter(entry=>entry.id.value!==treeEphemeralId) ?? null;treeEphemeralId=null}
  if(viewMode.value==='tree' && treeNeedsRefresh.value){treeNeedsRefresh.value=false;void nextTick(()=>treeView.value?.refresh())}
  const opener = detailOpener; detailOpener = null
  if (opener?.isConnected) void nextTick(() => opener.focus())
}
function dismissDetails():void { const id=detailsId.value;if(!id)return;closeDetails();if(!detailsId.value){if(timeReturnRange.value){const range=timeReturnRange.value;timeReturnRange.value=null;openProjectTime(range)}else emit('detail-closed')} }
function closeCompactTime():void { timeItem.value=null;initialTimeEdit.value=null;initialRegistrationDate.value=null;if(props.returnToPersonalTime)dismissDetails() }
async function refreshAppliedIteration():Promise<void>{
 if(!canQuery.value || !canSwitchProject() || detailsId.value)return
 const token=props.accessToken,requestPath=path.value,scope=queryScopeGeneration,criteria={...appliedCriteria.value},startedGeneration=externalTaskGeneration;busy.value=true;error.value=''
 try{if(await loadFirstItems(token,requestPath,scope,criteria)){if(startedGeneration===externalTaskGeneration)externalTasksChanged.value=false;planId.value=null;editPlan.value=null;originalPlan.value=null;planHistoryId.value=null}}catch(cause){if(scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value)failed(cause)}finally{if(scope===queryScopeGeneration && token===props.accessToken && requestPath===path.value)busy.value=false}
}
function trapDetailFocus(event: KeyboardEvent): void {
  const panel = (event.currentTarget as HTMLElement).querySelector<HTMLElement>('.detail-panel')
  const controls = panel?.querySelectorAll<HTMLElement>('button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [href], [tabindex]:not([tabindex="-1"])')
  if (!controls?.length) { event.preventDefault(); return }
  const first = controls[0]!; const last = controls[controls.length - 1]!
  if (event.shiftKey && (document.activeElement === first || !panel?.contains(document.activeElement))) { event.preventDefault(); last.focus() }
  else if (!event.shiftKey && (document.activeElement === last || !panel?.contains(document.activeElement))) { event.preventDefault(); first.focus() }
}
let autoRequirementOnReturn=false
function checkRequirementOnReturn():void{
  if(!autoRequirementOnReturn || !props.active || busy.value)return
  autoRequirementOnReturn=false
  const item=items.value?.find(entry=>entry.id.value===detailsId.value)
  if(item && props.requirementLinksEnabled && props.autoRequirementCheck)void autoCheckLinkedRequirement(item,captureRequestScope())
}
watch(() => props.active, active => {
  if(!active){autoRequirementOnReturn=false;return}
  if(props.compact && detailsId.value)void nextTick(()=>{
    if(!props.active || !detailsId.value)return
    focusDetailClose();autoRequirementOnReturn=true;checkRequirementOnReturn()
  })
})
watch(busy,()=>{if(!busy.value)checkRequirementOnReturn()})
async function saveDetails(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || detailsId.value !== item.id.value || !editDetails.value || detailConflict.value || planDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`, 'PUT', { expectedVersion: detailVersion.value, ...editDetails.value })
    if(!isCurrent())return
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    detailVersion.value = updated.version; if (planId.value === item.id.value && !planDirty.value) planVersion.value = updated.version
    originalDetails.value = { ...editDetails.value }; detailHistoryId.value = null; detailConflict.value = false; latestDetails.value = null; notice.value = '详情已保存'
  } catch (cause) { if(!isCurrent())return;
    if (cause instanceof WorkflowError && cause.status === 409) { detailConflict.value = true; latestDetails.value = null; error.value = '工作项已被修改，请保留当前内容并核对最新版本。' }
    else failed(cause)
  } finally { if(isCurrent())busy.value = false }
}
async function loadLatestDetails(item: Item): Promise<void> {
  if (!canQuery.value || detailsId.value !== item.id.value || !detailConflict.value) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''
  try { const response = await workflowRequest<DetailView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details`); if(!isCurrent())return; latestDetails.value = response }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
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
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try { const response = await workflowRequest<DetailEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/details/history`); if(!isCurrent())return; detailEvents.value = response; detailHistoryId.value = item.id.value }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
async function openPlan(item: Item): Promise<void> {
  if (!canQuery.value || requestId.value || assigningId.value || linkingId.value) return
  if (detailsDirty.value || planDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) { error.value = '请先保存或放弃当前修改。'; return }
  if (planId.value === item.id.value) { planId.value = null; planReturnDetailId.value=null; editPlan.value = null; originalPlan.value = null; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<PlanView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`)
    if(!isCurrent())return
    planId.value = item.id.value; planReturnDetailId.value=null; planVersion.value = result.version; planCache.value = { ...planCache.value, [item.id.value]: result.plan }
    originalPlan.value = { title: result.plan.title, priority: result.plan.priority, startDate: result.plan.startDate ?? '', dueDate: result.plan.dueDate ?? '' }
    editPlan.value = { ...originalPlan.value }; planHistoryId.value = null; planConflict.value = false; latestPlan.value = null
  } catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
async function adjustAcknowledgedPlan(item:Item):Promise<void>{
 if(!canUpdate.value || !canQuery.value || detailSwitchBlocked.value || detailsId.value!==item.id.value)return
 closeDetails(false);if(detailsId.value)return
 viewMode.value='list';if(!items.value?.some(row=>row.id.value===item.id.value))items.value=[item,...(items.value??[])]
 if(planId.value!==item.id.value)await openPlan(item)
 if(planId.value===item.id.value){planReturnDetailId.value=item.id.value;await nextTick();document.querySelector<HTMLInputElement>('input[aria-label="计划结束日期"]')?.focus()}
}
async function openPersonalPlan(id:string):Promise<boolean>{const item=items.value?.find(row=>row.id.value===id);if(!item || !canUpdate.value || detailsId.value!==id)return false;await adjustAcknowledgedPlan(item);return planId.value===id}
async function returnToPlanDetail(item:Item):Promise<void>{if(busy.value||planDirty.value||planReturnDetailId.value!==item.id.value)return;planId.value=null;planReturnDetailId.value=null;editPlan.value=null;originalPlan.value=null;planHistoryId.value=null;await openDetails(item)}
async function savePlan(item: Item): Promise<void> {
  if (!canQuery.value || !canUpdate.value || planId.value !== item.id.value || !editPlan.value || planConflict.value || detailsDirty.value || estimateDirty.value || verificationDirty.value || handoffDirty.value || returnDirty.value || acknowledgementPending.value) return
  if ([editPlan.value.startDate,editPlan.value.dueDate].some(value=>value && !validDueDate(value))) { error.value='请输入 1000-01-01 至 9999-12-31 的有效日期。'; return }
  if (!editPlan.value.title.trim() || (editPlan.value.startDate && editPlan.value.dueDate && editPlan.value.dueDate < editPlan.value.startDate)) { error.value = '请填写标题，且结束日期不能早于开始日期。'; return }
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const updated = await workflowRequest<Item>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`, 'PUT', {
      expectedVersion: planVersion.value, title: editPlan.value.title, priority: editPlan.value.priority, startDate: editPlan.value.startDate || null, dueDate: editPlan.value.dueDate || null,
    })
    if(!isCurrent())return
    items.value = items.value?.map(value => value.id.value === updated.id.value ? updated : value) ?? []
    planVersion.value = updated.version; if (detailsId.value === item.id.value && !detailsDirty.value) detailVersion.value = updated.version
    editPlan.value.title = updated.title; originalPlan.value = { ...editPlan.value }; planConflict.value = false; latestPlan.value = null
    planCache.value = { ...planCache.value, [item.id.value]: { title: updated.title, priority: editPlan.value.priority, startDate: editPlan.value.startDate || null, dueDate: editPlan.value.dueDate || null } }
    if(acknowledgedPlan.value?.id===item.id.value)acknowledgedPlan.value={id:item.id.value,dueDate:editPlan.value.dueDate || null}
    if (appliedCriteria.value.priority !== 'ALL' || appliedCriteria.value.dueFrom || appliedCriteria.value.dueTo || appliedCriteria.value.keyword) notifyExternalTasks({tenant:tenant.value.trim(),project:project.value.trim()})
    planHistoryId.value = null; notice.value = '计划已保存'
  } catch (cause) { if(!isCurrent())return;
    if (cause instanceof WorkflowError && cause.status === 409) { planConflict.value = true; latestPlan.value = null; error.value = '工作项已被修改，请保留当前内容并核对最新版本。' }
    else if (cause instanceof WorkflowError && cause.status === 400) error.value = '计划信息无效，请检查标题和日期。'
    else failed(cause)
  } finally { if(isCurrent())busy.value = false }
}
async function loadLatestPlan(item: Item): Promise<void> {
  if (!canQuery.value || planId.value !== item.id.value || !planConflict.value) return
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''
  try { const response = await workflowRequest<PlanView>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan`); if(!isCurrent())return; latestPlan.value = response }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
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
  const isCurrent=captureRequestScope()
  busy.value = true; error.value = ''; notice.value = ''
  try { const response = await workflowRequest<PlanEvent[]>(props.accessToken, `${path.value}/${encodeURIComponent(item.id.value)}/plan/history`); if(!isCurrent())return; planEvents.value = response; planHistoryId.value = item.id.value }
  catch (cause) { if(!isCurrent())return; failed(cause) } finally { if(isCurrent())busy.value = false }
}
</script>

<template>
  <section id="work-item-workspace" class="content-panel ai-workspace" aria-labelledby="work-items-title">
    <h3 id="work-items-title" :class="{ 'sr-only': !!selection }">工作项</h3>
    <div v-if="compact" class="work-item-toolbar">
      <div class="review-actions work-item-primary-actions"><button v-if="viewMode==='list'" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @click="refresh" aria-label="刷新列表" title="刷新列表" data-refresh><RefreshCw :size="16" aria-hidden="true" /></button><button v-if="timeEnabled && (selection?.permissions?.includes('VIEW_PROJECT_TIME') || (timeActivityDirectoryEnabled && selection?.permissions?.includes('MANAGE_PROJECT')))" class="button button-secondary" type="button" :disabled="timeDirty" @click="timeItem = null; initialProjectTimeRange = null; projectTimeEpoch++; projectTimeOpen = true"><Clock3 :size="16" aria-hidden="true" />项目工时管理</button><div v-if="hierarchyEnabled && selection" class="requirement-view-tabs" role="group" aria-label="工作项视图"><button class="button button-secondary" :aria-pressed="viewMode==='list'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('list')"><List :size="16" aria-hidden="true" />列表</button><button class="button button-secondary" :aria-pressed="viewMode==='tree'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('tree')"><ListTree :size="16" aria-hidden="true" />工作项树</button></div><button v-if="items && viewMode==='list' && exportEnabled && plannedListEnabled" type="button" class="button button-secondary" :disabled="!canQuery || !canSwitchProject() || filtersPending" @click="startExport"><Download :size="16" aria-hidden="true" />导出工作项</button></div>
      <button v-if="canCreate" class="button button-primary" type="button" :aria-expanded="createOpen" @click="createOpen = !createOpen"><Plus v-if="!createOpen" :size="16" aria-hidden="true" />{{ createOpen ? '收起新建' : '新建工作项' }}</button>
    </div>
    <form v-show="!compact || createOpen" class="workspace-form" @submit.prevent="create">
      <div v-if="!selection" class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="工作项租户标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty" required /></label>
        <label>项目标识<input v-model="project" aria-label="工作项项目标识" :disabled="busy || !!requestId || !!selection || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty" required /></label>
      </div>
      <label v-if="canCreate">工作项类型<select v-model="itemType" aria-label="工作项类型" :disabled="busy || !!requestId"><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <label v-if="canCreate && itemType==='DEFECT' && (initialSeverityEnabled || newSeverity)">严重程度<select v-model="newSeverity" aria-label="新工作项严重程度" :disabled="busy || !!requestId || !initialSeverityEnabled"><option value="">未设置</option><option value="CRITICAL">致命</option><option value="MAJOR">严重</option><option value="NORMAL">一般</option><option value="MINOR">轻微</option></select></label><label v-if="canCreate">工作项标题<input v-model="title" aria-label="工作项标题" :disabled="busy || !!requestId" maxlength="255" required /></label>
      <template v-if="canCreate && ((standaloneInitialPlanEnabled && canUpdate) || createPlanned || newAssignee || newStart || newDue || newPriority!=='NORMAL')"><div class="new-work-plan"><label v-if="standaloneInitialPriorityEnabled || newPriority!=='NORMAL'">优先级<select v-model="newPriority" aria-label="新工作项优先级" :disabled="busy || !!requestId || !standaloneInitialPriorityEnabled || !canUpdate"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option><option value="URGENT">紧急</option></select></label><div class="new-work-assignee"><span>负责人</span><button class="button button-secondary" type="button" aria-label="选择新工作项负责人" :title="newAssignee?.issuer" :disabled="busy || !!requestId || !standaloneInitialPlanEnabled || !canUpdate" @click="searchNewMembers">{{newAssignee ? newAssigneeLabel || newAssignee.displayName || newAssignee.subject : '选择负责人'}}</button></div><label>计划开始<input v-model="newStart" type="date" min="1000-01-01" max="9999-12-31" aria-label="新工作项计划开始" :disabled="busy || !!requestId || !standaloneInitialPlanEnabled || !canUpdate" /></label><label>计划完成<input v-model="newDue" type="date" min="1000-01-01" max="9999-12-31" aria-label="新工作项计划完成" :disabled="busy || !!requestId || !standaloneInitialPlanEnabled || !canUpdate" /></label></div><div v-if="choosingNewMember" class="workspace-form"><label>搜索项目成员<input v-model="newMemberQuery" aria-label="搜索新工作项负责人" :disabled="busy" @keydown.enter.prevent="searchNewMembers" /></label><button type="button" class="button button-secondary" :disabled="busy" @click="searchNewMembers">搜索</button><div class="review-actions"><button v-for="member in newMembers" :key="JSON.stringify([member.issuer,member.subject])" type="button" class="button button-secondary" :title="member.issuer" :aria-label="`新建负责人 ${memberLabel(member,newMembers)}`" @click="chooseNewAssignee(member)">{{memberLabel(member,newMembers)}}</button><button type="button" class="button button-secondary" @click="newAssignee=null;choosingNewMember=false">暂不分派</button><button type="button" class="button button-secondary" @click="choosingNewMember=false">取消选择</button></div><p v-if="newMembers && !newMembers.length && !newMembersIncomplete">没有找到项目成员。</p><p v-if="newMembersIncomplete">成员结果可能不完整。 <button v-if="!memberPages.new.done" type="button" class="button button-secondary" :disabled="busy || newMemberQuery.trim() !== memberPages.new.query" @click="moreLocalMembers('new')">查找更多本地负责人</button><span v-else>本地成员已查找完毕。</span></p></div></template><p v-if="(createPlanned || newAssignee || newStart || newDue || newPriority!=='NORMAL') && (!standaloneInitialPlanEnabled || !canUpdate || (newPriority!=='NORMAL' && !standaloneInitialPriorityEnabled))" class="workspace-alert" role="status">当前权限或服务能力已变化，暂不能提交带计划的创建请求。 <button v-if="!requestId" type="button" class="button button-secondary" @click="newAssignee=null;newStart='';newDue='';newPriority='NORMAL';choosingNewMember=false">清除计划</button></p>
      <div class="review-actions">
        <button v-if="canCreate" class="button button-primary" type="submit" :disabled="!canQuery || !title.trim() || createBlocked || choosingNewMember || !!((createPlanned || newAssignee || newStart || newDue || newPriority!=='NORMAL') && (!standaloneInitialPlanEnabled || !canUpdate || (newPriority!=='NORMAL' && !standaloneInitialPriorityEnabled)))">{{ busy ? '处理中…' : requestId ? '重试创建' : '创建工作项' }}</button>
        <button v-if="!compact" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" @click="refresh">查看工作项</button>
      </div>
      <p v-if="canCreate && title.trim() && createBlocked" class="workspace-meta" role="status">请先处理其他未保存的内容，再创建工作项。</p>
      <p v-if="requestId && (error || createRestored || createStorageWarning)" class="workspace-meta">{{createRestored ? '已恢复未确认的创建请求，请重试核对。' : '请求结果尚未确认，请重试以核对，避免重复创建。'}}<span v-if="createStorageWarning"> 当前浏览器无法保存重试信息，请勿刷新页面。</span></p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }} <button v-if="createRecoveryBlocked" class="button button-secondary" type="button" :disabled="busy" @click="restoreCreate()">重新核对权限</button></p>
    <div v-if="workflowError" class="workspace-alert" role="alert">流程规则暂不可用，状态操作已暂停。 <button class="button button-secondary" type="button" :disabled="workflowLoading" @click="loadWorkflowRules">重试加载规则</button></div>
    <div v-if="quickPending" class="workspace-alert" role="status">状态结果尚未确认，请重试同一请求。 <button class="button button-secondary" type="button" :disabled="busy || !accessToken || !canRetryQuickStatus" @click="retryQuickStatus">重试状态变更</button><p v-if="quickPending.request.reason" class="status-recovery-reason">{{ quickPending.verifierReopen ? '重开说明' : quickPending.request.status === 'BLOCKED' ? '阻塞原因' : '恢复说明' }}：{{ quickPending.request.reason }}</p></div>
    <p v-if="notice && !(compact && detailsId)" class="workspace-notice" role="status">{{ notice }}</p>
    <p v-if="viewMode==='list' && externalTasksChanged && items" class="workspace-notice" role="status">工作项可能有变化，请更新当前结果或重新应用筛选。 <button v-if="!detailsId" class="button button-secondary" type="button" :disabled="!canSwitchProject()" @click="refreshAppliedIteration">更新当前结果</button></p>
    <button v-if="!compact && timeEnabled && (selection?.permissions?.includes('VIEW_PROJECT_TIME') || (timeActivityDirectoryEnabled && selection?.permissions?.includes('MANAGE_PROJECT')))" class="button button-secondary" type="button" :disabled="timeDirty" @click="timeItem = null; initialProjectTimeRange = null; projectTimeEpoch++; projectTimeOpen = true">项目工时管理</button>
    <TimeEntryPanel :approval-queue-enabled="timeApprovalQueueEnabled" :approval-enabled="timeApprovalEnabled" :period-lock-enabled="timePeriodLockEnabled" v-if="(timeItem || projectTimeOpen) && timeEnabled && !(compact && detailsId && timeItem?.id.value === detailsId)" :key="timeItem?.id.value ?? `project-time-${projectTimeEpoch}`" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="timeItem?.id.value ?? ''" :title="timeItem?.title ?? '项目工时'" :initial-range="timeItem ? null : initialProjectTimeRange" :can-open-work-item="canQuery" @open-work-item="openTimeWorkItem" :initial-registration-date="timeItem ? initialRegistrationDate : null" :activity-filter-enabled="timeActivityFilterEnabled" :can-log="!!timeItem && (!selection?.permissions || selection.permissions.includes('LOG_TIME'))" :can-manage="!!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :can-manage-records="!!selection?.permissions?.includes('MANAGE_PROJECT_TIME')" :can-configure-activities="!!timeActivityDirectoryEnabled && !!selection?.permissions?.includes('MANAGE_PROJECT')" :activity-directory-enabled="!!timeActivityDirectoryEnabled" :change-retry-enabled="!!timeChangeRetryEnabled" @dirty-change="timeDirty = $event" @draft-change="timeDraft = $event" @close="closeTimePanel" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
    <div v-if="recoveredDraft && (!compact || !detailsId)" class="workspace-form"><p>未保存内容仅留在当前页面，请及时复制保存。</p><label>未保存草稿<textarea :value="formatRecoveryDraft(recoveredDraft)" aria-label="未保存草稿" readonly rows="6" /></label><div class="review-actions"><button v-if="!reauthenticationRequired" class="button button-secondary" type="button" @click="recoveredDraft = ''">清除本地草稿</button><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button></div></div>
    <div v-if="!compact && hierarchyEnabled && selection" class="requirement-view-tabs" role="group" aria-label="工作项视图"><button class="button button-secondary" :aria-pressed="viewMode==='list'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('list')">列表</button><button class="button button-secondary" :aria-pressed="viewMode==='tree'" :disabled="!canSwitchProject() || !!detailsId" @click="showView('tree')">工作项树</button></div>
    <RequirementTree :local-names-enabled="localNamesEnabled" :public-number-enabled="publicNumberEnabled" v-if="hierarchyEnabled && selection" v-show="viewMode==='tree'" ref="treeView" :access-token="accessToken" :selection="selection" :active="!!active && viewMode==='tree'" kind="work-item" @open="openAssigned($event.id)" @access-denied="treeDenied" />
    <section v-if="customExportOpen && viewMode==='list' && !detailsId" class="workspace-form" aria-label="导出字段选择"><div class="section-heading"><strong>选择导出字段</strong><button type="button" class="button button-secondary" :disabled="busy" @click="customExportOpen=false">关闭</button></div><p v-if="customFieldsLoading" role="status">加载字段…</p><p v-if="customFieldsError" role="alert">{{customFieldsError}} <button type="button" class="button button-secondary" @click="loadCustomFilterFields">重试</button></p><p v-if="customFilterFields && !customFilterFields.length">没有自定义字段，可直接导出。</p><div v-if="customFilterFields?.length" class="review-actions"><label v-for="field in customFilterFields" :key="field.id"><input v-model="customExportFields" type="checkbox" :value="field.id" :disabled="busy" /> {{field.name}}{{field.enabled?'':'（已停用）'}}</label></div><button type="button" class="button button-primary" :disabled="busy || customFieldsLoading || !!customFieldsError || !customFilterFields || filtersPending" @click="exportItems">确认导出</button></section>
    <div v-if="items" v-show="viewMode==='list' || !!detailsId" class="workspace-history" aria-label="工作项列表"><button v-if="!compact && exportEnabled && plannedListEnabled" type="button" class="button button-secondary" :disabled="!canQuery || !canSwitchProject() || filtersPending" @click="startExport">导出工作项</button>
      <p v-if="!compact">工作项（按创建时间从新到旧）</p>
      <details class="work-list-filter-disclosure" :open="!compact || undefined">
        <summary><ListFilter :size="16" aria-hidden="true" />筛选工作项</summary>
      <div class="workspace-form" :class="{ 'compact-filters': compact }">
      <label v-if="iterationEnabled">迭代 <select v-model="iterationFilter" aria-label="迭代筛选" :disabled="!canQuery || !canSwitchProject()" @focus="loadIterationChoices()"><option value="">全部迭代</option><option v-if="iterationFallback && iterationFilter===iterationFallback.id && !iterationChoices?.some(choice=>choice.id===iterationFallback!.id)" :value="iterationFallback.id">{{iterationFallback.name}}</option><option v-for="choice in iterationChoices" :key="choice.id" :value="choice.id">{{choice.name}}</option></select></label><span v-if="iterationLoading" role="status">加载迭代…</span><button v-if="iterationEnabled && iterationChoiceCursor" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject() || iterationLoading" @click="loadIterationChoices(true)">更多迭代</button>
      <label v-if="priorityFilterEnabled && plannedListEnabled">优先级 <select v-model="priorityFilter" aria-label="项目工作项优先级筛选" :disabled="!canQuery || !canSwitchProject()"><option value="ALL">全部优先级</option><option value="URGENT">紧急</option><option value="HIGH">高</option><option value="NORMAL">普通</option><option value="LOW">低</option></select></label><label v-if="severityEnabled && plannedListEnabled">严重程度 <select v-model="severityFilter" aria-label="缺陷严重程度筛选" :disabled="!canQuery || !canSwitchProject()"><option value="ALL">全部严重程度</option><option value="CRITICAL">致命</option><option value="MAJOR">严重</option><option value="NORMAL">一般</option><option value="MINOR">轻微</option><option value="UNSET">未设置</option></select></label><label>筛选类型 <select v-model="typeFilter" aria-label="筛选工作项类型" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked"><option value="ALL">全部</option><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label>
      <div v-if="customFieldFilterEnabled" class="workspace-row"><label>自定义字段<select v-model="customFieldId" aria-label="自定义字段筛选" :disabled="!canQuery || !canSwitchProject()" @focus="loadCustomFilterFields" @change="customFieldValue='';customFieldEmpty=false"><option value="">全部字段</option><option v-for="field in customFilterFields" :key="field.id" :value="field.id">{{field.name}}{{field.enabled?'':'（已停用）'}}</option></select></label><label v-if="customFieldId"><input v-model="customFieldEmpty" type="checkbox" aria-label="筛选未填写字段" :disabled="!canQuery || !canSwitchProject()" /> 未填写</label><label v-if="customFieldId && !customFieldEmpty">字段值<select v-if="selectedCustomFilterField?.type==='BOOLEAN'" v-model="customFieldValue" aria-label="自定义字段筛选值" :disabled="!canQuery || !canSwitchProject()"><option value="">请选择</option><option value="true">是</option><option value="false">否</option></select><template v-else><input v-model="customFieldValue" aria-label="自定义字段筛选值" :type="selectedCustomFilterField?.type==='DATE'?'date':'text'" :list="selectedCustomFilterField?.type==='SELECT'?'custom-field-filter-options':undefined" maxlength="2000" :disabled="!canQuery || !canSwitchProject()" @keydown.enter.prevent="refresh" /><datalist v-if="selectedCustomFilterField?.type==='SELECT'" id="custom-field-filter-options"><option v-for="option in selectedCustomFilterField.options" :key="option" :value="option" /></datalist></template></label><span v-if="customFieldId && !customFieldEmpty" class="workspace-meta">{{selectedCustomFilterField?.type==='TEXT'?'包含匹配':selectedCustomFilterField?.type==='NUMBER'?'数值相等':'完整值匹配'}}</span><span v-if="customFieldsLoading" role="status">加载字段…</span><span v-if="customFieldsError" role="status">{{customFieldsError}} <button type="button" class="button button-secondary" :disabled="customFieldsLoading" @click="loadCustomFilterFields">重试</button></span></div>
      <div v-if="dueDateFilterEnabled && plannedListEnabled" class="workspace-row"><label>计划完成从<input v-model="dueFromFilter" type="date" aria-label="计划完成日期起" :disabled="!canQuery || !canSwitchProject()" /></label><label>至<input v-model="dueToFilter" type="date" aria-label="计划完成日期止" :disabled="!canQuery || !canSwitchProject()" /></label></div>
      <div class="workspace-row"><label>状态<select v-model="statusFilter" aria-label="工作项状态筛选" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked"><option value="ALL">全部状态</option><option value="UNFINISHED">未完成</option><option value="TODO">待处理</option><option value="IN_PROGRESS">进行中</option><option value="BLOCKED">已阻塞</option><option value="READY_FOR_TEST">待复测</option><option value="DONE">已完成</option></select></label><label>关键字<input v-model="keywordFilter" aria-label="工作项关键字" maxlength="120" @keydown.enter.prevent="refresh" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" /></label></div>
      <div v-if="!compact" class="workspace-row"><label>筛选：身份签发方<input v-model="issuerFilter" aria-label="负责人身份签发方筛选" maxlength="255" :disabled="unassignedFilter || busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" /></label><label>筛选：负责人账号<input v-model="subjectFilter" aria-label="负责人账号筛选" maxlength="255" :disabled="unassignedFilter || busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" /></label></div>
      <label class="work-unassigned-filter"><input v-model="unassignedFilter" type="checkbox" aria-label="仅显示未分派" :disabled="!canQuery || !canSwitchProject()" @change="if(unassignedFilter){issuerFilter='';subjectFilter='';memberChoices=null}" /> 仅显示未分派</label>
      <div class="workspace-row"><label>搜索负责人<input v-model="memberQuery" aria-label="搜索负责人" maxlength="120" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" /></label><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" @click="searchMembers">搜索项目成员</button></div>
      <div v-if="memberChoices" class="workspace-history"><p v-if="!memberChoices.length && !membersIncomplete">没有找到可选成员。</p><p v-if="membersIncomplete">结果可能不完整。 <button v-if="!memberPages.filter.done" type="button" class="button button-secondary" :disabled="busy || memberQuery.trim() !== memberPages.filter.query" @click="moreLocalMembers('filter')">查找更多本地筛选成员</button><span v-else>本地成员已查找完毕。</span></p><div class="review-actions"><button v-for="member in memberChoices" :key="JSON.stringify([member.issuer, member.subject])" class="button button-secondary member-choice" type="button" :aria-label="`选择成员 ${filterMemberLabel(member)}（${member.issuer}）`" :title="member.issuer" @click="chooseFilterMember(member)">{{ filterMemberLabel(member) }}</button></div></div>
      <p v-if="compact && subjectFilter" class="workspace-meta" :title="issuerFilter">负责人：{{ selectedFilterLabel }} <button class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" aria-label="清除负责人筛选" @click="issuerFilter='';subjectFilter='';selectedFilterMember=null;memberQuery=''">清除</button></p>
      <div class="review-actions"><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" @click="refresh">应用筛选</button><button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || detailSwitchBlocked" @click="clearFilters">清除筛选</button></div>
      <p v-if="filtersPending" class="workspace-meta">筛选条件已修改，当前列表仍显示上次应用的结果。</p>
      </div>
      </details>
      <p v-if="!items.length">当前筛选条件下暂无工作项。</p><p v-else-if="!filteredItems.length">当前筛选条件下暂无工作项。</p>
      <div v-if="canUpdate && filteredItems.length" class="review-actions bulk-actions"><button class="button button-secondary" type="button" :disabled="!canSwitchProject()" @click="bulkSelected=filteredItems.slice(0,50).map(item=>item.id.value)">选择当前列表{{filteredItems.length>50 ? '前 50 项' : ''}}</button><button v-if="bulkSelected.length" class="button button-secondary" type="button" :disabled="!canSwitchProject()" @click="bulkSelected=[]">清除选择</button></div>
      <WorkItemBulkPlan :iteration-enabled="iterationEnabled" :version-enabled="targetVersionEnabled" v-if="canUpdate && bulkSelected.length" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :items="filteredItems.filter(item=>bulkSelected.includes(item.id.value)).map(item=>({id:item.id.value,title:item.title}))" :blocked="!bulkDirty && !canSwitchProject()" @dirty-change="bulkDirty=$event" @changed="notifyExternalTasks({tenant:tenant.trim(),project:project.trim()})" @access-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
      <p v-if="numbersUnavailable && items?.length" class="workspace-meta" role="status">部分编号暂不可用。</p><div v-if="filteredItems.length" :inert="bulkDirty" :class="{ 'record-list': compact }" :role="compact ? 'table' : undefined" :aria-label="compact ? '项目工作项' : undefined"><div v-if="compact" class="record-head record-work" role="row"><span role="columnheader">工作项</span><span role="columnheader">状态</span><span role="columnheader">负责人</span><span role="columnheader">操作</span></div><ul :role="compact ? 'rowgroup' : undefined"><li v-for="item in filteredItems" :key="item.id.value" class="work-item-row" :role="compact ? 'row' : undefined">
        <div :class="{ 'record-summary record-work': compact }"><div class="work-item-main"><span :role="compact ? 'cell' : undefined" class="record-title"><input v-if="canUpdate" v-model="bulkSelected" type="checkbox" :value="item.id.value" :aria-label="`选择 ${item.title}`" :disabled="bulkDirty || !canSwitchProject()" /> <span class="count-chip">{{ item.type === 'DEFECT' ? '缺陷' : '任务' }}</span> <span v-if="listNumbers[item.id.value]" class="workspace-meta">{{item.type==='DEFECT'?'BUG':'TASK'}}-{{String(listNumbers[item.id.value]).padStart(5,'0')}}</span> <button v-if="compact" class="record-title-button" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailSwitchBlocked" :aria-label="`查看详情 ${item.title}`" :title="item.title" @click="openDetails(item, $event.currentTarget as HTMLElement)">{{ item.title }}</button><strong v-else>{{ item.title }}</strong><small v-if="severityEnabled && plannedListEnabled && item.type==='DEFECT'">严重程度：{{severityCache[item.id.value] ? severityLabels[severityCache[item.id.value]!] : '未设置'}}</small><small v-if="planCache[item.id.value]">优先级：{{ priorityText(planCache[item.id.value]!.priority) }} · 计划：{{ planCache[item.id.value]!.startDate ?? '未定' }} 至 {{ planCache[item.id.value]!.dueDate ?? '未定' }}</small></span><span :role="compact ? 'cell' : undefined"><span class="count-chip">{{ statusLabel(item.status) }}</span></span><span :role="compact ? 'cell' : undefined" :title="item.assigneeIssuer ?? ''">{{ compact ? assigneeName(item) : `负责人：${assigneeName(item)}` }}</span></div>
        <div class="work-item-buttons" :role="compact ? 'cell' : undefined">
          <button v-if="!compact" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailSwitchBlocked" :aria-label="`查看详情 ${item.title}`" @click="openDetails(item)">{{ detailsId === item.id.value ? '收起详情' : '查看详情' }}</button>
          <button v-if="compact && canChangeStatus(item) && allowed(item,nextStatus(item)) && item.status !== 'READY_FOR_TEST'" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" :aria-label="`${actionLabel(item)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item) }}</button>
          <button v-if="compact && canUpdate" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派</button>
          <button v-if="compact" class="button button-secondary" type="button" :aria-label="`更多操作 ${item.title}`" :aria-expanded="expandedActionsId === item.id.value" @click="expandedActionsId = expandedActionsId === item.id.value ? null : item.id.value">更多</button>
          <div v-show="!compact || expandedActionsId === item.id.value" class="work-item-more" @click="compact && (expandedActionsId=null)" @keydown.esc.stop.prevent="closeActionsOnEscape($event)">
          <button v-if="timeEnabled" class="button button-secondary" type="button" :disabled="timeDirty" :aria-label="`工时 ${item.title}`" @click="projectTimeOpen = false; initialRegistrationDate = null; timeItem = item">工时</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !!assigningId || !!linkingId || !!blockingId" :aria-label="`查看计划 ${item.title}`" @click="openPlan(item)">{{ planId === item.id.value ? '收起计划' : '查看计划' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || (commentDirty && commentsId !== item.id.value)" :aria-label="`查看评论 ${item.title}`" @click="showComments(item)">{{ commentsId === item.id.value ? '收起评论' : '查看评论' }}</button>
          <button v-if="!compact && canChangeStatus(item) && allowed(item,nextStatus(item)) && item.status !== 'READY_FOR_TEST'" class="button button-secondary" type="button" :disabled="!canQuery || !!requestId || !!blockingId || detailsDirty || planDirty || commentDirty || verificationDirty" :aria-label="`${actionLabel(item)} ${item.title}`" @click="changeStatus(item)">{{ actionLabel(item) }}</button>
          <button v-if="canUpdate && allowed(item,'BLOCKED') && (item.status === 'TODO' || item.status === 'IN_PROGRESS')" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || !!assigningId || !!linkingId || detailsDirty || planDirty || commentDirty" :aria-label="`标记阻塞 ${item.title}`" @click="blockingId = item.id.value; blockReason = ''; blockMode='block'">标记阻塞</button>
          <button v-if="resumeReasonEnabled && canUpdate && allowed(item,'IN_PROGRESS') && item.status === 'BLOCKED'" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject()" :aria-label="`恢复并记录说明 ${item.title}`" @click="blockingId = item.id.value; blockReason = ''; blockMode='resume'">恢复并记录说明</button>
          <button v-if="!compact && canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || detailsDirty || planDirty || commentDirty" :aria-label="`分派负责人 ${item.title}`" @click="editAssignee(item)">分派负责人</button>
          <button v-if="requirementLinksEnabled && canUpdate" class="button button-secondary" type="button" :disabled="busy || !!requestId || !!blockingId || detailsDirty || planDirty || commentDirty" :aria-label="`关联需求 ${item.title}`" @click="editLink(item)">关联需求</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联 ${item.title}`" @click="showLink(item)">查看关联</button>
          <button v-if="requirementLinksEnabled" class="button button-secondary" type="button" :disabled="busy || !!linkingId || !!assigningId" :aria-label="`查看关联记录 ${item.title}`" @click="showLinkHistory(item)">关联记录</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!requestId || !accessToken" :aria-label="`查看记录 ${item.title}`" @click="showHistory(item)">{{ historyId === item.id.value ? '收起记录' : '查看记录' }}</button>
          <button class="button button-secondary" type="button" :disabled="busy || !!assigningId" :aria-label="`查看分派记录 ${item.title}`" @click="showAssignmentHistory(item)">{{ assignmentHistoryId === item.id.value ? '收起分派记录' : '分派记录' }}</button>
          </div>
        </div>
        </div>
        <div v-if="blockingId === item.id.value && !(compact && detailsId===item.id.value)" class="workspace-form"><label>{{ blockMode==='reopen' ? '重开说明（选填）' : blockMode==='resume' ? '恢复说明' : '阻塞原因' }}<textarea v-model="blockReason" :aria-label="blockMode==='reopen' ? '重开说明' : blockMode==='resume' ? '恢复说明' : '阻塞原因'" maxlength="1000" :disabled="busy || !!statusPending" rows="3" /></label><div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery || (blockMode!=='reopen' && !blockReason.trim()) || (blockMode==='reopen' ? item.status!=='DONE' : blockMode==='resume' ? item.status !== 'BLOCKED' : item.status === 'BLOCKED' || item.status === 'DONE')" @click="saveBlock(item)">{{ statusUncertain ? '重试状态变更' : blockMode==='reopen' ? '确认重开' : blockMode==='resume' ? '确认恢复' : '确认阻塞' }}</button><button class="button button-secondary" type="button" :disabled="busy || !!statusPending" @click="blockingId = null; blockReason = ''; blockMode='block'">{{ blockMode==='reopen' ? '取消重开' : blockMode==='resume' ? '取消恢复' : '取消阻塞' }}</button></div><p v-if="statusUncertain" class="workspace-alert" role="status">状态结果尚未确认，请重试同一请求。</p></div>
        <div v-if="planId === item.id.value && editPlan" class="workspace-form">
          <label>标题<input v-model="editPlan.title" aria-label="计划标题" :disabled="busy || !canUpdate || detailsDirty" maxlength="255" /></label>
          <label>优先级<select v-model="editPlan.priority" aria-label="优先级" :disabled="busy || !canUpdate || detailsDirty"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option><option value="URGENT">紧急</option></select></label>
          <div class="workspace-row"><label>计划开始日期<input v-model="editPlan.startDate" min="1000-01-01" max="9999-12-31" aria-label="计划开始日期" type="date" :disabled="busy || !canUpdate || detailsDirty" /></label><label>计划结束日期<input v-model="editPlan.dueDate" min="1000-01-01" max="9999-12-31" aria-label="计划结束日期" type="date" :disabled="busy || !canUpdate || detailsDirty" /></label></div>
          <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || !planDirty || planConflict || detailsDirty" @click="savePlan(item)">保存计划</button><button v-if="planReturnDetailId===item.id.value" class="button button-secondary" type="button" :disabled="busy || planDirty" @click="returnToPlanDetail(item)">返回详情</button><button v-if="planDirty" class="button button-secondary" type="button" :disabled="busy" @click="editPlan = originalPlan ? { ...originalPlan } : null">放弃计划修改</button><button class="button button-secondary" type="button" :disabled="busy || planDirty" @click="showPlanHistory(item)">查看计划记录</button><button v-if="planConflict" class="button button-secondary" type="button" :disabled="busy" @click="loadLatestPlan(item)">查看最新计划</button></div>
          <div v-if="latestPlan" class="workspace-history"><p>最新计划（第 {{ latestPlan.version }} 版）</p><p>{{ latestPlan.plan.title }} · {{ priorityText(latestPlan.plan.priority) }} · {{ latestPlan.plan.startDate ?? '未定' }} 至 {{ latestPlan.plan.dueDate ?? '未定' }}</p><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebasePlan">基于最新版本继续编辑</button></div>
        </div>
        <div v-if="commentsId === item.id.value" class="workspace-form"><p>评论</p><template v-if="canUpdate"><label>评论内容<textarea v-model="commentBody" aria-label="评论内容" :disabled="busy || !!commentRequestId" rows="3" /></label><button class="button button-primary" type="button" :disabled="!canQuery || !commentBody.trim()" @click="addComment(item)">{{ commentRequestId ? '重试发表评论' : '发表评论' }}</button><p v-if="commentRequestId">提交结果尚未确认，请重试以避免重复发表。</p></template><p v-if="!comments.length">暂无评论。</p><div v-for="comment in comments" :key="comment.id" class="work-item-events"><p>{{ comment.actorSubject }} · {{ new Date(comment.createdAt).toLocaleString() }}</p><p>{{ comment.body }}</p></div><button v-if="commentCursor" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadOlderComments(item)">加载更早评论</button></div>
        <div v-if="planHistoryId === item.id.value" class="work-item-events"><p v-if="!planEvents.length">暂无计划修改记录。</p><div v-for="event in planEvents" :key="event.version"><p>{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · 第 {{ event.version }} 版</p><p>标题：{{ event.previous.title }} → {{ event.current.title }}</p><p>优先级：{{ priorityText(event.previous.priority) }} → {{ priorityText(event.current.priority) }}</p><p>开始：{{ event.previous.startDate ?? '未定' }} → {{ event.current.startDate ?? '未定' }}；结束：{{ event.previous.dueDate ?? '未定' }} → {{ event.current.dueDate ?? '未定' }}</p></div></div>
        <div v-if="detailsId === item.id.value && editDetails" :class="{ 'detail-overlay': compact }" @keydown.esc.stop.prevent="compact && dismissDetails()" @keydown.tab="compact && trapDetailFocus($event)">
          <section class="workspace-form" :class="{ 'detail-panel': compact }" :role="compact ? 'dialog' : undefined" :aria-modal="compact ? 'true' : undefined" :aria-label="compact ? item.title : undefined">
          <div v-if="compact" class="detail-panel-header"><div><span class="workspace-meta">{{ item.type === 'DEFECT' ? '缺陷' : '任务' }} · <ObjectNumber v-if="publicNumberEnabled && selection" :access-token="accessToken" :selection="selection" :kind="item.type === 'DEFECT' ? 'BUG' : 'TASK'" :object-id="item.id.value" @access-denied="status => status===401 ? emit('session-expired') : dismissDetails()" /></span><h2>{{ item.title }}</h2></div><button class="button button-secondary" type="button" @click="shareWorkItem(item.id.value)">复制链接</button><button class="detail-close" type="button" aria-label="关闭详情" :disabled="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @click="dismissDetails()">×</button></div><label v-if="shareFailed && selection && shareLinkItem===JSON.stringify([selection.tenant,selection.project,item.id.value])">工作项链接<input :value="shareLink" aria-label="工作项链接" readonly @focus="($event.target as HTMLInputElement).select()" /></label>
          <div v-if="selection && msgFlowSourceEnabled" class="review-actions"><MsgFlowDiscussionSource :origin="msgFlowOrigin" :access-token="accessToken" :tenant="selection.tenant" :project="selection.project" :work-item-id="item.id.value" @session-expired="emit('session-expired')" /></div>
          <a v-else-if="discussionUrl(item.id.value)" class="button button-secondary discussion-return" :href="discussionUrl(item.id.value)" target="_blank" rel="noopener noreferrer">查看关联讨论</a>
          <div v-if="compact" class="review-actions"><span class="count-chip">{{ statusLabel(item.status) }}</span><button v-if="canChangeStatus(item) && allowed(item,nextStatus(item)) && item.status !== 'READY_FOR_TEST' && handoffId !== item.id.value" class="button button-secondary" type="button" :disabled="!canQuery || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending || !!blockingId" @click="changeStatus(item)">{{ actionLabel(item) }}</button><button v-if="timeEnabled && !timeItem && (!selection?.permissions || selection.permissions.includes('LOG_TIME'))" class="button button-secondary" type="button" :disabled="busy || !!linkUpgrade || detailsDirty || planDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @click="projectTimeOpen = false; initialRegistrationDate = null; timeItem = item">登记工时</button></div>
        <div v-if="compact && detailsId===item.id.value && blockingId===item.id.value" class="workspace-form"><label>{{ blockMode==='reopen' ? '重开说明（选填）' : blockMode==='resume' ? '恢复说明' : '阻塞原因' }}<textarea v-model="blockReason" :aria-label="blockMode==='reopen' ? '重开说明' : blockMode==='resume' ? '恢复说明' : '阻塞原因'" maxlength="1000" :disabled="busy || !!statusPending" rows="3" /></label><div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery || (blockMode!=='reopen' && !blockReason.trim()) || (blockMode==='reopen' ? item.status!=='DONE' : blockMode==='resume' ? item.status !== 'BLOCKED' : item.status === 'BLOCKED' || item.status === 'DONE')" @click="saveBlock(item)">{{ statusUncertain ? '重试状态变更' : blockMode==='reopen' ? '确认重开' : blockMode==='resume' ? '确认恢复' : '确认阻塞' }}</button><button class="button button-secondary" type="button" :disabled="busy || !!statusPending" @click="blockingId = null; blockReason = ''; blockMode='block'">{{ blockMode==='reopen' ? '取消重开' : blockMode==='resume' ? '取消恢复' : '取消阻塞' }}</button></div><p v-if="statusUncertain" class="workspace-alert" role="status">状态结果尚未确认，请重试同一请求。</p></div>
          <p v-if="compact && notice" class="workspace-meta" role="status">{{ notice }}</p>
          <p v-if="compact && detailsDirty" class="workspace-meta">保存或放弃修改后可关闭。</p><p v-if="compact && error" class="workspace-alert" role="alert">{{ error }}</p>
          <div v-if="compact && recoveredDraft" class="workspace-form"><p>请先复制保存未提交的内容。</p><label>未保存草稿<textarea :value="formatRecoveryDraft(recoveredDraft)" aria-label="未保存草稿" readonly rows="6" /></label><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" type="button" @click="recoveredDraft = ''">清除本地草稿</button></div>
          <TimeEntryPanel :approval-queue-enabled="timeApprovalQueueEnabled" :approval-enabled="timeApprovalEnabled" :period-lock-enabled="timePeriodLockEnabled" ref="timePanel" v-if="compact && timeEnabled && timeItem?.id.value === item.id.value" :key="timeItem.id.value" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="timeItem.id.value" :title="timeItem.title" :can-log="!selection?.permissions || selection.permissions.includes('LOG_TIME')" :can-manage="!!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :can-manage-records="!!selection?.permissions?.includes('MANAGE_PROJECT_TIME')" :can-configure-activities="!!timeActivityDirectoryEnabled && !!selection?.permissions?.includes('MANAGE_PROJECT')" :activity-directory-enabled="!!timeActivityDirectoryEnabled" :change-retry-enabled="!!timeChangeRetryEnabled" :initial-edit="initialTimeEdit" :initial-registration-date="initialRegistrationDate" compact @dirty-change="timeDirty = $event" @draft-change="timeDraft = $event" @close="closeCompactTime" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
          <DefectHandoff :allow-submit="allowed(item,'READY_FOR_TEST')" @workflow-stale="loadWorkflowRules" v-if="handoffId === item.id.value" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :status="item.status" :version="item.version" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty" @dirty-change="handoffDirty = $event" @draft-change="handoffDraft = $event" @changed="handoffChanged" @refreshed="verificationChanged" @cancel="cancelHandoff" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
          <label>工作说明<textarea v-model="editDetails.description" aria-label="工作说明" :disabled="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" rows="3" /></label>
          <template v-if="item.type === 'DEFECT'"><label>复现步骤<textarea v-model="editDetails.reproduction" aria-label="复现步骤" :disabled="busy || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" rows="3" /></label><label>期望结果<textarea v-model="editDetails.expected" aria-label="期望结果" :disabled="busy || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" rows="2" /></label><label>实际结果<textarea v-model="editDetails.actual" aria-label="实际结果" :disabled="busy || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || !canUpdate || planDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" rows="2" /></label></template>
          <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || !detailsDirty || planDirty || detailConflict || reauthenticationRequired" @click="saveDetails(item)">保存详情</button><button v-if="detailsDirty" class="button button-secondary" type="button" :disabled="busy" @click="editDetails = originalDetails ? { ...originalDetails } : null">放弃详情修改</button><button class="button button-secondary" type="button" :disabled="busy || !!linkUpgrade || detailsDirty" @click="showDetailHistory(item)">查看详情记录</button><button v-if="detailConflict" class="button button-secondary" type="button" :disabled="busy" @click="loadLatestDetails(item)">查看最新详情</button></div>
          <div v-if="latestDetails" class="workspace-history"><p>最新详情（第 {{ latestDetails.version }} 版）</p><p>工作说明：{{ latestDetails.details.description || '无' }}</p><template v-if="item.type === 'DEFECT'"><p>复现步骤：{{ latestDetails.details.reproduction || '无' }}</p><p>期望结果：{{ latestDetails.details.expected || '无' }}</p><p>实际结果：{{ latestDetails.details.actual || '无' }}</p></template><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebaseDetails">基于最新详情继续编辑</button></div>
          <div v-if="detailHistoryId === item.id.value" class="work-item-events"><p v-if="!detailEvents.length">暂无详情修改记录。</p><div v-for="event in detailEvents" :key="event.version"><p>{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · 第 {{ event.version }} 版</p><p>工作说明：{{ event.previous.description || '无' }} → {{ event.current.description || '无' }}</p><template v-if="item.type === 'DEFECT'"><p>复现步骤：{{ event.previous.reproduction || '无' }} → {{ event.current.reproduction || '无' }}</p><p>期望结果：{{ event.previous.expected || '无' }} → {{ event.current.expected || '无' }}</p><p>实际结果：{{ event.previous.actual || '无' }} → {{ event.current.actual || '无' }}</p></template></div></div>
          <section v-if="compact && requirementLinksEnabled" class="requirement-linked" aria-label="关联需求"><div class="section-heading"><strong>关联需求</strong><button class="button button-secondary" type="button" :disabled="!canQuery || !!linkingId || !!assigningId" @click="showLink(item)">{{ item.id.value in links ? '刷新关联需求' : '查看关联需求' }}</button></div><p v-if="autoRequirementItem===item.id.value" class="workspace-meta" role="status">正在核对关联需求…</p><template v-if="item.id.value in links"><p v-if="!links[item.id.value]">尚未关联需求。</p><template v-else><p><span v-if="linkUpgrade">{{ links[item.id.value]?.title }}</span><button v-else class="record-title-button" type="button" :disabled="!canSwitchProject()" :aria-label="`打开关联需求 ${links[item.id.value]?.title} 第 ${links[item.id.value]?.requirementVersion} 版`" @click="openLinkedRequirement(item)">{{ links[item.id.value]?.title }}</button> · 第 {{ links[item.id.value]?.requirementVersion }} 版</p><div class="review-actions requirement-update-actions"><button class="button button-secondary" type="button" :disabled="!canQuery" @click="checkLinkedRequirement(item)">检查需求更新</button><template v-if="latestRequirements[item.id.value]"><p v-if="latestRequirements[item.id.value] === 'unavailable'" class="workspace-meta" role="status">暂时无法核对最新版本，请稍后重试。</p><template v-else-if="(latestRequirement(item.id.value)?.version ?? 0) > links[item.id.value]!.requirementVersion"><p class="workspace-meta" role="status">当前已有关联需求的第 {{ (latestRequirement(item.id.value)?.version ?? 0) }} 版，请核对变更。</p><button class="button button-secondary" type="button" :disabled="!canSwitchProject()" :aria-label="`查看最新需求 第 ${(latestRequirement(item.id.value)?.version ?? 0)} 版`" @click="openLatestRequirement(item)">查看最新需求</button><button class="button button-secondary" type="button" :disabled="!canQuery" :aria-label="`比较需求版本 ${item.title}`" @click="compareLinkedRequirement(item)">比较需求</button><button v-if="canUpdate" class="button button-secondary" type="button" :disabled="!canSwitchProject()" :aria-label="`更新关联至第 ${(latestRequirement(item.id.value)?.version ?? 0)} 版`" @click="beginLinkUpgrade(item)">更新关联</button></template><p v-else class="workspace-meta" role="status">核对时关联版本为最新版本。</p></template></div><div v-if="requirementComparison?.itemId===item.id.value" class="workspace-form case-version-comparison" aria-label="需求版本比较"><div class="section-heading"><strong>需求版本比较</strong><button type="button" class="button button-secondary" :disabled="busy" @click="requirementComparison=null">收起比较</button></div><div class="case-comparison-table"><table><thead><tr><th>内容</th><th>关联的第 {{requirementComparison.before.version}} 版</th><th>第 {{requirementComparison.after.version}} 版</th></tr></thead><tbody><tr><th>标题</th><td>{{requirementComparison.before.title}}</td><td>{{requirementComparison.after.title}}</td></tr><tr><th>正文</th><td>{{requirementComparison.before.description || '—'}}</td><td>{{requirementComparison.after.description || '—'}}</td></tr><tr v-if="criteriaComparison"><th>验收条件</th><td>{{criteriaComparison.before || '—'}}</td><td>{{criteriaComparison.after || '—'}}</td></tr></tbody></table></div><p v-if="!requirementCriteriaEnabled" class="workspace-meta">验收条件请在需求详情中核对。</p><p v-else-if="criteriaComparisonBusy" role="status">正在加载验收条件…</p><p v-else-if="criteriaComparisonError" class="workspace-alert" role="status">{{criteriaComparisonError}} <button type="button" class="button button-secondary" @click="loadRequirementCriteriaComparison(item)">重试验收条件</button></p></div><div v-if="linkUpgrade?.itemId===item.id.value" class="workspace-form"><p>确认将关联更新至第 {{ linkUpgrade.target.version }} 版？</p><div class="review-actions"><button v-if="!linkUpgrade.uncertain" class="button button-primary" type="button" :disabled="busy || detailsDirty || planDirty" @click="confirmLinkUpgrade(item)">确认更新关联</button><button v-if="!linkUpgrade.uncertain" class="button button-secondary" type="button" :disabled="busy" @click="linkUpgrade=null">取消更新</button><button v-else class="button button-secondary" type="button" :disabled="busy" @click="reconcileLinkUpgrade(item)">核对当前关联</button></div></div></template></template></section>
          <WorkItemCustomFields v-if="customFieldsEnabled && selection" :access-token="accessToken" :selection="selection" :item-id="item.id.value" :can-edit="canUpdate" :blocked="busy || !!linkUpgrade || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="customFieldsDirty=$event" @draft-change="customFieldsDraft=$event" @changed="customFieldSaved" @access-denied="customFieldsDenied" />
          <WorkItemAttachments :active="active" v-if="attachmentsEnabled && selection" ref="attachmentView" :access-token="accessToken" :selection="selection" :work-item-id="item.id.value" :blocked="busy || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="attachmentDirty=$event" @access-denied="attachmentDenied" />
          <CodeReferences v-if="codeReferenceEnabled && selection" :catalog-enabled="repositoryCatalogEnabled" :catalog-search-enabled="repositorySearchEnabled" :catalog-history-enabled="repositoryHistoryEnabled" :reference-marker-enabled="referenceMarkerEnabled" :pipeline-enabled="pipelineEnabled" :access-token="accessToken" :selection="selection" :item-id="item.id.value" :item-type="item.type" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="codeDirty=$event" @draft-change="codeDraft=$event" @access-denied="codeDenied" />
          <WorkItemHierarchy :public-number-enabled="publicNumberEnabled" :dependency-enabled="dependencyEnabled" :initial-plan-enabled="childInitialPlanEnabled" :initial-priority-enabled="childInitialPriorityEnabled" :child-receipt-enabled="childReceiptEnabled" v-if="hierarchyEnabled && selection" :access-token="accessToken" :selection="selection" :item="{id:item.id.value,version:detailVersion}" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="hierarchyDirty=$event" @draft-change="hierarchyDraft=$event" @access-denied="hierarchyDenied" @open="openAssigned($event)" @changed="notifyExternalTasks({tenant:tenant.trim(),project:project.trim()})" />
          <RequirementTargetVersion v-if="targetVersionEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="{ id: item.id.value, version: detailVersion }" kind="work-item" :blocked="milestoneLinkDirty || iterationDirty || busy || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="versionLinkDirty = $event" @draft-change="targetVersionDraft = $event" @access-denied="targetVersionDenied" />
          <WorkItemMilestone v-if="milestoneEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="{ id: item.id.value, version: detailVersion }" kind="work-item" :blocked="versionLinkDirty || iterationDirty || busy || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="milestoneLinkDirty = $event" @draft-change="milestoneDraft = $event" @access-denied="milestoneDenied" />
          <RequirementIteration v-if="iterationEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="{ id: item.id.value, version: detailVersion }" kind="work-item" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || detailsDirty || planDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="iterationDirty = $event" @draft-change="iterationDraft = $event" @changed="iterationChanged=true" @access-denied="iterationDenied" />
          <WorkItemReturn v-if="returnEnabled" :local-names-enabled="localNamesEnabled" :handoff-details-enabled="returnHandoffDetailsEnabled" :transfer-enabled="transferEnabled" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || acknowledgementPending || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty" @dirty-change="returnDirty=$event" @draft-change="returnDraft=$event" @changed="(_version,kind)=>returned(item,kind)" @access-denied="failed(new WorkflowError($event))" />
          <p v-if="returnEnabled && acknowledgementPending" class="workspace-meta" role="status">请先核对接手结果，再退回工作项。</p>
          <WorkItemAcknowledgement v-if="acknowledgementEnabled" :auto-due-hint="acknowledgementAutoDueEnabled && item.type==='TASK'" :refresh-key="acknowledgementRefreshKey" :history-enabled="acknowledgementHistoryEnabled" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty" @confirmed="refreshAfterAcknowledgement(item)" @pending-change="acknowledgementPending=$event" @access-denied="failed(new WorkflowError($event))" />
          <span v-if="acknowledgedPlan?.id===item.id.value" class="workspace-meta" role="status">计划完成：{{acknowledgedPlan.dueDate || '未设置'}}</span><button v-if="canUpdate" class="button button-secondary" type="button" :disabled="!canQuery || detailSwitchBlocked" @click="adjustAcknowledgedPlan(item)">调整计划</button>
          <span v-if="acknowledgementRefreshRequired && !busy" class="workspace-alert" role="alert">已接手，但工作项刷新失败，请重试。 <button class="button button-secondary" type="button" @click="refreshAfterAcknowledgement(item)">重试刷新工作项</button></span>
          <WorkItemEstimate v-if="estimateEnabled" :key="`${item.id.value}:${acknowledgementEstimateRefresh}`" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :can-update="canUpdate" :can-view-actual="!!timeEnabled && !!selection?.permissions?.includes('VIEW_PROJECT_TIME')" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="estimateDirty = $event" @draft-change="estimateDraft = $event" @changed="estimateChanged" @session-expired="emit('session-expired')" />
          <DefectVerification @workflow-stale="loadWorkflowRules" v-if="defectVerificationEnabled && item.type === 'DEFECT'" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :work-item-id="item.id.value" :status="item.status" :version="item.version" :assignee-issuer="item.assigneeIssuer" :assignee-subject="item.assigneeSubject" :can-verify="!!selection?.permissions?.includes('VERIFY_DEFECT')" :can-update="canUpdate" :allow-pass="allowed(item,'DONE')" :allow-return="allowed(item,'IN_PROGRESS')" :blocked="busy || !!linkUpgrade || severityDirty || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || timeDirty || estimateDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="verificationDirty = $event" @draft-change="verificationDraft = $event" @changed="verificationChanged" @session-expired="emit('session-expired')" />
          <DefectTestReferences v-if="testReferencesEnabled && item.type === 'DEFECT' && selection" :access-token="accessToken" :selection="selection" :defect-id="item.id.value" :blocked="!canSwitchProject()" :read-blocked="busy" :auto-load="item.status === 'READY_FOR_TEST'" @open="emit('open-test-execution',{...$event,defectId:item.id.value})" @scope-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
          <UnknownStatusRepairHistory v-if="statusRepairEnabled" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :item-id="item.id.value" :active="active" :blocked="busy" @access-denied="failed(new WorkflowError($event))" />
          <DefectSeverity v-if="severityEnabled && item.type==='DEFECT' && selection" :access-token="accessToken" :selection="selection" :item-id="item.id.value" :blocked="busy || customFieldsDirty || attachmentDirty || hierarchyDirty || codeDirty || targetVersionDirty || iterationDirty || detailsDirty || planDirty || commentDirty || timeDirty || estimateDirty || verificationDirty || handoffDirty || returnDirty || acknowledgementPending" @dirty-change="severityDirty=$event" @changed="(value)=>{severityCache[item.id.value]=value; if(appliedCriteria.severity && appliedCriteria.severity!=='ALL') notifyExternalTasks({tenant:tenant.trim(),project:project.trim()})}" @access-denied="failed(new WorkflowError($event))" />
          </section>
        </div>
        <p v-if="(!compact || detailsId !== item.id.value) && item.id.value in links" :title="links[item.id.value]?.requirementId">{{ links[item.id.value] ? `关联需求：${links[item.id.value]?.title ?? links[item.id.value]?.requirementId} · 第 ${links[item.id.value]?.requirementVersion} 版` : '尚未关联需求。' }}</p>
        <div v-if="linkingId === item.id.value" class="workspace-form"><div class="requirement-search"><label>搜索需求<input v-model="requirementKeyword" aria-label="搜索需求标题或编号" placeholder="标题或编号" maxlength="120" :disabled="busy || reauthenticationRequired" @keydown.enter.prevent="searchRequirements" /></label><button class="button button-secondary" type="button" :disabled="!canQuery" @click="searchRequirements">搜索需求</button></div><label>选择需求版本<select v-model="chosenRequirement" aria-label="选择需求版本" :disabled="busy || reauthenticationRequired"><option value="">请选择需求</option><option v-for="choice in requirementChoices" :key="`${choice.id}:${choice.version}`" :value="`${choice.id}:${choice.version}`">{{ requirementChoiceNumbers[choice.id] ? `REQ-${String(requirementChoiceNumbers[choice.id]).padStart(5,'0')} · ` : '' }}{{ choice.title }} · 第 {{ choice.version }} 版</option></select></label>
          <p v-if="requirementChoiceNumbersUnavailable" class="workspace-meta" role="status">部分需求编号暂不可用。</p><p v-if="requirementKeyword.trim() !== appliedRequirementKeyword" class="workspace-meta">搜索条件已修改，当前列表仍是上次搜索结果。</p><p v-if="!requirementChoices.length && !busy && !reauthenticationRequired">{{ appliedRequirementKeyword ? '没有找到匹配的需求。' : '当前项目暂无可关联的需求。' }}</p><div class="review-actions"><button v-if="requirementChoiceCursor" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadMoreRequirements">加载更多需求</button><button class="button button-primary" type="button" :disabled="!canQuery || !chosenRequirement || requirementKeyword.trim() !== appliedRequirementKeyword" @click="saveLink(item)">保存关联</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="saveLink(item, true)">解除关联</button><button class="button button-secondary" type="button" :disabled="busy" @click="linkingId = null; requirementChoices = []; requirementChoiceCursor = null">取消关联操作</button></div></div>
        <div v-if="linkHistoryId === item.id.value" class="work-item-events"><p v-if="!linkEvents.length">暂无关联记录。</p><p v-for="event in linkEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldRequirementId ?? '未关联' }} → {{ event.newRequirementId ?? '未关联' }}</p></div>
        <div v-if="assigningId === item.id.value" class="workspace-form">
          <p>只可分派给当前有权查看此项目的成员；跨中心成员需先接受邀请。</p>
          <div class="workspace-row"><label>搜索可分派成员<input v-model="assignmentMemberQuery" aria-label="搜索可分派成员" maxlength="120" :disabled="busy" /></label><button class="button button-secondary" type="button" :disabled="!canQuery" @click="searchAssignmentMembers">搜索可分派成员</button></div>
          <div v-if="assignmentMemberChoices" class="workspace-history"><p v-if="!assignmentMemberChoices.length && !assignmentMembersIncomplete">没有找到可分派成员。</p><p v-if="assignmentMembersIncomplete">结果可能不完整。 <button v-if="!memberPages.assignment.done" type="button" class="button button-secondary" :disabled="busy || assignmentMemberQuery.trim() !== memberPages.assignment.query" @click="moreLocalMembers('assignment')">查找更多本地可分派成员</button><span v-else>本地成员已查找完毕。</span></p><div class="review-actions"><button v-for="member in assignmentMemberChoices" :key="JSON.stringify([member.issuer, member.subject])" class="button button-secondary member-choice" type="button" :aria-label="`分派给 ${memberLabel(member,assignmentMemberChoices)}（${member.issuer}）`" :title="member.issuer" @click="chooseAssignee(member)">{{ memberLabel(member,assignmentMemberChoices) }}</button></div></div>
          <p v-if="selectedAssignmentLabel" role="status">已选择负责人：{{ selectedAssignmentLabel }}</p><div class="workspace-row"><label>身份签发方<input v-model="assigneeIssuer" aria-label="负责人身份签发方" :disabled="busy" /></label><label>账号标识<input v-model="assigneeSubject" aria-label="负责人账号标识" :disabled="busy" /></label></div>
          <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="saveAssignee(item)">保存负责人</button><button v-if="item.assigneeSubject" class="button button-secondary" type="button" :disabled="busy" @click="saveAssignee(item, true)">清空负责人</button><button class="button button-secondary" type="button" :disabled="busy" @click="assigningId = null">取消</button></div>
        </div>
        <div v-if="assignmentHistoryId === item.id.value" class="work-item-events"><p v-if="!assignmentEvents.length">暂无分派记录。</p><p v-for="event in assignmentEvents" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ event.oldSubject ?? '未分派' }} → {{ event.newSubject ?? '未分派' }}</p></div>
        <div v-if="historyId === item.id.value" class="work-item-events">
          <p v-if="!events.length">暂无状态变更记录。</p>
          <p v-for="event in events" :key="event.version">{{ new Date(event.occurredAt).toLocaleString() }} · {{ event.actorSubject }} · {{ statusLabel(event.from) }} → {{ statusLabel(event.to) }}<template v-if="event.reason"> · 原因：{{ event.reason }}</template></p>
        </div>
      </li></ul></div>
      <button v-if="itemCursor" class="button button-secondary" type="button" :disabled="externalTasksChanged || !canQuery || !!requestId || !!assigningId || !!linkingId || !!blockingId || detailsDirty || planDirty || commentDirty || detailSwitchBlocked" @click="loadOlderItems">加载更早工作项</button>
    </div>
  </section>
</template>

<style scoped>
.new-work-plan { display:grid; grid-template-columns:repeat(auto-fit,minmax(155px,1fr)); gap:1rem; max-width:960px; align-items:end; }
.new-work-assignee { display:grid; gap:.4rem; min-width:0; color:var(--ink-700); font-size:.82rem; font-weight:700; }
.new-work-assignee .button { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; text-align:left; }
@media (max-width:720px) { .new-work-plan { grid-template-columns:1fr; } }
</style>
