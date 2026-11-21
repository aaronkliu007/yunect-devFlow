<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import AiWorkspace from './AiWorkspace.vue'
import WorkItemWorkspace from './WorkItemWorkspace.vue'
import ProjectWorkspace from './ProjectWorkspace.vue'
import RequirementWorkspace from './RequirementWorkspace.vue'
import PersonalWork from './PersonalWork.vue'
import PersonalPortfolio from './PersonalPortfolio.vue'
import PersonalSearch, { type SearchOpen } from './PersonalSearch.vue'
import DesignArtifactPreview from './DesignArtifactPreview.vue'
import RecentProjects from './RecentProjects.vue'
import PersonalTime from './PersonalTime.vue'
import PersonalMetrics from './PersonalMetrics.vue'
import ProjectMetrics from './ProjectMetrics.vue'
import ProjectOverviewStats from './ProjectOverviewStats.vue'
import ProjectActivity from './ProjectActivity.vue'
import RequirementMetrics from './RequirementMetrics.vue'
import ProjectTimeMetrics from './ProjectTimeMetrics.vue'
import TestExecutionMetrics from './TestExecutionMetrics.vue'
import TestManagement from './TestManagement.vue'
import PersonalTestAssignments from './PersonalTestAssignments.vue'
import PersonalTestReviews from './PersonalTestReviews.vue'
import PersonalRequirementAcceptance from './PersonalRequirementAcceptance.vue'
import WorkbenchCustomizer from './WorkbenchCustomizer.vue'
import PersonalDesignReviews from './PersonalDesignReviews.vue'
import ProjectReleaseVersions from './ProjectReleaseVersions.vue'
import ProjectIterations from './ProjectIterations.vue'
import type { PersonalTestReviewOpen } from '../testReviews'
import type { PersonalTestOpen } from '../testAssignments'
import { WorkflowError, workflowRequest } from '../api/workflow'
import type { PortfolioItem } from '../api/personalPortfolio'
import type { PersonalTimeEdit, ProjectSelection } from '../types'
interface Props { productVersion: string; modules: string[]; projectName: string; projectIdentifier: string; accessToken?: string; capabilities?: string[] }
type Route = 'my-work' | 'my-time' | 'my-metrics' | 'projects' | 'project-overview' | 'requirements' | 'work-items' | 'test-cases' | 'versions' | 'iterations' | 'project-metrics' | 'ai'
const props = defineProps<Props>()
const emit = defineEmits<{ 'session-expired': []; 'login-requested': [] }>()
const selectedProject = ref<ProjectSelection | null>(null)
const scopeEpoch = ref(0); const scopeError = ref(''); const scopeDraft = ref('')
const aiWorkspace = ref<InstanceType<typeof AiWorkspace> | null>(null)
const workItemWorkspace = ref<InstanceType<typeof WorkItemWorkspace> | null>(null)
const requirementWorkspace = ref<InstanceType<typeof RequirementWorkspace> | null>(null)
const personalPortfolio = ref<InstanceType<typeof PersonalPortfolio> | null>(null)
const personalSearch = ref<InstanceType<typeof PersonalSearch> | null>(null)
const designPreview=ref<SearchOpen|null>(null)
const personalTime = ref<InstanceType<typeof PersonalTime> | null>(null)
const personalTests = ref<InstanceType<typeof PersonalTestAssignments> | null>(null)
const personalReviews = ref<InstanceType<typeof PersonalTestReviews> | null>(null)
const personalAcceptance = ref<InstanceType<typeof PersonalRequirementAcceptance> | null>(null)
const workbenchCustomizer=ref<InstanceType<typeof WorkbenchCustomizer>|null>(null)
const customizerEditing=ref(false)
const personalDesignReviews = ref<InstanceType<typeof PersonalDesignReviews> | null>(null)
const projectVersions = ref<InstanceType<typeof ProjectReleaseVersions> | null>(null)
const projectIterations = ref<InstanceType<typeof ProjectIterations> | null>(null)
const testManagement = ref<InstanceType<typeof TestManagement> | null>(null)
function setPersonalWidgetRef(id:string,value:unknown):void {
 if(id==='work-items')personalPortfolio.value=value as InstanceType<typeof PersonalPortfolio>|null
 else if(id==='requirement-acceptance')personalAcceptance.value=value as InstanceType<typeof PersonalRequirementAcceptance>|null
 else if(id==='test-assignments')personalTests.value=value as InstanceType<typeof PersonalTestAssignments>|null
 else if(id==='test-reviews')personalReviews.value=value as InstanceType<typeof PersonalTestReviews>|null
 else if(id==='design-reviews')personalDesignReviews.value=value as InstanceType<typeof PersonalDesignReviews>|null
}

const businessCanSwitchProject = (): boolean => (aiWorkspace.value?.canSwitchProject() ?? true) && (workItemWorkspace.value?.canSwitchProject() ?? true) && (requirementWorkspace.value?.canSwitchProject() ?? true) && (testManagement.value?.canSwitchProject() ?? true) && (personalDesignReviews.value?.canSwitchProject() ?? true) && (projectVersions.value?.canSwitchProject() ?? true) && (projectIterations.value?.canSwitchProject() ?? true)
const canSwitchProject = ():boolean => businessCanSwitchProject() && (workbenchCustomizer.value?.canSwitchProject() ?? true)
const defaultWidgets=['work-items','recent-projects','requirement-acceptance','test-assignments','test-reviews','design-reviews']
const workbenchLayout=ref<{revision:number;preset:string;order:string[];hidden:string[]}>({revision:0,preset:'default',order:[...defaultWidgets],hidden:[]})
const availableWorkbenchWidgets=computed(()=>[
 {id:'recent-projects',label:'最近访问项目',available:hasProjectApi.value && capabilities.value.has('personal-recent-projects')},
 {id:'work-items',label:'我的工作项',available:true},
 {id:'requirement-acceptance',label:'我的需求验收',available:hasRequirementApi.value && hasProjectApi.value && capabilities.value.has('personal-requirement-acceptance')},
 {id:'test-assignments',label:'我的测试任务',available:hasTests.value && capabilities.value.has('personal-test-assignments')},
 {id:'test-reviews',label:'我的测试评审',available:hasTests.value && capabilities.value.has('personal-test-reviews')},
 {id:'design-reviews',label:'我的成果评审',available:moduleSet.value.has('design-artifact') && capabilities.value.has('personal-design-reviews')}
 ].filter(item=>item.available).map(({id,label})=>({id,label})))
