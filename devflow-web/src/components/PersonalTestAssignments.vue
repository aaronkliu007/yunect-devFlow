<script setup lang="ts">
import { FlaskConical, RefreshCw, CheckCheck } from '@lucide/vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import type { PersonalTestOpen, TestAssignment } from '../testAssignments'
import { matchesPersonalKeyword } from '../personalListFilters'
import { addCalendarDays, beijingDate, validDueDate } from '../planDates'
import PersonalTestExecutions from './PersonalTestExecutions.vue'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean; executionsEnabled?:boolean; executionsPagingEnabled?:boolean; executionsResultFilterEnabled?:boolean; executionsKeywordFilterEnabled?:boolean; defectLinksEnabled?:boolean; batchesEnabled?:boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [entry: PersonalTestOpen]; 'open-execution':[entry:{project:{tenant:string;project:string;name:string};caseId:string;executionId:string;openDefects?:boolean}] }>()
type Result = { items: { project: { project: { tenantId: {value:string}; localId:string }; name:string }; assignment:TestAssignment;caseNumber?:number|null }[]; incomplete:boolean }
const executionHistory=ref<InstanceType<typeof PersonalTestExecutions>|null>(null)
const entries=ref<PersonalTestOpen[] | null>(null);const nextBatch=ref<string|null>(null);let seenBatches=new Set<string>(); const visibleLimit=ref(50); const loading=ref(false); const incomplete=ref(false); const error=ref(''); let generation=0
const autoLoading=ref(false),autoNotice=ref('');let autoEpoch=0
const statusFilter=ref<'all'|'ready'|'blocked'|'unknown'>('all');const deadlineFilter=ref<'all'|'overdue'|'today'|'upcoming'|'unscheduled'|'unknown'|'invalid'>('all');const clock=ref(Date.now());let timer:ReturnType<typeof setInterval>|undefined
const projectFilter=ref(''),planFilter=ref(''),keyword=ref('');const numberFilterIncomplete=computed(()=>/^(?:CASE-)?\d+$/i.test(keyword.value.trim()) && (entries.value??[]).some(entry=>!Number.isSafeInteger(entry.caseNumber)||(entry.caseNumber??0)<1));const sortOrder=ref<'original'|'focus'>('original')
const projectKey=(entry:PersonalTestOpen):string=>JSON.stringify([entry.project.tenant,entry.project.project])
const projectOptions=computed(()=>{const options=new Map<string,PersonalTestOpen['project']>();for(const entry of entries.value ?? [])options.set(projectKey(entry),entry.project);const counts=new Map<string,number>();for(const project of options.values())counts.set(project.name,(counts.get(project.name) ?? 0)+1);return [...options.entries()].map(([key,project])=>({key,label:(counts.get(project.name) ?? 0)>1?`${project.name} · ${project.tenant}/${project.project}`:project.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))})
const projectLabels=computed(()=>new Map(projectOptions.value.map(option=>[option.key,option.label])))
function projectLabel(entry:PersonalTestOpen):string{return projectLabels.value.get(projectKey(entry)) ?? entry.project.name}
const planKey=(entry:PersonalTestOpen):string=>JSON.stringify([entry.project.tenant,entry.project.project,entry.assignment.planId])
const planOptions=computed(()=>{const options=new Map<string,string>();for(const entry of entries.value ?? [])if(entry.assignment.planId && entry.assignment.planTitle)options.set(planKey(entry),entry.assignment.planTitle);const counts=new Map<string,number>();for(const title of options.values())counts.set(title,(counts.get(title) ?? 0)+1);return [...options.entries()].map(([key,title])=>{const [tenant,project]=JSON.parse(key) as string[];return {key,label:(counts.get(title) ?? 0)>1?`${title} · ${tenant}/${project}`:title}}).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))})
function planLabel(entry:PersonalTestOpen):string{if(entry.assignment.planId===null)return '单独分派';if(!entry.assignment.planId || !entry.assignment.planTitle)return '来源未提供';return planOptions.value.find(option=>option.key===planKey(entry))?.label ?? entry.assignment.planTitle}
function updateClock():void{clock.value=Date.now()}
onMounted(()=>{timer=setInterval(updateClock,60000);document.addEventListener('visibilitychange',updateClock)})
onBeforeUnmount(()=>{autoEpoch++;generation++;if(timer)clearInterval(timer);document.removeEventListener('visibilitychange',updateClock)})
const today=computed(()=>beijingDate(clock.value))
function validDate(value:unknown):value is string{return typeof value==='string' && validDueDate(value)}
function deadline(entry:PersonalTestOpen):'overdue'|'today'|'upcoming'|'unscheduled'|'unknown'|'invalid'|'none'{const value=entry.assignment.dueDate;if(value===undefined)return 'unknown';if(value===null)return 'unscheduled';if(!validDate(value))return 'invalid';if(workStatus(entry)==='unknown')return 'none';if(value<today.value)return 'overdue';if(value===today.value)return 'today';return value<=addCalendarDays(today.value,7)?'upcoming':'none'}
function workStatus(entry:PersonalTestOpen):'ready'|'blocked'|'unknown'{if(entry.assignment.status!=='PENDING')return 'unknown';const outcome=entry.assignment.outcome;if(outcome===null||outcome===undefined)return entry.assignment.executionId?'unknown':'ready';return outcome==='BLOCKED'?'blocked':'unknown'}
const uncertainDeadline=computed(()=>['overdue','today','upcoming'].includes(deadlineFilter.value) && (entries.value ?? []).some(entry=>workStatus(entry)==='unknown' && validDate(entry.assignment.dueDate)))
function focusRank(entry:PersonalTestOpen):number{if(workStatus(entry)==='unknown')return 5;const due=deadline(entry);return due==='overdue'?0:due==='today'?1:workStatus(entry)==='blocked'?2:validDate(entry.assignment.dueDate)?3:4}
function focusCompare(a:PersonalTestOpen,b:PersonalTestOpen):number{const rank=focusRank(a)-focusRank(b);if(rank)return rank;if(focusRank(a)===5)return 0;const left=a.assignment.dueDate,right=b.assignment.dueDate;if(validDate(left)&&validDate(right))return left.localeCompare(right);if(validDate(left))return -1;if(validDate(right))return 1;return 0}
const filtered=computed(()=>{const query=keyword.value.trim().toLocaleLowerCase();const result=(entries.value ?? []).filter(entry=>(statusFilter.value==='all' || workStatus(entry)===statusFilter.value) && (deadlineFilter.value==='all' || deadline(entry)===deadlineFilter.value) && (!projectFilter.value || projectKey(entry)===projectFilter.value) && (!planFilter.value || (planFilter.value==='standalone' ? entry.assignment.planId===null : planKey(entry)===planFilter.value)) && matchesPersonalKeyword(entry.assignment.title,query,entry.caseNumber ? `CASE-${String(entry.caseNumber).padStart(5,'0')}` : undefined));if(sortOrder.value==='focus')result.sort(focusCompare);return result});const shown=computed(()=>filtered.value.slice(0,visibleLimit.value))
watch([statusFilter,deadlineFilter,projectFilter,planFilter,keyword,sortOrder],()=>{visibleLimit.value=50})
async function validateEntries(rows:PersonalTestOpen[],token:string,current:number):Promise<{rows:PersonalTestOpen[];denied:boolean}|null>{
  const denied=new Set<string>();const projects=[...new Map(rows.map(row=>[projectKey(row),{tenant:row.project.tenant,project:row.project.project}])).values()]
  for(let start=0;start<projects.length;start+=100){const part=projects.slice(start,start+100);const validation=await workflowRequest<{denied:{tenant:string;project:string}[]}>(token,'/api/v1/my/test-assignments/batches/validate','POST',{projects:part});if(generation!==current)return null;if(!validation||!Array.isArray(validation.denied)||validation.denied.some(key=>!part.some(project=>project.tenant===key.tenant&&project.project===key.project)))throw Error('invalid validation');validation.denied.forEach(key=>denied.add(JSON.stringify([key.tenant,key.project])))}
  return {rows:rows.filter(row=>!denied.has(projectKey(row))),denied:denied.size>0}
}
async function load(more=false): Promise<void> {
  if (!props.active || !props.accessToken || loading.value || (more && (!props.batchesEnabled || !nextBatch.value))) return
  const current=++generation,token=props.accessToken,cursor=more?nextBatch.value:null,previous=more?entries.value??[]:[]
  if(!more){visibleLimit.value=50;entries.value=null;incomplete.value=false;nextBatch.value=null;seenBatches=new Set()}
  loading.value=true;error.value='';let fetching=true
  try {
    const path=props.batchesEnabled?`/api/v1/my/test-assignments/batches${cursor?`?cursor=${encodeURIComponent(cursor)}`:''}`:'/api/v1/my/test-assignments'
    const result=await workflowRequest<Result & {nextCursor?:string|null}>(token,path);fetching=false;if(generation!==current)return
    if(!result||!Array.isArray(result.items)||typeof result.incomplete!=='boolean')throw Error('invalid assignment batch')
    const next=props.batchesEnabled?result.nextCursor:null
    if(props.batchesEnabled && next!==null && (typeof next!=='string'||!next||next===cursor||seenBatches.has(next)))throw Error('invalid assignment cursor')
    const incoming=result.items.map(row=>({project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},assignment:row.assignment,caseNumber:row.caseNumber}))
    if(incoming.some(row=>!row.project.tenant||!row.project.project||!row.assignment?.id))throw Error('invalid assignment')
    const merged=[...previous],keys=new Set(previous.map(row=>JSON.stringify([row.project.tenant,row.project.project,row.assignment.id])))
    for(const row of incoming){const key=JSON.stringify([row.project.tenant,row.project.project,row.assignment.id]);if(!keys.has(key)){keys.add(key);merged.push(row)}}
    const checked=props.batchesEnabled?await validateEntries(merged,token,current):{rows:merged,denied:false}
    if(generation!==current||!checked)return;entries.value=checked.rows;incomplete.value=incomplete.value||result.incomplete||checked.denied;nextBatch.value=next??null;if(next)seenBatches.add(next)
  } catch(cause) {
    if(generation!==current)return
    const retryable=more && fetching && cause instanceof WorkflowError && (cause.status===0 || cause.status>=500)
    if(retryable){
      entries.value=null
      try {const checked=await validateEntries(previous,token,current);if(generation!==current||!checked)return;entries.value=checked.rows;incomplete.value=incomplete.value||checked.denied;error.value='加载中断，已保留有权限的结果，可继续加载。';return}
      catch(validationError){cause=validationError}
    }
    if(generation===current){entries.value=null;nextBatch.value=null;incomplete.value=true;if(cause instanceof WorkflowError && cause.status===401)emit('session-expired');else error.value='测试待办暂不可用，请刷新重试。'}
  }
  finally { if(generation===current)loading.value=false }
}
function stopAutoLoad(notice=true):void {autoEpoch++;autoLoading.value=false;autoNotice.value=notice?'已停止，可继续加载。':''}
async function loadAll():Promise<void> {
  if(autoLoading.value || loading.value || !nextBatch.value || !props.active)return
  const epoch=++autoEpoch;autoLoading.value=true;autoNotice.value='';error.value='';let count=0
  try {
    while(epoch===autoEpoch && props.active && nextBatch.value && !error.value && count<100){await load(true);count++}
    if(epoch===autoEpoch && nextBatch.value && count===100)autoNotice.value='已加载 100 批，可继续加载。'
  } finally {if(epoch===autoEpoch)autoLoading.value=false}
}
async function loadInitial():Promise<void> {
  if(loading.value || autoLoading.value)return
  autoNotice.value='';const initialEpoch=autoEpoch;await load()
  if(initialEpoch!==autoEpoch || !props.active || !props.batchesEnabled || !entries.value || entries.value.length || !nextBatch.value || error.value)return
  const epoch=++autoEpoch;autoLoading.value=true;let count=0
  try {
    while(epoch===autoEpoch && props.active && entries.value?.length===0 && nextBatch.value && !error.value && count<5){await load(true);count++}
    if(epoch===autoEpoch && entries.value?.length===0 && nextBatch.value && count===5)autoNotice.value='已查找部分项目，可继续加载。'
  } finally {if(epoch===autoEpoch)autoLoading.value=false}
}
function invalidateProject(tenant:string, project:string):void { stopAutoLoad(false);executionHistory.value?.invalidateProject(tenant,project); generation++; loading.value=false; entries.value=entries.value?.filter(x=>x.project.tenant!==tenant || x.project.project!==project) ?? null; incomplete.value=true }
defineExpose({ load, invalidateProject })
watch(()=>[props.active,props.accessToken],()=>{ stopAutoLoad(false);generation++; entries.value=null; nextBatch.value=null;seenBatches=new Set(); error.value=''; loading.value=false; if (props.active && props.accessToken) void loadInitial() },{immediate:true})
watch(()=>props.accessToken,()=>{projectFilter.value='';planFilter.value='';keyword.value='';deadlineFilter.value='all';statusFilter.value='all';sortOrder.value='original'})
</script>
<template>
  <section class="content-panel personal-list" aria-label="我的测试待办">
    <div class="section-heading"><h2><FlaskConical :size="18" aria-hidden="true" />我的测试待办</h2><button class="button button-secondary" type="button" :disabled="loading || autoLoading" @click="loadInitial()" aria-label="刷新" title="刷新" data-refresh><RefreshCw :size="15" aria-hidden="true" /></button></div>
    <p v-if="loading" role="status">正在汇总测试待办…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目或测试待办未能汇总，当前结果可能不完整。</p>
    <p class="queue-clear" v-if="entries && !entries.length && !incomplete && !nextBatch"><CheckCheck :size="18" aria-hidden="true" />暂无待执行的测试。</p>
    <div v-if="entries?.length" class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="测试项目筛选"><option value="">全部项目</option><option v-if="projectFilter && !projectOptions.some(project=>project.key===projectFilter)" :value="projectFilter">该项目当前没有测试待办</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{ project.label }}</option></select></label><label>测试计划<select v-model="planFilter" aria-label="测试计划筛选"><option value="">全部计划</option><option value="standalone">单独分派</option><option v-if="planFilter && planFilter!=='standalone' && !planOptions.some(option=>option.key===planFilter)" :value="planFilter">该计划当前没有待办</option><option v-for="option in planOptions" :key="option.key" :value="option.key">{{ option.label }}</option></select></label><label>状态<select v-model="statusFilter" aria-label="测试状态筛选"><option value="all">全部状态</option><option value="ready">待执行</option><option value="blocked">已阻塞</option><option value="unknown">状态异常</option></select></label><label>完成日期<select v-model="deadlineFilter" aria-label="测试完成日期筛选"><option value="all">全部日期</option><option value="overdue">已逾期</option><option value="today">今天到期</option><option value="upcoming">未来七天</option><option value="unscheduled">未设置日期</option><option value="unknown">日期未知</option><option value="invalid">日期无效</option></select></label><label>排序<select v-model="sortOrder" aria-label="测试待办排序"><option value="original">默认顺序</option><option value="focus">建议优先处理</option></select></label><label>标题或编号<input v-model="keyword" aria-label="搜索测试用例" maxlength="120" placeholder="搜索测试用例" /></label><button v-if="projectFilter || planFilter || statusFilter!=='all' || deadlineFilter!=='all' || sortOrder!=='original' || keyword" class="button button-secondary" type="button" aria-label="清除测试筛选" @click="projectFilter='';planFilter='';statusFilter='all';deadlineFilter='all';sortOrder='original';keyword=''">清除筛选</button></div>
    <p v-if="sortOrder==='focus'" class="workspace-meta">排序依据：逾期、今天到期、已阻塞及计划完成日期；状态异常置后（按北京时间）。</p>
    <p v-if="uncertainDeadline" class="workspace-alert" role="status">部分测试状态异常，无法判断是否逾期或到期。</p><p v-if="numberFilterIncomplete" class="workspace-alert" role="status">部分用例编号暂不可用，编号筛选结果可能不完整。</p><p v-if="entries?.length && !filtered.length && !numberFilterIncomplete && !uncertainDeadline">{{nextBatch ? '已加载的项目中没有符合条件的测试待办。' : '没有符合条件的测试待办。'}}</p>
    <div v-if="shown.length" class="personal-table-wrap"><table class="personal-table portfolio-table personal-title-navigation" aria-label="待执行测试"><thead><tr><th scope="col">用例</th><th scope="col">项目</th><th scope="col">版本</th><th scope="col">状态</th><th scope="col">计划完成</th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.assignment.id])"><td><span v-if="entry.caseNumber" class="workspace-meta">CASE-{{String(entry.caseNumber).padStart(5,'0')}}</span> <button type="button" class="record-title-button" :disabled="opening" :title="entry.assignment.title" :aria-label="`处理测试 ${entry.assignment.title}`" @click="emit('open',entry)">{{ entry.assignment.title }}</button><small class="workspace-meta" :title="planLabel(entry)"> · {{ planLabel(entry) }}</small><span v-if="workStatus(entry)==='blocked'" class="personal-block-reason" :title="typeof entry.assignment.blockReason==='string' && entry.assignment.blockReason.trim() ? entry.assignment.blockReason : '阻塞原因暂不可用'">{{ typeof entry.assignment.blockReason==='string' && entry.assignment.blockReason.trim() ? entry.assignment.blockReason : '阻塞原因暂不可用' }}</span></td><td :title="projectLabel(entry)">{{ projectLabel(entry) }}</td><td>第 {{ entry.assignment.caseVersion }} 版</td><td><span class="personal-status">{{ workStatus(entry)==='blocked' ? '已阻塞' : workStatus(entry)==='ready' ? '待执行' : '状态异常' }}</span></td><td><span>{{ deadline(entry)==='unknown' ? '日期未知' : deadline(entry)==='invalid' ? '日期无效' : entry.assignment.dueDate || '—' }}</span><span v-if="deadline(entry)==='overdue'" class="deadline-hint overdue" title="按北京时间判断">已逾期</span><span v-else-if="deadline(entry)==='today'" class="deadline-hint" title="按北京时间判断">今天到期</span></td></tr></tbody></table></div>
    <span v-if="nextBatch" class="workspace-meta" role="status">还有项目未加载。</span><button v-if="nextBatch" class="button button-secondary" type="button" :disabled="loading || opening || autoLoading" @click="load(true)">加载更多项目测试待办</button>
    <button v-if="nextBatch && !autoLoading" class="button button-secondary" type="button" :disabled="loading || opening" @click="loadAll">加载全部项目</button><button v-if="autoLoading" class="button button-secondary" type="button" @click="stopAutoLoad()">停止加载</button><span v-if="autoNotice" class="workspace-meta" role="status">{{ autoNotice }}</span>
    <button v-if="shown.length < filtered.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
    <PersonalTestExecutions :defect-links-enabled="defectLinksEnabled" v-if="executionsEnabled" ref="executionHistory" :paging-enabled="executionsPagingEnabled" :result-filter-enabled="executionsResultFilterEnabled" :keyword-filter-enabled="executionsKeywordFilterEnabled" :access-token="accessToken" :active="active" :opening="opening" @open="emit('open-execution',$event)" @session-expired="emit('session-expired')" />
  </section>
</template>
