<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {workflowRequest,WorkflowError} from '../api/workflow'
import {usePersonalListFilters} from '../personalListFilters'
type Review={id:string;artifactId:string;artifactVersion:number;title:string;requirementId:string;requirementVersion:number;status:string}
type Artifact={id:string;version:number;title:string;url:string;notes:string}
type Entry={project:{tenant:string;project:string;name:string};review:Review}
type Result={items:{project:{project:{tenantId:{value:string};localId:string};name:string};review:Review}[];incomplete:boolean}
const props=defineProps<{accessToken:string;active:boolean}>()
const emit=defineEmits<{ 'session-expired':[]; 'login-requested':[] }>()
const entries=ref<Entry[]|null>(null);const incomplete=ref(false);const limit=ref(50);const {project:projectFilter,keyword,projects,filtered,clear}=usePersonalListFilters(entries,entry=>entry.review.title);const shown=computed(()=>filtered.value.slice(0,limit.value));watch([projectFilter,keyword],()=>{limit.value=50})
const current=ref<{entry:Entry;review:Review;artifact:Artifact}|null>(null);const decision=ref('');const notes=ref('');const pending=ref<{requestId:string;decision:string;notes:string}|null>(null);const recovery=ref('');const reauth=ref(false);const busy=ref(false);const error=ref('');const notice=ref('');let generation=0
const dirty=computed(()=>!!current.value || !!pending.value)
defineExpose({canSwitchProject:()=>!busy.value && !dirty.value && !recovery.value,load})
function safeUrl(value:string):string|null{try{const u=new URL(value);return (u.protocol==='http:' || u.protocol==='https:') && !u.username && !u.password ? u.href : null}catch{return null}}
function draft():string{return dirty.value ? JSON.stringify({reviewId:current.value?.review.id,decision:decision.value,notes:notes.value,pending:pending.value},null,2) : ''}
function clearSensitive():void{entries.value=null;current.value=null;decision.value='';notes.value='';pending.value=null;incomplete.value=false}
function fail(cause:unknown):void{if(cause instanceof WorkflowError && [401,403].includes(cause.status)){const copy=draft();clearSensitive();if(copy){recovery.value=copy;reauth.value=cause.status===401}else if(cause.status===401)emit('session-expired')}error.value=cause instanceof Error ? cause.message : '成果评审暂不可用。'}
async function load():Promise<void>{
 if(!props.active || !props.accessToken || busy.value || dirty.value || recovery.value)return
 const token=props.accessToken,seq=++generation;busy.value=true;error.value='';entries.value=null;limit.value=50
 try{const result=await workflowRequest<Result>(token,'/api/v1/my/design-reviews');if(generation===seq && props.accessToken===token){entries.value=result.items.map(row=>({project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},review:row.review}));incomplete.value=result.incomplete}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
watch(()=>props.accessToken,(token,previous)=>{clear();const copy=previous && !token ? draft() : '';generation++;clearSensitive();busy.value=false;error.value='';notice.value='';recovery.value=copy;reauth.value=!!copy;if(token && props.active)void load()},{immediate:true})
watch(()=>props.active,active=>{if(active && !entries.value && !dirty.value && !busy.value && !recovery.value)void load()})
async function open(entry:Entry):Promise<void>{
 if(busy.value || dirty.value || !props.accessToken)return
 const token=props.accessToken,seq=generation,base=`/api/v1/tenants/${encodeURIComponent(entry.project.tenant)}/projects/${encodeURIComponent(entry.project.project)}/design-artifacts`;busy.value=true;error.value=''
 try{const review=await workflowRequest<Review>(token,`${base}/reviews/mine/${encodeURIComponent(entry.review.id)}`);const artifact=await workflowRequest<Artifact>(token,`${base}/${encodeURIComponent(review.artifactId)}/versions/${review.artifactVersion}`);if(generation===seq && props.accessToken===token){current.value={entry,review,artifact};decision.value='';notes.value=''}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
async function submit():Promise<void>{
 if(busy.value || !current.value || !decision.value || (decision.value==='CHANGES_REQUESTED' && !notes.value.trim()))return
 const token=props.accessToken,seq=generation,entry=current.value.entry,id=current.value.review.id,base=`/api/v1/tenants/${encodeURIComponent(entry.project.tenant)}/projects/${encodeURIComponent(entry.project.project)}/design-artifacts`;pending.value ??= {requestId:crypto.randomUUID(),decision:decision.value,notes:notes.value};busy.value=true;error.value=''
 try{await workflowRequest(token,`${base}/reviews/${encodeURIComponent(id)}/conclusion`,'POST',pending.value);if(generation!==seq || props.accessToken!==token)return;current.value=null;pending.value=null;decision.value='';notes.value='';notice.value='成果评审已提交。'}
 catch(e){if(generation===seq){if(e instanceof WorkflowError && [400,409].includes(e.status))pending.value=null;fail(e)}}finally{if(generation===seq)busy.value=false}
 if(generation===seq && !dirty.value && !recovery.value)await load()
}
</script>
<template>
<section class="content-panel personal-list" aria-label="我的成果评审">
 <div class="section-heading"><h2>我的成果评审</h2><button class="button button-secondary" :disabled="busy || dirty" @click="load">刷新</button></div>
 <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目的成果评审未能汇总，结果可能不完整。</p>
 <div v-if="recovery" class="workspace-form"><label>未保存内容<textarea :value="recovery" aria-label="未保存成果评审草稿" readonly rows="4" /></label><button v-if="reauth" class="button button-primary" @click="emit('login-requested')">重新登录</button><button v-else class="button button-secondary" @click="recovery=''">清除本地草稿</button></div>
 <p v-if="entries && !entries.length && !incomplete">暂无待处理的成果评审。</p><div v-if="entries?.length" class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="成果评审项目筛选" :disabled="busy || dirty"><option value="">全部项目</option><option v-if="projectFilter && !projects.some(item=>item.id===projectFilter)" :value="projectFilter">该项目当前没有成果评审</option><option v-for="item in projects" :key="item.id" :value="item.id">{{item.label}}</option></select></label><label>标题<input v-model="keyword" aria-label="搜索成果评审" maxlength="120" placeholder="搜索成果" :disabled="busy || dirty" /></label><button v-if="projectFilter || keyword" class="button button-secondary" type="button" aria-label="清除成果评审筛选" :disabled="busy || dirty" @click="clear">清除筛选</button></div><p v-if="entries?.length && !filtered.length">没有符合条件的成果评审。</p><div v-if="shown.length" class="personal-table-wrap"><table class="personal-table portfolio-table"><thead><tr><th>成果</th><th>项目</th><th>版本</th><th><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.review.id])"><td><strong :title="entry.review.title">{{ entry.review.title }}</strong></td><td :title="entry.project.name">{{ entry.project.name }}</td><td>第 {{ entry.review.artifactVersion }} 版</td><td><button class="button button-secondary" :disabled="busy || dirty" :aria-label="`处理成果评审 ${entry.review.title}`" @click="open(entry)">处理</button></td></tr></tbody></table></div><button v-if="entries && shown.length<filtered.length" class="button button-secondary" @click="limit+=50">显示更多</button>
 <div v-if="current" class="workspace-form"><p><strong>{{ current.artifact.title }}</strong> · 成果第 {{ current.artifact.version }} 版 · 需求第 {{ current.review.requirementVersion }} 版</p><p><a v-if="safeUrl(current.artifact.url)" :href="safeUrl(current.artifact.url)!" target="_blank" rel="noopener noreferrer">{{ current.artifact.title }}</a><span v-else>链接不可用</span></p><p v-if="current.artifact.notes" class="requirement-detail-description">{{ current.artifact.notes }}</p><label>评审结论<select v-model="decision" aria-label="成果评审结论" :disabled="busy || !!pending"><option value="" disabled>请选择</option><option value="APPROVED">通过</option><option value="CHANGES_REQUESTED">需要修改</option></select></label><label>评审说明<textarea v-model="notes" aria-label="成果评审说明" rows="3" :disabled="busy || !!pending" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !decision || (decision==='CHANGES_REQUESTED' && !notes.trim())" @click="submit">{{ pending ? '重试成果评审' : '提交成果评审' }}</button><button v-if="!pending" class="button button-secondary" :disabled="busy" @click="current=null;decision='';notes=''">取消</button></div><p v-if="pending">结果尚未确认，请重试同一请求。</p></div>
</section>
</template>
