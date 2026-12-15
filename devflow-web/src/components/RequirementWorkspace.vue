<script setup lang="ts">
import { Inbox, Upload, RefreshCw, ListTree, List, Download, Plus } from '@lucide/vue'

import {recoveryIdentity} from '../recoveryIdentity'
import ShareObjectLink from './ShareObjectLink.vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'
import ManualDecomposition from './ManualDecomposition.vue'
import DesignArtifacts from './DesignArtifacts.vue'
import RequirementAttachments from './RequirementAttachments.vue'
import RequirementTargetVersion from './RequirementTargetVersion.vue'
import WorkItemMilestone from './WorkItemMilestone.vue'
import RequirementIteration from './RequirementIteration.vue'
import RequirementLifecycle from './RequirementLifecycle.vue'
import RequirementCriteria from './RequirementCriteria.vue'
import BusinessCodeReferences from './BusinessCodeReferences.vue'
import ObjectNumber from './ObjectNumber.vue'
import {useObjectNumbers} from '../useObjectNumbers'
import RequirementChanges from './RequirementChanges.vue'
import RequirementAcceptanceOwner from './RequirementAcceptanceOwner.vue'
import RequirementHierarchy from './RequirementHierarchy.vue'
import RequirementTree from './RequirementTree.vue'
import RequirementExcelImport from './RequirementExcelImport.vue'
import RequirementTestCases from './RequirementTestCases.vue'
import RequirementBulkTarget from './RequirementBulkTarget.vue'
import RequirementWorkSummary from './RequirementWorkSummary.vue'

