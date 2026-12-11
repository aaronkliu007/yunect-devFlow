<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { ProjectSelection } from '../types'
import { useObjectNumbers } from '../useObjectNumbers'

type Case={id:string;version:number;title:string;steps:string;expected:string;requirementId:string|null;requirementVersion:number|null}
const props=defineProps<{accessToken:string;selection:ProjectSelection;requirement:{id:string;version:number};blocked?:boolean;publicNumberEnabled?:boolean}>()
const emit=defineEmits<{linked:[];'access-denied':[status:number]}>()
const query=ref(''),applied=ref(''),items=ref<Case[]|null>(null),cursor=ref<string|null>(null),busy=ref(false),message=ref('')
let generation=0, seen=new Set<string>()
const {numbers,unavailable:numbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>(items.value??[]).map(item=>item.id),resource:'test-cases',denied:status=>{generation++;items.value=null;cursor.value=null;busy.value=false;emit('access-denied',status)}})
const root=()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
function valid(item:Case):boolean{return !!item && typeof item.id==='string' && !!item.id && Number.isSafeInteger(item.version) && item.version>0 && typeof item.title==='string' && typeof item.steps==='string' && typeof item.expected==='string' && (item.requirementId===null || typeof item.requirementId==='string')}
function denied(error:unknown):boolean{if(error instanceof WorkflowError && [401,403].includes(error.status)){generation++;items.value=null;cursor.value=null;busy.value=false;emit('access-denied',error.status);return true}return false}
async function search(more=false):Promise<void>{
 if(busy.value||props.blocked||(more&&!cursor.value))return
 const seq=generation,token=props.accessToken,after=more?cursor.value:null,term=more?applied.value:query.value.trim()
 busy.value=true;message.value='';if(!more){items.value=null;cursor.value=null;seen=new Set();applied.value=term}
 try{const params=new URLSearchParams({keyword:term,limit:'20'});if(after)params.set('after',after)
  const page=await workflowRequest<{items:Case[];nextCursor:string|null}>(token,`${root()}/test-cases/page?${params}`)
  if(seq!==generation)return
  if(!Array.isArray(page.items)||!page.items.every(valid)||(page.nextCursor!==null && (typeof page.nextCursor!=='string'||!page.nextCursor||seen.has(page.nextCursor)||!page.items.length)))throw Error('invalid page')
  const previous=more?items.value??[]:[],ids=new Set(previous.map(row=>row.id));if(page.items.some(row=>ids.has(row.id)) || new Set(page.items.map(row=>row.id)).size!==page.items.length)throw Error('duplicate case')
  items.value=[...previous,...page.items];cursor.value=page.nextCursor;if(cursor.value)seen.add(cursor.value)
 }catch(error){if(seq!==generation)return;if(!denied(error))message.value='用例列表暂不可用，请重新搜索。'}finally{if(seq===generation)busy.value=false}
}
async function link(item:Case):Promise<void>{
 if(busy.value||props.blocked||item.requirementId!==null)return
 const seq=generation,token=props.accessToken,base=root(),requirement={...props.requirement};busy.value=true;message.value=''
 let submitted=false
 try{const latest=await workflowRequest<Case>(token,`${base}/test-cases/${encodeURIComponent(item.id)}`);if(seq!==generation)return
  if(!valid(latest)||latest.id!==item.id)throw Error('invalid case')
  if(latest.requirementId!==null){items.value=null;cursor.value=null;message.value='该用例已关联其他需求或当前需求，请重新搜索核对。';return}
  if(latest.version!==item.version){items.value=null;cursor.value=null;message.value='用例已变化，请重新搜索核对。';return}
  submitted=true
  const saved=await workflowRequest<Case>(token,`${base}/test-cases/${encodeURIComponent(item.id)}`,'PUT',{expectedVersion:latest.version,title:latest.title,steps:latest.steps,expected:latest.expected,requirementId:requirement.id,requirementVersion:requirement.version})
  if(seq!==generation)return
  if(!valid(saved)||saved.id!==item.id||saved.requirementId!==requirement.id||saved.requirementVersion!==requirement.version)throw Error('unexpected response')
  items.value=null;cursor.value=null;message.value='已关联测试用例。';emit('linked')
 }catch(error){if(seq!==generation)return;if(denied(error))return;items.value=null;cursor.value=null;message.value=error instanceof WorkflowError && error.status===409?'用例已变化，请重新搜索核对。':submitted?'关联结果未确认，请重新搜索核对用例。':'用例暂不可用，请重新搜索。'}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.accessToken,props.selection.tenant,props.selection.project,props.requirement.id,props.requirement.version],()=>{generation++;items.value=null;cursor.value=null;busy.value=false;message.value='';query.value='';applied.value='';seen=new Set()})
onBeforeUnmount(()=>{generation++})
defineExpose({canClose:()=>!busy.value})
</script>
<template><div class="existing-cases"><div class="existing-cases-search"><label>搜索用例 <input v-model="query" maxlength="120" placeholder="用例标题或编号" :disabled="busy || blocked" @keydown.enter.prevent="search()"></label><button type="button" class="button button-secondary" :disabled="busy || blocked" @click="search()">搜索用例</button></div><p v-if="busy" role="status">正在处理…</p><p v-if="message" role="status">{{message}}</p><p v-if="numbersUnavailable" class="workspace-meta" role="status">部分用例编号暂不可用。</p><p v-if="items?.some(item=>item.requirementId===null)" class="workspace-meta">关联会生成用例新版本，已有测试计划仍使用原版本。</p><p v-if="items && !items.length">没有找到测试用例。</p><ul v-if="items?.length" class="requirement-linked-list"><li v-for="item in items" :key="item.id"><span :title="item.title"><span v-if="numbers[item.id]" class="workspace-meta">CASE-{{String(numbers[item.id]).padStart(5,'0')}} </span>{{item.title}}</span><span>第 {{item.version}} 版</span><button v-if="item.requirementId===null" type="button" class="button button-secondary" :disabled="busy || blocked" :aria-label="`关联 ${item.title}`" @click="link(item)">关联</button><span v-else class="workspace-meta">已关联需求</span><details class="case-preview"><summary>查看用例内容</summary><div><strong>测试步骤</strong><p>{{item.steps}}</p><strong>预期结果</strong><p>{{item.expected}}</p></div></details></li></ul><button v-if="cursor" type="button" class="button button-secondary" :disabled="busy || blocked || query.trim()!==applied" @click="search(true)">加载更多</button></div></template>
<style scoped>.existing-cases{padding:12px 0;min-width:0}.existing-cases-search{display:flex;gap:8px;align-items:end;flex-wrap:wrap}.existing-cases-search label{display:flex;flex-direction:column;gap:4px}.existing-cases li span:first-child{overflow-wrap:anywhere}.case-preview{flex-basis:100%;min-width:0;font-size:.875rem}.case-preview summary{cursor:pointer;color:var(--brand-600,#1f6feb)}.case-preview p{white-space:pre-wrap;overflow-wrap:anywhere;margin:.3rem 0 .7rem}</style>
