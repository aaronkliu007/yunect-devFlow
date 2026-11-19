<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
const props = defineProps<{ accessToken: string; tenant: string; project: string; workItemId: string; title: string; canLog: boolean }>()
const emit = defineEmits<{ 'session-expired': []; 'dirty-change': [value: boolean]; close: [] }>()
type Entry = { id: string; workItemId: { value: string }; workDate: string; hours: number; activity: string; description: string }
type Request = { id: string; workItemId: string; workDate: string; hours: number; activity: string; description: string }
const date = ref(''); const hours = ref(''); const activity = ref('研发'); const description = ref('')
const pending = ref<Request | null>(null); const busy = ref(false); const error = ref(''); const notice = ref(''); const entries = ref<Entry[] | null>(null)
const dirty = computed(() => busy.value || !!pending.value || !!date.value || !!hours.value || !!description.value || activity.value !== '研发')
watch(dirty, value => emit('dirty-change', value), { immediate: true })
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/time-entries`)
const valid = computed(() => !!date.value && !!activity.value.trim() && Number(hours.value) > 0 && Number(hours.value) <= 24 && /^\d+(\.\d{1,2})?$/.test(hours.value))
function fail(cause: unknown) { if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired'); error.value = cause instanceof Error ? cause.message : '操作失败，请重试。' }
async function save() {
  if (busy.value || !props.canLog || (!pending.value && !valid.value)) return
  pending.value ??= { id: crypto.randomUUID(), workItemId: props.workItemId, workDate: date.value, hours: Number(hours.value), activity: activity.value.trim(), description: description.value.trim() }
  busy.value = true; error.value = ''; notice.value = ''
  try { await workflowRequest(props.accessToken, path.value, 'POST', pending.value); pending.value = null; date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; entries.value = null; notice.value = '工时已登记。' }
  catch (cause) { fail(cause) } finally { busy.value = false }
}
async function load() {
  if (busy.value) return
  busy.value = true; error.value = ''
  try { entries.value = await workflowRequest<Entry[]>(props.accessToken, path.value) } catch (cause) { fail(cause) } finally { busy.value = false }
}
function discard() {
  if (busy.value || pending.value) return
  date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; emit('close')
}
function abandonPending() {
  if (busy.value || !pending.value) return
  if (window.confirm('登记可能已经成功。请先记录编号并核对个人工时记录，确认放弃本次核对吗？')) {
    pending.value = null; date.value = ''; hours.value = ''; activity.value = '研发'; description.value = ''; emit('close')
  }
}
</script>
<template>
  <section class="workspace-form" aria-label="工时登记">
    <h4>工时 · {{ title }}</h4>
    <p class="workspace-meta">登记当前工作项的实际工时；记录仅显示本人的最近 100 条。</p>
    <p v-if="error" role="alert">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
    <form v-if="canLog" class="workspace-form" @submit.prevent="save">
      <div class="workspace-row"><label>工作日期<input v-model="date" aria-label="工作日期" type="date" :disabled="busy || !!pending" required /></label><label>登记小时<input v-model="hours" aria-label="登记小时" type="number" min="0.01" max="24" step="0.01" :disabled="busy || !!pending" required /></label></div>
      <label>工作类型<input v-model="activity" aria-label="工作类型" maxlength="80" :disabled="busy || !!pending" required /></label>
      <label>工作内容<textarea v-model="description" aria-label="工作内容" maxlength="1000" :disabled="busy || !!pending" rows="2" /></label>
      <p v-if="pending">登记结果尚未确认，重试将使用同一记录编号，避免重复登记。登记编号：{{ pending.id }}</p>
      <div class="review-actions"><button class="button button-primary" type="submit" :disabled="busy || (!pending && !valid)">{{ pending ? '重试登记' : '登记工时' }}</button></div>
    </form>
    <div class="review-actions"><button class="button button-secondary" type="button" :disabled="busy" @click="load">查看我的登记记录</button><button class="button button-secondary" type="button" :disabled="dirty" @click="emit('close')">关闭</button><button v-if="dirty && !pending && !busy" class="button button-secondary" type="button" @click="discard">放弃未提交内容</button><button v-if="pending" class="button button-secondary" type="button" :disabled="busy" @click="abandonPending">放弃核对并关闭</button></div>
    <template v-if="entries"><p v-if="!entries.length">当前项目暂无登记记录。</p><ul v-else><li v-for="entry in entries" :key="entry.id">{{ entry.workDate }} · {{ entry.hours }} 小时 · {{ entry.activity }} · {{ entry.description || '无说明' }} <span :title="entry.workItemId.value">（工作项 {{ entry.workItemId.value }}）</span></li></ul></template>
  </section>
</template>
