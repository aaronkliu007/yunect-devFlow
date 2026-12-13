<script setup lang="ts">
import {computed,onBeforeUnmount,ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'

type Requirement={id:string;version:number}
type Entry={item:{id:{value:string};title:string;type:string;status:string};requirementVersion:number}
type Gap={id:string;title:string;type:string;status:string;requirementId:string;requirementVersion:number}
type Version={id:string;revision:number;status?:string}
const props=defineProps<{accessToken:string;selection:ProjectSelection;active:boolean;requirements:Requirement[];includedIds:string[];version:Version;navigationBlocked?:boolean}>()
const emit=defineEmits<{'access-denied':[status:number];'open-work-item':[id:string];changed:[]}>()
const rows=ref<Gap[]>([]),index=ref(0),busy=ref(false),started=ref(false),error=ref(''),limit=ref(20),actionId=ref<string|null>(null)
let generation=0
const done=computed(()=>started.value && index.value===props.requirements.length)
function reset():void{generation++;rows.value=[];index.value=0;busy.value=false;actionId.value=null;started.value=false;error.value='';limit.value=20}
function stop():void{generation++;busy.value=false}
watch(()=>[props.active,props.accessToken,props.selection.tenant,props.selection.project,props.requirements,props.includedIds,props.version.id,props.version.revision,props.version.status],reset,{immediate:true})
onBeforeUnmount(reset)
async function check():Promise<void>{
 if(busy.value||!props.active||!props.accessToken||done.value)return
 const seq=generation,token=props.accessToken,root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
 const included=new Set(props.includedIds);busy.value=true;started.value=true;error.value=''
 try{
  const end=props.requirements.length
  while(index.value<end){
   const requirement=props.requirements[index.value];if(!requirement)throw Error('invalid requirement');const found:Gap[]=[];const seen=new Set<string>(),cursors=new Set<string>();let after:string|null=null,complete=false
   for(let page=0;page<20;page++){
    const query=new URLSearchParams({limit:'100'});if(after)query.set('after',after)
    const result=await workflowRequest<{items:Entry[];nextCursor:string|null}>(token,`${root}/requirements/${encodeURIComponent(requirement.id)}/work-items?${query}`)
    if(seq!==generation)return
    if(!result||!Array.isArray(result.items))throw Error('invalid page')
    for(const entry of result.items){
     const item=entry?.item,id=item?.id?.value
     if(typeof id!=='string'||!id||seen.has(id)||typeof item.title!=='string'||!['TASK','DEFECT'].includes(item.type)||!['TODO','IN_PROGRESS','BLOCKED','READY_FOR_TEST','DONE'].includes(item.status)||!Number.isSafeInteger(entry.requirementVersion)||entry.requirementVersion<1)throw Error('invalid item')
     seen.add(id);if(!included.has(id))found.push({id,title:item.title,type:item.type,status:item.status,requirementId:requirement.id,requirementVersion:entry.requirementVersion})
    }
    if(result.nextCursor===null){complete=true;break}
    if(typeof result.nextCursor!=='string'||!result.nextCursor||cursors.has(result.nextCursor)||!result.items.length)throw Error('invalid cursor')
    cursors.add(result.nextCursor);after=result.nextCursor
   }
   if(!complete)throw Error('page limit exceeded')
   const existing=new Set(rows.value.map(row=>row.id));rows.value.push(...found.filter(row=>!existing.has(row.id)));index.value++
  }
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&[401,403].includes(cause.status)){reset();emit('access-denied',cause.status)}else error.value='关联工作项暂时无法核对，请重试。'}finally{if(seq===generation)busy.value=false}
}
async function include(row:Gap):Promise<void>{
 if(busy.value||actionId.value||props.navigationBlocked||!props.active||props.version.status!=='PLANNED'||!props.selection.permissions?.includes('UPDATE_WORK_ITEM'))return
 const seq=generation,token=props.accessToken,root=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`
 const itemPath=`${root}/work-items/${encodeURIComponent(row.id)}`;actionId.value=row.id;error.value=''
 try{
  const [item,link,target,source,version]=await Promise.all([
   workflowRequest<{version:number}>(token,itemPath),workflowRequest<{link:{requirementId:string;requirementVersion:number}|null}>(token,`${itemPath}/requirement-link`),
   workflowRequest<{revision:number;targetId:string|null}>(token,`${itemPath}/target-version`),workflowRequest<{targetId:string|null}>(token,`${root}/requirements/${encodeURIComponent(row.requirementId)}/target-version`),
   workflowRequest<Version>(token,`${root}/versions/${encodeURIComponent(props.version.id)}`)])
  if(seq!==generation)return
  if(link?.link?.requirementId!==row.requirementId||link.link.requirementVersion!==row.requirementVersion||source?.targetId!==props.version.id||version?.id!==props.version.id||version.revision!==props.version.revision||version.status!=='PLANNED')throw new Error('scope changed')
  if(!Number.isSafeInteger(item?.version)||item.version<1||!Number.isSafeInteger(target?.revision)||target.revision<0)throw new Error('invalid version')
  if(target.targetId===props.version.id){emit('changed');return}
  if(target.targetId!==null){error.value='该工作项已有其他目标版本，请进入详情核对。';return}
  const saved=await workflowRequest<{targetId:string;revision:number}>(token,`${itemPath}/target-version`,'PUT',{requestId:crypto.randomUUID(),expectedItemRevision:item.version,expectedLinkRevision:target.revision,targetId:version.id,targetRevision:version.revision})
  if(saved?.targetId!==version.id||saved.revision!==target.revision+1)throw new Error('unconfirmed result')
  if(seq===generation)emit('changed')
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError&&[401,403].includes(cause.status)){reset();emit('access-denied',cause.status)}else error.value='关联未确认或范围已变化，请重新核对后重试。'}finally{if(seq===generation)actionId.value=null}
}
</script>
<template><section class="gap-check" aria-label="需求工作项范围核对">
 <button type="button" class="button button-secondary" :disabled="busy || !!actionId || navigationBlocked || done" @click="check">{{ started ? '继续核对需求工作项' : '核对需求工作项范围' }}</button><button v-if="busy" type="button" class="button button-secondary" @click="stop">停止核对</button>
 <span v-if="busy" role="status">正在核对…</span><span v-else-if="started" role="status">已核对 {{index}} / {{requirements.length}} 项需求<span v-if="done"> · 完成</span></span>
 <span v-if="error" role="alert">{{error}}</span>
 <template v-if="started"><span class="workspace-meta">结果以最近一次发布检查和本次核对的数据为准。</span><p v-if="!rows.length && done" class="workspace-meta">未发现需求关联但未列入本版本的工作项。</p><div v-if="rows.length" class="gap-list"><strong>需求关联但未列入本版本 {{rows.length}} 项<span v-if="!done">（未核对完）</span></strong><ul class="requirement-linked-list"><li v-for="row in rows.slice(0,limit)" :key="row.id"><button type="button" class="record-title-button" :title="row.title" :disabled="navigationBlocked || !!actionId" @click="emit('open-work-item',row.id)">{{row.title}}</button><span>{{row.type==='TASK'?'任务':'缺陷'}} · {{({TODO:'待处理',IN_PROGRESS:'进行中',BLOCKED:'已阻塞',READY_FOR_TEST:'待测试',DONE:'已完成'} as Record<string,string>)[row.status]}} · 需求第 {{row.requirementVersion}} 版</span><button v-if="version.status==='PLANNED' && selection.permissions?.includes('UPDATE_WORK_ITEM')" type="button" class="button button-secondary" :disabled="busy || !!actionId || navigationBlocked" :aria-label="`将 ${row.title} 加入本版本`" @click="include(row)">{{actionId===row.id?'正在关联…':'加入本版本'}}</button></li></ul><button v-if="limit<rows.length" type="button" class="button button-secondary" @click="limit+=20">显示更多</button></div></template>
</section></template>
<style scoped>.gap-check{flex-basis:100%;display:flex;align-items:center;gap:8px 16px;flex-wrap:wrap;min-width:0}.gap-list{flex-basis:100%;min-width:0;max-width:760px}.gap-list li{min-width:0}.gap-list .record-title-button{min-width:0;overflow-wrap:anywhere;text-align:left}</style>