const showWorkFromMetrics=ref(false)
const renderedWidgets=computed(()=>{const available=new Set(availableWorkbenchWidgets.value.map(item=>item.id));return [...workbenchLayout.value.order,...defaultWidgets.filter(id=>!workbenchLayout.value.order.includes(id))].filter((id,index,all)=>all.indexOf(id)===index && available.has(id) && (!workbenchLayout.value.hidden.includes(id) || (id==='work-items' && showWorkFromMetrics.value)))})
const moduleSet = computed(() => new Set(props.modules)); const capabilities = computed(() => new Set(props.capabilities ?? []))
const hasProjectApi = computed(() => moduleSet.value.has('project') && capabilities.value.has('project-directory'))
const hasWorkItemApi = computed(() => moduleSet.value.has('work-item') && capabilities.value.has('work-item-api'))
const hasPortfolio = computed(() => hasProjectApi.value && hasWorkItemApi.value && capabilities.value.has('personal-portfolio'))
const hasPersonalTime = computed(() => hasProjectApi.value && capabilities.value.has('personal-time-portfolio'))
const hasPersonalMetrics = computed(() => hasPortfolio.value || hasPersonalTime.value)
const hasRequirementApi = computed(() => moduleSet.value.has('requirement') && capabilities.value.has('requirement-api'))
const hasProjectOverview = computed(() => hasWorkItemApi.value || (hasRequirementApi.value && capabilities.value.has('requirement-status-activity')) || (hasTests.value && capabilities.value.has('test-execution-project-page')))
const hasRequirementMetrics=computed(()=>hasRequirementApi.value && capabilities.value.has('requirement-status-summary'))
const hasDeliveryMetrics=computed(()=>hasWorkItemApi.value || hasRequirementMetrics.value || (hasTests.value && capabilities.value.has('test-execution-summary')))
const hasTests = computed(() => moduleSet.value.has('test-management') && capabilities.value.has('test-management-api'))
const hasAi = computed(() => (moduleSet.value.has('ai-copilot') || moduleSet.value.has('ai-runtime')) && capabilities.value.has('ai-workflow'))
const routes: Route[] = ['my-work','my-time','my-metrics','projects','project-overview','requirements','work-items','test-cases','versions','iterations','project-metrics','ai']
function routeFromHash(): Route { const value = window.location.hash.replace(/^#\//,'') as Route; return routes.includes(value) ? value : 'my-work' }
const route = ref<Route>(routeFromHash())
const isProjectRoute = computed(() => ['project-overview', 'requirements', 'work-items', 'test-cases', 'versions', 'iterations', 'project-metrics', 'ai'].includes(route.value))
watch(route,value=>{if(value!=='my-work'){designPreview.value=null;showWorkFromMetrics.value=false}})
function onHashChange(): void { route.value = routeFromHash() }
onMounted(() => window.addEventListener('hashchange', onHashChange))
onBeforeUnmount(() => window.removeEventListener('hashchange', onHashChange))
function navigate(next: Route): void { route.value = next; if (window.location.hash !== `#/${next}`) window.location.hash = `/${next}` }
async function openWorkFromMetrics(status:'all'|'TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE'):Promise<void>{if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换。';return}const token=props.accessToken;scopeError.value='';showWorkFromMetrics.value=true;navigate('my-work');await nextTick();if(props.accessToken===token && route.value==='my-work')personalPortfolio.value?.showStatus(status)}
function openTimeFromMetrics(range:{from:string;to:string}|null):void{if(range)personalTime.value?.setRange(range.from,range.to);navigate('my-time')}
watch(() => props.accessToken, (token, previous) => {
  designPreview.value=null
  if (token && token !== previous) { showWorkFromMetrics.value=false; selectedProject.value = null; scopeEpoch.value++; scopeError.value = ''; scopeDraft.value=''; navigate('my-work') }
})
function follow(event: MouseEvent, next: Route): void { if (event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey) { event.preventDefault(); navigate(next) } }
function projectLanding():Route { return hasProjectOverview.value ? 'project-overview' : hasRequirementApi.value ? 'requirements' : hasTests.value ? 'test-cases' : hasProjectApi.value && capabilities.value.has('project-iterations') ? 'iterations' : 'projects' }
function selectProject(value: ProjectSelection): void { scopeError.value = ''; selectedProject.value = value; navigate(projectLanding()) }
const recentRefresh=ref(0),recentSaveWarning=ref(false)
watch(()=>props.accessToken,()=>{recentSaveWarning.value=false})
watch(selectedProject,async value=>{if(!value || !props.accessToken || !capabilities.value.has('personal-recent-projects'))return;const token=props.accessToken;try{await workflowRequest<boolean>(token,'/api/v1/my/recent-projects','POST',{tenant:value.tenant,project:value.project});if(token===props.accessToken && selectedProject.value===value){recentSaveWarning.value=false;recentRefresh.value++}}catch{if(token===props.accessToken && selectedProject.value===value)recentSaveWarning.value=true}})
async function openRecentProject(project:ProjectSelection):Promise<void>{
 if(portfolioOpening.value)return;if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}
 const token=props.accessToken ?? '',previous=selectedProject.value,scope=`/api/v1/tenants/${encodeURIComponent(project.tenant)}/projects/${encodeURIComponent(project.project)}`;portfolioOpening.value=true;scopeError.value=''
 try{const permissions=await workflowRequest<string[]>(token,`${scope}/my-permissions`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!permissions.includes('VIEW'))throw new WorkflowError(403);const summary=await workflowRequest<{name:string}>(token,`${scope}/summary`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}selectedProject.value={...project,name:summary.name,permissions};navigate(projectLanding())}
 catch(e){if(props.accessToken!==token)return;if(e instanceof WorkflowError && e.status===401)emit('session-expired');else{if(e instanceof WorkflowError && e.status===403)recentRefresh.value++;scopeError.value=e instanceof WorkflowError && e.status===403?'项目访问权限已变化，请刷新工作台。':'项目暂时无法打开，请稍后重试。'}}finally{portfolioOpening.value=false}
}
function openProjectTimeMetric(range:{from:string;to:string}):void {
 if(!canSwitchProject() || !workItemWorkspace.value?.openProjectTime(range)){scopeError.value='当前内容尚未保存或没有项目工时查看权限。';return}
 scopeError.value='';navigate('work-items')
}
function openRequirementMetric(status:string):void {
 if(!canSwitchProject() || !requirementWorkspace.value?.showSummary(status)){scopeError.value='当前内容尚未保存，请先处理后再查看需求。';return}
 scopeError.value='';navigate('requirements')
}
function openProjectMetric(type:'TASK'|'DEFECT',status:'ALL'|'TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE'):void {
 if (!canSwitchProject() || !workItemWorkspace.value?.showSummary(type,status)) { scopeError.value='当前内容尚未保存，请先处理后再查看工作项。'; return }
 scopeError.value=''; navigate('work-items')
}
function openIterationRequirementFilter(iteration:{id:string;name:string},status:string):void {
 if(!canSwitchProject() || !requirementWorkspace.value?.showSummary(status,iteration)){scopeError.value='当前内容尚未保存，请先处理后再查看需求。';return}
 scopeError.value='';navigate('requirements')
}
function openIterationWorkFilter(iteration:{id:string;name:string},type:'TASK'|'DEFECT',status:'TODO'|'IN_PROGRESS'|'BLOCKED'|'READY_FOR_TEST'|'DONE'):void {
 if(!canSwitchProject() || !workItemWorkspace.value?.showSummary(type,status,iteration)){scopeError.value='当前内容尚未保存，请先处理后再查看工作项。';return}
 scopeError.value='';navigate('work-items')
}
function clearRevokedProject(): void { selectedProject.value = null; scopeEpoch.value++; scopeError.value = '项目访问权限已变化，当前项目的页面内容及未保存草稿已清除，请重新选择有权访问的项目。'; navigate('my-work') }
function versionAccessDenied(status:number,draft:string):void {scopeDraft.value=draft;selectedProject.value=null;scopeEpoch.value++;scopeError.value=status===401?'登录已失效。':'项目访问权限已变化。';navigate('my-work');if(status===401)emit('session-expired')}
async function openAssigned(id: string): Promise<void> {
  const opened = await workItemWorkspace.value?.openAssigned(id)
  navigate('work-items')
  if (!opened) return
}
async function openRequirementWorkItem(id: string): Promise<void> {
  if (!canSwitchProject()) { scopeError.value = '当前内容尚未保存，请先处理后再打开工作项。'; return }
  const token = props.accessToken; const project = selectedProject.value
  const opened = await workItemWorkspace.value?.openAssigned(id)
  if (props.accessToken !== token || selectedProject.value !== project) return
  if (opened) navigate('work-items')
  else if(workItemWorkspace.value?.wasOpenDenied())clearRevokedProject()
  else scopeError.value = '工作项未能打开，请检查项目权限后重试。'
}
async function openDefectTestExecution(entry:{caseId:string;executionId:string}):Promise<void>{
 if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再打开测试记录。';return}
 const token=props.accessToken,project=selectedProject.value;const opened=await testManagement.value?.openExecution(entry.caseId,entry.executionId)
 if(props.accessToken!==token || selectedProject.value!==project)return
 if(opened)navigate('test-cases');else if(testManagement.value?.wasExecutionOpenDenied())clearRevokedProject();else scopeError.value='测试记录未能打开，请检查项目权限后重试。'
}
async function openVersionRequirement(item:{id:string;version:number;title:string}):Promise<void>{
 if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再打开需求。';return}
 const token=props.accessToken,project=selectedProject.value;const opened=await requirementWorkspace.value?.openReferenced(item)
 if(props.accessToken!==token || selectedProject.value!==project)return
 if(opened){navigate('requirements');await nextTick();document.querySelector<HTMLButtonElement>('.requirement-detail .detail-close')?.focus()}
 else if(requirementWorkspace.value?.wasReferenceOpenDenied())clearRevokedProject()
 else scopeError.value='需求未能打开，请检查项目权限后重试。'
}
const portfolioOpening = ref(false)
async function openPortfolioItem(item: Pick<PortfolioItem, 'id' | 'project'> & { timeEdit?: PersonalTimeEdit }): Promise<void> {
  if (portfolioOpening.value) return
  if (!canSwitchProject()) { scopeError.value = '当前内容尚未保存，请先处理后再切换项目。'; return }
  const token = props.accessToken ?? ''; const previousProject = selectedProject.value
  portfolioOpening.value = true; scopeError.value = ''
  try {
    const path = `/api/v1/tenants/${encodeURIComponent(item.project.tenant)}/projects/${encodeURIComponent(item.project.project)}/my-permissions`
    const permissions = await workflowRequest<string[]>(token, path)
    if (props.accessToken !== token || selectedProject.value !== previousProject) return
    if (!permissions.includes('VIEW')) throw new WorkflowError(403)
    if (item.timeEdit && !permissions.includes('LOG_TIME')) { scopeError.value = '当前没有更正或作废工时的权限。'; return }
    if (!canSwitchProject()) { scopeError.value = '当前内容尚未保存，请先处理后再切换项目。'; return }
    selectedProject.value = { ...item.project, permissions }
    await nextTick()
    const opened = await workItemWorkspace.value?.openAssigned(item.id.value, item.timeEdit)
    if (props.accessToken !== token) return
    if (opened) navigate('work-items')
    else if (workItemWorkspace.value?.wasOpenDenied()) {
      personalPortfolio.value?.invalidateProject(item.project.tenant, item.project.project); personalTime.value?.invalidateProject(item.project.tenant, item.project.project); personalSearch.value?.invalidateProject(item.project.tenant, item.project.project)
      selectedProject.value = null; scopeEpoch.value++
      scopeError.value = '项目访问权限已变化，请刷新工作台。'
    } else scopeError.value = '工作项未能打开，请刷新工作台后重试。'
  } catch (cause) {
    if (props.accessToken !== token) return
    if (cause instanceof WorkflowError && cause.status === 401) emit('session-expired')
    else { if (cause instanceof WorkflowError && cause.status === 403) { personalPortfolio.value?.invalidateProject(item.project.tenant, item.project.project); personalTime.value?.invalidateProject(item.project.tenant, item.project.project); personalSearch.value?.invalidateProject(item.project.tenant, item.project.project) } scopeError.value = cause instanceof Error ? cause.message : '工作项暂时无法打开。' }
  } finally { portfolioOpening.value = false }
}
async function openSearchResult(item:SearchOpen):Promise<void>{
 if(item.type==='DESIGN_ARTIFACT'){designPreview.value=item;return}
 if(item.type==='TASK' || item.type==='DEFECT'){await openPortfolioItem({id:{value:item.id},project:item.project});return}
 if(portfolioOpening.value)return
 if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}
 const token=props.accessToken ?? '',previous=selectedProject.value,scope=`/api/v1/tenants/${encodeURIComponent(item.project.tenant)}/projects/${encodeURIComponent(item.project.project)}`;portfolioOpening.value=true;scopeError.value=''
 try{const permissions=await workflowRequest<string[]>(token,`${scope}/my-permissions`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!permissions.includes('VIEW'))throw new WorkflowError(403);const summary=await workflowRequest<{name:string}>(token,`${scope}/summary`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}selectedProject.value={...item.project,name:summary.name,permissions};await nextTick();const project=selectedProject.value;const opened=item.type==='TEST_CASE' ? await testManagement.value?.openCase(item.id,item.version) : await requirementWorkspace.value?.openReferenced({id:item.id,version:item.version,title:item.title});if(props.accessToken!==token || selectedProject.value!==project)return;if(opened)navigate(item.type==='TEST_CASE'?'test-cases':'requirements');else{if(item.type==='TEST_CASE' && testManagement.value?.wasCaseOpenDenied()){personalSearch.value?.invalidateProject(item.project.tenant,item.project.project);selectedProject.value=null;scopeEpoch.value++}scopeError.value='内容未能打开，请刷新搜索结果后重试。'}}catch(e){if(props.accessToken!==token)return;if(e instanceof WorkflowError && e.status===401)emit('session-expired');else{if(e instanceof WorkflowError && e.status===403)personalSearch.value?.invalidateProject(item.project.tenant,item.project.project);scopeError.value=e instanceof WorkflowError && e.status===403?'项目权限已变化，请重新搜索。':'需求暂时无法打开，请稍后重试。'}}finally{portfolioOpening.value=false}
}
function previewAccessDenied(status:number):void{const item=designPreview.value;designPreview.value=null;if(status===403 && item){personalSearch.value?.invalidateProject(item.project.tenant,item.project.project);scopeError.value='项目权限已变化，请重新搜索。'}}
function previewRequirement(item:{id:string;version:number;title:string;project:SearchOpen['project']}):void{designPreview.value=null;void openSearchResult({...item,type:'REQUIREMENT',status:null})}
async function openPersonalAcceptance(entry:{project:Pick<ProjectSelection,'tenant'|'project'|'name'>;requirement:{id:string;version:number;title:string}}):Promise<void>{
 if(portfolioOpening.value)return
 if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}
 const token=props.accessToken ?? '',previous=selectedProject.value,scope=`/api/v1/tenants/${encodeURIComponent(entry.project.tenant)}/projects/${encodeURIComponent(entry.project.project)}`;portfolioOpening.value=true;scopeError.value=''
 try{const permissions=await workflowRequest<string[]>(token,`${scope}/my-permissions`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!permissions.includes('VIEW') || !permissions.includes('EDIT_REQUIREMENT'))throw new WorkflowError(403);const current=await workflowRequest<{id:string;version:number;title:string}>(token,`${scope}/requirements/${encodeURIComponent(entry.requirement.id)}/acceptance-owner/mine`);if(props.accessToken!==token || selectedProject.value!==previous)return;if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}selectedProject.value={...entry.project,permissions};await nextTick();const opened=await requirementWorkspace.value?.openReferenced(current);if(props.accessToken!==token)return;if(opened){navigate('requirements');await nextTick();document.querySelector<HTMLButtonElement>('.requirement-detail .detail-close')?.focus()}else{personalAcceptance.value?.invalidateProject(entry.project.tenant,entry.project.project);scopeError.value='需求验收待办不可用，请刷新工作台。'}}
 catch(cause){if(props.accessToken!==token)return;if(cause instanceof WorkflowError && cause.status===401)emit('session-expired');else{if(cause instanceof WorkflowError && cause.status===403)personalAcceptance.value?.invalidateProject(entry.project.tenant,entry.project.project);scopeError.value=cause instanceof Error?cause.message:'需求验收待办暂时无法打开。'}}finally{portfolioOpening.value=false}
}
async function openPersonalTest(entry: PersonalTestOpen): Promise<void> {
  if (portfolioOpening.value) return
  if (!canSwitchProject()) { scopeError.value='当前内容尚未保存，请先处理后再切换项目。'; return }
  const token=props.accessToken ?? ''; const previous=selectedProject.value; portfolioOpening.value=true; scopeError.value=''
  try {
    const url=`/api/v1/tenants/${encodeURIComponent(entry.project.tenant)}/projects/${encodeURIComponent(entry.project.project)}/my-permissions`
    const permissions=await workflowRequest<string[]>(token,url)
    if (props.accessToken!==token || selectedProject.value!==previous) return
    if (!permissions.includes('VIEW') || !permissions.includes('EXECUTE_TESTS')) throw new WorkflowError(403)
    if (!canSwitchProject()) { scopeError.value='当前内容尚未保存，请先处理后再切换项目。'; return }
    selectedProject.value={...entry.project,permissions}; await nextTick()
    const opened=await testManagement.value?.openAssignment(entry.assignment.id)
    if (props.accessToken!==token) return
    if (opened) navigate('test-cases')
    else { personalTests.value?.invalidateProject(entry.project.tenant,entry.project.project); selectedProject.value=null; scopeEpoch.value++; scopeError.value='测试待办不可用或权限已变化，请刷新工作台。' }
  } catch (cause) {
    if (props.accessToken!==token) return
    if (cause instanceof WorkflowError && cause.status===401) emit('session-expired')
    else { if (cause instanceof WorkflowError && cause.status===403) personalTests.value?.invalidateProject(entry.project.tenant,entry.project.project); scopeError.value=cause instanceof Error ? cause.message : '测试待办暂时无法打开。' }
  } finally { portfolioOpening.value=false }
}
async function openPersonalReview(entry:PersonalTestReviewOpen):Promise<void>{
  if(portfolioOpening.value)return
  if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}
  const token=props.accessToken ?? '';const previous=selectedProject.value;portfolioOpening.value=true;scopeError.value=''
  try{const url=`/api/v1/tenants/${encodeURIComponent(entry.project.tenant)}/projects/${encodeURIComponent(entry.project.project)}/my-permissions`;const permissions=await workflowRequest<string[]>(token,url)
    if(props.accessToken!==token || selectedProject.value!==previous)return
    if(!permissions.includes('VIEW'))throw new WorkflowError(403)
    if(!canSwitchProject()){scopeError.value='当前内容尚未保存，请先处理后再切换项目。';return}
    selectedProject.value={...entry.project,permissions};await nextTick()
    const opened=await testManagement.value?.openReview(entry.review.id);if(props.accessToken!==token)return
    if(opened)navigate('test-cases');else{personalReviews.value?.invalidateProject(entry.project.tenant,entry.project.project);selectedProject.value=null;scopeEpoch.value++;scopeError.value='评审待办不可用或权限已变化，请刷新工作台。'}
  }catch(cause){if(props.accessToken!==token)return;if(cause instanceof WorkflowError && cause.status===401)emit('session-expired');else{if(cause instanceof WorkflowError && cause.status===403)personalReviews.value?.invalidateProject(entry.project.tenant,entry.project.project);scopeError.value=cause instanceof Error ? cause.message : '评审暂时无法打开。'}}finally{portfolioOpening.value=false}
}
</script>
<template>
  <div class="product-shell">
    <a class="skip-link" href="#main-content" @click.prevent="($event.currentTarget as HTMLElement).closest('.product-shell')?.querySelector<HTMLElement>('#main-content')?.focus()">跳到主要内容</a>
    <header class="global-header">
      <a class="brand" href="#/my-work" aria-label="DevFlow 首页" @click="follow($event,'my-work')"><span class="brand-copy"><strong>DevFlow</strong></span></a>
      <nav class="global-nav" aria-label="全局导航"><a href="#/my-work" :class="{ 'is-current': route === 'my-work' || route === 'my-time' || route === 'my-metrics' }" :aria-current="route === 'my-work' || route === 'my-time' || route === 'my-metrics' ? 'page' : undefined" @click="follow($event,'my-work')">我的工作</a><a v-if="hasProjectApi" href="#/projects" :class="{ 'is-current': route !== 'my-work' && route !== 'my-time' && route !== 'my-metrics' }" :aria-current="route === 'projects' ? 'page' : undefined" @click="follow($event,'projects')">项目</a></nav>
    </header>
    <nav v-if="isProjectRoute" class="project-navigation" aria-label="项目导航">
      <button v-if="hasProjectApi" class="project-navigation-context" type="button" :aria-label="selectedProject ? `切换项目：${selectedProject.name}` : '选择项目'" :title="selectedProject?.name" @click="navigate('projects')">{{ selectedProject?.name ?? '选择项目' }} <span aria-hidden="true">⌄</span></button>
      <a v-if="hasProjectOverview" href="#/project-overview" :class="{ active: route === 'project-overview' }" :aria-current="route === 'project-overview' ? 'page' : undefined" @click="follow($event,'project-overview')">概览</a>
      <a v-if="hasRequirementApi" href="#/requirements" :class="{ active: route === 'requirements' }" :aria-current="route === 'requirements' ? 'page' : undefined" @click="follow($event,'requirements')">需求</a>
      <a v-if="hasWorkItemApi" href="#/work-items" :class="{ active: route === 'work-items' }" :aria-current="route === 'work-items' ? 'page' : undefined" @click="follow($event,'work-items')">工作项</a>
      <a v-if="hasTests" href="#/test-cases" :class="{ active: route === 'test-cases' }" :aria-current="route === 'test-cases' ? 'page' : undefined" @click="follow($event,'test-cases')">测试用例</a>
      <a v-if="hasProjectApi && capabilities.has('project-versions')" href="#/versions" :class="{ active: route === 'versions' }" :aria-current="route === 'versions' ? 'page' : undefined" @click="follow($event,'versions')">版本</a>
      <a v-if="hasProjectApi && capabilities.has('project-iterations')" href="#/iterations" :class="{ active: route === 'iterations' }" :aria-current="route === 'iterations' ? 'page' : undefined" @click="follow($event,'iterations')">迭代</a>
      <a v-if="hasDeliveryMetrics" href="#/project-metrics" :class="{ active: route === 'project-metrics' }" :aria-current="route === 'project-metrics' ? 'page' : undefined" @click="follow($event,'project-metrics')">交付统计</a>
      <a v-if="hasAi" href="#/ai" :class="{ active: route === 'ai' }" :aria-current="route === 'ai' ? 'page' : undefined" @click="follow($event,'ai')">AI 协作</a>
    </nav>
    <div class="workspace" :class="{ 'project-mode': isProjectRoute }">
      <aside v-if="!isProjectRoute" class="side-navigation">
        <p class="side-label">工作空间</p>
        <nav aria-label="工作空间导航">
          <a href="#/my-work" :class="{ active: route === 'my-work' }" @click="follow($event,'my-work')"><span class="nav-marker" aria-hidden="true">我</span><span>工作台</span></a>
          <a v-if="hasPersonalTime" href="#/my-time" :class="{ active: route === 'my-time' }" @click="follow($event,'my-time')"><span class="nav-marker" aria-hidden="true">时</span><span>我的工时</span></a>
          <a v-if="hasPersonalMetrics" href="#/my-metrics" :class="{ active: route === 'my-metrics' }" @click="follow($event,'my-metrics')"><span class="nav-marker" aria-hidden="true">统</span><span>个人统计</span></a>
          <a v-if="hasProjectApi" href="#/projects" :class="{ active: route === 'projects' }" @click="follow($event,'projects')"><span class="nav-marker" aria-hidden="true">项</span><span>项目</span></a>
          <a v-if="hasRequirementApi" href="#/requirements" :class="{ active: route === 'requirements' }" @click="follow($event,'requirements')"><span class="nav-marker" aria-hidden="true">需</span><span>需求</span></a>
          <a v-if="hasWorkItemApi" href="#/work-items" :class="{ active: route === 'work-items' }" @click="follow($event,'work-items')"><span class="nav-marker" aria-hidden="true">工</span><span>工作项</span></a>
          <a v-if="hasAi" href="#/ai" :class="{ active: route === 'ai' }" @click="follow($event,'ai')"><span class="nav-marker" aria-hidden="true">AI</span><span>AI 协作</span></a>
        </nav>
        <div v-if="selectedProject" class="selected-project"><span>当前项目</span><strong :title="selectedProject.name">{{ selectedProject.name }}</strong></div>
      </aside>
      <main id="main-content" class="main-content" tabindex="-1">
        <p v-if="scopeError" class="workspace-alert" role="alert">{{ scopeError }}</p>
        <div v-if="scopeDraft" class="workspace-form"><label>未保存的内容<textarea :value="scopeDraft" aria-label="未保存的项目草稿" readonly rows="4" /></label><button class="button button-secondary" @click="scopeDraft=''">清除草稿</button></div>
        <div v-show="route === 'my-work'" class="personal-heading"><h1>工作台</h1><button v-if="!hasPortfolio && selectedProject && renderedWidgets.includes('work-items')" class="button button-secondary" @click="navigate('projects')">切换项目</button></div>
        <DesignArtifactPreview v-if="designPreview" :access-token="accessToken ?? ''" :entry="designPreview" @close="designPreview=null" @requirement="previewRequirement" @access-denied="previewAccessDenied" @session-expired="emit('session-expired')" />
        <PersonalSearch ref="personalSearch" v-if="capabilities.has('personal-search')" v-show="route === 'my-work'" :access-token="accessToken ?? ''" :active="route === 'my-work'" :opening="portfolioOpening" @open="openSearchResult" @session-expired="emit('session-expired')" />
        <WorkbenchCustomizer v-if="capabilities.has('personal-workbench-settings')" v-show="route === 'my-work'" ref="workbenchCustomizer" :access-token="accessToken ?? ''" :active="route === 'my-work'" :available="availableWorkbenchWidgets" :allow-save="businessCanSwitchProject" @change="workbenchLayout=$event" @edit-change="customizerEditing=$event" @session-expired="emit('session-expired')" />
        <div v-show="route === 'my-work'" :inert="customizerEditing || undefined" class="personal-widgets">
          <template v-for="widget in renderedWidgets" :key="widget">
            <RecentProjects v-if="widget === 'recent-projects'" :access-token="accessToken ?? ''" :active="route === 'my-work'" :refresh="recentRefresh" :opening="portfolioOpening" :save-warning="recentSaveWarning" @open="openRecentProject" @session-expired="emit('session-expired')" />
            <PersonalPortfolio v-else-if="widget === 'work-items' && hasPortfolio" :ref="el=>setPersonalWidgetRef('work-items',el)" hide-heading :access-token="accessToken ?? ''" :active="route === 'my-work'" :opening="portfolioOpening" :server-aggregation="capabilities.has('personal-portfolio-server')" :iteration-enabled="capabilities.has('personal-portfolio-iteration')" :acknowledgement-enabled="capabilities.has('personal-portfolio-acknowledgement')" :defer-enabled="capabilities.has('personal-deferred-work')" :order-enabled="capabilities.has('personal-work-order')" :saved-views-enabled="capabilities.has('personal-saved-views')" :saved-iteration-enabled="capabilities.has('personal-saved-views-iteration')" :saved-acknowledgement-enabled="capabilities.has('personal-saved-views-acknowledgement')" @open="openPortfolioItem" @session-expired="emit('session-expired')" />
            <PersonalWork v-else-if="widget === 'work-items'" hide-heading :active="route === 'my-work'" :enabled="hasWorkItemApi" :can-choose-project="hasProjectApi" :access-token="accessToken ?? ''" :selection="selectedProject" @choose-project="navigate('projects')" @open="openAssigned" @session-expired="emit('session-expired')" @scope-denied="clearRevokedProject" />
            <PersonalRequirementAcceptance v-else-if="widget === 'requirement-acceptance'" :ref="el=>setPersonalWidgetRef('requirement-acceptance',el)" :access-token="accessToken ?? ''" :active="route === 'my-work'" :opening="portfolioOpening" @open="openPersonalAcceptance" @session-expired="emit('session-expired')" />
            <PersonalTestAssignments v-else-if="widget === 'test-assignments'" :ref="el=>setPersonalWidgetRef('test-assignments',el)" :access-token="accessToken ?? ''" :active="route === 'my-work'" :opening="portfolioOpening" @open="openPersonalTest" @session-expired="emit('session-expired')" />
            <PersonalTestReviews v-else-if="widget === 'test-reviews'" :ref="el=>setPersonalWidgetRef('test-reviews',el)" :access-token="accessToken ?? ''" :active="route === 'my-work'" :opening="portfolioOpening" @open="openPersonalReview" @session-expired="emit('session-expired')" />
            <PersonalDesignReviews v-else-if="widget === 'design-reviews'" :ref="el=>setPersonalWidgetRef('design-reviews',el)" :access-token="accessToken ?? ''" :active="route === 'my-work'" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" />
          </template>
        </div>
        <PersonalTime v-if="hasPersonalTime" :status-filter-enabled="capabilities.has('personal-time-status-filter')" :project-filter-enabled="capabilities.has('personal-time-project-filter')" :project-choices-enabled="capabilities.has('personal-time-project-choices')" v-show="route === 'my-time'" ref="personalTime" :access-token="accessToken ?? ''" :active="route === 'my-time'" :opening="portfolioOpening" :can-open="hasWorkItemApi" :can-edit="capabilities.has('time-entry-api')" @open="openPortfolioItem" @session-expired="emit('session-expired')" />
        <PersonalMetrics v-if="hasPersonalMetrics" v-show="route === 'my-metrics'" :access-token="accessToken ?? ''" :active="route === 'my-metrics'" :work-enabled="hasPortfolio" :time-enabled="hasPersonalTime" :server-aggregation="capabilities.has('personal-portfolio-server')" @navigate="navigate($event)" @open-work="openWorkFromMetrics" @open-time="openTimeFromMetrics" @session-expired="emit('session-expired')" />
        <ProjectWorkspace v-if="hasProjectApi" v-show="route === 'projects'" :key="scopeEpoch" :access-token="accessToken ?? ''" :allow-selection="canSwitchProject" :active="route === 'projects'" discover-tenants @select="selectProject" @session-expired="emit('session-expired')" />
        <ProjectOverviewStats v-if="hasWorkItemApi && capabilities.has('work-item-status-summary') && selectedProject" v-show="route === 'project-overview'" :key="scopeEpoch" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-overview'" @open-items="openProjectMetric" @scope-denied="clearRevokedProject" @session-expired="emit('session-expired')" />
        <PersonalWork v-if="hasWorkItemApi && selectedProject" v-show="route === 'project-overview'" :key="scopeEpoch" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-overview'" :server-unfinished-enabled="capabilities.has('personal-unfinished-work-page')" :server-unfinished-plans-enabled="capabilities.has('personal-unfinished-work-plan-page')" :enabled="true" hide-heading overview @open="openRequirementWorkItem" @scope-denied="clearRevokedProject" @session-expired="emit('session-expired')" />
        <ProjectActivity v-if="selectedProject && ((hasWorkItemApi && capabilities.has('project-status-activity')) || (hasRequirementApi && capabilities.has('requirement-status-activity')) || (hasTests && capabilities.has('test-execution-project-page')))" v-show="route === 'project-overview'" :key="scopeEpoch" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-overview'" :work-enabled="hasWorkItemApi && capabilities.has('project-status-activity')" :requirement-enabled="hasRequirementApi && capabilities.has('requirement-status-activity')" :test-enabled="hasTests && capabilities.has('test-execution-project-page')" @open-work="openRequirementWorkItem" @open-requirement="openVersionRequirement" @open-test="openDefectTestExecution" @scope-denied="clearRevokedProject" @session-expired="emit('session-expired')" />
        <RequirementWorkspace v-if="hasRequirementApi" v-show="route === 'requirements' && !!selectedProject" :key="scopeEpoch" ref="requirementWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" :hierarchy-enabled="capabilities.has('requirement-hierarchy')" :excel-import-enabled="capabilities.has('requirement-excel-import')" :manual-decomposition-enabled="hasWorkItemApi && capabilities.has('requirement-work-item-link')" :manual-planning-enabled="capabilities.has('manual-task-initial-planning')" :design-enabled="capabilities.has('design-artifact-api')" :attachments-enabled="capabilities.has('requirement-attachments')" :target-version-enabled="capabilities.has('requirement-target-version')" :iteration-enabled="capabilities.has('requirement-iteration')" :lifecycle-enabled="capabilities.has('requirement-lifecycle')" :unknown-filter-enabled="capabilities.has('requirement-unknown-filter')" :criteria-enabled="capabilities.has('requirement-acceptance-criteria')" :acceptance-owner-enabled="capabilities.has('requirement-acceptance-owner')" :active="route === 'requirements' && !!selectedProject" compact @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" @tasks-may-have-changed="workItemWorkspace?.notifyExternalTasks($event)" @open-work-item="openRequirementWorkItem" />
        <WorkItemWorkspace v-if="hasWorkItemApi" v-show="route === 'work-items' && !!selectedProject" :key="scopeEpoch" ref="workItemWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" :hierarchy-enabled="capabilities.has('work-item-hierarchy')" :code-reference-enabled="capabilities.has('code-reference-api')" :target-version-enabled="capabilities.has('work-item-target-version')" :iteration-enabled="capabilities.has('work-item-iteration')" :requirement-links-enabled="capabilities.has('requirement-work-item-link')" :time-enabled="capabilities.has('time-entry-api')" :estimate-enabled="capabilities.has('work-item-estimate')" :acknowledgement-enabled="capabilities.has('work-item-acknowledgement')" :acknowledgement-history-enabled="capabilities.has('work-item-acknowledgement-history')" :defect-verification-enabled="capabilities.has('defect-verification')" :test-references-enabled="hasTests && capabilities.has('test-execution-defect-links')" :active="route === 'work-items' && !!selectedProject" compact @open-test-execution="openDefectTestExecution" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" />
        <TestManagement v-if="hasTests" v-show="route === 'test-cases' && !!selectedProject" :key="scopeEpoch" ref="testManagement" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'test-cases' && !!selectedProject" :requirement-enabled="hasRequirementApi" :defect-links-enabled="hasWorkItemApi && capabilities.has('test-execution-defect-links')" :evidence-enabled="capabilities.has('test-execution-evidence')" @open-work-item="openRequirementWorkItem" @assignments-changed="personalTests?.load()" @reviews-changed="personalReviews?.load()" @session-expired="emit('session-expired')" @login-requested="emit('login-requested')" />
        <ProjectReleaseVersions v-if="hasProjectApi && capabilities.has('project-versions') && selectedProject" v-show="route === 'versions'" :key="scopeEpoch" ref="projectVersions" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'versions'" :requirement-references-enabled="hasRequirementApi && capabilities.has('requirement-version-references')" :work-item-references-enabled="hasWorkItemApi && capabilities.has('work-item-version-references')" @open-requirement="openVersionRequirement" @open-work-item="openRequirementWorkItem" @access-denied="versionAccessDenied" />
        <ProjectIterations v-if="hasProjectApi && capabilities.has('project-iterations') && selectedProject" v-show="route === 'iterations'" :key="scopeEpoch" ref="projectIterations" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'iterations'" :requirement-references-enabled="capabilities.has('requirement-iteration')" :requirement-summary-enabled="capabilities.has('requirement-iteration-summary')" :requirement-filter-enabled="hasRequirementApi && capabilities.has('requirement-iteration') && capabilities.has('requirement-lifecycle')" :requirement-unknown-filter-enabled="capabilities.has('requirement-unknown-filter')" :work-item-references-enabled="hasWorkItemApi && capabilities.has('work-item-iteration')" :work-item-filter-enabled="hasWorkItemApi && capabilities.has('work-item-iteration')" @open-requirement-filter="openIterationRequirementFilter" @open-work-filter="openIterationWorkFilter" @open-work-item="openRequirementWorkItem" @open-requirement="openVersionRequirement" @access-denied="versionAccessDenied" />
        <ProjectMetrics v-if="hasWorkItemApi && selectedProject" :key="scopeEpoch" v-show="route === 'project-metrics'" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-metrics'" :summary-enabled="capabilities.has('work-item-status-summary')" @session-expired="emit('session-expired')" @scope-denied="clearRevokedProject" @open-items="openProjectMetric" />
        <RequirementMetrics v-if="hasRequirementMetrics && selectedProject" :key="scopeEpoch" v-show="route === 'project-metrics'" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-metrics'" :unknown-filter-enabled="capabilities.has('requirement-unknown-filter')" @session-expired="emit('session-expired')" @scope-denied="clearRevokedProject" @open-requirements="openRequirementMetric" />
        <ProjectTimeMetrics v-if="capabilities.has('time-entry-api') && selectedProject?.permissions?.includes('VIEW_PROJECT_TIME')" :key="scopeEpoch" v-show="route === 'project-metrics'" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-metrics'" @session-expired="emit('session-expired')" @open-detail="openProjectTimeMetric" />
        <TestExecutionMetrics v-if="hasTests && capabilities.has('test-execution-summary') && selectedProject" :key="scopeEpoch" v-show="route === 'project-metrics'" :access-token="accessToken ?? ''" :selection="selectedProject" :active="route === 'project-metrics'" :page-enabled="capabilities.has('test-execution-project-page')" :date-filter-enabled="capabilities.has('test-execution-date-filter')" :plan-filter-enabled="capabilities.has('test-execution-plan-filter')" @session-expired="emit('session-expired')" @scope-denied="clearRevokedProject" @open-execution="openDefectTestExecution" />
        <AiWorkspace v-if="hasAi" v-show="route === 'ai' && !!selectedProject" :key="scopeEpoch" ref="aiWorkspace" :access-token="accessToken ?? ''" :selection="selectedProject" @session-expired="emit('session-expired')" />
        <section v-if="!selectedProject && ((route === 'project-overview' && hasProjectOverview) || (route === 'requirements' && hasRequirementApi) || (route === 'work-items' && hasWorkItemApi) || (route === 'test-cases' && hasTests) || (route === 'iterations' && hasProjectApi && capabilities.has('project-iterations')) || (route === 'versions' && hasProjectApi && capabilities.has('project-versions')) || (route === 'project-metrics' && hasDeliveryMetrics) || (route === 'ai' && hasAi))" class="content-panel personal-empty"><div><h2>先选择一个项目</h2><p>选择项目后，可以查看对应的工作内容。</p></div><button v-if="hasProjectApi" class="button button-primary" type="button" @click="navigate('projects')">选择项目</button></section>
        <section v-if="(route === 'my-time' && !hasPersonalTime) || (route === 'my-metrics' && !hasPersonalMetrics) || (route === 'projects' && !hasProjectApi) || (route === 'project-overview' && !hasProjectOverview) || (route === 'requirements' && !hasRequirementApi) || (route === 'work-items' && !hasWorkItemApi) || (route === 'test-cases' && !hasTests) || (route === 'project-metrics' && !hasDeliveryMetrics) || (route === 'iterations' && (!hasProjectApi || !capabilities.has('project-iterations'))) || (route === 'versions' && (!hasProjectApi || !capabilities.has('project-versions'))) || (route === 'ai' && !hasAi)" class="content-panel"><h2>当前页面不可用</h2><p>请返回工作台或联系管理员。</p><a href="#/my-work" class="button button-secondary">返回工作台</a></section>
      </main>
    </div>
  </div>
</template>
