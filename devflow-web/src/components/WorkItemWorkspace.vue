<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string }>()
const emit = defineEmits<{ 'session-expired': [] }>()
type Item = { id: { value: string }; title: string }
const tenant = ref('')
const project = ref('')
const title = ref('')
const requestId = ref<string | null>(null)
const items = ref<Item[] | null>(null)
const busy = ref(false)
const error = ref('')
const notice = ref('')
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects/${encodeURIComponent(project.value.trim())}/work-items`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !!project.value.trim() && !busy.value)
watch([tenant, project], () => { items.value = null })

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function refresh(): Promise<void> {
  if (!canQuery.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value) }
  catch (cause) { failed(cause) }
  finally { busy.value = false }
}
async function create(): Promise<void> {
  if (!canQuery.value || !title.value.trim()) return
  busy.value = true; error.value = ''; notice.value = ''
  requestId.value ??= crypto.randomUUID()
  try {
    await workflowRequest<Item>(props.accessToken, path.value, 'POST', { id: requestId.value, title: title.value })
    requestId.value = null; title.value = ''; notice.value = '工作项已创建'
    try { items.value = await workflowRequest<Item[]>(props.accessToken, path.value) }
    catch (cause) { failed(cause) }
  } catch (cause) {
    if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) requestId.value = null
    failed(cause)
  }
  finally { busy.value = false }
}
</script>

<template>
  <section id="work-item-workspace" class="content-panel ai-workspace" aria-labelledby="work-items-title">
    <div class="section-heading"><div><p class="panel-kicker">项目协作</p><h3 id="work-items-title">工作项</h3><p>创建和查看当前项目的工作项。</p></div></div>
    <form class="workspace-form" @submit.prevent="create">
      <div class="workspace-row">
        <label>租户标识<input v-model="tenant" aria-label="工作项租户标识" :disabled="busy || !!requestId" required /></label>
        <label>项目标识<input v-model="project" aria-label="工作项项目标识" :disabled="busy || !!requestId" required /></label>
      </div>
      <label>工作项标题<input v-model="title" aria-label="工作项标题" :disabled="busy || !!requestId" maxlength="255" required /></label>
      <div class="review-actions">
        <button class="button button-primary" type="submit" :disabled="!canQuery || !title.trim()">{{ busy ? '处理中…' : requestId ? '重试创建' : '创建工作项' }}</button>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !!requestId" @click="refresh">查看工作项</button>
      </div>
      <p v-if="requestId && error" class="workspace-meta">请求结果尚未确认，请重试以核对，避免重复创建。</p>
    </form>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
    <p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
    <div v-if="items" class="workspace-history" aria-label="工作项列表">
      <p>最近 100 条工作项</p>
      <p v-if="!items.length">当前项目暂无工作项。</p>
      <ul v-else><li v-for="item in items" :key="item.id.value"><span>{{ item.title }}</span></li></ul>
    </div>
  </section>
</template>
