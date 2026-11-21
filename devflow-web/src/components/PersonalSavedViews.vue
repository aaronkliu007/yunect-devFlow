<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
export type SavedFilters={status:string;tenant:string|null;project:string|null;type:string;priority:string;deadline:string;sort:string;keyword:string;iterationId?:string|null}
type View={id:string;name:string;filters:SavedFilters}
type Pending={kind:'put'|'delete';body:{expectedRevision:number;requestId:string;view?:View;id?:string}}
const props=defineProps<{accessToken:string;active:boolean;filters:SavedFilters;deferEnabled?:boolean;orderEnabled?:boolean;iterationEnabled?:boolean;saveBlocked?:boolean}>()
const emit=defineEmits<{apply:[filters:SavedFilters];'session-expired':[]}>()
const views=ref<View[]|null>(null),revision=ref<number|null>(null),incomplete=ref(false),busy=ref(false),selected=ref(''),name=ref(''),mode=ref<'new'|'overwrite'|'delete'|null>(null),error=ref(''),pending=ref<Pending|null>(null),storageWarning=ref(false)
let generation=0
const current=computed(()=>views.value?.find(v=>v.id===selected.value))
const modified=computed(()=>!!current.value && (Object.keys(props.filters) as (keyof SavedFilters)[]).some(key=>(props.filters[key] ?? null)!==(current.value!.filters[key] ?? null)))
function storageKey():string|null{try{const part=props.accessToken.split('.')[1];if(!part)return null;const bytes=Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0));const v=JSON.parse(new TextDecoder().decode(bytes));return typeof v.iss==='string' && v.iss && typeof v.sub==='string' && v.sub ? `devflow:pending-saved-view:${JSON.stringify([v.iss,v.sub])}` : null}catch{return null}}
function store(value:Pending){try{const key=storageKey();if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));storageWarning.value=false}catch{storageWarning.value=true}}
function clearPending(){try{const key=storageKey();if(key)sessionStorage.removeItem(key)}catch{/* session storage unavailable */}pending.value=null;storageWarning.value=false}
function restore(){try{const key=storageKey(),raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!['put','delete'].includes(value.kind) || !Number.isSafeInteger(value.body?.expectedRevision) || value.body.expectedRevision<0 || typeof value.body.requestId!=='string' || !value.body.requestId)return;pending.value=value}catch{storageWarning.value=true}}
async function load(){if(!props.active || !props.accessToken)return;const seq=++generation,token=props.accessToken;busy.value=true;error.value='';views.value=null;revision.value=null;try{const value=await workflowRequest<{revision:number;items:View[];incomplete:boolean}>(token,'/api/v1/my/work-item-views');if(seq!==generation || token!==props.accessToken)return;if(!Number.isSafeInteger(value.revision) || value.revision<0 || !Array.isArray(value.items) || typeof value.incomplete!=='boolean')throw new WorkflowError(0);views.value=value.items;revision.value=value.revision;incomplete.value=value.incomplete;if(!value.items.some(v=>v.id===selected.value))selected.value=''}catch(e){if(seq!==generation)return;if(e instanceof WorkflowError && e.status===401)emit('session-expired');else error.value='视图加载失败，请重试。'}finally{if(seq===generation)busy.value=false}}
function choose(){error.value='';const view=current.value;if(!view)return;if((view.filters.status==='later' && !props.deferEnabled) || (view.filters.sort==='manual' && !props.orderEnabled) || (!!view.filters.iterationId && (!props.iterationEnabled || !view.filters.tenant || !view.filters.project))){error.value='当前环境不支持该视图的筛选条件。';return}emit('apply',{...view.filters})}
async function send(){if(!pending.value || busy.value)return;const seq=generation,token=props.accessToken,request=pending.value;busy.value=true;error.value='';try{const result=await workflowRequest<number>(token,request.kind==='put'?'/api/v1/my/work-item-views':'/api/v1/my/work-item-views/delete',request.kind==='put'?'PUT':'POST',request.body);if(seq!==generation || token!==props.accessToken)return;if(result!==request.body.expectedRevision+1)throw new WorkflowError(0);clearPending();mode.value=null;name.value='';busy.value=false;await load()}catch(e){if(seq!==generation || token!==props.accessToken)return;if(e instanceof WorkflowError && e.status===401)emit('session-expired');else if(e instanceof WorkflowError && [400,403,409].includes(e.status)){clearPending();mode.value=null;await load();error.value=e.status===409?'视图已变化，请重新选择后操作。':e.status===403?'项目权限已变化，请刷新后重试。':'视图内容无效或已达到数量上限。'}else error.value='保存结果尚未确认，请重试同一请求。'}finally{if(seq===generation)busy.value=false}}
function save(){if(props.saveBlocked){error.value='接手状态筛选暂不支持保存为视图。';return}if(props.filters.iterationId && !props.iterationEnabled){error.value='当前环境暂不支持保存迭代筛选。';return}if(busy.value || pending.value || incomplete.value || revision.value===null)return;const title=(mode.value==='overwrite'?current.value?.name:name.value.trim());if(!title || title.length>80){error.value='请输入 1 至 80 个字符的视图名称。';return}pending.value={kind:'put',body:{expectedRevision:revision.value,requestId:crypto.randomUUID(),view:{id:mode.value==='overwrite'?current.value!.id:crypto.randomUUID(),name:title,filters:{...props.filters}}}};store(pending.value);void send()}
function remove(){if(!current.value || revision.value===null || pending.value || incomplete.value)return;pending.value={kind:'delete',body:{expectedRevision:revision.value,requestId:crypto.randomUUID(),id:current.value.id}};store(pending.value);void send()}
watch(()=>[props.accessToken,props.active],()=>{generation++;views.value=null;revision.value=null;incomplete.value=false;busy.value=false;selected.value='';mode.value=null;name.value='';error.value='';pending.value=null;storageWarning.value=false;if(props.accessToken){restore();if(props.active)void load()}},{immediate:true})
</script>
<template>
  <div class="saved-views" aria-label="个人工作项视图">
    <label>视图<select v-model="selected" aria-label="个人视图" :title="current?.name || '当前筛选'" :disabled="busy || !views" @change="choose"><option value="">当前筛选</option><option v-for="view in views" :key="view.id" :value="view.id">{{ view.name }}</option></select></label>
    <button class="button button-secondary" type="button" :disabled="busy || !views || incomplete || !!pending || saveBlocked" :title="saveBlocked ? '接手状态筛选暂不支持保存为视图' : undefined" @click="mode='new';name='';error=''">保存视图</button>
    <span v-if="modified" class="workspace-meta" role="status">筛选已修改</span>
    <button v-if="modified" class="button button-secondary" type="button" :disabled="busy" @click="choose">重新应用视图</button>
    <button v-if="current" class="button button-secondary" type="button" :disabled="busy || incomplete || !!pending || !modified || saveBlocked" :title="saveBlocked ? '接手状态筛选暂不支持保存为视图' : undefined" @click="mode='overwrite';error=''">更新视图</button>
    <button v-if="current" class="button button-secondary" type="button" :disabled="busy || incomplete || !!pending" @click="mode='delete';error=''">删除视图</button>
    <div v-if="mode && !pending" class="saved-view-confirm">
      <label v-if="mode==='new'">视图名称<input v-model="name" aria-label="视图名称" maxlength="80" /></label>
      <span v-else>{{ mode==='delete' ? `删除“${current?.name}”？` : `用当前筛选更新“${current?.name}”？` }}</span>
      <button class="button button-primary" type="button" :disabled="busy" @click="mode==='delete'?remove():save()">{{ mode==='delete'?'确认删除':'确认保存' }}</button>
      <button class="button button-secondary" type="button" :disabled="busy" @click="mode=null">取消</button>
    </div>
    <span v-if="incomplete" class="workspace-alert" role="status">部分视图暂不可用，当前不能修改。</span>
    <span v-if="error" class="workspace-alert" role="alert">{{ error }}</span>
    <template v-if="pending"><span class="workspace-alert" role="status">视图操作尚未确认。</span><button class="button button-secondary" :disabled="busy" @click="send">重试视图操作</button><span v-if="storageWarning">请在刷新前重试。</span></template>
    <button v-if="error && !views && !pending" class="button button-secondary" :disabled="busy" @click="load">重新加载视图</button>
  </div>
</template>
