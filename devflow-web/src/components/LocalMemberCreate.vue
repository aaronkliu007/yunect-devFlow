<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { WorkflowError,workflowRequest } from '../api/workflow'
const props=defineProps<{accessToken:string}>()
const emit=defineEmits<{close:[];'session-expired':[];'context-changed':[pending:boolean]}>()
type Tenant={id:{value:string};name:string}
type Member={id:string;username:string;displayName?:string;status:'ACTIVE'|'SUSPENDED';administrator?:boolean}
const dialog=ref<HTMLDialogElement|null>(null),tenants=ref<Tenant[]>([]),tenant=ref(''),allowed=ref(false),username=ref(''),displayName=ref(''),password=ref(''),busy=ref(false),message=ref(''),tenantWarning=ref('')
const permissionState=ref<'idle'|'checking'|'allowed'|'denied'|'error'>('idle')
const section=ref<'create'|'members'>('create'),members=ref<Member[]>([]),nextCursor=ref<string|null>(null),listBusy=ref(false),listError=ref('')
const entryMode=ref<'new'|'existing'>('new')
const memberSearch=ref(''),appliedMemberSearch=ref(''),searchIncomplete=ref(false)
let generation=0
let memberGeneration=0
let seenMemberCursors=new Set<string>()
let live=true
let creating=false
function invalidate(){live=false;generation++;memberGeneration++;allowed.value=false;tenants.value=[];members.value=[];tenant.value='';username.value='';displayName.value='';password.value='';message.value='';tenantWarning.value='';nextCursor.value=null;searchIncomplete.value=false}
watch(()=>props.accessToken,()=>{const pending=creating;invalidate();emit('context-changed',pending);emit('close')},{flush:'sync'})
onBeforeUnmount(invalidate)
function clearMemberAccess(){memberGeneration++;members.value=[];nextCursor.value=null;searchIncomplete.value=false;listBusy.value=false;listError.value='';allowed.value=false;permissionState.value='denied'}
function failed(error:unknown){if(error instanceof WorkflowError&&error.status===401)emit('session-expired');message.value='操作未完成，请检查权限和输入后重试。'}
function changeTenant(event:Event){
 const select=event.target as HTMLSelectElement,next=select.value
 if(next===tenant.value)return
 if((username.value||displayName.value||password.value)&&!window.confirm('切换租户将清空尚未提交的账号信息，确定切换？')){select.value=tenant.value;return}
 username.value='';displayName.value='';password.value='';tenant.value=next
}
onMounted(async()=>{dialog.value?.showModal();busy.value=true;try{const result=await workflowRequest<{items:Tenant[];incomplete:boolean}>(props.accessToken,'/api/v1/my/tenants');if(!live)return;tenants.value=result.items;if(result.items.length===1)tenant.value=result.items[0]!.id.value;if(result.incomplete)tenantWarning.value='租户列表不完整，请联系管理员。'}catch(error){if(live)failed(error)}finally{if(live)busy.value=false}})
watch(tenant,async value=>{const current=++generation;memberGeneration++;members.value=[];nextCursor.value=null;memberSearch.value='';appliedMemberSearch.value='';listBusy.value=false;listError.value='';section.value='create';allowed.value=false;permissionState.value=value?'checking':'idle';message.value='';if(!value)return;try{const response=await fetch(`/api/v1/tenants/${encodeURIComponent(value)}/local-members/capability`,{headers:{Authorization:`Bearer ${props.accessToken}`},cache:'no-store'});if(current!==generation)return;if(response.status===401)emit('session-expired');if(!response.ok)throw new Error('unavailable');const result=await response.json();if(current===generation){allowed.value=result.canManage===true;permissionState.value=allowed.value?'allowed':'denied'}}catch{if(current===generation){permissionState.value='error';message.value='无法检查成员管理权限。'}}})
async function create(){
 if(!allowed.value||busy.value||!username.value.trim()||(entryMode.value==='new'&&password.value.length<12))return
 busy.value=true;creating=true;message.value='';const existing=entryMode.value==='existing'
 try{
  const response=await fetch(`/api/v1/tenants/${encodeURIComponent(tenant.value)}/local-members${existing?'/existing':''}`,{method:'POST',headers:{Authorization:`Bearer ${props.accessToken}`,'Content-Type':'application/json'},body:JSON.stringify(existing?{username:username.value.trim()}:{username:username.value.trim(),password:password.value,...(displayName.value.trim()?{displayName:displayName.value.trim()}:{})}),cache:'no-store'})
  if(!live)return
  if(response.status===401){emit('session-expired');return}
  if(response.status===403){clearMemberAccess();return}
  if(!response.ok){
   if(response.status>=400&&response.status<500&&response.status!==408){message.value=existing?'添加失败，请检查账号或成员状态。':'创建失败，请检查账号是否重复或密码规则。';return}
   throw new Error('result unknown')
  }
  const created=await response.json();if(!live)return
  if(typeof created?.username!=='string'||!created.username)throw new Error('invalid response')
  message.value=`账号 ${created.username} ${existing?'已加入当前租户':'已创建'}。请在项目成员设置中授予项目权限。`;username.value='';displayName.value='';password.value=''
 }catch{if(live)message.value=`${existing?'添加':'创建'}结果未确认，操作可能已成功。重试前请在成员列表中核对该账号；如无法确认，请联系管理员。`}
 finally{creating=false;if(live)busy.value=false}
}
async function loadMembers(more=false){
 if(!allowed.value||listBusy.value||busy.value)return
 const current=++memberGeneration,selected=tenant.value,cursor=more?nextCursor.value:null;listBusy.value=true;listError.value=''
 if(!more){members.value=[];nextCursor.value=null;searchIncomplete.value=false;seenMemberCursors=new Set()}
 try {const params=new URLSearchParams();if(appliedMemberSearch.value)params.set('query',appliedMemberSearch.value);if(cursor)params.set('after',cursor);const query=appliedMemberSearch.value?`/search?${params}`:cursor?`?${params}`:'';const response=await fetch(`/api/v1/tenants/${encodeURIComponent(selected)}/local-members${query}`,{headers:{Authorization:`Bearer ${props.accessToken}`},cache:'no-store'});if(current!==memberGeneration)return;if(response.status===401){clearMemberAccess();emit('session-expired');return}if(response.status===403){clearMemberAccess();return}if(!response.ok)throw new Error('unavailable');const page=await response.json();if(current!==memberGeneration)return;if(!Array.isArray(page.items)||page.items.length>50 || appliedMemberSearch.value && (typeof page.incomplete!=='boolean'||page.nextCursor!=null && (typeof page.nextCursor!=='string'||!page.nextCursor) || page.incomplete!==!!page.nextCursor))throw new Error('invalid');if(page.nextCursor && (seenMemberCursors.has(page.nextCursor)||page.nextCursor===cursor))throw new Error('repeated cursor');const prior=new Set((more?members.value:[]).map(member=>member.id));if(page.items.some((item:Member)=>!item?.id || prior.has(item.id) || (prior.add(item.id),false)))throw new Error('duplicate member');members.value=more?[...members.value,...page.items]:page.items;nextCursor.value=page.nextCursor||null;if(nextCursor.value)seenMemberCursors.add(nextCursor.value);searchIncomplete.value=page.incomplete===true}
 catch{if(current===memberGeneration)listError.value='成员列表暂时不可用，请重试。'}finally{if(current===memberGeneration)listBusy.value=false}
}
function selectSection(value:'create'|'members'){section.value=value;message.value='';if(value==='members')void loadMembers()}
function searchMembers(){if(busy.value||!allowed.value)return;memberGeneration++;listBusy.value=false;appliedMemberSearch.value=memberSearch.value.trim();void loadMembers()}
async function changeMember(member:Member,restore=false){
 if(busy.value||listBusy.value||member.administrator||member.status!==(restore?'SUSPENDED':'ACTIVE'))return
 const prompt=restore?`恢复 ${member.username} 后，尚有效的项目授权、登录会话和 API 密钥可再次使用。确定恢复？`:`确定停用 ${member.username} 在当前租户的成员资格？`
 if(!window.confirm(prompt))return
 const current=memberGeneration,selected=tenant.value;busy.value=true;listError.value=''
 try{const response=await fetch(`/api/v1/tenants/${encodeURIComponent(selected)}/local-members/${encodeURIComponent(member.id)}/${restore?'restore':'suspend'}`,{method:'POST',headers:{Authorization:`Bearer ${props.accessToken}`},cache:'no-store'});if(current!==memberGeneration)return;if(response.status===401){clearMemberAccess();emit('session-expired');return}if(response.status===403){clearMemberAccess();return}if(!response.ok)throw new Error('failed');member.status=restore?'ACTIVE':'SUSPENDED'}
 catch{if(current===memberGeneration)listError.value='操作结果未确认，请刷新成员列表核对。'}finally{busy.value=false}
}
</script>
<template>
 <dialog ref="dialog" class="member-dialog" aria-labelledby="member-dialog-title" @cancel.prevent="!busy && emit('close')">
  <header><h2 id="member-dialog-title">成员管理</h2><button class="button" type="button" aria-label="关闭" :disabled="busy" @click="emit('close')">×</button></header>
  <label>租户<select :value="tenant" :disabled="busy" required @change="changeTenant"><option value="">请选择租户</option><option v-for="item in tenants" :key="item.id.value" :value="item.id.value">{{ item.name }}</option></select></label>
  <template v-if="allowed">
   <nav class="member-tabs" aria-label="成员管理"><button type="button" :disabled="busy" :aria-pressed="section==='create'" @click="selectSection('create')">添加成员</button><button type="button" :disabled="busy" :aria-pressed="section==='members'" @click="selectSection('members')">成员列表</button></nav>
   <form v-if="section==='create'" @submit.prevent="create"><label>添加方式<select v-model="entryMode" :disabled="busy" @change="password='';displayName='';message=''"><option value="new">新建账号</option><option value="existing">添加已有账号</option></select></label><label>登录名<input v-model="username" maxlength="64" pattern="[a-z0-9][a-z0-9._-]{0,63}" autocomplete="off" required></label><template v-if="entryMode==='new'"><label>显示名称（可选）<input v-model="displayName" maxlength="80" autocomplete="off"></label><label>初始密码<input v-model="password" type="password" minlength="12" maxlength="1024" autocomplete="new-password" required></label><small>至少 12 个字符，包含字母和数字。</small></template><button class="button button-primary" type="submit" :disabled="busy || !username.trim() || (entryMode==='new' && password.length < 12)">{{ entryMode==='new'?'创建账号':'添加到租户' }}</button></form>
   <section v-else aria-label="成员列表"><form class="member-search" @submit.prevent="searchMembers"><label>查找成员<input v-model="memberSearch" maxlength="80" placeholder="输入登录名或显示名称"></label><button class="button" type="submit" :disabled="busy">查找</button></form><p class="member-hint">停用仅影响当前租户的成员资格。</p><p v-if="searchIncomplete" role="status">搜索尚未结束，可继续搜索更多成员。</p><p v-if="listError" role="alert">{{ listError }} <button type="button" class="link-button" @click="loadMembers(!!nextCursor)">重试</button></p><p v-if="listBusy" role="status">加载中…</p><p v-else-if="!members.length && !listError && !searchIncomplete">{{ appliedMemberSearch ? '未找到该成员' : '暂无成员' }}</p><table v-if="members.length"><thead><tr><th>显示名称</th><th>登录名</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="member in members" :key="member.id"><td :title="member.displayName || undefined">{{ member.displayName && member.displayName !== member.username ? member.displayName : '—' }}</td><td :title="member.username">{{ member.username }}</td><td>{{ member.status==='ACTIVE'?'正常':'已停用' }}<span v-if="member.administrator"> · 管理员</span></td><td><button v-if="!member.administrator" class="link-button" type="button" :aria-label="`${member.status==='ACTIVE'?'停用':'恢复'} ${member.username}`" :disabled="busy || listBusy" @click="changeMember(member,member.status==='SUSPENDED')">{{ member.status==='ACTIVE'?'停用':'恢复' }}</button></td></tr></tbody></table><button v-if="nextCursor" class="button" type="button" :disabled="listBusy || busy" @click="loadMembers(true)">{{ appliedMemberSearch ? '继续搜索' : '加载更多' }}</button></section>
  </template>
  <p v-else-if="permissionState === 'checking'" role="status">正在检查成员管理权限…</p><p v-else-if="permissionState === 'denied'">当前账号没有该租户的成员管理权限。</p>
  <p v-if="tenantWarning" role="status">{{ tenantWarning }}</p><p v-if="message" role="status">{{ message }}</p>
 </dialog>
