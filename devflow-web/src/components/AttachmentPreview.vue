<script setup lang="ts">
import {computed,nextTick,onBeforeUnmount,ref,watch} from 'vue'

const props=withDefaults(defineProps<{accessToken:string;url:string;filename:string;length:number;disabled?:boolean;active?:boolean}>(),{active:true})
const emit=defineEmits<{'access-denied':[status:number]}>()
const type=computed(()=>{const name=props.filename.toLowerCase();return name.endsWith('.txt')?'text':name.endsWith('.png')?'png':name.endsWith('.jpg')||name.endsWith('.jpeg')?'jpeg':null})
const limit=computed(()=>type.value==='text'?1024*1024:10*1024*1024)
const available=computed(()=>!!type.value && Number.isSafeInteger(props.length) && props.length>=0 && props.length<=limit.value)
const open=ref(false),loading=ref(false),error=ref(''),content=ref(''),imageUrl=ref('');let generation=0
const trigger=ref<HTMLButtonElement|null>(null),closeButton=ref<HTMLButtonElement|null>(null)
function close():void{generation++;open.value=false;loading.value=false;content.value='';error.value='';if(imageUrl.value)URL.revokeObjectURL(imageUrl.value);imageUrl.value=''}
watch(()=>[props.accessToken,props.url,props.active],()=>{if(props.active===false || open.value)close()},{flush:'sync'})
onBeforeUnmount(close)
function bytes(blob:Blob):Promise<ArrayBuffer>{return new Promise((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(reader.result as ArrayBuffer);reader.onerror=()=>reject(new Error('文件读取失败。'));reader.readAsArrayBuffer(blob)})}
async function show():Promise<void>{
 if(!available.value || props.disabled || props.active===false || loading.value)return
 close();open.value=true;loading.value=true;void nextTick(()=>{if(open.value)closeButton.value?.focus()});const seq=generation,kind=type.value,token=props.accessToken,url=props.url
 try{
  const response=await fetch(url,{headers:{Authorization:`Bearer ${token}`}})
  if(seq!==generation)return
  if(!response.ok){if(response.status===401 || response.status===403){close();emit('access-denied',response.status);return}throw new Error('预览暂不可用，请重试。')}
  const blob=await response.blob();if(seq!==generation)return
  if(blob.size>limit.value)throw new Error('文件超过预览大小限制。')
  const data=await bytes(blob);if(seq!==generation)return
  if(kind==='text'){content.value=new TextDecoder('utf-8').decode(data);return}
  const signature=new Uint8Array(data);const valid=kind==='png'?signature.length>=8 && [137,80,78,71,13,10,26,10].every((v,i)=>signature[i]===v):signature.length>=3 && signature[0]===255 && signature[1]===216 && signature[2]===255
  if(!valid)throw new Error('文件内容与图片格式不符。')
  imageUrl.value=URL.createObjectURL(new Blob([data],{type:kind==='png'?'image/png':'image/jpeg'}))
 }catch(cause){if(seq===generation)error.value=cause instanceof Error?cause.message:'预览暂不可用，请重试。'}finally{if(seq===generation)loading.value=false}
}
</script>
<template>
 <button v-if="available" ref="trigger" type="button" class="button button-secondary" :disabled="disabled" :aria-label="`预览附件 ${filename}`" @click="show">预览</button>
 <Teleport to="body"><div v-if="open" class="attachment-preview-backdrop" @keydown.esc.stop="close(); trigger?.focus()" @keydown.tab.prevent="closeButton?.focus()"><section class="attachment-preview-dialog" role="dialog" aria-modal="true" :aria-label="`预览 ${filename}`"><header><strong :title="filename">{{filename}}</strong><button ref="closeButton" type="button" class="button button-secondary" aria-label="关闭预览" @click="close(); trigger?.focus()">关闭</button></header><p v-if="loading" role="status">正在加载…</p><p v-else-if="error" role="alert">{{error}}</p><img v-else-if="imageUrl" :src="imageUrl" :alt="filename" /><pre v-else>{{content}}</pre></section></div></Teleport>
</template>
