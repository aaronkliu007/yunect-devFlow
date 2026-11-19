<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import type { PersonalTestOpen, TestAssignment } from '../testAssignments'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [entry: PersonalTestOpen] }>()
type Result = { items: { project: { project: { tenantId: {value:string}; localId:string }; name:string }; assignment:TestAssignment }[]; incomplete:boolean }
const entries=ref<PersonalTestOpen[] | null>(null); const visibleLimit=ref(50); const shown=computed(()=>entries.value?.slice(0,visibleLimit.value) ?? []); const loading=ref(false); const incomplete=ref(false); const error=ref(''); let generation=0
async function load(): Promise<void> {
  if (!props.active || !props.accessToken) return
  const current=++generation; visibleLimit.value=50; loading.value=true; error.value=''; entries.value=null; incomplete.value=false
  try { const result=await workflowRequest<Result>(props.accessToken,'/api/v1/my/test-assignments'); if (generation===current) { entries.value=result.items.map(row=>({project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},assignment:row.assignment})); incomplete.value=result.incomplete } }
  catch (cause) { if (generation===current) { if (cause instanceof WorkflowError && cause.status===401) emit('session-expired'); else error.value=cause instanceof Error ? cause.message : '测试待办暂不可用。' } }
  finally { if (generation===current) loading.value=false }
}
function invalidateProject(tenant:string, project:string):void { generation++; loading.value=false; entries.value=entries.value?.filter(x=>x.project.tenant!==tenant || x.project.project!==project) ?? null; incomplete.value=true }
defineExpose({ load, invalidateProject })
watch(()=>[props.active,props.accessToken],()=>{ generation++; entries.value=null; error.value=''; loading.value=false; if (props.active && props.accessToken) void load() },{immediate:true})
</script>
<template>
  <section class="content-panel personal-list" aria-label="我的测试待办">
    <div class="section-heading"><h2>我的测试待办</h2><button class="button button-secondary" type="button" :disabled="loading" @click="load">刷新</button></div>
    <p v-if="loading" role="status">正在汇总测试待办…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目或测试待办未能汇总，当前结果可能不完整。</p>
    <p v-if="entries && !entries.length && !incomplete">暂无待执行的测试。</p>
    <div v-if="entries?.length" class="personal-table-wrap"><table class="personal-table portfolio-table" aria-label="待执行测试"><thead><tr><th scope="col">用例</th><th scope="col">项目</th><th scope="col">版本</th><th scope="col">计划完成</th><th scope="col"><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.assignment.id])"><td><strong :title="entry.assignment.title">{{ entry.assignment.title }}</strong></td><td :title="entry.project.name">{{ entry.project.name }}</td><td>第 {{ entry.assignment.caseVersion }} 版</td><td>{{ entry.assignment.dueDate || '—' }}</td><td><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`处理测试 ${entry.assignment.title}`" @click="emit('open',entry)">处理</button></td></tr></tbody></table></div>
    <button v-if="entries && shown.length < entries.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
  </section>
</template>
