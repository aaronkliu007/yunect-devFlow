<script setup lang="ts">
import {onMounted,ref} from 'vue'
const props=defineProps<{accessToken:string}>()
const emit=defineEmits<{close:[];'session-expired':[];'password-changed':[]}>()
const dialog=ref<HTMLDialogElement|null>(null),current=ref(''),replacement=ref(''),confirmation=ref(''),busy=ref(false),error=ref('')
onMounted(()=>dialog.value?.showModal())
async function submit(){
 if(busy.value||!current.value||replacement.value.length<12||replacement.value!==confirmation.value)return
 busy.value=true;error.value=''
 try {
  const response=await fetch('/api/local-auth/password',{method:'POST',headers:{Authorization:`Bearer ${props.accessToken}`,'Content-Type':'application/json'},body:JSON.stringify({currentPassword:current.value,newPassword:replacement.value}),cache:'no-store'})
  if(response.status===401){emit('session-expired');return}
  if(!response.ok){error.value='修改失败，请检查当前密码和新密码规则。';return}
  current.value='';replacement.value='';confirmation.value='';emit('password-changed')
 } catch {error.value='修改结果未确认，请尝试使用新密码重新登录核对。'}
 finally {busy.value=false}
}
</script>
<template>
 <dialog ref="dialog" class="password-dialog" aria-labelledby="password-title" @cancel.prevent="!busy && emit('close')">
  <header><h2 id="password-title">修改密码</h2><button class="button" type="button" aria-label="关闭" :disabled="busy" @click="emit('close')">×</button></header>
  <form @submit.prevent="submit">
   <label>当前密码<input v-model="current" type="password" autocomplete="current-password" maxlength="1024" required></label>
   <label>新密码<input v-model="replacement" type="password" autocomplete="new-password" minlength="12" maxlength="1024" required></label>
   <label>确认新密码<input v-model="confirmation" type="password" autocomplete="new-password" minlength="12" maxlength="1024" required></label>
   <small>至少 12 个字符，包含字母和数字。修改后需要重新登录；API 密钥不受影响。</small>
   <p v-if="confirmation && replacement !== confirmation" role="alert">两次输入的新密码不一致。</p>
   <p v-if="error" role="alert">{{ error }}</p>
   <button class="button button-primary" type="submit" :disabled="busy || !current || replacement.length < 12 || replacement !== confirmation">{{ busy ? '正在修改…' : '修改密码' }}</button>
  </form>
 </dialog>
</template>
<style scoped>
.password-dialog{width:min(500px,calc(100vw - 40px));border:1px solid #dfe5ef;border-radius:8px;padding:20px 24px;color:#263851;box-shadow:0 18px 55px #1c35552e}.password-dialog::backdrop{background:#172b4d66}.password-dialog header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.password-dialog h2{font-size:18px;margin:0}.password-dialog form{display:grid;gap:14px}.password-dialog label{display:grid;gap:6px}.password-dialog input{width:100%;min-width:0;border:1px solid #cdd7e5;border-radius:4px;padding:8px}.password-dialog small{color:#687890}.password-dialog p{color:#b42318;margin:0}.password-dialog .button-primary{justify-self:start}
</style>
