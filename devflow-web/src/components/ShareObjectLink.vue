<script setup lang="ts">
import {ref,watch} from 'vue'
import {objectLink,type ObjectKind} from '../objectLink'
const props=defineProps<{tenant:string;project:string;id:string;kind:ObjectKind}>()
const fallback=ref(''),notice=ref('');let generation=0
watch(()=>[props.tenant,props.project,props.id,props.kind],()=>{generation++;fallback.value='';notice.value=''})
async function copy():Promise<void>{const current=++generation;fallback.value='';notice.value='';let value='';try{value=objectLink(`${window.location.origin}${window.location.pathname}`,props.kind,props.tenant,props.project,props.id);await navigator.clipboard.writeText(value);if(current===generation)notice.value='链接已复制。'}catch{if(current!==generation)return;if(value){fallback.value=value;notice.value='请手工复制链接。'}else notice.value='链接暂不可用。'}}
</script>
<template><span class="share-object"><button class="button button-secondary" type="button" @click="copy">复制链接</button><span v-if="notice" class="workspace-meta" role="status">{{notice}}</span><label v-if="fallback">对象链接<input :value="fallback" aria-label="对象链接" readonly @focus="($event.target as HTMLInputElement).select()" /></label></span></template>
<style scoped>.share-object{display:inline-flex;align-items:center;gap:8px;flex-wrap:wrap;min-width:0}.share-object input{max-width:100%}</style>
