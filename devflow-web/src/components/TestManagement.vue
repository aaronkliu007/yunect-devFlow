<script setup lang="ts">
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'
import type { TestAssignment } from '../testAssignments'
import TestPlans from './TestPlans.vue'
const TestExecutionDefects=defineAsyncComponent(()=>import('./TestExecutionDefects.vue'))
const TestExecutionEvidence=defineAsyncComponent(()=>import('./TestExecutionEvidence.vue'))

type Case = { id: string; version: number; title: string; steps: string; expected: string; requirementId: string | null; requirementVersion: number | null }
type ReviewTransition = {requestId:string;action:string;actorIssuer:string;actorSubject:string;reason:string;createdAt:string}
type Review = { id:string; caseId:string; caseVersion:number; title:string; reviewerIssuer:string; reviewerSubject:string; status:string; decision:string|null; notes:string|null }
type Requirement = { id: string; version: number; title: string }
type Run = { id: string; caseVersion: number; result: string; notes: string; actorSubject: string; actorIssuer: string; executedAt: string }
type RunRequest = { id: string; caseVersion: number; result: string; notes: string }
type SavedRun = {caseId:string;assignmentId:string|null;request:RunRequest}
const props = defineProps<{ accessToken: string; selection: ProjectSelection | null; active?: boolean; requirementEnabled?: boolean; defectLinksEnabled?:boolean; evidenceEnabled?:boolean }>()
const emit = defineEmits<{ 'session-expired': []; 'login-requested': []; 'assignments-changed': []; 'reviews-changed': []; 'open-work-item':[id:string] }>()
const defectRun=ref<string|null>(null);const defectLinks=ref<InstanceType<typeof TestExecutionDefects>|null>(null)
const evidenceRun=ref<string|null>(null);const evidenceView=ref<InstanceType<typeof TestExecutionEvidence>|null>(null);const evidenceDirty=ref(false)
const selectedView=ref<'cases'|'plans'>('cases'); const planView=ref<{canSwitchProject:()=>boolean}|null>(null)
const canLeavePlan=()=>!planView.value || planView.value.canSwitchProject()
const items = ref<Case[] | null>(null); const details = ref<Case | null>(null); const runs = ref<Run[] | null>(null); const selected = ref<Case | null>(null)
const evidenceSelection=computed(()=>evidenceRun.value && selected.value ? {id:evidenceRun.value,caseId:selected.value.id} : null)
const editConflict=ref(false); const latestCase=ref<Case | null>(null);
const editing = ref<Case | null>(null); const creating = ref(false); const title = ref(''); const steps = ref(''); const expected = ref(''); const requirementId = ref(''); const requirementVersion = ref('')
const requirementChoices = ref<Requirement[] | null>(null); const requirementTitle = ref(''); const requirementCursor = ref<string | null>(null); const requirementQuery = ref(''); const appliedRequirementQuery = ref(''); const caseCursor = ref<string | null>(null)
type Member = { issuer: string; subject: string }
const assigning = ref<Case | null>(null); const memberQuery=ref(''); const members=ref<Member[] | null>(null); const membersIncomplete=ref(false); const assignee=ref<Member | null>(null); const dueDate=ref(''); const pendingAssignment=ref<{id:string;caseVersion:number;assigneeIssuer:string;assigneeSubject:string;dueDate:string|null} | null>(null)
type Transition = { action: string; actorSubject: string; actorIssuer: string; reason: string; createdAt: string }
const handover=ref<{row:TestAssignment;mode:'cancel'|'reassign'} | null>(null); const transitionReason=ref(''); const pendingTransition=ref<Record<string,string> | null>(null); const transitionRows=ref<Transition[] | null>(null); const transitionRowId=ref('')
const reviewChange=ref<{row:Review;mode:'cancel'|'reassign'}|null>(null); const reviewChangeReason=ref(''); const pendingReviewChange=ref<Record<string,string>|null>(null); const reviewTransitions=ref<ReviewTransition[]|null>(null); const reviewTransitionId=ref('');
const reviewCase=ref<Case|null>(null); const reviewRows=ref<Review[]|null>(null); const reviewCursor=ref<string|null>(null); const reviewRequestCase=ref<Case|null>(null); const reviewerQuery=ref(''); const reviewers=ref<Member[]|null>(null); const reviewersIncomplete=ref(false); const reviewer=ref<Member|null>(null); const pendingReviewRequest=ref<{id:string;caseVersion:number;reviewerIssuer:string;reviewerSubject:string}|null>(null); const reviewing=ref<{review:Review;item:Case}|null>(null); const reviewDecision=ref(''); const reviewNotes=ref(''); const pendingReviewResult=ref<{requestId:string;decision:string;notes:string}|null>(null)
const runCursor=ref<string | null>(null); const assignmentCursor=ref<string | null>(null);
const assignmentId=ref<string | null>(null); const assignmentRows=ref<TestAssignment[] | null>(null); const assignmentCase=ref<Case | null>(null)
const createId = ref<string | null>(null); const pendingRun = ref<RunRequest | null>(null); const executing = ref<Case | null>(null); const result = ref(''); const notes = ref('')
const savedRun=ref<SavedRun|null>(null);const storageWarning=ref(false)
function runStorageKey(token:string,project:ProjectSelection|null):string|null{try{const encoded=token.split('.')[1];if(!encoded || !project)return null;const bytes=Uint8Array.from(atob(encoded.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0));const identity=JSON.parse(new TextDecoder().decode(bytes)) as {iss?:unknown;sub?:unknown};if(typeof identity.iss!=='string' || !identity.iss || typeof identity.sub!=='string' || !identity.sub)return null;return `devflow:test-run-pending:${JSON.stringify([identity.iss,identity.sub,project.tenant,project.project])}`}catch{return null}}
function readSavedRun(key:string|null):SavedRun|null{if(!key)return null;try{const value=JSON.parse(sessionStorage.getItem(key) || 'null') as SavedRun|null;if(!value || typeof value.caseId!=='string' || !value.caseId || !(value.assignmentId===null || typeof value.assignmentId==='string' && !!value.assignmentId) || !value.request || !/^[0-9a-f-]{36}$/i.test(value.request.id) || !Number.isSafeInteger(value.request.caseVersion) || value.request.caseVersion<1 || !['PASS','FAIL','BLOCKED','SKIPPED'].includes(value.request.result) || typeof value.request.notes!=='string' || value.request.notes.length>65536)return null;return value}catch{return null}}
function writeSavedRun(key:string|null,value:SavedRun):boolean{if(!key)return false;try{const raw=sessionStorage.getItem(key);if(raw && (JSON.parse(raw) as SavedRun)?.request?.id!==value.request.id)return false;sessionStorage.setItem(key,JSON.stringify(value));return true}catch{return false}}
function removeSavedRun(key:string|null,id:string):boolean{if(!key)return true;try{const raw=sessionStorage.getItem(key);if(!raw)return true;if((JSON.parse(raw) as SavedRun)?.request?.id!==id)return false;sessionStorage.removeItem(key);return true}catch{return false}}
let automaticAttempt = ''
const busy = ref(false); const error = ref(''); const notice = ref(''); const recovered = ref(''); const reauthenticationRequired = ref(false)
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.selection?.tenant ?? '')}/projects/${encodeURIComponent(props.selection?.project ?? '')}/test-cases`)
const canManage = computed(() => !!props.selection?.permissions?.includes('MANAGE_TEST_CASES'))
const canExecute = computed(() => !!props.selection?.permissions?.includes('EXECUTE_TESTS'))
const dirty = computed(() => creating.value || !!editing.value || !!executing.value || !!pendingRun.value || !!createId.value || !!assigning.value || !!pendingAssignment.value || !!handover.value || !!pendingTransition.value || !!reviewRequestCase.value || !!pendingReviewRequest.value || !!reviewing.value || !!pendingReviewResult.value || !!reviewChange.value || !!pendingReviewChange.value || !(defectLinks.value?.canSwitchProject?.() ?? true) || evidenceDirty.value)
defineExpose({ canSwitchProject: () => !busy.value && !dirty.value && !recovered.value && canLeavePlan() && (defectLinks.value?.canSwitchProject?.() ?? true), openAssignment, openReview, openExecution })
function reset(): void { reviewChange.value=null;reviewChangeReason.value='';pendingReviewChange.value=null;reviewTransitions.value=null;reviewTransitionId.value='';reviewCase.value=null;reviewRows.value=null;reviewCursor.value=null;reviewRequestCase.value=null;reviewers.value=null;reviewersIncomplete.value=false;reviewerQuery.value='';reviewer.value=null;pendingReviewRequest.value=null;reviewing.value=null;reviewDecision.value='';reviewNotes.value='';pendingReviewResult.value=null; editConflict.value=false; latestCase.value=null; handover.value=null; transitionReason.value=''; pendingTransition.value=null; transitionRows.value=null; transitionRowId.value=''; runCursor.value=null; assignmentCursor.value=null; caseCursor.value=null; requirementCursor.value=null; requirementQuery.value=''; appliedRequirementQuery.value=''; automaticAttempt = ''; assigning.value=null; members.value=null; assignee.value=null; dueDate.value=''; pendingAssignment.value=null; assignmentId.value=null; assignmentRows.value=null; assignmentCase.value=null; requirementChoices.value = null; requirementTitle.value = ''; items.value = null; details.value = null; runs.value = null; selected.value = null; editing.value = null; creating.value = false; executing.value = null; pendingRun.value = null; createId.value = null; title.value = ''; steps.value = ''; expected.value = ''; requirementId.value = ''; requirementVersion.value = ''; notes.value = ''; error.value = ''; notice.value = ''; recovered.value = ''; reauthenticationRequired.value = false }
function draftSnapshot(): string {
  const linkDraft=defectLinks.value?.draftSnapshot?.();if(linkDraft)return linkDraft
  const evidenceDraft=evidenceView.value?.draftSnapshot?.();if(evidenceDraft)return evidenceDraft
  const draft = reviewChange.value ? {reviewId:reviewChange.value.row.id,mode:reviewChange.value.mode,reason:reviewChangeReason.value,reviewer:reviewer.value,pending:pendingReviewChange.value} : reviewing.value ? { reviewId:reviewing.value.review.id, decision:reviewDecision.value, notes:reviewNotes.value, pending:pendingReviewResult.value } : reviewRequestCase.value ? { caseId:reviewRequestCase.value.id, reviewer:reviewer.value, pending:pendingReviewRequest.value } : handover.value ? { assignmentId: handover.value.row.id, mode: handover.value.mode, reason: transitionReason.value, assignee: assignee.value, pending: pendingTransition.value } : assigning.value ? { caseId: assigning.value.id, assignee: assignee.value, dueDate: dueDate.value, pending: pendingAssignment.value } : creating.value ? { title: title.value, steps: steps.value, expected: expected.value, requirementId: requirementId.value, requirementVersion: requirementVersion.value, createId: createId.value } : editing.value ? { caseId: editing.value.id, title: title.value !== editing.value.title ? title.value : undefined, steps: steps.value !== editing.value.steps ? steps.value : undefined, expected: expected.value !== editing.value.expected ? expected.value : undefined, requirementId: requirementId.value !== (editing.value.requirementId ?? '') ? requirementId.value : undefined, requirementVersion: requirementVersion.value !== String(editing.value.requirementVersion ?? '') ? requirementVersion.value : undefined } : { caseId: executing.value?.id, execution: pendingRun.value ?? { result: result.value, notes: notes.value } }
  return JSON.stringify(draft, null, 2)
}
watch(() => [props.accessToken, props.selection?.tenant, props.selection?.project], (current, previous) => {
  const retain = !!previous?.[0] && !current[0] && dirty.value ? draftSnapshot() : ''
  reset()
  defectRun.value=null
  evidenceRun.value=null
  evidenceDirty.value=false
  if (retain) { recovered.value = retain; reauthenticationRequired.value = true }
  savedRun.value=readSavedRun(runStorageKey(props.accessToken,props.selection ?? null));storageWarning.value=false
},{immediate:true})
function fail(cause: unknown): void {
  if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) {
    if (dirty.value) { recovered.value = draftSnapshot(); reauthenticationRequired.value = cause.status === 401 }
    reviewChange.value=null;reviewChangeReason.value='';pendingReviewChange.value=null;reviewTransitions.value=null;reviewTransitionId.value='';reviewCase.value=null;reviewRows.value=null;reviewCursor.value=null;reviewRequestCase.value=null;reviewers.value=null;reviewersIncomplete.value=false;reviewerQuery.value='';reviewer.value=null;pendingReviewRequest.value=null;reviewing.value=null;reviewDecision.value='';reviewNotes.value='';pendingReviewResult.value=null; editConflict.value=false; latestCase.value=null; handover.value=null; pendingTransition.value=null; transitionRows.value=null; transitionReason.value=''; runCursor.value=null; assignmentCursor.value=null; caseCursor.value=null; requirementCursor.value=null; requirementChoices.value = null; requirementTitle.value = ''; items.value = null; details.value = null; runs.value = null; selected.value = null; editing.value = null; creating.value = false; executing.value = null; pendingRun.value = null; createId.value = null; assigning.value = null; members.value = null; assignee.value = null; pendingAssignment.value = null; assignmentId.value = null; assignmentRows.value = null; assignmentCase.value = null
    title.value = ''; steps.value = ''; expected.value = ''; notes.value = ''
    if (cause.status === 401 && !recovered.value) emit('session-expired')
  }
  error.value = cause instanceof Error ? cause.message : '操作失败，请稍后重试。'
}
function evidenceAccessDenied(status:number,copy:string):void{if(copy){recovered.value=copy;reauthenticationRequired.value=status===401}fail(new WorkflowError(status))}
async function load(): Promise<void> {
  if (!props.active || !props.accessToken || !props.selection || busy.value || dirty.value) return
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try { const value=await workflowRequest<Case[]>(token,url); if (props.accessToken===token && path.value===url) { items.value=value; caseCursor.value=value.length === 100 ? value[value.length-1]!.id : null } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function loadMoreCases(): Promise<void> {
  if (busy.value || dirty.value || !caseCursor.value || !items.value) return
  const token=props.accessToken; const url=path.value; const cursor=caseCursor.value; busy.value=true; error.value=''
  try { const page=await workflowRequest<{items:Case[];nextCursor:string|null}>(token,`${url}/page?after=${encodeURIComponent(cursor)}`); if (props.accessToken===token && path.value===url && items.value) { const seen=new Set(items.value.map(x=>x.id)); items.value=[...items.value,...page.items.filter(x=>!seen.has(x.id))]; caseCursor.value=page.nextCursor } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
watch(() => [props.active, props.accessToken, props.selection?.tenant, props.selection?.project, busy.value], () => { if (!props.active || !props.accessToken || !props.selection || items.value || busy.value || dirty.value) return; const key=JSON.stringify([props.accessToken,path.value]); if (key === automaticAttempt) return; automaticAttempt=key; void load() }, { immediate: true })
function edit(item?: Case): void { if (busy.value || dirty.value || !canManage.value) return; editConflict.value=false; latestCase.value=null; editing.value=item ?? null; creating.value=!item; title.value=item?.title ?? ''; steps.value=item?.steps ?? ''; expected.value=item?.expected ?? ''; requirementId.value=item?.requirementId ?? ''; requirementVersion.value=item?.requirementVersion ? String(item.requirementVersion) : ''; requirementTitle.value=''; requirementChoices.value=null; error.value='' }
function cancelEdit(): void { if (busy.value || createId.value) return; editConflict.value=false; latestCase.value=null; editing.value=null; creating.value=false; title.value=''; steps.value=''; expected.value=''; requirementId.value=''; requirementVersion.value='' }
async function chooseRequirements(): Promise<void> {
  if (busy.value || !props.requirementEnabled || !props.selection || !canManage.value) return
  const token=props.accessToken; const url=path.value; const base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/requirements`
  busy.value=true; error.value=''
  try { const rows=await workflowRequest<Requirement[]>(token,base); if (props.accessToken===token && path.value===url) { requirementChoices.value=rows; requirementCursor.value=rows.length === 100 ? rows[rows.length-1]!.id : null; requirementQuery.value=''; appliedRequirementQuery.value='' } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function searchRequirements(more=false): Promise<void> {
  if (busy.value || !props.selection || !canManage.value || (more && !requirementCursor.value)) return
  const token=props.accessToken; const url=path.value; const query=more ? appliedRequirementQuery.value : requirementQuery.value.trim(); const after=more ? requirementCursor.value : null
  const params=new URLSearchParams({ keyword: query }); if (after) params.set('after',after)
  const base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/requirements/page?${params}`
  busy.value=true; error.value=''
  try { const page=await workflowRequest<{items:Requirement[];nextCursor:string|null}>(token,base); if (props.accessToken===token && path.value===url) { const previous=more ? (requirementChoices.value ?? []) : []; const seen=new Set(previous.map(x=>x.id)); requirementChoices.value=[...previous,...page.items.filter(x=>!seen.has(x.id))]; requirementCursor.value=page.nextCursor; appliedRequirementQuery.value=query } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
function selectRequirement(item: Requirement): void { requirementId.value=item.id; requirementVersion.value=String(item.version); requirementTitle.value=item.title; requirementChoices.value=null }
function clearRequirement(): void { requirementId.value=''; requirementVersion.value=''; requirementTitle.value=''; requirementChoices.value=null }
async function showLatestCase(): Promise<void> {
  if (busy.value || !editConflict.value || !editing.value || !canManage.value) return
  const token=props.accessToken; const url=path.value; const id=editing.value.id; busy.value=true; error.value=''
  try { const value=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(id)}`); if (props.accessToken===token && path.value===url && editing.value?.id===id) latestCase.value=value }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
