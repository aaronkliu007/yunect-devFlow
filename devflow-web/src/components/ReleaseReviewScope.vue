<script setup lang="ts">
import {computed,onBeforeUnmount,ref} from 'vue'
import {workflowRequest,WorkflowError} from '../api/workflow'
import ReleaseRequirementTestEvidence from './ReleaseRequirementTestEvidence.vue'
type Item={id:string;title:string;version?:number;type?:string;status?:string}
const props=defineProps<{accessToken:string;tenant:string;project:string;versionId:string;versionRevision:number;requirementEnabled:boolean;workEnabled:boolean;testEvidenceEnabled?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number];stale:[]}>()
const root=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}`)
const kind=ref<'requirements'|'work-items'|null>(null),rows=ref<Item[]|null>(null),cursor=ref<string|null>(null),busy=ref(false),error=ref('');let generation=0
const detail=ref<{id?:string;title:string;version:number;description:string;reproduction?:string;expected?:string;actual?:string}|null>(null)
const evidenceRequirements = computed(() => {
  const entry = detail.value
  if (kind.value !== 'requirements' || !entry?.id) return []
  return [{id: entry.id, title: entry.title, version: entry.version}]
})
async function showDetail(item:Item):Promise<void>{
 if(busy.value||!kind.value)return
 const type=kind.value,seq=++generation,token=props.accessToken,base=root.value,id=props.versionId
 busy.value=true;error.value='';detail.value=null
 try{
  const check=async()=>{const v=await workflowRequest<{id:string;revision:number;status:string}>(token,`${base}/versions/${encodeURIComponent(id)}`);return v.id===id&&v.revision===props.versionRevision&&v.status==='PLANNED'}
  if(!await check()){if(seq===generation)emit('stale');return}if(seq!==generation)return
  if(type==='requirements'){
   if(!Number.isSafeInteger(item.version)||!item.version||item.version<1)throw Error()
   const result=await workflowRequest<{id:string;version:number;title:string;description:string}>(token,`${base}/requirements/${encodeURIComponent(item.id)}/versions/${item.version}`)
   if(result.id!==item.id||result.version!==item.version||typeof result.title!=='string'||typeof result.description!=='string')throw Error()
   if(!await check()){if(seq===generation)emit('stale');return}if(seq===generation)detail.value=result
  }else{
   const result=await workflowRequest<{version:number;details:{description:string;reproduction:string;expected:string;actual:string}}>(token,`${base}/work-items/${encodeURIComponent(item.id)}/details`)
   if(!Number.isSafeInteger(result.version)||!result.details||['description','reproduction','expected','actual'].some(k=>typeof result.details[k as keyof typeof result.details]!=='string'))throw Error()
   if(!await check()){if(seq===generation)emit('stale');return}if(seq===generation)detail.value={title:item.title,version:result.version,...result.details}
  }
 }catch(e){if(seq===generation){if(e instanceof WorkflowError&&[401,403].includes(e.status)){generation++;rows.value=null;cursor.value=null;emit('access-denied',e.status)}else error.value='关联事项详情暂不可用，请重试。'}}finally{if(seq===generation)busy.value=false}
}
const status:Record<string,string>={TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待复测',DONE:'已完成'}
async function load(type:'requirements'|'work-items',more=false):Promise<void>{if(busy.value||more&&(!cursor.value||kind.value!==type))return;const seq=++generation,token=props.accessToken,base=root.value,id=props.versionId,previous=more?rows.value??[]:[];kind.value=type;busy.value=true;error.value='';if(!more){rows.value=null;cursor.value=null}try{const version=await workflowRequest<{id:string;revision:number;status:string}>(token,`${base}/versions/${encodeURIComponent(id)}`);if(seq!==generation)return;if(version.id!==id||version.revision!==props.versionRevision||version.status!=='PLANNED'){rows.value=null;cursor.value=null;emit('stale');return}const query=new URLSearchParams({limit:'50'});if(more&&cursor.value)query.set('after',cursor.value);const page=await workflowRequest<{items:Item[];nextCursor:string|null}>(token,`${base}/${type}/by-target-version/${encodeURIComponent(id)}?${query}`);if(seq!==generation)return;const latest=await workflowRequest<{id:string;revision:number;status:string}>(token,`${base}/versions/${encodeURIComponent(id)}`);if(seq!==generation)return;if(latest.id!==id||latest.revision!==props.versionRevision||latest.status!=='PLANNED'){rows.value=null;cursor.value=null;emit('stale');return}if(!Array.isArray(page.items)||!(page.nextCursor===null||typeof page.nextCursor==='string'&&!!page.nextCursor))throw Error();const seen=new Set(previous.map(row=>row.id));for(const row of page.items){if(typeof row.id!=='string'||!row.id||typeof row.title!=='string'||seen.has(row.id))throw Error();seen.add(row.id)}rows.value=[...previous,...page.items];cursor.value=page.nextCursor}catch(e){if(seq===generation){if(e instanceof WorkflowError&&[401,403].includes(e.status)){generation++;rows.value=null;cursor.value=null;emit('access-denied',e.status)}else error.value='关联范围暂不可用，请重试。'}}finally{if(seq===generation)busy.value=false}}
onBeforeUnmount(()=>{generation++})
</script>
<template><section class="requirement-linked" aria-label="版本关联范围"><div class="review-actions"><button v-if="requirementEnabled" class="button button-secondary" type="button" :disabled="busy" :aria-pressed="kind==='requirements'" @click="detail=null;load('requirements')">关联需求</button><button v-if="workEnabled" class="button button-secondary" type="button" :disabled="busy" :aria-pressed="kind==='work-items'" @click="detail=null;load('work-items')">关联工作项</button></div><p class="workspace-meta">关联范围为实时数据。</p><p v-if="busy" role="status">正在加载…</p><p v-if="error" role="alert" class="workspace-alert">{{error}}</p><p v-if="rows && !rows.length">当前没有关联记录。</p><ul v-if="rows?.length" class="requirement-linked-list"><li v-for="item in rows" :key="item.id"><button type="button" class="button button-secondary" :disabled="busy" :title="item.title" :aria-label="`查看 ${item.title} 详情`" @click="showDetail(item)">{{item.title}}</button><small v-if="kind==='requirements'">第 {{item.version}} 版</small><small v-else>{{item.type==='TASK'?'任务':item.type==='DEFECT'?'缺陷':'类型未知'}} · {{status[item.status??'']??'状态未知'}}</small></li></ul><button v-if="cursor && kind" class="button button-secondary" :disabled="busy" @click="load(kind,true)">加载更多</button><section v-if="detail" class="workspace-history" aria-label="关联事项详情"><div class="section-heading"><strong>{{detail.title}} · 第 {{detail.version}} 版</strong><button type="button" class="button button-secondary" @click="detail=null">收起详情</button></div><p class="requirement-detail-description">{{detail.description || '暂无说明。'}}</p><p v-if="detail.reproduction" class="requirement-detail-description">复现步骤：{{detail.reproduction}}</p><p v-if="detail.expected" class="requirement-detail-description">预期结果：{{detail.expected}}</p><p v-if="detail.actual" class="requirement-detail-description">实际结果：{{detail.actual}}</p><ReleaseRequirementTestEvidence v-if="testEvidenceEnabled && evidenceRequirements.length" :access-token="accessToken" :selection="{tenant,project,name:project}" :version-id="versionId" :requirements="evidenceRequirements" active inline-review @access-denied="emit('access-denied',$event)" /></section></section></template>
