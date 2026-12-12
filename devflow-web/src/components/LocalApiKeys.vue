<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
const props=defineProps<{ accessToken:string }>()
const emit=defineEmits<{close:[]; 'session-expired':[]; 'context-changed':[operation:'create'|'revoke'|'issued'|null]}>()
type Key={id:string;name:string;scopes:string[];createdAt:string;expiresAt:string;status:'ACTIVE'|'REVOKED'|'EXPIRED'}
const keys=ref<Key[]>([]),loaded=ref(false),loading=ref(false),busy=ref(false),error=ref(''),secret=ref(''),name=ref('msgFlow'),days=ref(30)
const scopes=ref<string[]>(['work-items:read','requirements:read'])
const scopeText=(values:string[])=>values.map(s=>s==='work-items:read'?'查看工作项':s==='work-items:write'?'创建工作项':s==='requirements:read'?'查看需求':s==='requirements:write'?'创建需求':s==='test-cases:read'?'测试用例':s).join('、')
const createdTime=(value:string)=>{const date=new Date(value);return Number.isNaN(date.getTime())?'创建时间未知':date.toLocaleString('zh-CN',{hour12:false})}
let live=true,loadGeneration=0,operation:'create'|'revoke'|null=null
function invalidate(){live=false;loadGeneration++;secret.value='';keys.value=[];loaded.value=false;error.value=''}
watch(()=>props.accessToken,()=>{const pending=secret.value?'issued':operation;invalidate();emit('context-changed',pending);emit('close')},{flush:'sync'})
onBeforeUnmount(invalidate)
async function request(path:string,init:RequestInit={}):Promise<Response>{
  const headers=new Headers(init.headers);headers.set('Authorization',`Bearer ${props.accessToken}`)
  const response=await fetch(path,{...init,headers,cache:'no-store'})
  if(!live)throw new Error('session changed')
  if(response.status===401){emit('session-expired');throw new Error('登录已过期')}
  if(!response.ok)throw new Error('操作失败，请检查输入后重试。')
  return response
}
async function load(){const current=++loadGeneration;loading.value=true;error.value='';try{const result=await (await request('/api/local-auth/api-keys')).json();if(!Array.isArray(result))throw new Error('密钥列表暂不可用，请重试。');if(live&&current===loadGeneration){keys.value=result;loaded.value=true}}catch(e){if(live&&current===loadGeneration){keys.value=[];loaded.value=false;error.value=e instanceof Error?e.message:'加载失败'}}finally{if(live&&current===loadGeneration)loading.value=false}}
async function create(){if(!live||busy.value||!name.value.trim()||!scopes.value.length)return;busy.value=true;operation='create';error.value='';secret.value='';try{
  const response=await request('/api/local-auth/api-keys',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:name.value.trim(),scopes:scopes.value,validDays:days.value})})
  const created=await response.json();if(!live)return;if(typeof created?.secret!=='string'||!created.secret)throw new Error('invalid response');secret.value=created.secret;operation=null;await load()
}catch(e){if(live)error.value=e instanceof Error&&e.message==='登录已过期'?e.message:'创建结果未确认，密钥可能已生成。请先检查密钥列表并撤销无法使用的密钥，再重新创建。'}finally{operation=null;if(live)busy.value=false}}
async function revoke(key:Key){if(!live||busy.value||!window.confirm(`确认撤销“${key.name}”？\n创建时间：${createdTime(key.createdAt)}\n密钥标识：${key.id}\n使用该密钥的集成将无法继续访问。`))return;busy.value=true;operation='revoke';try{await request(`/api/local-auth/api-keys/${encodeURIComponent(key.id)}`,{method:'DELETE'});if(live)await load()}catch(e){if(live)error.value=e instanceof Error&&e.message==='登录已过期'?e.message:'撤销结果未确认，请刷新密钥列表核对。'}finally{operation=null;if(live)busy.value=false}}
const dialog=ref<HTMLDialogElement|null>(null)
onMounted(()=>{dialog.value?.showModal();void load()})
</script>
<template>
  <dialog ref="dialog" class="api-keys-dialog" aria-labelledby="api-keys-title" @cancel.prevent="!busy && emit('close')">
    <header><h2 id="api-keys-title">API 密钥</h2><button class="button" type="button" aria-label="关闭" :disabled="busy" @click="emit('close')">×</button></header>
    <form class="key-form" @submit.prevent="create">
      <label>名称<input v-model="name" maxlength="120" required></label>
      <label>有效期<select v-model.number="days"><option :value="7">7 天</option><option :value="30">30 天</option><option :value="90">90 天</option></select></label>
      <fieldset><legend>访问范围</legend><label><input v-model="scopes" type="checkbox" value="work-items:read"> 查看工作项</label><label><input v-model="scopes" type="checkbox" value="work-items:write"> 创建工作项</label><label><input v-model="scopes" type="checkbox" value="requirements:read"> 查看需求</label><label><input v-model="scopes" type="checkbox" value="requirements:write"> 创建需求</label><label><input v-model="scopes" type="checkbox" value="test-cases:read"> 测试用例</label></fieldset>
      <button class="button button-primary" type="submit" :disabled="busy || !name.trim() || !scopes.length">创建密钥</button>
    </form>
    <div v-if="secret" class="issued" role="status"><strong>请立即复制密钥，关闭后无法再次查看</strong><input :value="secret" readonly aria-label="新建的 API 密钥" @focus="($event.target as HTMLInputElement).select()"></div>
    <button class="button" type="button" :disabled="loading || busy" @click="load">刷新密钥列表</button>
    <p v-if="error" role="alert" class="error">{{ error }}</p><p v-if="loading">加载中…</p>
    <p v-else-if="loaded && !keys.length">暂无密钥</p>
    <table v-else-if="loaded"><thead><tr><th>名称</th><th>访问范围</th><th>到期时间</th><th>状态</th><th><span class="sr-only">操作</span></th></tr></thead>
      <tbody><tr v-for="key in keys" :key="key.id"><td><span class="key-name" :title="key.name">{{ key.name }}</span><small class="key-meta" :title="`创建时间：${createdTime(key.createdAt)} · 密钥标识：${key.id}`">{{ createdTime(key.createdAt) }} · {{ key.id }}</small></td><td :title="scopeText(key.scopes)">{{ scopeText(key.scopes) }}</td><td>{{ new Date(key.expiresAt).toLocaleDateString() }}</td><td>{{ {ACTIVE:'有效',EXPIRED:'已过期',REVOKED:'已撤销'}[key.status] }}</td><td><button v-if="key.status==='ACTIVE'" class="link-button" type="button" :aria-label="`撤销 ${key.name} ${key.id}`" :disabled="busy" @click="revoke(key)">撤销</button></td></tr></tbody>
    </table>
  </dialog>
