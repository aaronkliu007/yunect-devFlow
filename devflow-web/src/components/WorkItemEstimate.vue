<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { formatRecoveryDraft } from '../formatRecoveryDraft'
const props = defineProps<{ accessToken: string; tenant: string; project: string; workItemId: string; canUpdate: boolean; canViewActual?: boolean; blocked?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; 'dirty-change': [value: boolean]; 'draft-change': [value: string | null]; changed: [value: { id: { value: string }; version: number }] }>()
type Estimate = { version: number; hours: number | null }
type History = { version: number; previousHours: number | null; currentHours: number | null; actorSubject: string; occurredAt: string }
const path = computed(() => `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/work-items/${encodeURIComponent(props.workItemId)}/estimate`)
const open = ref(false); const busy = ref(false); const value = ref(''); const original = ref(''); const version = ref(0)
const error = ref(''); const notice = ref(''); const conflict = ref(false); const latest = ref<Estimate | null>(null); const history = ref<History[] | null>(null); const recovery = ref('')
const actual = ref<{ hours: number; entryCount: number } | null>(null); const actualBusy = ref(false)
const changed = computed(() => open.value && value.value !== original.value)
const dirty = computed(() => busy.value || actualBusy.value || changed.value || !!recovery.value)
const valid = computed(() => !value.value || (/^\d+(\.\d{1,2})?$/.test(value.value) && Number(value.value) > 0 && Number(value.value) <= 999999.99))
watch(dirty, value => emit('dirty-change', value), { immediate: true, flush: 'sync' })
watch([changed, value, recovery], () => emit('draft-change', recovery.value || (changed.value ? JSON.stringify({ workItemId: props.workItemId, estimatedHours: value.value || '未估算' }) : null)), { immediate: true, flush: 'sync' })
let generation = 0; let actualGeneration = 0
onBeforeUnmount(() => { generation++; actualGeneration++ })
watch(() => [props.accessToken, props.tenant, props.project, props.workItemId], () => {
  generation++; actualGeneration++; open.value = false; busy.value = false; actualBusy.value = false; actual.value = null; value.value = ''; original.value = ''; version.value = 0
  error.value = ''; notice.value = ''; conflict.value = false; latest.value = null; history.value = null; recovery.value = ''
})
watch(() => props.canViewActual, allowed => { if (!allowed) { actualGeneration++; actual.value = null; actualBusy.value = false } })
function fail(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 403) {
    if (changed.value) recovery.value = JSON.stringify({ workItemId: props.workItemId, estimatedHours: value.value || '未估算' })
    open.value = false; value.value = ''; original.value = ''; history.value = null; latest.value = null; actual.value = null
  }
  if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
  error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
}
async function show(): Promise<void> {
  if (busy.value || actualBusy.value || props.blocked || recovery.value) return
  if (open.value) { if (!changed.value) { open.value = false; history.value = null; actual.value = null }; return }
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Estimate>(token, path.value)
    if (request !== generation || token !== props.accessToken) return
    version.value = result.version; value.value = result.hours == null ? '' : String(result.hours); original.value = value.value; open.value = true; conflict.value = false; latest.value = null
  } catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
