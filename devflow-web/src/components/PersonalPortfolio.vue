<script setup lang="ts">
import { ListTodo, RefreshCw, CalendarClock, CalendarDays, AlarmClock, CircleCheck, Bookmark, ListFilter, Search, Flag } from '@lucide/vue'
import {recoveryIdentity} from '../recoveryIdentity'
import {getQuickStatus,quickStatusKeys} from '../quickStatusMemory'
import {matchesPersonalKeyword} from '../personalListFilters'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, useId, watch } from 'vue'
import { loadPersonalPortfolio, loadPersonalPortfolioBatch, validatePortfolioProjects, type PortfolioItem } from '../api/personalPortfolio'
import { WorkflowError, workflowRequest } from '../api/workflow'
import PersonalSavedViews, { type SavedFilters } from './PersonalSavedViews.vue'
import WorkItemAcknowledgement from './WorkItemAcknowledgement.vue'
import PersonalQuickStart from './PersonalQuickStart.vue'
import PortfolioProjectLookup from './PortfolioProjectLookup.vue'
import type {ProjectSelection} from '../types'
import { addCalendarDays, beijingDate, validDueDate } from '../planDates'
import { knownWorkItemStatus as knownStatus } from '../workItemStatus'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean; serverAggregation?: boolean; batchEnabled?:boolean; hideHeading?: boolean; deferEnabled?:boolean; deferScheduleEnabled?:boolean; orderEnabled?:boolean; savedViewsEnabled?:boolean; iterationEnabled?:boolean; savedIterationEnabled?:boolean; acknowledgementEnabled?:boolean; acknowledgementAutoDueEnabled?:boolean; savedAcknowledgementEnabled?:boolean; savedUpcomingEnabled?:boolean; timeEnabled?:boolean; dependencyEnabled?:boolean; savedDependencyEnabled?:boolean; hierarchyFilterEnabled?:boolean; savedHierarchyEnabled?:boolean; savedFocusEnabled?:boolean; severityEnabled?:boolean; savedSeverityEnabled?:boolean; quickStartEnabled?:boolean; planEditingEnabled?:boolean; workflowEnabled?:boolean; canChooseProject?:boolean; defectVerificationEnabled?:boolean }>()
const emit = defineEmits<{ 'choose-project': []; 'session-expired': []; open: [item: PortfolioItem]; 'open-time': [item: PortfolioItem]; 'open-verification': [item: PortfolioItem]; 'open-defect-review': [item: PortfolioItem]; 'open-plan': [item: PortfolioItem] }>()
const portfolioRoot = ref<HTMLElement | null>(null)
const portfolioId=useId()
function focusSearchShortcut(event: KeyboardEvent): void {
  if (!props.active || props.opening || quickEditing.value.size>0 || event.defaultPrevented || event.key !== '/' || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || event.isComposing) return
  const target = event.target instanceof Element ? event.target : null
  if (target?.closest('input, textarea, select, [contenteditable]:not([contenteditable="false"])') || document.querySelector('dialog[open], [role="dialog"][aria-modal="true"]')) return
  const search = portfolioRoot.value?.querySelector<HTMLInputElement>('input[aria-label="搜索工作项标题或编号"]')
  if (search && !search.disabled) { event.preventDefault(); search.focus() }
}
function clearSearchShortcut(event: KeyboardEvent): void {
  if (!props.active || props.opening || event.isComposing || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey || (!keyword.value && !scopedSearch.value)) return
  if (scopedProject.value && scopedSearch.value) {
    if (scopeChangeDisabled.value) return
    event.preventDefault(); event.stopPropagation(); cancelScopedSearch(); return
  }
  event.preventDefault(); event.stopPropagation(); keyword.value = ''
}
const items = ref<PortfolioItem[] | null>(null); const loading = ref(false); const incomplete = ref(false); const error = ref(''); const quickNotice = ref('')
const scopedProject=ref<ProjectSelection|null>(null),scopedSearch=ref('')
const scopedCursor=ref<string|null>(null),scopedMoreBusy=ref(false),scopedPageIncomplete=ref(false),scopedMoreError=ref('')
let scopedSeenCursors=new Set<string>(),scopedPageCount=1
const batchMode=ref(false),batchCursor=ref<string|null>(null),batchBusy=ref(false),batchError=ref(''),batchPageIncomplete=ref(false)
let batchSeen=new Set<string>(),batchPageCount=1
function pendingQuickStart(item:PortfolioItem):{fromStatus?:string;request:{status:string;expectedVersion:number;requestId:string}}|null{const identity=recoveryIdentity(props.accessToken);if(!identity)return null;const scope=[identity.issuer,identity.subject,item.project.tenant,item.project.project];for(const key of [`devflow.quick-status.v2:${JSON.stringify([...scope,item.id.value])}`,`devflow.quick-status.v1:${JSON.stringify(scope)}`]){try{const value=JSON.parse(getQuickStatus(key)||sessionStorage.getItem(key)||'null');if(value?.itemId===item.id.value&&['IN_PROGRESS','DONE','BLOCKED'].includes(value?.request?.status)&&Number.isSafeInteger(value?.request?.expectedVersion)&&value.request.expectedVersion>0&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value?.request?.requestId))return value}catch{/* Try the next key. */}}return null}
function hasPendingQuickStart(item:PortfolioItem):boolean{return !!pendingQuickStart(item)}
async function recoverMissingQuickStarts(token:string,rows:PortfolioItem[],current:()=>boolean,selected?:ProjectSelection):Promise<boolean>{
 const identity=recoveryIdentity(token);if(!identity)return false
 const candidates:PortfolioItem[]=[];let incomplete=false
 const keys=new Set(quickStatusKeys());try{for(let i=0;i<sessionStorage.length;i++){const key=sessionStorage.key(i);if(key)keys.add(key)}}catch{incomplete=true}
 for(const key of keys){
  const prefix=key.startsWith('devflow.quick-status.v2:')?'devflow.quick-status.v2:':key.startsWith('devflow.quick-status.v1:')?'devflow.quick-status.v1:':null
  if(!prefix)continue
  let scope:unknown;try{scope=JSON.parse(key.slice(prefix.length))}catch{continue}
  if(!Array.isArray(scope)||scope.length!==(prefix.includes('.v2:')?5:4)||scope[0]!==identity.issuer||scope[1]!==identity.subject)continue
  let id:unknown=scope[4];if(prefix.includes('.v1:'))try{id=JSON.parse(sessionStorage.getItem(key)||'null')?.itemId}catch{continue}
  const [,,tenant,project]=scope
  if(selected && (tenant!==selected.tenant || project!==selected.project))continue
  if([tenant,project,id].some(v=>typeof v!=='string'||!v||v.length>255))continue
  if(rows.some(row=>row.project.tenant===tenant&&row.project.project===project&&row.id.value===id)||candidates.some(row=>row.project.tenant===tenant&&row.project.project===project&&row.id.value===id))continue
  const item={id:{value:id as string},title:'',status:'DONE',type:'TASK',project:{tenant,project,name:project}} as PortfolioItem
  if(hasPendingQuickStart(item))candidates.push(item)
 }
 if(candidates.length>30)incomplete=true
 for(const item of candidates.slice(0,30)){if(!current())return true;const base=`/api/v1/tenants/${encodeURIComponent(item.project.tenant)}/projects/${encodeURIComponent(item.project.project)}`;try{const [permissions,detail]=await Promise.all([workflowRequest<string[]>(token,`${base}/my-permissions`),workflowRequest<{id:{value:string};title:string;status:PortfolioItem['status'];type:PortfolioItem['type'];version:number;assigneeIssuer:string|null;assigneeSubject:string|null}>(token,`${base}/work-items/${encodeURIComponent(item.id.value)}`)]);if(!current())return true;if(!hasPendingQuickStart(item))continue;const pending=pendingQuickStart(item);const replayReopenedDefect=!!pending && pending.fromStatus==='DONE' && pending.request.status==='IN_PROGRESS' && detail.type==='DEFECT' && Number.isSafeInteger(detail.version) && detail.version>pending.request.expectedVersion;const verifierReopen=!!pending && pending.fromStatus==='DONE' && pending.request.status==='IN_PROGRESS' && detail.type==='DEFECT' && Array.isArray(permissions) && permissions.includes('VERIFY_DEFECT');if(!Array.isArray(permissions)||(!permissions.includes('UPDATE_WORK_ITEM')&&!verifierReopen)||((detail.assigneeIssuer!==identity.issuer||detail.assigneeSubject!==identity.subject)&&!replayReopenedDefect)||detail.id?.value!==item.id.value||typeof detail.title!=='string'||!knownStatus(detail.status)||!['TASK','DEFECT'].includes(detail.type??'')){incomplete=true;continue}rows.push({...item,title:detail.title,status:detail.status,type:detail.type})}catch(cause){if(cause instanceof WorkflowError&&cause.status===401)throw cause;incomplete=true}}
 return incomplete
}
const ackTarget=ref<PortfolioItem|null>(null),ackPending=ref(false),ackPanel=ref<HTMLElement|null>(null),ackRevalidating=ref(false),ackRefreshKey=ref(0)
type HandoffContext={version:number;kind:string;actorIssuer?:string;actorSubject:string;reason:string;expectation?:string|null;expectedResponseBy?:string|null}
const ackContext=ref<HandoffContext|null>(null),ackContextLoading=ref(false),ackContextError=ref('');let ackContextGeneration=0,ackPlanGeneration=0;const ackPlanRequests=reactive(new Map<string,number>())
const failedPlanReads = reactive(new Set<string>())
const failedVerification=ref<string|null>(null),reopenExplanation=ref<string|null>(null),failedVerificationLoading=ref(false),failedVerificationError=ref(false),ackAssignmentVersion=ref<number|null>(null);let failedVerificationGeneration=0,failedVerificationController:AbortController|null=null
function cancelFailedVerification():void{failedVerificationGeneration++;failedVerificationController?.abort();failedVerificationController=null;failedVerification.value=null;reopenExplanation.value=null;failedVerificationLoading.value=false;failedVerificationError.value=false;ackAssignmentVersion.value=null}
onBeforeUnmount(cancelFailedVerification)
watch(()=>[ackTarget.value,props.accessToken,props.active] as const,cancelFailedVerification,{flush:'sync'})
async function loadFailedVerification(version:number|null):Promise<void>{
 const seq=++failedVerificationGeneration,target=ackTarget.value;failedVerificationController?.abort();failedVerificationController=null;failedVerification.value=null;reopenExplanation.value=null;failedVerificationError.value=false;failedVerificationLoading.value=false
 if(!target || !props.active || !props.defectVerificationEnabled || target.type!=='DEFECT' || target.status!=='IN_PROGRESS' || !version || target.handoffKind==='TRANSFER' || target.handoffKind==='RETURN')return
 const token=props.accessToken,controller=new AbortController();failedVerificationController=controller;failedVerificationLoading.value=true;const timer=window.setTimeout(()=>controller.abort(),8000)
 const path=`/api/v1/tenants/${encodeURIComponent(target.project.tenant)}/projects/${encodeURIComponent(target.project.project)}/work-items/${encodeURIComponent(target.id.value)}/verification`
 try{const rows=await workflowRequest<{version:number;result:string;notes:string}[]>(token,path,'GET',undefined,controller.signal);if(seq!==failedVerificationGeneration || !props.active || token!==props.accessToken || ackTarget.value!==target)return;if(!Array.isArray(rows) || rows.some(row=>!Number.isSafeInteger(row?.version)||typeof row.result!=='string'||typeof row.notes!=='string'))throw Error('invalid verification history');const matching=rows.find(row=>row.version===version && row.result==='FAIL');failedVerification.value=matching?.notes ?? null;if(!matching){const events=await workflowRequest<{version:number;from:string;to:string;reason:string|null}[]>(token,path.replace(/\/verification$/,'/history'),'GET',undefined,controller.signal);if(seq!==failedVerificationGeneration || !props.active || token!==props.accessToken || ackTarget.value!==target)return;if(!Array.isArray(events)||events.some(event=>!Number.isSafeInteger(event?.version)))throw Error('invalid status history');const reopen=events.find(event=>event.version===version && event.from==='DONE' && event.to==='IN_PROGRESS');reopenExplanation.value=typeof reopen?.reason==='string' && reopen.reason.trim()?reopen.reason:null}}
 catch(cause){if(seq!==failedVerificationGeneration || !props.active || token!==props.accessToken || ackTarget.value!==target)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status))ackDenied(cause.status);else failedVerificationError.value=true}
 finally{window.clearTimeout(timer);if(failedVerificationController===controller)failedVerificationController=null;if(seq===failedVerificationGeneration)failedVerificationLoading.value=false}
}
const ackActorName=ref('')
const localActorId=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
async function resolveHandoffActor(context:HandoffContext,target:PortfolioItem,seq:number,token:string):Promise<void>{
 if(context.actorIssuer!=='https://devflow.local.invalid'){ackActorName.value=!context.actorIssuer && localActorId.test(context.actorSubject)?'成员不可用':context.actorSubject;return}
 if(!localActorId.test(context.actorSubject)){ackActorName.value='成员不可用';return}
 ackActorName.value='成员名称加载中';const root=`/api/v1/tenants/${encodeURIComponent(target.project.tenant)}/projects/${encodeURIComponent(target.project.project)}`
 try{const names=await workflowRequest<Record<string,string>>(token,`${root}/members/local-names`,'POST',{ids:[context.actorSubject]});if(seq===ackContextGeneration && props.active && token===props.accessToken && ackTarget.value===target)ackActorName.value=names?.[context.actorSubject] || '成员不可用'}catch(cause){if(seq!==ackContextGeneration || !props.active || token!==props.accessToken || ackTarget.value!==target)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status))ackDenied(cause.status);else ackActorName.value='成员名称暂不可用'}
}
async function loadAckContext():Promise<void>{const target=ackTarget.value;if(!target)return;const seq=++ackContextGeneration,token=props.accessToken;ackContext.value=null;ackContextError.value='';if(target.handoffKind!=='TRANSFER' && target.handoffKind!=='RETURN'){ackContextLoading.value=false;return}ackContextLoading.value=true;const path=`/api/v1/tenants/${encodeURIComponent(target.project.tenant)}/projects/${encodeURIComponent(target.project.project)}/work-items/${encodeURIComponent(target.id.value)}/returns/availability`;try{const data=await workflowRequest<{currentReturn:HandoffContext|null}>(token,path);if(seq!==ackContextGeneration || token!==props.accessToken || ackTarget.value!==target)return;const context=data?.currentReturn;if(!context || !Number.isSafeInteger(context.version) || context.version<1 || context.kind!==target.handoffKind || typeof context.reason!=='string' || typeof context.actorSubject!=='string')throw new Error('changed handoff');ackContext.value=context;void resolveHandoffActor(context,target,seq,token)}catch(cause){if(seq!==ackContextGeneration || token!==props.accessToken || ackTarget.value!==target)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status))ackDenied(cause.status);else ackContextError.value='交接信息暂不可用或已变化，请核对后重试。'}finally{if(seq===ackContextGeneration)ackContextLoading.value=false}}
function ackValidated(version:number|null):void{if(!ackTarget.value)return;ackAssignmentVersion.value=version;if(ackRevalidating.value){ackRevalidating.value=false;void loadAckContext()}void loadFailedVerification(version)}
function handoffReady(item:PortfolioItem):boolean{return item.handoffAvailable!==false && (!handoffIncomplete.value || item.handoffAvailable===true)}
function beginAcknowledgement(item:PortfolioItem):void{ackRevalidating.value=false;if(ackPending.value || props.opening || !props.active || !handoffReady(item))return;ackPlanGeneration++;quickNotice.value='';ackTarget.value=item;void loadAckContext();void nextTick(()=>ackPanel.value?.focus())}
function closeAcknowledgement():void{if(!ackPending.value){ackContextGeneration++;ackTarget.value=null;ackContext.value=null;ackContextLoading.value=false;void load()}}
function ackConfirmed():void{const target=ackTarget.value;if(!target)return;if(focusOnly.value)recentAcknowledged.value=JSON.stringify([target.project.tenant,target.project.project,target.id.value]);ackContextGeneration++;ackContext.value=null;ackContextLoading.value=false;const refreshPlan=target.type==='TASK';items.value=items.value?.map(item=>item.id.value===target.id.value && item.project.tenant===target.project.tenant && item.project.project===target.project.project?{...item,acknowledged:true,...(refreshPlan?{dueDate:undefined}:{})}:item)??null;ackTarget.value=null;if(refreshPlan)void refreshAcknowledgedPlan(target)}
async function refreshAcknowledgedPlan(target: PortfolioItem): Promise<void> {
  const key = quickEditKey(target)
  if (ackPlanRequests.has(key) || !props.active) return
  const seq = generation, planSeq = ++ackPlanGeneration, token = props.accessToken
  ackPlanRequests.set(key, planSeq)
  failedPlanReads.delete(key)
  const current = () => seq === generation && ackPlanRequests.get(key) === planSeq && token === props.accessToken && props.active
  const base = `/api/v1/tenants/${encodeURIComponent(target.project.tenant)}/projects/${encodeURIComponent(target.project.project)}`
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), 8000)
  try {
    const result = await workflowRequest<{plan:{dueDate:string|null}}>(token, `${base}/work-items/${encodeURIComponent(target.id.value)}/plan`, 'GET', undefined, controller.signal)
    if (!current()) return
    const due = result?.plan?.dueDate
    if (due !== null && !validDueDate(due)) throw Error('invalid due date')
    items.value = items.value?.map(item => quickEditKey(item) === key ? {...item, dueDate:due} : item) ?? null
    if (planSeq === ackPlanGeneration) quickNotice.value = due ? `已接手，当前计划完成日期：${due}。` : '已接手，计划完成日期未设置。'
  } catch (cause) {
    if (!current()) return
    if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
    else if (cause instanceof WorkflowError && cause.status === 403) {
      invalidateProject(target.project.tenant, target.project.project)
      error.value = '项目权限已变化，请刷新工作台。'
    } else {
      failedPlanReads.add(key)
      if (planSeq === ackPlanGeneration) quickNotice.value = '已接手，计划完成日期暂无法读取。'
    }
  } finally {
    window.clearTimeout(timer)
    if (ackPlanRequests.get(key) === planSeq) ackPlanRequests.delete(key)
  }
}
function ackDenied(status:number):void{const target=ackTarget.value;ackContextGeneration++;ackTarget.value=null;ackContext.value=null;ackContextLoading.value=false;ackPending.value=false;if(status===401)emit('session-expired');else if(target){invalidateProject(target.project.tenant,target.project.project);error.value='项目权限已变化，请刷新工作台。'}}
const statusFilter = ref<'unfinished' | 'later' | 'all' | PortfolioItem['status']>('unfinished')
const focusOnly=ref(false)
const recentAcknowledged=ref<string|null>(null)
watch(focusOnly,active=>{if(!active)recentAcknowledged.value=null},{flush:'sync'})
type PendingMark={tenant:string;project:string;id:string;deferred:boolean;requestId:string;resumeOn?:string}
const deferredIncomplete=ref(false),markBusy=ref(false),markUncertain=ref(false),markPending=ref<PendingMark|null>(null),markStorageWarning=ref(false)
const deferTarget=ref<PortfolioItem|null>(null),deferMode=ref<'date'|'manual'>('date'),deferDate=ref('')
function beijingToday():string{return beijingDate(Date.now())}
function nextCalendarDay():string{return addCalendarDays(beijingToday(),1)}
type WorkKey={tenant:string;project:string;id:string}
type PendingOrder={expectedRevision:number;requestId:string;items:WorkKey[]}
const orderRevision=ref<number|null>(null),orderIncomplete=ref(false),orderBusy=ref(false),orderUncertain=ref(false),orderPending=ref<PendingOrder|null>(null),orderStorageWarning=ref(false),orderConflict=ref(false)
function orderStorageKey():string|null{const key=markStorageKey();return key?key.replace('pending-deferred:','pending-order:'):null}
function saveOrderPending(value:PendingOrder):void{try{const key=orderStorageKey();if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));orderStorageWarning.value=false}catch{orderStorageWarning.value=true}}
function clearOrderPending():void{try{const key=orderStorageKey();if(key)sessionStorage.removeItem(key)}catch{/* 无法访问会话存储 */}orderPending.value=null;orderUncertain.value=false;orderStorageWarning.value=false}
function restoreOrderPending():void{try{const key=orderStorageKey(),raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!Number.isSafeInteger(value.expectedRevision) || value.expectedRevision<0 || typeof value.requestId!=='string' || !value.requestId || !Array.isArray(value.items) || value.items.length>10000 || value.items.some((item:WorkKey)=>typeof item?.tenant!=='string' || !item.tenant || typeof item.project!=='string' || !item.project || typeof item.id!=='string' || !item.id))return;orderPending.value=value;orderUncertain.value=true}catch{orderStorageWarning.value=true}}
function markStorageKey():string|null{const id=recoveryIdentity(props.accessToken);return id ? `devflow:pending-deferred:${JSON.stringify([id.issuer,id.subject])}` : null}
function saveMark(value:PendingMark):void{try{const key=markStorageKey();if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));markStorageWarning.value=false}catch{markStorageWarning.value=true}}
function clearMark():void{try{const key=markStorageKey();if(key)sessionStorage.removeItem(key)}catch{/* 无法访问会话存储 */}markPending.value=null;markUncertain.value=false;markStorageWarning.value=false}
function restoreMark():void{try{const key=markStorageKey(),raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(typeof value.tenant!=='string' || !value.tenant || typeof value.project!=='string' || !value.project || typeof value.id!=='string' || !value.id || typeof value.requestId!=='string' || !value.requestId || typeof value.deferred!=='boolean' || (value.resumeOn!==undefined && (!value.deferred || typeof value.resumeOn!=='string' || !validDueDate(value.resumeOn))))return;markPending.value=value;markUncertain.value=true}catch{markStorageWarning.value=true}}
const acknowledgementFilter=ref<'all'|'pending'|'accepted'|'unknown'>('all');const acknowledgementIncomplete=ref(false);const handoffIncomplete=ref(false)
const projectFilter = ref(''); const includeDescendants=ref(true); const scopeProjects=ref<Set<string>|null>(null),scopeFor=ref(''),scopeBusy=ref(false),scopeIncomplete=ref(false),scopeError=ref(''),directory=ref<PortfolioItem['project'][]>([]),directoryIncomplete=ref(false);let scopeGeneration=0,directoryGeneration=0
const iterationFilter=ref(''); const typeFilter = ref<'ALL' | 'TASK' | 'DEFECT'>('ALL'); const keyword = ref('')
const clock=ref(Date.now());let clockTimer:ReturnType<typeof setInterval>|undefined
const deferredRefreshPending=ref(false)
const quickEditing=ref(new Set<string>())
function quickEditKey(item:PortfolioItem):string{return JSON.stringify([item.project.tenant,item.project.project,item.id.value])}
function planDateLabel(item: PortfolioItem, emptyLabel: string, description = false): string {
  if (ackPlanRequests.has(quickEditKey(item))) return '正在更新日期…'
  if (item.dueDate === undefined) return description ? '未知' : '日期未知'
  if (item.dueDate === null) return emptyLabel
  return validDueDate(item.dueDate) ? item.dueDate : (description ? '无效' : '日期无效')
}
function setQuickEditing(item:PortfolioItem,editing:boolean):void{const key=quickEditKey(item);if(quickEditing.value.has(key)===editing)return;const next=new Set(quickEditing.value);if(editing)next.add(key);else next.delete(key);quickEditing.value=next}
function updateClock():void{clock.value=Date.now()}
onMounted(()=>{clockTimer=setInterval(updateClock,60000);document.addEventListener('visibilitychange',updateClock);document.addEventListener('keydown',focusSearchShortcut)})
onBeforeUnmount(()=>{if(clockTimer)clearInterval(clockTimer);document.removeEventListener('visibilitychange',updateClock);document.removeEventListener('keydown',focusSearchShortcut)})
const today=computed(()=>beijingDate(clock.value))
const hasUnknownStatus=computed(()=>(items.value ?? []).some(item=>!knownStatus(item.status)))
const numberFilterIncomplete=computed(()=>/^(?:(?:TASK|BUG)-)?\d+$/i.test(keyword.value.trim()) && (items.value??[]).some(item=>!Number.isSafeInteger(item.publicNumber) || (item.publicNumber ?? 0)<1 || (item.type!=='TASK' && item.type!=='DEFECT')))
const statusDeadlineIncomplete=computed(()=>hasUnknownStatus.value && ['overdue','today','upcoming'].includes(deadlineFilter.value))
const deadlineFilter=ref<'all'|'overdue'|'today'|'upcoming'|'unscheduled'>('all')
function deadline(item:PortfolioItem):'overdue'|'today'|'upcoming'|'unscheduled'|'none'{const value=item.dueDate;if(value===null)return 'unscheduled';if(!validDueDate(value) || !knownStatus(item.status) || item.status==='DONE')return 'none';if(value<today.value)return 'overdue';if(value===today.value)return 'today';return value<=addCalendarDays(today.value,7)?'upcoming':'none'}
const deadlineIncomplete=computed(()=>deadlineFilter.value!=='all' && (items.value??[]).some(item=>item.dueDate!==null && !validDueDate(item.dueDate)))
function handoffDeadline(item:PortfolioItem):'overdue'|'today'|'none'{const value=item.handoffExpectedBy;if(!props.acknowledgementEnabled || item.acknowledged!==false || !handoffReady(item) || !knownStatus(item.status) || item.status==='DONE' || !value || !validDueDate(value))return 'none';return value<today.value?'overdue':value===today.value?'today':'none'}
const severityFilter=ref<'ALL'|'CRITICAL'|'MAJOR'|'NORMAL'|'MINOR'|'UNSET'|'UNKNOWN'>('ALL')
const priorityFilter = ref<'ALL' | 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT' | 'UNKNOWN'>('ALL')
const sortOrder = ref<'original' | 'due' | 'priority' | 'focus' | 'manual'>('original')
function dependencyValid(value:PortfolioItem['dependency']):boolean{return !!value && Number.isSafeInteger(value.total) && Number.isSafeInteger(value.unfinished) && Number.isSafeInteger(value.unknown) && value.total>=0 && value.unfinished>=0 && value.unknown>=0 && value.unfinished+value.unknown<=value.total}
const dependencyFilter=ref<'all'|'waiting'|'ready'|'none'|'unknown'>('all')
const advancedFiltersOpen=ref(false)
const advancedFilterCount=computed(()=>Number(!!props.severityEnabled && severityFilter.value!=='ALL')+Number(!!props.iterationEnabled && !!iterationFilter.value)+Number(!!props.acknowledgementEnabled && acknowledgementFilter.value!=='all')+Number(!!props.dependencyEnabled && dependencyFilter.value!=='all')+Number(priorityFilter.value!=='ALL')+Number(deadlineFilter.value!=='all'))
function severityState(item:PortfolioItem):string { if(item.severityAvailable!==true)return 'UNKNOWN';if(item.severity===null)return 'UNSET';return item.severity && ['CRITICAL','MAJOR','NORMAL','MINOR'].includes(item.severity)?item.severity:'UNKNOWN' }
function matchesSeverity(item:PortfolioItem):boolean { return severityFilter.value==='ALL' || item.type==='DEFECT' && severityState(item)===severityFilter.value }
const severityIncomplete=computed(()=>severityFilter.value!=='ALL' && (items.value??[]).some(item=>item.type!=='TASK' && (item.type!=='DEFECT' || severityFilter.value!=='UNKNOWN' && severityState(item)==='UNKNOWN')))
function matchesDependency(item:PortfolioItem):boolean {const d=item.dependency;if(dependencyFilter.value==='all')return true;if(dependencyFilter.value==='unknown')return !dependencyValid(d) || !!d && d.unknown>0;if(!dependencyValid(d) || !d)return false;if(dependencyFilter.value==='waiting')return d.unfinished>0;if(dependencyFilter.value==='ready')return d.total>0 && d.unfinished===0 && d.unknown===0;return d.total===0}
const dependencyIncomplete=computed(()=>dependencyFilter.value!=='all' && dependencyFilter.value!=='unknown' && (items.value??[]).some(item=>!dependencyValid(item.dependency) || !!item.dependency && item.dependency.unknown>0))
const priorityRank: Record<NonNullable<PortfolioItem['priority']>, number> = { URGENT: 0, HIGH: 1, NORMAL: 2, LOW: 3 }
function knownPriority(value:PortfolioItem['priority']):boolean{return !!value && Object.prototype.hasOwnProperty.call(priorityRank,value)}
const focusFactsIncomplete=computed(()=>focusOnly.value && (items.value??[]).some(item=>knownStatus(item.status) && item.status!=='DONE' && (!props.deferEnabled || item.deferred!==true) && (!knownPriority(item.priority) || item.dueDate!==null && !validDueDate(item.dueDate))))
function priorityValue(value:PortfolioItem['priority']):number{return knownPriority(value)?priorityRank[value!]:4}
function focusRank(item:PortfolioItem):number { if(item.status==='DONE')return 8;if(!knownStatus(item.status))return 7;const due=deadline(item),handoff=handoffDeadline(item);if(due==='overdue' || handoff==='overdue')return 0;if(due==='today' || handoff==='today')return 1;if(item.status==='BLOCKED')return 2;if(props.defectVerificationEnabled && item.type==='DEFECT' && item.status==='READY_FOR_TEST')return 2.5;if(props.acknowledgementEnabled && (item.acknowledged===false || focusOnly.value && recentAcknowledged.value===JSON.stringify([item.project.tenant,item.project.project,item.id.value])))return 2.75;if(props.dependencyEnabled && dependencyValid(item.dependency) && item.dependency!.unfinished>0)return 3;if(item.priority==='URGENT')return 4;if(item.priority==='HIGH')return 5;return 6 }
const focusDependencyIncomplete=computed(()=>focusOnly.value && !!props.dependencyEnabled && (items.value??[]).some(item=>knownStatus(item.status) && item.status!=='DONE' && (!dependencyValid(item.dependency) || !!item.dependency && item.dependency.unknown>0)))
function focusDate(item:PortfolioItem):string{const dates:string[]=[];if(['overdue','today'].includes(deadline(item)) && item.dueDate)dates.push(item.dueDate);if(['overdue','today'].includes(handoffDeadline(item)) && item.handoffExpectedBy)dates.push(item.handoffExpectedBy);return dates.sort()[0] ?? ''}
const projectKey = (item: PortfolioItem): string => JSON.stringify([item.project.tenant, item.project.project])
async function loadDirectory():Promise<void>{
 if(!props.active||!props.accessToken||!props.hierarchyFilterEnabled)return
 const seq=++directoryGeneration,token=props.accessToken;directory.value=[];directoryIncomplete.value=false
 try{const result=await workflowRequest<{items:{project:{tenantId:{value:string};localId:string};name:string}[];incomplete:boolean}>(token,'/api/v1/my/search/projects');if(seq!==directoryGeneration||!props.active||token!==props.accessToken)return;if(!Array.isArray(result.items)||typeof result.incomplete!=='boolean'||result.items.some(x=>typeof x?.project?.tenantId?.value!=='string'||typeof x.project.localId!=='string'||typeof x.name!=='string'))throw new Error('invalid directory');directory.value=result.items.map(x=>({tenant:x.project.tenantId.value,project:x.project.localId,name:x.name}));directoryIncomplete.value=result.incomplete}catch(e){if(seq!==directoryGeneration)return;directoryIncomplete.value=true;if(e instanceof WorkflowError&&e.status===401)emit('session-expired')}
}
async function loadScope():Promise<void>{
 const seq=++scopeGeneration,key=projectFilter.value,token=props.accessToken;scopeFor.value='';scopeProjects.value=null;scopeError.value='';scopeIncomplete.value=false;scopeBusy.value=false
 if(!props.active||!token||!props.hierarchyFilterEnabled||!includeDescendants.value||!key)return
 let tenant:string,project:string;try{[tenant,project]=JSON.parse(key);if(!tenant||!project)throw Error()}catch{scopeError.value='项目范围不可用，请刷新后重试。';return}
 scopeBusy.value=true;try{const query=new URLSearchParams({tenant,project});const result=await workflowRequest<{items:{project:{tenantId:{value:string};localId:string};name:string}[];incomplete:boolean}>(token,`/api/v1/my/search/projects/scope?${query}`);if(seq!==scopeGeneration||!props.active||token!==props.accessToken||key!==projectFilter.value)return;if(!Array.isArray(result.items)||typeof result.incomplete!=='boolean'||result.items.some(x=>x?.project?.tenantId?.value!==tenant||typeof x.project.localId!=='string'||typeof x.name!=='string'))throw Error('invalid scope');const allowed=new Set(result.items.map(x=>JSON.stringify([tenant,x.project.localId])));if(!allowed.has(key))throw Error('missing root');scopeFor.value=key;scopeProjects.value=allowed;scopeIncomplete.value=result.incomplete}catch(e){if(seq!==scopeGeneration)return;scopeError.value='项目范围不可用，请刷新后重试。';if(e instanceof WorkflowError&&e.status===401)emit('session-expired')}finally{if(seq===scopeGeneration)scopeBusy.value=false}
}
watch(()=>[props.active,props.accessToken,props.hierarchyFilterEnabled],()=>{directoryGeneration++;directory.value=[];directoryIncomplete.value=false;if(props.active)void loadDirectory()},{immediate:true})
watch(()=>[props.active,props.accessToken,props.hierarchyFilterEnabled,projectFilter.value,includeDescendants.value],()=>{void loadScope()},{immediate:true})
const projectOptions = computed(() => {
  const options = new Map<string, PortfolioItem['project']>()
  if(scopedProject.value)options.set(JSON.stringify([scopedProject.value.tenant,scopedProject.value.project]),scopedProject.value)
  for(const project of directory.value)options.set(JSON.stringify([project.tenant,project.project]),project)
  for (const item of items.value ?? []) options.set(projectKey(item), item.project)
  const counts = new Map<string, number>()
  for (const project of options.values()) counts.set(project.name, (counts.get(project.name) ?? 0) + 1)
  return [...options.entries()].map(([key, project]) => ({ key, label: (counts.get(project.name) ?? 0) > 1 ? `${project.name} · ${project.tenant}/${project.project}` : project.name }))
    .sort((a, b) => a.label.localeCompare(b.label, 'zh-CN'))
})
const projectLabels = computed(() => new Map(projectOptions.value.map(option => [option.key, option.label])))
function projectLabel(item: PortfolioItem): string { return projectLabels.value.get(projectKey(item)) ?? item.project.name }
const iterationOptions=computed(()=>{const values=new Map<string,string>();for(const item of items.value??[])if(projectFilter.value && projectKey(item)===projectFilter.value && item.iterationAvailable===true && item.iterationId && item.iterationName)values.set(item.iterationId,item.iterationName);return [...values].map(([id,name])=>({id,name})).sort((a,b)=>a.name.localeCompare(b.name,'zh-CN'))})
const iterationIncomplete=computed(()=>!!iterationFilter.value && (items.value??[]).some(item=>projectKey(item)===projectFilter.value && item.iterationAvailable!==true))
const visibleItems = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()
  const filtered = (items.value ?? []).filter(item => (statusFilter.value === 'all' || (statusFilter.value === 'unfinished' ? knownStatus(item.status) && (item.status !== 'DONE' && (!props.deferEnabled || item.deferred !== true) || !!props.quickStartEnabled && hasPendingQuickStart(item)) : statusFilter.value === 'later' ? knownStatus(item.status) && item.status !== 'DONE' && item.deferred === true : item.status === statusFilter.value))
    && (!focusOnly.value || focusRank(item)<=5)
    && (acknowledgementFilter.value === 'all' || (acknowledgementFilter.value === 'pending' ? item.acknowledged === false : acknowledgementFilter.value === 'accepted' ? item.acknowledged === true : item.acknowledged == null))
    && (!projectFilter.value || (props.hierarchyFilterEnabled && includeDescendants.value ? scopeFor.value===projectFilter.value && !!scopeProjects.value?.has(projectKey(item)) : projectKey(item)===projectFilter.value))
    && (!iterationFilter.value || projectKey(item)===projectFilter.value && item.iterationAvailable===true && item.iterationId===iterationFilter.value)
    && (typeFilter.value === 'ALL' || item.type === typeFilter.value)
    && (deadlineFilter.value === 'all' || deadline(item) === deadlineFilter.value)
    && matchesDependency(item)
    && matchesSeverity(item)
    && (priorityFilter.value === 'ALL' || (priorityFilter.value === 'UNKNOWN' ? !knownPriority(item.priority) : item.priority === priorityFilter.value))
    && (!query || item.title.toLocaleLowerCase().includes(query) || (item.publicNumber && (item.type==='TASK' || item.type==='DEFECT') && matchesPersonalKeyword('',query,`${item.type==='DEFECT'?'BUG':'TASK'}-${String(item.publicNumber).padStart(5,'0')}`))))
  if (sortOrder.value === 'priority') filtered.sort((a, b) => priorityValue(a.priority) - priorityValue(b.priority))
  if (sortOrder.value === 'due') filtered.sort((a, b) => !validDueDate(a.dueDate) ? (validDueDate(b.dueDate) ? 1 : 0) : !validDueDate(b.dueDate) ? -1 : a.dueDate.localeCompare(b.dueDate))
  if (sortOrder.value === 'focus') filtered.sort((a,b)=>{const rank=focusRank(a)-focusRank(b);if(rank)return rank;return focusRank(a)<=1 ? focusDate(a).localeCompare(focusDate(b)) || priorityValue(a.priority)-priorityValue(b.priority) : 0})
  if (sortOrder.value === 'manual') filtered.sort((a,b)=>(a.manualRank ?? Number.MAX_SAFE_INTEGER)-(b.manualRank ?? Number.MAX_SAFE_INTEGER))
  return filtered
})
const visibleLimit = ref(50)
const emptyPortfolio = computed(() => items.value?.length === 0 && !loading.value && !error.value && !incomplete.value
  && !scopedProject.value && !batchMode.value && !markPending.value && !orderPending.value)