</template>
<style scoped>
.api-keys-dialog{width:min(850px,calc(100vw - 40px));max-height:calc(100vh - 40px);border:1px solid #dfe5ef;border-radius:8px;padding:20px 24px;color:#263851;box-shadow:0 18px 55px #1c35552e}.api-keys-dialog::backdrop{background:#172b4d66}.api-keys-dialog header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.api-keys-dialog h2{font-size:18px;margin:0}.key-form{display:flex;align-items:end;gap:14px;flex-wrap:wrap}.key-form>label{display:grid;gap:6px}.key-form input:not([type=checkbox]),.key-form select,.issued input{border:1px solid #cdd7e5;border-radius:4px;padding:7px 9px;min-width:0}.key-form fieldset{border:0;padding:0;margin:0;display:flex;gap:12px}.key-form legend{margin-bottom:6px}.issued{margin-top:16px;background:#edf5ff;padding:12px;border-radius:4px;display:grid;gap:8px}.issued input{width:100%}.error{color:#c33}.api-keys-dialog table{width:100%;border-collapse:collapse;table-layout:fixed;margin-top:18px}.api-keys-dialog th,.api-keys-dialog td{text-align:left;border-bottom:1px solid #e9edf3;padding:10px 8px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.api-keys-dialog th:first-child{width:30%}.api-keys-dialog th:last-child{width:60px}.key-name,.key-meta{display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.key-meta{margin-top:3px;color:#687890;font-size:12px}.sr-only{position:absolute;width:1px;height:1px;overflow:hidden;clip:rect(0,0,0,0)}
</style>
