<script setup lang="ts">
import {computed,ref} from 'vue'
import DeliveryCapacitySnapshots from './DeliveryCapacitySnapshots.vue'
import DeliveryWeeklySnapshots from './DeliveryWeeklySnapshots.vue'
const props=defineProps<{accessToken:string;active:boolean;capacityEnabled:boolean;weeklyEnabled:boolean}>()
const emit=defineEmits<{'session-expired':[]}>()
const selected=ref<'capacity'|'weekly'>('capacity')
const effective=computed(()=>selected.value==='capacity'&&props.capacityEnabled?'capacity':selected.value==='weekly'&&props.weeklyEnabled?'weekly':props.capacityEnabled?'capacity':'weekly')
</script>
<template><section aria-label="快照中心"><div v-if="capacityEnabled && weeklyEnabled" class="snapshot-type"><select v-model="selected" aria-label="快照类型"><option value="capacity">项目容量日快照</option><option value="weekly">项目周报快照</option></select></div><DeliveryCapacitySnapshots v-if="capacityEnabled" v-show="effective==='capacity'" :access-token="accessToken" :active="active&&effective==='capacity'" @session-expired="emit('session-expired')"/><DeliveryWeeklySnapshots v-if="weeklyEnabled" v-show="effective==='weekly'" :access-token="accessToken" :active="active&&effective==='weekly'" @session-expired="emit('session-expired')"/></section></template>
<style scoped>.snapshot-type{margin-bottom:12px}</style>