// Shortcuts describe the full portfolio, never a partially loaded batch or a project search.
const overview = computed(() => {
  if (!items.value?.length || loading.value || error.value || incomplete.value || hasUnknownStatus.value ||
      scopedProject.value || batchMode.value || items.value.some(i => i.dueDate !== null && !validDueDate(i.dueDate))) return []
  const counts = { today: 0, upcoming: 0, overdue: 0, done: 0 }
  for (const item of items.value) {
    const bucket = deadline(item)
    if (item.status === 'DONE') counts.done++
    else if (bucket === 'today' || bucket === 'upcoming' || bucket === 'overdue') counts[bucket]++
  }
  return [
    { key: 'today', label: '今日到期', icon: CalendarClock, count: counts.today },
    { key: 'upcoming', label: '未来七天到期', icon: CalendarDays, count: counts.upcoming },
    { key: 'overdue', label: '已逾期', icon: AlarmClock, count: counts.overdue },
    { key: 'done', label: '已完成', icon: CircleCheck, count: counts.done }
  ] as const
})
function showOverview(key: 'today' | 'upcoming' | 'overdue' | 'done') {
  if (scopeChangeDisabled.value || !clearUserFilters()) return
  statusFilter.value = key === 'done' ? 'DONE' : 'all'
  if (key !== 'done') deadlineFilter.value = key
}
const shownItems = computed(() => visibleItems.value.slice(0, visibleLimit.value))
const hiddenPlanRetries = computed(() => {
  if (!failedPlanReads.size) return []
  const shown = new Set(shownItems.value.map(quickEditKey))
  return (items.value ?? []).filter(item => failedPlanReads.has(quickEditKey(item)) && !shown.has(quickEditKey(item)))
})
const timePermissions=ref<Record<string,boolean|'unavailable'>>({}),planPermissions=ref<Record<string,boolean|'unavailable'>>({});let timePermissionGeneration=0
const permissionNotice=computed(()=>{
 const time=!!props.timeEnabled && shownItems.value.some(item=>timePermissions.value[projectKey(item)]==='unavailable')
 const plan=!!props.planEditingEnabled && shownItems.value.some(item=>planPermissions.value[projectKey(item)]==='unavailable')
 return time&&plan?'工时和计划权限暂不可用，请刷新':plan?'计划权限暂不可用，请刷新':time?'工时权限暂不可用，请刷新':''
})
watch(()=>[props.active,props.accessToken,props.timeEnabled,props.planEditingEnabled,JSON.stringify(shownItems.value.map(projectKey))],async(_value,_old,onCleanup)=>{
 const seq=++timePermissionGeneration,token=props.accessToken;let cancelled=false;onCleanup(()=>{cancelled=true})
 if(!props.active||!token||(!props.timeEnabled&&!props.planEditingEnabled)){timePermissions.value={};planPermissions.value={};return}
 const projects=new Map(shownItems.value.map(item=>[projectKey(item),item.project]));const missing=[...projects].filter(([key])=>(props.timeEnabled&&!(key in timePermissions.value))||(props.planEditingEnabled&&!(key in planPermissions.value)));let index=0
 const current=()=>!cancelled&&seq===timePermissionGeneration&&props.active&&props.accessToken===token
 async function worker():Promise<void>{while(index<missing.length&&current()){const [key,project]=missing[index++]!;const root=`/api/v1/tenants/${encodeURIComponent(project.tenant)}/projects/${encodeURIComponent(project.project)}`;try{const permissions=await workflowRequest<string[]>(token,`${root}/my-permissions`);if(current()){timePermissions.value={...timePermissions.value,[key]:Array.isArray(permissions)?permissions.includes('VIEW')&&permissions.includes('LOG_TIME'):'unavailable'};planPermissions.value={...planPermissions.value,[key]:Array.isArray(permissions)?permissions.includes('VIEW')&&permissions.includes('UPDATE_WORK_ITEM'):'unavailable'}}}catch(e){if(!current())return;if(e instanceof WorkflowError&&e.status===401){timePermissionGeneration++;timePermissions.value={};planPermissions.value={};emit('session-expired');return}if(e instanceof WorkflowError&&e.status===403){invalidateProject(project.tenant,project.project);error.value='项目权限已变化，请刷新工作台。';return}timePermissions.value={...timePermissions.value,[key]:'unavailable'};planPermissions.value={...planPermissions.value,[key]:'unavailable'}}}}
 await Promise.all(Array.from({length:Math.min(5,missing.length)},()=>worker()))
},{immediate:true})
watch([focusOnly, statusFilter, acknowledgementFilter, projectFilter, iterationFilter, typeFilter, keyword, priorityFilter, deadlineFilter, dependencyFilter, severityFilter, sortOrder], () => { visibleLimit.value = 50 })
function clearFilters(): void { focusOnly.value=false; acknowledgementFilter.value='all'; statusFilter.value = 'unfinished'; projectFilter.value = scopedProject.value ? JSON.stringify([scopedProject.value.tenant,scopedProject.value.project]) : ''; iterationFilter.value=''; typeFilter.value = 'ALL'; keyword.value = ''; priorityFilter.value = 'ALL'; severityFilter.value='ALL'; deadlineFilter.value='all'; dependencyFilter.value='all'; sortOrder.value = 'original' }
function clearUserFilters():boolean {
  const reload=!!scopedProject.value && !!scopedSearch.value
  if(reload && scopeChangeDisabled.value)return false
  clearFilters()
  if(reload){scopedSearch.value='';scopedPageCount=1;void load()}
  return true
}
const savedFilters=computed<SavedFilters>(()=>{let project:string|null=null,tenant:string|null=null;if(projectFilter.value){try{[tenant,project]=JSON.parse(projectFilter.value)}catch{/* invalid selector */}}return {status:focusOnly.value?'focus':statusFilter.value,tenant,project,type:typeFilter.value,priority:priorityFilter.value,deadline:deadlineFilter.value,sort:sortOrder.value,keyword:keyword.value,...(props.savedHierarchyEnabled ? {descendants:project && props.hierarchyFilterEnabled && includeDescendants.value ? true : null} : {}),...(props.savedSeverityEnabled ? {severity:severityFilter.value==='ALL' ? null : severityFilter.value} : {}),...(props.savedDependencyEnabled ? {dependency:dependencyFilter.value==='all' ? null : dependencyFilter.value} : {}),...(props.savedAcknowledgementEnabled ? {acknowledgement:acknowledgementFilter.value === 'all' ? null : acknowledgementFilter.value} : {}),...(props.savedIterationEnabled || iterationFilter.value ? {iterationId:iterationFilter.value || null} : {})}})
function applySavedFilters(f:SavedFilters):void{severityFilter.value=(f.severity ?? 'ALL') as typeof severityFilter.value;focusOnly.value=f.status==='focus';dependencyFilter.value=(f.dependency ?? 'all') as typeof dependencyFilter.value;acknowledgementFilter.value=(f.acknowledgement ?? 'all') as typeof acknowledgementFilter.value;statusFilter.value=(f.status==='focus'?'unfinished':f.status) as typeof statusFilter.value;projectFilter.value=f.tenant && f.project?JSON.stringify([f.tenant,f.project]):'';includeDescendants.value=f.descendants===true;iterationFilter.value=f.iterationId ?? '';typeFilter.value=f.type as typeof typeFilter.value;priorityFilter.value=f.priority as typeof priorityFilter.value;deadlineFilter.value=f.deadline as typeof deadlineFilter.value;sortOrder.value=f.sort as typeof sortOrder.value;keyword.value=f.keyword;if(advancedFilterCount.value)advancedFiltersOpen.value=true}
let generation = 0
const labels: Record<PortfolioItem['status'], string> = { TODO: '待处理', IN_PROGRESS: '进行中', BLOCKED: '已阻塞', READY_FOR_TEST: '待复测', DONE: '已完成' }
const severityLabels: Record<NonNullable<PortfolioItem['severity']>, string> = { CRITICAL:'致命', MAJOR:'严重', NORMAL:'一般', MINOR:'轻微' }
function severityText(item:PortfolioItem):string { if(item.severityAvailable!==true)return '严重程度不可用'; if(item.severity===null)return '严重程度：未设置'; return item.severity && Object.prototype.hasOwnProperty.call(severityLabels,item.severity) ? `严重程度：${severityLabels[item.severity]}` : '严重程度不可用' }
const priorityLabels: Record<NonNullable<PortfolioItem['priority']>, string> = { LOW: '低', NORMAL: '普通', HIGH: '高', URGENT: '紧急' }
async function load(): Promise<'loaded' | 'failed' | 'cancelled'> {
  if (!props.active || !props.accessToken) return 'cancelled'
  deferredRefreshPending.value=false
  recentAcknowledged.value=null
  if(props.hierarchyFilterEnabled && includeDescendants.value && projectFilter.value)void loadScope()
  if (ackTarget.value && !ackPending.value) { ackContextGeneration++; ackTarget.value=null; ackContext.value=null; ackContextLoading.value=false; ackContextError.value='' }
  const selected=scopedProject.value ?? undefined, useBatch=!!props.batchEnabled && batchMode.value && !selected, pagesToRestore=selected?scopedPageCount:useBatch?batchPageCount:1, visibleToRestore=selected || useBatch?visibleLimit.value:50
  failedPlanReads.clear();ackPlanRequests.clear()
  const current = ++generation
  timePermissionGeneration++;timePermissions.value={};planPermissions.value={};items.value = null; visibleLimit.value = 50; loading.value = true; error.value = ''; quickNotice.value = ''; incomplete.value = false;batchCursor.value=null;batchBusy.value=false;batchError.value='';batchPageIncomplete.value=false;batchSeen=new Set();scopedCursor.value=null;scopedMoreBusy.value=false;scopedPageIncomplete.value=false;scopedMoreError.value='';scopedSeenCursors=new Set();deferredIncomplete.value=false;acknowledgementIncomplete.value=false;handoffIncomplete.value=false;orderIncomplete.value=false;orderConflict.value=false;orderRevision.value=null
  try {
    const result = useBatch ? await loadPersonalPortfolioBatch(props.accessToken,()=>generation===current) : await loadPersonalPortfolio(props.accessToken, () => generation === current, props.serverAggregation,selected,undefined,scopedSearch.value || undefined)
    if(useBatch){const keys=result.items.map(item=>JSON.stringify([item.project.tenant,item.project.project,item.id.value]));if(new Set(keys).size!==keys.length)throw Error('待办数据已变化，请刷新工作台。')}
    if(selected && result.items.some(item=>item.project.tenant!==selected.tenant || item.project.project!==selected.project))throw Error('项目结果不一致，请重试。')
    let restoredPages=1
    const itemIds=new Set(result.items.map(item=>item.id.value))
    if(selected && result.nextCursor)scopedSeenCursors.add(result.nextCursor)
    while(selected && result.nextCursor && restoredPages<pagesToRestore && !result.incomplete){
      const page=await loadPersonalPortfolio(props.accessToken,()=>generation===current,props.serverAggregation,selected,result.nextCursor,scopedSearch.value || undefined)
      if(page.items.some(item=>item.project.tenant!==selected.tenant || item.project.project!==selected.project || itemIds.has(item.id.value)))throw Error('项目结果已变化，请刷新。')
      if(page.nextCursor && scopedSeenCursors.has(page.nextCursor))throw Error('分页位置重复，请刷新。')
      for(const item of page.items)itemIds.add(item.id.value)
      result.items.push(...page.items);result.nextCursor=page.nextCursor;result.incomplete ||= page.incomplete
      result.deferredIncomplete ||= page.deferredIncomplete;result.acknowledgementIncomplete ||= page.acknowledgementIncomplete;result.handoffIncomplete ||= page.handoffIncomplete
      if(page.nextCursor)scopedSeenCursors.add(page.nextCursor)
      restoredPages++
    }
    if(useBatch && result.nextCursor)batchSeen.add(result.nextCursor)
    while(useBatch && result.nextCursor && restoredPages<pagesToRestore && !result.incomplete){
      const page=await loadPersonalPortfolioBatch(props.accessToken,()=>generation===current,result.nextCursor)
      if(page.nextCursor && batchSeen.has(page.nextCursor))throw Error('待办批次位置重复，请刷新。')
      const byKey=new Map(result.items.map(item=>[JSON.stringify([item.project.tenant,item.project.project,item.id.value]),item]));for(const item of page.items){const key=JSON.stringify([item.project.tenant,item.project.project,item.id.value]);if(byKey.has(key))throw Error('待办数据已变化，请刷新工作台。');byKey.set(key,item)}
      result.items=[...byKey.values()];result.nextCursor=page.nextCursor;result.incomplete ||= page.incomplete;result.deferredIncomplete ||= page.deferredIncomplete;result.acknowledgementIncomplete ||= page.acknowledgementIncomplete;result.handoffIncomplete ||= page.handoffIncomplete
      if(page.nextCursor)batchSeen.add(page.nextCursor);restoredPages++
    }
    if(useBatch && restoredPages>1){const denied=await validatePortfolioProjects(props.accessToken,()=>generation===current,result.items);if(denied.size){result.items=result.items.filter(item=>!denied.has(JSON.stringify([item.project.tenant,item.project.project])));result.incomplete=true;batchError.value='部分项目权限已变化，相关待办已移除。'}}
    if(props.quickStartEnabled){const recoveryIncomplete=await recoverMissingQuickStarts(props.accessToken,result.items,()=>generation===current,selected);result.incomplete ||= recoveryIncomplete}
    if (generation !== current) return 'cancelled'
    if(useBatch)batchPageCount=restoredPages;else scopedPageCount=restoredPages;visibleLimit.value=visibleToRestore
    batchCursor.value=useBatch?result.nextCursor ?? null:null;batchPageIncomplete.value=useBatch && result.incomplete
    scopedCursor.value=selected ? result.nextCursor ?? null : null;scopedPageIncomplete.value=result.incomplete
    items.value = result.items; incomplete.value = result.incomplete || !!scopedCursor.value || !!batchCursor.value;acknowledgementIncomplete.value=!!props.acknowledgementEnabled && result.acknowledgementIncomplete===true;handoffIncomplete.value=result.handoffIncomplete===true;deferredIncomplete.value=!!props.deferEnabled && (result.deferredIncomplete===true || result.items.some(item=>typeof item.deferred!=='boolean'));if(props.orderEnabled && !useBatch){const ranks=result.items.map(item=>item.manualRank).filter((rank):rank is number=>rank!==null && rank!==undefined);const keys=result.items.map(item=>JSON.stringify([item.project.tenant,item.project.project,item.id.value]));orderIncomplete.value=result.orderIncomplete===true || !Number.isSafeInteger(result.orderRevision) || (result.orderRevision ?? -1)<0 || ranks.some(rank=>!Number.isSafeInteger(rank) || rank<0) || new Set(ranks).size!==ranks.length || new Set(keys).size!==keys.length;orderRevision.value=orderIncomplete.value?null:result.orderRevision ?? null}
    return 'loaded'
  } catch (cause) {
    if (generation !== current) return 'cancelled'
    if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
    else error.value = cause instanceof Error ? cause.message : '加载失败，请重试。'
    return cause instanceof WorkflowError && cause.status === 401 ? 'cancelled' : 'failed'
  } finally { if (generation === current) loading.value = false }
}
const scopeChangeDisabled=computed(()=>quickEditing.value.size>0 || loading.value || batchBusy.value || scopedMoreBusy.value || !!ackTarget.value || ackPending.value || !!deferTarget.value || markBusy.value || !!markPending.value || orderBusy.value || !!orderPending.value || !!props.quickStartEnabled && shownItems.value.some(hasPendingQuickStart))
watch(()=>beijingDate(clock.value),(current,previous)=>{if(current!==previous && props.active && props.accessToken && props.deferScheduleEnabled)deferredRefreshPending.value=true})
watch([deferredRefreshPending,scopeChangeDisabled,()=>props.opening,()=>props.active,()=>quickEditing.value.size],([pending,blocked,opening,active,editing])=>{if(pending && active && !blocked && !opening && !editing){deferredRefreshPending.value=false;void load()}})
async function loadNextBatch():Promise<void>{
 const before=batchCursor.value,seq=generation,token=props.accessToken;if(!batchMode.value || !before || scopeChangeDisabled.value || !props.active)return
 batchBusy.value=true;batchError.value='';let verifying=false
 try{
  const result=await loadPersonalPortfolioBatch(token,()=>seq===generation && token===props.accessToken && props.active,before)
  if(seq!==generation || token!==props.accessToken || !batchMode.value)return
  if(result.nextCursor && batchSeen.has(result.nextCursor))throw Error('待办批次位置重复，请刷新。')
  const rows=new Map((items.value ?? []).map(item=>[JSON.stringify([item.project.tenant,item.project.project,item.id.value]),item]));let repeated=false;for(const item of result.items){const key=JSON.stringify([item.project.tenant,item.project.project,item.id.value]);if(rows.has(key))repeated=true;else rows.set(key,item)}
  verifying=true;const denied=await validatePortfolioProjects(token,()=>seq===generation && token===props.accessToken && props.active,[...rows.values()]);verifying=false
  if(seq!==generation || token!==props.accessToken || !batchMode.value)return
  if(repeated){items.value=(items.value ?? []).filter(item=>!denied.has(JSON.stringify([item.project.tenant,item.project.project])));batchCursor.value=null;incomplete.value=true;batchPageIncomplete.value=true;batchError.value=denied.size?'部分项目权限已变化，相关待办已移除；请刷新工作台。':'待办数据已变化，请刷新工作台。';return}
  items.value=[...rows.values()].filter(item=>!denied.has(JSON.stringify([item.project.tenant,item.project.project])));batchCursor.value=result.nextCursor ?? null;if(batchCursor.value)batchSeen.add(batchCursor.value);batchPageCount++
  if(denied.size)batchError.value='部分项目权限已变化，相关待办已移除。'
  batchPageIncomplete.value ||= result.incomplete || denied.size>0;incomplete.value=batchPageIncomplete.value || !!batchCursor.value
  acknowledgementIncomplete.value ||= !!props.acknowledgementEnabled && result.acknowledgementIncomplete===true;handoffIncomplete.value ||= result.handoffIncomplete===true;deferredIncomplete.value ||= !!props.deferEnabled && (result.deferredIncomplete===true || result.items.some(item=>typeof item.deferred!=='boolean'))
  visibleLimit.value+=50
 }catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && cause.status===401){items.value=null;batchCursor.value=null;emit('session-expired')}else if(verifying || cause instanceof WorkflowError && cause.status===403){items.value=null;batchCursor.value=null;incomplete.value=true;batchPageIncomplete.value=true;batchError.value=verifying?'项目权限核验失败，请刷新工作台。':'访问权限已变化，请刷新工作台。'}else if(cause instanceof WorkflowError && cause.status===400){batchCursor.value=null;incomplete.value=true;batchPageIncomplete.value=true;batchError.value='项目范围已变化，请刷新后继续。'}else batchError.value=cause instanceof Error?cause.message:'加载失败，请重试。'}finally{if(seq===generation)batchBusy.value=false}
}
function startBatchMode():void{if(scopeChangeDisabled.value)return;batchMode.value=true;batchPageCount=1;visibleLimit.value=50;sortOrder.value='original';void load()}
function stopBatchMode():void{if(scopeChangeDisabled.value)return;batchMode.value=false;batchPageCount=1;void load()}
async function loadMoreScoped():Promise<void>{
 const selected=scopedProject.value,before=scopedCursor.value,seq=generation,token=props.accessToken
 if(!selected || !before || scopeChangeDisabled.value || !props.active)return
 scopedMoreBusy.value=true;scopedMoreError.value=''
 try{
  const result=await loadPersonalPortfolio(token,()=>seq===generation && token===props.accessToken && props.active,true,selected,before,scopedSearch.value || undefined)
  if(seq!==generation || token!==props.accessToken || scopedProject.value!==selected)return
  if(result.items.some(item=>item.project.tenant!==selected.tenant || item.project.project!==selected.project))throw new Error('项目结果不一致，请刷新。')
  if(result.nextCursor && scopedSeenCursors.has(result.nextCursor))throw new Error('分页位置重复，请刷新。')
  if(result.incomplete && !result.nextCursor)throw new Error('部分工作项未能读取，请重试。')
  const rows=new Map((items.value ?? []).map(item=>[item.id.value,item]));for(const item of result.items)rows.set(item.id.value,item)
  items.value=[...rows.values()];scopedCursor.value=result.nextCursor ?? null;if(scopedCursor.value)scopedSeenCursors.add(scopedCursor.value)
  scopedPageCount++
  scopedPageIncomplete.value ||= result.incomplete;incomplete.value=scopedPageIncomplete.value || !!scopedCursor.value
  acknowledgementIncomplete.value ||= !!props.acknowledgementEnabled && result.acknowledgementIncomplete===true;handoffIncomplete.value ||= result.handoffIncomplete===true;deferredIncomplete.value ||= !!props.deferEnabled && (result.deferredIncomplete===true || result.items.some(item=>typeof item.deferred!=='boolean'))
  visibleLimit.value+=50
 }catch(cause){
  if(seq!==generation || token!==props.accessToken)return
  if(cause instanceof WorkflowError && cause.status===401){items.value=null;scopedCursor.value=null;emit('session-expired')}
  else if(cause instanceof WorkflowError && cause.status===403){items.value=null;scopedCursor.value=null;incomplete.value=true;scopedMoreError.value='项目权限已变化，请返回全部项目。'}
  else if(cause instanceof WorkflowError && cause.status===400){scopedCursor.value=null;incomplete.value=true;scopedMoreError.value='工作项已变化，请刷新列表后继续。'}
  else scopedMoreError.value=cause instanceof Error ? cause.message : '加载失败，请重试。'
 }finally{if(seq===generation)scopedMoreBusy.value=false}
}
function chooseProjectScope(project:ProjectSelection):void {
 if(scopeChangeDisabled.value)return
 batchMode.value=false;batchPageCount=1;scopedProject.value=project;scopedSearch.value='';scopedPageCount=1;visibleLimit.value=50;includeDescendants.value=false;clearFilters();void load()
}
function clearProjectScope():void {
 if(scopeChangeDisabled.value)return
 scopedProject.value=null;scopedSearch.value='';scopedPageCount=1;clearFilters();void load()
}
function searchScoped():void{if(scopeChangeDisabled.value || !scopedProject.value || !keyword.value.trim())return;scopedSearch.value=keyword.value.trim();scopedPageCount=1;visibleLimit.value=50;void load()}
function cancelScopedSearch():void{if(scopeChangeDisabled.value)return;scopedSearch.value='';scopedPageCount=1;visibleLimit.value=50;keyword.value='';void load()}
function submitScopedSearch(event:KeyboardEvent):void {
 if(!scopedProject.value || event.isComposing || event.keyCode===229 || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey)return
 event.preventDefault()
 if(scopeChangeDisabled.value)return
 if(keyword.value.trim()) { if(keyword.value.trim()!==scopedSearch.value)searchScoped() }
 else if(scopedSearch.value)cancelScopedSearch()
}
async function quickChanged(retried:boolean,defectUnassigned?:boolean):Promise<void>{const result=await load();if(result==='loaded')quickNotice.value=defectUnassigned?'缺陷已重新打开，未找到可用的负责人，请在项目工作项中重新分派。':retried?'上次操作已确认，当前状态请以列表为准。':'操作已确认，工作列表已刷新。';else if(result==='failed')quickNotice.value=defectUnassigned?'缺陷已重新打开，未找到可用的负责人，请在项目工作项中重新分派；工作列表刷新失败。':'操作已确认，但工作列表刷新失败，请重试刷新。'}
async function sendMark():Promise<void>{
 if(!props.deferEnabled || markBusy.value || orderBusy.value || !!orderPending.value || !markPending.value)return
 const token=props.accessToken,seq=generation,pending={...markPending.value};markBusy.value=true;error.value=''
 try{const result=await workflowRequest<boolean>(token,`/api/v1/my/deferred-work-items/${encodeURIComponent(pending.tenant)}/${encodeURIComponent(pending.project)}/${encodeURIComponent(pending.id)}`,'PUT',{deferred:pending.deferred,requestId:pending.requestId,...(pending.resumeOn?{resumeOn:pending.resumeOn}:{})});if(seq!==generation || token!==props.accessToken)return;if(result!==pending.deferred)throw new WorkflowError(0);clearMark();markBusy.value=false;await load()}
 catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && cause.status===401){markUncertain.value=true;emit('session-expired')}else if(cause instanceof WorkflowError && cause.status===403){clearMark();invalidateProject(pending.tenant,pending.project);error.value='任务或项目权限已变化，请刷新工作台。'}else if(cause instanceof WorkflowError && [400,409].includes(cause.status)){clearMark();error.value='请求已失效，请刷新后重新操作。'}else{markUncertain.value=true;error.value=''}}finally{if(seq===generation)markBusy.value=false}
}
async function setDeferred(item:PortfolioItem):Promise<void>{if(!props.deferEnabled || quickEditing.value.size>0 || !!deferTarget.value || ackPending.value || markBusy.value || markUncertain.value || orderBusy.value || !!orderPending.value || typeof item.deferred!=='boolean')return;if(props.deferScheduleEnabled && !item.deferred){deferTarget.value=item;deferMode.value='date';deferDate.value=nextCalendarDay();return}markPending.value={tenant:item.project.tenant,project:item.project.project,id:item.id.value,deferred:!item.deferred,requestId:crypto.randomUUID()};saveMark(markPending.value);await sendMark()}
async function confirmDeferred():Promise<void>{const item=deferTarget.value;if(!item || markBusy.value || markPending.value)return;if(deferMode.value==='date' && (!validDueDate(deferDate.value) || deferDate.value<=beijingToday())){error.value='恢复日期须晚于北京时间今天。';return}markPending.value={tenant:item.project.tenant,project:item.project.project,id:item.id.value,deferred:true,requestId:crypto.randomUUID(),...(deferMode.value==='date'?{resumeOn:deferDate.value}:{})};deferTarget.value=null;saveMark(markPending.value);await sendMark()}
const canOrder=computed(()=>!!props.orderEnabled && quickEditing.value.size===0 && !batchMode.value && !scopedProject.value && !ackPending.value && !incomplete.value && !orderIncomplete.value && orderRevision.value!==null && !orderConflict.value && !orderBusy.value && !orderPending.value && !markBusy.value && !markPending.value && !loading.value)
async function sendOrder(focus?:{key:string;direction:number;wasFocused:boolean}):Promise<void>{if(!props.orderEnabled || orderBusy.value || markBusy.value || !!markPending.value || !orderPending.value)return;const token=props.accessToken,seq=generation,pending=orderPending.value;orderBusy.value=true;error.value='';try{const result=await workflowRequest<number>(token,'/api/v1/my/work-item-order','PUT',pending);if(seq!==generation || token!==props.accessToken)return;if(!Number.isSafeInteger(result) || result!==pending.expectedRevision+1)throw new WorkflowError(0);clearOrderPending();orderBusy.value=false;const previousLimit=visibleLimit.value;await load();if(seq+1===generation && token===props.accessToken){visibleLimit.value=previousLimit;await nextTick();if(focus?.wasFocused && props.active && document.activeElement===document.body){const buttons=Array.from(portfolioRoot.value?.querySelectorAll<HTMLButtonElement>('button[data-order-key]') ?? []).filter(button=>button.dataset.orderKey===focus.key && !button.disabled);(buttons.find(button=>Number(button.dataset.orderDirection)===focus.direction) ?? buttons[0])?.focus()}}}catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && cause.status===401){orderUncertain.value=true;emit('session-expired')}else if(cause instanceof WorkflowError && cause.status===403){clearOrderPending();items.value=null;error.value='访问权限已变化，请刷新工作台。'}else if(cause instanceof WorkflowError && [400,409].includes(cause.status)){clearOrderPending();orderConflict.value=true;error.value='排序或工作项已变化，请刷新后重试。'}else{orderUncertain.value=true;error.value=''}}finally{if(seq===generation)orderBusy.value=false}}
async function moveItem(item:PortfolioItem,direction:number):Promise<void>{if(!canOrder.value || !items.value || orderRevision.value===null)return;const visible=shownItems.value,index=visible.indexOf(item),other=visible[index+direction];if(index<0 || !other)return;const full=[...items.value].sort((a,b)=>(a.manualRank ?? Number.MAX_SAFE_INTEGER)-(b.manualRank ?? Number.MAX_SAFE_INTEGER));const a=full.indexOf(item),b=full.indexOf(other);if(a<0 || b<0)return;[full[a],full[b]]=[full[b]!,full[a]!];orderPending.value={expectedRevision:orderRevision.value,requestId:crypto.randomUUID(),items:full.map(row=>({tenant:row.project.tenant,project:row.project.project,id:row.id.value}))};saveOrderPending(orderPending.value);const key=JSON.stringify([item.project.tenant,item.project.project,item.id.value]);const active=document.activeElement as HTMLElement | null;await sendOrder({key,direction,wasFocused:active?.dataset.orderKey===key && Number(active.dataset.orderDirection)===direction})}
function invalidateProject(tenant: string, project: string): void {
  if(deferTarget.value?.project.tenant===tenant && deferTarget.value.project.project===project)deferTarget.value=null
  const key=JSON.stringify([tenant,project]);directoryGeneration++;directory.value=directory.value.filter(item=>item.tenant!==tenant||item.project!==project);directoryIncomplete.value=!!props.hierarchyFilterEnabled
  if(projectFilter.value===key){scopeGeneration++;scopeFor.value='';scopeProjects.value=null;scopeBusy.value=false;scopeIncomplete.value=true;scopeError.value='项目范围不可用，请刷新后重试。'}else if(scopeProjects.value?.has(key)){const remaining=new Set(scopeProjects.value);remaining.delete(key);scopeProjects.value=remaining;scopeIncomplete.value=true}
  if(ackTarget.value?.project.tenant===tenant && ackTarget.value.project.project===project){ackContextGeneration++;ackTarget.value=null;ackContext.value=null;ackContextLoading.value=false;ackPending.value=false}
  failedPlanReads.clear();ackPlanRequests.clear();generation++; loading.value = false; batchBusy.value=false; scopedMoreBusy.value=false; if(scopedProject.value?.tenant===tenant && scopedProject.value.project===project)scopedCursor.value=null; markBusy.value=false; orderBusy.value=false
  if(markPending.value)markUncertain.value=true
  if(orderPending.value)orderUncertain.value=true
  items.value = items.value?.filter(item => item.project.tenant !== tenant || item.project.project !== project) ?? null
  incomplete.value = true
}
function prepareMetricsScope(pages?:number):boolean {
 const requestedBatch=!!props.batchEnabled && Number.isSafeInteger(pages) && (pages ?? 0)>0 && (pages ?? 0)<=20
 if(quickEditing.value.size){error.value='请先完成或取消正在编辑的说明。';return false}
 if(!scopedProject.value && !requestedBatch)return true
 if(ackTarget.value || ackPending.value || markBusy.value || markPending.value || orderBusy.value || orderPending.value || (props.quickStartEnabled && shownItems.value.some(hasPendingQuickStart))){error.value='请先处理未完成的待办操作，再查看全部项目。';return false}
 scopedProject.value=null;scopedSearch.value='';scopedPageCount=1;batchMode.value=requestedBatch;batchPageCount=requestedBatch?pages!:1;visibleLimit.value=50;clearFilters()
 if(props.active)void load()
 return true
}
async function showStatus(status: 'all' | PortfolioItem['status'],pages?:number): Promise<void> { if(!prepareMetricsScope(pages))return;clearFilters(); statusFilter.value = status; await nextTick(); if(props.active) portfolioRoot.value?.querySelector<HTMLButtonElement>('.portfolio-filters button[aria-pressed="true"]')?.focus() }
async function showType(type:'TASK'|'DEFECT',pages?:number):Promise<void>{if(!prepareMetricsScope(pages))return;clearFilters();statusFilter.value='all';typeFilter.value=type;await nextTick();if(props.active)portfolioRoot.value?.querySelector<HTMLSelectElement>('[aria-label="工作项类型筛选"]')?.focus()}
function canSwitchProject():boolean{return !deferTarget.value && quickEditing.value.size===0}
defineExpose({ invalidateProject, showStatus, showType, canSwitchProject })
watch(() => [props.accessToken,props.deferEnabled,props.orderEnabled,props.acknowledgementEnabled], () => {deferTarget.value=null;failedPlanReads.clear();ackPlanRequests.clear();generation++;items.value=null;error.value='';loading.value=false;batchBusy.value=false;batchCursor.value=null;scopedMoreBusy.value=false;scopedCursor.value=null;markBusy.value=false;markUncertain.value=false;markPending.value=null;markStorageWarning.value=false;deferredIncomplete.value=false;orderBusy.value=false;orderUncertain.value=false;orderPending.value=null;orderStorageWarning.value=false;orderIncomplete.value=false;orderRevision.value=null;orderConflict.value=false;if(props.deferEnabled)restoreMark();else if(statusFilter.value==='later')statusFilter.value='unfinished';if(props.orderEnabled)restoreOrderPending();else if(sortOrder.value==='manual')sortOrder.value='original';if(!props.acknowledgementEnabled)acknowledgementFilter.value='all';if(!props.dependencyEnabled)dependencyFilter.value='all';if(props.active && props.accessToken)void load()},{immediate:true})
watch(()=>props.active,()=>{if(!props.active)deferTarget.value=null;failedPlanReads.clear();ackPlanRequests.clear();generation++;items.value=null;error.value='';loading.value=false;batchBusy.value=false;batchCursor.value=null;scopedMoreBusy.value=false;scopedCursor.value=null;markBusy.value=false;orderBusy.value=false;if(markPending.value)markUncertain.value=true;if(orderPending.value)orderUncertain.value=true;if(ackPending.value && ackTarget.value){ackContextGeneration++;ackContext.value=null;ackContextLoading.value=false;ackContextError.value='';ackRevalidating.value=true;if(props.active)ackRefreshKey.value++}if(props.active && props.accessToken)void load()})
watch(() => props.accessToken, () => { generation++;batchMode.value=false;batchPageCount=1;scopedProject.value=null;scopedSearch.value='';scopedPageCount=1;ackContextGeneration++;ackTarget.value=null;ackContext.value=null;ackContextLoading.value=false;ackPending.value=false;clearFilters() },{flush:'sync'})
watch(()=>props.severityEnabled,enabled=>{if(!enabled)severityFilter.value='ALL'})
watch(() => props.dependencyEnabled, enabled => { if (!enabled) dependencyFilter.value='all' })
</script>
<template>
  <section ref="portfolioRoot" class="personal-work" :aria-labelledby="hideHeading ? undefined : 'portfolio-heading'" :aria-label="hideHeading ? '我的工作' : undefined">
    <div v-if="!hideHeading" class="personal-heading"><h1 id="portfolio-heading">工作台</h1></div>
    <div v-if="overview.length" class="agenda" role="group" aria-label="全部项目工作项概览">
      <button v-for="metric in overview" :key="metric.key" :data-period="metric.key" type="button"
        :disabled="scopeChangeDisabled" @click="showOverview(metric.key)"
        :aria-label="'查看' + metric.label + '的工作项，共' + metric.count + '项'">
        <span class="agenda-icon"><component :is="metric.icon" :size="21" aria-hidden="true" /></span>
        <span>{{metric.label}}</span>
        <strong>{{metric.count}}</strong>
      </button>
    </div>
    <section class="content-panel personal-list" aria-label="分配给我的工作项">
      <div class="section-heading"><h2><ListTodo :size="18" aria-hidden="true" />分配给我的工作项</h2><button class="button button-secondary" type="button" :disabled="!!deferTarget || loading || batchBusy || markBusy || orderBusy || ackPending || quickEditing.size>0" @click="load" aria-label="刷新" title="刷新" data-refresh><RefreshCw :size="15" aria-hidden="true" /></button></div>
      <p v-if="permissionNotice" class="workspace-alert" role="status">{{permissionNotice}}</p>
      <p v-if="quickEditing.size>0" class="workspace-meta" role="status">请先完成或取消当前说明，再操作其他工作项、筛选或刷新。</p>
      <div v-if="!emptyPortfolio" :inert="quickEditing.size>0 || undefined">
      <div class="portfolio-filters" aria-label="工作项状态筛选"><button type="button" :class="{active:focusOnly}" :aria-pressed="focusOnly" :disabled="!!scopedSearch && scopeChangeDisabled" @click="if(clearUserFilters()){focusOnly=true;sortOrder='focus'}">今日重点</button><button v-for="filter in [{ id: 'unfinished', label: '未完成' }, ...(deferEnabled ? [{ id: 'later' as const, label: '稍后处理' }] : []), { id: 'TODO', label: '待处理' }, { id: 'IN_PROGRESS', label: '进行中' }, { id: 'BLOCKED', label: '已阻塞' }, { id: 'READY_FOR_TEST', label: '待复测' }, { id: 'DONE', label: '已完成' }, { id: 'all', label: '全部' }] as const" :key="filter.id" type="button" :class="{ active: !focusOnly && statusFilter === filter.id }" :aria-pressed="!focusOnly && statusFilter === filter.id" @click="focusOnly=false;statusFilter = filter.id">{{ filter.label }}</button></div>
      <details class="personal-view-disclosure" v-if="savedViewsEnabled && !scopedProject"><summary><Bookmark :size="15" aria-hidden="true" />保存的视图</summary>
      <PersonalSavedViews v-if="savedViewsEnabled && !scopedProject" :access-token="accessToken" :active="active" :filters="savedFilters" :defer-enabled="deferEnabled" :order-enabled="orderEnabled && !batchMode" :iteration-enabled="savedIterationEnabled && iterationEnabled" :acknowledgement-enabled="savedAcknowledgementEnabled && acknowledgementEnabled" :upcoming-enabled="savedUpcomingEnabled" :dependency-enabled="savedDependencyEnabled && dependencyEnabled" :hierarchy-enabled="savedHierarchyEnabled && hierarchyFilterEnabled" :focus-enabled="savedFocusEnabled" :severity-enabled="savedSeverityEnabled && severityEnabled" :save-blocked-reason="severityFilter !== 'ALL' && !savedSeverityEnabled ? '严重程度筛选暂不支持保存为视图' : focusOnly && !savedFocusEnabled ? '今日重点暂不支持保存为视图' : !savedAcknowledgementEnabled && acknowledgementFilter !== 'all' ? '接手状态筛选暂不支持保存为视图' : !savedDependencyEnabled && dependencyFilter !== 'all' ? '前置工作筛选暂不支持保存为视图' : undefined" :save-blocked="(severityFilter !== 'ALL' && !savedSeverityEnabled) || (focusOnly && !savedFocusEnabled) || (!!projectFilter && !!hierarchyFilterEnabled && includeDescendants && !savedHierarchyEnabled) || (!savedAcknowledgementEnabled && acknowledgementFilter !== 'all') || (!savedDependencyEnabled && dependencyFilter !== 'all')" @apply="applySavedFilters" @session-expired="emit('session-expired')" />
      </details>
      <div class="portfolio-criteria"><label><span class="sr-only">项目</span><select v-model="projectFilter" aria-label="项目筛选" :disabled="!!scopedProject" :title="scopedProject?.name" @change="iterationFilter='';includeDescendants=true"><option value="">全部项目</option><option v-if="projectFilter && !projectOptions.some(project=>project.key===projectFilter)" :value="projectFilter">该项目当前没有工作项</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{ project.label }}</option></select></label><label v-if="hierarchyFilterEnabled && projectFilter && !scopedProject" class="portfolio-descendants"><input v-model="includeDescendants" aria-label="待办包含子项目" type="checkbox">包含子项目</label><label><span class="sr-only">类型</span><select v-model="typeFilter" aria-label="工作项类型筛选"><option value="ALL">全部类型</option><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label><label><span class="sr-only">排序</span><select v-model="sortOrder" aria-label="工作项排序"><option value="original">默认顺序</option><option value="focus">建议优先处理</option><option v-if="orderEnabled && !scopedProject && !batchMode" value="manual">手动排序</option><option value="due">计划完成日期</option><option value="priority">优先级</option></select></label><label><span class="sr-only">标题或编号</span><Search :size="15" aria-hidden="true" /><input v-model="keyword" aria-label="搜索工作项标题或编号" title="按 / 聚焦搜索，按 Esc 清除" @keydown.esc="clearSearchShortcut" @keydown.enter="submitScopedSearch" maxlength="120" placeholder="搜索标题或编号" /></label><button v-if="scopedProject && keyword.trim() && keyword.trim()!==scopedSearch" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="searchScoped">搜索项目内我的工作</button><button class="button button-secondary" type="button" :aria-expanded="advancedFiltersOpen" aria-controls="portfolio-advanced-filters" @click="advancedFiltersOpen=!advancedFiltersOpen"><ListFilter :size="15" aria-hidden="true" />更多筛选{{advancedFilterCount ? `（${advancedFilterCount}）` : ''}}</button><button v-if="acknowledgementFilter !== 'all' || (projectFilter && !scopedProject) || iterationFilter || typeFilter !== 'ALL' || priorityFilter !== 'ALL' || severityFilter !== 'ALL' || deadlineFilter !== 'all' || dependencyFilter !== 'all' || sortOrder !== 'original' || keyword || scopedSearch || focusOnly || statusFilter !== 'unfinished'" class="button button-secondary" type="button" :disabled="!!scopedSearch && scopeChangeDisabled" @click="clearUserFilters">清除筛选</button></div>
      <button v-if="batchEnabled && incomplete && !batchMode && !scopedProject" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="startBatchMode">按批次查看全部待办</button>
      <button v-if="batchMode && !scopedProject" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="stopBatchMode">返回待办汇总</button>
      <PortfolioProjectLookup v-if="serverAggregation && incomplete && !scopedProject" :access-token="accessToken" :active="active" :disabled="scopeChangeDisabled" @choose="chooseProjectScope" @session-expired="emit('session-expired')" />
      <button v-if="scopedProject" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="clearProjectScope">返回全部项目</button>
      <span v-if="scopedProject && scopedSearch" class="workspace-meta">项目搜索：{{scopedSearch}} <button class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="cancelScopedSearch">取消项目搜索</button></span>
      <div v-show="advancedFiltersOpen" id="portfolio-advanced-filters" class="portfolio-criteria portfolio-advanced"><label v-if="iterationEnabled">迭代<select v-model="iterationFilter" aria-label="个人迭代筛选" title="迭代仅筛选当前项目" :disabled="!projectFilter"><option value="">{{projectFilter?'全部迭代':'先选择项目'}}</option><option v-if="iterationFilter && !iterationOptions.some(option=>option.id===iterationFilter)" :value="iterationFilter">该迭代当前没有可用工作项</option><option v-for="option in iterationOptions" :key="option.id" :value="option.id">{{option.name}}</option></select></label><label v-if="acknowledgementEnabled">接手<select v-model="acknowledgementFilter" aria-label="接手状态筛选"><option value="all">全部接手状态</option><option value="pending">待接手</option><option value="accepted">已接手</option><option value="unknown">未知</option></select></label><label v-if="dependencyEnabled">前置工作<select v-model="dependencyFilter" aria-label="前置工作筛选"><option value="all">全部前置状态</option><option value="waiting">存在未完成</option><option value="ready">全部已完成</option><option value="none">无前置工作</option><option value="unknown">状态未知</option></select></label><label v-if="severityEnabled">严重程度<select v-model="severityFilter" aria-label="个人缺陷严重程度筛选"><option value="ALL">全部严重程度</option><option value="CRITICAL">致命</option><option value="MAJOR">严重</option><option value="NORMAL">一般</option><option value="MINOR">轻微</option><option value="UNSET">未设置</option><option value="UNKNOWN">不可用</option></select></label><label>优先级<select v-model="priorityFilter" aria-label="优先级筛选"><option value="ALL">全部优先级</option><option value="URGENT">紧急</option><option value="HIGH">高</option><option value="NORMAL">普通</option><option value="LOW">低</option><option value="UNKNOWN">未知</option></select></label><label>完成日期<select v-model="deadlineFilter" aria-label="完成日期筛选"><option value="all">全部日期</option><option value="overdue">已逾期</option><option value="today">今天到期</option><option value="upcoming">未来七天（不含今天）</option><option value="unscheduled">未设置日期</option></select></label></div>
      </div>
      <div v-if="orderUncertain && orderPending" class="workspace-alert" role="status">排序结果尚未确认，请重试核对。 <button class="button button-secondary" type="button" :disabled="orderBusy || !accessToken" @click="sendOrder()">重试排序</button></div>
      <p v-if="orderStorageWarning && orderPending" class="workspace-alert">浏览器无法保存排序重试信息，请在刷新前重试。</p>
      <p v-if="sortOrder === 'manual' && (batchMode || incomplete || orderIncomplete || orderConflict)" class="workspace-alert" role="status">数据不完整，暂不能调整个人顺序。</p>
      <p v-if="sortOrder === 'focus'" class="workspace-meta">排序依据：{{ acknowledgementEnabled ? '完成或接手逾期' : '逾期' }}、今天到期、阻塞{{defectVerificationEnabled ? '、待复测' : ''}}{{acknowledgementEnabled ? '、待接手' : ''}}{{dependencyEnabled ? '、前置未完成' : ''}}、紧急、高优先级；逾期及今日到期事项按较早日期和优先级排列，已完成置后（按北京时间）。</p><p v-if="focusDependencyIncomplete" class="workspace-alert" role="status">部分前置状态未知，重点列表可能不完整。</p><p v-if="focusFactsIncomplete" class="workspace-alert" role="status">部分工作项的计划日期或优先级不可用，重点列表可能不完整。</p>
      <p v-if="loading" role="status">正在汇总各项目工作项…</p>
      <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
      <div v-if="deferTarget" class="workspace-form" role="group" aria-label="设置稍后处理"><strong>{{deferTarget.title}}</strong><label>恢复方式<select v-model="deferMode" aria-label="恢复方式"><option value="date">指定日期恢复</option><option value="manual">手动恢复</option></select></label><label v-if="deferMode==='date'">恢复日期<input v-model="deferDate" type="date" :min="nextCalendarDay()" aria-label="恢复日期"></label><span v-if="deferMode==='date'" class="workspace-meta">按北京时间到期后恢复待办；正在处理其他操作时稍后更新。</span><div class="review-actions"><button class="button button-primary" type="button" @click="confirmDeferred">确认稍后处理</button><button class="button button-secondary" type="button" @click="deferTarget=null;error=''">取消</button></div></div>
      <div v-if="markUncertain && markPending" class="workspace-alert" role="status">操作结果尚未确认，请重试核对。 <button class="button button-secondary" type="button" :disabled="markBusy || !accessToken" @click="sendMark">重试核对</button></div>
      <p v-if="markStorageWarning && markPending" class="workspace-alert">浏览器无法保存重试信息，请在刷新前重试核对。</p>
      <p v-if="deferredIncomplete" class="workspace-alert" role="status">稍后处理标记暂不可用，请刷新后重试。</p>
      <p v-if="numberFilterIncomplete" class="workspace-alert" role="status">部分工作项编号暂不可用，编号筛选结果可能不完整。</p><p v-if="directoryIncomplete" class="workspace-alert" role="status">项目列表可能不完整。</p><p v-if="scopeBusy" role="status">正在核验项目范围…</p><p v-if="scopeError" class="workspace-alert" role="alert">{{scopeError}} <button class="button button-secondary" type="button" @click="loadScope">重试</button></p><p v-if="scopeIncomplete" class="workspace-alert" role="status">项目范围可能不完整。</p><p v-if="hasUnknownStatus && (statusFilter==='unfinished' || statusFilter==='later')" class="workspace-alert" role="status">部分工作项状态未知，请在“全部”中查看。</p><p v-if="statusDeadlineIncomplete" class="workspace-alert" role="status">部分工作项状态未知，日期筛选结果可能不完整。</p><p v-if="handoffIncomplete" class="workspace-alert" role="status">部分交接信息暂不可用，请刷新后重试。</p><p v-if="acknowledgementIncomplete" class="workspace-alert" role="status">部分接手状态暂不可用，请刷新后重试。</p><p v-if="iterationIncomplete" class="workspace-alert" role="status">部分迭代信息不可用，筛选结果可能不完整。</p><p v-if="severityIncomplete" class="workspace-alert" role="status">部分缺陷严重程度不可用，筛选结果可能不完整。</p><p v-if="dependencyIncomplete" class="workspace-alert" role="status">部分前置状态未知，筛选结果可能不完整。</p><p v-if="deadlineIncomplete" class="workspace-alert" role="status">部分工作项的计划完成日期不可用，筛选结果可能不完整。</p><p v-if="incomplete && (batchMode ? batchPageIncomplete || (!batchCursor && !batchError) : !scopedProject || scopedPageIncomplete || (!scopedCursor && !scopedMoreError))" class="workspace-alert" role="status">部分项目或工作项未能汇总，当前结果可能不完整。</p>
      <p v-if="batchMode && batchCursor" class="workspace-meta" role="status">还有更多项目待办，筛选和排序基于已加载的内容。</p>
      <p v-if="batchError" class="workspace-alert" role="alert">{{batchError}}</p>
      <p v-if="scopedProject && scopedCursor" class="workspace-meta" role="status">还有更多工作项，筛选和排序基于已加载的内容。</p>
      <p v-if="quickNotice" role="status">{{quickNotice}}</p>
      <button v-for="item in hiddenPlanRetries" :key="quickEditKey(item)" class="record-title-button" type="button" @click="refreshAcknowledgedPlan(item)">重试读取计划完成日期 {{ item.title }}</button>
      <div v-if="emptyPortfolio" class="workbench-empty">
        <strong>暂无分配给你的工作项。</strong>
        <button v-if="canChooseProject" type="button" class="button button-secondary" @click="emit('choose-project')">进入项目</button>
      </div>
      <p v-else-if="items && !items.length && !incomplete">{{scopedSearch ? '当前项目搜索没有匹配的工作项。' : scopedProject ? '此项目暂无分配给你的工作项。' : '暂无分配给你的工作项。'}}</p>
      <p v-else-if="items?.length && !visibleItems.length && !scopeBusy && !scopeError && !scopeIncomplete && !incomplete && !numberFilterIncomplete && !iterationIncomplete && !dependencyIncomplete && !severityIncomplete && !deadlineIncomplete && !statusDeadlineIncomplete && !focusFactsIncomplete && !focusDependencyIncomplete && !(hasUnknownStatus && (statusFilter==='unfinished' || statusFilter==='later')) && !(acknowledgementIncomplete && acknowledgementFilter !== 'all')">当前筛选条件下没有工作项。</p>
      <div v-if="ackTarget" ref="ackPanel" class="workspace-form personal-ack-panel" role="region" tabindex="-1" aria-label="工作项接手确认"><strong v-if="!ackRevalidating" :title="ackTarget.title">{{ackTarget.title}}</strong><p v-else role="status">正在核对接手状态及访问权限…</p><p v-if="acknowledgementAutoDueEnabled && ackTarget.type==='TASK' && ackTarget.dueDate===null" class="workspace-meta">接手后自动填写下一个工作日（周一至周五），不早于计划开始日期。</p><p v-if="ackContextLoading" role="status">正在加载交接信息…</p><p v-if="ackContextError" class="workspace-alert" role="alert">{{ackContextError}} <button class="button button-secondary" type="button" :disabled="ackContextLoading" @click="loadAckContext">重试交接信息</button></p><template v-if="ackContext"><p>交接人：{{ackActorName}}</p><p>{{ackContext.kind==='TRANSFER'?'转交说明':'退回原因'}}：{{ackContext.reason}}</p><p v-if="ackContext.expectation">交接要求：{{ackContext.expectation}}</p><p v-if="ackContext.expectedResponseBy">期望接手：{{ackContext.expectedResponseBy}}</p></template><p v-if="failedVerificationLoading" role="status">正在加载交接说明，可先确认接手…</p><p v-if="failedVerification" class="workspace-meta verification-reason">复测未通过：{{failedVerification}}</p><p v-if="reopenExplanation" class="workspace-meta verification-reason">重开说明：{{reopenExplanation}}</p><p v-if="failedVerificationError" class="workspace-alert">交接说明暂不可用，可稍后在缺陷详情查看。 <button type="button" class="button button-secondary" :disabled="failedVerificationLoading" @click="loadFailedVerification(ackAssignmentVersion)">重试</button></p><WorkItemAcknowledgement :key="JSON.stringify([ackTarget.project.tenant,ackTarget.project.project,ackTarget.id.value])" :access-token="accessToken" :tenant="ackTarget.project.tenant" :project="ackTarget.project.project" :work-item-id="ackTarget.id.value" :blocked="ackRevalidating || ackContextLoading || !!ackContextError" :refresh-key="ackRefreshKey" :expected-assignment-version="ackContext?.version" @validated="ackValidated" @pending-change="ackPending=$event" @confirmed="ackConfirmed" @access-denied="ackDenied" /><button class="button button-secondary" type="button" :disabled="ackPending" @click="closeAcknowledgement">关闭接手确认</button></div><div v-if="shownItems.length" class="personal-table-wrap"><table class="personal-table portfolio-table" :class="{ 'has-deferred': deferEnabled, 'has-manual': orderEnabled && sortOrder === 'manual' }" aria-label="分配给我的工作项"><thead><tr><th scope="col">工作项</th><th scope="col">所属项目</th><th scope="col">状态</th><th scope="col">优先级</th><th scope="col">计划完成</th><th scope="col">操作</th></tr></thead><tbody><tr v-for="(item, itemIndex) in shownItems" :key="JSON.stringify([item.project.tenant, item.project.project, item.id.value])" :inert="quickEditing.size>0 && !quickEditing.has(quickEditKey(item)) || undefined" :class="{'personal-row-locked':quickEditing.size>0 && !quickEditing.has(quickEditKey(item))}"><td><span class="personal-type" :data-kind="item.type">{{ item.type === 'DEFECT' ? '缺陷' : item.type === 'TASK' ? '任务' : '类型未知' }}</span> <span v-if="item.publicNumber && (item.type==='TASK' || item.type==='DEFECT')" class="workspace-meta">{{item.type==='DEFECT'?'BUG':'TASK'}}-{{String(item.publicNumber).padStart(5,'0')}}</span> <button class="record-title-button" type="button" :title="item.title" :disabled="quickEditing.size>0 || opening || ackPending || batchBusy" :aria-label="`处理 ${item.title}`" @click="emit('open', item)">{{ item.title }}</button><span v-if="item.type==='DEFECT' && item.severityAvailable!==undefined" class="personal-iteration">{{severityText(item)}}</span><span v-if="deferScheduleEnabled && item.deferred === true" class="personal-iteration">{{ item.deferredResumeOn && validDueDate(item.deferredResumeOn) ? `${item.deferredResumeOn} 恢复` : '手动恢复' }}</span><span v-if="dependencyEnabled && !dependencyValid(item.dependency)" class="personal-iteration">前置状态暂不可用</span><template v-else-if="dependencyEnabled && item.dependency && item.dependency.total > 0"><span v-if="item.dependency.unfinished > 0" class="personal-iteration">前置未完成 {{ item.dependency.unfinished }} 项</span><span v-if="item.dependency.unknown > 0" class="personal-iteration">前置状态未知 {{ item.dependency.unknown }} 项</span><span v-if="item.dependency.unfinished === 0 && item.dependency.unknown === 0" class="personal-iteration">前置已完成</span></template><span v-if="item.status === 'BLOCKED'" class="personal-block-reason" :title="typeof item.blockReason === 'string' && item.blockReason.trim() ? item.blockReason : '阻塞原因暂不可用'">{{ typeof item.blockReason === 'string' && item.blockReason.trim() ? item.blockReason : '阻塞原因暂不可用' }}</span></td><td :title="projectLabel(item)">{{ projectLabel(item) }}<span v-if="iterationEnabled" class="personal-iteration" :title="item.iterationAvailable === true ? (item.iterationName || '未设置') : '迭代信息暂不可用'">迭代：<span>{{ item.iterationAvailable === true ? (item.iterationName || '未设置') : '暂不可用' }}</span></span></td><td><span class="personal-status" :data-status="item.status">{{ knownStatus(item.status) ? labels[item.status] : '状态未知' }}</span><span v-if="handoffReady(item) && (item.handoffKind==='TRANSFER' || item.handoffKind==='RETURN')" class="personal-iteration">{{ item.handoffKind==='TRANSFER' ? '转交给我' : '退回给我' }}</span><span v-if="acknowledgementEnabled && item.acknowledged === false && !handoffReady(item)" class="personal-iteration">交接信息暂不可用</span><span v-if="acknowledgementEnabled" class="personal-iteration">{{ item.acknowledged === true ? '已接手' : item.acknowledged === false ? '待接手' : '接手状态未知' }}</span><span v-if="acknowledgementEnabled && knownStatus(item.status) && item.status !== 'DONE' && item.acknowledged === false && handoffReady(item) && item.handoffExpectedBy && validDueDate(item.handoffExpectedBy)" class="personal-iteration">期望接手：{{ item.handoffExpectedBy }}</span><span v-if="handoffDeadline(item)==='overdue'" class="deadline-hint overdue" title="按北京时间判断">接手已过期</span><span v-else-if="handoffDeadline(item)==='today'" class="deadline-hint" title="按北京时间判断">接手今日到期</span></td><td><Flag :size="13" aria-hidden="true" :data-priority="item.priority" />{{ knownPriority(item.priority) ? priorityLabels[item.priority!] : '未知' }}</td><td><button v-if="planEditingEnabled && planPermissions[projectKey(item)]===true" class="record-title-button personal-plan-link" type="button" :disabled="ackPlanRequests.has(quickEditKey(item)) || quickEditing.size>0 || opening || ackPending || batchBusy" :aria-label="`调整计划完成日期 ${item.title}`" :aria-describedby="`${portfolioId}-plan-${itemIndex}`" title="调整计划完成日期" @click="emit('open-plan',item)">{{ planDateLabel(item, '设置日期') }}<span class="sr-only" :id="`${portfolioId}-plan-${itemIndex}`">当前计划完成日期：{{ planDateLabel(item, '未设置', true) }}</span></button><span v-else>{{ planDateLabel(item, '—') }}</span><button v-if="failedPlanReads.has(quickEditKey(item))" type="button" class="record-title-button" :aria-label="`重试读取计划完成日期 ${item.title}`" @click="refreshAcknowledgedPlan(item)">重试</button><span v-if="deadline(item)==='overdue'" class="deadline-hint overdue" title="按北京时间判断">已逾期</span><span v-else-if="deadline(item)==='today'" class="deadline-hint" title="按北京时间判断">今天到期</span></td><td><div class="personal-time-actions"><button v-if="acknowledgementEnabled && knownStatus(item.status) && item.acknowledged===false && item.status!=='DONE'" class="button button-secondary" type="button" :disabled="opening || ackPending || batchBusy || !handoffReady(item)" :aria-label="`接手 ${item.title}`" @click="beginAcknowledgement(item)">接手</button><PersonalQuickStart v-if="quickStartEnabled && (item.status === 'TODO' || item.status === 'BLOCKED' || item.status === 'IN_PROGRESS' || (item.status === 'DONE' && (item.type === 'TASK' || item.type === 'DEFECT')) || hasPendingQuickStart(item)) && (!acknowledgementEnabled || item.acknowledged === true || hasPendingQuickStart(item))" :access-token="accessToken" :item="item" :blocked="!active || !!opening || ackPending || batchBusy || markBusy || markUncertain || orderBusy || !!orderPending" :workflow-enabled="!!workflowEnabled" @editing-change="setQuickEditing(item,$event)" @changed="quickChanged" @session-expired="emit('session-expired')" /><button v-if="defectVerificationEnabled && item.type === 'DEFECT' && item.status === 'IN_PROGRESS' && (!acknowledgementEnabled || item.acknowledged === true)" class="button button-secondary" type="button" :disabled="quickEditing.size>0 || opening || ackPending || batchBusy || markBusy || markUncertain || orderBusy || !!orderPending" :aria-label="`提交复测 ${item.title}`" @click="emit('open-verification',item)">提交复测</button><button v-if="defectVerificationEnabled && item.type === 'DEFECT' && item.status === 'READY_FOR_TEST' && (!acknowledgementEnabled || item.acknowledged === true)" class="button button-secondary" type="button" :disabled="quickEditing.size>0 || opening || ackPending || batchBusy || markBusy || markUncertain || orderBusy || !!orderPending" :aria-label="`复测 ${item.title}`" @click="emit('open-defect-review',item)">复测</button><button v-if="timeEnabled && timePermissions[projectKey(item)] === true" class="button button-secondary" type="button" :disabled="quickEditing.size>0 || opening || ackPending || batchBusy" :aria-label="`登记工时 ${item.title}`" @click="emit('open-time',item)">登记工时</button><button v-if="deferEnabled && knownStatus(item.status) && (item.status !== 'DONE' || item.deferred === true)" class="button button-secondary" type="button" :disabled="quickEditing.size>0 || !!deferTarget || ackPending || batchBusy || markBusy || markUncertain || orderBusy || !!orderPending || typeof item.deferred !== 'boolean'" :aria-label="`${item.deferred ? '恢复待办' : '稍后处理'} ${item.title}`" @click="setDeferred(item)">{{ item.deferred ? '恢复待办' : '稍后处理' }}</button><template v-if="orderEnabled && sortOrder === 'manual'"><button class="button button-secondary personal-order-move" type="button" :disabled="!canOrder || itemIndex===0" :aria-label="`上移 ${item.title}`" :data-order-key="JSON.stringify([item.project.tenant,item.project.project,item.id.value])" data-order-direction="-1" title="上移" @click="moveItem(item,-1)">↑</button><button class="button button-secondary personal-order-move" type="button" :disabled="!canOrder || itemIndex===shownItems.length-1" :aria-label="`下移 ${item.title}`" :data-order-key="JSON.stringify([item.project.tenant,item.project.project,item.id.value])" data-order-direction="1" title="下移" @click="moveItem(item,1)">↓</button></template></div></td></tr></tbody></table></div>
      <button v-if="shownItems.length < visibleItems.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
      <button v-if="batchMode && batchCursor" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="loadNextBatch">{{batchBusy ? '正在加载…' : '加载更多项目待办'}}</button>
      <button v-if="scopedProject && scopedCursor && shownItems.length >= visibleItems.length" class="button button-secondary" type="button" :disabled="scopeChangeDisabled" @click="loadMoreScoped">{{scopedMoreBusy ? '正在加载…' : '加载更多工作项'}}</button>
      <p v-if="scopedMoreError" class="workspace-alert" role="alert">{{scopedMoreError}}</p>
    </section>
  </section>
</template>

<style scoped>
.verification-reason { white-space: pre-wrap; overflow-wrap: anywhere; }
.portfolio-advanced{margin-top:8px}
.portfolio-criteria label.portfolio-descendants{flex:0 0 auto;flex-direction:row;align-items:center;gap:.4rem;white-space:nowrap}.portfolio-criteria label.portfolio-descendants input{width:auto;min-width:0;margin:0;padding:0}
.personal-ack-panel { min-width: 0; overflow-wrap: anywhere; }
.personal-ack-panel p { white-space: pre-wrap; }
</style>

<style scoped>
.personal-plan-link { color: #286be5; }
.personal-plan-link:hover { text-decoration: underline; }
</style>