async function save(): Promise<void> {
  if (busy.value || props.blocked || !props.canUpdate || !changed.value || !valid.value || conflict.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ id: { value: string }; version: number }>(token, path.value, 'PUT', { expectedVersion: version.value, hours: value.value ? Number(value.value) : null, clear: !value.value })
    if (request !== generation || token !== props.accessToken) return
    version.value = result.version; original.value = value.value; history.value = null; notice.value = '预计工时已保存。'; emit('changed', result)
  } catch (cause) {
    if (request !== generation || token !== props.accessToken) return
    if (cause instanceof WorkflowError && cause.status === 409) { conflict.value = true; latest.value = null; error.value = '工作项已被更新，请核对最新估算。' } else fail(cause)
  } finally { if (request === generation) busy.value = false }
}
async function loadLatest(): Promise<void> {
  if (busy.value || !conflict.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''
  try { const result = await workflowRequest<Estimate>(token, path.value); if (request === generation && token === props.accessToken) latest.value = result }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
function rebase(): void { if (!latest.value) return; version.value = latest.value.version; original.value = latest.value.hours == null ? '' : String(latest.value.hours); latest.value = null; conflict.value = false; error.value = ''; notice.value = '请核对估算后保存。' }
async function loadHistory(): Promise<void> {
  if (busy.value || changed.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''
  try { const result = await workflowRequest<History[]>(token, `${path.value}/history`); if (request === generation && token === props.accessToken) history.value = result }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
async function loadActual(): Promise<void> {
  if (!props.canViewActual || busy.value || actualBusy.value) return
  const token = props.accessToken; const request = ++actualGeneration; actualBusy.value = true; actual.value = null; error.value = ''
  const timePath = `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}/time-entries/summary?workItemId=${encodeURIComponent(props.workItemId)}`
  try { const result = await workflowRequest<{ hours: number; entryCount: number }>(token, timePath); if (request === actualGeneration && token === props.accessToken && props.canViewActual) actual.value = result }
  catch (cause) { if (request === actualGeneration && token === props.accessToken) fail(cause) } finally { if (request === actualGeneration) actualBusy.value = false }
}
</script>
<template>
  <section class="workspace-form work-item-estimate" aria-label="预计工时">
    <button class="button button-secondary" type="button" :disabled="busy || actualBusy || blocked || !!recovery" @click="show">{{ open ? '收起预计工时' : '预计工时' }}</button>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="recovery"><p>权限已变化，请复制未保存的估算。</p><label>未保存的预计工时<textarea :value="formatRecoveryDraft(recovery)" aria-label="未保存的预计工时" readonly rows="3" /></label><button class="button button-secondary" type="button" @click="recovery = ''">清除已复制内容</button></div>
    <div v-if="open" class="workspace-form"><label>预计工时（小时）<input v-model="value" aria-label="预计工时（小时）" type="number" min="0.01" max="999999.99" step="0.01" :disabled="busy || !canUpdate || blocked" /></label><p v-if="!valid" class="workspace-alert">请输入大于 0 且最多两位小数的小时数，或留空表示未估算。</p>
      <div class="review-actions"><button v-if="canUpdate" class="button button-primary" type="button" :disabled="busy || actualBusy || blocked || !changed || !valid || conflict" @click="save">保存估算</button><button v-if="changed" class="button button-secondary" type="button" :disabled="busy || actualBusy" @click="value = original; conflict = false; latest = null; error = ''">放弃修改</button><button class="button button-secondary" type="button" :disabled="busy || actualBusy || changed" @click="loadHistory">查看估算记录</button><button v-if="conflict" class="button button-secondary" type="button" :disabled="busy || actualBusy" @click="loadLatest">查看最新估算</button><button v-if="canViewActual" class="button button-secondary" type="button" :disabled="busy || actualBusy" @click="loadActual">{{ actual ? '刷新工作项实际工时' : '查看工作项实际工时' }}</button></div>
      <p v-if="actualBusy" role="status">正在查询工作项实际工时…</p><p v-if="actual">工作项实际工时（查询结果）：{{ actual.hours }} 小时 · {{ actual.entryCount }} 条有效登记（不含作废）</p>
      <div v-if="latest"><p>最新预计工时：{{ latest.hours == null ? '未估算' : `${latest.hours} 小时` }}（第 {{ latest.version }} 版）</p><button class="button button-secondary" type="button" @click="rebase">基于最新版本继续</button></div>
      <div v-if="history"><p v-if="!history.length">暂无估算记录。</p><p v-for="event in history" :key="event.version">{{ event.actorSubject }} · {{ event.previousHours == null ? '未估算' : `${event.previousHours} 小时` }} → {{ event.currentHours == null ? '未估算' : `${event.currentHours} 小时` }} · {{ new Date(event.occurredAt).toLocaleString() }}</p></div>
    </div>
  </section>
</template>
