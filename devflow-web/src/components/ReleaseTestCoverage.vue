<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'

type Requirement={id:string;version:number;title?:string}
type Summary={currentVersion:number;olderVersion:number;newerVersion:number;unknownVersion:number}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;requirements:Requirement[]|null;canOpen?:boolean;navigationBlocked?:boolean}>()
const emit=defineEmits<{ 'access-denied':[status:number];retry:[];open:[item:{id:string;version:number;title:string}] }>()
const result=ref<{covered:number;unknown:number;total:number;available:number}|null>(null),message=ref(''),busy=ref(false)
const uncovered=ref<Requirement[]>([]),expanded=ref(false),limit=ref(30)
let generation=0
let values:Summary[]=[]

async function loadBatch():Promise<void>{
 const seq=generation,token=props.accessToken,items=props.requirements
 const current=()=>seq===generation&&props.active&&token===props.accessToken
 if(busy.value||!props.active||!token)return
 if(!items || items.some(item=>!item.id||!Number.isSafeInteger(item.version)||item.version<1)){message.value='用例覆盖暂不可用';return}
 if(!items.length||values.length>=items.length)return
 busy.value=true;message.value='正在检查用例覆盖…'
 const start=values.length,end=Math.min(start+20,items.length),batch:Summary[]=new Array(end-start)
 let index=start
 const root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
 async function worker():Promise<void>{
  while(current()){
   const position=index++
   if(position>=end)return
   const item=items![position]!
   const value=await workflowRequest<Summary>(token,`${root}/requirements/${encodeURIComponent(item.id)}/test-cases/summary?version=${item.version}`)
   if(!current())return
   if(!value || ![value.currentVersion,value.olderVersion,value.newerVersion,value.unknownVersion].every(n=>Number.isSafeInteger(n)&&n>=0) || value.newerVersion>0)throw new Error('invalid or changed coverage')
   batch[position-start]=value
  }
 }
 try{
  await Promise.all(Array.from({length:Math.min(4,end-start)},worker))
  if(!current())return
  values=values.concat(batch)
  uncovered.value=items.slice(0,values.length).filter((_,i)=>values[i]!.currentVersion===0&&values[i]!.unknownVersion===0)
  result.value={covered:values.filter(value=>value.currentVersion>0).length,unknown:values.filter(value=>value.currentVersion===0&&value.unknownVersion>0).length,total:values.length,available:items.length};message.value=''
 }catch(error){
  if(!current())return
  generation++;values=[];uncovered.value=[];expanded.value=false;result.value=null;busy.value=false
  if(error instanceof WorkflowError && [401,403].includes(error.status)){message.value='';emit('access-denied',error.status)}
  else message.value='用例覆盖暂不可用'
 }finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.requirements],()=>{generation++;values=[];uncovered.value=[];expanded.value=false;limit.value=30;result.value=null;message.value='';busy.value=false;void loadBatch()},{immediate:true})
onBeforeUnmount(()=>{generation++})
</script>
<template><div class="coverage-facts" aria-label="关联需求测试用例覆盖"><template v-if="result"><span v-if="result.total<result.available">已检查 {{result.total}}/{{result.available}} 项需求</span><span>当前版本有用例 {{result.covered}}/{{result.total}} 项需求</span><button v-if="canOpen && uncovered.length" type="button" class="coverage-filter" :aria-expanded="expanded" @click="expanded=!expanded">无当前版本用例 {{uncovered.length}} 项</button><span v-else>无当前版本用例 {{result.total-result.covered-result.unknown}} 项</span><span v-if="result.unknown">用例版本待核对 {{result.unknown}} 项需求</span><button v-if="result.total<result.available && !busy" type="button" class="button button-secondary" @click="loadBatch">继续检查剩余 {{result.available-result.total}} 项</button><ul v-if="canOpen && expanded" class="requirement-linked-list coverage-list"><li v-for="item in uncovered.slice(0,limit)" :key="item.id"><button v-if="item.title" type="button" class="record-title-button" :aria-label="`打开需求 ${item.title}`" :disabled="navigationBlocked" @click="emit('open',{id:item.id,version:item.version,title:item.title})">{{item.title}}</button><span v-else>需求名称暂不可用</span><span>第 {{item.version}} 版</span></li></ul><button v-if="canOpen && expanded && uncovered.length>limit" type="button" class="button button-secondary" @click="limit+=30">显示更多</button></template><span v-if="message" role="status">{{message}}</span><button v-if="message==='用例覆盖暂不可用'" type="button" class="button button-secondary" @click="emit('retry')">重新检查用例覆盖</button></div></template>
<style scoped>
.coverage-facts{display:flex;flex:1 0 100%;align-items:center;flex-wrap:wrap;gap:8px 16px;min-width:0;padding:8px 0;border-top:1px solid #e8edf3;color:#536781;font-size:13px}
.coverage-facts:empty{display:none}
.coverage-filter{padding:0;border:0;background:none;color:#286be5;font:inherit;cursor:pointer}.coverage-filter:hover{text-decoration:underline}.coverage-filter:focus-visible{outline:2px solid #286be5;outline-offset:3px}.coverage-list{flex-basis:100%;min-width:0}
</style>
