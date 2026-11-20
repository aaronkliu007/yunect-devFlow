<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { loadPersonalPortfolio, type PortfolioItem } from '../api/personalPortfolio'
import { WorkflowError, workflowRequest } from '../api/workflow'
import PersonalSavedViews, { type SavedFilters } from './PersonalSavedViews.vue'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean; serverAggregation?: boolean; hideHeading?: boolean; deferEnabled?:boolean; orderEnabled?:boolean; savedViewsEnabled?:boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [item: PortfolioItem] }>()
const portfolioRoot = ref<HTMLElement | null>(null)
const items = ref<PortfolioItem[] | null>(null); const loading = ref(false); const incomplete = ref(false); const error = ref('')
const statusFilter = ref<'unfinished' | 'later' | 'all' | PortfolioItem['status']>('unfinished')
type PendingMark={tenant:string;project:string;id:string;deferred:boolean;requestId:string}
const deferredIncomplete=ref(false),markBusy=ref(false),markUncertain=ref(false),markPending=ref<PendingMark|null>(null),markStorageWarning=ref(false)
type WorkKey={tenant:string;project:string;id:string}
type PendingOrder={expectedRevision:number;requestId:string;items:WorkKey[]}
const orderRevision=ref<number|null>(null),orderIncomplete=ref(false),orderBusy=ref(false),orderUncertain=ref(false),orderPending=ref<PendingOrder|null>(null),orderStorageWarning=ref(false),orderConflict=ref(false)
function orderStorageKey():string|null{const key=markStorageKey();return key?key.replace('pending-deferred:','pending-order:'):null}
function saveOrderPending(value:PendingOrder):void{try{const key=orderStorageKey();if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));orderStorageWarning.value=false}catch{orderStorageWarning.value=true}}
function clearOrderPending():void{try{const key=orderStorageKey();if(key)sessionStorage.removeItem(key)}catch{/* 无法访问会话存储 */}orderPending.value=null;orderUncertain.value=false;orderStorageWarning.value=false}
function restoreOrderPending():void{try{const key=orderStorageKey(),raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(!Number.isSafeInteger(value.expectedRevision) || value.expectedRevision<0 || typeof value.requestId!=='string' || !value.requestId || !Array.isArray(value.items) || value.items.length>10000 || value.items.some((item:WorkKey)=>typeof item?.tenant!=='string' || !item.tenant || typeof item.project!=='string' || !item.project || typeof item.id!=='string' || !item.id))return;orderPending.value=value;orderUncertain.value=true}catch{orderStorageWarning.value=true}}
function markStorageKey():string|null{try{const part=props.accessToken.split('.')[1];if(!part)return null;const bytes=Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0));const identity=JSON.parse(new TextDecoder().decode(bytes));if(typeof identity.iss!=='string' || !identity.iss || typeof identity.sub!=='string' || !identity.sub)return null;return `devflow:pending-deferred:${JSON.stringify([identity.iss,identity.sub])}`}catch{return null}}
function saveMark(value:PendingMark):void{try{const key=markStorageKey();if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));markStorageWarning.value=false}catch{markStorageWarning.value=true}}
function clearMark():void{try{const key=markStorageKey();if(key)sessionStorage.removeItem(key)}catch{/* 无法访问会话存储 */}markPending.value=null;markUncertain.value=false;markStorageWarning.value=false}
function restoreMark():void{try{const key=markStorageKey(),raw=key?sessionStorage.getItem(key):null;if(!raw)return;const value=JSON.parse(raw);if(typeof value.tenant!=='string' || !value.tenant || typeof value.project!=='string' || !value.project || typeof value.id!=='string' || !value.id || typeof value.requestId!=='string' || !value.requestId || typeof value.deferred!=='boolean')return;markPending.value=value;markUncertain.value=true}catch{markStorageWarning.value=true}}
const projectFilter = ref(''); const typeFilter = ref<'ALL' | 'TASK' | 'DEFECT'>('ALL'); const keyword = ref('')
const clock=ref(Date.now());let clockTimer:ReturnType<typeof setInterval>|undefined
function updateClock():void{clock.value=Date.now()}
onMounted(()=>{clockTimer=setInterval(updateClock,60000);document.addEventListener('visibilitychange',updateClock)})
onBeforeUnmount(()=>{if(clockTimer)clearInterval(clockTimer);document.removeEventListener('visibilitychange',updateClock)})
const today=computed(()=>{const d=new Date(clock.value);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`})
const deadlineFilter=ref<'all'|'overdue'|'today'|'unscheduled'>('all')
function validDueDate(value:string|null|undefined):value is string {if(!value)return false;const match=/^(\d{4})-(\d{2})-(\d{2})$/.exec(value);if(!match)return false;const year=Number(match[1]),month=Number(match[2]),day=Number(match[3]);const date=new Date(year,month-1,day);return date.getFullYear()===year && date.getMonth()===month-1 && date.getDate()===day}
function deadline(item:PortfolioItem):'overdue'|'today'|'unscheduled'|'none'{const value=item.dueDate;if(!value)return 'unscheduled';if(!validDueDate(value) || item.status==='DONE')return 'none';return value<today.value?'overdue':value===today.value?'today':'none'}
const priorityFilter = ref<'ALL' | 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT' | 'UNKNOWN'>('ALL')
const sortOrder = ref<'original' | 'due' | 'priority' | 'focus' | 'manual'>('original')
const priorityRank: Record<NonNullable<PortfolioItem['priority']>, number> = { URGENT: 0, HIGH: 1, NORMAL: 2, LOW: 3 }
function knownPriority(value:PortfolioItem['priority']):boolean{return !!value && Object.prototype.hasOwnProperty.call(priorityRank,value)}
function priorityValue(value:PortfolioItem['priority']):number{return knownPriority(value)?priorityRank[value!]:4}
function focusRank(item:PortfolioItem):number { if(item.status==='DONE')return 6;const due=deadline(item);if(due==='overdue')return 0;if(due==='today')return 1;if(item.status==='BLOCKED')return 2;if(item.priority==='URGENT')return 3;if(item.priority==='HIGH')return 4;return 5 }
const projectKey = (item: PortfolioItem): string => JSON.stringify([item.project.tenant, item.project.project])
const projectOptions = computed(() => {
  const options = new Map<string, PortfolioItem['project']>()
  for (const item of items.value ?? []) options.set(projectKey(item), item.project)
  const counts = new Map<string, number>()
  for (const project of options.values()) counts.set(project.name, (counts.get(project.name) ?? 0) + 1)
  return [...options.entries()].map(([key, project]) => ({ key, label: (counts.get(project.name) ?? 0) > 1 ? `${project.name} · ${project.tenant}/${project.project}` : project.name }))
    .sort((a, b) => a.label.localeCompare(b.label, 'zh-CN'))
})
const visibleItems = computed(() => {
  const query = keyword.value.trim().toLocaleLowerCase()
  const filtered = (items.value ?? []).filter(item => (statusFilter.value === 'all' || (statusFilter.value === 'unfinished' ? item.status !== 'DONE' && (!props.deferEnabled || item.deferred !== true) : statusFilter.value === 'later' ? item.status !== 'DONE' && item.deferred === true : item.status === statusFilter.value))
    && (!projectFilter.value || projectKey(item) === projectFilter.value)
    && (typeFilter.value === 'ALL' || item.type === typeFilter.value)
    && (deadlineFilter.value === 'all' || deadline(item) === deadlineFilter.value)
    && (priorityFilter.value === 'ALL' || (priorityFilter.value === 'UNKNOWN' ? !knownPriority(item.priority) : item.priority === priorityFilter.value))
    && (!query || item.title.toLocaleLowerCase().includes(query)))
  if (sortOrder.value === 'priority') filtered.sort((a, b) => priorityValue(a.priority) - priorityValue(b.priority))
  if (sortOrder.value === 'due') filtered.sort((a, b) => !validDueDate(a.dueDate) ? (validDueDate(b.dueDate) ? 1 : 0) : !validDueDate(b.dueDate) ? -1 : a.dueDate.localeCompare(b.dueDate))
  if (sortOrder.value === 'focus') filtered.sort((a,b)=>focusRank(a)-focusRank(b))
  if (sortOrder.value === 'manual') filtered.sort((a,b)=>(a.manualRank ?? Number.MAX_SAFE_INTEGER)-(b.manualRank ?? Number.MAX_SAFE_INTEGER))
  return filtered
})
const visibleLimit = ref(50)
const shownItems = computed(() => visibleItems.value.slice(0, visibleLimit.value))
watch([statusFilter, projectFilter, typeFilter, keyword, priorityFilter, deadlineFilter, sortOrder], () => { visibleLimit.value = 50 })
function clearFilters(): void { statusFilter.value = 'unfinished'; projectFilter.value = ''; typeFilter.value = 'ALL'; keyword.value = ''; priorityFilter.value = 'ALL'; deadlineFilter.value='all'; sortOrder.value = 'original' }
const savedFilters=computed<SavedFilters>(()=>{let project:string|null=null,tenant:string|null=null;if(projectFilter.value){try{[tenant,project]=JSON.parse(projectFilter.value)}catch{/* invalid selector */}}return {status:statusFilter.value,tenant,project,type:typeFilter.value,priority:priorityFilter.value,deadline:deadlineFilter.value,sort:sortOrder.value,keyword:keyword.value}})
function applySavedFilters(f:SavedFilters):void{statusFilter.value=f.status as typeof statusFilter.value;projectFilter.value=f.tenant && f.project?JSON.stringify([f.tenant,f.project]):'';typeFilter.value=f.type as typeof typeFilter.value;priorityFilter.value=f.priority as typeof priorityFilter.value;deadlineFilter.value=f.deadline as typeof deadlineFilter.value;sortOrder.value=f.sort as typeof sortOrder.value;keyword.value=f.keyword}
let generation = 0
const labels: Record<PortfolioItem['status'], string> = { TODO: '待处理', IN_PROGRESS: '进行中', BLOCKED: '已阻塞', READY_FOR_TEST: '待复测', DONE: '已完成' }
const priorityLabels: Record<NonNullable<PortfolioItem['priority']>, string> = { LOW: '低', NORMAL: '普通', HIGH: '高', URGENT: '紧急' }
async function load(): Promise<void> {
  if (!props.active || !props.accessToken) return
  const current = ++generation
  items.value = null; visibleLimit.value = 50; loading.value = true; error.value = ''; incomplete.value = false;deferredIncomplete.value=false;orderIncomplete.value=false;orderConflict.value=false;orderRevision.value=null
  try {
    const result = await loadPersonalPortfolio(props.accessToken, () => generation === current, props.serverAggregation)
    if (generation === current) { items.value = result.items; incomplete.value = result.incomplete;deferredIncomplete.value=!!props.deferEnabled && (result.deferredIncomplete===true || result.items.some(item=>typeof item.deferred!=='boolean'));if(props.orderEnabled){const ranks=result.items.map(item=>item.manualRank).filter((rank):rank is number=>rank!==null && rank!==undefined);const keys=result.items.map(item=>JSON.stringify([item.project.tenant,item.project.project,item.id.value]));orderIncomplete.value=result.orderIncomplete===true || !Number.isSafeInteger(result.orderRevision) || (result.orderRevision ?? -1)<0 || ranks.some(rank=>!Number.isSafeInteger(rank) || rank<0) || new Set(ranks).size!==ranks.length || new Set(keys).size!==keys.length;orderRevision.value=orderIncomplete.value?null:result.orderRevision ?? null} }
  } catch (cause) {
    if (generation !== current) return
    if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
    else error.value = cause instanceof Error ? cause.message : '加载失败，请重试。'
  } finally { if (generation === current) loading.value = false }
}
async function sendMark():Promise<void>{
 if(!props.deferEnabled || markBusy.value || orderBusy.value || !!orderPending.value || !markPending.value)return
 const token=props.accessToken,seq=generation,pending={...markPending.value};markBusy.value=true;error.value=''
 try{const result=await workflowRequest<boolean>(token,`/api/v1/my/deferred-work-items/${encodeURIComponent(pending.tenant)}/${encodeURIComponent(pending.project)}/${encodeURIComponent(pending.id)}`,'PUT',{deferred:pending.deferred,requestId:pending.requestId});if(seq!==generation || token!==props.accessToken)return;if(result!==pending.deferred)throw new WorkflowError(0);clearMark();markBusy.value=false;await load()}
 catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && cause.status===401){markUncertain.value=true;emit('session-expired')}else if(cause instanceof WorkflowError && cause.status===403){clearMark();invalidateProject(pending.tenant,pending.project);error.value='任务或项目权限已变化，请刷新工作台。'}else if(cause instanceof WorkflowError && [400,409].includes(cause.status)){clearMark();error.value='请求已失效，请刷新后重新操作。'}else{markUncertain.value=true;error.value=''}}finally{if(seq===generation)markBusy.value=false}
}
async function setDeferred(item:PortfolioItem):Promise<void>{if(!props.deferEnabled || markBusy.value || markUncertain.value || orderBusy.value || !!orderPending.value || typeof item.deferred!=='boolean')return;markPending.value={tenant:item.project.tenant,project:item.project.project,id:item.id.value,deferred:!item.deferred,requestId:crypto.randomUUID()};saveMark(markPending.value);await sendMark()}
const canOrder=computed(()=>!!props.orderEnabled && !incomplete.value && !orderIncomplete.value && orderRevision.value!==null && !orderConflict.value && !orderBusy.value && !orderPending.value && !markBusy.value && !markPending.value && !loading.value)
async function sendOrder(focus?:{key:string;direction:number;wasFocused:boolean}):Promise<void>{if(!props.orderEnabled || orderBusy.value || markBusy.value || !!markPending.value || !orderPending.value)return;const token=props.accessToken,seq=generation,pending=orderPending.value;orderBusy.value=true;error.value='';try{const result=await workflowRequest<number>(token,'/api/v1/my/work-item-order','PUT',pending);if(seq!==generation || token!==props.accessToken)return;if(!Number.isSafeInteger(result) || result!==pending.expectedRevision+1)throw new WorkflowError(0);clearOrderPending();orderBusy.value=false;const previousLimit=visibleLimit.value;await load();if(seq+1===generation && token===props.accessToken){visibleLimit.value=previousLimit;await nextTick();if(focus?.wasFocused && props.active && document.activeElement===document.body){const buttons=Array.from(portfolioRoot.value?.querySelectorAll<HTMLButtonElement>('button[data-order-key]') ?? []).filter(button=>button.dataset.orderKey===focus.key && !button.disabled);(buttons.find(button=>Number(button.dataset.orderDirection)===focus.direction) ?? buttons[0])?.focus()}}}catch(cause){if(seq!==generation || token!==props.accessToken)return;if(cause instanceof WorkflowError && cause.status===401){orderUncertain.value=true;emit('session-expired')}else if(cause instanceof WorkflowError && cause.status===403){clearOrderPending();items.value=null;error.value='访问权限已变化，请刷新工作台。'}else if(cause instanceof WorkflowError && [400,409].includes(cause.status)){clearOrderPending();orderConflict.value=true;error.value='排序或工作项已变化，请刷新后重试。'}else{orderUncertain.value=true;error.value=''}}finally{if(seq===generation)orderBusy.value=false}}
async function moveItem(item:PortfolioItem,direction:number):Promise<void>{if(!canOrder.value || !items.value || orderRevision.value===null)return;const visible=shownItems.value,index=visible.indexOf(item),other=visible[index+direction];if(index<0 || !other)return;const full=[...items.value].sort((a,b)=>(a.manualRank ?? Number.MAX_SAFE_INTEGER)-(b.manualRank ?? Number.MAX_SAFE_INTEGER));const a=full.indexOf(item),b=full.indexOf(other);if(a<0 || b<0)return;[full[a],full[b]]=[full[b]!,full[a]!];orderPending.value={expectedRevision:orderRevision.value,requestId:crypto.randomUUID(),items:full.map(row=>({tenant:row.project.tenant,project:row.project.project,id:row.id.value}))};saveOrderPending(orderPending.value);const key=JSON.stringify([item.project.tenant,item.project.project,item.id.value]);const active=document.activeElement as HTMLElement | null;await sendOrder({key,direction,wasFocused:active?.dataset.orderKey===key && Number(active.dataset.orderDirection)===direction})}
function invalidateProject(tenant: string, project: string): void {
  generation++; loading.value = false; markBusy.value=false
  items.value = items.value?.filter(item => item.project.tenant !== tenant || item.project.project !== project) ?? null
  incomplete.value = true
}
async function showStatus(status: 'all' | PortfolioItem['status']): Promise<void> { clearFilters(); statusFilter.value = status; await nextTick(); if(props.active) portfolioRoot.value?.querySelector<HTMLButtonElement>('.portfolio-filters button[aria-pressed="true"]')?.focus() }
defineExpose({ invalidateProject, showStatus })
watch(() => [props.accessToken,props.deferEnabled,props.orderEnabled], () => {generation++;items.value=null;error.value='';loading.value=false;markBusy.value=false;markUncertain.value=false;markPending.value=null;markStorageWarning.value=false;deferredIncomplete.value=false;orderBusy.value=false;orderUncertain.value=false;orderPending.value=null;orderStorageWarning.value=false;orderIncomplete.value=false;orderRevision.value=null;orderConflict.value=false;if(props.deferEnabled)restoreMark();else if(statusFilter.value==='later')statusFilter.value='unfinished';if(props.orderEnabled)restoreOrderPending();else if(sortOrder.value==='manual')sortOrder.value='original';if(props.active && props.accessToken)void load()},{immediate:true})
watch(()=>props.active,()=>{generation++;items.value=null;error.value='';loading.value=false;markBusy.value=false;orderBusy.value=false;if(markPending.value)markUncertain.value=true;if(orderPending.value)orderUncertain.value=true;if(props.active && props.accessToken)void load()})
watch(() => props.accessToken, () => { clearFilters() })
</script>
<template>
  <section ref="portfolioRoot" class="personal-work" :aria-labelledby="hideHeading ? undefined : 'portfolio-heading'" :aria-label="hideHeading ? '我的工作' : undefined">
    <div v-if="!hideHeading" class="personal-heading"><h1 id="portfolio-heading">工作台</h1></div>
    <section class="content-panel personal-list" aria-label="分配给我的工作项">
      <div class="section-heading"><h2>分配给我的工作项</h2><button class="button button-secondary" type="button" :disabled="loading || markBusy || orderBusy" @click="load">刷新</button></div>
      <div class="portfolio-filters" aria-label="工作项状态筛选"><button v-for="filter in [{ id: 'unfinished', label: '未完成' }, ...(deferEnabled ? [{ id: 'later' as const, label: '稍后处理' }] : []), { id: 'TODO', label: '待处理' }, { id: 'IN_PROGRESS', label: '进行中' }, { id: 'BLOCKED', label: '已阻塞' }, { id: 'READY_FOR_TEST', label: '待复测' }, { id: 'DONE', label: '已完成' }, { id: 'all', label: '全部' }] as const" :key="filter.id" type="button" :class="{ active: statusFilter === filter.id }" :aria-pressed="statusFilter === filter.id" @click="statusFilter = filter.id">{{ filter.label }}</button></div>
      <PersonalSavedViews v-if="savedViewsEnabled" :access-token="accessToken" :active="active" :filters="savedFilters" :defer-enabled="deferEnabled" :order-enabled="orderEnabled" @apply="applySavedFilters" @session-expired="emit('session-expired')" />
      <div class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="项目筛选"><option value="">全部项目</option><option v-if="projectFilter && !projectOptions.some(project=>project.key===projectFilter)" :value="projectFilter">该项目当前没有工作项</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{ project.label }}</option></select></label><label>类型<select v-model="typeFilter" aria-label="工作项类型筛选"><option value="ALL">全部类型</option><option value="TASK">任务</option><option value="DEFECT">缺陷</option></select></label><label>优先级<select v-model="priorityFilter" aria-label="优先级筛选"><option value="ALL">全部优先级</option><option value="URGENT">紧急</option><option value="HIGH">高</option><option value="NORMAL">普通</option><option value="LOW">低</option><option value="UNKNOWN">未知</option></select></label><label>完成日期<select v-model="deadlineFilter" aria-label="完成日期筛选"><option value="all">全部日期</option><option value="overdue">已逾期</option><option value="today">今天到期</option><option value="unscheduled">未设置日期</option></select></label><label>排序<select v-model="sortOrder" aria-label="工作项排序"><option value="original">默认顺序</option><option value="focus">建议优先处理</option><option v-if="orderEnabled" value="manual">手动排序</option><option value="due">计划完成日期</option><option value="priority">优先级</option></select></label><label>标题<input v-model="keyword" aria-label="搜索工作项标题" maxlength="120" placeholder="搜索工作项" /></label><button v-if="projectFilter || typeFilter !== 'ALL' || priorityFilter !== 'ALL' || deadlineFilter !== 'all' || sortOrder !== 'original' || keyword || statusFilter !== 'unfinished'" class="button button-secondary" type="button" @click="clearFilters">清除筛选</button></div>
      <div v-if="orderUncertain && orderPending" class="workspace-alert" role="status">排序结果尚未确认，请重试核对。 <button class="button button-secondary" type="button" :disabled="orderBusy || !accessToken" @click="sendOrder()">重试排序</button></div>
      <p v-if="orderStorageWarning && orderPending" class="workspace-alert">浏览器无法保存排序重试信息，请在刷新前重试。</p>
      <p v-if="sortOrder === 'manual' && (incomplete || orderIncomplete || orderConflict)" class="workspace-alert" role="status">数据不完整，暂不能调整个人顺序。</p>
      <p v-if="sortOrder === 'focus'" class="workspace-meta">排序依据：逾期、今天到期、阻塞、紧急、高优先级；已完成置后（按本机日期）。</p>
      <p v-if="loading" role="status">正在汇总各项目工作项…</p>
      <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p>
      <div v-if="markUncertain && markPending" class="workspace-alert" role="status">操作结果尚未确认，请重试核对。 <button class="button button-secondary" type="button" :disabled="markBusy || !accessToken" @click="sendMark">重试核对</button></div>
      <p v-if="markStorageWarning && markPending" class="workspace-alert">浏览器无法保存重试信息，请在刷新前重试核对。</p>
      <p v-if="deferredIncomplete" class="workspace-alert" role="status">稍后处理标记暂不可用，请刷新后重试。</p>
      <p v-if="incomplete" class="workspace-alert" role="status">部分项目或工作项未能汇总，当前结果可能不完整。</p>
      <p v-if="items && !items.length && !incomplete">暂无分配给你的工作项。</p>
      <p v-else-if="items?.length && !visibleItems.length && !incomplete">当前筛选条件下没有工作项。</p>
      <div v-if="shownItems.length" class="personal-table-wrap"><table class="personal-table portfolio-table" :class="{ 'has-deferred': deferEnabled, 'has-manual': orderEnabled && sortOrder === 'manual' }" aria-label="分配给我的工作项"><thead><tr><th scope="col">工作项</th><th scope="col">所属项目</th><th scope="col">状态</th><th scope="col">优先级</th><th scope="col">计划完成</th><th scope="col"><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="(item, itemIndex) in shownItems" :key="JSON.stringify([item.project.tenant, item.project.project, item.id.value])"><td><span class="personal-type">{{ item.type === 'DEFECT' ? '缺陷' : item.type === 'TASK' ? '任务' : '类型未知' }}</span> <strong :title="item.title">{{ item.title }}</strong><span v-if="item.status === 'BLOCKED'" class="personal-block-reason" :title="typeof item.blockReason === 'string' && item.blockReason.trim() ? item.blockReason : '阻塞原因暂不可用'">{{ typeof item.blockReason === 'string' && item.blockReason.trim() ? item.blockReason : '阻塞原因暂不可用' }}</span></td><td :title="item.project.name">{{ item.project.name }}</td><td><span class="personal-status">{{ labels[item.status] }}</span></td><td>{{ knownPriority(item.priority) ? priorityLabels[item.priority!] : '未知' }}</td><td><span>{{ !item.dueDate ? '—' : validDueDate(item.dueDate) ? item.dueDate : '日期无效' }}</span><span v-if="deadline(item)==='overdue'" class="deadline-hint overdue" title="按浏览器本地日期判断">已逾期</span><span v-else-if="deadline(item)==='today'" class="deadline-hint" title="按浏览器本地日期判断">今天到期</span></td><td><div class="personal-time-actions"><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`处理 ${item.title}`" @click="emit('open', item)">处理</button><button v-if="deferEnabled && (item.status !== 'DONE' || item.deferred === true)" class="button button-secondary" type="button" :disabled="markBusy || markUncertain || orderBusy || !!orderPending || typeof item.deferred !== 'boolean'" :aria-label="`${item.deferred ? '恢复待办' : '稍后处理'} ${item.title}`" @click="setDeferred(item)">{{ item.deferred ? '恢复待办' : '稍后处理' }}</button><template v-if="orderEnabled && sortOrder === 'manual'"><button class="button button-secondary personal-order-move" type="button" :disabled="!canOrder || itemIndex===0" :aria-label="`上移 ${item.title}`" :data-order-key="JSON.stringify([item.project.tenant,item.project.project,item.id.value])" data-order-direction="-1" title="上移" @click="moveItem(item,-1)">↑</button><button class="button button-secondary personal-order-move" type="button" :disabled="!canOrder || itemIndex===shownItems.length-1" :aria-label="`下移 ${item.title}`" :data-order-key="JSON.stringify([item.project.tenant,item.project.project,item.id.value])" data-order-direction="1" title="下移" @click="moveItem(item,1)">↓</button></template></div></td></tr></tbody></table></div>
      <button v-if="shownItems.length < visibleItems.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
    </section>
  </section>
</template>