const props = defineProps<{ acceptanceVersionNotice?:{id:string;message:string}|null; accessToken: string; selection?: ProjectSelection | null; localNamesEnabled?:boolean; publicNumberEnabled?:boolean; businessCodeEnabled?: boolean; businessCodeRevokeEnabled?:boolean; pipelineEnabled?:boolean; manualDecompositionEnabled?: boolean; workSummaryEnabled?:boolean; workStatusFilterEnabled?:boolean; manualSourceBoundEnabled?: boolean; manualPlanningEnabled?: boolean; manualPriorityEnabled?: boolean; manualInheritTargetEnabled?: boolean; designEnabled?: boolean; attachmentsEnabled?: boolean; targetVersionEnabled?: boolean; milestoneEnabled?:boolean; changeBaselineEnabled?: boolean; iterationEnabled?: boolean; lifecycleEnabled?: boolean; unknownFilterEnabled?: boolean; criteriaEnabled?: boolean; acceptanceOwnerEnabled?: boolean; hierarchyEnabled?: boolean; excelImportEnabled?: boolean; excelUpdateEnabled?: boolean; exportEnabled?:boolean; testCasesEnabled?:boolean; testCaseSummaryEnabled?:boolean; compact?: boolean; active?: boolean }>()
const bulkSelected=ref<string[]>([]),bulkDirty=ref(false)
const createOpen = ref(false)
const importOpen=ref(false);const importView=ref<InstanceType<typeof RequirementExcelImport>|null>(null)
const detail = ref<Requirement | null>(null)
const msgFlowRequirementSource=computed(()=>{
  if(!detail.value||!props.selection)return ''
  try {
    const raw=(import.meta.env.VITE_MSGFLOW_ORIGIN as string | undefined)??'';if(!raw)return ''
    const url=new URL(raw),local=['localhost','127.0.0.1','[::1]'].includes(url.hostname.toLowerCase())
    if(!(url.protocol==='https:'||local&&url.protocol==='http:')||url.username||url.password||url.pathname!=='/'||url.search||url.hash)return ''
    url.hash='/requirement-source?'+new URLSearchParams({tenant:props.selection.tenant,project:props.selection.project,id:detail.value.id}).toString()
    return url.toString()
  } catch { return '' }
})
const designView=ref<InstanceType<typeof DesignArtifacts>|null>(null); const detailNotice=ref(''); const designRecovery=ref(false)
const attachmentView=ref<InstanceType<typeof RequirementAttachments>|null>(null)
const changesView=ref<InstanceType<typeof RequirementChanges>|null>(null)
const targetVersionView=ref<InstanceType<typeof RequirementTargetVersion>|null>(null)
const milestoneView=ref<InstanceType<typeof WorkItemMilestone>|null>(null)
const iterationView=ref<InstanceType<typeof RequirementIteration>|null>(null)
const lifecycleView=ref<InstanceType<typeof RequirementLifecycle>|null>(null)
const businessCodeDirty=ref(false)
const criteriaView=ref<InstanceType<typeof RequirementCriteria>|null>(null);const criteriaDirty=ref(false);const criteriaRefreshPending=ref<number|null>(null);const criteriaRefreshError=ref('')
const acceptanceOwnerView=ref<InstanceType<typeof RequirementAcceptanceOwner>|null>(null)
const hierarchyView=ref<InstanceType<typeof RequirementHierarchy>|null>(null)
const requirementTestCasesView=ref<InstanceType<typeof RequirementTestCases>|null>(null)
const treeView=ref<InstanceType<typeof RequirementTree>|null>(null); const viewMode=ref<'list'|'tree'>('list'); const treeNeedsRefresh=ref(false)
let detailOpener: HTMLElement | null = null
const emit = defineEmits<{ 'session-expired': []; 'login-requested': []; 'tasks-may-have-changed': [scope: { tenant: string; project: string }]; 'open-work-item': [id: string]; 'open-test-case':[item:{id:string;version:number}]; 'create-test-case':[item:{id:string;version:number;title:string}]; 'detail-closed':[] }>()
type Requirement = { id: string; version: number; title: string; description: string }
type LinkedItem = { item: { id: { value: string }; title: string; status: 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'; type: 'TASK' | 'DEFECT'; assigneeIssuer?:string|null;assigneeSubject?:string|null }; requirementVersion: number;dueDate?:string|null;priority?:string|null;blockReason?:string|null }
const linkedItems = ref<LinkedItem[] | null>(null); const linkedCursor = ref<string | null>(null); const linkedStatusFilter=ref<LinkedItem['item']['status']|null>(null); let linkedRevision=0
const linkedVersionTarget=ref<LinkedItem|null>(null),linkedVersionMessage=ref('')
const linkedStatus: Record<LinkedItem['item']['status'], string> = { TODO: '待处理', IN_PROGRESS: '进行中', BLOCKED: '已阻塞', READY_FOR_TEST: '待复测', DONE: '已完成' }
const tenant = ref(''); const project = ref(''); const title = ref(''); const description = ref('')
const editing = ref<Requirement | null>(null); const requestId = ref<string | null>(null)
const decomposing = ref<Requirement | null>(null)
const decompositionView=ref<InstanceType<typeof ManualDecomposition>|null>(null)
const workSummary=ref<InstanceType<typeof RequirementWorkSummary>|null>(null)
const decompositionRecoveryOwner=ref<string|null>(null)
function tokenIdentity(token:string):string|null{const id=recoveryIdentity(token);return id?JSON.stringify([id.issuer,id.subject]):null}
const items = ref<Requirement[] | null>(null); const versions = ref<Requirement[] | null>(null)
const {numbers: listNumbers,unavailable: numbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>(items.value??[]).map(item=>item.id),resource:'requirements',denied:status=>failed(new WorkflowError(status))})
const {numbers:linkedNumbers,unavailable:linkedNumbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>(linkedItems.value??[]).map(entry=>entry.item.id.value),resource:'work-items',denied:status=>failed(new WorkflowError(status))})
const nextCursor = ref<string | null>(null)
type LifecycleSummary={requirementVersion:number;lifecycle:{status:string;acceptanceOutdated:boolean};ownerIssuer?:string|null;ownerSubject?:string|null}
const lifecycleById=ref<Record<string,LifecycleSummary>>({});const lifecycleUnavailable=ref(false);let lifecycleGeneration=0
const ownerNames=ref<Record<string,string>>({}),ownerNamesStatus=ref<'idle'|'loading'|'ready'|'error'>('idle');let ownerNamesGeneration=0
const ownerIds=computed(()=>[...new Set([...Object.values(lifecycleById.value).filter(value=>value.ownerIssuer==='https://devflow.local.invalid').map(value=>value.ownerSubject),...(linkedItems.value??[]).filter(value=>value.item.assigneeIssuer==='https://devflow.local.invalid').map(value=>value.item.assigneeSubject)].filter((id):id is string=>typeof id==='string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)))])
function linkedOwner(entry:LinkedItem):string {const subject=entry.item.assigneeSubject;if(!subject)return '未分派';if(entry.item.assigneeIssuer==='https://devflow.local.invalid')return ownerNames.value[subject] || (ownerNamesStatus.value==='loading'?'成员名称加载中':'成员名称暂不可用');return /^[0-9a-f]{8}-[0-9a-f-]{27,}$/i.test(subject)?'成员名称暂不可用':subject}
function ownerName(value:LifecycleSummary|undefined):string{if(!value || value.ownerSubject===undefined)return '—';if(!value.ownerSubject)return '未指定';if(value.ownerIssuer==='https://devflow.local.invalid')return ownerNames.value[value.ownerSubject] || (ownerNamesStatus.value==='loading'?'成员名称加载中':ownerNamesStatus.value==='error'?'成员名称暂不可用':'成员不可用');return value.ownerSubject}
watch(()=>[props.localNamesEnabled,props.active,props.accessToken,props.selection?.tenant,props.selection?.project,JSON.stringify(ownerIds.value)],async()=>{
 const current=++ownerNamesGeneration,token=props.accessToken,selection=props.selection,ids=ownerIds.value;ownerNames.value={};ownerNamesStatus.value='idle'
 if(!props.localNamesEnabled || !props.active || !token || !selection || !ids.length)return
 ownerNamesStatus.value='loading'
 try{const names:Record<string,string>={};for(let i=0;i<ids.length;i+=100){const result=await workflowRequest<Record<string,string>>(token,`/api/v1/tenants/${encodeURIComponent(selection.tenant)}/projects/${encodeURIComponent(selection.project)}/members/local-names`,'POST',{ids:ids.slice(i,i+100)});if(current!==ownerNamesGeneration)return;if(!result || typeof result!=='object' || Array.isArray(result) || Object.values(result).some(name=>typeof name!=='string'))throw Error('invalid names');Object.assign(names,result)}if(current===ownerNamesGeneration){ownerNames.value=names;ownerNamesStatus.value='ready'}}catch(cause){if(current!==ownerNamesGeneration)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status)){ownerNamesGeneration++;ownerNames.value={};ownerNamesStatus.value='idle';failed(cause)}else ownerNamesStatus.value='error'}
},{immediate:true})
onBeforeUnmount(()=>{ownerNamesGeneration++})
const lifecycleLabel=(value:LifecycleSummary|undefined,version:number):string=>!value ? '—' : value.requirementVersion!==version ? '内容已更新' : value.lifecycle.acceptanceOutdated ? '需重新验收' : ({PLANNED:'规划中',IN_PROGRESS:'进行中',READY_FOR_ACCEPTANCE:'待验收',ACCEPTED:'已验收',REJECTED:'验收未通过'} as Record<string,string>)[value.lifecycle.status] ?? '—'
async function loadLifecycleSummaries():Promise<void>{
 const current=++lifecycleGeneration;const token=props.accessToken,base=path.value,list=items.value?.map(item=>item.id) ?? [];lifecycleById.value={};lifecycleUnavailable.value=false
 if(!props.lifecycleEnabled || !token || !list.length)return
 try{for(let i=0;i<list.length;i+=100){const query=new URLSearchParams();for(const id of list.slice(i,i+100))query.append('ids',id);const result=await workflowRequest<Record<string,LifecycleSummary>>(token,`${base}/lifecycle/batch?${query}`);if(current!==lifecycleGeneration || token!==props.accessToken || base!==path.value)return;lifecycleById.value={...lifecycleById.value,...result}}}
 catch(cause){if(current===lifecycleGeneration && token===props.accessToken && base===path.value){if(cause instanceof WorkflowError && [401,403].includes(cause.status))failed(cause);else lifecycleUnavailable.value=true}}
}
watch([items,()=>props.lifecycleEnabled,()=>props.accessToken],()=>{void loadLifecycleSummaries()})

watch(items,()=>{treeNeedsRefresh.value=true})
const iterationFilter=ref('');const iterationFallback=ref<{id:string;name:string}|null>(null);const appliedIteration=ref('');const iterationChoices=ref<{id:string;name:string}[]|null>(null);const iterationCursor=ref<string|null>(null);const iterationLoading=ref(false);let iterationScope=0
const iterationChanged=ref(false)
const keyword = ref(''); const appliedKeyword = ref(''); const statusFilter=ref('ALL');const appliedStatus=ref('ALL')
const historyId = ref<string | null>(null); const historyBefore = ref<number | null>(null)
const historicalCriteria=ref<{version:number;criteria:string}|null>(null)
const busy = ref(false); const error = ref(''); const notice = ref('')
const conflict = ref(false); const latest = ref<Requirement | null>(null)
const previewing = ref(false)
const conclusionMode = ref(false); const conclusion = ref(''); const conclusionSource = ref(''); const conclusionRequestId = ref<string | null>(null)
type ConclusionRecord = { version: number; body: string; source: string; actorIssuer: string; actorSubject: string; occurredAt: string }
const conclusionRecords = ref<ConclusionRecord[] | null>(null); const conclusionHistoryId = ref<string | null>(null); const conclusionBefore = ref<number | null>(null)
type PendingConclusion = { requirementId: string; requestId: string; expectedVersion: number; body: string; source: string }
const savedPending = ref<PendingConclusion | null>(null); const storageWarning = ref(false)
function conclusionStorageKey(token:string,tenantId:string,projectId:string):string|null{const id=recoveryIdentity(token);return id && tenantId && projectId ? `devflow:conclusion-pending:${JSON.stringify([id.issuer,id.subject,tenantId,projectId])}` : null}
function readPending(key: string | null): PendingConclusion | null {
  if (!key) return null
  try {
    const raw = sessionStorage.getItem(key); if (!raw) return null
    const value = JSON.parse(raw) as PendingConclusion
    if (typeof value.requirementId !== 'string' || !value.requirementId || typeof value.requestId !== 'string' || !/^[0-9a-f-]{36}$/i.test(value.requestId) || !Number.isSafeInteger(value.expectedVersion) || value.expectedVersion < 1 || typeof value.body !== 'string' || !value.body.trim() || typeof value.source !== 'string' || value.source.length > 500) return null
    return value
  } catch { return null }
}
function persistPending(key: string | null, value: PendingConclusion): boolean {
  if (!key) return false
  try { sessionStorage.setItem(key, JSON.stringify(value)); return true } catch { return false }
}
function removePending(key: string | null, requestId: string): void {
  if (!key) return
  try { if (readPending(key)?.requestId === requestId) sessionStorage.removeItem(key) } catch { /* storage unavailable */ }
}
watch([tenant, project, () => props.accessToken], () => { savedPending.value = readPending(conclusionStorageKey(props.accessToken, tenant.value.trim(), project.value.trim())); storageWarning.value = false }, { immediate: true })
const recoveredDraft = ref(''); const reauthenticationRequired = ref(false); const recoveredConclusion = ref(false)
watch([tenant,project],()=>{bulkSelected.value=[]})
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/requirements`)
const canQuery = computed(() => !bulkDirty.value && !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value && !reauthenticationRequired.value)
const canEdit = computed(() => !props.selection?.permissions || props.selection.permissions.includes('EDIT_REQUIREMENT'))
const canDecompose = computed(() => !!props.manualDecompositionEnabled && !!props.manualSourceBoundEnabled && (!props.selection?.permissions || (props.selection.permissions.includes('CREATE_WORK_ITEM') && props.selection.permissions.includes('UPDATE_WORK_ITEM'))))
const dirty = computed(() => !!requestId.value || !!editing.value || !!decomposing.value || !!title.value.trim() || !!description.value.trim())
const changed = computed(() => !!editing.value && (conclusionMode.value ? !!conclusion.value.trim() : (title.value !== editing.value.title || description.value !== editing.value.description)))
function canSwitchProject():boolean { return (requirementTestCasesView.value?.canClose() ?? true) && !businessCodeDirty.value && !bulkDirty.value && !busy.value && !dirty.value && !recoveredDraft.value && (importView.value?.canClose() ?? true) && (designView.value?.canClose() ?? true) && (attachmentView.value?.canClose() ?? true) && (((targetVersionView.value?.canClose() ?? true) && (changesView.value?.canClose() ?? true)) && (milestoneView.value?.canClose() ?? true)) && (iterationView.value?.canClose() ?? true) && (lifecycleView.value?.canClose() ?? true) && (criteriaView.value?.canClose() ?? true) && (acceptanceOwnerView.value?.canClose() ?? true) && (hierarchyView.value?.canClose() ?? true) }
function showSummary(status:string,iteration?:{id:string;name:string}):boolean {
 if(!props.lifecycleEnabled || (iteration && !props.iterationEnabled) || !canQuery.value || !canSwitchProject() || !['ALL','PLANNED','IN_PROGRESS','READY_FOR_ACCEPTANCE','ACCEPTED','REJECTED','STALE','UNKNOWN'].includes(status) || (status==='UNKNOWN' && !props.unknownFilterEnabled))return false
 closeDetail(); viewMode.value='list'; keyword.value=''; iterationFallback.value=iteration ?? null; iterationFilter.value=iteration?.id ?? ''; statusFilter.value=status; items.value=null; nextCursor.value=null; void load(); return true
}
let referenceOpenDenied = false
let detailRequestEpoch=0;let detailLoading=false
function openCreate():boolean{if(!props.selection || !canEdit.value || !canSwitchProject())return false;if(detail.value)closeDetail();if(detail.value)return false;viewMode.value='list';createOpen.value=true;return true}
defineExpose({ openCreate, isBulkRunning:()=>bulkDirty.value, currentDetail:()=>detail.value ? {id:detail.value.id,version:detail.value.version,title:detail.value.title} : null, refreshLinkedCases:()=>requirementTestCasesView.value?.refresh(), restoreLinkedWork, openReferenced: (item: {id:string;version:number;title:string},isCurrent:()=>boolean=()=>true) => showDetail({...item,description:''}, document.activeElement as HTMLElement,isCurrent), wasReferenceOpenDenied: () => referenceOpenDenied, canSwitchProject, showSummary })
function clearHistory(): void { linkedStatusFilter.value=null;linkedVersionTarget.value=null;linkedVersionMessage.value='';conclusionRecords.value = null; conclusionHistoryId.value = null; conclusionBefore.value = null; versions.value = null; historyId.value = null; historyBefore.value = null; historicalCriteria.value=null; latest.value = null; linkedRevision++; linkedItems.value = null; linkedCursor.value = null }
watch([tenant, project], (_current, previous) => { if(previous?.every(Boolean))busy.value=false; items.value = null; nextCursor.value = null; keyword.value = ''; appliedKeyword.value = ''; iterationFilter.value='';iterationFallback.value=null;appliedIteration.value='';iterationChanged.value=false;iterationChoices.value=null;iterationCursor.value=null;iterationLoading.value=false;iterationScope++; statusFilter.value='ALL';appliedStatus.value='ALL'; clearHistory(); detail.value = null; detailOpener = null })
watch([title, description, conclusion, conclusionSource], () => { previewing.value = false })
watch(() => props.selection, value => {
  if (!value) return
  if (dirty.value) { notice.value = '当前需求尚未保存，项目未切换。'; return }
  tenant.value = value.tenant; project.value = value.project; notice.value = ''
}, { immediate: true })
function failed(cause: unknown): void {
  if(cause instanceof WorkflowError && [401,403].includes(cause.status)){if(cause.status===403)referenceOpenDenied=true;detailRequestEpoch++;detailLoading=false;viewMode.value='list';busy.value=false;iterationScope++;iterationChoices.value=null;iterationCursor.value=null;iterationFilter.value='';iterationFallback.value=null;iterationLoading.value=false;iterationChanged.value=false}
  if (cause instanceof WorkflowError && cause.status === 401) {
    items.value = null; nextCursor.value = null; clearHistory(); detail.value = null
    if (!dirty.value) { emit('session-expired'); return }
    recoveredConclusion.value = conclusionMode.value
    recoveredDraft.value = JSON.stringify(conclusionMode.value ? { conclusion: conclusion.value, source: conclusionSource.value, requestId: conclusionRequestId.value } : { tenant: tenant.value, project: project.value, title: title.value, description: description.value, editing: editing.value, requestId: requestId.value }, null, 2)
    reauthenticationRequired.value = true
  }
  if (cause instanceof WorkflowError && cause.status === 403) { if (conclusionMode.value && conclusion.value.trim()) { recoveredConclusion.value = true; recoveredDraft.value = JSON.stringify({ conclusion: conclusion.value, source: conclusionSource.value, requestId: conclusionRequestId.value }, null, 2) } else if (!conclusionMode.value && dirty.value && !decomposing.value) { recoveredDraft.value=JSON.stringify({...(editing.value ? {requirementId:editing.value.id,expectedVersion:editing.value.version} : {}),...(title.value!==editing.value?.title ? {title:title.value} : {}),...(description.value!==editing.value?.description ? {description:description.value} : {}),...(requestId.value ? {requestId:requestId.value} : {})},null,2) }; requestId.value=null;clear(); items.value = null; nextCursor.value = null; clearHistory(); detail.value = null }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function loadIterationChoices(more=false):Promise<void>{
 if(!props.iterationEnabled||!canQuery.value||dirty.value||!canSwitchProject()||iterationLoading.value||(more&&!iterationCursor.value)||(!more&&iterationChoices.value!==null))return
 const token=props.accessToken,base=path.value,scope=iterationScope;iterationLoading.value=true;error.value=''
 try{const projectPath=base.slice(0,-'/requirements'.length);const page=await workflowRequest<{items:{id:string;name:string}[];nextCursor:string|null}>(token,`${projectPath}/iterations${more?`?after=${encodeURIComponent(iterationCursor.value!)}`:''}`);if(scope!==iterationScope||token!==props.accessToken||base!==path.value)return;iterationChoices.value=more?[...(iterationChoices.value??[]),...page.items]:page.items;iterationCursor.value=page.nextCursor}catch(cause){if(scope===iterationScope)failed(cause)}finally{if(scope===iterationScope)iterationLoading.value=false}
}
async function load(): Promise<void> {
  if (!canQuery.value || dirty.value) return
  busy.value = true; error.value = ''; notice.value = ''
  const token = props.accessToken; const requestPath = path.value; const filter = keyword.value.trim();const status=props.lifecycleEnabled ? statusFilter.value : 'ALL';const iteration=iterationFilter.value;const scope=iterationScope
  try { const page = await firstPage(token, requestPath, filter,status,iteration); if (scope===iterationScope && props.accessToken === token && path.value === requestPath) { items.value = page.items; nextCursor.value = page.nextCursor; appliedKeyword.value = filter;appliedStatus.value=status;appliedIteration.value=iteration; clearHistory() } } catch (cause) { if (scope===iterationScope && props.accessToken === token && path.value === requestPath) failed(cause) } finally { if(scope===iterationScope)busy.value = false }
}
async function exportRequirements():Promise<void>{
 if(!props.exportEnabled||!items.value||!canQuery.value||!canSwitchProject()||keyword.value.trim()!==appliedKeyword.value||statusFilter.value!==appliedStatus.value||iterationFilter.value!==appliedIteration.value)return
 const token=props.accessToken,base=path.value,scope=iterationScope,query=new URLSearchParams({status:appliedStatus.value});if(appliedKeyword.value)query.set('keyword',appliedKeyword.value);if(appliedIteration.value)query.set('iterationId',appliedIteration.value);busy.value=true;error.value='';notice.value=''
 try{const response=await fetch(`${base}/lifecycle/export.csv?${query}`,{headers:{Authorization:`Bearer ${token}`,Accept:'text/csv'}});if(scope!==iterationScope||token!==props.accessToken||base!==path.value)return;if(!response.ok){if(response.status===400)throw new Error('导出失败，请缩小范围或刷新列表后重试。');throw new WorkflowError(response.status)}const blob=await response.blob();if(scope!==iterationScope||token!==props.accessToken||base!==path.value)return;const url=URL.createObjectURL(blob),link=document.createElement('a');try{link.href=url;link.download='需求.csv';document.body.appendChild(link);link.click()}finally{link.remove();URL.revokeObjectURL(url)}notice.value='需求已导出。'}catch(cause){if(scope===iterationScope&&token===props.accessToken&&base===path.value)failed(cause)}finally{if(scope===iterationScope&&token===props.accessToken&&base===path.value)busy.value=false}
}
async function importDone():Promise<void>{importOpen.value=false;await load();notice.value='需求已导入。'}
async function lifecycleChanged():Promise<void>{
 treeView.value?.refreshStatuses()
 if(appliedStatus.value==='ALL'){void loadLifecycleSummaries();return}
 if(!canQuery.value || dirty.value)return
 const token=props.accessToken,base=path.value,status=appliedStatus.value,filter=appliedKeyword.value,scope=iterationScope;busy.value=true
 try{const page=await firstPage(token,base,filter,status);if(scope===iterationScope && token===props.accessToken && base===path.value && status===appliedStatus.value && filter===appliedKeyword.value){items.value=page.items;nextCursor.value=page.nextCursor}}
 catch(cause){if(scope===iterationScope && token===props.accessToken && base===path.value)failed(cause)}finally{if(scope===iterationScope)busy.value=false}
}
async function refreshAppliedIteration():Promise<void>{
 if(!appliedIteration.value || !canQuery.value || dirty.value)return
 const token=props.accessToken,base=path.value,status=appliedStatus.value,filter=appliedKeyword.value,iteration=appliedIteration.value,scope=iterationScope;busy.value=true;items.value=null;nextCursor.value=null;error.value=''
 try{const page=await firstPage(token,base,filter,status,iteration);if(scope===iterationScope&&token===props.accessToken&&base===path.value&&iteration===appliedIteration.value){items.value=page.items;nextCursor.value=page.nextCursor}}catch(cause){if(scope===iterationScope&&token===props.accessToken&&base===path.value)failed(cause)}finally{if(scope===iterationScope)busy.value=false}
}
function clearSearch(): void { if (!canQuery.value || dirty.value) return; keyword.value = '';statusFilter.value='ALL';iterationFilter.value='';iterationFallback.value=null; void load() }
async function firstPage(token: string, requestPath: string, filter: string,status=appliedStatus.value,iteration=appliedIteration.value): Promise<{ items: Requirement[]; nextCursor: string | null }> {
  if(status!=='ALL'||iteration){const query=new URLSearchParams({status});if(filter)query.set('keyword',filter);if(iteration)query.set('iterationId',iteration);return workflowRequest(token,`${requestPath}/lifecycle/page?${query}`)}
  if (!filter) { const result = await workflowRequest<Requirement[]>(token, requestPath); return { items: result, nextCursor: result.length === 100 ? result[result.length - 1]!.id : null } }
  return workflowRequest(token, `${requestPath}/page?${new URLSearchParams({ keyword: filter })}`)
}
async function loadMore(): Promise<void> {
  if (!canQuery.value || !nextCursor.value || dirty.value) return
  const token = props.accessToken; const requestPath = path.value; const cursor = nextCursor.value; const scope = iterationScope
  busy.value = true; error.value = ''
  try {
    const query = new URLSearchParams({ after: cursor }); if (appliedKeyword.value) query.set('keyword', appliedKeyword.value)
    if(appliedStatus.value!=='ALL')query.set('status',appliedStatus.value)
    if(appliedIteration.value)query.set('iterationId',appliedIteration.value)
    const page = await workflowRequest<{ items: Requirement[]; nextCursor: string | null }>(token, `${requestPath}/${appliedStatus.value==='ALL'&&!appliedIteration.value?'page':'lifecycle/page'}?${query}`)
    if (scope===iterationScope && props.accessToken === token && path.value === requestPath && nextCursor.value === cursor) { items.value = [...(items.value ?? []), ...page.items]; nextCursor.value = page.nextCursor }
  } catch (cause) { if (scope===iterationScope && props.accessToken === token && path.value === requestPath) failed(cause) }
  finally { if(scope===iterationScope)busy.value = false }
}
let automaticAttempt = ''
watch(() => props.accessToken, (token, previous) => { if(previous && token!==previous)busy.value=false; const oldIdentity=previous ? tokenIdentity(previous) : null; const sameIdentity=!!token && !!oldIdentity && oldIdentity===tokenIdentity(token); const decompositionCopy=previous && (!token || sameIdentity) ? decompositionView.value?.draftSnapshot() || '' : ''; const designCopy=previous && !token ? (criteriaView.value?.draftSnapshot() || acceptanceOwnerView.value?.draftSnapshot() || lifecycleView.value?.draftSnapshot() || hierarchyView.value?.draftSnapshot() || designView.value?.draftSnapshot() || attachmentView.value?.draftSnapshot()) : ''; if(previous && token!==previous)decomposing.value=null; if(decompositionCopy || designCopy){recoveredDraft.value=decompositionCopy || designCopy || '';decompositionRecoveryOwner.value=decompositionCopy ? oldIdentity : null;reauthenticationRequired.value=!token;designRecovery.value=!token} if(token && token!==previous && (designRecovery.value || decompositionRecoveryOwner.value)){if(!decompositionRecoveryOwner.value || decompositionRecoveryOwner.value!==tokenIdentity(token)){recoveredDraft.value='';decompositionRecoveryOwner.value=null} reauthenticationRequired.value=false;designRecovery.value=false} if (token && token !== previous && recoveredConclusion.value) { recoveredDraft.value = ''; recoveredConclusion.value = false; reauthenticationRequired.value = false } if (conclusionMode.value) { if (previous && !token && conclusion.value.trim()) { recoveredConclusion.value = true; recoveredDraft.value = JSON.stringify({ conclusion: conclusion.value, source: conclusionSource.value, requestId: conclusionRequestId.value }, null, 2) } else if (token) recoveredDraft.value = ''; clear() } items.value = null; nextCursor.value = null; keyword.value = ''; appliedKeyword.value = ''; iterationFilter.value='';iterationFallback.value=null;appliedIteration.value='';iterationChanged.value=false;iterationChoices.value=null;iterationCursor.value=null;iterationLoading.value=false;iterationScope++; statusFilter.value='ALL';appliedStatus.value='ALL'; clearHistory(); detail.value = null; detailOpener = null; automaticAttempt = '' })
watch(()=>[props.manualDecompositionEnabled,props.manualSourceBoundEnabled],([linksEnabled,sourceBound])=>{
  if(linksEnabled && sourceBound || !decomposing.value)return
  const copy=decompositionView.value?.draftSnapshot() || ''
  emit('tasks-may-have-changed',{tenant:tenant.value,project:project.value})
  decomposing.value=null
  if(copy){recoveredDraft.value=copy;decompositionRecoveryOwner.value=tokenIdentity(props.accessToken);reauthenticationRequired.value=false}
  notice.value='任务分解暂不可用，请核对已创建任务。'
})
async function loadOnEntry(reapply=false): Promise<void> {
  if (!props.active || !props.selection || !canQuery.value || items.value || dirty.value) return
  const requestPath = path.value; const token = props.accessToken
  const key = JSON.stringify([requestPath, token])
  if (automaticAttempt === key) return
  automaticAttempt = key; busy.value = true; error.value = ''
  try {
    if(reapply){const result=await firstPage(token, requestPath, appliedKeyword.value, appliedStatus.value, appliedIteration.value);if(path.value===requestPath && props.accessToken===token){items.value=result.items;nextCursor.value=result.nextCursor}}
    else{const result=await workflowRequest<Requirement[]>(token,requestPath);if(path.value===requestPath && props.accessToken===token){items.value=result;nextCursor.value=result.length===100?result[result.length-1]!.id:null}}
  } catch (cause) {
    if (path.value === requestPath && props.accessToken === token) failed(cause)
  } finally { busy.value = false }
}
let refreshOnReturn=false
watch(()=>props.active,(active,previous)=>{if(previous && !active)refreshOnReturn=true},{flush:'sync'})
watch(() => [props.active, props.selection?.tenant, props.selection?.project, props.accessToken, busy.value, canSwitchProject()], () => {
  if(props.active && refreshOnReturn && canSwitchProject() && canQuery.value){refreshOnReturn=false;items.value=null;nextCursor.value=null;automaticAttempt='';void loadOnEntry(true);return}
  void loadOnEntry()
}, { immediate: true })
function edit(item: Requirement): void {
  if (dirty.value) { error.value = '请先保存或清空当前需求内容。'; return }
  editing.value = item; title.value = item.title; description.value = item.description; clearHistory(); error.value = ''
}
function startConclusion(item: Requirement): void { if (dirty.value || !canEdit.value) return; if (savedPending.value) { error.value = '请先恢复并核对未确认的结论。'; return } edit(item); conclusionMode.value = true; conclusion.value = '' }
function discardPending(): void {
  if (!canQuery.value || dirty.value || !savedPending.value) return
  if (!window.confirm('提交可能已经成功，请先查看结论记录。确定放弃本地重试信息吗？')) return
  const key = conclusionStorageKey(props.accessToken, tenant.value.trim(), project.value.trim())
  removePending(key, savedPending.value.requestId)
  savedPending.value = readPending(key)
  notice.value = savedPending.value ? '未能清除本地重试信息。' : '已放弃本地核对；服务器记录未改变。'
}
async function restorePending(): Promise<void> {
  if (!canQuery.value || !canEdit.value || dirty.value || !savedPending.value) return
  const token = props.accessToken; const requestPath = path.value; const pending = { ...savedPending.value }
  busy.value = true; error.value = ''
  try {
    const original = await workflowRequest<Requirement>(token, `${requestPath}/${encodeURIComponent(pending.requirementId)}/versions/${pending.expectedVersion}`)
    if (props.accessToken !== token || path.value !== requestPath || savedPending.value?.requestId !== pending.requestId) return
    editing.value = original; title.value = original.title; description.value = original.description; conclusionMode.value = true; conclusion.value = pending.body; conclusionSource.value = pending.source; conclusionRequestId.value = pending.requestId
    await nextTick(); previewing.value = true
  } catch (cause) { if (props.accessToken === token && path.value === requestPath) failed(cause) } finally { busy.value = false }
}
function clear(): void { if (requestId.value) return; conclusionRequestId.value = null; conclusionMode.value = false; conclusion.value = ''; conclusionSource.value = ''; editing.value = null; title.value = ''; description.value = ''; error.value = ''; conflict.value = false; latest.value = null; previewing.value = false }
async function save(): Promise<void> {
  if (!canQuery.value || !canEdit.value || decomposing.value || !title.value.trim() || conflict.value || (editing.value && (!previewing.value || !changed.value))) return
  const token = props.accessToken; const requestPath = path.value; const filter = appliedKeyword.value; const scope=iterationScope
  const storageKey = conclusionStorageKey(token, tenant.value.trim(), project.value.trim())
  let sentConclusionId: string | null = null
  busy.value = true; error.value = ''; notice.value = ''
  try {
    if (editing.value) {
      if (conclusionMode.value) { conclusionRequestId.value ??= crypto.randomUUID(); sentConclusionId = conclusionRequestId.value; const pending = { requirementId: editing.value.id, requestId: sentConclusionId, expectedVersion: editing.value.version, body: conclusion.value.trim(), source: conclusionSource.value.trim() }; const existing = readPending(storageKey); if (existing && existing.requestId !== sentConclusionId) throw new Error('请先恢复并核对未确认的结论。'); storageWarning.value = !persistPending(storageKey, pending); if (!storageWarning.value) savedPending.value = pending; await workflowRequest<Requirement>(token, `${requestPath}/${encodeURIComponent(editing.value.id)}/conclusions`, 'POST', { requestId: sentConclusionId, expectedVersion: pending.expectedVersion, body: pending.body, source: pending.source }) }
      else await workflowRequest<Requirement>(token, `${requestPath}/${encodeURIComponent(editing.value.id)}`, 'PUT', { expectedVersion: editing.value.version, title: title.value, description: description.value })
    } else {
      requestId.value ??= crypto.randomUUID()
      await workflowRequest<Requirement>(token, requestPath, 'POST', { id: requestId.value, title: title.value, description: description.value })
    }
    if (scope!==iterationScope || props.accessToken !== token || path.value !== requestPath) return
    if (sentConclusionId) removePending(storageKey, sentConclusionId)
    savedPending.value = readPending(storageKey); storageWarning.value = false
    requestId.value = null; conclusionRequestId.value = null; editing.value = null; title.value = ''; description.value = ''; conclusionMode.value = false; conclusion.value = ''; conclusionSource.value = ''; previewing.value = false; clearHistory(); notice.value = '需求已保存'
    try { const page = await firstPage(token, requestPath, filter); if (scope===iterationScope && props.accessToken === token && path.value === requestPath) { items.value = page.items; nextCursor.value = page.nextCursor } } catch (cause) { if (scope===iterationScope && props.accessToken === token && path.value === requestPath) failed(cause) }
  } catch (cause) {
    if (scope!==iterationScope || props.accessToken !== token || path.value !== requestPath) return
    if (cause instanceof WorkflowError && [400, 403, 409].includes(cause.status)) { requestId.value = null; if (cause.status !== 403) { if (sentConclusionId) removePending(storageKey, sentConclusionId); savedPending.value = readPending(storageKey); conclusionRequestId.value = null; storageWarning.value = false } }
    if (cause instanceof WorkflowError && cause.status === 409 && editing.value) { previewing.value = false; conflict.value = true; error.value = '需求已发生变化，请保留当前内容并查看最新版本。' }
    else failed(cause)
  } finally { if(scope===iterationScope)busy.value = false }
}
async function loadLatest(): Promise<void> {
  if (!canQuery.value || !editing.value) return
  const token = props.accessToken; const requestPath = path.value; const editId = editing.value.id
  busy.value = true; error.value = ''
  try {
    const history = await workflowRequest<Requirement[]>(token, `${requestPath}/${encodeURIComponent(editId)}/versions`)
    if (props.accessToken !== token || path.value !== requestPath || editing.value?.id !== editId) return
    latest.value = history.reduce<Requirement | null>((best, item) => !best || item.version > best.version ? item : best, null)
    if (!latest.value) error.value = '未找到最新版本，请稍后重试。'
  } catch (cause) { if (props.accessToken === token && path.value === requestPath && editing.value?.id === editId) failed(cause) } finally { busy.value = false }
}
function rebase(): void {
  if (!editing.value || !latest.value) return
  if (title.value === editing.value.title) title.value = latest.value.title
  if (description.value === editing.value.description) description.value = latest.value.description
  editing.value = latest.value; latest.value = null; conflict.value = false; error.value = ''
}
async function showVersions(item: Requirement): Promise<void> {
  if (!canQuery.value || requestId.value) return
  const token = props.accessToken; const requestPath = path.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Requirement[]>(token, `${requestPath}/${encodeURIComponent(item.id)}/versions`)
    if (props.accessToken !== token || path.value !== requestPath) return
    versions.value = result; historicalCriteria.value=null; historyId.value = item.id; historyBefore.value = result.length === 100 ? result[result.length - 1]!.version : null
  } catch (cause) { if (props.accessToken === token && path.value === requestPath) failed(cause) } finally { busy.value = false }
}
async function showHistoricalCriteria(version:number):Promise<void>{
 if(!canQuery.value || !historyId.value || dirty.value)return
 const token=props.accessToken,base=path.value,id=historyId.value;busy.value=true;error.value=''
 try{const result=await workflowRequest<{version:number;criteria:string}>(token,`${base}/${encodeURIComponent(id)}/acceptance-criteria/${version}`);if(token===props.accessToken && base===path.value && historyId.value===id)historicalCriteria.value=result}
 catch(cause){if(token===props.accessToken && base===path.value && historyId.value===id)failed(cause)}finally{busy.value=false}
}
async function loadOlderVersions(): Promise<void> {
  if (!canQuery.value || !historyId.value || !historyBefore.value || dirty.value) return
  const token = props.accessToken; const requestPath = path.value; const id = historyId.value; const before = historyBefore.value
  busy.value = true; error.value = ''
  try {
    const result = await workflowRequest<{ items: Requirement[]; nextBefore: number | null }>(token, `${requestPath}/${encodeURIComponent(id)}/versions/page?before=${before}`)
    if (props.accessToken === token && path.value === requestPath && historyId.value === id && historyBefore.value === before) {
      versions.value = [...(versions.value ?? []), ...result.items]; historyBefore.value = result.nextBefore
    }
  } catch (cause) { if (props.accessToken === token && path.value === requestPath && historyId.value === id) failed(cause) }
  finally { busy.value = false }
}
async function showConclusions(item: Requirement, more = false): Promise<void> {
  if (!canQuery.value || dirty.value || (more && (!conclusionBefore.value || conclusionHistoryId.value !== item.id))) return
  const token = props.accessToken; const requestPath = path.value; const cursor = more ? conclusionBefore.value : null
  busy.value = true; error.value = ''
  try {
    const query = cursor ? `?before=${cursor}` : ''
    const page = await workflowRequest<{ items: ConclusionRecord[]; nextBefore: number | null }>(token, `${requestPath}/${encodeURIComponent(item.id)}/conclusions${query}`)
    if (props.accessToken !== token || path.value !== requestPath || (more && (conclusionHistoryId.value !== item.id || conclusionBefore.value !== cursor))) return
    conclusionRecords.value = more ? [...(conclusionRecords.value ?? []), ...page.items] : page.items
    conclusionHistoryId.value = item.id; conclusionBefore.value = page.nextBefore
  } catch (cause) { if (props.accessToken === token && path.value === requestPath) failed(cause) } finally { busy.value = false }
}
watch(()=>[props.accessToken,path.value],()=>{detailRequestEpoch++;if(detailLoading){detailLoading=false;busy.value=false}},{flush:'sync'})
async function showDetail(item: Requirement, opener: HTMLElement,isCurrent:()=>boolean=()=>true): Promise<boolean> {
  referenceOpenDenied = false
  if (businessCodeDirty.value || busy.value || !canQuery.value || dirty.value || !(hierarchyView.value?.canClose() ?? true) || !(designView.value?.canClose() ?? true) || !(attachmentView.value?.canClose() ?? true) || !(((targetVersionView.value?.canClose() ?? true) && (changesView.value?.canClose() ?? true)) && (milestoneView.value?.canClose() ?? true)) || !(iterationView.value?.canClose() ?? true) || !(lifecycleView.value?.canClose() ?? true) || !(criteriaView.value?.canClose() ?? true) || !(acceptanceOwnerView.value?.canClose() ?? true)) return false
  const token = props.accessToken; const requestPath = path.value;const request=++detailRequestEpoch
  busy.value = true;detailLoading=true; error.value = ''
  try {
    const result = await workflowRequest<Requirement>(token, `${requestPath}/${encodeURIComponent(item.id)}/versions/${item.version}`)
    if (request!==detailRequestEpoch || props.accessToken !== token || path.value !== requestPath || !isCurrent()) return false
    detailOpener = opener; linkedStatusFilter.value=null;linkedVersionTarget.value=null;linkedVersionMessage.value=''; linkedRevision++; linkedItems.value = null; linkedCursor.value = null; detail.value = result
    await nextTick(); if(request!==detailRequestEpoch || !isCurrent() || props.accessToken!==token || path.value!==requestPath){if(request===detailRequestEpoch)detail.value=null;return false}document.querySelector<HTMLButtonElement>('.requirement-detail .detail-close')?.focus(); return true
  } catch (cause) { if (request===detailRequestEpoch && props.accessToken === token && path.value === requestPath && isCurrent()) { referenceOpenDenied = cause instanceof WorkflowError && cause.status === 403; failed(cause) }; return false }
  finally { if(request===detailRequestEpoch){detailLoading=false;busy.value = false} }
}
async function loadLinkedItems(more = false): Promise<void> {
  if (!canQuery.value || !detail.value || (more && !linkedCursor.value)) return
  linkedVersionTarget.value=null;linkedVersionMessage.value=''
  if(!more)void workSummary.value?.load()
  const token = props.accessToken; const requestPath = path.value; const id = detail.value.id; const cursor = more ? linkedCursor.value : null; const revision=linkedRevision
  const query = new URLSearchParams(); if (cursor) query.set('after', cursor);if(linkedStatusFilter.value)query.set('status',linkedStatusFilter.value)
  busy.value = true; error.value = ''
  try {
    const page = await workflowRequest<{ items: LinkedItem[]; nextCursor: string | null }>(token, `${requestPath}/${encodeURIComponent(id)}/work-items?${query}`)
    if (props.accessToken !== token || path.value !== requestPath || detail.value?.id !== id || revision!==linkedRevision) return
    linkedItems.value = more ? [...(linkedItems.value ?? []), ...page.items] : page.items
    linkedCursor.value = page.nextCursor
  } catch (cause) { if (props.accessToken === token && path.value === requestPath && detail.value?.id === id) failed(cause) }
  finally { busy.value = false }
}
function selectLinkedStatus(status:LinkedItem['item']['status']|null):void {if(!canSwitchProject() || !canQuery.value)return;linkedStatusFilter.value=status;linkedItems.value=null;linkedCursor.value=null;linkedRevision++;void loadLinkedItems()}
async function restoreLinkedWork(item:{id:string;version:number;title:string},isCurrent:()=>boolean=()=>true):Promise<boolean>{
 const same=detail.value?.id===item.id && detail.value.version===item.version,filter=same?linkedStatusFilter.value:null,wasListed=same && linkedItems.value!==null
 const opened=await showDetail({...item,description:''},document.activeElement as HTMLElement,isCurrent)
 if(!opened || !isCurrent())return false
 linkedStatusFilter.value=filter
 if(wasListed)await loadLinkedItems()
 return isCurrent() && detail.value?.id===item.id && detail.value.version===item.version
}
async function updateLinkedRequirementVersion():Promise<void> {
  const target=linkedVersionTarget.value, requirement=detail.value, selection=props.selection
  if(!target || !requirement || !selection || !canSwitchProject() || !selection.permissions?.includes('UPDATE_WORK_ITEM'))return
  if(!Number.isSafeInteger(target.requirementVersion) || target.requirementVersion<1 || target.requirementVersion>=requirement.version)return
  const token=props.accessToken, requestPath=path.value, revision=linkedRevision
  const itemId=target.item.id.value, root=`/api/v1/tenants/${encodeURIComponent(selection.tenant)}/projects/${encodeURIComponent(selection.project)}/work-items/${encodeURIComponent(itemId)}`
  const current=()=>props.accessToken===token && path.value===requestPath && detail.value?.id===requirement.id && detail.value.version===requirement.version && linkedRevision===revision
  let submitted=false;busy.value=true;linkedVersionMessage.value=''
  try {
    const item=await workflowRequest<{id:{value:string};version:number}>(token,root)
    if(!current() || !props.selection?.permissions?.includes('UPDATE_WORK_ITEM'))return
    const response=await workflowRequest<{link:{requirementId:string;requirementVersion:number}|null}>(token,`${root}/requirement-link`)
    if(!current() || !props.selection?.permissions?.includes('UPDATE_WORK_ITEM'))return
    if(item?.id?.value!==itemId || !Number.isSafeInteger(item.version) || item.version<1 || response?.link?.requirementId!==requirement.id || response.link.requirementVersion!==target.requirementVersion)throw new Error('work item link changed')
    submitted=true
    const result=await workflowRequest<{id:{value:string};version:number}>(token,`${root}/requirement-link`,'PUT',{expectedVersion:item.version,requirementId:requirement.id,requirementVersion:requirement.version})
    if(!current())return
    if(result?.id?.value!==itemId || !Number.isSafeInteger(result.version) || result.version<=item.version)throw new Error('invalid update result')
    linkedVersionTarget.value=null;linkedItems.value=null;linkedCursor.value=null;linkedRevision++
    linkedVersionMessage.value='工作项关联版本已更新，请刷新列表核对。';void workSummary.value?.load();emit('tasks-may-have-changed',{tenant:selection.tenant,project:selection.project})
  }catch(cause){if(current()){if(cause instanceof WorkflowError && [401,403].includes(cause.status)){failed(cause)}else{linkedVersionTarget.value=null;linkedItems.value=null;linkedCursor.value=null;linkedRevision++;linkedVersionMessage.value=submitted?'更新结果未确认，请刷新关联工作项后核对。':'工作项关联已变化或暂不可用，请刷新后核对。'}}}
  finally{busy.value=false}
}
function designDenied(status:number,copy:string):void {
  decompositionRecoveryOwner.value=null
  if(status===403)referenceOpenDenied=true
  detailRequestEpoch++;detailLoading=false;viewMode.value='list';busy.value=false
  iterationScope++;iterationChoices.value=null;iterationCursor.value=null;iterationFilter.value='';iterationFallback.value=null;iterationLoading.value=false;iterationChanged.value=false
  items.value=null;nextCursor.value=null;clearHistory();detail.value=null;detailOpener=null
  if(copy){recoveredDraft.value=copy;reauthenticationRequired.value=status===401;designRecovery.value=true}
  else if(status===401){emit('session-expired');return}
  error.value=status===401 ? '登录已失效，请重新登录。' : '当前账号无权访问该项目或资料。'
}
async function openDecomposedTask(id:string):Promise<void>{ const token=props.accessToken,scope=props.selection;decomposing.value=null;await nextTick();if(props.accessToken===token && props.selection===scope)emit('open-work-item',id) }
function decomposedTasksChanged(scope:{tenant:string;project:string}):void{if(detail.value && scope.tenant===tenant.value && scope.project===project.value){linkedRevision++;linkedItems.value=null;linkedCursor.value=null;void workSummary.value?.load()}emit('tasks-may-have-changed',scope)}
function showView(mode:'list'|'tree'):void { if(busy.value || dirty.value || detail.value)return; viewMode.value=mode; if(mode==='tree' && treeNeedsRefresh.value){treeNeedsRefresh.value=false;void nextTick(()=>treeView.value?.refresh())} }
function openRelated(item: {id:string;version:number;title:string}):void { void showDetail({...item,description:''}, document.activeElement as HTMLElement) }
function closeDetail(): void {
  if(businessCodeDirty.value){detailNotice.value='请先完成或取消代码关联操作。';return}
  if(dirty.value){detailNotice.value='请先保存或取消当前需求修改。';return}
  if (!(hierarchyView.value?.canClose() ?? true)) { detailNotice.value='请先处理尚未完成的需求关系操作。'; return }
  if (!(designView.value?.canClose() ?? true)) { detailNotice.value='请先保存或取消设计成果的修改。'; return }
  if (!(attachmentView.value?.canClose() ?? true)) { detailNotice.value='请先处理尚未完成的附件操作。'; return }
  if (!(((targetVersionView.value?.canClose() ?? true) && (changesView.value?.canClose() ?? true)) && (milestoneView.value?.canClose() ?? true)) || !(iterationView.value?.canClose() ?? true)) { detailNotice.value='请先处理尚未完成的版本或迭代操作。'; return }
  if (!(lifecycleView.value?.canClose() ?? true)) { detailNotice.value='请先处理尚未完成的需求验收操作。'; return }
  if (!(criteriaView.value?.canClose() ?? true)) { detailNotice.value='请先保存或取消验收条件。'; return }
  if (!(acceptanceOwnerView.value?.canClose() ?? true)) { detailNotice.value='请先处理验收负责人设置。'; return }
  if(criteriaRefreshPending.value!==null) notice.value='验收条件已保存，请刷新列表以查看最新需求版本。'
  detailNotice.value=''; criteriaRefreshPending.value=null;criteriaRefreshError.value=''; detail.value = null; linkedRevision++; linkedItems.value = null; linkedCursor.value = null
  if(iterationChanged.value){iterationChanged.value=false;void refreshAppliedIteration()}
  if(viewMode.value==='tree' && treeNeedsRefresh.value){treeNeedsRefresh.value=false;void nextTick(()=>treeView.value?.refresh())}
  const opener = detailOpener; detailOpener = null
  if (opener?.isConnected) void nextTick(() => opener.focus())
  emit('detail-closed')
}
function criteriaChanged(version:number):void {criteriaRefreshPending.value=version;criteriaRefreshError.value='';void refreshCriteriaResult()}
async function refreshCriteriaResult():Promise<void>{
 if(!detail.value || criteriaRefreshPending.value===null || busy.value)return
 const token=props.accessToken,base=path.value,id=detail.value.id,saved=criteriaRefreshPending.value;busy.value=true;criteriaRefreshError.value=''
 try{const page=await workflowRequest<{items:Requirement[]}>(token,`${base}/${encodeURIComponent(id)}/versions/page?limit=1`);if(token!==props.accessToken || base!==path.value || detail.value?.id!==id || criteriaRefreshPending.value!==saved)return;const latest=page.items[0];if(!latest || latest.version<saved)throw new Error('最新版本暂不可用');detail.value=latest;if(items.value)items.value=items.value.map(item=>item.id===id?latest:item);criteriaRefreshPending.value=null;treeNeedsRefresh.value=true}
 catch(cause){if(token===props.accessToken && base===path.value && detail.value?.id===id){if(cause instanceof WorkflowError && [401,403].includes(cause.status)){criteriaRefreshPending.value=null;failed(cause)}else criteriaRefreshError.value='验收条件已保存，最新需求暂未加载，请重试。'}}
 finally{busy.value=false}
 if(criteriaRefreshPending.value===null && detail.value?.id===id)void lifecycleChanged()
}
function trapDetailFocus(event: KeyboardEvent): void {
  const panel = (event.currentTarget as HTMLElement).querySelector<HTMLElement>('.requirement-detail')
  const controls = Array.from(panel?.querySelectorAll<HTMLElement>('button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [href], [tabindex]:not([tabindex="-1"])') ?? []).filter(element=>!element.closest('[inert]'))
  if (!controls?.length) { event.preventDefault(); return }
  const first = controls[0]!; const last = controls[controls.length - 1]!
  if (event.shiftKey && (document.activeElement === first || !panel?.contains(document.activeElement))) { event.preventDefault(); last.focus() }
  else if (!event.shiftKey && (document.activeElement === last || !panel?.contains(document.activeElement))) { event.preventDefault(); first.focus() }
}
</script>

<template>
  <section id="requirement-workspace" class="content-panel ai-workspace" aria-labelledby="requirements-title">
    <h3 id="requirements-title" :class="{ 'sr-only': !!selection }">需求</h3>
    <div v-if="compact" class="work-item-toolbar"><div class="review-actions"><div v-if="hierarchyEnabled && selection" class="requirement-view-tabs" role="group" aria-label="需求视图"><button class="button button-secondary" :aria-pressed="viewMode==='list'" :disabled="busy || dirty || !!detail" @click="showView('list')"><List :size="16" aria-hidden="true" />列表</button><button class="button button-secondary" :aria-pressed="viewMode==='tree'" :disabled="busy || dirty || !!detail" @click="showView('tree')"><ListTree :size="16" aria-hidden="true" />需求树</button></div><button v-if="savedPending && canEdit" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="restorePending">恢复未确认结论</button><button v-if="savedPending" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="discardPending">放弃本地核对</button><button v-if="viewMode==='list'" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="load" title="刷新列表" aria-label="刷新列表" data-refresh><RefreshCw :size="16" aria-hidden="true" /></button><button v-if="excelImportEnabled && canEdit && selection && !importOpen" class="button button-secondary" type="button" :disabled="!canQuery || dirty || importOpen" @click="importOpen=true"><Upload :size="16" aria-hidden="true" />导入</button><button v-if="exportEnabled && items && viewMode==='list'" type="button" class="button button-secondary" :disabled="!canQuery || !canSwitchProject() || keyword.trim()!==appliedKeyword || statusFilter!==appliedStatus || iterationFilter!==appliedIteration" @click="exportRequirements"><Download :size="16" aria-hidden="true" />导出需求</button></div><button v-if="canEdit" class="button button-primary" type="button" :aria-expanded="createOpen || !!editing" :disabled="!!editing" @click="createOpen = !createOpen"><Plus v-if="!createOpen" :size="16" aria-hidden="true" />{{ createOpen ? '收起新建' : '新建需求' }}</button></div>
    <RequirementExcelImport :update-enabled="excelUpdateEnabled" v-if="importOpen && selection && excelImportEnabled" ref="importView" :access-token="accessToken" :selection="selection" @close="importOpen=false" @imported="importDone" @access-denied="failed(new WorkflowError($event))" />
    <div class="workspace-form">
      <div v-if="!selection" class="workspace-row"><label>租户标识<input v-model="tenant" aria-label="需求管理租户标识" :disabled="busy || dirty" /></label><label>项目标识<input v-model="project" aria-label="需求管理项目标识" :disabled="busy || dirty" /></label></div>
      <button v-if="!compact && savedPending && canEdit" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="restorePending">恢复未确认结论</button><button v-if="!compact && savedPending" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="discardPending">放弃本地核对</button><button v-if="!compact" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="load">查看需求</button>
      <div v-if="!compact && hierarchyEnabled && selection" class="requirement-view-tabs" role="group" aria-label="需求视图"><button class="button button-secondary" :aria-pressed="viewMode==='list'" :disabled="busy || dirty || !!detail" @click="showView('list')"><List :size="16" aria-hidden="true" />列表</button><button class="button button-secondary" :aria-pressed="viewMode==='tree'" :disabled="busy || dirty || !!detail" @click="showView('tree')"><ListTree :size="16" aria-hidden="true" />需求树</button></div><div v-show="viewMode==='list'" class="requirement-list-filters"><label v-if="iterationEnabled">迭代<select v-model="iterationFilter" aria-label="需求迭代筛选" :disabled="!canQuery || !canSwitchProject()" @focus="loadIterationChoices()"><option value="">全部迭代</option><option v-if="iterationFallback && iterationFilter===iterationFallback.id && !iterationChoices?.some(choice=>choice.id===iterationFallback!.id)" :value="iterationFallback.id">{{iterationFallback.name}}</option><option v-for="choice in iterationChoices" :key="choice.id" :value="choice.id">{{choice.name}}</option></select></label><span v-if="iterationLoading" role="status">加载迭代…</span><button v-if="iterationEnabled && iterationCursor" class="button button-secondary" type="button" :disabled="!canQuery || !canSwitchProject() || iterationLoading" @click="loadIterationChoices(true)">更多迭代</button><label v-if="lifecycleEnabled">状态<select v-model="statusFilter" aria-label="需求状态筛选" :disabled="busy || dirty || reauthenticationRequired"><option value="ALL">全部状态</option><option value="PLANNED">规划中</option><option value="IN_PROGRESS">进行中</option><option value="READY_FOR_ACCEPTANCE">待验收</option><option v-if="acceptanceOwnerEnabled" value="UNASSIGNED_ACCEPTANCE">待验收 · 未指定负责人</option><option value="ACCEPTED">已验收</option><option value="REJECTED">验收未通过</option><option value="STALE">需重新验收</option><option v-if="unknownFilterEnabled" value="UNKNOWN">状态异常</option></select></label><label>需求标题或编号<input v-model="keyword" aria-label="需求标题或编号筛选" maxlength="120" :disabled="busy || dirty || reauthenticationRequired" @keydown.enter.prevent="load" /></label><button class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="load">搜索需求</button><button v-if="keyword || appliedKeyword || iterationFilter || appliedIteration || statusFilter!=='ALL' || appliedStatus!=='ALL'" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="clearSearch">清除筛选</button></div>
      <p v-if="viewMode==='list' && (keyword.trim() !== appliedKeyword || statusFilter!==appliedStatus || iterationFilter!==appliedIteration)" class="workspace-meta">搜索条件已修改，当前列表仍是上次搜索结果。</p>
      <div v-if="canEdit" v-show="!compact || createOpen || !!editing" class="workspace-form requirement-editor">
        <label v-if="!conclusionMode">需求标题<input v-model="title" aria-label="需求管理标题" :disabled="busy || !!requestId || !!decomposing" maxlength="255" /></label>
        <label v-if="!conclusionMode">需求内容<textarea v-model="description" aria-label="需求管理内容" :disabled="busy || !!requestId || !!decomposing" rows="4" /></label>
        <p v-if="conclusionMode && editing" class="requirement-detail-description"><strong>需求：{{ editing.title }}</strong> · 第 {{ editing.version }} 版</p>
        <label v-if="conclusionMode">业务结论<textarea v-model="conclusion" aria-label="业务结论" :disabled="busy || reauthenticationRequired || !!conclusionRequestId" rows="4" /></label>
        <label v-if="conclusionMode">结论来源（选填）<input v-model="conclusionSource" aria-label="结论来源" maxlength="500" :disabled="busy || reauthenticationRequired || !!conclusionRequestId" placeholder="如会议纪要或业务确认记录" /></label>
        <div class="review-actions"><button v-if="!editing" class="button button-primary" type="button" :disabled="!canQuery || !title.trim() || !!decomposing" @click="save">{{ requestId ? '重试创建' : '创建需求' }}</button><button v-else-if="!previewing" class="button button-primary" type="button" :disabled="!canQuery || !title.trim() || conflict || !changed" @click="previewing = true">{{ conclusionMode ? '预览结论' : '预览修改' }}</button><button v-if="dirty && !requestId && !conclusionRequestId && !decomposing" class="button button-secondary" type="button" :disabled="busy" @click="clear">清空内容</button><button v-if="conflict" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadLatest">查看最新需求</button></div>
        <div v-if="previewing && editing" class="workspace-history requirement-preview" aria-label="需求修改预览"><p>修改预览 · 基于第 {{ editing.version }} 版</p><template v-if="conclusionMode"><p>原需求：{{ editing.description || '暂无描述' }}</p><p>追加结论：</p><p class="requirement-detail-description">{{ conclusion }}</p><p v-if="conclusionSource">来源：{{ conclusionSource }}</p></template><template v-else><p>原标题：{{ editing.title }}</p><p>修改后标题：{{ title }}</p><p>原内容：{{ editing.description }}</p><p>修改后内容：{{ description }}</p></template><div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery || conflict" @click="save">{{ conclusionMode ? (conclusionRequestId ? '重试录入结论' : '确认录入结论') : '确认保存修改' }}</button><button v-if="!conclusionRequestId" class="button button-secondary" type="button" :disabled="busy" @click="previewing = false">继续编辑</button></div></div>
        <p v-if="requestId" class="workspace-meta">创建结果尚未确认，请重试核对。</p><p v-if="conclusionRequestId" class="workspace-meta">结论提交结果尚未确认，请重试同一请求。</p><p v-if="conclusionRequestId && storageWarning" class="workspace-alert">浏览器无法保存本次重试信息，刷新或关闭页面前请先重试核对。</p>
        <div v-if="latest" class="workspace-history"><p>最新需求（第 {{ latest.version }} 版）</p><p>{{ latest.title }}</p><p>{{ latest.description }}</p><p>你未修改的字段会采用最新值；双方都修改的字段保留你的草稿，保存时会覆盖最新值，请先核对。</p><button class="button button-secondary" type="button" :disabled="busy" @click="rebase">基于最新版本继续编辑</button></div>
      </div>
      <RequirementTree :local-names-enabled="localNamesEnabled" :public-number-enabled="publicNumberEnabled" v-if="hierarchyEnabled && selection" v-show="viewMode==='tree'" ref="treeView" :access-token="accessToken" :selection="selection" :active="!!active && viewMode==='tree'" :lifecycle-enabled="lifecycleEnabled" :acceptance-owner-enabled="acceptanceOwnerEnabled" @open="openRelated" @access-denied="designDenied($event,'')" />
      <p v-if="lifecycleUnavailable && viewMode==='list'" class="workspace-alert" role="status">部分需求状态暂不可用，请刷新列表。</p>
      <div v-if="items?.length && viewMode==='list' && canEdit && (iterationEnabled || targetVersionEnabled || lifecycleEnabled || acceptanceOwnerEnabled)" class="review-actions"><button type="button" class="button button-secondary" :disabled="!canSwitchProject()" @click="bulkSelected=items.slice(0,50).map(item=>item.id)">选择当前列表{{items.length>50?'前 50 项':''}}</button><button v-if="bulkSelected.length" type="button" class="button button-secondary" :disabled="!canSwitchProject()" @click="bulkSelected=[]">清除选择</button></div>
      <RequirementBulkTarget v-if="viewMode==='list' && canEdit && bulkSelected.length && (iterationEnabled || targetVersionEnabled || lifecycleEnabled || acceptanceOwnerEnabled)" :access-token="accessToken" :tenant="tenant.trim()" :project="project.trim()" :items="(items ?? []).filter(item=>bulkSelected.includes(item.id)).map(item=>({id:item.id,title:item.title}))" :iteration-enabled="iterationEnabled" :version-enabled="targetVersionEnabled" :lifecycle-enabled="lifecycleEnabled" :acceptance-owner-enabled="acceptanceOwnerEnabled" :blocked="!bulkDirty && !canSwitchProject()" @dirty-change="bulkDirty=$event" @changed="notice='需求已更新，请刷新列表。'" @access-denied="failed(new WorkflowError(403))" @session-expired="emit('session-expired')" />
      <p v-if="numbersUnavailable && items?.length" class="workspace-meta" role="status">部分编号暂不可用。</p><div v-if="items" v-show="viewMode==='list'" :inert="bulkDirty" class="workspace-history" :class="{ 'record-list': compact }" :role="compact ? 'table' : undefined" :aria-label="compact ? '项目需求' : undefined"><button v-if="!compact && exportEnabled" type="button" class="button button-secondary" :disabled="!canQuery || !canSwitchProject() || keyword.trim()!==appliedKeyword || statusFilter!==appliedStatus || iterationFilter!==appliedIteration" @click="exportRequirements"><Download :size="16" aria-hidden="true" />导出需求</button><p v-if="!compact">项目需求</p><div v-if="compact" class="record-head record-requirement" :class="{ 'has-lifecycle': lifecycleEnabled, 'has-acceptance-owner': lifecycleEnabled && acceptanceOwnerEnabled }" role="row"><span role="columnheader">需求</span><span v-if="lifecycleEnabled" role="columnheader">状态</span><span v-if="lifecycleEnabled && acceptanceOwnerEnabled" role="columnheader">验收负责人</span><span role="columnheader">版本</span><span role="columnheader">操作</span></div><p class="table-empty" v-if="!items.length"><Inbox :size="28" aria-hidden="true" />{{ appliedKeyword || appliedIteration || appliedStatus!=='ALL' ? '没有找到匹配的需求。' : '当前项目暂无需求。' }}</p><ul v-else :role="compact ? 'rowgroup' : undefined"><li v-for="item in items" :key="item.id" :class="{ 'record-summary record-requirement': compact, 'has-lifecycle': compact && lifecycleEnabled, 'has-acceptance-owner': compact && lifecycleEnabled && acceptanceOwnerEnabled }" :role="compact ? 'row' : undefined"><span :role="compact ? 'cell' : undefined" class="record-title"><input v-if="canEdit && (iterationEnabled || targetVersionEnabled || lifecycleEnabled || acceptanceOwnerEnabled)" v-model="bulkSelected" type="checkbox" :value="item.id" :aria-label="`选择需求 ${item.title}`" :disabled="!canSwitchProject()" /> <span v-if="listNumbers[item.id]" class="workspace-meta">REQ-{{String(listNumbers[item.id]).padStart(5,'0')}}</span> <button v-if="compact" class="record-title-button" type="button" :disabled="busy || dirty" :aria-label="`查看详情 ${item.title}`" :title="item.title" @click="showDetail(item, $event.currentTarget as HTMLElement)">{{ item.title }}</button><strong v-else :title="item.title">{{ item.title }}</strong></span><span v-if="compact && lifecycleEnabled" role="cell">{{ lifecycleLabel(lifecycleById[item.id],item.version) }}</span><span v-if="compact && lifecycleEnabled && acceptanceOwnerEnabled" role="cell" class="requirement-owner" :title="ownerName(lifecycleById[item.id])">{{ ownerName(lifecycleById[item.id]) }}</span><span :role="compact ? 'cell' : undefined">第 {{ item.version }} 版</span><div class="record-actions" :role="compact ? 'cell' : undefined"><button v-if="canEdit" class="button button-secondary" type="button" :disabled="busy || !!decomposing" :aria-label="`编辑 ${item.title}`" @click="edit(item)">编辑</button><button v-if="canEdit" class="button button-secondary" type="button" :disabled="busy || dirty" :aria-label="`录入结论 ${item.title}`" @click="startConclusion(item)">录入结论</button><button class="button button-secondary" type="button" :disabled="busy || dirty" :aria-label="`查看结论 ${item.title}`" @click="showConclusions(item)">查看结论</button><button class="button button-secondary" type="button" :disabled="busy || !!requestId || !!decomposing" :aria-label="`查看版本 ${item.title}`" @click="showVersions(item)">查看版本</button><button v-if="canDecompose" class="button button-secondary" type="button" :disabled="busy || dirty" :aria-label="`分解任务 ${item.title}`" @click="decomposing = item">分解任务</button></div></li></ul><button v-if="nextCursor" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="loadMore">加载更多</button></div>
      <ManualDecomposition v-if="decomposing && !detail" ref="decompositionView" :access-token="accessToken" :tenant="tenant" :project="project" :requirement="decomposing" :planning-enabled="manualPlanningEnabled" :priority-enabled="manualPriorityEnabled" :inherit-target-enabled="manualInheritTargetEnabled" :public-number-enabled="publicNumberEnabled" @open-work-item="openDecomposedTask" @close="decomposing = null" @access-denied="(status,copy)=>{decomposing=null;designDenied(status,copy);decompositionRecoveryOwner=tokenIdentity(accessToken)}" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" @tasks-may-have-changed="decomposedTasksChanged" />
      <div v-if="detail" class="detail-overlay" @keydown.esc.stop.prevent="closeDetail" @keydown.tab="trapDetailFocus">
        <section class="workspace-form detail-panel requirement-detail" role="dialog" aria-modal="true" :aria-label="detail.title">
          <div class="detail-panel-header"><div><span class="workspace-meta">需求<template v-if="publicNumberEnabled && selection"> · <ObjectNumber :access-token="accessToken" :selection="selection" kind="REQ" :object-id="detail.id" @access-denied="designDenied($event,'')" /></template> · 第 {{ detail.version }} 版</span><h2>{{ detail.title }}</h2></div><a v-if="msgFlowRequirementSource" class="button button-secondary" :href="msgFlowRequirementSource" target="_blank" rel="noopener noreferrer">在 msgFlow 查看讨论</a><ShareObjectLink v-if="selection" :tenant="selection.tenant" :project="selection.project" :id="detail.id" kind="requirement" /><button class="detail-close" type="button" aria-label="关闭需求详情" @click="closeDetail">×</button></div>
          <p v-if="acceptanceVersionNotice?.id===detail.id" class="workspace-alert" role="status">{{acceptanceVersionNotice.message}}</p><div><strong>需求描述</strong><p class="requirement-detail-description">{{ detail.description || '暂无描述' }}</p></div>
          <p v-if="detailNotice && (businessCodeDirty || dirty || !(designView?.canClose() ?? true) || !(attachmentView?.canClose() ?? true) || (!(((targetVersionView?.canClose() ?? true) && (changesView?.canClose() ?? true)) && (milestoneView?.canClose() ?? true)) || !(iterationView?.canClose() ?? true)) || !(lifecycleView?.canClose() ?? true) || !(criteriaView?.canClose() ?? true) || !(acceptanceOwnerView?.canClose() ?? true) || !(hierarchyView?.canClose() ?? true))" class="workspace-alert" role="alert">{{ detailNotice }}</p>
          <p v-if="criteriaRefreshError" class="workspace-alert" role="alert">{{ criteriaRefreshError }} <button class="button button-secondary" :disabled="busy" @click="refreshCriteriaResult">重试加载</button></p>
          <RequirementChanges v-if="changeBaselineEnabled && selection" ref="changesView" :access-token="accessToken" :selection="selection" :requirement="detail" :blocked="dirty || !(targetVersionView?.canClose() ?? true) || !(milestoneView?.canClose() ?? true) || !(iterationView?.canClose() ?? true)" @access-denied="designDenied" />
          <BusinessCodeReferences :pipeline-enabled="pipelineEnabled" v-if="businessCodeEnabled && selection" :revocation-enabled="businessCodeRevokeEnabled" @dirty-change="businessCodeDirty=$event" :access-token="accessToken" :selection="selection" object-type="REQ" :object-id="detail.id" @access-denied="designDenied($event,'')" />
          <RequirementCriteria v-if="criteriaEnabled && selection" ref="criteriaView" :access-token="accessToken" :selection="selection" :requirement="detail" :blocked="criteriaRefreshPending!==null || !(acceptanceOwnerView?.canClose() ?? true) || !(hierarchyView?.canClose() ?? true) || !(lifecycleView?.canClose() ?? true) || (!(((targetVersionView?.canClose() ?? true) && (changesView?.canClose() ?? true)) && (milestoneView?.canClose() ?? true)) || !(iterationView?.canClose() ?? true)) || !(designView?.canClose() ?? true) || !(attachmentView?.canClose() ?? true)" @dirty-change="criteriaDirty=$event" @changed="criteriaChanged" @access-denied="designDenied" />
          <div :inert="(criteriaDirty || criteriaRefreshPending!==null) || undefined">
          <RequirementHierarchy :public-number-enabled="publicNumberEnabled" v-if="hierarchyEnabled && selection" ref="hierarchyView" :access-token="accessToken" :selection="selection" :requirement="detail" @access-denied="designDenied" @open="openRelated" @changed="treeNeedsRefresh=true" />
          <RequirementAcceptanceOwner v-if="acceptanceOwnerEnabled && selection" ref="acceptanceOwnerView" :access-token="accessToken" :selection="selection" :requirement="detail" @changed="lifecycleChanged" @access-denied="designDenied" />
          <RequirementLifecycle v-if="lifecycleEnabled && selection" ref="lifecycleView" :access-token="accessToken" :selection="selection" :requirement="detail" @changed="lifecycleChanged" @access-denied="designDenied" />
          <RequirementTargetVersion v-if="targetVersionEnabled && selection" ref="targetVersionView" :access-token="accessToken" :selection="selection" :requirement="detail" :blocked="!(iterationView?.canClose() ?? true) || !(milestoneView?.canClose() ?? true)" @access-denied="designDenied" />
          <WorkItemMilestone v-if="milestoneEnabled && selection" ref="milestoneView" :access-token="accessToken" :selection="selection" :requirement="detail" :blocked="!(iterationView?.canClose() ?? true) || !((targetVersionView?.canClose() ?? true) && (changesView?.canClose() ?? true))" @access-denied="designDenied" />
          <RequirementIteration v-if="iterationEnabled && selection" ref="iterationView" :access-token="accessToken" :selection="selection" :requirement="detail" :blocked="!(((targetVersionView?.canClose() ?? true) && (changesView?.canClose() ?? true)) && (milestoneView?.canClose() ?? true))" @changed="iterationChanged=true" @access-denied="designDenied" />
          <DesignArtifacts :pipeline-enabled="pipelineEnabled" v-if="designEnabled && selection" :public-number-enabled="publicNumberEnabled" :business-code-enabled="businessCodeEnabled" :business-code-revoke-enabled="businessCodeRevokeEnabled" ref="designView" :access-token="accessToken" :selection="selection" :requirement="detail" @access-denied="designDenied" />
          <RequirementAttachments :active="active" v-if="attachmentsEnabled && selection" ref="attachmentView" :access-token="accessToken" :selection="selection" :requirement="detail" @access-denied="designDenied" />
          <RequirementTestCases ref="requirementTestCasesView" :create-blocked="!canSwitchProject()" :public-number-enabled="publicNumberEnabled" :summary-enabled="testCaseSummaryEnabled" v-if="testCasesEnabled && selection" :access-token="accessToken" :selection="selection" :requirement="detail" @access-denied="designDenied($event,'')" @open="emit('open-test-case',$event)" @create="emit('create-test-case',{id:detail.id,version:detail.version,title:detail.title})" />
          <section v-if="manualDecompositionEnabled" class="requirement-linked" aria-label="关联工作项"><div class="section-heading"><strong>关联工作项</strong><button v-if="canDecompose && !decomposing" type="button" class="button button-secondary" :disabled="!canSwitchProject()" @click="decomposing=detail">分解任务</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadLinkedItems()">{{ linkedItems ? '刷新关联工作项' : '查看关联工作项' }}</button></div><RequirementWorkSummary v-if="workSummaryEnabled && selection && detail" ref="workSummary" :access-token="accessToken" :selection="selection" :requirement-id="detail.id" :version="detail.version" :active="active !== false" :filter-enabled="workStatusFilterEnabled" :filter-disabled="!canSwitchProject()" :selected="linkedStatusFilter" @filter="selectLinkedStatus" @access-denied="failed(new WorkflowError($event))" /><ManualDecomposition v-if="decomposing && !!detail" ref="decompositionView" :access-token="accessToken" :tenant="tenant" :project="project" :requirement="decomposing" :planning-enabled="manualPlanningEnabled" :priority-enabled="manualPriorityEnabled" :inherit-target-enabled="manualInheritTargetEnabled" :public-number-enabled="publicNumberEnabled" @open-work-item="openDecomposedTask" @close="decomposing = null" @access-denied="(status,copy)=>{decomposing=null;designDenied(status,copy);decompositionRecoveryOwner=tokenIdentity(accessToken)}" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" @tasks-may-have-changed="decomposedTasksChanged" /><div v-if="linkedVersionTarget && selection?.permissions?.includes('UPDATE_WORK_ITEM')" class="workspace-form" role="region" aria-label="确认更新工作项关联版本"><p>将「{{linkedVersionTarget.item.title}}」关联到当前查看的需求第 {{detail.version}} 版。请先核对任务内容，更新不会修改任务正文或状态。</p><div class="review-actions"><button class="button button-primary" type="button" :disabled="busy" @click="updateLinkedRequirementVersion">确认更新关联</button><button class="button button-secondary" type="button" :disabled="busy" @click="linkedVersionTarget=null">取消</button></div></div><p v-if="linkedVersionMessage" role="status">{{linkedVersionMessage}}</p><p v-if="linkedNumbersUnavailable" class="workspace-meta" role="status">部分工作项编号暂不可用。</p><p v-if="linkedItems && !linkedItems.length">{{linkedStatusFilter ? '该状态下暂无关联工作项。' : '暂无关联工作项。'}}</p><p v-if="linkedItems && linkedStatusFilter" class="workspace-meta">当前筛选：{{linkedStatus[linkedStatusFilter]}}</p><ul v-if="linkedItems?.length" class="requirement-linked-list"><li v-for="entry in linkedItems" :key="entry.item.id.value"><span v-if="linkedNumbers[entry.item.id.value] && (entry.item.type==='TASK' || entry.item.type==='DEFECT')" class="workspace-meta">{{entry.item.type==='DEFECT'?'BUG':'TASK'}}-{{String(linkedNumbers[entry.item.id.value]).padStart(5,'0')}} </span><button class="record-title-button" type="button" :aria-label="`打开工作项 ${entry.item.title}`" :title="entry.item.title" :disabled="busy" @click="emit('open-work-item', entry.item.id.value)">{{ entry.item.title }}</button><span>{{ linkedStatus[entry.item.status] }} · 关联需求第 {{ entry.requirementVersion }} 版</span><span v-if="entry.item.assigneeSubject !== undefined">负责人：{{linkedOwner(entry)}}</span><span v-if="entry.dueDate !== undefined">计划完成：{{entry.dueDate || '未安排'}}</span><span v-if="entry.priority">优先级：{{({LOW:'低',NORMAL:'普通',HIGH:'高',URGENT:'紧急'} as Record<string,string>)[entry.priority] || '待核对'}}</span><span v-if="entry.item.status==='BLOCKED'">阻塞原因：{{entry.blockReason?.trim() || '暂不可用'}}</span><span v-if="Number.isSafeInteger(entry.requirementVersion) && entry.requirementVersion > 0 && entry.requirementVersion < detail.version" class="workspace-meta">关联版本早于当前查看版本，请核对</span><span v-if="Number.isSafeInteger(entry.requirementVersion) && entry.requirementVersion > 0 && entry.requirementVersion > detail.version" class="workspace-meta">关联版本晚于当前查看版本，请核对</span><button v-if="selection?.permissions?.includes('UPDATE_WORK_ITEM') && Number.isSafeInteger(entry.requirementVersion) && entry.requirementVersion > 0 && entry.requirementVersion < detail.version" type="button" class="button button-secondary" :disabled="!canSwitchProject()" :aria-label="`更新工作项关联版本 ${entry.item.title}`" @click="linkedVersionTarget=entry;linkedVersionMessage=''">更新关联版本</button></li></ul><button v-if="linkedCursor" class="button button-secondary" type="button" :disabled="!canQuery" @click="loadLinkedItems(true)">加载更多关联工作项</button></section>
          </div>
        </section>
      </div>
      <div v-if="conclusionRecords" class="workspace-history" aria-label="业务结论记录"><p>业务结论记录</p><p v-if="!conclusionRecords.length">暂无独立结论记录。</p><ul><li v-for="entry in conclusionRecords" :key="entry.version"><div><p class="requirement-detail-description">{{ entry.body }}</p><p>第 {{ entry.version }} 版 · {{ entry.actorSubject }}（{{ entry.actorIssuer }}） · {{ entry.occurredAt }} UTC</p><p v-if="entry.source">来源（录入者提供）：{{ entry.source }}</p></div></li></ul><button v-if="conclusionBefore && conclusionHistoryId" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="showConclusions({ id: conclusionHistoryId, version: 0, title: '', description: '' }, true)">加载更早结论</button></div>
      <div v-if="versions" class="workspace-history"><p>需求版本</p><ul><li v-for="version in versions" :key="version.version"><span><strong>第 {{ version.version }} 版 · {{ version.title }}</strong><br />{{ version.description }}<br v-if="criteriaEnabled" /><button v-if="criteriaEnabled" class="button button-secondary" type="button" :disabled="busy || dirty" :aria-label="`查看第 ${version.version} 版验收条件`" @click="showHistoricalCriteria(version.version)">验收条件</button><span v-if="historicalCriteria?.version===version.version" class="requirement-detail-description historical-criteria">{{ historicalCriteria.criteria || '未设置' }}</span></span></li></ul><button v-if="historyBefore" class="button button-secondary" type="button" :disabled="!canQuery || dirty" @click="loadOlderVersions">加载更早版本</button></div>
    </div>
    <div v-if="recoveredDraft" class="workspace-form"><p>访问状态发生变化，未保存内容仅留在当前页面，请先复制保存。</p><label>未保存草稿<textarea :value="recoveredDraft" aria-label="未保存需求草稿" readonly rows="6" /></label><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" type="button" @click="recoveredDraft = ''; decompositionRecoveryOwner = null">清除草稿</button></div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
  </section>
</template>
