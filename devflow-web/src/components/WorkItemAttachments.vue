<script setup lang="ts">
import {ref} from 'vue'
import TestExecutionEvidence from './TestExecutionEvidence.vue'
import type {ProjectSelection} from '../types'
withDefaults(defineProps<{accessToken:string;selection:ProjectSelection;workItemId:string;blocked?:boolean;active?:boolean}>(),{active:true})
const emit=defineEmits<{'access-denied':[status:number,copy:string];'dirty-change':[value:boolean]}>()
const child=ref<InstanceType<typeof TestExecutionEvidence>|null>(null)
defineExpose({canClose:()=>child.value?.canClose() ?? true,draftSnapshot:()=>child.value?.draftSnapshot() ?? ''})
</script>
<template><TestExecutionEvidence ref="child" :active="active" :access-token="accessToken" :selection="selection" :work-item-id="workItemId" :blocked="blocked" @access-denied="(status,copy)=>emit('access-denied',status,copy)" @dirty-change="emit('dirty-change',$event)" /></template>
