<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import ProjectHierarchyTree from './ProjectHierarchyTree.vue'
import type { ProjectSelection } from '../types'
type ProjectRef={tenantId:{value:string};localId:string}
type Child={project:ProjectRef;name:string}
type Parent={parent:ProjectRef|null;revision:number}
type Page={items:Child[];nextCursor:string|null;incomplete:boolean}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean}>()
const emit=defineEmits<{open:[project:ProjectSelection];'scope-denied':[];'session-expired':[]}>()
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/hierarchy`)
const parent=ref<Parent|null>(null),children=ref<Child[]|null>(null),cursor=ref<string|null>(null),incomplete=ref(false),loading=ref(false),childBusy=ref(false),error=ref(''),childError=ref('');let generation=0
const validId=(id:unknown):id is string=>typeof id==='string' && /^[a-z0-9][a-z0-9_-]{0,127}$/.test(id)
const validRef=(value:ProjectRef|null|undefined):value is ProjectRef=>!!value && value.tenantId?.value===props.selection.tenant && validId(value.localId)
type Change={parentId:string|null;expectedRevision:number;requestId:string}
const editing=ref(false),target=ref(''),makeRoot=ref(false),saving=ref(false),pending=ref<Change|null>(null),editError=ref('')
const storageWarning=ref(false),recoveryBlocked=ref(false)
function storageKey(token:string):string|null{try{const part=token.split('.')[1];if(!part)return null;const bytes=Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0));const id=JSON.parse(new TextDecoder().decode(bytes));return typeof id.iss==='string'&&id.iss&&typeof id.sub==='string'&&id.sub?`devflow:project-hierarchy:${JSON.stringify([id.iss,id.sub,props.selection.tenant,props.selection.project])}`:null}catch{return null}}
function readStored(token:string):Change|null{try{const key=storageKey(token);if(!key)return null;const value=JSON.parse(sessionStorage.getItem(key)??'null');if(!value||!(value.parentId===null||validId(value.parentId))||!Number.isSafeInteger(value.expectedRevision)||value.expectedRevision<0||typeof value.requestId!=='string'||!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.requestId))return null;return value}catch{return null}}
function remember(token:string,request:Change):boolean{try{const key=storageKey(token);if(!key)throw new Error();const previous=readStored(token);if(previous&&previous.requestId!==request.requestId)throw new Error();sessionStorage.setItem(key,JSON.stringify(request));storageWarning.value=false;return true}catch{storageWarning.value=true;return false}}
function forget(token:string,request:Change):void{try{const key=storageKey(token);if(key&&readStored(token)?.requestId===request.requestId)sessionStorage.removeItem(key)}catch{storageWarning.value=true}}
async function restore(token:string,base:string,seq:number):Promise<void>{const saved=readStored(token);if(!saved||pending.value){recoveryBlocked.value=false;return}if(!canManage.value)return;try{const permissions=await workflowRequest<string[]>(token,base.replace(/\/hierarchy$/,'/my-permissions'));if(seq!==generation||!props.active||props.accessToken!==token)return;if(!Array.isArray(permissions)||!permissions.includes('VIEW')||!permissions.includes('MANAGE_PROJECT')){error.value='项目管理权限已变化，无法确认之前的操作。';return}pending.value=saved;editing.value=true;target.value=saved.parentId??'';makeRoot.value=saved.parentId===null;editError.value='上次保存结果尚未确认，请重试确认。';recoveryBlocked.value=false}catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else error.value='无法核验待确认操作的权限，请刷新重试。'}}
const choices=ref<Child[]>([]),choiceCursor=ref<string|null>(null),choiceBusy=ref(false),choiceError=ref(''),search=ref('');let choiceGeneration=0
const matchingChoices=computed(()=>{const q=search.value.trim().toLocaleLowerCase();return choices.value.filter(item=>!q||item.name.toLocaleLowerCase().includes(q)||item.project.localId.toLocaleLowerCase().includes(q))})
async function loadChoices(more=false):Promise<void>{
 if(choiceBusy.value||!props.active||!canManage.value||(more&&!choiceCursor.value))return
 const seq=++choiceGeneration,token=props.accessToken,tenant=props.selection.tenant,after=more?choiceCursor.value:null;choiceBusy.value=true;choiceError.value=''
 try{const query=new URLSearchParams({limit:'100'});if(after)query.set('after',after);const page=await workflowRequest<{items:Child[];nextCursor:string|null}>(token,`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/page?${query}`);if(seq!==choiceGeneration)return;if(!page||!Array.isArray(page.items)||!(page.nextCursor===null||validId(page.nextCursor))||(after!==null&&page.nextCursor===after)||page.items.some(row=>!validRef(row?.project)||typeof row.name!=='string'||!row.name.trim()))throw new Error('invalid page');const seen=new Set((more?choices.value:[]).map(row=>row.project.localId));const rows=more?[...choices.value]:[];for(const row of page.items){if(!seen.has(row.project.localId)&&row.project.localId!==props.selection.project){rows.push(row);seen.add(row.project.localId)}}choices.value=rows;choiceCursor.value=page.nextCursor}
 catch(e){if(seq!==choiceGeneration)return;choiceCursor.value=null;if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else choiceError.value='项目列表暂不可用，可直接输入项目标识。'}finally{if(seq===choiceGeneration)choiceBusy.value=false}
}
function beginEditing():void{editing.value=true;choices.value=[];choiceCursor.value=null;search.value='';void loadChoices()}
const canManage=computed(()=>props.selection.permissions?.includes('MANAGE_PROJECT')===true)
const dirty=computed(()=>editing.value && (makeRoot.value || target.value.trim()!=='' || pending.value!==null))
function canSwitchProject():boolean{return !dirty.value&&!saving.value}
defineExpose({canSwitchProject})
function beforeUnload(event:BeforeUnloadEvent):void{if(!canSwitchProject()){event.preventDefault();event.returnValue=''}}
onMounted(()=>window.addEventListener('beforeunload',beforeUnload))
onBeforeUnmount(()=>window.removeEventListener('beforeunload',beforeUnload))
async function saveParent():Promise<void>{
 if(!parent.value||saving.value||!canManage.value)return
 if(!pending.value){const id=target.value.trim();if(!makeRoot.value&&(!validId(id)||id===props.selection.project)){editError.value='请输入有效的上级项目标识，且不能选择当前项目。';return}pending.value={parentId:makeRoot.value?null:id,expectedRevision:parent.value.revision,requestId:crypto.randomUUID()}}
 const seq=generation,token=props.accessToken,base=path.value,request=pending.value;remember(token,request);saving.value=true;editError.value=''
 try{const result=await workflowRequest<Parent>(token,base,'PUT',request);if(seq!==generation)return;if(!result||result.revision!==request.expectedRevision+1||!(request.parentId===null?result.parent===null:validRef(result.parent)&&result.parent.localId===request.parentId))throw new Error('invalid receipt');forget(token,request);pending.value=null;editing.value=false;target.value='';makeRoot.value=false;saving.value=false;await load()}
 catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&e.status===401){emit('session-expired');return}if(e instanceof WorkflowError&&e.status===403){forget(token,request);pending.value=null;editing.value=false;target.value='';makeRoot.value=false;parent.value=null;children.value=null;emit('scope-denied');return}if(e instanceof WorkflowError&&(e.status===400||e.status===409)){forget(token,request);pending.value=null;editError.value=e.status===409?'项目关系已变化，请刷新后重新确认。':'无法设置该上级，请检查项目标识及层级关系。';return}editError.value='保存结果尚未确认，请重试确认；重试不会重复提交。'}
 finally{if(seq===generation)saving.value=false}
}
async function load():Promise<void>{
 if(!props.active||!props.accessToken||loading.value||childBusy.value)return
 const seq=++generation,token=props.accessToken,base=path.value;recoveryBlocked.value=!!readStored(token)&&!pending.value;loading.value=true;parent.value=null;children.value=null;cursor.value=null;incomplete.value=false;error.value='';childError.value=''
 try{const value=await workflowRequest<Parent>(token,base);if(seq!==generation)return;if(!value || !(value.parent===null||validRef(value.parent)) || !Number.isSafeInteger(value.revision)||value.revision<0)throw new Error('invalid parent');parent.value=value}
 catch(e){if(seq!==generation)return;if(e instanceof WorkflowError&&e.status===401)emit('session-expired');else if(e instanceof WorkflowError&&e.status===403)emit('scope-denied');else error.value='项目层级暂不可用，请刷新重试。';return}
 finally{if(seq===generation)loading.value=false}
 if(seq===generation){await restore(token,base,seq);if(seq===generation)await loadChildren(false)}
}
async function loadChildren(more:boolean):Promise<void>{
 if(!props.active||!props.accessToken||childBusy.value||(more&&!cursor.value))return
 const seq=generation,token=props.accessToken,base=path.value,after=more?cursor.value:null;childBusy.value=true;childError.value=''
 try{const query=new URLSearchParams({limit:'50'});if(after)query.set('after',after);const page=await workflowRequest<Page>(token,`${base}/children?${query}`);if(seq!==generation)return;const previous=more?children.value??[]:[],seen=new Set(previous.map(row=>row.project.localId));if(!page||!Array.isArray(page.items)||typeof page.incomplete!=='boolean'||!(page.nextCursor===null||validId(page.nextCursor))||page.items.some(row=>{if(!validRef(row?.project)||typeof row.name!=='string'||!row.name.trim()||seen.has(row.project.localId))return true;seen.add(row.project.localId);return false})||page.nextCursor!==null && (page.nextCursor===after||!page.items.length||page.items[page.items.length-1]?.project.localId!==page.nextCursor))throw new Error('invalid page');children.value=[...previous,...page.items];cursor.value=page.nextCursor;incomplete.value=page.incomplete}
 catch(e){if(seq!==generation)return;cursor.value=null;if(e instanceof WorkflowError&&e.status===401){parent.value=null;children.value=null;emit('session-expired')}else if(e instanceof WorkflowError&&e.status===403){parent.value=null;children.value=null;emit('scope-denied')}else if(e instanceof WorkflowError&&e.status===409){children.value=null;childError.value='项目层级已变化，请刷新后重试。'}else childError.value=more?'子项目分页异常，请刷新后重试。':'子项目暂不可用，请刷新重试。'}finally{if(seq===generation)childBusy.value=false}
}
function open(ref:ProjectRef,name:string):void{emit('open',{tenant:ref.tenantId.value,project:ref.localId,name})}
watch(()=>[props.accessToken,path.value],()=>{choiceGeneration++;choices.value=[];choiceCursor.value=null;choiceBusy.value=false;editing.value=false;target.value='';makeRoot.value=false;pending.value=null;editError.value='';saving.value=false})
watch(()=>[props.active,props.accessToken,path.value],()=>{generation++;choiceGeneration++;choices.value=[];choiceCursor.value=null;choiceBusy.value=false;parent.value=null;children.value=null;cursor.value=null;incomplete.value=false;loading.value=false;childBusy.value=false;saving.value=false;error.value='';childError.value='';if(props.active&&props.accessToken){void load();if(editing.value&&!pending.value)void loadChoices()}},{immediate:true})
watch(canManage,allowed=>{if(!allowed){choiceGeneration++;choices.value=[];choiceCursor.value=null;choiceBusy.value=false;editing.value=false;target.value='';makeRoot.value=false;pending.value=null;editError.value=''}})
</script>
<template>
 <section class="content-panel project-hierarchy" aria-label="项目层级">
  <div class="section-heading"><h2>项目层级</h2><div class="hierarchy-actions"><button v-if="canManage&&parent&&!editing&&!recoveryBlocked" class="button button-secondary" type="button" @click="beginEditing">设置上级项目</button><button class="button button-secondary" type="button" :disabled="loading||childBusy||!!pending||saving" @click="load">刷新项目层级</button></div></div>
  <form v-if="editing" class="hierarchy-editor" @submit.prevent="saveParent">
   <label><input v-model="makeRoot" type="checkbox" :disabled="!!pending||saving"> 设为顶级项目</label>
   <label v-if="!makeRoot">上级项目标识 <input v-model="target" :disabled="!!pending||saving" autocomplete="off" maxlength="128" placeholder="输入项目标识"></label>
   <div v-if="!makeRoot&&!pending" class="hierarchy-choice"><label>搜索项目 <input v-model="search" :disabled="saving" placeholder="搜索已加载的项目"></label><p v-if="choiceBusy" role="status">正在加载项目…</p><p v-if="choiceError" class="workspace-alert" role="status">{{choiceError}}</p><div class="hierarchy-actions"><button v-for="item in matchingChoices" :key="item.project.localId" class="button button-secondary" type="button" :disabled="saving" :title="`${item.name} · ${item.project.localId}`" :aria-label="`选择上级项目 ${item.name}`" @click="target=item.project.localId">{{item.name}}</button><button v-if="choiceCursor" class="button button-secondary" type="button" :disabled="choiceBusy||saving" @click="loadChoices(true)">加载更多项目</button></div><small v-if="choiceCursor">搜索范围为已加载项目，可继续加载或直接输入项目标识。</small></div>
   <p v-if="editError" class="workspace-alert" role="alert">{{editError}}</p>
   <p v-if="storageWarning" class="workspace-alert" role="status">当前会话无法保存待确认操作，刷新页面后请先核对项目层级。</p>
   <div class="hierarchy-actions"><button class="button button-primary" type="submit" :disabled="saving">{{pending?'重试确认':'保存上级项目'}}</button><button v-if="!pending" class="button button-secondary" type="button" :disabled="saving" @click="editing=false;target='';makeRoot=false;editError=''">取消</button></div>
  </form>
  <p v-if="loading" role="status">正在加载项目层级…</p><p v-if="error" class="workspace-alert" role="alert">{{error}}</p>
  <template v-if="parent"><p class="hierarchy-parent">上级：<button v-if="parent.parent" class="record-title-button" type="button" :title="parent.parent.localId" :aria-label="`进入上级项目 ${parent.parent.localId}`" @click="open(parent.parent,parent.parent.localId)">{{parent.parent.localId}}</button><span v-else>上级项目未显示</span></p>
   <p v-if="childBusy&&!children" role="status">正在加载子项目…</p><p v-if="childError" class="workspace-alert" role="alert">{{childError}}</p><p v-if="incomplete" class="workspace-alert" role="status">子项目结果可能不完整。</p><p v-if="children&&!children.length&&!incomplete">没有可查看的直属子项目。</p>
   <ul v-if="children?.length" class="hierarchy-children"><ProjectHierarchyTree v-for="child in children" :key="child.project.localId" :access-token="accessToken" :tenant="selection.tenant" :node="child" :active="active" :ancestors="[selection.project]" @open="emit('open',$event)" @session-expired="emit('session-expired')" /></ul><button v-if="cursor" class="button button-secondary" type="button" :disabled="childBusy" @click="loadChildren(true)">加载更多子项目</button>
  </template>
 </section>
</template>
<style scoped>
.project-hierarchy{min-width:0}.hierarchy-parent{margin:.5rem 0}.hierarchy-children{margin:.5rem 0;padding:0;list-style:none}.hierarchy-children li{min-width:0;max-width:100%}.hierarchy-children button{max-width:100%;overflow-wrap:anywhere;text-align:left}.hierarchy-actions{display:flex;flex-wrap:wrap;gap:.5rem}.hierarchy-editor{display:flex;flex-wrap:wrap;align-items:end;gap:.75rem;margin:.75rem 0}.hierarchy-editor label{display:flex;align-items:center;gap:.5rem;min-width:0}.hierarchy-editor input:not([type=checkbox]){max-width:100%}.hierarchy-editor .workspace-alert,.hierarchy-choice{flex-basis:100%}.hierarchy-choice{min-width:0}.hierarchy-choice .hierarchy-actions{margin:.5rem 0}.hierarchy-choice button{max-width:100%;overflow-wrap:anywhere}
</style>
