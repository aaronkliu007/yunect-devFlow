<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import type { PersonalTestOpen, TestAssignment } from '../testAssignments'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [entry: PersonalTestOpen] }>()
type Result = { items: { project: { project: { tenantId: {value:string}; localId:string }; name:string }; assignment:TestAssignment }[]; incomplete:boolean }
const entries=ref<PersonalTestOpen[] | null>(null); const visibleLimit=ref(50); const loading=ref(false); const incomplete=ref(false); const error=ref(''); let generation=0
const deadlineFilter=ref<'all'|'overdue'|'today'|'unscheduled'>('all');const clock=ref(Date.now());let timer:ReturnType<typeof setInterval>|undefined
const projectFilter=ref(''),keyword=ref('')
const projectKey=(entry:PersonalTestOpen):string=>JSON.stringify([entry.project.tenant,entry.project.project])
const projectOptions=computed(()=>{const options=new Map<string,PersonalTestOpen['project']>();for(const entry of entries.value ?? [])options.set(projectKey(entry),entry.project);const counts=new Map<string,number>();for(const project of options.values())counts.set(project.name,(counts.get(project.name) ?? 0)+1);return [...options.entries()].map(([key,project])=>({key,label:(counts.get(project.name) ?? 0)>1?`${project.name} · ${project.tenant}/${project.project}`:project.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))})
function updateClock():void{clock.value=Date.now()}
onMounted(()=>{timer=setInterval(updateClock,60000);document.addEventListener('visibilitychange',updateClock)})
onBeforeUnmount(()=>{if(timer)clearInterval(timer);document.removeEventListener('visibilitychange',updateClock)})
const today=computed(()=>{const d=new Date(clock.value);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`})
function deadline(entry:PersonalTestOpen):'overdue'|'today'|'unscheduled'|'none'{const value=entry.assignment.dueDate;if(!value)return 'unscheduled';const match=/^(\d{4})-(\d{2})-(\d{2})$/.exec(value);if(!match)return 'none';const year=Number(match[1]),month=Number(match[2]),day=Number(match[3]),date=new Date(year,month-1,day);if(date.getFullYear()!==year || date.getMonth()!==month-1 || date.getDate()!==day)return 'none';return value<today.value?'overdue':value===today.value?'today':'none'}
const filtered=computed(()=>{const query=keyword.value.trim().toLocaleLowerCase();return (entries.value ?? []).filter(entry=>(deadlineFilter.value==='all' || deadline(entry)===deadlineFilter.value) && (!projectFilter.value || projectKey(entry)===projectFilter.value) && (!query || entry.assignment.title.toLocaleLowerCase().includes(query)))});const shown=computed(()=>filtered.value.slice(0,visibleLimit.value))
watch([deadlineFilter,projectFilter,keyword],()=>{visibleLimit.value=50})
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
watch(()=>props.accessToken,()=>{projectFilter.value='';keyword.value='';deadlineFilter.value='all'})
</script>
<template>
  <section class="content-panel personal-list" aria-label="我的测试待办">
    <div class="section-heading"><h2>我的测试待办</h2><button class="button button-secondary" type="button" :disabled="loading" @click="load">刷新</button></div>
    <p v-if="loading" role="status">正在汇总测试待办…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目或测试待办未能汇总，当前结果可能不完整。</p>
    <p v-if="entries && !entries.length && !incomplete">暂无待执行的测试。</p>
    <div v-if="entries?.length" class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="测试项目筛选"><option value="">全部项目</option><option v-for="project in projectOptions" :key="project.key" :value="project.key">{{ project.label }}</option></select></label><label>完成日期<select v-model="deadlineFilter" aria-label="测试完成日期筛选"><option value="all">全部日期</option><option value="overdue">已逾期</option><option value="today">今天到期</option><option value="unscheduled">未设置日期</option></select></label><label>标题<input v-model="keyword" aria-label="搜索测试用例" maxlength="120" placeholder="搜索测试用例" /></label><button v-if="projectFilter || deadlineFilter!=='all' || keyword" class="button button-secondary" type="button" aria-label="清除测试筛选" @click="projectFilter='';deadlineFilter='all';keyword=''">清除筛选</button></div>
    <p v-if="entries?.length && !filtered.length">没有符合条件的测试待办。</p>
    <div v-if="shown.length" class="personal-table-wrap"><table class="personal-table portfolio-table" aria-label="待执行测试"><thead><tr><th scope="col">用例</th><th scope="col">项目</th><th scope="col">版本</th><th scope="col">计划完成</th><th scope="col"><span class="sr-only">操作</span></th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.assignment.id])"><td><strong :title="entry.assignment.title">{{ entry.assignment.title }}</strong></td><td :title="entry.project.name">{{ entry.project.name }}</td><td>第 {{ entry.assignment.caseVersion }} 版</td><td><span>{{ entry.assignment.dueDate || '—' }}</span><span v-if="deadline(entry)==='overdue'" class="deadline-hint overdue" title="按浏览器本地日期判断">已逾期</span><span v-else-if="deadline(entry)==='today'" class="deadline-hint" title="按浏览器本地日期判断">今天到期</span></td><td><button class="button button-secondary" type="button" :disabled="opening" :aria-label="`处理测试 ${entry.assignment.title}`" @click="emit('open',entry)">处理</button></td></tr></tbody></table></div>
    <button v-if="shown.length < filtered.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
  </section>
</template>
