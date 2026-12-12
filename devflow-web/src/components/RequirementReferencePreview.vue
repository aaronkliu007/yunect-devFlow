<script setup lang="ts">
import {onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
type RequirementVersion={id:string;version:number;title:string;description:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;requirementId:string;version:number;blocked?:boolean;context?:'test'|'design';allowSelectLatest?:boolean;criteriaEnabled?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number];'select-latest':[value:RequirementVersion]}>()
const value=ref<RequirementVersion|null>(null),latest=ref<RequirementVersion|null>(null),showLatest=ref(false),latestChecked=ref(false),latestError=ref(''),busy=ref(false),error=ref('');let generation=0
type CriteriaState={loading:boolean;value:string|null;error:string}
const criteria=ref<Record<number,CriteriaState>>({});let criteriaGeneration=0
function resetCriteria():void{criteriaGeneration++;criteria.value={}}
watch(()=>[props.accessToken,props.selection.tenant,props.selection.project,props.requirementId,props.version],()=>{generation++;resetCriteria();value.value=null;latest.value=null;showLatest.value=false;latestChecked.value=false;latestError.value='';busy.value=false;error.value=''},{flush:'sync'})
watch(()=>props.criteriaEnabled,enabled=>{resetCriteria();if(enabled && value.value)void loadCriteria(value.value.version);if(enabled && showLatest.value && latest.value)void loadCriteria(latest.value.version)})
onBeforeUnmount(()=>{generation++;resetCriteria()})
async function load():Promise<void>{
 if(busy.value || props.blocked || !props.accessToken || !props.requirementId || !Number.isSafeInteger(props.version) || props.version<1)return
 const token=props.accessToken,tenant=props.selection.tenant,project=props.selection.project,id=props.requirementId,version=props.version,seq=++generation
 busy.value=true;error.value='';value.value=null;latest.value=null;latestChecked.value=false;showLatest.value=false;latestError.value=''
 try{
  const base=`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/requirements`
  const result=await workflowRequest<RequirementVersion>(token,`${base}/${encodeURIComponent(id)}/versions/${version}`)
  if(seq!==generation || token!==props.accessToken || tenant!==props.selection.tenant || project!==props.selection.project || id!==props.requirementId || version!==props.version)return
  if(result.id!==id || result.version!==version || typeof result.title!=='string' || typeof result.description!=='string')throw new Error('invalid requirement version')
  value.value=result;if(props.criteriaEnabled)void loadCriteria(version)
 }catch(cause){
  if(seq!==generation)return
  if(cause instanceof WorkflowError && [401,403].includes(cause.status))emit('access-denied',cause.status)
  else error.value='关联需求暂不可用，请重试。'
 }finally{if(seq===generation)busy.value=false}
}
async function checkLatest():Promise<void>{
 if(busy.value || props.blocked || !value.value)return
 const token=props.accessToken,tenant=props.selection.tenant,project=props.selection.project,id=props.requirementId,version=props.version,seq=++generation
 busy.value=true;latest.value=null;latestChecked.value=false;showLatest.value=false;latestError.value=''
 try{
  const base=`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/requirements`
  const page=await workflowRequest<{items:RequirementVersion[]}>(token,`${base}/${encodeURIComponent(id)}/versions/page?limit=1`)
  if(seq!==generation || token!==props.accessToken || tenant!==props.selection.tenant || project!==props.selection.project || id!==props.requirementId || version!==props.version)return
  const result=page.items?.[0]
  if(!result || result.id!==id || !Number.isSafeInteger(result.version) || result.version<version || typeof result.title!=='string' || typeof result.description!=='string')throw new Error('invalid latest version')
  latest.value=result;latestChecked.value=true
 }catch(cause){
  if(seq!==generation)return
  if(cause instanceof WorkflowError && [401,403].includes(cause.status))emit('access-denied',cause.status)
  else latestError.value='暂时无法核对需求更新，请重试。'
 }finally{if(seq===generation)busy.value=false}
}
async function loadCriteria(version:number):Promise<void>{
 if(!props.criteriaEnabled || criteria.value[version]?.loading || !value.value || (version!==value.value.version && version!==latest.value?.version))return
 const token=props.accessToken,tenant=props.selection.tenant,project=props.selection.project,id=props.requirementId,seq=criteriaGeneration
 criteria.value={...criteria.value,[version]:{loading:true,value:null,error:''}}
 try{
  const result=await workflowRequest<{version:number;criteria:string}>(token,`/api/v1/tenants/${encodeURIComponent(tenant)}/projects/${encodeURIComponent(project)}/requirements/${encodeURIComponent(id)}/acceptance-criteria/${version}`)
  if(seq!==criteriaGeneration || token!==props.accessToken || tenant!==props.selection.tenant || project!==props.selection.project || id!==props.requirementId || !value.value)return
  if(result?.version!==version || typeof result.criteria!=='string')throw Error('invalid criteria')
  criteria.value={...criteria.value,[version]:{loading:false,value:result.criteria,error:''}}
 }catch(cause){
  if(seq!==criteriaGeneration || token!==props.accessToken || tenant!==props.selection.tenant || project!==props.selection.project || id!==props.requirementId || !value.value)return
  if(cause instanceof WorkflowError && [401,403].includes(cause.status)){generation++;resetCriteria();value.value=null;latest.value=null;busy.value=false;latestChecked.value=false;showLatest.value=false;emit('access-denied',cause.status)}
  else criteria.value={...criteria.value,[version]:{loading:false,value:null,error:'验收条件暂不可用。'}}
 }
}
function toggleLatest():void{showLatest.value=!showLatest.value;if(showLatest.value && latest.value && props.criteriaEnabled && !criteria.value[latest.value.version])void loadCriteria(latest.value.version)}
function closePreview():void{resetCriteria();value.value=null;latest.value=null;latestChecked.value=false;latestError.value='';showLatest.value=false}
</script>
<template><section class="requirement-linked test-requirement-preview" aria-label="关联需求"><div class="section-heading"><strong>关联需求 · 第 {{ version }} 版</strong><button class="button button-secondary" type="button" :disabled="busy || blocked" @click="value ? closePreview() : load()">{{value ? '收起需求' : '查看需求'}}</button></div><p v-if="busy" role="status">正在加载需求…</p><p v-if="error" class="workspace-alert" role="status">{{error}}</p><template v-if="value"><p class="test-requirement-title">{{value.title}}</p><p class="requirement-detail-description">{{value.description || '暂无需求说明。'}}</p><div v-if="criteriaEnabled" class="requirement-criteria-preview" aria-label="关联版本验收条件"><strong>验收条件</strong><p v-if="criteria[value.version]?.loading" role="status">正在加载验收条件…</p><p v-else-if="criteria[value.version]?.error" class="workspace-alert" role="status">{{criteria[value.version]?.error}} <button type="button" class="button button-secondary" @click="loadCriteria(value.version)">重试验收条件</button></p><p v-else class="requirement-detail-description">{{criteria[value.version]?.value || '未设置验收条件。'}}</p></div><div class="review-actions requirement-update-actions"><button class="button button-secondary" type="button" :disabled="busy || blocked" @click="checkLatest">检查需求更新</button><p v-if="latestError" class="workspace-meta" role="status">{{latestError}}</p><template v-else-if="latestChecked && latest"><p v-if="latest.version === version" class="workspace-meta" role="status">核对时关联版本为最新版本。</p><template v-else><p v-if="!showLatest" class="workspace-meta" role="status">已有第 {{latest.version}} 版，请核对{{context==='design'?'评审':'测试'}}范围。</p><button class="button button-secondary" type="button" :disabled="busy || blocked" :aria-label="showLatest ? '收起新版本' : `查看第 ${latest.version} 版`" @click="toggleLatest">{{showLatest ? '收起新版本' : '查看新版本'}}</button></template></template></div><div v-if="showLatest && latest" class="test-requirement-latest"><strong>最新需求 · 第 {{latest.version}} 版</strong><p class="test-requirement-title">{{latest.title}}</p><p class="requirement-detail-description">{{latest.description || '暂无需求说明。'}}</p><div v-if="criteriaEnabled" class="requirement-criteria-preview" aria-label="新版本验收条件"><strong>验收条件</strong><p v-if="criteria[latest.version]?.loading" role="status">正在加载验收条件…</p><p v-else-if="criteria[latest.version]?.error" class="workspace-alert" role="status">{{criteria[latest.version]?.error}} <button type="button" class="button button-secondary" @click="loadCriteria(latest.version)">重试验收条件</button></p><p v-else class="requirement-detail-description">{{criteria[latest.version]?.value || '未设置验收条件。'}}</p></div><button v-if="allowSelectLatest" class="button button-secondary" type="button" :disabled="busy || blocked" :aria-label="`使用需求第 ${latest.version} 版`" @click="emit('select-latest',latest)">使用此版本</button></div></template></section></template>
