<script setup lang="ts">
import { ScanLine, RefreshCw, CheckCheck } from '@lucide/vue'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import {usePersonalListFilters} from '../personalListFilters'
import {compareRequestTime,requestTime} from '../reviewTimes'
import type { PersonalTestReviewOpen, TestReview, TestReviewDisposition } from '../testReviews'
import type { SearchOpen } from './PersonalSearch.vue'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean; resultsEnabled?:boolean; dispositionEnabled?:boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [entry: PersonalTestReviewOpen]; 'open-result':[entry:SearchOpen] }>()
const mode=ref<'pending'|'results'>('pending')
const expandedNotes=ref<Set<string>>(new Set())
function reviewKey(entry:PersonalTestReviewOpen):string{return JSON.stringify([entry.project.tenant,entry.project.project,entry.review.id])}
function toggleNote(entry:PersonalTestReviewOpen):void{const key=reviewKey(entry),next=new Set(expandedNotes.value);if(next.has(key))next.delete(key);else next.add(key);expandedNotes.value=next}
type Result = { items: { project: { project: { tenantId: {value:string}; localId:string }; name:string }; review:TestReview;caseNumber?:number|null;disposition?:TestReviewDisposition|null }[]; incomplete:boolean }
const entries=ref<PersonalTestReviewOpen[] | null>(null); const visibleLimit=ref(50); const {project:projectFilter,keyword,projects,filtered,clear,projectLabel}=usePersonalListFilters(entries,entry=>entry.review.title,entry=>entry.caseNumber ? `CASE-${String(entry.caseNumber).padStart(5,'0')}` : undefined);const numberFilterIncomplete=computed(()=>/^(?:CASE-)?\d+$/i.test(keyword.value.trim()) && (entries.value??[]).some(entry=>!Number.isSafeInteger(entry.caseNumber)||(entry.caseNumber??0)<1));const sortOrder=ref<'oldest'|'newest'>('oldest');const shown=computed(()=>[...visibleByHandling.value].sort((a,b)=>compareRequestTime(mode.value==='results'?a.review.completedAt:a.review.createdAt,mode.value==='results'?b.review.completedAt:b.review.createdAt,sortOrder.value)).slice(0,visibleLimit.value));watch([projectFilter,keyword,sortOrder],()=>{visibleLimit.value=50}); const loading=ref(false); const incomplete=ref(false); const error=ref(''); let generation=0
const localIssuer='https://devflow.local.invalid',uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const handlingFilter=ref<'open'|'handled'|'all'>('open'),handlingBusy=ref(false),handlingError=ref(''),handlingNotice=ref('')
type HandlingRequest={entry:PersonalTestReviewOpen;requestId:string;expectedRevision:number;handled:boolean}
const pendingHandling=ref<HandlingRequest|null>(null)
const validDisposition=(entry:PersonalTestReviewOpen):boolean=>!!entry.disposition && entry.disposition.reviewId===entry.review.id && Number.isSafeInteger(entry.disposition.revision) && entry.disposition.revision>=0 && typeof entry.disposition.handled==='boolean'
const visibleByHandling=computed(()=>filtered.value.filter(entry=>mode.value!=='results' || !props.dispositionEnabled || handlingFilter.value==='all' || !validDisposition(entry) || entry.disposition!.handled===(handlingFilter.value==='handled')))
function warnHandling(event:BeforeUnloadEvent):void{event.preventDefault();event.returnValue=true}
watch(()=>handlingBusy.value || !!pendingHandling.value,dirty=>{if(dirty)window.addEventListener('beforeunload',warnHandling);else window.removeEventListener('beforeunload',warnHandling)},{flush:'sync',immediate:true})
onBeforeUnmount(()=>window.removeEventListener('beforeunload',warnHandling))
const reviewerNames=ref<Record<string,Record<string,string>>>({}),reviewerStates=ref<Record<string,'loading'|'ready'|'error'>>({})
const projectKey=(entry:PersonalTestReviewOpen)=>JSON.stringify([entry.project.tenant,entry.project.project])
function reviewerLabel(entry:PersonalTestReviewOpen):string{const {review}=entry;if(!review.reviewerSubject)return '成员未知';if(review.reviewerIssuer!==localIssuer)return review.reviewerSubject;const key=projectKey(entry);return reviewerNames.value[key]?.[review.reviewerSubject] || (reviewerStates.value[key]==='loading'?'名称加载中':reviewerStates.value[key]==='error'?'名称暂不可用':'成员不可用')}
watch(()=>[props.active,props.accessToken,mode.value,JSON.stringify(shown.value.map(entry=>[entry.project.tenant,entry.project.project,entry.review.reviewerIssuer,entry.review.reviewerSubject]))],async(_value,_previous,onCleanup)=>{
 let current=true;onCleanup(()=>{current=false});reviewerNames.value={};reviewerStates.value={};if(!props.active || !props.accessToken || mode.value!=='results')return
 const groups=new Map<string,{project:PersonalTestReviewOpen['project'];ids:Set<string>}>()
 for(const entry of shown.value){const subject=entry.review.reviewerSubject;if(entry.review.reviewerIssuer!==localIssuer || typeof subject!=='string' || !uuid.test(subject))continue;const key=projectKey(entry);if(!groups.has(key))groups.set(key,{project:entry.project,ids:new Set()});groups.get(key)!.ids.add(subject)}
 reviewerStates.value=Object.fromEntries([...groups.keys()].map(key=>[key,'loading']))
 const token=props.accessToken,signature=JSON.stringify(shown.value.map(entry=>[entry.project.tenant,entry.project.project,entry.review.reviewerIssuer,entry.review.reviewerSubject]));const valid=()=>current && props.active && props.accessToken===token && mode.value==='results' && signature===JSON.stringify(shown.value.map(entry=>[entry.project.tenant,entry.project.project,entry.review.reviewerIssuer,entry.review.reviewerSubject]))
 const queue=[...groups];let next=0
 async function resolveGroups():Promise<void>{while(valid() && next<queue.length){const [key,group]=queue[next++]!;const ids=[...group.ids],names:Record<string,string>={}
  try{for(let i=0;i<ids.length;i+=100){const part=await workflowRequest<Record<string,string>>(token,`/api/v1/tenants/${encodeURIComponent(group.project.tenant)}/projects/${encodeURIComponent(group.project.project)}/members/local-names`,'POST',{ids:ids.slice(i,i+100)});if(!valid())return;if(!part || Array.isArray(part) || typeof part!=='object' || Object.values(part).some(value=>typeof value!=='string'))throw new Error('invalid names');Object.assign(names,part)}if(valid()){reviewerNames.value={...reviewerNames.value,[key]:names};reviewerStates.value={...reviewerStates.value,[key]:'ready'}}}
  catch(cause){if(!valid())return;if(cause instanceof WorkflowError && cause.status===401){generation++;pendingHandling.value=null;handlingBusy.value=false;entries.value=null;loading.value=false;emit('session-expired');return}if(cause instanceof WorkflowError && cause.status===403){invalidateProject(group.project.tenant,group.project.project);return}reviewerStates.value={...reviewerStates.value,[key]:'error'}}
 }}
 await Promise.all(Array.from({length:Math.min(4,queue.length)},()=>resolveGroups()))
})
async function load(): Promise<void> {
  if (!props.active || !props.accessToken || handlingBusy.value || pendingHandling.value) return
  const current=++generation,token=props.accessToken,requestedMode=mode.value;const valid=()=>generation===current && props.active && props.accessToken===token && mode.value===requestedMode; visibleLimit.value=50; loading.value=true; error.value=''; entries.value=null; incomplete.value=false; expandedNotes.value=new Set()
  try { const result=await workflowRequest<Result>(token,requestedMode==='results'?'/api/v1/my/test-reviews/requested-results':'/api/v1/my/test-reviews'); if (valid()) { entries.value=result.items.map(row=>({project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},review:row.review,caseNumber:row.caseNumber,disposition:row.disposition})); incomplete.value=result.incomplete } }
  catch (cause) { if (valid()) { if (cause instanceof WorkflowError && cause.status===401) emit('session-expired'); else error.value=cause instanceof Error ? cause.message : '测试评审暂不可用。' } }
  finally { if (valid()) loading.value=false }
}
function invalidateProject(tenant:string, project:string):void {
  generation++;loading.value=false
  if(pendingHandling.value){
    if(pendingHandling.value.entry.project.tenant===tenant && pendingHandling.value.entry.project.project===project){pendingHandling.value=null;handlingError.value='评审结果不可用或项目权限已变化。'}
    else handlingError.value='处理结果尚未确认，请重试或刷新核对。'
    handlingBusy.value=false
  }
  entries.value=entries.value?.filter(x=>x.project.tenant!==tenant || x.project.project!==project) ?? null;incomplete.value=true
}
async function changeHandling(entry:PersonalTestReviewOpen, handled:boolean):Promise<void> {
  if(handlingBusy.value || !props.active || !props.accessToken || mode.value!=='results')return
  if(!pendingHandling.value){if(!validDisposition(entry))return;pendingHandling.value={entry,requestId:crypto.randomUUID(),expectedRevision:entry.disposition!.revision,handled}}
  const request=pendingHandling.value,token=props.accessToken,current=generation
  const valid=()=>props.active && props.accessToken===token && generation===current && pendingHandling.value?.requestId===request.requestId
  handlingBusy.value=true;handlingError.value='';handlingNotice.value=''
  try {
    const result=await workflowRequest<TestReviewDisposition>(token,`/api/v1/tenants/${encodeURIComponent(request.entry.project.tenant)}/projects/${encodeURIComponent(request.entry.project.project)}/test-cases/reviews/mine/${encodeURIComponent(request.entry.review.id)}/disposition`,'POST',{requestId:request.requestId,expectedRevision:request.expectedRevision,handled:request.handled})
    if(!valid())return
    if(result.reviewId!==request.entry.review.id || result.revision!==request.expectedRevision+1 || result.handled!==request.handled)throw new Error('invalid receipt')
    entries.value=entries.value?.map(item=>reviewKey(item)===reviewKey(request.entry)?{...item,disposition:result}:item) ?? null
    pendingHandling.value=null;handlingNotice.value=request.handled?'已标记为处理完成。':'已重新打开。'
  } catch(cause) {
    if(!valid())return
    if(cause instanceof WorkflowError && cause.status===401){pendingHandling.value=null;entries.value=null;emit('session-expired')}
    else if(cause instanceof WorkflowError && cause.status===403){invalidateProject(request.entry.project.tenant,request.entry.project.project)}
    else if(cause instanceof WorkflowError && (cause.status===409 || cause.status===400)){pendingHandling.value=null;handlingBusy.value=false;handlingError.value='状态已变化，正在刷新，请核对后重试。';void load()}
    else handlingError.value='处理结果尚未确认，请重试或刷新核对。'
  } finally {if(props.accessToken===token && generation===current)handlingBusy.value=false}
}
function reconcileHandling():void{pendingHandling.value=null;handlingError.value='原请求可能仍在处理中，请稍后再次刷新核对。';void load()}
defineExpose({ load, invalidateProject, canSwitchProject:()=>!handlingBusy.value && !pendingHandling.value })
watch(()=>[props.active,props.accessToken],()=>{ generation++; pendingHandling.value=null;handlingBusy.value=false;handlingError.value='';handlingNotice.value=''; entries.value=null; error.value=''; loading.value=false; incomplete.value=false; if (props.active && props.accessToken) void load() },{immediate:true})
watch(()=>props.accessToken,()=>{clear();sortOrder.value='oldest';mode.value='pending'})
watch(mode,()=>{clear();sortOrder.value=mode.value==='results'?'newest':'oldest';void load()})
watch(()=>props.resultsEnabled,enabled=>{if(!enabled)mode.value='pending'})
function openResult(entry:PersonalTestReviewOpen):void{emit('open-result',{id:entry.review.caseId,version:entry.review.caseVersion,title:entry.review.title,type:'TEST_CASE',status:null,project:entry.project})}
</script>
<template>
  <section class="content-panel personal-list" aria-label="我的测试评审">
    <div class="section-heading"><h2><ScanLine :size="18" aria-hidden="true" />我的测试评审</h2><button class="button button-secondary" type="button" :disabled="loading || handlingBusy || !!pendingHandling" @click="load" aria-label="刷新" title="刷新" data-refresh><RefreshCw :size="15" aria-hidden="true" /></button></div>
    <div v-if="resultsEnabled" class="overview-work-filter" role="group" aria-label="测试评审范围"><button type="button" class="button button-secondary" :disabled="handlingBusy || !!pendingHandling" :aria-pressed="mode==='pending'" @click="mode='pending'">待我评审</button><button type="button" class="button button-secondary" :disabled="handlingBusy || !!pendingHandling" :aria-pressed="mode==='results'" @click="mode='results'">我发起的结果</button></div>
    <p v-if="handlingError" class="workspace-alert" role="alert">{{handlingError}} <button v-if="pendingHandling" type="button" :disabled="handlingBusy" @click="changeHandling(pendingHandling.entry,pendingHandling.handled)">重试</button> <button v-if="pendingHandling" type="button" :disabled="handlingBusy" @click="reconcileHandling">刷新核对</button></p><p v-if="handlingNotice" role="status">{{handlingNotice}}</p><p v-if="loading" role="status">正在汇总测试评审…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目或测试评审未能汇总，当前结果可能不完整。</p>
    <p class="queue-clear" v-if="entries && !entries.length && !incomplete"><CheckCheck :size="18" aria-hidden="true" />{{mode==='pending' ? '暂无待处理的评审。' : '暂无已完成的评审结果。'}}</p>
    <div v-if="entries?.length" class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="测试评审项目筛选"><option value="">全部项目</option><option v-if="projectFilter && !projects.some(item=>item.id===projectFilter)" :value="projectFilter">该项目当前没有评审</option><option v-for="item in projects" :key="item.id" :value="item.id">{{item.label}}</option></select></label><label>标题或编号<input v-model="keyword" aria-label="搜索测试评审" maxlength="120" placeholder="搜索测试用例" /></label><label v-if="mode==='results' && dispositionEnabled">处理状态<select v-model="handlingFilter" aria-label="评审处理状态"><option value="open">待处理</option><option value="handled">已处理</option><option value="all">全部</option></select></label><label>排序<select v-model="sortOrder" aria-label="测试评审排序"><option value="oldest">{{mode==='pending' ? '最早发起' : '最早完成'}}</option><option value="newest">{{mode==='pending' ? '最近发起' : '最近完成'}}</option></select></label><button v-if="projectFilter || keyword" class="button button-secondary" type="button" aria-label="清除测试评审筛选" @click="clear">清除筛选</button></div><p v-if="numberFilterIncomplete" class="workspace-alert" role="status">部分用例编号暂不可用，编号筛选结果可能不完整。</p><p v-if="entries?.length && !visibleByHandling.length && !numberFilterIncomplete">没有符合条件的测试评审。</p><div v-if="shown.length" class="personal-table-wrap"><table class="personal-table portfolio-table personal-title-navigation" :class="{'personal-review-results':mode==='results','has-disposition':mode==='results' && dispositionEnabled}" :aria-label="mode==='pending' ? '待处理评审' : '我发起的评审结果'"><thead><tr><th scope="col">用例</th><th scope="col">项目</th><th scope="col">版本</th><th v-if="mode==='results'" scope="col">评审人</th><th scope="col">{{mode==='pending' ? '评审状态' : '评审结论'}}</th><th v-if="mode==='results'" scope="col">说明</th><th scope="col">{{mode==='pending' ? '发起时间' : '完成时间'}}</th><th v-if="mode==='results' && dispositionEnabled" scope="col">处理状态</th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.review.id])"><td><span v-if="entry.caseNumber" class="workspace-meta">CASE-{{String(entry.caseNumber).padStart(5,'0')}}</span> <button type="button" class="record-title-button" :disabled="opening" :title="entry.review.title" :aria-label="`${mode==='pending' ? '处理评审' : '查看评审用例'} ${entry.review.title}`" @click="mode==='pending' ? emit('open',entry) : openResult(entry)">{{ entry.review.title }}</button></td><td :title="projectLabel(entry)">{{ projectLabel(entry) }}</td><td>第 {{ entry.review.caseVersion }} 版</td><td v-if="mode==='results'" class="personal-review-person" :title="reviewerLabel(entry)">{{reviewerLabel(entry)}}</td><td>{{mode==='pending' ? '待评审' : entry.review.decision==='APPROVED' ? '通过' : entry.review.decision==='CHANGES_REQUESTED' ? '需要修改' : '结论未知'}}</td><td v-if="mode==='results'" class="personal-review-note" :title="entry.review.notes || ''"><span :class="{expanded:expandedNotes.has(reviewKey(entry))}">{{entry.review.notes || '—'}}</span><button v-if="(entry.review.notes?.length || 0)>35 || (entry.review.notes || '').includes('\n')" type="button" class="record-title-button" :aria-expanded="expandedNotes.has(reviewKey(entry))" :aria-label="`${expandedNotes.has(reviewKey(entry)) ? '收起' : '展开'} ${entry.review.title} 的评审说明`" @click="toggleNote(entry)">{{expandedNotes.has(reviewKey(entry)) ? '收起' : '展开'}}</button></td><td>{{requestTime(mode==='results'?entry.review.completedAt:entry.review.createdAt)}}</td><td v-if="mode==='results' && dispositionEnabled"><template v-if="validDisposition(entry)">{{entry.disposition!.handled?'已处理':'待处理'}} <button type="button" class="record-title-button" :disabled="handlingBusy || !!pendingHandling" :aria-label="`${entry.disposition!.handled?'重新打开':'标记已处理'} ${entry.review.title}`" @click="changeHandling(entry,!entry.disposition!.handled)">{{entry.disposition!.handled?'重新打开':'标记已处理'}}</button></template><span v-else>状态暂不可用</span></td></tr></tbody></table></div>
    <button v-if="entries && shown.length < visibleByHandling.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
  </section>
</template>
