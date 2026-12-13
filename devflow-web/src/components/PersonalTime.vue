<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { beijingWeek, validDueDate } from '../planDates'
import { recoveryIdentity } from '../recoveryIdentity'
import type { PersonalTimeEntry, PersonalTimeEdit, ProjectSelection } from '../types'
import PersonalSearch, {type SearchOpen} from './PersonalSearch.vue'
import PersonalWork from './PersonalWork.vue'
import TimeApproval from './TimeApproval.vue'
import PersonalTimeApprovals from './PersonalTimeApprovals.vue'
import PersonalCapacityFacts from './PersonalCapacityFacts.vue'
import PersonalInlineTime from './PersonalInlineTime.vue'
const props = withDefaults(defineProps<{ accessToken: string; active: boolean; opening?: boolean; canOpen?: boolean; canEdit?: boolean; approvalEnabled?:boolean; approvalProjectsEnabled?:boolean; approvalOverviewEnabled?:boolean; capacityFactsEnabled?:boolean; capacityRecordsEnabled?:boolean; capacityPlansEnabled?:boolean; publicNumberEnabled?:boolean; serverUnfinishedEnabled?:boolean; serverUnfinishedPlansEnabled?:boolean; registerEnabled?:boolean; repeatRegistrationEnabled?:boolean; inlineRegistrationEnabled?:boolean; inlinePeriodLockEnabled?:boolean; inlineActivityDirectoryEnabled?:boolean; inlineChangeRetryEnabled?:boolean; searchProjectEnabled?:boolean; searchBatchEnabled?:boolean; searchProjectValidationEnabled?:boolean; searchProjectChoicesBatchEnabled?:boolean; searchProjectChoicesQueryEnabled?:boolean; statusFilterEnabled?: boolean; projectFilterEnabled?: boolean; workItemFilterEnabled?: boolean; projectChoicesEnabled?: boolean; projectChoicesBatchEnabled?: boolean; timeBatchesEnabled?: boolean; activityFilterEnabled?: boolean; hierarchyFilterEnabled?: boolean }>(), { canOpen: true, canEdit: true })
const emit = defineEmits<{ 'session-expired': []; open: [target: { id: { value: string }; project: ProjectSelection; timeEdit?: PersonalTimeEdit }]; register:[target:{id:{value:string};project:ProjectSelection;timeRegistration:true;registrationDate?:string}] }>()
const registerOpen=ref(false),registrationDate=ref<string|null>(null),registerSearch=ref<InstanceType<typeof PersonalSearch>|null>(null),registerProject=ref<ProjectSelection|null>(null)
const itemFilterOpen=ref(false),itemFilterSearch=ref<InstanceType<typeof PersonalSearch>|null>(null)
async function chooseFilterItem():Promise<void>{if(!projectFilter.value || busy.value)return;registerOpen.value=false;registerProject.value=null;const scope=projectFilter.value;itemFilterOpen.value=true;await nextTick();if(itemFilterOpen.value && scope===projectFilter.value){const [tenant,project]=JSON.parse(scope) as [string,string];itemFilterSearch.value?.selectProject({tenant,project})}}
function selectFilterItem(item:SearchOpen):void{if(!props.active || !itemFilterOpen.value || !props.workItemFilterEnabled || !projectFilter.value || JSON.stringify([item.project.tenant,item.project.project])!==projectFilter.value || !['TASK','DEFECT'].includes(item.type))return;includeDescendants.value=false;workItemFilter.value={id:item.id,label:[item.code,item.title].filter(Boolean).join(' ')};itemFilterOpen.value=false}

