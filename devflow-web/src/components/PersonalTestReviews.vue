<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { workflowRequest, WorkflowError } from '../api/workflow'
import {usePersonalListFilters} from '../personalListFilters'
import {compareRequestTime,requestTime} from '../reviewTimes'
import type { PersonalTestReviewOpen, TestReview } from '../testReviews'
const props = defineProps<{ accessToken: string; active: boolean; opening?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; open: [entry: PersonalTestReviewOpen] }>()
type Result = { items: { project: { project: { tenantId: {value:string}; localId:string }; name:string }; review:TestReview;caseNumber?:number|null }[]; incomplete:boolean }
const entries=ref<PersonalTestReviewOpen[] | null>(null); const visibleLimit=ref(50); const {project:projectFilter,keyword,projects,filtered,clear,projectLabel}=usePersonalListFilters(entries,entry=>entry.review.title,entry=>entry.caseNumber ? `CASE-${String(entry.caseNumber).padStart(5,'0')}` : undefined);const numberFilterIncomplete=computed(()=>/^(?:CASE-)?\d+$/i.test(keyword.value.trim()) && (entries.value??[]).some(entry=>!Number.isSafeInteger(entry.caseNumber)||(entry.caseNumber??0)<1));const sortOrder=ref<'oldest'|'newest'>('oldest');const shown=computed(()=>[...filtered.value].sort((a,b)=>compareRequestTime(a.review.createdAt,b.review.createdAt,sortOrder.value)).slice(0,visibleLimit.value));watch([projectFilter,keyword,sortOrder],()=>{visibleLimit.value=50}); const loading=ref(false); const incomplete=ref(false); const error=ref(''); let generation=0
async function load(): Promise<void> {
  if (!props.active || !props.accessToken) return
  const current=++generation; visibleLimit.value=50; loading.value=true; error.value=''; entries.value=null; incomplete.value=false
  try { const result=await workflowRequest<Result>(props.accessToken,'/api/v1/my/test-reviews'); if (generation===current) { entries.value=result.items.map(row=>({project:{tenant:row.project.project.tenantId.value,project:row.project.project.localId,name:row.project.name},review:row.review,caseNumber:row.caseNumber})); incomplete.value=result.incomplete } }
  catch (cause) { if (generation===current) { if (cause instanceof WorkflowError && cause.status===401) emit('session-expired'); else error.value=cause instanceof Error ? cause.message : '测试评审暂不可用。' } }
  finally { if (generation===current) loading.value=false }
}
function invalidateProject(tenant:string, project:string):void { generation++; loading.value=false; entries.value=entries.value?.filter(x=>x.project.tenant!==tenant || x.project.project!==project) ?? null; incomplete.value=true }
defineExpose({ load, invalidateProject })
watch(()=>[props.active,props.accessToken],()=>{ generation++; entries.value=null; error.value=''; loading.value=false; incomplete.value=false; if (props.active && props.accessToken) void load() },{immediate:true})
watch(()=>props.accessToken,()=>{clear();sortOrder.value='oldest'})
</script>
<template>
  <section class="content-panel personal-list" aria-label="我的测试评审">
    <div class="section-heading"><h2>我的测试评审</h2><button class="button button-secondary" type="button" :disabled="loading" @click="load">刷新</button></div>
    <p v-if="loading" role="status">正在汇总测试评审…</p><p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="incomplete" class="workspace-alert" role="status">部分项目或测试评审未能汇总，当前结果可能不完整。</p>
    <p v-if="entries && !entries.length && !incomplete">暂无待处理的评审。</p>
    <div v-if="entries?.length" class="portfolio-criteria"><label>项目<select v-model="projectFilter" aria-label="测试评审项目筛选"><option value="">全部项目</option><option v-if="projectFilter && !projects.some(item=>item.id===projectFilter)" :value="projectFilter">该项目当前没有评审</option><option v-for="item in projects" :key="item.id" :value="item.id">{{item.label}}</option></select></label><label>标题或编号<input v-model="keyword" aria-label="搜索测试评审" maxlength="120" placeholder="搜索测试用例" /></label><label>排序<select v-model="sortOrder" aria-label="测试评审排序"><option value="oldest">最早发起</option><option value="newest">最近发起</option></select></label><button v-if="projectFilter || keyword" class="button button-secondary" type="button" aria-label="清除测试评审筛选" @click="clear">清除筛选</button></div><p v-if="numberFilterIncomplete" class="workspace-alert" role="status">部分用例编号暂不可用，编号筛选结果可能不完整。</p><p v-if="entries?.length && !filtered.length && !numberFilterIncomplete">没有符合条件的测试评审。</p><div v-if="shown.length" class="personal-table-wrap"><table class="personal-table portfolio-table personal-title-navigation" aria-label="待处理评审"><thead><tr><th scope="col">用例</th><th scope="col">项目</th><th scope="col">版本</th><th scope="col">评审状态</th><th scope="col">发起时间</th></tr></thead><tbody><tr v-for="entry in shown" :key="JSON.stringify([entry.project.tenant,entry.project.project,entry.review.id])"><td><span v-if="entry.caseNumber" class="workspace-meta">CASE-{{String(entry.caseNumber).padStart(5,'0')}}</span> <button type="button" class="record-title-button" :disabled="opening" :title="entry.review.title" :aria-label="`处理评审 ${entry.review.title}`" @click="emit('open',entry)">{{ entry.review.title }}</button></td><td :title="projectLabel(entry)">{{ projectLabel(entry) }}</td><td>第 {{ entry.review.caseVersion }} 版</td><td>{{ '待评审' }}</td><td>{{requestTime(entry.review.createdAt)}}</td></tr></tbody></table></div>
    <button v-if="entries && shown.length < filtered.length" class="button button-secondary" type="button" @click="visibleLimit += 50">显示更多</button>
  </section>
</template>