</template>
<style scoped>.member-dialog{width:min(600px,calc(100vw - 40px));max-height:calc(100vh - 40px);border:1px solid #dfe5ef;border-radius:8px;padding:20px 24px;color:#263851;box-shadow:0 18px 55px #1c35552e}.member-dialog::backdrop{background:#172b4d66}.member-dialog header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.member-dialog h2{font-size:18px;margin:0}.member-dialog form{display:grid;gap:14px}.member-dialog label{display:grid;gap:6px}.member-dialog input,.member-dialog select{width:100%;min-width:0;border:1px solid #cdd7e5;border-radius:4px;padding:8px}.member-dialog small,.member-hint{color:#687890}.member-dialog .button-primary{justify-self:start}.member-tabs{display:flex;gap:16px;margin:16px 0;border-bottom:1px solid #e5eaf0}.member-tabs button{padding:8px 0;border:0;border-bottom:2px solid transparent;background:transparent;color:#687890;cursor:pointer}.member-tabs button[aria-pressed=true]{color:#1769dc;border-bottom-color:#1769dc}.member-dialog table{width:100%;table-layout:fixed;border-collapse:collapse}.member-dialog th,.member-dialog td{text-align:left;padding:9px 6px;border-bottom:1px solid #e5eaf0}.member-dialog th:first-child{width:46%}.member-dialog th:last-child{width:70px}.member-dialog td:first-child{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.member-dialog section>button{margin-top:12px}</style>