function continueOnLatest(): void {
  if (busy.value || !editing.value || !latestCase.value) return
  const old=editing.value; const latest=latestCase.value
  if (title.value===old.title) title.value=latest.title
  if (steps.value===old.steps) steps.value=latest.steps
  if (expected.value===old.expected) expected.value=latest.expected
  if (requirementId.value===(old.requirementId ?? '') && requirementVersion.value===String(old.requirementVersion ?? '')) { requirementId.value=latest.requirementId ?? ''; requirementVersion.value=latest.requirementVersion ? String(latest.requirementVersion) : ''; requirementTitle.value='' }
  editing.value=latest; latestCase.value=null; editConflict.value=false; error.value=''; notice.value='已合并未修改的字段，请检查后保存。'
}
async function saveCase(): Promise<void> {
  if (busy.value || editConflict.value || !canManage.value || !title.value.trim() || !steps.value.trim() || !expected.value.trim() || (!!requirementId.value.trim() !== !!requirementVersion.value.trim())) return
  const token=props.accessToken; const url=path.value; const item=editing.value; busy.value=true; error.value=''
  const content={ title:title.value.trim(), steps:steps.value, expected:expected.value, requirementId:requirementId.value.trim() || null, requirementVersion:requirementVersion.value ? Number(requirementVersion.value) : null }
  try {
    if (item) await workflowRequest(token,`${url}/${encodeURIComponent(item.id)}`,'PUT',{ ...content, expectedVersion:item.version })
    else { createId.value ??= crypto.randomUUID(); await workflowRequest(token,url,'POST',{ ...content,id:createId.value }) }
    if (props.accessToken!==token || path.value!==url) return
    createId.value=null; editing.value=null; creating.value=false; title.value=''; steps.value=''; expected.value=''; notice.value='用例已保存。'
  } catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) createId.value=null; if (cause instanceof WorkflowError && cause.status===409 && item) { editConflict.value=true; latestCase.value=null } fail(cause) } }
  finally { busy.value=false }
  if (props.accessToken===token && path.value===url && !dirty.value) await load()
}
async function showRuns(item: Case, more=false): Promise<void> {
  if (busy.value || dirty.value || (more && (!runCursor.value || selected.value?.id!==item.id))) return
  const token=props.accessToken; const url=path.value; const suffix=more ? `?before=${encodeURIComponent(runCursor.value!)}` : ''; busy.value=true; error.value=''
  try { const page=await workflowRequest<{items:Run[];nextCursor:string|null}>(token,`${url}/${encodeURIComponent(item.id)}/executions/page${suffix}`); if (props.accessToken===token && path.value===url) { const previous=more ? (runs.value ?? []) : []; const seen=new Set(previous.map(x=>x.id)); selected.value=item; runs.value=[...previous,...page.items.filter(x=>!seen.has(x.id))]; runCursor.value=page.nextCursor } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function showRunVersion(item: Case, version: number): Promise<void> {
  if (busy.value || dirty.value) return
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try { const value=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(item.id)}/versions/${version}`); if (props.accessToken===token && path.value===url) details.value=value }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function showAssignments(item: Case, more=false): Promise<void> {
  if (busy.value || dirty.value || !canManage.value || (more && (!assignmentCursor.value || assignmentCase.value?.id!==item.id))) return
  const token=props.accessToken; const url=path.value; const suffix=more ? `?before=${encodeURIComponent(assignmentCursor.value!)}` : ''; busy.value=true; error.value=''
  try { const page=await workflowRequest<{items:TestAssignment[];nextCursor:string|null}>(token,`${url}/${encodeURIComponent(item.id)}/assignments/page${suffix}`); if (props.accessToken===token && path.value===url) { const previous=more ? (assignmentRows.value ?? []) : []; const seen=new Set(previous.map(x=>x.id)); assignmentCase.value=item; assignmentRows.value=[...previous,...page.items.filter(x=>!seen.has(x.id))]; assignmentCursor.value=page.nextCursor } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function searchTestMembers(): Promise<void> {
  if (busy.value || (!assigning.value && !handover.value) || !props.selection || !canManage.value) return
  const token=props.accessToken; const url=path.value; const base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
  busy.value=true; error.value=''
  try { const rows=await workflowRequest<{members:Member[];incomplete:boolean}>(token,`${base}/members/choices?purpose=testing&query=${encodeURIComponent(memberQuery.value.trim())}`); if (props.accessToken===token && path.value===url) { members.value=rows.members; membersIncomplete.value=rows.incomplete } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
function startAssignment(item: Case): void { if (busy.value || dirty.value || !canManage.value) return; assigning.value=item; assignee.value=null; dueDate.value=''; memberQuery.value=''; members.value=null; void searchTestMembers() }
function cancelAssignment(): void { if (!busy.value && !pendingAssignment.value) { assigning.value=null; members.value=null; assignee.value=null } }
async function saveAssignment(): Promise<void> {
  if (busy.value || !canManage.value || !assigning.value || !assignee.value) return
  const token=props.accessToken; const url=path.value; const item=assigning.value; busy.value=true; error.value=''
  pendingAssignment.value ??= {id:crypto.randomUUID(),caseVersion:item.version,assigneeIssuer:assignee.value.issuer,assigneeSubject:assignee.value.subject,dueDate:dueDate.value || null}
  try { await workflowRequest(token,`${url}/${encodeURIComponent(item.id)}/assignments`,'POST',pendingAssignment.value); if (props.accessToken!==token || path.value!==url) return; pendingAssignment.value=null; assigning.value=null; assignee.value=null; members.value=null; assignmentRows.value=null; assignmentCase.value=null; notice.value='测试已分派。'; emit('assignments-changed') }
  catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) pendingAssignment.value=null; fail(cause) } } finally { busy.value=false }
}
function beginTransition(row: TestAssignment, mode: 'cancel'|'reassign'): void {
  if (busy.value || dirty.value || !canManage.value || row.status!=='PENDING') return
  handover.value={row,mode}; transitionReason.value=''; assignee.value=null; members.value=null; memberQuery.value=''; pendingTransition.value=null; error.value=''
}
function cancelTransition(): void { if (!busy.value && !pendingTransition.value) { handover.value=null; transitionReason.value=''; assignee.value=null; members.value=null } }
async function saveTransition(): Promise<void> {
  if (busy.value || !handover.value || !assignmentCase.value || !canManage.value || !transitionReason.value.trim() || (handover.value.mode==='reassign' && !assignee.value)) return
  const token=props.accessToken; const url=path.value; const action=handover.value; const item=assignmentCase.value; busy.value=true; error.value=''
  pendingTransition.value ??= action.mode==='cancel' ? { requestId:crypto.randomUUID(),reason:transitionReason.value.trim() } : { requestId:crypto.randomUUID(),newAssignmentId:crypto.randomUUID(),assigneeIssuer:assignee.value!.issuer,assigneeSubject:assignee.value!.subject,reason:transitionReason.value.trim() }
  try { await workflowRequest(token,`${url}/assignments/${encodeURIComponent(action.row.id)}/${action.mode}`,'POST',pendingTransition.value); if (props.accessToken!==token || path.value!==url) return; handover.value=null; pendingTransition.value=null; transitionReason.value=''; assignee.value=null; members.value=null; transitionRows.value=null; notice.value=action.mode==='cancel' ? '测试待办已取消。' : '测试待办已重新分派。'; emit('assignments-changed') }
  catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) pendingTransition.value=null; fail(cause) } } finally { busy.value=false }
  if (props.accessToken===token && path.value===url && !dirty.value) await showAssignments(item)
}
async function showTransition(row: TestAssignment): Promise<void> {
  if (busy.value || dirty.value || !assignmentCase.value || !canManage.value) return
  const token=props.accessToken; const url=path.value; const item=assignmentCase.value; busy.value=true; error.value=''
  try { const rows=await workflowRequest<Transition[]>(token,`${url}/${encodeURIComponent(item.id)}/assignments/${encodeURIComponent(row.id)}/transitions`); if (props.accessToken===token && path.value===url) { transitionRows.value=rows; transitionRowId.value=row.id } }
  catch (cause) { if (props.accessToken===token && path.value===url) fail(cause) } finally { busy.value=false }
}
async function showReviews(item:Case,more=false):Promise<void>{
  if(busy.value || dirty.value || !canManage.value || (more && (!reviewCursor.value || reviewCase.value?.id!==item.id)))return
  const token=props.accessToken,url=path.value,after=more ? reviewCursor.value : null;busy.value=true;error.value=''
  try{const page=await workflowRequest<{items:Review[];nextCursor:string|null}>(token,`${url}/${encodeURIComponent(item.id)}/reviews/page${after ? `?after=${encodeURIComponent(after)}` : ''}`);if(props.accessToken===token && path.value===url){const previous=more ? reviewRows.value ?? [] : [];const seen=new Set(previous.map(x=>x.id));reviewRows.value=[...previous,...page.items.filter(x=>!seen.has(x.id))];reviewCase.value=item;reviewCursor.value=page.nextCursor}}
  catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
function startReviewRequest():void{if(busy.value || dirty.value || !canManage.value || !reviewCase.value)return;reviewRequestCase.value=reviewCase.value;reviewer.value=null;reviewers.value=null;reviewersIncomplete.value=false;reviewerQuery.value='';pendingReviewRequest.value=null}
async function searchReviewers():Promise<void>{
  if(busy.value || !props.selection || (!reviewRequestCase.value && !reviewChange.value) || !canManage.value)return
  const token=props.accessToken,url=path.value,base=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`;busy.value=true;error.value=''
  try{const data=await workflowRequest<{members:Member[];incomplete:boolean}>(token,`${base}/members/choices?query=${encodeURIComponent(reviewerQuery.value.trim())}`);if(props.accessToken===token && path.value===url){reviewers.value=data.members;reviewersIncomplete.value=data.incomplete}}
  catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function requestReview():Promise<void>{
  if(busy.value || !reviewRequestCase.value || !reviewer.value || !canManage.value)return
  const token=props.accessToken,url=path.value,item=reviewRequestCase.value;pendingReviewRequest.value ??= {id:crypto.randomUUID(),caseVersion:item.version,reviewerIssuer:reviewer.value.issuer,reviewerSubject:reviewer.value.subject};busy.value=true;error.value=''
  try{await workflowRequest(token,`${url}/${encodeURIComponent(item.id)}/reviews`,'POST',pendingReviewRequest.value);if(props.accessToken!==token || path.value!==url)return;pendingReviewRequest.value=null;reviewRequestCase.value=null;reviewer.value=null;reviewers.value=null;notice.value='评审已发起。'}
  catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingReviewRequest.value=null;fail(e)}}finally{busy.value=false}
  if(props.accessToken===token && path.value===url && !dirty.value)await showReviews(item)
}
function beginReviewChange(row:Review,mode:'cancel'|'reassign'):void{if(busy.value || dirty.value || !canManage.value || row.status!=='PENDING')return;reviewChange.value={row,mode};reviewChangeReason.value='';reviewer.value=null;reviewers.value=null;reviewersIncomplete.value=false;reviewerQuery.value='';pendingReviewChange.value=null}
async function saveReviewChange():Promise<void>{
  if(busy.value || !reviewChange.value || !reviewCase.value || !canManage.value || !reviewChangeReason.value.trim() || (reviewChange.value.mode==='reassign' && !reviewer.value))return
  const token=props.accessToken,url=path.value,change=reviewChange.value,item=reviewCase.value;pendingReviewChange.value ??= change.mode==='cancel' ? {requestId:crypto.randomUUID(),reason:reviewChangeReason.value.trim()} : {requestId:crypto.randomUUID(),newReviewId:crypto.randomUUID(),reviewerIssuer:reviewer.value!.issuer,reviewerSubject:reviewer.value!.subject,reason:reviewChangeReason.value.trim()};busy.value=true;error.value=''
  try{await workflowRequest(token,`${url}/reviews/${encodeURIComponent(change.row.id)}/${change.mode}`,'POST',pendingReviewChange.value);if(props.accessToken!==token || path.value!==url)return;reviewChange.value=null;pendingReviewChange.value=null;reviewChangeReason.value='';reviewer.value=null;reviewers.value=null;reviewTransitions.value=null;notice.value=change.mode==='cancel' ? '评审已取消。' : '评审已重新分派。';emit('reviews-changed')}
  catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingReviewChange.value=null;fail(e)}}finally{busy.value=false}
  if(props.accessToken===token && path.value===url && !dirty.value)await showReviews(item)
}
async function showReviewTransition(row:Review):Promise<void>{
  if(busy.value || dirty.value || !reviewCase.value || !canManage.value)return
  const token=props.accessToken,url=path.value,item=reviewCase.value;busy.value=true;error.value=''
  try{const rows=await workflowRequest<ReviewTransition[]>(token,`${url}/${encodeURIComponent(item.id)}/reviews/${encodeURIComponent(row.id)}/transitions`);if(props.accessToken===token && path.value===url){reviewTransitions.value=rows;reviewTransitionId.value=row.id}}
  catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
async function openReview(id:string):Promise<boolean>{
  if(busy.value || dirty.value || !canLeavePlan() || !props.selection || !props.accessToken || !props.selection.permissions?.includes('VIEW'))return false
  selectedView.value='cases';const token=props.accessToken,url=path.value;busy.value=true;error.value=''
  try{const review=await workflowRequest<Review>(token,`${url}/reviews/mine/${encodeURIComponent(id)}`);const item=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(review.caseId)}/versions/${review.caseVersion}`);if(props.accessToken!==token || path.value!==url)return false;reviewing.value={review,item};reviewDecision.value='';reviewNotes.value='';return true}
  catch(e){if(props.accessToken===token && path.value===url)fail(e);return false}finally{busy.value=false}
}
async function openExecution(caseId:string,executionId:string):Promise<boolean>{
  if(busy.value || dirty.value || !canLeavePlan() || !props.selection || !props.accessToken || !props.selection.permissions?.includes('VIEW'))return false
  selectedView.value='cases';const token=props.accessToken,url=path.value;busy.value=true;error.value=''
  try{const run=await workflowRequest<Run>(token,`${url}/${encodeURIComponent(caseId)}/executions/${encodeURIComponent(executionId)}`);const item=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(caseId)}/versions/${run.caseVersion}`);if(props.accessToken!==token || path.value!==url)return false;selected.value=item;runs.value=[run];runCursor.value=null;return true}
  catch(e){if(props.accessToken===token && path.value===url)fail(e);return false}finally{busy.value=false}
}
async function submitReview():Promise<void>{
  if(busy.value || !reviewing.value || !reviewDecision.value || (reviewDecision.value==='CHANGES_REQUESTED' && !reviewNotes.value.trim()))return
  const token=props.accessToken,url=path.value,id=reviewing.value.review.id;pendingReviewResult.value ??= {requestId:crypto.randomUUID(),decision:reviewDecision.value,notes:reviewNotes.value};busy.value=true;error.value=''
  try{await workflowRequest(token,`${url}/reviews/${encodeURIComponent(id)}/conclusion`,'POST',pendingReviewResult.value);if(props.accessToken!==token || path.value!==url)return;pendingReviewResult.value=null;reviewing.value=null;reviewDecision.value='';reviewNotes.value='';notice.value='评审结论已提交。';emit('reviews-changed')}
  catch(e){if(props.accessToken===token && path.value===url){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingReviewResult.value=null;fail(e)}}finally{busy.value=false}
}
async function openAssignment(id: string): Promise<boolean> {
  if (busy.value || dirty.value || !canLeavePlan() || !canExecute.value || !props.accessToken || !props.selection) return false
  selectedView.value='cases'
  const token=props.accessToken; const url=path.value; busy.value=true; error.value=''
  try {
    const assignment=await workflowRequest<TestAssignment>(token,`${url}/assignments/mine/${encodeURIComponent(id)}`); if (!assignment) throw new Error('测试待办已完成或不可访问，请刷新工作台。')
    const item=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(assignment.caseId)}/versions/${assignment.caseVersion}`)
    if (props.accessToken!==token || path.value!==url) return false
    executing.value=item; assignmentId.value=assignment.id; result.value=''; notes.value=''; return true
  } catch (cause) { if (props.accessToken===token && path.value===url) fail(cause); return false } finally { busy.value=false }
}
function startRun(item: Case): void { if (busy.value || dirty.value || !canExecute.value) return; executing.value=item; assignmentId.value=null; result.value=''; notes.value=''; error.value='' }
function cancelRun(): void { if (!busy.value && !pendingRun.value) { executing.value=null; assignmentId.value=null; notes.value='' } }
async function restoreRun():Promise<void>{
  if(busy.value || dirty.value || !savedRun.value || !canExecute.value || !props.accessToken)return
  const saved=savedRun.value,token=props.accessToken,url=path.value;busy.value=true;error.value=''
  try{const item=await workflowRequest<Case>(token,`${url}/${encodeURIComponent(saved.caseId)}/versions/${saved.request.caseVersion}`);if(props.accessToken!==token || path.value!==url)return;if(item.id!==saved.caseId || item.version!==saved.request.caseVersion)throw new Error('用例版本不匹配，请核实后重试。');executing.value=item;assignmentId.value=saved.assignmentId;pendingRun.value=saved.request;result.value=saved.request.result;notes.value=saved.request.notes}
  catch(e){if(props.accessToken===token && path.value===url)fail(e)}finally{busy.value=false}
}
function clearSavedRun():void{if(!savedRun.value || busy.value || dirty.value)return;if(!removeSavedRun(runStorageKey(props.accessToken,props.selection ?? null),savedRun.value.request.id)){error.value='无法清除本地记录，请检查浏览器存储后重试。';return}savedRun.value=null}
async function saveRun(): Promise<void> {
  if (busy.value || !canExecute.value || !executing.value || !result.value || (result.value !== 'PASS' && !notes.value.trim())) return
  const token=props.accessToken; const url=path.value; const item=executing.value;const key=runStorageKey(token,props.selection ?? null);const existing=readSavedRun(key)
  if(existing && existing.request.id!==pendingRun.value?.id){savedRun.value=existing;error.value='当前项目有尚未确认的执行，请先取消当前输入并恢复或清除本地记录。';return}
  busy.value=true; error.value='';pendingRun.value ??= { id:crypto.randomUUID(), caseVersion:item.version, result:result.value, notes:notes.value }
  const sent=pendingRun.value;const saved:SavedRun={caseId:item.id,assignmentId:assignmentId.value,request:sent};storageWarning.value=!writeSavedRun(key,saved);if(!storageWarning.value)savedRun.value=saved
  try { await workflowRequest(token,assignmentId.value ? `${url}/assignments/${encodeURIComponent(assignmentId.value)}/execute` : `${url}/${encodeURIComponent(item.id)}/executions`,'POST',assignmentId.value ? { id:sent.id, result:sent.result, notes:sent.notes } : sent); if (props.accessToken!==token || path.value!==url) return;const cleared=removeSavedRun(key,sent.id);savedRun.value=cleared?null:readSavedRun(key);storageWarning.value=false;pendingRun.value=null; executing.value=null; assignmentId.value=null; assignmentRows.value=null; assignmentCase.value=null; notes.value=''; notice.value=cleared?'执行结果已记录。':'执行结果已记录，但本地恢复记录未能清除，请检查浏览器存储。'; emit('assignments-changed') }
  catch (cause) { if (props.accessToken===token && path.value===url) { if (cause instanceof WorkflowError && [400,409].includes(cause.status)) {removeSavedRun(key,sent.id);savedRun.value=null;pendingRun.value=null} fail(cause) } }
  finally { busy.value=false }
  if (props.accessToken===token && path.value===url && !dirty.value) await showRuns(item)
}
</script>
<template>
  <section class="content-panel test-management" aria-label="测试用例">
    <nav class="test-management-tabs" aria-label="测试管理视图"><button class="test-management-tab" :aria-current="selectedView === 'cases' ? 'page' : undefined" :disabled="busy || dirty || !canLeavePlan()" @click="selectedView='cases'">测试用例</button><button class="test-management-tab" :aria-current="selectedView === 'plans' ? 'page' : undefined" :disabled="busy || dirty || !canLeavePlan()" @click="selectedView='plans'">测试计划</button></nav>
    <TestPlans v-if="selectedView === 'plans'" ref="planView" :access-token="accessToken" :selection="selection" :active="!!active" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" @assignments-changed="emit('assignments-changed')" />
    <div v-show="selectedView === 'cases'">
    <div class="work-item-toolbar"><button class="button button-secondary" :disabled="busy || dirty" @click="load">刷新列表</button><button v-if="canManage" class="button button-primary" :disabled="busy || dirty" @click="edit()">新建用例</button></div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="savedRun && !pendingRun" class="workspace-alert" role="status"><p>本项目有一条尚未确认的测试执行。</p><div class="review-actions"><button class="button button-secondary" :disabled="busy || dirty || !canExecute" @click="restoreRun">恢复未确认执行</button><button class="button button-secondary" :disabled="busy || dirty" @click="clearSavedRun">清除本地记录</button></div><p>清除本地记录不会更改服务端已保存的执行结果。</p></div>
    <p v-if="storageWarning && pendingRun" class="workspace-alert" role="status">浏览器无法保存恢复记录，请保持当前页面并重试。</p>
    <div v-if="recovered" class="workspace-form"><label>未保存内容<textarea :value="recovered" aria-label="未保存测试草稿" readonly rows="5" /></label><button v-if="reauthenticationRequired" class="button button-primary" type="button" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" type="button" @click="recovered = ''">清除本地草稿</button></div>
    <div v-if="creating || editing" class="workspace-form requirement-editor">
      <label>用例标题<input v-model="title" aria-label="用例标题" maxlength="255" :disabled="busy || !!createId" /></label>
      <label>测试步骤<textarea v-model="steps" aria-label="测试步骤" rows="3" :disabled="busy || !!createId" /></label>
      <label>预期结果<textarea v-model="expected" aria-label="预期结果" rows="3" :disabled="busy || !!createId" /></label>
      <div class="workspace-form"><div class="section-heading"><strong>关联需求（选填）</strong><button v-if="requirementEnabled" class="button button-secondary" :disabled="busy || !!createId" @click="chooseRequirements">选择需求</button></div><p v-if="requirementId" class="requirement-detail-description">{{ requirementTitle || requirementId }} · 第 {{ requirementVersion }} 版 <button class="button button-secondary" :disabled="busy || !!createId" @click="clearRequirement">解除关联</button></p><p v-else class="workspace-meta">尚未关联需求。</p><div v-if="requirementChoices"><p v-if="!requirementChoices.length">{{ appliedRequirementQuery ? '没有匹配的需求。' : '当前项目暂无需求。' }}</p><div class="workspace-row"><label>搜索需求<input v-model="requirementQuery" aria-label="搜索需求" :disabled="busy" @keyup.enter="searchRequirements()" /></label><button class="button button-secondary" :disabled="busy" @click="searchRequirements()">搜索</button></div><div class="review-actions"><button v-for="requirement in requirementChoices" :key="requirement.id" class="button button-secondary" :title="requirement.title" :aria-label="`关联${requirement.title} 第 ${requirement.version} 版`" @click="selectRequirement(requirement)">{{ requirement.title }} · 第 {{ requirement.version }} 版</button></div><button v-if="requirementCursor" class="button button-secondary" :disabled="busy" @click="searchRequirements(true)">加载更多需求</button></div></div>
      <div v-if="editConflict" class="workspace-alert" role="status"><p>用例已被其他人更新，你的修改仍在下方。请查看最新版本并确认合并。</p><button class="button button-secondary" :disabled="busy" @click="showLatestCase">查看最新版本</button><div v-if="latestCase"><p>最新版本：第 {{ latestCase.version }} 版</p><p>标题：{{ latestCase.title }}</p><p class="requirement-detail-description">步骤：{{ latestCase.steps }}</p><p class="requirement-detail-description">预期：{{ latestCase.expected }}</p><p>关联需求：{{ latestCase.requirementId || '无' }}<span v-if="latestCase.requirementVersion"> · 第 {{ latestCase.requirementVersion }} 版</span></p><p>未修改的字段采用最新版本；你改过的字段保留当前输入，请检查后保存。</p><button class="button button-secondary" :disabled="busy" @click="continueOnLatest">基于最新版本继续编辑</button></div></div><div class="review-actions"><button class="button button-primary" :disabled="busy || editConflict || !title.trim() || !steps.trim() || !expected.trim()" @click="saveCase">{{ createId ? '重试创建' : '保存用例' }}</button><button v-if="!createId" class="button button-secondary" :disabled="busy" @click="cancelEdit">取消</button></div>
      <p v-if="createId" class="workspace-meta">创建结果尚未确认，请重试同一请求。</p>
    </div>
    <div v-if="assigning" class="workspace-form requirement-editor"><p><strong>{{ assigning.title }}</strong> · 第 {{ assigning.version }} 版</p><div class="workspace-row test-assignment-search"><label>搜索测试人员<input v-model="memberQuery" aria-label="搜索测试人员" :disabled="busy || !!pendingAssignment" /></label><button class="button button-secondary" :disabled="busy || !!pendingAssignment" @click="searchTestMembers">搜索人员</button></div><p v-if="membersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="members && !members.length && !membersIncomplete">没有可分派的测试人员。</p><div v-if="members" class="review-actions"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :disabled="busy || !!pendingAssignment" :title="member.issuer" :aria-label="`选择测试人员 ${member.subject}（${member.issuer}）`" @click="assignee=member">{{ member.subject }}</button></div><p v-if="assignee">执行人：{{ assignee.subject }}</p><label>截止日期（选填）<input v-model="dueDate" aria-label="测试截止日期" type="date" :disabled="busy || !!pendingAssignment" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !assignee" @click="saveAssignment">{{ pendingAssignment ? '重试分派' : '确认分派测试' }}</button><button v-if="!pendingAssignment" class="button button-secondary" :disabled="busy" @click="cancelAssignment">取消</button></div><p v-if="pendingAssignment">分派结果尚未确认，请重试同一请求。</p></div>
    <div v-if="handover" class="workspace-form requirement-editor"><p><strong>{{ handover.mode === 'cancel' ? '取消测试待办' : '重新分派测试' }}</strong> · {{ handover.row.assigneeSubject }}</p><div v-if="handover.mode === 'reassign'"><div class="workspace-row"><label>搜索测试人员<input v-model="memberQuery" aria-label="搜索接手人员" :disabled="busy || !!pendingTransition" /></label><button class="button button-secondary" :disabled="busy || !!pendingTransition" @click="searchTestMembers">搜索接手人员</button></div><p v-if="membersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="members && !members.length && !membersIncomplete">没有可分派的测试人员。</p><div v-if="members" class="review-actions"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :disabled="busy || !!pendingTransition" :title="member.issuer" :aria-label="`选择接手人员 ${member.subject}（${member.issuer}）`" @click="assignee=member">{{ member.subject }}</button></div><p v-if="assignee">接手人：{{ assignee.subject }}</p></div><label>调整原因<textarea v-model="transitionReason" aria-label="调整原因" maxlength="1000" rows="2" :disabled="busy || !!pendingTransition" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !transitionReason.trim() || (handover.mode === 'reassign' && !assignee)" @click="saveTransition">{{ pendingTransition ? '重试提交' : handover.mode === 'cancel' ? '确认取消待办' : '确认重新分派' }}</button><button v-if="!pendingTransition" class="button button-secondary" :disabled="busy" @click="cancelTransition">返回</button></div><p v-if="pendingTransition">操作结果尚未确认，请重试同一请求。</p></div>
    <div v-if="reviewRequestCase" class="workspace-form requirement-editor"><p><strong>发起评审</strong> · {{ reviewRequestCase.title }} · 第 {{ reviewRequestCase.version }} 版</p><div class="workspace-row"><label>搜索评审人<input v-model="reviewerQuery" aria-label="搜索评审人" :disabled="busy || !!pendingReviewRequest" /></label><button class="button button-secondary" :disabled="busy || !!pendingReviewRequest" @click="searchReviewers">搜索评审人</button></div><p v-if="reviewersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="reviewers && !reviewers.length && !reviewersIncomplete">没有可选择的项目成员。</p><div v-if="reviewers" class="review-actions"><button v-for="member in reviewers" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :disabled="busy || !!pendingReviewRequest" :title="member.issuer" :aria-label="`选择评审人 ${member.subject}（${member.issuer}）`" @click="reviewer=member">{{ member.subject }}</button></div><p v-if="reviewer">评审人：{{ reviewer.subject }}</p><div class="review-actions"><button class="button button-primary" :disabled="busy || !reviewer" @click="requestReview">{{ pendingReviewRequest ? '重试发起评审' : '确认发起评审' }}</button><button v-if="!pendingReviewRequest" class="button button-secondary" :disabled="busy" @click="reviewRequestCase=null;reviewer=null;reviewers=null">取消</button></div><p v-if="pendingReviewRequest">结果尚未确认，请重试同一请求。</p></div>
    <div v-if="reviewChange" class="workspace-form requirement-editor"><p><strong>{{ reviewChange.mode==='cancel' ? '取消评审' : '重新分派评审' }}</strong> · {{ reviewChange.row.reviewerSubject }}</p><div v-if="reviewChange.mode==='reassign'"><div class="workspace-row"><label>搜索评审人<input v-model="reviewerQuery" aria-label="搜索接手评审人" :disabled="busy || !!pendingReviewChange" /></label><button class="button button-secondary" :disabled="busy || !!pendingReviewChange" @click="searchReviewers">搜索接手评审人</button></div><p v-if="reviewersIncomplete">结果较多，请输入更完整的账号。</p><div v-if="reviewers" class="review-actions"><button v-for="member in reviewers" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :disabled="busy || !!pendingReviewChange" :title="member.issuer" :aria-label="`选择接手评审人 ${member.subject}（${member.issuer}）`" @click="reviewer=member">{{ member.subject }}</button></div><p v-if="reviewer">评审人：{{ reviewer.subject }}</p></div><label>调整原因<textarea v-model="reviewChangeReason" aria-label="评审调整原因" maxlength="1000" rows="2" :disabled="busy || !!pendingReviewChange" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !reviewChangeReason.trim() || (reviewChange.mode==='reassign' && !reviewer)" @click="saveReviewChange">{{ pendingReviewChange ? '重试评审调整' : reviewChange.mode==='cancel' ? '确认取消评审' : '确认重新分派评审' }}</button><button v-if="!pendingReviewChange" class="button button-secondary" :disabled="busy" @click="reviewChange=null;reviewer=null;reviewers=null">返回</button></div><p v-if="pendingReviewChange">结果尚未确认，请重试同一请求。</p></div>
    <div v-if="reviewing" class="workspace-form requirement-editor"><p><strong>{{ reviewing.item.title }}</strong> · 第 {{ reviewing.item.version }} 版</p><p class="requirement-detail-description">步骤：{{ reviewing.item.steps }}</p><p class="requirement-detail-description">预期：{{ reviewing.item.expected }}</p><label>评审结论<select v-model="reviewDecision" aria-label="评审结论" :disabled="busy || !!pendingReviewResult"><option value="" disabled>请选择</option><option value="APPROVED">通过</option><option value="CHANGES_REQUESTED">需要修改</option></select></label><label>评审说明<textarea v-model="reviewNotes" aria-label="评审说明" :disabled="busy || !!pendingReviewResult" rows="3" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !reviewDecision || (reviewDecision === 'CHANGES_REQUESTED' && !reviewNotes.trim())" @click="submitReview">{{ pendingReviewResult ? '重试提交评审' : '提交评审结论' }}</button><button v-if="!pendingReviewResult" class="button button-secondary" :disabled="busy" @click="reviewing=null;reviewNotes=''">取消</button></div><p v-if="pendingReviewResult">结果尚未确认，请重试同一请求。</p></div>
    <div v-if="executing" class="workspace-form requirement-editor"><p><strong>{{ executing.title }}</strong> · 第 {{ executing.version }} 版</p><p class="requirement-detail-description">步骤：{{ executing.steps }}</p><p class="requirement-detail-description">预期：{{ executing.expected }}</p>
      <label>执行结果<select v-model="result" aria-label="执行结果" :disabled="busy || !!pendingRun"><option value="" disabled>请选择结果</option><option value="PASS">通过</option><option value="FAIL">失败</option><option value="BLOCKED">阻塞</option><option value="SKIPPED">跳过</option></select></label>
      <label>执行说明<textarea v-model="notes" aria-label="执行说明" :disabled="busy || !!pendingRun" rows="3" /></label>
      <div class="review-actions"><button class="button button-primary" :disabled="busy || !result || (result !== 'PASS' && !notes.trim())" @click="saveRun">{{ pendingRun ? '重试记录' : '记录执行' }}</button><button v-if="!pendingRun" class="button button-secondary" :disabled="busy" @click="cancelRun">取消</button></div>
      <p v-if="pendingRun" class="workspace-meta">执行结果尚未确认，请重试同一请求。</p>
    </div>
    <div v-if="items" class="workspace-history record-list" role="table" aria-label="项目测试用例"><div class="record-head record-requirement" role="row"><span>用例</span><span>版本</span><span>操作</span></div><p v-if="!items.length">当前项目暂无测试用例。</p><ul><li v-for="item in items" :key="item.id" class="record-summary record-requirement" role="row"><span class="record-title"><button class="record-title-button" :disabled="busy || dirty" :title="item.title" :aria-label="`查看用例 ${item.title}`" @click="details = item">{{ item.title }}</button></span><span>第 {{ item.version }} 版</span><div class="record-actions"><button v-if="canManage" class="button button-secondary" :disabled="busy || dirty" :aria-label="`编辑 ${item.title}`" @click="edit(item)">编辑</button><button v-if="canManage" class="button button-secondary" :disabled="busy || dirty" :aria-label="`评审 ${item.title}`" @click="showReviews(item)">评审</button><button v-if="canManage" class="button button-secondary" :disabled="busy || dirty" :aria-label="`分派记录 ${item.title}`" @click="showAssignments(item)">分派记录</button><button v-if="canManage" class="button button-secondary" :disabled="busy || dirty" :aria-label="`分派测试 ${item.title}`" @click="startAssignment(item)">分派</button><button v-if="canExecute" class="button button-secondary" :disabled="busy || dirty" :aria-label="`执行 ${item.title}`" @click="startRun(item)">执行</button><button class="button button-secondary" :disabled="busy || dirty" :aria-label="`执行记录 ${item.title}`" @click="showRuns(item)">执行记录</button></div></li></ul><button v-if="caseCursor" class="button button-secondary" :disabled="busy || dirty" @click="loadMoreCases">加载更多用例</button></div>
    <div v-if="details" class="workspace-history" aria-label="用例详情"><div class="section-heading"><strong>{{ details.title }} · 第 {{ details.version }} 版</strong><button class="button button-secondary" :disabled="busy || dirty" @click="details = null">关闭详情</button></div><p>测试步骤</p><p class="requirement-detail-description">{{ details.steps }}</p><p>预期结果</p><p class="requirement-detail-description">{{ details.expected }}</p><p v-if="details.requirementId" class="requirement-detail-description">关联需求：{{ details.requirementId }} · 第 {{ details.requirementVersion }} 版</p></div>
    <div v-if="reviewRows && reviewCase" class="workspace-history test-review-history"><div class="section-heading"><strong>{{ reviewCase.title }} · 评审记录</strong><button class="button button-primary" :disabled="busy || dirty" @click="startReviewRequest">发起评审</button></div><p v-if="!reviewRows.length">暂无评审记录。</p><template v-else><div class="test-review-header"><span>评审人</span><span>版本</span><span>结论</span><span>说明</span><span>操作</span></div><div v-for="row in reviewRows" :key="row.id" class="test-review-entry"><div class="test-review-row"><span class="test-review-person" :title="`${row.reviewerSubject}（${row.reviewerIssuer}）`">{{ row.reviewerSubject }} <small>{{ row.reviewerIssuer }}</small></span><span>第 {{ row.caseVersion }} 版</span><span><span class="test-review-status" :class="{ 'is-approved': row.status === 'COMPLETED' && row.decision === 'APPROVED', 'is-attention': row.status === 'COMPLETED' && row.decision === 'CHANGES_REQUESTED' }">{{ row.status === 'CANCELLED' ? '已取消' : row.status === 'PENDING' ? '待评审' : row.decision === 'APPROVED' ? '通过' : '需要修改' }}</span></span><span class="test-review-notes" :title="row.notes || ''">{{ row.notes || '—' }}</span><span class="test-review-actions"><button v-if="row.status === 'PENDING'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`取消 ${row.reviewerSubject} 的评审`" @click="beginReviewChange(row,'cancel')">取消</button><button v-if="row.status === 'PENDING'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`重新分派 ${row.reviewerSubject} 的评审`" @click="beginReviewChange(row,'reassign')">重新分派</button><button v-if="row.status === 'CANCELLED'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`查看 ${row.reviewerSubject} 的评审调整`" @click="showReviewTransition(row)">调整记录</button></span></div><p v-if="reviewTransitionId===row.id && reviewTransitions && !reviewTransitions.length" class="test-review-audit">暂无调整记录。</p><p v-for="entry in reviewTransitionId===row.id ? reviewTransitions : []" :key="entry.requestId" class="test-review-audit">{{ entry.action==='REASSIGN' ? '重新分派' : '取消' }} · {{ entry.actorSubject }}（{{ entry.actorIssuer }}） · {{ entry.createdAt }} UTC · {{ entry.reason }}</p></div></template><button v-if="reviewCursor" class="button button-secondary" :disabled="busy || dirty" @click="showReviews(reviewCase,true)">加载更多评审记录</button></div>
    <div v-if="assignmentRows && assignmentCase" class="workspace-history" aria-label="测试分派记录"><p>{{ assignmentCase.title }} · 分派记录</p><p v-if="!assignmentRows.length">暂无分派记录。</p><div v-for="row in assignmentRows" :key="row.id" class="requirement-detail-description"><span>{{ row.assigneeSubject }}（{{ row.assigneeIssuer }}） · 第 {{ row.caseVersion }} 版 · {{ row.status === 'CANCELLED' ? '已取消' : row.status === 'COMPLETED' ? `已完成 · ${{ PASS: '通过', FAIL: '失败', SKIPPED: '跳过' }[row.outcome ?? ''] ?? '结果未知'}` : row.outcome === 'BLOCKED' ? '待执行 · 阻塞' : '待执行' }} · 截止：{{ row.dueDate || '未设置' }}</span> <button v-if="row.status === 'PENDING'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`取消 ${row.assigneeSubject} 的测试待办`" @click="beginTransition(row,'cancel')">取消待办</button> <button v-if="row.status === 'PENDING'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`重新分派 ${row.assigneeSubject} 的测试待办`" @click="beginTransition(row,'reassign')">重新分派</button> <button v-if="row.status === 'CANCELLED'" class="button button-secondary" :disabled="busy || dirty" :aria-label="`查看 ${row.assigneeSubject} 的调整记录`" @click="showTransition(row)">调整记录</button><p v-if="transitionRowId === row.id && transitionRows && !transitionRows.length">暂无调整记录。</p><p v-for="entry in transitionRowId === row.id ? transitionRows : []" :key="entry.createdAt">{{ entry.action === 'REASSIGN' ? '重新分派' : '取消' }} · {{ entry.actorSubject }}（{{ entry.actorIssuer }}） · {{ entry.createdAt }} UTC · {{ entry.reason }}</p></div><button v-if="assignmentCursor" class="button button-secondary" :disabled="busy || dirty" @click="showAssignments(assignmentCase,true)">加载更多分派记录</button></div>
    <div v-if="runs && selected" class="workspace-history"><p>{{ selected.title }} · 执行记录</p><p v-if="!runs.length">暂无执行记录。</p><div v-for="run in runs" :key="run.id"><p>第 {{ run.caseVersion }} 版 · {{ ({ PASS:'通过', FAIL:'失败', BLOCKED:'阻塞', SKIPPED:'跳过' } as Record<string,string>)[run.result] ?? run.result }} · {{ run.actorSubject }} · {{ run.executedAt }} UTC</p><p class="requirement-detail-description">{{ run.notes || '无说明' }}</p><button class="button button-secondary" :disabled="busy || dirty || !!defectRun || !!evidenceRun" :aria-label="`查看执行用例第 ${run.caseVersion} 版`" @click="showRunVersion(selected, run.caseVersion)">查看执行用例</button><button v-if="defectLinksEnabled" class="button button-secondary" :disabled="busy || dirty || !!defectRun || !!evidenceRun" :aria-label="`查看执行 ${run.id} 的关联缺陷`" @click="defectRun=run.id">关联缺陷</button><button v-if="evidenceEnabled" class="button button-secondary" :disabled="busy || dirty || !!defectRun || !!evidenceRun" :aria-label="`查看执行 ${run.id} 的附件`" @click="evidenceRun=run.id">附件</button></div><button v-if="runCursor" class="button button-secondary" :disabled="busy || dirty || !!defectRun || !!evidenceRun" @click="showRuns(selected,true)">加载更多执行记录</button></div>
    <TestExecutionDefects v-if="defectRun && selected && selection" ref="defectLinks" :access-token="accessToken" :selection="selection" :case-id="selected.id" :execution-id="defectRun" :editable="canExecute" @close="defectRun=null" @open="emit('open-work-item',$event)" @session-expired="emit('session-expired')" />
    <div v-if="evidenceSelection && selection" class="workspace-form"><div class="workbench-customizer-toolbar"><button class="button button-secondary" :disabled="evidenceDirty" @click="evidenceRun=null">关闭附件</button></div><TestExecutionEvidence ref="evidenceView" :access-token="accessToken" :selection="selection" :execution="evidenceSelection" @dirty-change="evidenceDirty=$event" @access-denied="evidenceAccessDenied" /></div>
    </div>
  </section>
</template>
