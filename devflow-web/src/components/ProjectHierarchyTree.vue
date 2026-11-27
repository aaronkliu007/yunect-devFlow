<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type Node={project:{tenantId:{value:string};localId:string};name:string}
type Page={items:Node[];nextCursor:string|null;incomplete:boolean}
const props=withDefaults(defineProps<{accessToken:string;tenant:string;node:Node;active:boolean;ancestors?:string[]}>(),{ancestors:()=>[]})
const emit=defineEmits<{open:[project:ProjectSelection];'session-expired':[]}>()
const expanded=ref(false),busy=ref(false),items=ref<Node[]>([]),cursor=ref<string|null>(null),incomplete=ref(false),error=ref(''),revoked=ref(false);let generation=0
const validId=(v:unknown):v is string=>typeof v==='string'&&/^[a-z0-9][a-z0-9_-]{0,127}$/.test(v)
async function load(more=false):Promise<void>{
 if(!props.active||!expanded.value||busy.value||(more&&!cursor.value))return
 const seq=generation,after=more?cursor.value:null,token=props.accessToken,id=props.node.project.localId;busy.value=true;error.value=''
 try{const q=new URLSearchParams({limit:'50'});if(after)q.set('after',after);const result=await workflowRequest<Page>(token,`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(id)}/hierarchy/children?${q}`);if(seq!==generation)return;const previous=more?items.value:[],seen=new Set(previous.map(x=>x.project.localId));if(!result||!Array.isArray(result.items)||typeof result.incomplete!=='boolean'||!(result.nextCursor===null||validId(result.nextCursor))||result.items.some(row=>{if(!row||row.project?.tenantId?.value!==props.tenant||!validId(row.project.localId)||[...props.ancestors,id].includes(row.project.localId)||seen.has(row.project.localId)||typeof row.name!=='string'||!row.name.trim())return true;seen.add(row.project.localId);return false})||result.nextCursor!==null&&(result.nextCursor===after||!result.items.length||result.items[result.items.length-1]?.project.localId!==result.nextCursor))throw Error('invalid hierarchy page');items.value=[...previous,...result.items];cursor.value=result.nextCursor;incomplete.value=result.incomplete}
 catch(e){if(seq!==generation)return;items.value=[];cursor.value=null;incomplete.value=false;if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else if(e instanceof WorkflowError&&(e.status===403||e.status===409)){revoked.value=true;error.value='项目权限或关系已变化，请刷新项目层级。'}else error.value='子项目暂不可用，请收起后重试。'}finally{if(seq===generation)busy.value=false}
}
function toggle():void{generation++;busy.value=false;items.value=[];cursor.value=null;incomplete.value=false;error.value='';expanded.value=!expanded.value;if(expanded.value)void load()}
watch(()=>[props.active,props.accessToken,props.tenant,props.node.project.localId],()=>{generation++;busy.value=false;expanded.value=false;items.value=[];cursor.value=null;incomplete.value=false;error.value='';revoked.value=false})
onBeforeUnmount(()=>{generation++})
</script>
<template>
 <li class="hierarchy-node">
  <template v-if="!revoked"><button class="tree-toggle" type="button" :aria-expanded="expanded" :aria-label="`${expanded?'收起':'展开'} ${node.name}`" @click="toggle">{{expanded?'▾':'▸'}}</button><button class="record-title-button tree-title" type="button" :title="node.name" :aria-label="`进入子项目 ${node.name}`" @click="emit('open',{tenant,project:node.project.localId,name:node.name})">{{node.name}}</button></template>
  <p v-if="error" class="workspace-alert" role="alert">{{error}}</p>
  <div v-if="expanded&&!revoked" class="tree-children"><p v-if="busy&&!items.length" role="status">正在加载子项目…</p><p v-if="incomplete" class="workspace-alert" role="status">子项目结果可能不完整。</p><p v-if="!busy&&!items.length&&!incomplete&&!error">没有可查看的直属子项目。</p><ul v-if="items.length"><ProjectHierarchyTree v-for="child in items" :key="child.project.localId" :access-token="accessToken" :tenant="tenant" :node="child" :active="active&&expanded" :ancestors="[...ancestors,node.project.localId]" @open="emit('open',$event)" @session-expired="emit('session-expired')" /></ul><button v-if="cursor" class="button button-secondary" type="button" :disabled="busy" :aria-label="`加载更多 ${node.name}`" @click="load(true)">加载更多</button></div>
 </li>
</template>
<style scoped>
.hierarchy-node{min-width:0;list-style:none;margin:.35rem 0}.tree-toggle{border:0;background:transparent;color:#63728b;cursor:pointer;padding:.25rem}.tree-title{max-width:100%;overflow-wrap:anywhere;text-align:left}.tree-children{margin-left:1rem;padding-left:.75rem;border-left:1px solid #e4eaf2}.tree-children ul{list-style:none;padding:0;margin:.25rem 0}.tree-toggle:focus-visible{outline:2px solid #276ef1;outline-offset:2px}
</style>
