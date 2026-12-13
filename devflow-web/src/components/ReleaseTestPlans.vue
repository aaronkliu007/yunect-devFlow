<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
import type {TestAssignment} from '../testAssignments'
type Plan={id:string;title:string;status:string;version:number}
type Summary={total:number;pending:number;blocked:number;passed:number;failed:number;skipped:number;cancelled:number;unknown:number}
const props=defineProps<{accessToken:string;selection:ProjectSelection;versionId:string;active:boolean;embedded?:boolean;initialPlanId?:string|null;navigationBlocked?:boolean}>()
const emit=defineEmits<{ 'open-execution':[entry:{caseId:string;executionId:string;planId:string}]; 'access-denied':[status:number] }>()
const plans=ref<Plan[]|null>(null),summaries=ref<Record<string,Summary>>({}),summaryFailures=ref<string[]>([]),summaryPending=ref<string[]>([]),options=ref<Plan[]>([]),cursor=ref<string|null>(null),selected=ref(''),busy=ref(false),error=ref(''),choosing=ref(false)
const searchTerm=ref(''),appliedTerm=ref(''),pickerError=ref('')
const allowed=computed(()=>!!props.selection.permissions?.includes('VIEW'))
const canManage=computed(()=>allowed.value && !!props.selection.permissions?.includes('MANAGE_TEST_CASES'))
const root=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`)
const path=computed(()=>`${root.value}/versions/${encodeURIComponent(props.versionId)}/test-plans`)
const statusLabel=(status:string)=>({DRAFT:'草稿',ACTIVE:'执行中',CLOSED:'已结束',CANCELLED:'已取消'} as Record<string,string>)[status] || '状态未知'
const detailNames=ref<Record<string,string>>({})
const detailPlan=ref<string|null>(null),detailRows=ref<TestAssignment[]|null>(null),detailCursor=ref<string|null>(null),detailBusy=ref(false),detailError=ref('')
let detailGeneration=0
let generation=0
function closeDetails(){detailGeneration++;detailPlan.value=null;detailRows.value=null;detailCursor.value=null;detailBusy.value=false;detailError.value='';detailNames.value={}}
function assigneeName(row:TestAssignment):string { const subject=row.assigneeSubject||'';if(!subject)return '执行人未知';if(row.assigneeIssuer==='https://devflow.local.invalid')return detailNames.value[subject]||'成员名称暂不可用';return /^[0-9a-f]{8}-[0-9a-f-]{27,}$/i.test(subject)?'成员名称暂不可用':subject }
function resultLabel(row:TestAssignment):string { if(row.status==='CANCELLED')return '已取消或交接'; if(row.status==='COMPLETED')return ({PASS:'通过',FAIL:'失败',SKIPPED:'跳过'} as Record<string,string>)[row.outcome??'']??'结果未知'; if(row.status==='PENDING')return row.outcome==='BLOCKED'?'阻塞':'待执行';return '状态未知' }
async function showDetails(id:string,more=false){
 if(!props.active||!allowed.value||detailBusy.value)return
 if(!more&&detailPlan.value===id){closeDetails();return}
 if(!more){closeDetails();detailPlan.value=id}
 const seq=detailGeneration,token=props.accessToken,base=root.value,cursor=more?detailCursor.value:null
 detailBusy.value=true;detailError.value=''
 try{const query=new URLSearchParams({limit:'50'});if(cursor)query.set('after',cursor);const page=await workflowRequest<{items:TestAssignment[];nextCursor:string|null}>(token,`${base}/test-cases/plans/${encodeURIComponent(id)}/assignments/page?${query}`)
  if(seq!==detailGeneration)return
  if(!page||!Array.isArray(page.items)||page.items.some(row=>!row.id||!row.title||!row.caseId)||page.nextCursor!==null&&(typeof page.nextCursor!=='string'||!page.nextCursor||page.nextCursor===cursor||!page.items.length))throw Error('invalid page')
  const previous=more?detailRows.value??[]:[];const ids=new Set(previous.map(row=>row.id));for(const row of page.items){if(ids.has(row.id))throw Error('duplicate page');ids.add(row.id)}
  const localIds=[...new Set(page.items.filter(row=>row.assigneeIssuer==='https://devflow.local.invalid'&&row.assigneeSubject).map(row=>row.assigneeSubject!))]
  let names:Record<string,string>={};if(localIds.length){try{names=await workflowRequest<Record<string,string>>(token,`${base}/members/local-names`,'POST',{ids:localIds})}catch(e){if(e instanceof WorkflowError&&[401,403].includes(e.status))throw e}}
  if(seq!==detailGeneration)return;detailNames.value={...detailNames.value,...names};detailRows.value=[...previous,...page.items];detailCursor.value=page.nextCursor
 }catch(e){if(seq!==detailGeneration)return;if(e instanceof WorkflowError&&[401,403].includes(e.status)){generation++;closeDetails();busy.value=false;plans.value=null;summaries.value={};summaryFailures.value=[];summaryPending.value=[];options.value=[];selected.value='';choosing.value=false;error.value=e.status===403?'无权查看测试执行':'登录已失效';emit('access-denied',e.status)}else detailError.value='执行明细暂不可用'}finally{if(seq===detailGeneration)detailBusy.value=false}
}
function retryDetails(id:string){if(detailRows.value)void showDetails(id,true);else {closeDetails();void showDetails(id)}}
function validSummary(s:Summary):boolean {
 if(!s || !['total','pending','blocked','passed','failed','skipped','cancelled','unknown'].every(k=>Number.isSafeInteger(s[k as keyof Summary])&&s[k as keyof Summary]>=0))return false
 const sum=s.pending+s.passed+s.failed+s.skipped+s.cancelled+s.unknown
 return Number.isSafeInteger(sum)&&sum===s.total&&s.blocked<=s.pending
}
async function load(){
 if(!props.active||!allowed.value)return
 closeDetails();const seq=++generation,token=props.accessToken,url=path.value,base=root.value
 busy.value=true;plans.value=null;summaries.value={};summaryFailures.value=[];summaryPending.value=[];error.value=''
 try{
  const items=await workflowRequest<Plan[]>(token,url)
  if(seq!==generation)return
  if(!Array.isArray(items)||items.some(p=>!p.id||!p.title)||new Set(items.map(p=>p.id)).size!==items.length)throw Error()
  plans.value=items;summaryPending.value=items.map(p=>p.id)
  if(props.initialPlanId && items.some(item=>item.id===props.initialPlanId))void showDetails(props.initialPlanId)
  for(const item of items)void loadSummary(item.id,seq,token,base)
 }catch(e){if(seq===generation){if(e instanceof WorkflowError&&[401,403].includes(e.status)){error.value=e.status===403?'无权查看测试执行':'登录已失效';emit('access-denied',e.status)}else error.value='测试计划暂不可用'}}finally{if(seq===generation)busy.value=false}
}
async function loadSummary(id:string,seq:number,token:string,base:string):Promise<void>{
 try{
  const result=await workflowRequest<Summary>(token,`${base}/test-cases/plans/${encodeURIComponent(id)}/execution-summary`)
  if(seq!==generation)return
  if(!validSummary(result))throw Error()
  summaries.value={...summaries.value,[id]:result}
 }catch(e){
  if(seq!==generation)return
  if(e instanceof WorkflowError&&[401,403].includes(e.status)){
   generation++;closeDetails();busy.value=false;plans.value=null;summaries.value={};summaryFailures.value=[];summaryPending.value=[];options.value=[];selected.value='';choosing.value=false
   error.value=e.status===403?'无权查看测试执行':'登录已失效';emit('access-denied',e.status)
  }else summaryFailures.value=[...summaryFailures.value,id]
 }finally{if(seq===generation)summaryPending.value=summaryPending.value.filter(value=>value!==id)}
}
async function choose(more=false){
 if(busy.value||!props.active||!canManage.value||(more&&(!cursor.value||searchTerm.value.trim()!==appliedTerm.value)))return
 const seq=generation,token=props.accessToken,term=more?appliedTerm.value:searchTerm.value.trim(),after=more?cursor.value:null
 if(!more){selected.value='';options.value=[];cursor.value=null;appliedTerm.value=term;choosing.value=true}
 busy.value=true;pickerError.value='';error.value=''
 try{const q=new URLSearchParams({limit:'100'});if(term)q.set('keyword',term);if(after)q.set('after',after)
  const page=await workflowRequest<{items:Plan[];nextCursor:string|null}>(token,`${root.value}/test-cases/plans/page?${q}`)
  if(seq!==generation)return
  if(!page||!Array.isArray(page.items)||page.items.some(p=>!p.id||!p.title)||page.nextCursor!==null&&(typeof page.nextCursor!=='string'||!page.nextCursor||page.nextCursor===after||!page.items.length))throw Error('invalid page')
  const previous=more?options.value:[],ids=new Set(previous.map(p=>p.id));for(const p of page.items){if(ids.has(p.id))throw Error('duplicate page');ids.add(p.id)}
  options.value=[...previous,...page.items];cursor.value=page.nextCursor
 }catch(e){if(seq===generation){if(e instanceof WorkflowError&&[401,403].includes(e.status)){options.value=[];plans.value=null;summaries.value={};selected.value='';choosing.value=false;error.value=e.status===403?'无权查看测试执行':'登录已失效';emit('access-denied',e.status)}else pickerError.value='测试计划列表暂不可用'}}finally{if(seq===generation)busy.value=false}
}
async function change(id:string,method:'PUT'|'DELETE'){if(!id||busy.value||!canManage.value||(method==='PUT'&&searchTerm.value.trim()!==appliedTerm.value))return;const seq=generation;busy.value=true;error.value='';try{await workflowRequest(props.accessToken,`${path.value}/${encodeURIComponent(id)}`,method);if(seq!==generation)return;selected.value='';choosing.value=false;busy.value=false;await load()}catch(e){if(seq===generation){if(e instanceof WorkflowError&&[401,403].includes(e.status)){plans.value=null;summaries.value={};options.value=[];choosing.value=false;emit('access-denied',e.status)}else error.value='关联未确认，请刷新后重试';busy.value=false}}}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.versionId,allowed.value,canManage.value],()=>{generation++;closeDetails();busy.value=false;plans.value=null;summaries.value={};summaryFailures.value=[];summaryPending.value=[];options.value=[];cursor.value=null;searchTerm.value='';appliedTerm.value='';pickerError.value='';selected.value='';choosing.value=false;error.value='';void load()},{immediate:true})
onBeforeUnmount(()=>{generation++;closeDetails()})
</script>
<template><div class="release-test-plans" aria-label="发布测试计划"><span v-if="!allowed">测试执行：无查看权限</span><template v-else><strong>测试计划</strong><span v-if="busy && !plans">正在加载…</span><span v-if="plans && !plans.length">未关联测试计划</span><ul v-if="plans?.length"><li v-for="plan in plans" :key="plan.id"><span>{{plan.title}} · {{statusLabel(plan.status)}}</span><template v-if="summaries[plan.id]"><span v-if="summaries[plan.id]!.total===0">尚未派发</span><span v-else>通过 {{summaries[plan.id]!.passed}} · 失败 {{summaries[plan.id]!.failed}} · 待执行 {{summaries[plan.id]!.pending}}（其中阻塞 {{summaries[plan.id]!.blocked}}） · 跳过 {{summaries[plan.id]!.skipped}} · 取消 {{summaries[plan.id]!.cancelled}} · 未知 {{summaries[plan.id]!.unknown}}</span></template><span v-else-if="summaryFailures.includes(plan.id)" role="status">执行统计暂不可用</span><span v-else-if="summaryPending.includes(plan.id)" role="status">正在加载统计…</span><button type="button" class="button button-secondary" :disabled="busy || detailBusy" :aria-label="`查看执行明细 ${plan.title}`" :aria-expanded="detailPlan===plan.id" @click="showDetails(plan.id)">{{detailPlan===plan.id?'收起明细':'执行明细'}}</button><button v-if="!embedded && canManage" type="button" class="button button-secondary" :disabled="busy" :aria-label="`移除测试计划 ${plan.title}`" @click="change(plan.id,'DELETE')">移除</button><div v-if="detailPlan===plan.id" class="plan-details"><p v-if="detailBusy && !detailRows" role="status">正在加载执行明细…</p><p v-if="detailRows && !detailRows.length">暂无执行待办。</p><div v-for="row in detailRows" :key="row.id" class="plan-detail-row"><span :title="row.title">{{row.title}}</span><span>第 {{row.caseVersion}} 版</span><span :title="assigneeName(row)">{{assigneeName(row)}}</span><span>{{resultLabel(row)}} <button v-if="row.executionId && !embedded" type="button" class="button button-secondary" :disabled="busy || detailBusy || navigationBlocked" :aria-label="`查看测试结果 ${row.title}`" @click="emit('open-execution',{caseId:row.caseId,executionId:row.executionId,planId:plan.id})">查看结果</button></span></div><p v-if="detailError" role="alert">{{detailError}} <button type="button" class="button button-secondary" :disabled="detailBusy" @click="retryDetails(plan.id)">重试</button></p><button v-if="detailCursor && !detailError" type="button" class="button button-secondary" :disabled="detailBusy" @click="showDetails(plan.id,true)">加载更多执行明细</button></div></li></ul><button v-if="summaryFailures.length" type="button" class="button button-secondary" :disabled="busy" @click="load">重新加载统计</button><button v-if="!embedded && canManage && !choosing" type="button" class="button button-secondary" :disabled="busy" @click="choose()">关联测试计划</button><div v-if="choosing && !embedded && canManage" class="plan-picker"><label><span class="sr-only">搜索测试计划</span><input v-model="searchTerm" aria-label="搜索测试计划" placeholder="搜索计划名称" maxlength="120" :disabled="busy" @keyup.enter="choose()" /></label><button type="button" class="button button-secondary" :disabled="busy" @click="choose()">搜索计划</button><span v-if="pickerError" role="alert">{{pickerError}} <button type="button" class="button button-secondary" :disabled="busy" @click="choose()">重试搜索计划</button></span><span v-if="!busy && !pickerError && options.length===0" role="status">没有匹配的测试计划。</span><label>选择测试计划 <select v-model="selected" :disabled="busy || searchTerm.trim()!==appliedTerm"><option value="">请选择</option><option v-for="plan in options.filter(p=>!plans?.some(link=>link.id===p.id))" :key="plan.id" :value="plan.id">{{plan.title}}</option></select></label><button v-if="cursor" type="button" class="button button-secondary" :disabled="busy || searchTerm.trim()!==appliedTerm" @click="choose(true)">加载更多</button><button type="button" class="button button-primary" :disabled="busy||!selected||searchTerm.trim()!==appliedTerm" @click="change(selected,'PUT')">关联</button><button type="button" class="button button-secondary" :disabled="busy" @click="choosing=false">取消</button></div><span v-if="error" role="alert">{{error}} <button type="button" class="button button-secondary" :disabled="busy" @click="load">重试</button></span></template></div></template>
<style scoped>.release-test-plans{display:flex;flex:1 0 100%;align-items:center;gap:8px 16px;flex-wrap:wrap;padding:8px 0;border-top:1px solid #e8edf3;font-size:13px}.release-test-plans ul{flex-basis:100%;list-style:none;margin:0;padding:0}.release-test-plans li,.plan-picker{display:flex;align-items:center;gap:12px;flex-wrap:wrap;padding:4px 0}.release-test-plans select{min-width:200px;max-width:100%}.plan-details{flex-basis:100%;min-width:0}.plan-detail-row{display:grid;grid-template-columns:minmax(160px,2fr) minmax(70px,.5fr) minmax(120px,1fr) minmax(70px,.5fr);gap:12px;padding:7px 0;border-top:1px solid #e8edf3}.plan-detail-row span{min-width:0;overflow-wrap:anywhere}@media(max-width:900px){.plan-detail-row{grid-template-columns:repeat(2,minmax(0,1fr))}}</style>
