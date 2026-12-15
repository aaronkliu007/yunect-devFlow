<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {recoveryIdentity} from '../recoveryIdentity'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Requirement={id:string;version:number;title?:string}
type Evidence={plannedCases:number;pending:number;blocked:number;passed:number;failed:number;skipped:number;cancelled:number;unknown:number}
type Assignment={id:string;planId:string;planTitle:string;caseId:string;caseVersion:number;caseTitle:string;assigneeIssuer:string;assigneeSubject:string;status:string;executionId:string|null;result:string|null;notes?:string|null}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;versionId:string;requirements:Requirement[];navigationBlocked?:boolean;inlineReview?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number];open:[item:{id:string;version:number;title:string}];'open-execution':[entry:{caseId:string;executionId:string;planId:string}];'open-case':[entry:{caseId:string;caseVersion:number;planId:string}];'open-assignment':[entry:{assignmentId:string;planId:string}]}>()
const rows=ref<{requirement:Requirement;evidence:Evidence}[]>([]),busy=ref(false),started=ref(false),error=ref('')
const detail=ref<Requirement|null>(null),detailRows=ref<Assignment[]|null>(null),detailCursor=ref<string|null>(null),detailBusy=ref(false),detailError=ref(''),names=ref<Record<string,string>>({})
const identity=computed(()=>recoveryIdentity(props.accessToken))
function mine(row:Assignment):boolean {return row.status==='PENDING' && state(row)!=='状态未知' && !!identity.value && identity.value.issuer===row.assigneeIssuer && identity.value.subject===row.assigneeSubject && !!props.selection.permissions?.includes('EXECUTE_TESTS')}
let generation=0
let detailGeneration=0
function closeDetail(){detailGeneration++;detail.value=null;detailRows.value=null;detailCursor.value=null;detailBusy.value=false;detailError.value='';names.value={}}
function reset(){generation++;closeDetail();rows.value=[];busy.value=false;started.value=false;error.value=''}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.versionId,props.requirements],reset,{immediate:true})
onBeforeUnmount(reset)
function person(row:Assignment):string {if(row.assigneeIssuer==='https://devflow.local.invalid')return names.value[row.assigneeSubject]||'成员名称暂不可用';return /^[0-9a-f]{8}-[0-9a-f-]{27,}$/i.test(row.assigneeSubject)?'成员名称暂不可用':row.assigneeSubject||'执行人未知'}
function state(row:Assignment):string {if(row.status==='CANCELLED')return '已取消';if(row.status==='PENDING')return row.result==='BLOCKED'?'阻塞':row.executionId===null&&row.result===null?'待执行':'状态未知';if(row.status==='COMPLETED')return ({PASS:'通过',FAIL:'失败',SKIPPED:'跳过'} as Record<string,string>)[row.result??'']??'结果未知';return '状态未知'}
async function showDetail(requirement:Requirement,more=false){
 if(!props.active||detailBusy.value)return
 if(!more&&detail.value?.id===requirement.id){closeDetail();return}
 if(!more){closeDetail();detail.value=requirement}
 const seq=detailGeneration,token=props.accessToken,after=more?detailCursor.value:null,root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
 detailBusy.value=true;detailError.value=''
 try{const query=new URLSearchParams({requirementVersion:String(requirement.version),limit:'50'});if(after)query.set('after',after)
  const page=await workflowRequest<{items:Assignment[];nextCursor:string|null}>(token,`${root}/versions/${encodeURIComponent(props.versionId)}/requirements/${encodeURIComponent(requirement.id)}/test-evidence/assignments?${query}`)
  if(seq!==detailGeneration)return
  if(!page||!Array.isArray(page.items)||page.items.some(item=>!item.id||!item.planId||!item.caseId||!item.caseTitle||!item.planTitle||!item.assigneeIssuer||!item.assigneeSubject||(item.notes!=null && typeof item.notes!=='string')||!Number.isSafeInteger(item.caseVersion)||item.caseVersion<1)||page.nextCursor!==null&&(typeof page.nextCursor!=='string'||!page.nextCursor||page.nextCursor===after||!page.items.length))throw Error('invalid page')
  const previous=more?detailRows.value??[]:[],ids=new Set(previous.map(item=>item.id));for(const item of page.items){if(ids.has(item.id))throw Error('duplicate assignment');ids.add(item.id)}
  const localIds=[...new Set(page.items.filter(item=>item.assigneeIssuer==='https://devflow.local.invalid').map(item=>item.assigneeSubject))];let found:Record<string,string>={}
  if(localIds.length)try{found=await workflowRequest<Record<string,string>>(token,`${root}/members/local-names`,'POST',{ids:localIds})}catch(cause){if(cause instanceof WorkflowError&&[401,403].includes(cause.status))throw cause}
  if(seq!==detailGeneration)return;names.value={...names.value,...found};detailRows.value=[...previous,...page.items];detailCursor.value=page.nextCursor
 }catch(cause){if(seq!==detailGeneration)return;if(cause instanceof WorkflowError&&[401,403].includes(cause.status)){reset();emit('access-denied',cause.status)}else detailError.value='执行明细暂不可用，请重试。'}finally{if(seq===detailGeneration)detailBusy.value=false}
}
function retryDetail(requirement:Requirement){if(detailRows.value)void showDetail(requirement,true);else{closeDetail();void showDetail(requirement)}}
async function load(){
 if(busy.value||!props.active||!props.accessToken||rows.value.length>=props.requirements.length)return
 const seq=generation,token=props.accessToken,start=rows.value.length,end=Math.min(start+20,props.requirements.length),result=new Array<{requirement:Requirement;evidence:Evidence}>(end-start)
 const root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/versions/${encodeURIComponent(props.versionId)}`
 let position=start;busy.value=true;started.value=true;error.value=''
 async function worker(){while(seq===generation){const i=position++;if(i>=end)return;const requirement=props.requirements[i];if(!requirement?.id||!Number.isSafeInteger(requirement.version)||requirement.version<1)throw Error('invalid requirement')
  const evidence=await workflowRequest<Evidence>(token,`${root}/requirements/${encodeURIComponent(requirement.id)}/test-evidence?requirementVersion=${requirement.version}`)
  if(seq!==generation)return
  if(!evidence||!(['plannedCases','pending','blocked','passed','failed','skipped','cancelled','unknown'] as const).every(key=>Number.isSafeInteger(evidence[key])&&evidence[key]>=0)||evidence.blocked>evidence.pending)throw Error('invalid evidence')
  result[i-start]={requirement,evidence}
 }}
 try{await Promise.all(Array.from({length:Math.min(4,end-start)},worker));if(seq===generation)rows.value.push(...result)}
 catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&[401,403].includes(cause.status)){reset();emit('access-denied',cause.status)}else {generation++;busy.value=false;error.value='需求测试执行暂不可用，请重试。'}}
 finally{if(seq===generation)busy.value=false}
}
</script>
<template><section class="evidence" aria-label="需求的版本测试执行">
 <button type="button" class="button button-secondary" :disabled="busy || !requirements.length || (started && rows.length===requirements.length)" @click="load">{{started ? '继续核对测试执行' : '核对需求测试执行'}}</button>
 <span v-if="busy" role="status">正在核对…</span><span v-else-if="started">已核对 {{rows.length}} / {{requirements.length}} 项需求</span><span v-if="error" role="alert">{{error}}</span>
 <p v-if="started" class="workspace-meta">只统计关联本版本的草稿、执行中及已结束计划中对应需求版本的用例和执行待办；多次派发分别计数，数据为实时读取。</p>
 <ul v-if="rows.length" class="requirement-linked-list"><li v-for="row in rows" :key="row.requirement.id"><button v-if="row.requirement.title && !inlineReview" type="button" class="record-title-button" :disabled="navigationBlocked" @click="emit('open',{id:row.requirement.id,version:row.requirement.version,title:row.requirement.title})">{{row.requirement.title}}</button><span v-else-if="!inlineReview">需求名称暂不可用</span><span>第 {{row.requirement.version}} 版 · 计划用例 {{row.evidence.plannedCases}} · 待执行 {{row.evidence.pending}}<template v-if="row.evidence.blocked">（阻塞 {{row.evidence.blocked}}）</template> · 通过 {{row.evidence.passed}} · 失败 {{row.evidence.failed}} · 跳过 {{row.evidence.skipped}} · 取消 {{row.evidence.cancelled}}<template v-if="row.evidence.unknown"> · 未知 {{row.evidence.unknown}}</template></span><button type="button" class="button button-secondary" :disabled="detailBusy" :aria-label="`查看测试执行 ${row.requirement.title || '需求'}`" :aria-expanded="detail?.id===row.requirement.id" @click="showDetail(row.requirement)">{{detail?.id===row.requirement.id?'收起执行':'执行明细'}}</button><div v-if="detail?.id===row.requirement.id" class="evidence-detail"><span v-if="detailBusy && !detailRows" role="status">正在加载执行明细…</span><span v-if="detailRows && !detailRows.length">暂无执行待办。</span><div v-for="item in detailRows" :key="item.id" class="evidence-detail-row"><span>{{item.planTitle}}</span><span><span v-if="inlineReview">{{item.caseTitle}}</span><button v-else type="button" class="record-title-button" :disabled="navigationBlocked || detailBusy" :aria-label="`查看用例 ${item.caseTitle}`" @click="emit('open-case',{caseId:item.caseId,caseVersion:item.caseVersion,planId:item.planId})">{{item.caseTitle}}</button> · 第 {{item.caseVersion}} 版</span><span>{{person(item)}}</span><div>{{state(item)}} <details v-if="item.executionId && item.notes?.trim()" class="execution-notes"><summary>执行说明</summary><p>{{item.notes}}</p></details> <button v-if="!inlineReview && mine(item)" type="button" class="button button-secondary" :disabled="navigationBlocked || detailBusy" :aria-label="`处理我的测试 ${item.caseTitle}`" @click="emit('open-assignment',{assignmentId:item.id,planId:item.planId})">处理测试</button> <button v-if="!inlineReview && item.executionId" type="button" class="button button-secondary" :disabled="navigationBlocked || detailBusy" :aria-label="`查看测试结果 ${item.caseTitle}`" @click="emit('open-execution',{caseId:item.caseId,executionId:item.executionId,planId:item.planId})">查看结果</button></div></div><span v-if="detailError" role="alert">{{detailError}} <button type="button" class="button button-secondary" :disabled="detailBusy" @click="retryDetail(row.requirement)">重试</button></span><button v-if="detailCursor && !detailError" type="button" class="button button-secondary" :disabled="detailBusy" @click="showDetail(row.requirement,true)">加载更多执行明细</button></div></li></ul>
 </section></template>
<style scoped>.evidence{flex-basis:100%;display:flex;align-items:center;gap:8px 16px;flex-wrap:wrap;min-width:0}.evidence p,.evidence ul{flex-basis:100%;margin:0}.evidence-detail{flex-basis:100%;width:100%}.evidence-detail-row{display:grid;grid-template-columns:1fr 2fr 1fr 1fr;gap:12px;padding:6px 0;border-top:1px solid #e8edf3}.execution-notes summary{cursor:pointer;color:var(--link-color,#2563ad)}.execution-notes p{white-space:pre-wrap;overflow-wrap:anywhere}.evidence-detail-row span{min-width:0;overflow-wrap:anywhere}</style>
