<script setup lang="ts">
import { ListTodo, RefreshCw } from '@lucide/vue'

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import type { ProjectSelection } from '../types'
import { beijingDate, validDueDate } from '../planDates'
import { knownWorkItemStatus } from '../workItemStatus'
import {useObjectNumbers} from '../useObjectNumbers'
const props = withDefaults(defineProps<{ accessToken: string; selection?: ProjectSelection | null; enabled: boolean; publicNumberEnabled?:boolean; canChooseProject?: boolean; hideHeading?: boolean; overview?: boolean; active?: boolean; serverUnfinishedEnabled?:boolean; serverUnfinishedPlansEnabled?:boolean; itemAction?:'处理'|'登记工时' }>(), { active: true, itemAction:'处理' })
const emit = defineEmits<{ 'session-expired': []; 'scope-denied': []; 'choose-project': []; open: [id: string] }>()
type Item = { id: { value: string }; title: string; status: 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'; type?: 'TASK' | 'DEFECT'; priority?:string; dueDate?:string|null; blockReason?:string|null }
type Page = { items: Item[]; nextCursor: string | null }
type PlanPage = {items:{item:Item;priority:string;dueDate:string|null;blockReason:string|null}[];nextCursor:string|null}
const items = ref<Item[] | null>(null); const cursor = ref<string | null>(null); const loading = ref(false); const error = ref('')
const {numbers,unavailable:numbersUnavailable}=useObjectNumbers({enabled:()=>!!props.publicNumberEnabled && props.active!==false && props.enabled,token:()=>props.accessToken,selection:()=>props.selection,ids:()=>(items.value??[]).map(item=>item.id.value),resource:'work-items',denied:status=>{items.value=null;if(status===401)emit('session-expired');else emit('scope-denied')}})
const overviewFilter=ref<'unfinished'|'all'>('unfinished')
const visibleItems=computed(()=>props.overview && overviewFilter.value==='unfinished' ? (items.value??[]).filter(item=>knownWorkItemStatus(item.status) && item.status!=='DONE') : items.value??[])
const hasUnknownStatus=computed(()=>(items.value ?? []).some(item=>!knownWorkItemStatus(item.status)))
let generation = 0
const labels: Record<Item['status'], string> = { TODO:'待处理', IN_PROGRESS:'进行中', BLOCKED:'已阻塞', READY_FOR_TEST:'待复测', DONE:'已完成' }
const priorities:Record<string,string>={LOW:'低',NORMAL:'普通',HIGH:'高',URGENT:'紧急'}
const clock=ref(Date.now());let clockTimer:ReturnType<typeof setInterval>|undefined
function updateClock():void{clock.value=Date.now()}
onMounted(()=>{if(props.overview){clockTimer=setInterval(updateClock,60000);document.addEventListener('visibilitychange',updateClock)}})
onBeforeUnmount(()=>{if(clockTimer)clearInterval(clockTimer);document.removeEventListener('visibilitychange',updateClock)})
const today=computed(()=>beijingDate(clock.value))
function deadline(item:Item):'overdue'|'today'|'invalid'|'none'{if(!item.dueDate)return 'none';if(!validDueDate(item.dueDate))return 'invalid';if(!knownWorkItemStatus(item.status) || item.status==='DONE')return 'none';return item.dueDate<today.value?'overdue':item.dueDate===today.value?'today':'none'}
async function load(more = false): Promise<void> {
  const s = props.selection; const token = props.accessToken; const current = generation
  if (!s || !token || !props.enabled || props.active === false || loading.value || (more && !cursor.value)) return
  loading.value = true; error.value = ''
  try {
    const suffix = more && cursor.value ? `?before=${encodeURIComponent(cursor.value)}` : ''
    const unfinished=props.overview && props.serverUnfinishedEnabled && overviewFilter.value==='unfinished'
    const planned=props.overview && props.serverUnfinishedEnabled && props.serverUnfinishedPlansEnabled
    const response = await workflowRequest<Page|PlanPage>(token, `/api/v1/tenants/${encodeURIComponent(s.tenant)}/projects/${encodeURIComponent(s.project)}/work-items/mine${unfinished?'/unfinished':''}${planned?'/planned':''}${suffix}`)
    if (current !== generation) return
    const page:Page=planned ? {items:(response as PlanPage).items.map(row=>({...row.item,priority:row.priority,dueDate:row.dueDate,blockReason:row.blockReason})),nextCursor:response.nextCursor} : response as Page
    const seen = new Set(more ? (items.value ?? []).map(item => item.id.value) : [])
    items.value = [...(more ? items.value ?? [] : []), ...page.items.filter(item => !seen.has(item.id.value))]; cursor.value = page.nextCursor
  } catch (cause) {
    if (current !== generation) return
    if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { items.value = null; cursor.value = null; if (cause.status === 401) emit('session-expired'); else emit('scope-denied') }
    error.value = cause instanceof Error ? cause.message : '加载失败，请重试。'
  } finally { if (current === generation) loading.value = false }
}
watch(() => [props.selection?.tenant, props.selection?.project, props.accessToken, props.enabled, props.active, props.serverUnfinishedEnabled,props.serverUnfinishedPlansEnabled, props.overview && props.serverUnfinishedEnabled ? overviewFilter.value : null], () => { generation++; items.value = null; cursor.value = null; loading.value = false; error.value = ''; void load() }, { immediate: true })
watch(() => [props.selection?.tenant,props.selection?.project,props.accessToken],()=>{overviewFilter.value='unfinished'})
</script>
<template>
  <section class="personal-work" :aria-labelledby="hideHeading ? undefined : 'personal-heading'" :aria-label="hideHeading ? '我的工作' : undefined">
    <div v-if="!hideHeading" class="personal-heading"><div><h1 id="personal-heading">工作台</h1></div><button v-if="selection" class="button button-secondary" type="button" @click="emit('choose-project')">切换项目</button></div>
    <div v-if="!enabled" class="content-panel"><h2>工作项暂不可用</h2><p>当前无法查看分配给你的工作，请联系管理员。</p></div>
    <div v-else-if="!selection" class="content-panel personal-empty"><div><h2>先选择一个项目</h2><p v-if="canChooseProject">选择项目后，可以查看分配给你的工作项。</p><p v-else>当前无法选择项目，请联系管理员。</p></div><button v-if="canChooseProject" class="button button-primary" type="button" @click="emit('choose-project')">选择项目</button></div>
    <section v-else class="content-panel personal-list" aria-label="分配给我的工作项">
      <div class="section-heading"><div><h2><ListTodo :size="18" aria-hidden="true" />分配给我的工作项</h2><p v-if="!overview">当前项目：{{ selection.name }} · 包括已完成事项</p></div><button class="button button-secondary" type="button" :disabled="loading" @click="load()" data-refresh title="刷新" aria-label="刷新"><RefreshCw :size="15" aria-hidden="true" /></button></div>
      <p v-if="loading && !items" role="status">正在加载工作项…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
      <div v-if="overview" class="overview-work-filter" role="group" aria-label="工作项范围"><button class="button button-secondary" type="button" :aria-pressed="overviewFilter==='unfinished'" aria-label="未完成工作项" @click="overviewFilter='unfinished'">未完成</button><button class="button button-secondary" type="button" :aria-pressed="overviewFilter==='all'" aria-label="全部工作项" @click="overviewFilter='all'">全部</button></div>
      <p v-if="overview && overviewFilter==='unfinished' && hasUnknownStatus" class="workspace-alert" role="status">部分工作项状态未知，请在“全部”中查看。</p>
      <p v-if="items && !visibleItems.length && !loading && !(overview && overviewFilter==='unfinished' && hasUnknownStatus)">{{overview && overviewFilter==='unfinished' && (items.length || cursor || serverUnfinishedEnabled) ? (cursor && !serverUnfinishedEnabled ? '已加载的记录中没有未完成工作项。' : '当前项目没有未完成工作项。') : '当前项目没有分配给你的工作项。'}}</p>
      <p v-if="numbersUnavailable && items?.length" class="workspace-meta" role="status">部分编号暂不可用。</p><div v-if="visibleItems.length" class="personal-table-wrap"><table class="personal-table" :class="{'overview-work-table':overview}" aria-label="分配给我的工作项"><thead><tr><th scope="col">工作项</th><th scope="col">状态</th><th v-if="overview" scope="col">优先级</th><th v-if="overview" scope="col">计划完成</th></tr></thead><tbody><tr v-for="item in visibleItems" :key="item.id.value"><td><span class="personal-type">{{ item.type === 'DEFECT' ? '缺陷' : item.type === 'TASK' ? '任务' : '类型未知' }}</span> <span v-if="numbers[item.id.value] && (item.type==='TASK' || item.type==='DEFECT')" class="workspace-meta">{{item.type==='DEFECT'?'BUG':'TASK'}}-{{String(numbers[item.id.value]).padStart(5,'0')}}</span> <button class="record-title-button" type="button" :title="item.title" :aria-label="`${itemAction} ${item.title}`" @click="emit('open', item.id.value)">{{ item.title }}</button><span v-if="item.blockReason" class="personal-block-reason" :title="item.blockReason">{{item.blockReason}}</span></td><td><span class="personal-status">{{ knownWorkItemStatus(item.status) ? labels[item.status] : '状态未知' }}</span></td><td v-if="overview">{{item.priority ? priorities[item.priority] ?? '未知' : '未知'}}</td><td v-if="overview"><span>{{item.dueDate === undefined ? '未知' : deadline(item)==='invalid' ? '日期无效' : item.dueDate || '—'}}</span><span v-if="deadline(item)==='overdue'" class="deadline-hint overdue" title="按北京时间判断">已逾期</span><span v-else-if="deadline(item)==='today'" class="deadline-hint" title="按北京时间判断">今天到期</span></td></tr></tbody></table></div>
      <button v-if="cursor" class="button button-secondary" type="button" :disabled="loading" @click="load(true)">{{ loading ? '加载中…' : '加载更多' }}</button>
      <p v-if="!overview" class="personal-scope">目前显示所选项目中分配给你的工作；跨项目待办正在完善。</p>
    </section>
  </section>
</template>
