<script setup lang="ts">
import {onBeforeUnmount,onMounted,ref,watch} from 'vue'
const props=defineProps<{accessToken:string}>()
const emit=defineEmits<{close:[];'session-expired':[]}>()
const dialog=ref<HTMLDialogElement|null>(null),name=ref(''),saved=ref(''),busy=ref(false),error=ref(''),notice=ref(''),loaded=ref(false)
let generation=0
onMounted(()=>dialog.value?.showModal())
onBeforeUnmount(()=>{generation++})
async function load():Promise<void>{
 const seq=++generation,token=props.accessToken;busy.value=true;error.value='';loaded.value=false;name.value='';saved.value=''
 try{const response=await fetch('/api/local-auth/profile',{headers:{Authorization:`Bearer ${token}`},cache:'no-store'});if(seq!==generation)return;if(response.status===401){emit('session-expired');return}if(!response.ok)throw Error();const profile=await response.json();if(seq!==generation)return;if(typeof profile?.displayName!=='string')throw Error();name.value=profile.displayName;saved.value=profile.displayName;loaded.value=true}catch{if(seq===generation)error.value='资料暂不可用，请重试。'}finally{if(seq===generation)busy.value=false}
}
watch(()=>props.accessToken,()=>{notice.value='';void load()},{immediate:true})
async function submit():Promise<void>{
 if(busy.value||!loaded.value)return;const token=props.accessToken,seq=generation,value=name.value;busy.value=true;error.value='';notice.value=''
 try{const response=await fetch('/api/local-auth/profile',{method:'PUT',headers:{Authorization:`Bearer ${token}`,'Content-Type':'application/json'},body:JSON.stringify({displayName:value}),cache:'no-store'});if(seq!==generation)return;if(response.status===401){emit('session-expired');return}if(!response.ok)throw Error();const result=await response.json();if(seq!==generation)return;if(typeof result?.displayName!=='string')throw Error();name.value=result.displayName;saved.value=result.displayName;notice.value='显示名称已更新。'}catch{if(seq===generation)error.value='保存未确认，请重试或重新打开核对。'}finally{if(seq===generation)busy.value=false}
}
function close():void{if(!busy.value && (name.value===saved.value || window.confirm('放弃尚未保存的显示名称？')))emit('close')}
</script>
<template><dialog ref="dialog" class="profile-dialog" aria-labelledby="profile-title" @cancel.prevent="close"><header><h2 id="profile-title">个人资料</h2><button type="button" class="button" aria-label="关闭" :disabled="busy" @click="close">×</button></header><p v-if="error" role="alert">{{error}} <button v-if="!loaded" type="button" class="button" :disabled="busy" @click="load">重试</button></p><p v-if="notice" role="status">{{notice}}</p><form v-if="loaded" @submit.prevent="submit"><label>显示名称<input v-model="name" maxlength="80" autocomplete="name" :disabled="busy"></label><small>用于项目内显示；留空时使用登录名。此名称对账号加入的所有项目生效。</small><button type="submit" class="button button-primary" :disabled="busy || name===saved">保存</button></form><p v-else-if="busy" role="status">正在加载…</p></dialog></template>
<style scoped>.profile-dialog{width:min(500px,calc(100vw - 40px));border:1px solid #dfe5ef;border-radius:8px;padding:20px 24px;color:#263851;box-shadow:0 18px 55px #1c35552e}.profile-dialog::backdrop{background:#172b4d66}.profile-dialog header{display:flex;align-items:center;justify-content:space-between;margin-bottom:18px}.profile-dialog h2{font-size:18px;margin:0}.profile-dialog form,.profile-dialog label{display:grid;gap:10px}.profile-dialog input{width:100%;min-width:0;border:1px solid #cdd7e5;border-radius:4px;padding:8px}.profile-dialog small{color:#687890}.profile-dialog .button-primary{justify-self:start}</style>
