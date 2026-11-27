<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import TimeApprovalQueue from './TimeApprovalQueue.vue'
type Entry={entry:{id:string;workDate:string;hours:number;activity:string;description:string};actorSubject:string;actorIssuer:string}
type Group={project:Project;items:Entry[];hasMore:boolean}
type Project={project:{tenantId:{value:string};localId:string};name:string}
const props=defineProps<{accessToken:string;active:boolean;overviewEnabled?:boolean}>()
const emit=defineEmits<{'session-expired':[];'dirty-change':[boolean]}>()
const overviewUnavailable=ref(false)
const open=ref(false),projects=ref<Project[]|null>(null),selected=ref(''),busy=ref(false),dirty=ref(false),incomplete=ref(false),error=ref(''),groups=ref<Group[]|null>(null);let generation=0
const current=computed(()=>projects.value?.find(item=>JSON.stringify([item.project.tenantId.value,item.project.localId])===selected.value))
watch(dirty,value=>emit('dirty-change',value),{flush:'sync'})
watch(()=>[props.accessToken,props.active],()=>{generation++;open.value=false;projects.value=null;groups.value=null;selected.value='';busy.value=false;dirty.value=false;incomplete.value=false;overviewUnavailable.value=false;error.value=''})
onBeforeUnmount(()=>{generation++;emit('dirty-change',false)})
async function load():Promise<void>{
 if(busy.value||dirty.value||!props.active)return
 const serial=++generation,token=props.accessToken;busy.value=true;error.value='';overviewUnavailable.value=false
 try{
  const result=await workflowRequest<{items:Project[];incomplete:boolean}>(token,'/api/v1/my/time-approval-projects')
  if(serial!==generation||token!==props.accessToken)return
  if(!Array.isArray(result.items)||typeof result.incomplete!=='boolean')throw new Error('invalid approval projects')
  projects.value=result.items;groups.value=null;incomplete.value=result.incomplete
  if(!result.items.some(p=>JSON.stringify([p.project.tenantId.value,p.project.localId])===selected.value))selected.value=''
  if(props.overviewEnabled){
   try{const overview=await workflowRequest<{groups:Group[];incomplete:boolean}>(token,'/api/v1/my/time-approval-projects/queue');if(serial!==generation||token!==props.accessToken)return;if(!Array.isArray(overview.groups)||typeof overview.incomplete!=='boolean')throw new Error('invalid overview');groups.value=overview.groups;incomplete.value ||= overview.incomplete}
   catch(cause){if(serial!==generation||token!==props.accessToken)return;if(cause instanceof WorkflowError&&cause.status===401)throw cause;groups.value=null;overviewUnavailable.value=true}
  }
 }catch(cause){if(serial===generation){projects.value=null;groups.value=null;selected.value='';error.value='审批项目暂不可用，请重试。';if(cause instanceof WorkflowError&&cause.status===401)emit('session-expired')}}finally{if(serial===generation)busy.value=false}
}
function removeDeniedGroup():void{groups.value=groups.value?.filter(group=>JSON.stringify([group.project.project.tenantId.value,group.project.project.localId])!==selected.value)??null}
function toggle():void{if(dirty.value||busy.value)return;open.value=!open.value;if(open.value)void load();else{projects.value=null;groups.value=null;selected.value=''}}
</script>
<template><section aria-label="我的待审批工时"><button type="button" class="button button-secondary" :aria-expanded="open" :disabled="busy || dirty" @click="toggle">{{open?'收起审批':'审批工时'}}</button><template v-if="open"><p v-if="busy" role="status">正在加载审批项目…</p><p v-if="error" role="alert">{{error}} <button type="button" class="button button-secondary" :disabled="busy" @click="load">重试</button></p><p v-if="overviewUnavailable" role="status">跨项目汇总暂不可用，可进入项目审批。</p><p v-if="incomplete" role="status">部分项目暂不可用，列表可能不完整。</p><p v-if="projects && !projects.length && !incomplete">当前没有可审批工时的项目。</p><div v-if="groups?.length" class="approval-overview" aria-label="跨项目待审批列表"><div v-for="group in groups" :key="JSON.stringify([group.project.project.tenantId.value,group.project.project.localId])"><button type="button" class="button button-secondary" :disabled="busy || dirty" @click="selected=JSON.stringify([group.project.project.tenantId.value,group.project.project.localId])">{{group.project.name}} · {{group.items.length}}{{group.hasMore?'+':''}} 条待审批</button><ul><li v-for="item in group.items" :key="JSON.stringify([item.actorIssuer,item.actorSubject,item.entry.id])">{{item.actorSubject}} · {{item.entry.workDate}} · {{item.entry.hours}} 小时 · {{item.entry.activity}} · {{item.entry.description || '无说明'}}</li></ul><p v-if="group.hasMore">该项目还有更多记录，可进入项目查看。</p></div></div><p v-else-if="groups && projects?.length && !incomplete">当前没有待审批工时。</p><label v-if="projects?.length">项目 <select v-model="selected" aria-label="审批项目" :disabled="busy || dirty"><option value="">选择项目</option><option v-for="p in projects" :key="JSON.stringify([p.project.tenantId.value,p.project.localId])" :value="JSON.stringify([p.project.tenantId.value,p.project.localId])">{{p.name}} · {{p.project.tenantId.value}}/{{p.project.localId}}</option></select></label><button v-if="projects?.length" type="button" class="button button-secondary" :disabled="busy || dirty" @click="load">刷新项目</button><TimeApprovalQueue v-if="current" :key="selected" :access-token="accessToken" :tenant="current.project.tenantId.value" :project="current.project.localId" @dirty-change="dirty=$event" @changed="load" @access-denied="removeDeniedGroup" @session-expired="emit('session-expired')" /></template></section></template>

<style scoped>.approval-overview li{overflow-wrap:anywhere}.approval-overview button:focus-visible{outline:2px solid #1677ff;outline-offset:2px}</style>
