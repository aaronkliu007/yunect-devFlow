<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import {useObjectNumbers} from '../useObjectNumbers'
import type {ProjectSelection} from '../types'
type Requirement={id:string;version:number;title?:string}
type Summary={requirementVersion:number;lifecycle:{status:string;acceptedRequirementVersion:number|null;acceptanceOutdated:boolean}}
type Counts={accepted:number;pending:number;stale:number;rejected:number;unknown:number}
type Group=keyof Counts
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;requirements:Requirement[]|null;canOpen?:boolean;publicNumberEnabled?:boolean;navigationBlocked?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number];open:[item:{id:string;version:number;title:string}]}>()
const counts=ref<Counts|null>(null),groups=ref<Record<Group,Requirement[]>|null>(null),selected=ref<Group|null>(null),limit=ref(30),busy=ref(false),error=ref('');let generation=0
const {numbers,unavailable}=useObjectNumbers({enabled:()=>props.active && !!props.canOpen && !!props.publicNumberEnabled && !!selected.value,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>selected.value && groups.value ? groups.value[selected.value].slice(0,limit.value).map(item=>item.id) : [],resource:'requirements',denied:status=>{generation++;counts.value=null;groups.value=null;selected.value=null;busy.value=false;error.value='';emit('access-denied',status)}})
const labels:Record<Group,string>={accepted:'已验收',pending:'待验收或处理中',stale:'需重新验收',rejected:'验收未通过',unknown:'验收状态待核对'}
function select(group:Group):void{selected.value=selected.value===group?null:group;limit.value=30}
async function load():Promise<void>{
 const seq=++generation,token=props.accessToken,items=props.requirements;counts.value=null;groups.value=null;selected.value=null;busy.value=false;error.value=''
 if(!props.active||!token)return
 if(!items||items.some(item=>!item.id||!Number.isSafeInteger(item.version)||item.version<1)){error.value='需求验收状态暂不可用';return}
 const result:Counts={accepted:0,pending:0,stale:0,rejected:0,unknown:0},found:Record<Group,Requirement[]>={accepted:[],pending:[],stale:[],rejected:[],unknown:[]};busy.value=true
 const add=(key:Group,item:Requirement)=>{result[key]++;found[key].push(item)}
 try{const root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
  for(let start=0;start<items.length;start+=100){
   const group=items.slice(start,start+100),query=new URLSearchParams();group.forEach(item=>query.append('ids',item.id))
   const values=await workflowRequest<Record<string,Summary>>(token,`${root}/requirements/lifecycle/batch?${query}`);if(seq!==generation)return
   if(!values||typeof values!=='object'||Array.isArray(values))throw Error('invalid summaries')
   for(const item of group){const value=values[item.id],life=value?.lifecycle
    if(value?.requirementVersion!==item.version||!life||typeof life.acceptanceOutdated!=='boolean'){add('unknown',item);continue}
    if(life.status==='ACCEPTED'){
     if(!Number.isSafeInteger(life.acceptedRequirementVersion)||!life.acceptedRequirementVersion||life.acceptedRequirementVersion<1){add('unknown',item);continue}
     if(life.acceptanceOutdated || life.acceptedRequirementVersion!==item.version)add('stale',item);else add('accepted',item)
    }else if(life.acceptanceOutdated)add('unknown',item)
    else if(life.status==='REJECTED')add('rejected',item)
    else if(['PLANNED','IN_PROGRESS','READY_FOR_ACCEPTANCE'].includes(life.status))add('pending',item)
    else add('unknown',item)
   }
  }
  if(seq===generation){counts.value=result;groups.value=found}
 }catch(cause){if(seq!==generation)return;counts.value=null;if(cause instanceof WorkflowError&&[401,403].includes(cause.status))emit('access-denied',cause.status);else error.value='需求验收状态暂不可用'}finally{if(seq===generation)busy.value=false}
}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.requirements],()=>{void load()},{immediate:true})
onBeforeUnmount(()=>{generation++})
</script>
<template><div class="acceptance-facts" aria-label="版本需求验收状态"><template v-if="counts"><template v-for="key in (['accepted','pending','stale','rejected','unknown'] as Group[])" :key="key"><template v-if="counts[key] || key==='accepted' || key==='pending'"><button v-if="canOpen && counts[key]" type="button" class="acceptance-filter" :aria-expanded="selected===key" @click="select(key)">{{labels[key]}} {{counts[key]}}</button><span v-else>{{labels[key]}} {{counts[key]}}</span></template></template></template><span v-if="busy" role="status">正在检查需求验收…</span><span v-if="error" role="status">{{error}} <button type="button" class="button button-secondary" @click="load">重试</button></span><div v-if="canOpen && selected && groups" class="acceptance-list"><span v-if="unavailable" class="workspace-meta" role="status">部分需求编号暂不可用。</span><ul class="requirement-linked-list"><li v-for="item in groups[selected].slice(0,limit)" :key="item.id"><span v-if="numbers[item.id]" class="workspace-meta">REQ-{{String(numbers[item.id]).padStart(5,'0')}}</span><button v-if="item.title" type="button" class="record-title-button" :aria-label="`打开需求 ${item.title}`" :disabled="navigationBlocked" @click="emit('open',{id:item.id,version:item.version,title:item.title})">{{item.title}}</button><span v-else>需求名称暂不可用</span><span>第 {{item.version}} 版</span></li></ul><button v-if="groups[selected].length>limit" type="button" class="button button-secondary" @click="limit+=30">显示更多</button></div></div></template>
<style scoped>.acceptance-facts{display:flex;align-items:center;flex-wrap:wrap;gap:8px 16px;flex-basis:100%;min-width:0}.acceptance-filter{padding:0;border:0;background:none;color:#286be5;font:inherit;cursor:pointer}.acceptance-filter:hover{text-decoration:underline}.acceptance-filter:focus-visible{outline:2px solid #286be5;outline-offset:3px}.acceptance-list{flex-basis:100%;min-width:0}</style>
