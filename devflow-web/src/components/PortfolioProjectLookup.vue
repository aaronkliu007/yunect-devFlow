<script setup lang="ts">
import {ref,watch} from 'vue'
import {WorkflowError,workflowRequest} from '../api/workflow'
import type {ProjectSelection} from '../types'
const props=defineProps<{accessToken:string;active:boolean;disabled:boolean}>()
const emit=defineEmits<{choose:[project:ProjectSelection];'session-expired':[]}>()
type Summary={project:{tenantId:{value:string};localId:string};name:string}
const open=ref(false),query=ref(''),applied=ref(''),busy=ref(false),error=ref(''),incomplete=ref(false),cursor=ref<string|null>(null),projects=ref<ProjectSelection[]>([])
let generation=0,seen=new Set<string>()
async function search(more=false):Promise<void>{
 if(!props.active||!props.accessToken||props.disabled||busy.value||more&&(!cursor.value||query.value.trim()!==applied.value))return
 const seq=++generation,token=props.accessToken,after=more?cursor.value:null;busy.value=true;error.value=''
 if(!more){projects.value=[];cursor.value=null;seen=new Set();incomplete.value=false;applied.value=query.value.trim()}
 try{
  const params=new URLSearchParams();if(applied.value)params.set('keyword',applied.value);if(after)params.set('cursor',after)
  const result=await workflowRequest<{items:Summary[];nextCursor:string|null;incomplete:boolean}>(token,`/api/v1/my/search/projects/batches${params.size?'?'+params:''}`)
  if(seq!==generation||!props.active||token!==props.accessToken)return
  if(!Array.isArray(result.items)||typeof result.incomplete!=='boolean'||result.nextCursor!==null&&typeof result.nextCursor!=='string')throw Error('invalid projects')
  const values=new Map((more?projects.value:[]).map(p=>[JSON.stringify([p.tenant,p.project]),p]))
  for(const row of result.items){const tenant=row?.project?.tenantId?.value,project=row?.project?.localId;if(typeof tenant!=='string'||!tenant||typeof project!=='string'||!project||typeof row.name!=='string')throw Error('invalid project');values.set(JSON.stringify([tenant,project]),{tenant,project,name:row.name})}
  projects.value=[...values.values()];incomplete.value ||= result.incomplete
  if(result.nextCursor&&seen.has(result.nextCursor)){cursor.value=null;incomplete.value=true}else{cursor.value=result.nextCursor;if(cursor.value)seen.add(cursor.value)}
 }catch(cause){if(seq!==generation)return;if(cause instanceof WorkflowError && (cause.status===401 || cause.status===403)){projects.value=[];cursor.value=null;if(cause.status===401)emit('session-expired')}error.value='项目查询失败，请重试。'}finally{if(seq===generation)busy.value=false}
}
function choose(project:ProjectSelection):void{if(props.disabled)return;generation++;open.value=false;busy.value=false;emit('choose',project)}
function toggle():void{if(open.value){generation++;busy.value=false;open.value=false;return}open.value=true;void search()}
watch(()=>[props.active,props.accessToken],()=>{generation++;open.value=false;busy.value=false;projects.value=[];cursor.value=null;error.value='';query.value='';applied.value=''})
</script>

<template>
 <div class="portfolio-project-lookup">
  <button class="button button-secondary" type="button" :disabled="disabled" :title="disabled?'请先完成当前操作或重试未确认的请求':undefined" :aria-expanded="open" @click="toggle">{{open?'收起项目查询':'按项目查询'}}</button>
  <div v-if="open" class="portfolio-project-lookup__panel">
   <form class="portfolio-criteria portfolio-project-lookup__search" @submit.prevent="search()"><label>项目名称或编号 <input v-model="query" aria-label="查询项目名称或编号" maxlength="120" /></label><button class="button button-primary" type="submit" :disabled="busy || disabled">查询</button></form>
   <p v-if="busy" role="status">正在查询项目…</p><p v-if="error" role="alert">{{error}}</p><p v-if="incomplete" role="status">部分项目暂不可用，请重试。</p>
   <ul v-if="projects.length" class="portfolio-project-lookup__results"><li v-for="project in projects" :key="JSON.stringify([project.tenant,project.project])"><button class="button button-secondary" type="button" :disabled="disabled || busy || query.trim()!==applied" :title="`${project.name} · ${project.tenant}/${project.project}`" @click="choose(project)">{{project.name}} <span>{{project.tenant}} / {{project.project}}</span></button></li></ul>
   <p v-else-if="!busy && !error && !cursor && !incomplete">没有匹配的项目。</p>
   <p v-else-if="!busy && !error && cursor">当前批次没有匹配项目，可继续加载。</p>
   <button v-if="cursor" class="button button-secondary" type="button" :disabled="busy || disabled || query.trim()!==applied" @click="search(true)">加载更多项目</button>
  </div>
 </div>
</template>

<style scoped>
.portfolio-project-lookup{margin:8px 0}.portfolio-project-lookup__panel{margin-top:8px;padding:12px;border:1px solid var(--border,#e4e9f0);border-radius:4px}.portfolio-project-lookup__search{display:flex;align-items:end;gap:8px;flex-wrap:wrap}.portfolio-project-lookup__results{display:flex;flex-wrap:wrap;gap:8px;list-style:none;margin:10px 0;padding:0}.portfolio-project-lookup__results li{min-width:0;max-width:100%}.portfolio-project-lookup__results button{max-width:100%;white-space:normal;overflow-wrap:anywhere;text-align:left}.portfolio-project-lookup__results span{color:#68798a;font-size:12px}
</style>
