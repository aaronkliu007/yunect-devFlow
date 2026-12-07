<script setup lang="ts">
import { onMounted, ref } from 'vue'
const props=defineProps<{ accessToken:string }>()
const emit=defineEmits<{close:[]; 'session-expired':[]}>()
type Key={id:string;name:string;scopes:string[];createdAt:string;expiresAt:string;status:'ACTIVE'|'REVOKED'|'EXPIRED'}
const keys=ref<Key[]>([]),loading=ref(false),busy=ref(false),error=ref(''),secret=ref(''),name=ref('msgFlow'),days=ref(30)
const scopes=ref<string[]>(['work-items:read','requirements:read'])
async function request(path:string,init:RequestInit={}):Promise<Response>{
  const headers=new Headers(init.headers);headers.set('Authorization',`Bearer ${props.accessToken}`)
  const response=await fetch(path,{...init,headers,cache:'no-store'})
  if(response.status===401){emit('session-expired');throw new Error('登录已过期')}
  if(!response.ok)throw new Error('操作失败，请检查输入后重试。')
  return response
}
async function load(){loading.value=true;error.value='';try{keys.value=await (await request('/api/local-auth/api-keys')).json()}catch(e){error.value=e instanceof Error?e.message:'加载失败'}finally{loading.value=false}}
async function create(){if(!name.value.trim()||!scopes.value.length)return;busy.value=true;error.value='';secret.value='';try{
  const response=await request('/api/local-auth/api-keys',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name:name.value.trim(),scopes:scopes.value,validDays:days.value})})
  secret.value=(await response.json()).secret;await load()
}catch(e){error.value=e instanceof Error?e.message:'创建失败'}finally{busy.value=false}}
async function revoke(key:Key){if(!window.confirm(`确认撤销“${key.name}”？使用该密钥的集成将无法继续访问。`))return;busy.value=true;try{await request(`/api/local-auth/api-keys/${encodeURIComponent(key.id)}`,{method:'DELETE'});await load()}catch(e){error.value=e instanceof Error?e.message:'撤销失败'}finally{busy.value=false}}
const dialog=ref<HTMLDialogElement|null>(null)
onMounted(()=>{dialog.value?.showModal();void load()})
</script>
<template>
  <dialog ref="dialog" class="api-keys-dialog" aria-labelledby="api-keys-title" @cancel.prevent="emit('close')">
    <header><h2 id="api-keys-title">API 密钥</h2><button class="button" type="button" aria-label="关闭" @click="emit('close')">×</button></header>
    <form class="key-form" @submit.prevent="create">
      <label>名称<input v-model="name" maxlength="120" required></label>
      <label>有效期<select v-model.number="days"><option :value="7">7 天</option><option :value="30">30 天</option><option :value="90">90 天</option></select></label>
      <fieldset><legend>访问范围</legend><label><input v-model="scopes" type="checkbox" value="work-items:read"> 查看工作项</label><label><input v-model="scopes" type="checkbox" value="work-items:write"> 创建工作项</label><label><input v-model="scopes" type="checkbox" value="requirements:read"> 查看需求</label><label><input v-model="scopes" type="checkbox" value="requirements:write"> 创建需求</label><label><input v-model="scopes" type="checkbox" value="test-cases:read"> 测试用例</label></fieldset>
      <button class="button button-primary" type="submit" :disabled="busy || !name.trim() || !scopes.length">创建密钥</button>
    </form>
    <div v-if="secret" class="issued" role="status"><strong>请立即复制密钥，关闭后无法再次查看</strong><input :value="secret" readonly aria-label="新建的 API 密钥" @focus="($event.target as HTMLInputElement).select()"></div>
    <p v-if="error" role="alert" class="error">{{ error }}</p><p v-if="loading">加载中…</p>
    <p v-else-if="!keys.length">暂无密钥</p>
    <table v-else><thead><tr><th>名称</th><th>访问范围</th><th>到期时间</th><th>状态</th><th><span class="sr-only">操作</span></th></tr></thead>
      <tbody><tr v-for="key in keys" :key="key.id"><td :title="key.name">{{ key.name }}</td><td>{{ key.scopes.map(s=>s==='work-items:read'?'查看工作项':s==='work-items:write'?'创建工作项':s==='requirements:read'?'查看需求':s==='requirements:write'?'创建需求':s==='test-cases:read'?'测试用例':s).join('、') }}</td><td>{{ new Date(key.expiresAt).toLocaleDateString() }}</td><td>{{ {ACTIVE:'有效',EXPIRED:'已过期',REVOKED:'已撤销'}[key.status] }}</td><td><button v-if="key.status==='ACTIVE'" class="link-button" type="button" :disabled="busy" @click="revoke(key)">撤销</button></td></tr></tbody>
    </table>
  </dialog>
</template>
<style scoped>
.api-keys-dialog{width:min(850px,calc(100vw - 40px));max-height:calc(100vh - 40px);border:1px solid #dfe5ef;border-radius:8px;padding:20px 24px;color:#263851;box-shadow:0 18px 55px #1c35552e}.api-keys-dialog::backdrop{background:#172b4d66}.api-keys-dialog header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.api-keys-dialog h2{font-size:18px;margin:0}.key-form{display:flex;align-items:end;gap:14px;flex-wrap:wrap}.key-form>label{display:grid;gap:6px}.key-form input:not([type=checkbox]),.key-form select,.issued input{border:1px solid #cdd7e5;border-radius:4px;padding:7px 9px;min-width:0}.key-form fieldset{border:0;padding:0;margin:0;display:flex;gap:12px}.key-form legend{margin-bottom:6px}.issued{margin-top:16px;background:#edf5ff;padding:12px;border-radius:4px;display:grid;gap:8px}.issued input{width:100%}.error{color:#c33}.api-keys-dialog table{width:100%;border-collapse:collapse;table-layout:fixed;margin-top:18px}.api-keys-dialog th,.api-keys-dialog td{text-align:left;border-bottom:1px solid #e9edf3;padding:10px 8px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.api-keys-dialog th:first-child{width:30%}.api-keys-dialog th:last-child{width:60px}.sr-only{position:absolute;width:1px;height:1px;overflow:hidden;clip:rect(0,0,0,0)}
</style>
