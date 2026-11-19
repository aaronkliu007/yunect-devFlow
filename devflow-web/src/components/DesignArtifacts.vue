<script setup lang="ts">
import { computed,ref,watch } from 'vue'
import { workflowRequest,WorkflowError } from '../api/workflow'
import type { ProjectSelection } from '../types'
type Member={issuer:string;subject:string}
type Review={id:string;artifactId:string;artifactVersion:number;reviewerIssuer:string;reviewerSubject:string;status:string;decision:string|null;notes:string|null}
type Artifact={id:string;version:number;requirementId:string;requirementVersion:number;title:string;url:string;notes:string;actorIssuer:string;actorSubject:string;createdAt:string}
type Page<T>={items:T[];nextCursor:string|null}
type HistoryPage={items:Artifact[];nextCursor:number|null}
const props=defineProps<{accessToken:string;selection:ProjectSelection;requirement:{id:string;version:number;title:string}}>()
const emit=defineEmits<{ 'access-denied':[status:number,draft:string] }>()
const path=computed(()=>`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}/design-artifacts`)
const canEdit=computed(()=>!!props.selection.permissions?.includes('EDIT_REQUIREMENT'))
const reviewArtifact=ref<Artifact|null>(null);const reviews=ref<Review[]|null>(null);const reviewCursor=ref<string|null>(null);const reviewRequest=ref<Artifact|null>(null);const reviewerQuery=ref('');const reviewers=ref<Member[]|null>(null);const reviewersIncomplete=ref(false);const reviewer=ref<Member|null>(null);const pendingReview=ref<{id:string;artifactVersion:number;reviewerIssuer:string;reviewerSubject:string}|null>(null);
const items=ref<Artifact[]|null>(null);const cursor=ref<string|null>(null);const history=ref<Artifact[]|null>(null);const historyId=ref('');const historyCursor=ref<number|null>(null)
const creating=ref(false);const editing=ref<Artifact|null>(null);const title=ref('');const url=ref('');const notes=ref('');const requestId=ref<string|null>(null);const busy=ref(false);const error=ref('');const notice=ref('');let generation=0
const dirty=computed(()=>creating.value || !!editing.value || !!requestId.value || !!reviewRequest.value || !!pendingReview.value)
defineExpose({canClose:()=>!busy.value && !dirty.value,draftSnapshot:()=>draft()})
function safeUrl(value:string):string|null{try{const u=new URL(value);return (u.protocol==='http:' || u.protocol==='https:') && !u.username && !u.password ? u.href : null}catch{return null}}
function draft():string{return dirty.value ? JSON.stringify(reviewRequest.value ? {artifactId:reviewRequest.value.id,reviewer:reviewer.value,pendingReview:pendingReview.value} : {title:title.value,url:url.value,notes:notes.value,requestId:requestId.value,artifactId:editing.value?.id,expectedVersion:editing.value?.version},null,2) : ''}
function fail(cause:unknown):void{if(cause instanceof WorkflowError && [401,403].includes(cause.status)){const copy=draft();items.value=null;history.value=null;reviewArtifact.value=null;reviews.value=null;reviewRequest.value=null;reviewers.value=null;reviewer.value=null;pendingReview.value=null;creating.value=false;editing.value=null;title.value='';url.value='';notes.value='';requestId.value=null;emit('access-denied',cause.status,copy)}error.value=cause instanceof Error ? cause.message : '成果暂不可用。'}
async function load(more=false):Promise<void>{
 if(busy.value || dirty.value || (more && !cursor.value))return
 const token=props.accessToken,base=path.value,req=props.requirement.id,seq=generation,after=more ? cursor.value : null;busy.value=true;error.value=''
 try{const params=new URLSearchParams({requirementId:req});if(after)params.set('after',after);const page=await workflowRequest<Page<Artifact>>(token,`${base}?${params}`);if(generation===seq && props.accessToken===token && path.value===base && props.requirement.id===req){const prior=more ? items.value ?? [] : [];const seen=new Set(prior.map(x=>x.id));items.value=[...prior,...page.items.filter(x=>!seen.has(x.id))];cursor.value=page.nextCursor}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
watch(()=>[props.accessToken,path.value,props.requirement.id],()=>{generation++;items.value=null;history.value=null;reviewArtifact.value=null;reviews.value=null;reviewRequest.value=null;reviewers.value=null;reviewer.value=null;pendingReview.value=null;creating.value=false;editing.value=null;requestId.value=null;title.value='';url.value='';notes.value='';busy.value=false;void load()},{immediate:true})
function edit(item?:Artifact):void{if(busy.value || dirty.value || !canEdit.value)return;creating.value=!item;editing.value=item ?? null;title.value=item?.title ?? '';url.value=item?.url ?? '';notes.value=item?.notes ?? '';error.value=''}
function cancel():void{if(busy.value || requestId.value)return;creating.value=false;editing.value=null;title.value='';url.value='';notes.value='';error.value=''}
async function save():Promise<void>{
 if(busy.value || !canEdit.value || !title.value.trim() || !safeUrl(url.value.trim()))return
 const token=props.accessToken,base=path.value,req=props.requirement,seq=generation,item=editing.value;busy.value=true;error.value=''
 const content={requirementId:req.id,requirementVersion:req.version,title:title.value.trim(),url:url.value.trim(),notes:notes.value}
 try{if(item)await workflowRequest(token,`${base}/${encodeURIComponent(item.id)}`,'PUT',{...content,expectedVersion:item.version});else{requestId.value ??= crypto.randomUUID();await workflowRequest(token,base,'POST',{...content,id:requestId.value})}if(generation!==seq || props.accessToken!==token || path.value!==base)return;creating.value=false;editing.value=null;requestId.value=null;title.value='';url.value='';notes.value='';notice.value='设计成果已保存。'}
 catch(e){if(generation===seq){if(e instanceof WorkflowError && [400,409].includes(e.status))requestId.value=null;fail(e);if(e instanceof WorkflowError && e.status===409)error.value+=' 请复制当前修改并刷新后核对。'}}finally{if(generation===seq)busy.value=false}
 if(generation===seq && !dirty.value)await load()
}
async function showReviews(item:Artifact,more=false):Promise<void>{
 if(busy.value || dirty.value || !canEdit.value || (more && (!reviewCursor.value || reviewArtifact.value?.id!==item.id)))return
 const token=props.accessToken,base=path.value,seq=generation,after=more ? reviewCursor.value : null;busy.value=true;error.value=''
 try{const page=await workflowRequest<Page<Review>>(token,`${base}/${encodeURIComponent(item.id)}/reviews${after ? `?after=${encodeURIComponent(after)}` : ''}`);if(generation===seq && props.accessToken===token && path.value===base){const prior=more ? reviews.value ?? [] : [];const seen=new Set(prior.map(x=>x.id));reviews.value=[...prior,...page.items.filter(x=>!seen.has(x.id))];reviewArtifact.value=item;reviewCursor.value=page.nextCursor}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
function startReview():void{if(busy.value || dirty.value || !reviewArtifact.value || !canEdit.value)return;reviewRequest.value=reviewArtifact.value;reviewer.value=null;reviewers.value=null;reviewersIncomplete.value=false;reviewerQuery.value=''}
async function searchReviewers():Promise<void>{
 if(busy.value || !reviewRequest.value || !canEdit.value)return
 const token=props.accessToken,base=path.value,seq=generation,project=`/api/v1/tenants/${encodeURIComponent(props.selection.tenant)}/projects/${encodeURIComponent(props.selection.project)}`;busy.value=true;error.value=''
 try{const data=await workflowRequest<{members:Member[];incomplete:boolean}>(token,`${project}/members/choices?query=${encodeURIComponent(reviewerQuery.value.trim())}`);if(generation===seq && props.accessToken===token && path.value===base){reviewers.value=data.members;reviewersIncomplete.value=data.incomplete}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
async function requestReview():Promise<void>{
 if(busy.value || !reviewRequest.value || !reviewer.value || !canEdit.value)return
 const token=props.accessToken,base=path.value,seq=generation,item=reviewRequest.value;pendingReview.value ??= {id:crypto.randomUUID(),artifactVersion:item.version,reviewerIssuer:reviewer.value.issuer,reviewerSubject:reviewer.value.subject};busy.value=true;error.value=''
 try{await workflowRequest(token,`${base}/${encodeURIComponent(item.id)}/reviews`,'POST',pendingReview.value);if(generation!==seq || props.accessToken!==token || path.value!==base)return;reviewRequest.value=null;pendingReview.value=null;reviewer.value=null;reviewers.value=null;notice.value='成果评审已发起。'}
 catch(e){if(generation===seq){if(e instanceof WorkflowError && [400,409].includes(e.status))pendingReview.value=null;fail(e)}}finally{if(generation===seq)busy.value=false}
 if(generation===seq && !dirty.value)await showReviews(item)
}
async function showHistory(item:Artifact,more=false):Promise<void>{
 if(busy.value || dirty.value || (more && (!historyCursor.value || historyId.value!==item.id)))return
 const token=props.accessToken,base=path.value,seq=generation,before=more ? historyCursor.value : null;busy.value=true;error.value=''
 try{const page=await workflowRequest<HistoryPage>(token,`${base}/${encodeURIComponent(item.id)}/versions${before ? `?before=${before}` : ''}`);if(generation===seq && props.accessToken===token && path.value===base){history.value=more ? [...(history.value ?? []),...page.items] : page.items;historyId.value=item.id;historyCursor.value=page.nextCursor}}
 catch(e){if(generation===seq)fail(e)}finally{if(generation===seq)busy.value=false}
}
</script>
<template>
<section class="requirement-linked design-artifacts" aria-label="设计成果">
 <div class="section-heading"><strong>设计成果</strong><div class="review-actions"><button class="button button-secondary" :disabled="busy || dirty" @click="load()">刷新</button><button v-if="canEdit" class="button button-primary" :disabled="busy || dirty" @click="edit()">添加设计成果</button></div></div>
 <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
 <div v-if="creating || editing" class="workspace-form"><p>关联需求第 {{ requirement.version }} 版</p><label>成果名称<input v-model="title" aria-label="成果名称" maxlength="255" :disabled="busy || !!requestId" /></label><label>成果链接<input v-model="url" aria-label="成果链接" maxlength="2048" :disabled="busy || !!requestId" placeholder="https://" /></label><label>成果说明<textarea v-model="notes" aria-label="成果说明" rows="2" :disabled="busy || !!requestId" /></label><div class="review-actions"><button class="button button-primary" :disabled="busy || !title.trim() || !safeUrl(url.trim())" @click="save">{{ requestId ? '重试保存' : '保存成果' }}</button><button v-if="!requestId" class="button button-secondary" :disabled="busy" @click="cancel">取消</button></div><p v-if="requestId">结果尚未确认，请重试同一请求。</p></div>
 <p v-if="items && !items.length">暂无设计成果。</p><div v-if="items?.length" class="design-artifact-list"><div v-for="item in items" :key="item.id" class="design-artifact-row"><div class="design-artifact-info"><a v-if="safeUrl(item.url)" :href="safeUrl(item.url)!" target="_blank" rel="noopener noreferrer" :title="item.title">{{ item.title }}</a><strong v-else :title="item.title">{{ item.title }}</strong><small>成果第 {{ item.version }} 版 · 需求第 {{ item.requirementVersion }} 版</small><p v-if="item.notes" class="design-artifact-notes">{{ item.notes }}</p></div><div class="design-artifact-actions"><button v-if="canEdit" class="button button-secondary" :disabled="busy || dirty" :aria-label="`评审成果 ${item.title}`" @click="showReviews(item)">评审</button><button v-if="canEdit" class="button button-secondary" :disabled="busy || dirty" :aria-label="`更新成果 ${item.title}`" @click="edit(item)">更新</button><button class="button button-secondary" :disabled="busy || dirty" :aria-label="`成果版本 ${item.title}`" @click="showHistory(item)">版本</button></div></div></div><button v-if="cursor" class="button button-secondary" :disabled="busy || dirty" @click="load(true)">加载更多成果</button>
 <div v-if="reviewRequest" class="workspace-form"><p>评审 {{ reviewRequest.title }} · 第 {{ reviewRequest.version }} 版</p><div class="workspace-row"><label>搜索评审人<input v-model="reviewerQuery" aria-label="搜索成果评审人" :disabled="busy || !!pendingReview" /></label><button class="button button-secondary" :disabled="busy || !!pendingReview" @click="searchReviewers">搜索成果评审人</button></div><p v-if="reviewersIncomplete">结果较多，请输入更完整的账号。</p><p v-if="reviewers && !reviewers.length && !reviewersIncomplete">没有可选择的项目成员。</p><div v-if="reviewers" class="review-actions"><button v-for="member in reviewers" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary" :disabled="busy || !!pendingReview" :title="member.issuer" :aria-label="`选择成果评审人 ${member.subject}（${member.issuer}）`" @click="reviewer=member">{{ member.subject }}</button></div><p v-if="reviewer">评审人：{{ reviewer.subject }}</p><div class="review-actions"><button class="button button-primary" :disabled="busy || !reviewer" @click="requestReview">{{ pendingReview ? '重试发起成果评审' : '确认发起成果评审' }}</button><button v-if="!pendingReview" class="button button-secondary" :disabled="busy" @click="reviewRequest=null;reviewer=null;reviewers=null">取消</button></div><p v-if="pendingReview">结果尚未确认，请重试同一请求。</p></div>
 <div v-if="reviews && reviewArtifact" class="workspace-history"><div class="section-heading"><strong>{{ reviewArtifact.title }} · 评审记录</strong><button class="button button-primary" :disabled="busy || dirty" @click="startReview">发起成果评审</button></div><p v-if="!reviews.length">暂无评审记录。</p><div v-for="row in reviews" :key="row.id" class="requirement-detail-description">{{ row.reviewerSubject }}（{{ row.reviewerIssuer }}） · 第 {{ row.artifactVersion }} 版 · {{ row.status==='PENDING' ? '待评审' : row.decision==='APPROVED' ? '通过' : '需要修改' }}<span v-if="row.notes"> · {{ row.notes }}</span></div><button v-if="reviewCursor" class="button button-secondary" :disabled="busy || dirty" @click="showReviews(reviewArtifact,true)">加载更多评审记录</button></div>
 <div v-if="history" class="workspace-history"><strong>成果版本</strong><p v-if="!history.length">暂无版本记录。</p><p v-for="item in history" :key="item.version" class="requirement-detail-description">第 {{ item.version }} 版 · 需求第 {{ item.requirementVersion }} 版 · {{ item.actorSubject }} · {{ item.createdAt }} UTC · <a v-if="safeUrl(item.url)" :href="safeUrl(item.url)!" target="_blank" rel="noopener noreferrer">{{ item.title }}</a><span v-else>{{ item.title }}</span><span v-if="item.notes"> · {{ item.notes }}</span></p><button v-if="historyCursor" class="button button-secondary" :disabled="busy || dirty" @click="showHistory({id:historyId} as Artifact,true)">加载更早版本</button></div>
</section>
</template>
