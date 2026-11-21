<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'
import { localDate } from '../planDates'
import type { PersonalTimeEntry, PersonalTimeEdit, ProjectSelection } from '../types'
const props = withDefaults(defineProps<{ accessToken: string; active: boolean; opening?: boolean; canOpen?: boolean; canEdit?: boolean; statusFilterEnabled?: boolean; projectFilterEnabled?: boolean; projectChoicesEnabled?: boolean }>(), { canOpen: true, canEdit: true })
const emit = defineEmits<{ 'session-expired': []; open: [target: { id: { value: string }; project: ProjectSelection; timeEdit?: PersonalTimeEdit }] }>()
type Row = { project: { project: { tenantId: { value: string }; localId: string }; name: string }; entry: PersonalTimeEntry }
const rows = ref<Row[] | null>(null); const incomplete = ref(false); const busy = ref(false); const error = ref(''); const notice = ref('')
const legacyMetricScope=ref(false)
const from = ref(''); const to = ref(''); const applied = ref(''); const projectFilter=ref(''); const knownProjects=ref<ProjectSelection[]>([]); const statusFilter = ref<'all'|'active'|'voided'>('all')
// Count only valid, non-voided records returned for the applied query.
const effectiveHours = computed<string | null>(() => {
  if (!rows.value) return null
  let hundredths = 0
  for (const {entry} of rows.value) {
    if (entry.voided === true) continue
    if (entry.voided !== false || (typeof entry.hours !== 'number' && typeof entry.hours !== 'string')) return null
    const match = /^(\d{1,2})(?:\.(\d{1,2}))?$/.exec(String(entry.hours))
    if (!match) return null
    const value = Number(match[1]) * 100 + Number((match[2] ?? '').padEnd(2, '0'))
    if (value < 1 || value > 2400) return null
    hundredths += value
    if (!Number.isSafeInteger(hundredths)) return null
  }
  return `${Math.floor(hundredths / 100)}.${String(hundredths % 100).padStart(2, '0')}`
})
const visibleLimit = ref(50)
const shownRows = computed(() => rows.value?.slice(0, visibleLimit.value) ?? [])
function openRow(row: Row, mode?: PersonalTimeEdit['mode']): void {
  emit('open', { id: row.entry.workItemId, project: { tenant: row.project.project.tenantId.value, project: row.project.project.localId, name: row.project.name }, ...(mode ? { timeEdit: { entry: row.entry, mode } } : {}) })
}
const choicesBusy=ref(false),choicesIncomplete=ref(false),choicesError=ref('');let choicesGeneration=0
function clearProjectChoicesOnDenied():void{choicesGeneration++;choicesBusy.value=false;choicesIncomplete.value=false;choicesError.value=props.projectChoicesEnabled && props.projectFilterEnabled ? '项目列表需要重新加载。' : '';knownProjects.value=[];projectFilter.value=''}
async function loadProjectChoices():Promise<void>{
  if(!props.active || !props.accessToken || !props.projectFilterEnabled || !props.projectChoicesEnabled || choicesBusy.value)return
  const current=++choicesGeneration,token=props.accessToken;choicesBusy.value=true;choicesError.value='';knownProjects.value=[]
  try{const result=await workflowRequest<{items:Row['project'][];incomplete:boolean}>(token,'/api/v1/my/time-entries/projects');if(current!==choicesGeneration || token!==props.accessToken)return;if(!Array.isArray(result.items) || typeof result.incomplete!=='boolean')throw new Error('invalid project choices');const unique=new Map<string,ProjectSelection>();for(const item of result.items){if(typeof item?.name!=='string' || typeof item.project?.tenantId?.value!=='string' || typeof item.project?.localId!=='string')throw new Error('invalid project choice');const tenant=item.project.tenantId.value,project=item.project.localId;unique.set(JSON.stringify([tenant,project]),{tenant,project,name:item.name})}knownProjects.value=[...unique.values()];choicesIncomplete.value=result.incomplete;if(projectFilter.value && !unique.has(projectFilter.value))projectFilter.value=''}
  catch(cause){if(current!==choicesGeneration || token!==props.accessToken)return;knownProjects.value=[];projectFilter.value='';choicesIncomplete.value=false;if(cause instanceof WorkflowError && (cause.status===401 || cause.status===403)){generation++;busy.value=false;rows.value=null;if(cause.status===401)emit('session-expired');else choicesError.value='项目访问权限已变化，请刷新后重试。'}else choicesError.value='项目列表暂不可用，请重试。'}
  finally{if(current===choicesGeneration)choicesBusy.value=false}
}
const projectOptions=computed(()=>{const counts=new Map<string,number>();for(const p of knownProjects.value)counts.set(p.name,(counts.get(p.name)??0)+1);return knownProjects.value.map(p=>({key:JSON.stringify([p.tenant,p.project]),label:(counts.get(p.name)??0)>1?`${p.name} · ${p.tenant}/${p.project}`:p.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))})
const filters = computed(() => { const query = new URLSearchParams(); if (from.value) query.set('from', from.value); if (to.value) query.set('to', to.value); if (props.statusFilterEnabled && statusFilter.value !== 'all') query.set('status', statusFilter.value); if (props.projectFilterEnabled && projectFilter.value) { const [tenant, project] = JSON.parse(projectFilter.value) as [string,string]; query.set('projectTenant',tenant); query.set('projectId',project) } return query.toString() })
let generation = 0
async function load(): Promise<void> {
  if (!props.active || !props.accessToken || busy.value) return
  if (from.value && to.value && from.value > to.value) { error.value = '开始日期不能晚于结束日期。'; return }
  const token = props.accessToken; const request = ++generation; const filter = filters.value; busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<{ items: Row[]; incomplete: boolean }>(token, `/api/v1/my/time-entries${filter ? `?${filter}` : ''}`)
    if (generation !== request || props.accessToken !== token) return
    rows.value = result.items; if (!props.projectChoicesEnabled && !new URLSearchParams(filter).has('projectId')) { const found=new Map<string,ProjectSelection>(); for(const row of result.items){const p=row.project;const key=JSON.stringify([p.project.tenantId.value,p.project.localId]);found.set(key,{tenant:p.project.tenantId.value,project:p.project.localId,name:p.name})}knownProjects.value=[...found.values()] } visibleLimit.value = 50; incomplete.value = result.incomplete; applied.value = filter
  } catch (cause) {
    if (generation !== request || props.accessToken !== token) return
    if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { rows.value = null; incomplete.value = false; clearProjectChoicesOnDenied(); if (cause.status === 401) emit('session-expired') }
    if (!(cause instanceof WorkflowError && cause.status === 401)) error.value = cause instanceof Error ? cause.message : '工时暂时无法查询。'
  } finally { if (generation === request) busy.value = false }
}
function queryWeek(previous: boolean): void {
  if (busy.value || !props.active || !props.accessToken) return
  const start = new Date()
  start.setHours(12, 0, 0, 0)
  start.setDate(start.getDate() - ((start.getDay() + 6) % 7) - (previous ? 7 : 0))
  const end = new Date(start.getTime())
  end.setDate(end.getDate() + 6)
  from.value = localDate(start.getTime()); to.value = localDate(end.getTime())
  void load()
}
async function exportCsv(): Promise<void> {
  if (!props.active || !props.accessToken || busy.value || !rows.value?.length || incomplete.value || filters.value !== applied.value) return
  const token = props.accessToken; const request = ++generation; const query = applied.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const response = await fetch(`/api/v1/my/time-entries/export${query ? `?${query}` : ''}`, { headers: { Authorization: `Bearer ${token}`, Accept: 'text/csv' } })
    if (generation !== request || props.accessToken !== token) return
    if (!response.ok) { if (response.status === 400) throw new Error('导出失败，结果可能不完整，请缩小日期范围或稍后重试。'); throw new WorkflowError(response.status) }
    const blob = await response.blob()
    if (generation !== request || props.accessToken !== token) return
    const url = URL.createObjectURL(blob); const link = document.createElement('a')
    try { link.href = url; link.download = '我的工时.csv'; document.body.appendChild(link); link.click() } finally { link.remove(); URL.revokeObjectURL(url) }
    notice.value = '工时已导出。'
  } catch (cause) {
    if (generation !== request || props.accessToken !== token) return
    if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { rows.value = null; incomplete.value = false; clearProjectChoicesOnDenied(); if (cause.status === 401) emit('session-expired') }
    if (!(cause instanceof WorkflowError && cause.status === 401)) error.value = cause instanceof Error ? cause.message : '工时导出失败。'
  } finally { if (generation === request) busy.value = false }
}
function invalidateProject(tenant: string, project: string): void {
  generation++; choicesGeneration++; choicesBusy.value=false; choicesIncomplete.value=!!props.projectChoicesEnabled; busy.value = false; incomplete.value = true
  knownProjects.value=knownProjects.value.filter(p=>p.tenant!==tenant || p.project!==project);if(projectFilter.value===JSON.stringify([tenant,project]))projectFilter.value=''
  rows.value = rows.value?.filter(row => row.project.project.tenantId.value !== tenant || row.project.project.localId !== project) ?? null
}
function setRange(start:string,end:string):void{from.value=start;to.value=end;projectFilter.value='';statusFilter.value=props.statusFilterEnabled?'active':'all';legacyMetricScope.value=!props.statusFilterEnabled}
defineExpose({ invalidateProject,setRange })
watch(() => props.accessToken, () => { from.value = ''; to.value = ''; applied.value = ''; statusFilter.value='all'; projectFilter.value=''; knownProjects.value=[]; legacyMetricScope.value=false })
watch(() => props.statusFilterEnabled, enabled => { if (!enabled) statusFilter.value='all'; else legacyMetricScope.value=false })
watch(() => props.projectFilterEnabled, enabled => { if (!enabled) projectFilter.value='' })
watch(() => [props.active, props.accessToken], () => { generation++; rows.value = null; busy.value = false; incomplete.value = false; error.value = ''; notice.value = ''; if (props.active && props.accessToken) void load() }, { immediate: true })
watch(() => [props.active,props.accessToken,props.projectFilterEnabled,props.projectChoicesEnabled], () => {choicesGeneration++;choicesBusy.value=false;choicesIncomplete.value=false;choicesError.value='';if(props.projectChoicesEnabled){knownProjects.value=[];if(props.active && props.accessToken)void loadProjectChoices()}}, {immediate:true})
onBeforeUnmount(()=>{generation++;choicesGeneration++})
</script>
<template>
  <section class="personal-work" aria-labelledby="personal-time-heading"><div class="personal-heading"><h1 id="personal-time-heading">我的工时</h1></div>
    <section class="content-panel personal-list"><div class="portfolio-criteria"><div class="personal-time-week" role="group" aria-label="快捷日期"><button class="button button-secondary" type="button" :disabled="busy" @click="queryWeek(false)">本周</button><button class="button button-secondary" type="button" :disabled="busy" @click="queryWeek(true)">上周</button></div><label>开始日期<input v-model="from" aria-label="开始日期" type="date" :disabled="busy" /></label><label>结束日期<input v-model="to" aria-label="结束日期" type="date" :disabled="busy" /></label><label v-if="projectFilterEnabled">项目<select v-model="projectFilter" aria-label="工时项目筛选" :disabled="busy || choicesBusy" :title="projectChoicesEnabled ? '可访问项目' : '可选项目来自最近一次未按项目筛选的结果'"><option value="">全部项目</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{project.label}}</option></select></label><label v-if="statusFilterEnabled">状态<select v-model="statusFilter" aria-label="工时状态筛选" :disabled="busy"><option value="all">全部状态</option><option value="active">有效</option><option value="voided">已作废</option></select></label><button class="button button-secondary" type="button" :disabled="busy" @click="load">查询</button><button class="button button-secondary" type="button" :disabled="busy || !rows?.length || incomplete || filters !== applied" @click="exportCsv">导出工时</button></div>
      <p v-if="legacyMetricScope" class="workspace-meta">统计不计作废工时，当前明细可能包含作废记录。</p><p v-if="choicesIncomplete" class="workspace-alert" role="status">项目列表可能不完整。</p><p v-if="choicesError" class="workspace-alert" role="status">{{choicesError}} <button class="button button-secondary" type="button" :disabled="choicesBusy" @click="loadProjectChoices">重试</button></p>
      <p v-if="busy" role="status">正在处理工时…</p><p v-if="notice" role="status">{{ notice }}</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目未能查询或记录数量达到上限，当前结果可能不完整。</p>
      <p v-if="rows" class="workspace-meta" aria-live="polite">{{ effectiveHours === null ? '工时数据异常，无法计算合计。' : `${incomplete ? '已加载有效工时' : '有效工时'} ${effectiveHours} 小时` }}</p>
      <p v-if="rows && filters !== applied" class="workspace-meta">筛选条件已修改，当前列表仍是上次查询结果。</p>
      <p v-if="rows && !rows.length && !incomplete && filters === applied">当前筛选条件下没有工时记录。</p>
      <div v-if="rows?.length" class="personal-table-wrap"><table class="personal-table personal-time-table" aria-label="我的工时记录"><thead><tr><th>日期</th><th>项目</th><th>类型</th><th>工时（小时）</th><th>说明</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="row in shownRows" :key="JSON.stringify([row.project.project.tenantId.value, row.project.project.localId, row.entry.id])"><td>{{ row.entry.workDate }}</td><td :title="row.project.name">{{ row.project.name }}</td><td>{{ row.entry.activity }}</td><td>{{ row.entry.hours }}</td><td :title="row.entry.description">{{ row.entry.description || '—' }}</td><td>{{ row.entry.voided ? '已作废' : '有效' }}</td><td><div class="personal-time-actions" v-if="canOpen !== false"><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`查看工作项 ${row.entry.workItemId.value}`" @click="openRow(row)">工作项</button><template v-if="canEdit && !row.entry.voided && Number.isInteger(row.entry.version)"><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`更正工时 ${row.entry.id}`" @click="openRow(row, 'correct')">更正</button><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`作废工时 ${row.entry.id}`" @click="openRow(row, 'void')">作废</button></template></div></td></tr></tbody></table></div><button v-if="rows && shownRows.length < rows.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
    </section>
  </section>
</template>

<style scoped>
.personal-time-week { display: flex; flex-wrap: wrap; gap: .4rem; }
</style>
