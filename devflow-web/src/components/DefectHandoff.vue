<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { formatRecoveryDraft } from '../formatRecoveryDraft'
const props = withDefaults(defineProps<{ accessToken: string; tenant: string; project: string; workItemId: string; version: number; status: string; blocked?: boolean; allowSubmit?:boolean }>(),{allowSubmit:true})
const emit = defineEmits<{ 'session-expired': []; 'scope-denied': []; 'workflow-stale': []; 'dirty-change': [value: boolean]; 'draft-change': [value: string | null]; changed: [value: { id: { value: string }; status: string; version: number }]; refreshed: [value: { id: { value: string }; status: string; version: number }]; cancel: [] }>()
type Member = { issuer: string; subject: string; displayName?:string|null }
const base = computed(() => `/api/v1/tenants/${encodeURIComponent(props.tenant)}/projects/${encodeURIComponent(props.project)}`)
const path = computed(() => `${base.value}/work-items/${encodeURIComponent(props.workItemId)}`)
const query = ref(''); const members = ref<Member[] | null>(null); const incomplete = ref(false); const selected = ref<Member | null>(null)
const cursor = ref<string | null>(null); const done = ref(false); const applied = ref('')
const busy = ref(false); const error = ref(''); const notice = ref(''); const conflict = ref(false); const recovery = ref('')
const dirty = computed(() => busy.value || !!selected.value || !!recovery.value)
watch(dirty, value => emit('dirty-change', value), { immediate: true, flush: 'sync' })
watch([selected, recovery], () => emit('draft-change', recovery.value || (selected.value ? JSON.stringify({ workItemId: props.workItemId, reviewer: selected.value }) : null)), { immediate: true, deep: true, flush: 'sync' })
let generation = 0
onBeforeUnmount(() => { generation++ })
watch(() => [props.accessToken, props.tenant, props.project, props.workItemId], () => { generation++; query.value = ''; members.value = null; selected.value = null; incomplete.value = false; busy.value = false; error.value = ''; notice.value = ''; conflict.value = false; recovery.value = '' })
watch(query, () => { members.value = null; incomplete.value = false; cursor.value = null; done.value = false })
function fail(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 403) { if (selected.value) recovery.value = JSON.stringify({ workItemId: props.workItemId, reviewer: selected.value }); selected.value = null; members.value = null; incomplete.value = false; cursor.value = null; done.value = false; emit('scope-denied') }
  if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
  error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
}
async function search(): Promise<void> {
  if (busy.value || props.blocked || recovery.value) return
  const token = props.accessToken; const request = ++generation; const text = query.value.trim(); busy.value = true; error.value = ''; members.value = null; incomplete.value = false; cursor.value = null; done.value = false; applied.value = text
  try { const result = await workflowRequest<{ members: Member[]; incomplete: boolean }>(token, `${base.value}/members/choices?purpose=verification&query=${encodeURIComponent(text)}`); if (request === generation && token === props.accessToken && query.value.trim() === text) { members.value = result.members; incomplete.value = result.incomplete } }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
async function more(): Promise<void> {
  if (busy.value || props.blocked || recovery.value || !incomplete.value || done.value || query.value.trim() !== applied.value) return
  const token = props.accessToken; const request = ++generation; const text = applied.value; const previous = cursor.value; busy.value = true; error.value = ''
  try { const params = new URLSearchParams({query:text}); if (previous !== null) params.set('after',previous); const result = await workflowRequest<{members:Member[];nextCursor:string|null}>(token,`${base.value}/members/local-verification-choices?${params}`)
    if (request !== generation || token !== props.accessToken || query.value.trim() !== text) return
    if (!Array.isArray(result.members) || result.members.some(m => typeof m?.issuer !== 'string' || typeof m?.subject !== 'string') || (result.nextCursor !== null && (typeof result.nextCursor !== 'string' || !result.nextCursor || result.nextCursor === previous))) throw new Error('复测人员分页暂不可用。')
    const combined = new Map((members.value ?? []).map(m => [JSON.stringify([m.issuer,m.subject]),m])); result.members.forEach(m => combined.set(JSON.stringify([m.issuer,m.subject]),m)); members.value = [...combined.values()]; cursor.value = result.nextCursor; done.value = result.nextCursor === null
  } catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
onMounted(() => { void search() })
async function submit(): Promise<void> {
  if (busy.value || props.blocked || !props.allowSubmit || !selected.value || conflict.value || props.status !== 'IN_PROGRESS') return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ id: { value: string }; status: string; version: number }>(token, `${path.value}/submit-verification`, 'POST', { expectedVersion: props.version, reviewerIssuer: selected.value.issuer, reviewerSubject: selected.value.subject })
    if (request !== generation || token !== props.accessToken) return
    selected.value = null; notice.value = '已提交复测。'; emit('changed', result)
  } catch (cause) {
    if (request !== generation || token !== props.accessToken) return
    if (cause instanceof WorkflowError && cause.status === 409) { conflict.value = true; error.value = '工作项已被更新，请核对最新状态。' }
    else if (cause instanceof WorkflowError && cause.status === 400) {error.value = '复测人员不可用、状态或流程规则已变化，请核对后重试。';emit('workflow-stale')}
    else fail(cause)
  } finally { if (request === generation) busy.value = false }
}
async function refresh(): Promise<void> {
  if (busy.value || !conflict.value) return
  const token = props.accessToken; const request = ++generation; busy.value = true; error.value = ''
  try { const item = await workflowRequest<{ id: { value: string }; status: string; version: number }>(token, path.value); if (request === generation && token === props.accessToken) { emit('refreshed', item); conflict.value = false; notice.value = '已更新状态，请核对后继续。' } }
  catch (cause) { if (request === generation && token === props.accessToken) fail(cause) } finally { if (request === generation) busy.value = false }
}
</script>
<template>
  <section class="workspace-form defect-handoff" aria-label="提交复测">
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="recovery"><p>权限已变化，请复制未提交的负责人信息。</p><label>未提交的复测负责人<textarea :value="formatRecoveryDraft(recovery)" aria-label="未提交的复测负责人" readonly rows="3" /></label><button class="button button-secondary" type="button" @click="recovery = ''">清除已复制内容</button></div>
    <template v-if="!recovery && status === 'IN_PROGRESS'"><div class="workspace-row"><label>搜索复测人员<input v-model="query" aria-label="搜索复测人员" maxlength="120" :disabled="busy || blocked" @keydown.enter.prevent="search" /></label><button class="button button-secondary" type="button" :disabled="busy || blocked" @click="search">搜索</button></div>
      <p v-if="busy" role="status">正在处理…</p><p v-if="members && !members.length && !incomplete">没有找到具备复测权限的成员。</p><p v-if="incomplete">结果可能不完整。 <button v-if="!done" class="button button-secondary" type="button" :disabled="busy || blocked" @click="more">查找更多本地复测人员</button><span v-else>本地复测人员已查找完毕。</span></p>
      <div v-if="members?.length" class="review-actions"><button v-for="member in members" :key="JSON.stringify([member.issuer,member.subject])" class="button button-secondary member-choice" type="button" :disabled="busy || blocked" :aria-label="`选择 ${member.displayName || member.subject}（${member.issuer}）`" :title="`${member.displayName || member.subject} · ${member.issuer}`" @click="selected = member">{{ member.displayName || member.subject }} · {{ member.issuer }}</button></div>
      <p v-if="selected" class="handoff-selection" :title="`${selected.subject} · ${selected.issuer}`">已选择：{{ selected.displayName || selected.subject }} · {{ selected.issuer }}</p>
      <div class="review-actions"><button class="button button-primary" type="button" :disabled="busy || blocked || !allowSubmit || !selected || conflict" @click="submit">确认提交复测</button><button v-if="conflict" class="button button-secondary" type="button" :disabled="busy" @click="refresh">查看最新状态</button><button class="button button-secondary" type="button" :disabled="busy" @click="emit('cancel')">取消</button></div>
    </template>
    <button v-if="status !== 'IN_PROGRESS' || recovery" class="button button-secondary" type="button" :disabled="busy || !!recovery" @click="emit('cancel')">关闭</button>
  </section>
</template>