function registerDay(day:string):void{if(inlineDirty.value)return;closeInline();itemFilterOpen.value=false;registrationDate.value=day;registerProject.value=null;registerOpen.value=true}
async function registerProjectDay(day:string,project:ProjectSelection):Promise<void>{if(inlineDirty.value)return;registerDay(day);registerProject.value=project;await nextTick();registerSearch.value?.selectProject(project)}
function registerAssigned(id:string):void{if(registerProject.value)startRegistration(id,registerProject.value)}
function registerProjectDenied():void{const project=registerProject.value;registerProject.value=null;if(project)registerSearch.value?.invalidateProject(project.tenant,project.project);error.value='项目权限已变化，请重新选择。'}
async function toggleRegistration():Promise<void>{
 if(inlineDirty.value)return;closeInline();itemFilterOpen.value=false;registrationDate.value=null;registerProject.value=null;registerOpen.value=!registerOpen.value
 if(!registerOpen.value || !props.searchProjectEnabled || !projectFilter.value)return
 const scope=projectFilter.value,token=props.accessToken
 const project=knownProjects.value.find(p=>JSON.stringify([p.tenant,p.project])===scope)
 if(!project)return
 registerProject.value=project
 await nextTick()
 if(props.active && props.accessToken===token && registerOpen.value && projectFilter.value===scope && registerProject.value?.tenant===project.tenant && registerProject.value?.project===project.project)registerSearch.value?.selectProject(project)
}
function registerItem(item:SearchOpen):void{if(item.type!=='TASK' && item.type!=='DEFECT')return;startRegistration(item.id,item.project)}
const inlineTarget=ref<{id:string;project:ProjectSelection;date:string|null;edit?:PersonalTimeEdit;resumeApproval?:boolean}|null>(null),inlineDirty=ref(false)
function startRegistration(id:string,project:ProjectSelection):void{if(inlineDirty.value)return;if(props.inlineRegistrationEnabled){inlineTarget.value={id,project,date:registrationDate.value};registerOpen.value=false}else emit('register',{id:{value:id},project,timeRegistration:true,...(registrationDate.value?{registrationDate:registrationDate.value}:{})})}
function closeInline():void{inlineTarget.value=null;inlineDirty.value=false}
async function inlineSaved():Promise<void>{const target=inlineTarget.value,editing=target?.edit,token=props.accessToken,previousGeneration=generation;if(editing)closeInline();await load(hasApplied.value ? applied.value : undefined);if(!editing || !target || !props.active || token!==props.accessToken || generation!==previousGeneration+1)return;notice.value=error.value?'操作已确认，列表刷新失败，请重新查询。':editing.mode==='void'?'工时已作废。':props.approvalEnabled?'工时已更正，请按需要重新提交审批。':'工时已更正。';if(!error.value && target.resumeApproval && props.approvalEnabled){const updated=rows.value?.find(row=>row.entry.id===editing.entry.id && row.project.project.tenantId.value===target.project.tenant && row.project.project.localId===target.project.project && !row.entry.voided);if(updated){approvalAutoOpen.value=true;approvalRow.value=updated;await nextTick();if(approvalRow.value===updated)approvalSection.value?.focus()}else notice.value='工时已更正，当前查询中未找到该记录，请调整查询后核对审批。'}}
function inlineScopeDenied():void{const project=inlineTarget.value?.project;if(project){invalidateProject(project.tenant,project.project);error.value='项目或工时权限已变化，相关工时已隐藏；请先复制未保存内容。'}}
function inlineDenied(status:number):void{const project=inlineTarget.value?.project;closeInline();if(project)invalidateProject(project.tenant,project.project);if(status===401)emit('session-expired');else error.value='项目或工时权限已变化，请重新选择。'}
type Row = { project: { project: { tenantId: { value: string }; localId: string }; name: string }; entry: PersonalTimeEntry; workItemTitle?: string | null; workItemCode?: string | null }
const approvalRow=ref<Row|null>(null),approvalDirty=ref(false),approvalProjectsDirty=ref(false),approvalAutoOpen=ref(false),approvalSection=ref<HTMLElement|null>(null)
const capacityFacts=ref<InstanceType<typeof PersonalCapacityFacts>|null>(null)
function canSwitchProject():boolean{return !inlineDirty.value && !approvalDirty.value && !approvalProjectsDirty.value && (capacityFacts.value?.canClose() ?? true)}
function approvalDenied():void{const row=approvalRow.value;if(!row)return;approvalRow.value=null;approvalDirty.value=false;invalidateProject(row.project.project.tenantId.value,row.project.project.localId);error.value='项目访问权限已变化，相关工时已隐藏。'}
const rows = ref<Row[] | null>(null); const incomplete = ref(false); const busy = ref(false); const error = ref(''); const notice = ref('')
const legacyMetricScope=ref(false)
const activityFilter=ref('')
const metricProjectScope=ref(false)
const includeDescendants=ref(true)
const from = ref(''); const to = ref(''); const applied = ref(''); const hasApplied=ref(false);let pendingRange=false; const projectFilter=ref(''); const workItemFilter=ref<{id:string;label:string}|null>(null); const knownProjects=ref<ProjectSelection[]>([]); const statusFilter = ref<'all'|'active'|'voided'>('all')
// Count only valid, non-voided records returned for the applied query.
const effectiveHours = computed<string | null>(() => {
  if (!rows.value || approvalFilter.value!=='all' && (approvalStatesLoading.value || approvalFilterIncomplete.value)) return null
  let hundredths = 0
  for (const {entry} of filteredRows.value) {
    if (entry.voided === true) continue
    if (entry.voided !== false || (typeof entry.hours !== 'number' && typeof entry.hours !== 'string')) return null
    const match = /^(\d{1,2})(?:\.(\d{1,2}))?$/.exec(String(entry.hours))
    if (!match) return null
    const value = Number(match[1]) * 100 + Number((match[2] ?? '').padEnd(2, '0'))
    if (value < 1 || value > 2400) return null
    hundredths += value
    if (!Number.isSafeInteger(hundredths)) return null
  }
  return `${Math.floor(hundredths / 100)}.${String(hundredths % 100).padStart(2, '0')}`
})
const dailySummary=computed(()=>{
 if(!rows.value || !hasApplied.value)return null
 const query=new URLSearchParams(applied.value),start=query.get('from'),end=query.get('to')
 const parse=(value:string|null):number|null=>{if(!value||!/^\d{4}-\d{2}-\d{2}$/.test(value))return null;const date=new Date(`${value}T00:00:00Z`);return !Number.isNaN(date.getTime())&&date.toISOString().slice(0,10)===value?date.getTime():null}
 const first=parse(start),last=parse(end);if(first===null||last===null||last<first||last-first>30*86400000)return null
 if(incomplete.value || approvalFilter.value!=='all' && (approvalStatesLoading.value || approvalFilterIncomplete.value))return {error:'结果不完整，无法计算每日汇总。',days:[]}
 const days=new Map<string,number>();for(let day=first;day<=last;day+=86400000)days.set(new Date(day).toISOString().slice(0,10),0)
 for(const {entry} of filteredRows.value){if(entry.voided===true)continue;if(entry.voided!==false||!days.has(entry.workDate)||typeof entry.hours!=='number'&&typeof entry.hours!=='string')return {error:'工时数据异常，无法计算每日汇总。',days:[]};const match=/^(\d{1,2})(?:\.(\d{1,2}))?$/.exec(String(entry.hours));if(!match)return {error:'工时数据异常，无法计算每日汇总。',days:[]};const amount=Number(match[1])*100+Number((match[2]??'').padEnd(2,'0'));if(amount<1||amount>2400)return {error:'工时数据异常，无法计算每日汇总。',days:[]};const total=days.get(entry.workDate)!+amount;if(!Number.isSafeInteger(total))return {error:'工时数据异常，无法计算每日汇总。',days:[]};days.set(entry.workDate,total)}
 return {error:'',days:[...days].map(([date,total])=>({date,hours:`${Math.floor(total/100)}.${String(total%100).padStart(2,'0')}`}))}
})
const visibleLimit = ref(50)
type ApprovalState={status:string;entryVersion:number;returnReason?:string|null}
const approvalStates=ref<Record<string,ApprovalState>>({}),approvalStatesLoading=ref(false)
let approvalStatesGeneration=0
const approvalLabels:Record<string,string>={DRAFT:'未提交',SUBMITTED:'待审批',RETURNED:'已退回',APPROVED:'已通过'}
function approvalKey(row:Row):string{return JSON.stringify([row.project.project.tenantId.value,row.project.project.localId,row.entry.id])}
const approvalFilter=ref<'all'|'DRAFT'|'SUBMITTED'|'RETURNED'|'APPROVED'>('all')
const exportApprovalStatus=ref(false)
const approvalSourceRows=computed(()=>approvalFilter.value==='all'?(rows.value?.slice(0,visibleLimit.value)??[]):(rows.value??[]))
const approvalFilterIncomplete=computed(()=>approvalFilter.value!=='all' && (incomplete.value || (rows.value??[]).some(row=>{if(row.entry.voided)return false;const state=approvalStates.value[approvalKey(row)];return !state || state.entryVersion!==row.entry.version})))
const filteredRows=computed(()=>approvalFilter.value==='all'?(rows.value??[]):(rows.value??[]).filter(row=>{const state=approvalStates.value[approvalKey(row)];return !row.entry.voided && state?.entryVersion===row.entry.version && state?.status===approvalFilter.value}))
const shownRows=computed(()=>filteredRows.value.slice(0,visibleLimit.value))
async function refreshApprovalStates():Promise<void>{
 const seq=++approvalStatesGeneration,token=props.accessToken,groups=new Map<string,{tenant:string;project:string;ids:Set<string>}>()
 approvalStates.value={};approvalStatesLoading.value=false
 if(!props.active || !props.approvalEnabled || !token)return
 for(const row of approvalSourceRows.value){if(row.entry.voided || !Number.isInteger(row.entry.version))continue;const tenant=row.project.project.tenantId.value,project=row.project.project.localId,key=JSON.stringify([tenant,project]);if(!groups.has(key))groups.set(key,{tenant,project,ids:new Set()});groups.get(key)!.ids.add(row.entry.id)}
 const requests=[...groups.values()].flatMap(group=>{const ids=[...group.ids],chunks:{tenant:string;project:string;ids:string[]}[]=[];for(let i=0;i<ids.length;i+=100)chunks.push({tenant:group.tenant,project:group.project,ids:ids.slice(i,i+100)});return chunks})
 if(!requests.length)return;approvalStatesLoading.value=true
 const worker=async()=>{while(requests.length && seq===approvalStatesGeneration){const group=requests.shift()!;try{const path=`/api/v1/tenants/${encodeURIComponent(group.tenant)}/projects/${encodeURIComponent(group.project)}/time-entries/approval-states`;const result=await workflowRequest<Record<string,ApprovalState>>(token,path,'POST',{ids:group.ids});if(seq!==approvalStatesGeneration||token!==props.accessToken||!props.active)return;if(!result || typeof result!=='object' || Array.isArray(result))throw new Error('invalid approval states');const next={...approvalStates.value};for(const id of group.ids){const state=result[id];if(state && Object.prototype.hasOwnProperty.call(approvalLabels,state.status) && Number.isSafeInteger(state.entryVersion) && state.entryVersion>0)next[JSON.stringify([group.tenant,group.project,id])]=state}approvalStates.value=next}catch(cause){if(seq!==approvalStatesGeneration||token!==props.accessToken||!props.active)return;if(cause instanceof WorkflowError&&cause.status===401){approvalStatesGeneration++;approvalStatesLoading.value=false;emit('session-expired');return}if(cause instanceof WorkflowError&&cause.status===403){approvalStatesGeneration++;approvalStatesLoading.value=false;invalidateProject(group.tenant,group.project);error.value='项目访问权限已变化，相关工时已隐藏。';return}}}}
 await Promise.all(Array.from({length:Math.min(4,requests.length)},()=>worker()));if(seq===approvalStatesGeneration)approvalStatesLoading.value=false
}
function approvalLabel(row:Row):string{if(row.entry.voided)return '';const state=approvalStates.value[approvalKey(row)];if(!state)return approvalStatesLoading.value?'审批状态加载中':'审批状态暂不可用';return state.entryVersion===row.entry.version?approvalLabels[state.status]??'审批状态暂不可用':'审批状态待刷新'}
function returnReason(row:Row):string|null{const state=approvalStates.value[approvalKey(row)];if(row.entry.voided || state?.status!=='RETURNED' || state.entryVersion!==row.entry.version)return null;return typeof state.returnReason==='string' && state.returnReason.trim()?state.returnReason:'退回原因暂不可用'}
watch(()=>[props.active,props.accessToken,props.approvalEnabled,approvalFilter.value,JSON.stringify(approvalSourceRows.value.map(row=>[approvalKey(row),row.entry.version,row.entry.voided]))],()=>{void refreshApprovalStates()},{immediate:true,flush:'sync'})
watch(approvalFilter,()=>{visibleLimit.value=50;approvalRow.value=null})
watch(()=>props.approvalEnabled,enabled=>{if(!enabled)approvalFilter.value='all'})
function registerAgain(row:Row):void{
 if(!props.active || !props.repeatRegistrationEnabled || props.opening || busy.value || approvalDirty.value || approvalProjectsDirty.value || inlineDirty.value)return
 registrationDate.value=null;startRegistration(row.entry.workItemId.value,{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name})
}
function openRow(row: Row, mode?: PersonalTimeEdit['mode']): void {
  if(inlineDirty.value || approvalDirty.value || approvalProjectsDirty.value || busy.value || props.opening)return
  if(mode && props.inlineRegistrationEnabled){const state=approvalStates.value[approvalKey(row)];inlineTarget.value={id:row.entry.workItemId.value,project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},date:null,edit:{entry:{...row.entry},mode},resumeApproval:mode==='correct' && state?.status==='RETURNED' && state.entryVersion===row.entry.version};registerOpen.value=false;itemFilterOpen.value=false;return}
  emit('open', { id: row.entry.workItemId, project: { tenant: row.project.project.tenantId.value, project: row.project.project.localId, name: row.project.name }, ...(mode ? { timeEdit: { entry: row.entry, mode } } : {}) })
}
const choicesBusy=ref(false),choicesIncomplete=ref(false),choicesError=ref(''),choicesCursor=ref<string|null>(null);let choicesGeneration=0;let choicesSeen=new Set<string>()
function clearProjectChoicesOnDenied():void{choicesGeneration++;choicesBusy.value=false;choicesIncomplete.value=false;choicesCursor.value=null;choicesSeen=new Set();choicesError.value=props.projectChoicesEnabled && props.projectFilterEnabled ? '项目列表需要重新加载。' : '';knownProjects.value=[];projectFilter.value='';workItemFilter.value=null;itemFilterOpen.value=false;metricProjectScope.value=false;hasApplied.value=false;applied.value=''}
async function loadProjectChoices(more=false):Promise<void>{
  if(!props.active || !props.accessToken || !props.projectFilterEnabled || !props.projectChoicesEnabled || choicesBusy.value || more && !choicesCursor.value)return
  const current=++choicesGeneration,token=props.accessToken,cursor=more?choicesCursor.value:null;choicesBusy.value=true;choicesError.value='';if(!more){knownProjects.value=[];choicesSeen=new Set();choicesCursor.value=null;choicesIncomplete.value=false}
  try{
    const query=new URLSearchParams();if(cursor)query.set('cursor',cursor);const path=props.projectChoicesBatchEnabled?`/api/v1/my/time-entries/projects/batches${query.size?`?${query}`:''}`:'/api/v1/my/time-entries/projects';
    const result=await workflowRequest<{items:Row['project'][];incomplete:boolean;nextCursor?:string|null}>(token,path);if(current!==choicesGeneration || token!==props.accessToken)return;
    if(!Array.isArray(result.items) || typeof result.incomplete!=='boolean' || props.projectChoicesBatchEnabled && result.nextCursor!==null && typeof result.nextCursor!=='string')throw new Error('invalid project choices');
    const unique=new Map<string,ProjectSelection>((more?knownProjects.value:[]).map(p=>[JSON.stringify([p.tenant,p.project]),p]));for(const item of result.items){if(typeof item?.name!=='string' || typeof item.project?.tenantId?.value!=='string' || typeof item.project?.localId!=='string')throw new Error('invalid project choice');const tenant=item.project.tenantId.value,project=item.project.localId;unique.set(JSON.stringify([tenant,project]),{tenant,project,name:item.name})}knownProjects.value=[...unique.values()];choicesIncomplete.value ||= result.incomplete;
    if(props.projectChoicesBatchEnabled){if(result.nextCursor && choicesSeen.has(result.nextCursor)){choicesCursor.value=null;choicesIncomplete.value=true}else{choicesCursor.value=result.nextCursor??null;if(choicesCursor.value)choicesSeen.add(choicesCursor.value)}}
  }catch(cause){if(current!==choicesGeneration || token!==props.accessToken)return;if(cause instanceof WorkflowError && (cause.status===401 || cause.status===403)){generation++;busy.value=false;rows.value=null;knownProjects.value=[];choicesCursor.value=null;projectFilter.value='';workItemFilter.value=null;metricProjectScope.value=false;if(cause.status===401)emit('session-expired');else choicesError.value='项目访问权限已变化，请刷新后重试。'}else choicesError.value='项目列表暂不可用，请重试。'}
  finally{if(current===choicesGeneration)choicesBusy.value=false}
}
const projectOptions=computed(()=>{const counts=new Map<string,number>();for(const p of knownProjects.value)counts.set(p.name,(counts.get(p.name)??0)+1);return knownProjects.value.map(p=>({key:JSON.stringify([p.tenant,p.project]),label:(counts.get(p.name)??0)>1?`${p.name} · ${p.tenant}/${p.project}`:p.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))})
const timeProjectLabels=computed(()=>{
  const projects=new Map<string,ProjectSelection>()
  for(const project of knownProjects.value)projects.set(JSON.stringify([project.tenant,project.project]),project)
  for(const row of rows.value ?? []){const tenant=row.project.project.tenantId.value,project=row.project.project.localId;projects.set(JSON.stringify([tenant,project]),{tenant,project,name:row.project.name})}
  const counts=new Map<string,number>()
  for(const project of projects.values())counts.set(project.name,(counts.get(project.name) ?? 0)+1)
  return new Map([...projects].map(([key,project])=>[key,(counts.get(project.name) ?? 0)>1?`${project.name} · ${project.tenant}/${project.project}`:project.name]))
})
function timeProjectLabel(row:Row):string{return timeProjectLabels.value.get(JSON.stringify([row.project.project.tenantId.value,row.project.project.localId])) ?? row.project.name}
function queryOnlyProject(row:Row):void {
  if(!props.active || !props.projectFilterEnabled || !incomplete.value || busy.value || props.opening || !canSwitchProject() || filters.value!==applied.value)return
  const project={tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name}
  const key=JSON.stringify([project.tenant,project.project])
  if(!knownProjects.value.some(p=>JSON.stringify([p.tenant,p.project])===key))knownProjects.value=[...knownProjects.value,project]
  projectFilter.value=key;includeDescendants.value=false;workItemFilter.value=null;itemFilterOpen.value=false;metricProjectScope.value=false
  void load()
}
const filters = computed(() => { const query = new URLSearchParams(); if (from.value) query.set('from', from.value); if (to.value) query.set('to', to.value); if (props.statusFilterEnabled && statusFilter.value !== 'all') query.set('status', statusFilter.value); if (props.activityFilterEnabled && activityFilter.value) query.set('activity', activityFilter.value); if (props.projectFilterEnabled && projectFilter.value) { const [tenant, project] = JSON.parse(projectFilter.value) as [string,string]; query.set('projectTenant',tenant); query.set('projectId',project); if(props.workItemFilterEnabled && workItemFilter.value && !includeDescendants.value)query.set('workItemId',workItemFilter.value.id); if(props.hierarchyFilterEnabled && includeDescendants.value)query.set('descendants','true') } return query.toString() })
let generation = 0
const timeBatchCursor=ref<string|null>(null),timeBatchMode=ref(false),timeBatchIncomplete=ref(false)
let timeBatchSeen=new Set<string>()
async function readTimeBatch(token:string,filter:string,cursor:string|null):Promise<{items:Row[];nextCursor:string|null;incomplete:boolean}>{
  const params=new URLSearchParams(filter);if(cursor)params.set('cursor',cursor)
  const result=await workflowRequest<{items:Row[];nextCursor:string|null;incomplete:boolean}>(token,`/api/v1/my/time-entries/batches${params.size?`?${params}`:''}`)
  if(!Array.isArray(result.items) || typeof result.incomplete!=='boolean' || result.nextCursor!==null && (typeof result.nextCursor!=='string' || !result.nextCursor || result.nextCursor.length>4096) || result.items.some(row=>typeof row?.project?.project?.tenantId?.value!=='string' || !row.project.project.tenantId.value || typeof row?.project?.project?.localId!=='string' || !row.project.project.localId || typeof row.project.name!=='string' || typeof row?.entry?.id!=='string' || !row.entry.id || typeof row.entry.workDate!=='string' || !validDueDate(row.entry.workDate) || typeof row.entry.voided!=='boolean' || typeof row.entry.workItemId?.value!=='string'))throw new Error('工时批次数据异常，请重新查询。')
  return result
}
async function recheckTimeBatchProjects(token:string,items:Row[]):Promise<Set<string>>{
  const refs=new Map<string,{tenant:string;project:string}>();for(const row of items){const ref={tenant:row.project.project.tenantId.value,project:row.project.project.localId};refs.set(JSON.stringify([ref.tenant,ref.project]),ref)}
  const list=[...refs.values()],denied=new Set<string>()
  for(let start=0;start<list.length;start+=100){
    const batch=list.slice(start,start+100),allowed=new Set(batch.map(ref=>JSON.stringify([ref.tenant,ref.project])))
    const result=await workflowRequest<{denied:{tenant:string;project:string}[]}>(token,'/api/v1/my/time-entries/batches/validate','POST',{projects:batch})
    if(!Array.isArray(result.denied))throw new Error('项目权限暂无法确认，请重试。')
    for(const ref of result.denied){const key=JSON.stringify([ref?.tenant,ref?.project]);if(!allowed.has(key))throw new Error('项目权限结果异常，请重试。');denied.add(key)}
  }
  return denied
}
async function loadMoreTime():Promise<void>{
  if(!props.active || !props.accessToken || !timeBatchCursor.value || !timeBatchMode.value || busy.value || !canSwitchProject() || filters.value!==applied.value)return
  const token=props.accessToken,seq=++generation,cursor=timeBatchCursor.value;busy.value=true;error.value=''
  try{
    let page=await readTimeBatch(token,applied.value,cursor);if(seq!==generation || token!==props.accessToken || !props.active)return
    const visited=new Set(timeBatchSeen)
    // Empty projects should not require one click per batch. Bound work per click
    // and keep the original cursor until the whole attempt can be applied.
    for(let scanned=1;scanned<5 && !page.items.length && !page.incomplete && page.nextCursor && !visited.has(page.nextCursor);scanned++){
      visited.add(page.nextCursor)
      page=await readTimeBatch(token,applied.value,page.nextCursor)
      if(seq!==generation || token!==props.accessToken || !props.active)return
    }
    const existing=rows.value??[],seen=new Set(existing.map(row=>JSON.stringify([row.project.project.tenantId.value,row.project.project.localId,row.entry.id])));let duplicate=false
    const added=page.items.filter(row=>{const key=JSON.stringify([row.project.project.tenantId.value,row.project.project.localId,row.entry.id]);if(seen.has(key)){duplicate=true;return false}seen.add(key);return true})
    const combined=[...existing,...added],denied=await recheckTimeBatchProjects(token,combined);if(seq!==generation || token!==props.accessToken || !props.active)return
    const repeat=!!page.nextCursor && visited.has(page.nextCursor),overLimit=combined.length>10000;timeBatchCursor.value=repeat||overLimit?null:page.nextCursor;if(page.nextCursor&&!repeat&&!overLimit)visited.add(page.nextCursor);timeBatchSeen=visited
    timeBatchIncomplete.value ||= page.incomplete || duplicate || repeat || overLimit || denied.size>0
    rows.value=combined.filter(row=>!denied.has(JSON.stringify([row.project.project.tenantId.value,row.project.project.localId]))).sort((a,b)=>b.entry.workDate.localeCompare(a.entry.workDate) || a.entry.id.localeCompare(b.entry.id)).slice(0,10000)
    if(denied.size)knownProjects.value=knownProjects.value.filter(p=>!denied.has(JSON.stringify([p.tenant,p.project])))
    if(!props.projectChoicesEnabled){const found=new Map(knownProjects.value.map(p=>[JSON.stringify([p.tenant,p.project]),p]));for(const row of rows.value){const p=row.project;found.set(JSON.stringify([p.project.tenantId.value,p.project.localId]),{tenant:p.project.tenantId.value,project:p.project.localId,name:p.name})}knownProjects.value=[...found.values()]}
    incomplete.value=timeBatchIncomplete.value || !!timeBatchCursor.value
  }catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && [401,403].includes(cause.status)){rows.value=null;timeBatchCursor.value=null;clearProjectChoicesOnDenied();if(cause.status===401)emit('session-expired')}else error.value=cause instanceof Error?cause.message:'工时暂时无法查询，请重试。'}
  finally{if(seq===generation)busy.value=false}
}
async function load(previousQuery?:string): Promise<void> {
  if (!props.active || !props.accessToken || busy.value || approvalDirty.value) return
  approvalRow.value=null
  if (previousQuery === undefined && from.value && to.value && from.value > to.value) { error.value = '开始日期不能晚于结束日期。'; return }
  const token = props.accessToken; const request = ++generation; const filter = previousQuery ?? filters.value; let loaded = false; busy.value = true; error.value = ''; notice.value = ''
  try {
    const useBatches=!!props.timeBatchesEnabled && !new URLSearchParams(filter).has('projectId')
    const batchResult=useBatches ? await readTimeBatch(token,filter,null) : null
    const result = batchResult ?? await workflowRequest<{ items: Row[]; incomplete: boolean }>(token, `/api/v1/my/time-entries${filter ? `?${filter}` : ''}`)
    if (generation !== request || props.accessToken !== token) return
    timeBatchMode.value=useBatches;timeBatchCursor.value=batchResult?.nextCursor ?? null;timeBatchSeen=new Set(timeBatchCursor.value?[timeBatchCursor.value]:[]);timeBatchIncomplete.value=result.incomplete
    rows.value = result.items; if (!props.projectChoicesEnabled && !new URLSearchParams(filter).has('projectId')) { const found=new Map<string,ProjectSelection>(); for(const row of result.items){const p=row.project;const key=JSON.stringify([p.project.tenantId.value,p.project.localId]);found.set(key,{tenant:p.project.tenantId.value,project:p.project.localId,name:p.name})}knownProjects.value=[...found.values()] } visibleLimit.value = 50; incomplete.value = result.incomplete || !!timeBatchCursor.value; applied.value = filter;hasApplied.value=true;pendingRange=false;loaded=true
  } catch (cause) {
    if (generation !== request || props.accessToken !== token) return
    if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { rows.value = null; incomplete.value = false; clearProjectChoicesOnDenied(); if (cause.status === 401) emit('session-expired') }
    if (!(cause instanceof WorkflowError && cause.status === 401)) error.value = cause instanceof Error ? cause.message : '工时暂时无法查询。'
  } finally {
    if (generation === request) {
      busy.value = false
      // A first page with no entries should not make the user search manually
      // through empty projects. Continue once, with the same bounded scan used
      // by the button; further work remains explicitly user-controlled.
      if (loaded && props.active && timeBatchMode.value && timeBatchCursor.value && !timeBatchIncomplete.value && rows.value?.length === 0 && filters.value === applied.value) void loadMoreTime()
    }
  }
}
function queryWeek(previous: boolean): void {
  if (busy.value || !props.active || !props.accessToken) return
  const [start, end] = beijingWeek(Date.now(), previous)
  from.value = start; to.value = end
  void load()
}
async function exportCsv(): Promise<void> {
  if (!props.active || !props.accessToken || busy.value || !filteredRows.value.length || incomplete.value || filters.value !== applied.value || approvalFilter.value!=='all' && (approvalStatesLoading.value || approvalFilterIncomplete.value)) return
  const token = props.accessToken; const request = ++generation; const queryParams = new URLSearchParams(applied.value); if(timeBatchMode.value)queryParams.set('batchProjects','true'); if(approvalFilter.value!=='all')queryParams.set('approvalStatus',approvalFilter.value); else if(props.approvalEnabled && exportApprovalStatus.value)queryParams.set('approvalStatus','ALL'); const query=queryParams.toString()
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const response = await fetch(`/api/v1/my/time-entries/export${query ? `?${query}` : ''}`, { headers: { Authorization: `Bearer ${token}`, Accept: 'text/csv' } })
    if (generation !== request || props.accessToken !== token) return
    if (!response.ok) { if (response.status === 400) throw new Error(props.projectFilterEnabled ? '导出失败，结果可能不完整，请选择单个项目、缩小日期范围或稍后重试。' : '导出失败，结果可能不完整，请缩小日期范围或稍后重试。'); throw new WorkflowError(response.status) }
    const blob = await response.blob()
    if (generation !== request || props.accessToken !== token) return
    const url = URL.createObjectURL(blob); const link = document.createElement('a')
    try { link.href = url; link.download = '我的工时.csv'; document.body.appendChild(link); link.click() } finally { link.remove(); URL.revokeObjectURL(url) }
    notice.value = queryParams.has('approvalStatus') ? '工时已按导出时的审批状态生成，结果可能与页面不同。' : '工时已导出。'
  } catch (cause) {
    if (generation !== request || props.accessToken !== token) return
    if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { rows.value = null; incomplete.value = false; clearProjectChoicesOnDenied(); if (cause.status === 401) emit('session-expired') }
    if (!(cause instanceof WorkflowError && cause.status === 401)) error.value = cause instanceof Error ? cause.message : '工时导出失败。'
  } finally { if (generation === request) busy.value = false }
}
function invalidateProject(tenant: string, project: string): void {
  registerSearch.value?.invalidateProject(tenant,project)
  if(approvalRow.value?.project.project.tenantId.value===tenant && approvalRow.value.project.project.localId===project){approvalRow.value=null;approvalDirty.value=false}
  generation++; choicesGeneration++; choicesBusy.value=false; choicesCursor.value=null; choicesSeen=new Set(); choicesIncomplete.value=!!props.projectChoicesEnabled; busy.value = false; incomplete.value = true;timeBatchCursor.value=null;timeBatchIncomplete.value=true
  knownProjects.value=knownProjects.value.filter(p=>p.tenant!==tenant || p.project!==project);if(projectFilter.value===JSON.stringify([tenant,project])){projectFilter.value='';workItemFilter.value=null;itemFilterOpen.value=false}
  const previous=new URLSearchParams(applied.value);if(previous.get('projectTenant')===tenant && previous.get('projectId')===project){hasApplied.value=false;applied.value=''}
  rows.value = rows.value?.filter(row => row.project.project.tenantId.value !== tenant || row.project.project.localId !== project) ?? null
}
function setRange(start:string,end:string,project?:{tenant:string;project:string},activity?:string,workItem?:{id:string;label:string}):void{itemFilterOpen.value=false;pendingRange=true;includeDescendants.value=false;from.value=start;to.value=end;activityFilter.value=props.activityFilterEnabled ? activity ?? '' : '';metricProjectScope.value=!!project && !!props.projectFilterEnabled;projectFilter.value=metricProjectScope.value?JSON.stringify([project!.tenant,project!.project]):'';workItemFilter.value=metricProjectScope.value && props.workItemFilterEnabled && workItem ? workItem : null;statusFilter.value=props.statusFilterEnabled?'active':'all';legacyMetricScope.value=!props.statusFilterEnabled}
defineExpose({ invalidateProject,setRange,canSwitchProject })
watch(() => props.accessToken, (next,previous) => { const before=recoveryIdentity(previous),after=recoveryIdentity(next);if(inlineTarget.value?.edit && (!before || !after || before.issuer!==after.issuer || before.subject!==after.subject))closeInline();itemFilterOpen.value=false;registerOpen.value=false;registrationDate.value=null;registerProject.value=null;activityFilter.value=''; includeDescendants.value=true; from.value = ''; to.value = ''; applied.value = '';hasApplied.value=false;pendingRange=false; statusFilter.value='all'; projectFilter.value=''; workItemFilter.value=null; metricProjectScope.value=false;knownProjects.value=[]; legacyMetricScope.value=false },{flush:'sync'})
watch(() => props.statusFilterEnabled, enabled => { if (!enabled) statusFilter.value='all'; else legacyMetricScope.value=false })
watch(() => props.activityFilterEnabled, enabled => { if (!enabled) activityFilter.value='' })
watch(() => props.projectFilterEnabled, enabled => { if (!enabled) { projectFilter.value='';workItemFilter.value=null;itemFilterOpen.value=false } })
watch(() => props.workItemFilterEnabled, enabled => { if (!enabled) {workItemFilter.value=null;itemFilterOpen.value=false} })
watch(() => [props.active, props.accessToken], () => { generation++; rows.value = null; approvalRow.value=null;approvalDirty.value=false; busy.value = false; incomplete.value = false;timeBatchCursor.value=null;timeBatchMode.value=false;timeBatchIncomplete.value=false;timeBatchSeen=new Set(); error.value = ''; notice.value = ''; if (!props.active){inlineTarget.value=null;inlineDirty.value=false;itemFilterOpen.value=false;registerOpen.value=false;registerProject.value=null;} if (props.active && props.accessToken) void load(hasApplied.value && !pendingRange ? applied.value : undefined) }, { immediate: true })
watch(() => [props.active,props.accessToken,props.projectFilterEnabled,props.projectChoicesEnabled,props.projectChoicesBatchEnabled], () => {choicesGeneration++;choicesBusy.value=false;choicesCursor.value=null;choicesSeen=new Set();choicesIncomplete.value=false;choicesError.value='';if(props.projectChoicesEnabled){knownProjects.value=[];if(props.active && props.accessToken)void loadProjectChoices()}}, {immediate:true})
onBeforeUnmount(()=>{generation++;choicesGeneration++;approvalStatesGeneration++})
</script>
<template>
  <section class="personal-work" aria-labelledby="personal-time-heading"><div class="personal-heading personal-heading-actions"><h1 id="personal-time-heading" class="sr-only">我的工时</h1><button v-if="registerEnabled" class="button button-primary" type="button" :disabled="opening || inlineDirty" @click="toggleRegistration">{{registerOpen?'收起登记':'登记工时'}}</button></div>
    <PersonalCapacityFacts ref="capacityFacts" v-if="capacityFactsEnabled" :register-enabled="registerEnabled && searchProjectEnabled" :registration-blocked="inlineDirty" @register-date="registerProjectDay" :plans-enabled="capacityPlansEnabled" :records-enabled="capacityRecordsEnabled" :access-token="accessToken" :active="active" @session-expired="emit('session-expired')" />
    <PersonalTimeApprovals :overview-enabled="approvalOverviewEnabled" v-if="approvalProjectsEnabled" :access-token="accessToken" :active="active" @dirty-change="approvalProjectsDirty=$event" @session-expired="emit('session-expired')" />
    <section v-if="registerOpen && registerEnabled" class="content-panel" aria-label="选择登记工时的工作项"><p v-if="registrationDate" class="workspace-meta">登记日期：{{registrationDate}}</p><PersonalWork item-action="登记工时" v-if="registerProject" :server-unfinished-enabled="serverUnfinishedEnabled" :server-unfinished-plans-enabled="serverUnfinishedPlansEnabled" :public-number-enabled="publicNumberEnabled" :access-token="accessToken" :selection="registerProject" :enabled="true" :active="active" hide-heading overview @open="registerAssigned" @session-expired="emit('session-expired')" @scope-denied="registerProjectDenied" /><PersonalSearch :batch-project-validation-enabled="searchProjectValidationEnabled" ref="registerSearch" :access-token="accessToken" :active="active" :opening="opening" :project-filter-enabled="searchProjectEnabled" :batch-search-enabled="searchBatchEnabled" :project-choices-batch-enabled="searchProjectChoicesBatchEnabled" :project-choices-query-enabled="searchProjectChoicesQueryEnabled" fixed-kind="WORK_ITEM" @project-change="registerProject=$event" @open="registerItem" @session-expired="emit('session-expired')" /></section>
    <PersonalInlineTime v-if="inlineTarget" :access-token="accessToken" :project="inlineTarget.project" :work-item-id="inlineTarget.id" :registration-date="inlineTarget.date" :initial-edit="inlineTarget.edit" :change-retry-enabled="inlineChangeRetryEnabled" :period-lock-enabled="inlinePeriodLockEnabled" :activity-directory-enabled="inlineActivityDirectoryEnabled" @dirty-change="inlineDirty=$event" @saved="inlineSaved" @close="closeInline" @access-denied="inlineDenied" @scope-denied="inlineScopeDenied" />
    <section class="content-panel personal-list"><div class="portfolio-criteria"><div class="personal-time-week" role="group" aria-label="快捷日期"><button class="button button-secondary" type="button" :disabled="busy" @click="queryWeek(false)">本周</button><button class="button button-secondary" type="button" :disabled="busy" @click="queryWeek(true)">上周</button></div><label>开始日期<input v-model="from" aria-label="开始日期" type="date" :disabled="busy" /></label><label>结束日期<input v-model="to" aria-label="结束日期" type="date" :disabled="busy" /></label><label v-if="projectFilterEnabled">项目<select v-model="projectFilter" @change="metricProjectScope=false;includeDescendants=true;workItemFilter=null;itemFilterOpen=false" aria-label="工时项目筛选" :disabled="busy || choicesBusy" :title="projectChoicesEnabled ? '可访问项目' : '可选项目来自最近一次未按项目筛选的结果'"><option value="">全部项目</option><option v-if="projectFilter && !projectOptions.some(project=>project.key===projectFilter)" :value="projectFilter">已选项目（列表中暂不可用）</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{project.label}}</option></select></label><label v-if="hierarchyFilterEnabled && projectFilterEnabled && projectFilter" class="time-descendants"><input v-model="includeDescendants" aria-label="工时包含子项目" type="checkbox" :disabled="busy" @change="workItemFilter=null">包含子项目</label><label v-if="statusFilterEnabled">状态<select v-model="statusFilter" aria-label="工时状态筛选" :disabled="busy"><option value="all">全部状态</option><option value="active">有效</option><option value="voided">已作废</option></select></label><label v-if="approvalEnabled">审批<select v-model="approvalFilter" aria-label="审批状态筛选" :disabled="busy || approvalDirty"><option value="all">全部审批状态</option><option value="DRAFT">未提交</option><option value="SUBMITTED">待审批</option><option value="RETURNED">已退回</option><option value="APPROVED">已通过</option></select></label><label v-if="activityFilterEnabled">工作类型<input v-model="activityFilter" aria-label="工时类型筛选" maxlength="80" :disabled="busy" /></label><button v-if="registerEnabled && workItemFilterEnabled && searchProjectEnabled && projectFilter" class="button button-secondary" type="button" :disabled="busy" @click="chooseFilterItem">选择工作项</button><span v-if="workItemFilter" class="workspace-meta">工作项：{{workItemFilter.label}} <button type="button" class="record-title-button" :disabled="busy" @click="workItemFilter=null">清除</button></span><button class="button button-secondary" type="button" :disabled="busy || approvalDirty" @click="load()">查询</button><button class="button button-secondary" type="button" :disabled="busy || !filteredRows.length || incomplete || filters !== applied || approvalFilter !== 'all' && (approvalStatesLoading || approvalFilterIncomplete)" @click="exportCsv">导出工时</button></div>
      <label v-if="approvalEnabled && approvalFilter === 'all'" class="workspace-meta"><input v-model="exportApprovalStatus" type="checkbox" :disabled="busy"> 导出包含审批状态</label>
      <div v-if="itemFilterOpen && registerEnabled && workItemFilterEnabled && searchProjectEnabled && projectFilter" class="workspace-form" role="region" aria-label="选择工时工作项"><PersonalSearch :batch-project-validation-enabled="searchProjectValidationEnabled" ref="itemFilterSearch" :access-token="accessToken" :active="active" :opening="opening" :project-filter-enabled="true" :project-locked="true" :batch-search-enabled="searchBatchEnabled" :project-choices-batch-enabled="searchProjectChoicesBatchEnabled" fixed-kind="WORK_ITEM" @open="selectFilterItem" @session-expired="emit('session-expired')" /><button class="button button-secondary" type="button" @click="itemFilterOpen=false">取消选择</button></div>
      <p v-if="legacyMetricScope" class="workspace-meta">统计不计作废工时，当前明细可能包含作废记录。</p><button v-if="choicesCursor" class="button button-secondary" type="button" :disabled="choicesBusy" @click="loadProjectChoices(true)">加载更多项目</button><p v-if="choicesIncomplete" class="workspace-alert" role="status">项目列表可能不完整。</p><p v-if="choicesError" class="workspace-alert" role="status">{{choicesError}} <button class="button button-secondary" type="button" :disabled="choicesBusy" @click="loadProjectChoices(!!choicesCursor)">重试</button></p>
      <p v-if="busy" role="status">正在处理工时…</p><p v-if="notice" role="status">{{ notice }}</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="rows && filters !== applied" class="workspace-alert" role="status">筛选条件已修改，以下为上次查询结果。</p><p v-if="incomplete" class="workspace-alert" role="status"><template v-if="timeBatchCursor && !timeBatchIncomplete">还有项目未加载，当前结果不完整。</template><template v-else>部分项目未能查询或记录数量达到上限，当前结果可能不完整。</template><template v-if="projectFilterEnabled">可选择单个项目<template v-if="hierarchyFilterEnabled">并取消包含子项目</template>，或缩短日期范围后重试。</template></p><button v-if="timeBatchCursor" type="button" class="button button-secondary" :disabled="busy || opening || !canSwitchProject() || filters !== applied" @click="loadMoreTime">继续加载工时</button>
      <p v-if="rows" class="workspace-meta" aria-live="polite">{{ effectiveHours === null ? (approvalFilter !== 'all' ? '筛选结果不完整或数据异常，无法计算合计。' : '工时数据异常，无法计算合计。') : `${approvalFilter !== 'all' ? '筛选结果有效工时' : incomplete ? '已加载有效工时' : '有效工时'} ${effectiveHours} 小时` }}</p>
      <details v-if="dailySummary" class="daily-time"><summary>按日汇总</summary><p class="workspace-meta">按当前筛选结果统计有效工时（小时）。</p><p v-if="dailySummary.error" role="status">{{dailySummary.error}}</p><div v-else class="personal-table-wrap"><table class="personal-table" aria-label="每日有效工时"><thead><tr><th>日期</th><th>有效工时（小时）</th><th v-if="registerEnabled"><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="day in dailySummary.days" :key="day.date"><td>{{day.date}}</td><td>{{day.hours}}</td><td v-if="registerEnabled"><button type="button" class="button button-secondary" :aria-label="`登记 ${day.date} 工时`" :disabled="opening || busy || inlineDirty" @click="registerDay(day.date)">登记</button></td></tr></tbody></table></div></details>
      <p v-if="rows && !rows.length && !incomplete && filters === applied">当前筛选条件下没有工时记录。</p><p v-if="approvalFilter !== 'all' && approvalStatesLoading" role="status">正在核对审批状态…</p><p v-if="approvalFilter !== 'all' && !approvalStatesLoading && approvalFilterIncomplete" class="workspace-alert" role="status">部分审批状态不可用，筛选结果可能不完整。 <button type="button" class="button button-secondary" @click="refreshApprovalStates">重试</button></p><p v-if="approvalFilter !== 'all' && rows?.length && !approvalStatesLoading && !approvalFilterIncomplete && !filteredRows.length">当前审批状态下没有工时记录。</p>
      <div v-if="shownRows.length" class="personal-table-wrap"><table class="personal-table personal-time-table" aria-label="我的工时记录"><thead><tr><th>日期</th><th>项目</th><th>工作项</th><th>类型</th><th>工时（小时）</th><th>说明</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="row in shownRows" :key="JSON.stringify([row.project.project.tenantId.value, row.project.project.localId, row.entry.id])"><td>{{ row.entry.workDate }}</td><td><span class="personal-time-cell-text" :class="{ 'personal-time-project-disambiguated': timeProjectLabel(row) !== row.project.name }" :title="timeProjectLabel(row)">{{ timeProjectLabel(row) }}</span> <button v-if="incomplete && projectFilterEnabled" type="button" class="record-title-button" :aria-label="`仅查看 ${timeProjectLabel(row)} 的工时`" :disabled="busy || opening || inlineDirty || approvalDirty || approvalProjectsDirty || filters !== applied || !canSwitchProject()" @click="queryOnlyProject(row)">仅看此项目</button></td><td><span v-if="row.workItemCode" class="workspace-meta">{{row.workItemCode}} </span><button v-if="canOpen !== false" class="record-title-button personal-time-cell-text" type="button" :disabled="opening || inlineDirty || approvalDirty || approvalProjectsDirty" :title="typeof row.workItemTitle === 'string' && row.workItemTitle.trim() ? row.workItemTitle : row.entry.workItemId.value" :aria-label="`查看工作项 ${row.entry.workItemId.value}`" @click="openRow(row)">{{ typeof row.workItemTitle === 'string' && row.workItemTitle.trim() ? row.workItemTitle : '名称暂不可用' }}</button><span v-else class="personal-time-cell-text" :title="row.workItemTitle || row.entry.workItemId.value">{{ row.workItemTitle || '名称暂不可用' }}</span></td><td><span class="personal-time-cell-text" :title="row.entry.activity">{{ row.entry.activity }}</span></td><td>{{ row.entry.hours }}</td><td><span class="personal-time-cell-text" :title="row.entry.description">{{ row.entry.description || '—' }}</span></td><td>{{ row.entry.voided ? '已作废' : '有效' }}<span v-if="approvalEnabled && !row.entry.voided"> · {{approvalLabel(row)}}</span><template v-if="approvalEnabled && returnReason(row)"><details v-if="returnReason(row)!.length > 80" class="time-return-reason"><summary>退回原因：{{returnReason(row)!.slice(0,80)}}…</summary><p>{{returnReason(row)!.slice(80)}}</p></details><p v-else class="time-return-reason">退回原因：{{returnReason(row)}}</p></template></td><td><div class="personal-time-actions" v-if="canOpen !== false || approvalEnabled || repeatRegistrationEnabled"><button v-if="repeatRegistrationEnabled" class="button button-secondary" type="button" :disabled="opening || busy || approvalDirty || approvalProjectsDirty || inlineDirty" :aria-label="`为工作项 ${row.workItemTitle || row.workItemCode || row.entry.workItemId.value} 再次登记工时`" @click="registerAgain(row)">登记</button><button v-if="approvalEnabled && !row.entry.voided && Number.isInteger(row.entry.version)" class="button button-secondary" type="button" :disabled="opening || approvalDirty" :aria-label="`审批工时 ${row.entry.id}`" @click="approvalAutoOpen=false;approvalRow=row">审批</button><template v-if="canOpen !== false && canEdit && !row.entry.voided && Number.isInteger(row.entry.version)"><button class="button button-secondary" type="button" :disabled="opening || inlineDirty || approvalDirty || approvalProjectsDirty" :aria-label="`更正工时 ${row.entry.id}`" @click="openRow(row, 'correct')">更正</button><button class="button button-secondary" type="button" :disabled="opening || inlineDirty || approvalDirty || approvalProjectsDirty" :aria-label="`作废工时 ${row.entry.id}`" @click="openRow(row, 'void')">作废</button></template></div></td></tr></tbody></table></div><button v-if="shownRows.length < filteredRows.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
    </section>
    <section v-if="approvalRow" ref="approvalSection" tabindex="-1" class="content-panel" aria-label="工时审批详情"><TimeApproval :auto-open="approvalAutoOpen" :key="JSON.stringify([approvalRow.project.project.tenantId.value,approvalRow.project.project.localId,approvalRow.entry.id])" :access-token="accessToken" :tenant="approvalRow.project.project.tenantId.value" :project="approvalRow.project.project.localId" :entry-id="approvalRow.entry.id" :entry-version="approvalRow.entry.version ?? 0" :can-submit="true" :can-review="false" @dirty-change="approvalDirty=$event" @changed="refreshApprovalStates" @access-denied="approvalDenied" @session-expired="emit('session-expired')" /><button class="button button-secondary" type="button" :disabled="approvalDirty" @click="approvalRow=null">关闭审批</button></section>
  </section>
</template>

<style scoped>
.time-return-reason{margin:4px 0 0;max-width:320px;white-space:pre-wrap;overflow-wrap:anywhere;color:#7b5260}.time-return-reason p{margin:4px 0 0}

.portfolio-criteria label.time-descendants{flex:0 0 auto;flex-direction:row;align-items:center;gap:.4rem;white-space:nowrap}.portfolio-criteria label.time-descendants input{width:auto;min-width:0;margin:0;padding:0}
.personal-time-week { display: flex; flex-wrap: wrap; gap: .4rem; }
.personal-time-cell-text { display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; overflow-wrap: anywhere; }
.personal-time-cell-text.personal-time-project-disambiguated { display: block; overflow: visible; }
</style>
