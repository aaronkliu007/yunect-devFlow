<script setup lang="ts">
import { Folders, Mail, RefreshCw, Building2, ArrowRight } from '@lucide/vue'

import {recoveryIdentity} from '../recoveryIdentity'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { WorkflowError, workflowRequest } from '../api/workflow'

const props = defineProps<{ accessToken: string; allowSelection?: () => boolean; discoverTenants?: boolean; active?: boolean }>()
const emit = defineEmits<{ 'session-expired': []; select: [value: { tenant: string; project: string; name: string; permissions?: string[] }]; 'permissions-changed': [scope: { tenant:string; project:string }] }>()
type Action = 'VIEW' | 'CREATE_WORK_ITEM' | 'UPDATE_WORK_ITEM' | 'VERIFY_DEFECT' | 'MANAGE_TEST_CASES' | 'EXECUTE_TESTS' | 'EDIT_REQUIREMENT' | 'MANAGE_PROJECT' | 'LOG_TIME' | 'VIEW_PROJECT_TIME' | 'MANAGE_PROJECT_TIME' | 'VIEW_PROJECT_BASELINE' | 'MANAGE_PROJECT_BASELINE'
type Project = { project: { localId: string }; name: string }
type ProjectPage = { items: Project[]; nextCursor: string | null }
type Member = { issuer: string; subject: string; permissions: Action[]; revision: number }
type GrantedMember=Member & {active:boolean}
type MemberCursor={issuer:string;subject:string}
type Change = { actorIssuer?: string; actorSubject: string; targetIssuer?: string; targetSubject: string; previousPermissions: Action[]; permissions: Action[]; occurredAt: string }
type Invitation = { id: string; project: { tenantId: { value: string }; localId: string }; homeTenant: { value: string }; targetIssuer: string; targetSubject: string; permissions: Action[]; status: 'PENDING' | 'ACCEPTED' | 'REVOKED'; expiresAt: string }
type InvitationCursor = { ownerTenant: string; projectId: string; id: string }
type InvitationPage = { items: Invitation[]; nextCursor: InvitationCursor | null }
type SentCursor = { createdAt:string; id:string }
type SentPage = { items:Invitation[]; nextCursor:SentCursor|null }
type InvitationEvent = { type: string; actorIssuer?: string; actorSubject: string; occurredAt: string }
const options: { value: Action; label: string }[] = [
  { value: 'VIEW', label: '查看项目' }, { value: 'CREATE_WORK_ITEM', label: '创建工作项' },
  { value: 'UPDATE_WORK_ITEM', label: '更新工作项' }, { value: 'EDIT_REQUIREMENT', label: '编辑需求' },
  { value: 'VERIFY_DEFECT', label: '复测缺陷' }, { value: 'MANAGE_TEST_CASES', label: '维护测试用例' }, { value: 'EXECUTE_TESTS', label: '执行测试用例' },
  { value: 'LOG_TIME', label: '登记工时' },
  { value: 'VIEW_PROJECT_TIME', label: '查看项目工时' },
  { value: 'MANAGE_PROJECT_TIME', label: '代为更正项目工时（需同时授予查看项目工时）' },
  { value: 'VIEW_PROJECT_BASELINE', label: '查看项目基线' },
  { value: 'MANAGE_PROJECT_BASELINE', label: '建立项目基线（需同时授予查看项目基线）' },
  { value: 'MANAGE_PROJECT', label: '管理项目成员' },
]
const permissionTemplates:Record<string,Action[]>={
  developer:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','LOG_TIME'],
  tester:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','VERIFY_DEFECT','MANAGE_TEST_CASES','EXECUTE_TESTS','LOG_TIME'],
  'test-manager':['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','VERIFY_DEFECT','MANAGE_TEST_CASES','EXECUTE_TESTS','LOG_TIME'],
  'technical-manager':['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','LOG_TIME','VIEW_PROJECT_TIME','VIEW_PROJECT_BASELINE'],
  product:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','EDIT_REQUIREMENT','LOG_TIME'],
  manager:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','EDIT_REQUIREMENT','MANAGE_PROJECT','LOG_TIME','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME','VIEW_PROJECT_BASELINE','MANAGE_PROJECT_BASELINE'],
}
const permissionTemplate=ref('')
const invitePermissionTemplate=ref('')
const tenant = ref(''); const projectId = ref(''); const name = ref('')
type TenantChoices = { items: { id: { value: string }; name: string }[]; incomplete: boolean }
const tenants = ref<TenantChoices | null>(null)
const duplicateTenantNames = computed(() => { const counts = new Map<string, number>(); for (const item of tenants.value?.items ?? []) counts.set(item.name, (counts.get(item.name) ?? 0) + 1); return counts })
const loadingTenants = ref(false); const loadingDirectory = ref(false); const loadingIncoming = ref(false); const acceptingInvitation = ref(false); let tenantLookupAttempted = false; let tenantGeneration = 0
onBeforeUnmount(() => { tenantGeneration++ })
const projects = ref<Project[] | null>(null); const selected = ref<Project | null>(null)
const projectCursor = ref<string | null>(null)
const issuer = ref(''); const subject = ref(''); const member = ref<Member | null>(null); const actions = ref<Action[]>([])
const candidateQuery=ref(''),candidates=ref<{issuer:string;subject:string;displayName?:string|null}[]|null>(null),candidatesIncomplete=ref(false)
const candidateCursor=ref<string|null>(null),candidateDone=ref(false),candidateApplied=ref('')
const granted=ref<GrantedMember[]|null>(null),grantedCursor=ref<MemberCursor|null>(null)
const changes = ref<Change[] | null>(null); const busy = ref(false); const error = ref(''); const notice = ref('')
const pendingCreate = ref(false)
const selecting = ref(false)
const selectedTenant = ref(''); const selectedCanManage = ref(true)
const incoming = ref<Invitation[] | null>(null); const sent = ref<Invitation[] | null>(null); const invitationHistory = ref<InvitationEvent[] | null>(null)
const incomingCursor = ref<InvitationCursor | null>(null)
const sentCursor = ref<SentCursor | null>(null)
const inviteIssuer = ref(''); const inviteSubject = ref(''); const inviteHome = ref(''); const inviteExpiry = ref(''); const inviteActions = ref<Action[]>(['VIEW'])
const sharedInvite=ref('')
const myInviteIdentity=computed(()=>{const id=recoveryIdentity(props.accessToken);const home=tenant.value.trim();if(!id||!home||!tenants.value?.items.some(item=>item.id.value===home))return '';return JSON.stringify({issuer:id.issuer,subject:id.subject,homeTenant:home})})
function fillInvite():void{if(busy.value||pendingInvite.value)return;try{const value=JSON.parse(sharedInvite.value);const parts=[value?.issuer,value?.subject,value?.homeTenant];if(parts.some(part=>typeof part!=='string'||!part||part.length>255||part!==part.trim()||/[\u0000-\u001f\u007f]/.test(part)))throw new Error();if((inviteIssuer.value||inviteSubject.value||inviteHome.value)&&!window.confirm('填充将替换已有受邀人信息，确定继续？'))return;inviteIssuer.value=value.issuer;inviteSubject.value=value.subject;inviteHome.value=value.homeTenant;sharedInvite.value='';error.value=''}catch{error.value='受邀人信息格式不正确，请重新复制。'}}
const pendingInvite = ref<{ id: string; issuer: string; subject: string; homeTenant: string; permissions: Action[]; expiresAt: string } | null>(null)
const inviteUncertain=ref(false),inviteStorageWarning=ref(false),inviteExpanded=ref(false)
function inviteStorageKey(token:string,owner:string,project:string):string|null{const id=recoveryIdentity(token);return id ? `devflow:pending-invite:${JSON.stringify([id.issuer,id.subject,owner,project])}` : null}
function storeInvite(token:string,owner:string,project:string,value:NonNullable<typeof pendingInvite.value>):void{try{const key=inviteStorageKey(token,owner,project);if(!key)throw new Error();sessionStorage.setItem(key,JSON.stringify(value));inviteStorageWarning.value=false}catch{inviteStorageWarning.value=true}}
function forgetInvite(token:string,owner:string,project:string,id:string):boolean{try{const key=inviteStorageKey(token,owner,project);if(key&&JSON.parse(sessionStorage.getItem(key)??'null')?.id===id)sessionStorage.removeItem(key);return true}catch{return false}}
function restoreInvite(token:string,owner:string,project:string):void{try{const key=inviteStorageKey(token,owner,project),p=key?JSON.parse(sessionStorage.getItem(key)??'null'):null;if(!p||typeof p.id!=='string'||!p.id||typeof p.issuer!=='string'||!p.issuer||typeof p.subject!=='string'||!p.subject||typeof p.homeTenant!=='string'||!p.homeTenant||!Array.isArray(p.permissions)||!p.permissions.includes('VIEW')||p.permissions.some((value:unknown)=>!options.some(o=>o.value===value))||typeof p.expiresAt!=='string'||!Number.isFinite(Date.parse(p.expiresAt)))return;const d=new Date(p.expiresAt),pad=(n:number)=>String(n).padStart(2,'0');pendingInvite.value=p;inviteUncertain.value=true;inviteExpanded.value=true;inviteIssuer.value=p.issuer;inviteSubject.value=p.subject;inviteHome.value=p.homeTenant;inviteActions.value=[...p.permissions];inviteExpiry.value=`${d.getFullYear()}-${pad(d.getMonth()+1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`}catch{inviteStorageWarning.value=true}}
const inviteDirty = computed(() => !!pendingInvite.value || !!sharedInvite.value || !!inviteIssuer.value || !!inviteSubject.value || !!inviteHome.value || !!inviteExpiry.value || inviteActions.value.length !== 1 || inviteActions.value[0] !== 'VIEW')
const memberConflict = ref(false)
const memberDirty = computed(() => memberConflict.value || (!!member.value && (actions.value.length !== member.value.permissions.length || actions.value.some(action => !member.value?.permissions.includes(action)))))
function applyPermissionTemplate():void {if(!member.value || busy.value || !permissionTemplates[permissionTemplate.value])return;if(memberDirty.value && !window.confirm('应用模板将替换当前未保存的权限选择，确定继续？'))return;actions.value=[...permissionTemplates[permissionTemplate.value]!];error.value=''}
function applyInvitePermissionTemplate():void {if(busy.value || pendingInvite.value || !permissionTemplates[invitePermissionTemplate.value])return;if((inviteActions.value.length !== 1 || inviteActions.value[0] !== 'VIEW') && !window.confirm('应用模板将替换当前邀请权限选择，确定继续？'))return;inviteActions.value=[...permissionTemplates[invitePermissionTemplate.value]!];error.value=''}
const base = computed(() => `/api/v1/tenants/${encodeURIComponent(tenant.value.trim())}/projects`)
const selectedPath = computed(() => `/api/v1/tenants/${encodeURIComponent(selectedTenant.value)}/projects/${encodeURIComponent(selected.value?.project.localId ?? '')}`)
const canQuery = computed(() => !!props.accessToken && !!tenant.value.trim() && !busy.value && !pendingCreate.value)
watch(tenant, () => { sharedInvite.value='';projects.value = null; projectCursor.value = null; selected.value = null; member.value = null; memberConflict.value = false; changes.value = null; incoming.value = null; incomingCursor.value = null; sent.value = null;sentCursor.value=null })
watch(() => props.accessToken, () => { tenantGeneration++; tenants.value = null; tenant.value = ''; projects.value = null; projectCursor.value = null; selected.value = null; selectedTenant.value = ''; member.value = null; memberConflict.value = false; issuer.value = ''; subject.value = ''; actions.value = []; changes.value = null; incoming.value = null; incomingCursor.value = null; sent.value = null; sentCursor.value=null; invitationHistory.value = null; projectId.value = ''; name.value = ''; pendingCreate.value = false; pendingInvite.value = null; inviteUncertain.value=false;inviteStorageWarning.value=false;inviteExpanded.value=false;inviteIssuer.value = ''; inviteSubject.value = ''; inviteHome.value = ''; inviteExpiry.value = ''; inviteActions.value = ['VIEW']; error.value = ''; notice.value = ''; tenantLookupAttempted = false; loadingTenants.value = false; selecting.value = false; loadingDirectory.value = false; loadingIncoming.value = false; acceptingInvitation.value = false; busy.value = false })
watch([issuer, subject], () => { member.value = null; memberConflict.value = false })
watch(()=>[props.accessToken,selectedPath.value],()=>{sharedInvite.value='';candidateQuery.value='';candidates.value=null;candidatesIncomplete.value=false;granted.value=null;grantedCursor.value=null})
watch(candidateQuery,()=>{candidates.value=null;candidatesIncomplete.value=false;candidateCursor.value=null;candidateDone.value=false})

async function searchCandidates():Promise<void>{
  const query=candidateQuery.value.trim();if(!query||query.length>80||!selected.value||!selectedCanManage.value||!canQuery.value||memberDirty.value)return
  const generation=tenantGeneration,token=props.accessToken,path=selectedPath.value;busy.value=true;error.value='';candidates.value=null;candidatesIncomplete.value=false;candidateCursor.value=null;candidateDone.value=false;candidateApplied.value=query
  try{const found=await workflowRequest<{items:{issuer:string;subject:string;displayName?:string|null}[];incomplete:boolean}>(token,`${path}/member-candidates?${new URLSearchParams({query})}`);if(generation!==tenantGeneration||token!==props.accessToken||path!==selectedPath.value)return;if(!Array.isArray(found.items)||typeof found.incomplete!=='boolean'||found.items.some(item=>typeof item?.issuer!=='string'||typeof item?.subject!=='string'))throw new Error('成员列表暂不可用。');candidates.value=found.items;candidatesIncomplete.value=found.incomplete}
  catch(cause){if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value){candidates.value=null;if(cause instanceof WorkflowError && cause.status===403){selectedCanManage.value=false;member.value=null;actions.value=[];changes.value=null;granted.value=null;grantedCursor.value=null;issuer.value='';subject.value=''}failed(cause)}}finally{if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value)busy.value=false}
}
async function moreCandidates():Promise<void>{
 const query=candidateApplied.value,cursor=candidateCursor.value;if(!query||candidateQuery.value.trim()!==query||candidateDone.value||!candidatesIncomplete.value||!selected.value||!selectedCanManage.value||!canQuery.value||memberDirty.value)return
 const generation=tenantGeneration,token=props.accessToken,path=selectedPath.value;busy.value=true;error.value=''
 try{const params=new URLSearchParams({query});if(cursor!==null)params.set('after',cursor);const page=await workflowRequest<{items:{issuer:string;subject:string;displayName?:string|null}[];nextCursor:string|null}>(token,`${path}/member-candidates/local?${params}`);if(generation!==tenantGeneration||token!==props.accessToken||path!==selectedPath.value||candidateQuery.value.trim()!==query)return;if(!Array.isArray(page.items)||page.items.some(item=>typeof item?.issuer!=='string'||typeof item?.subject!=='string')||(page.nextCursor!==null&&(typeof page.nextCursor!=='string'||!page.nextCursor||page.nextCursor===cursor)))throw new Error('成员分页暂不可用。');const merged=new Map((candidates.value??[]).map(item=>[JSON.stringify([item.issuer,item.subject]),item]));page.items.forEach(item=>merged.set(JSON.stringify([item.issuer,item.subject]),item));candidates.value=[...merged.values()];candidateCursor.value=page.nextCursor;candidateDone.value=page.nextCursor===null}
 catch(cause){if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value){if(cause instanceof WorkflowError&&cause.status===403){selectedCanManage.value=false;member.value=null;actions.value=[];changes.value=null;granted.value=null;grantedCursor.value=null;issuer.value='';subject.value='';candidates.value=null;candidatesIncomplete.value=false}failed(cause)}}finally{if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value)busy.value=false}
}
function chooseCandidate(candidate:{issuer:string;subject:string}):void{if(busy.value||memberDirty.value)return;issuer.value=candidate.issuer;subject.value=candidate.subject;candidates.value=null;candidatesIncomplete.value=false}
async function loadGranted(more=false):Promise<void>{
 if(!selected.value||!selectedCanManage.value||!canQuery.value||memberDirty.value||(more&&!grantedCursor.value))return
 const generation=tenantGeneration,token=props.accessToken,path=selectedPath.value,cursor=more?grantedCursor.value:null;busy.value=true;error.value=''
 try{const query=new URLSearchParams({limit:'50'});if(cursor){query.set('afterIssuer',cursor.issuer);query.set('afterSubject',cursor.subject)}const page=await workflowRequest<{items:GrantedMember[];nextCursor:MemberCursor|null}>(token,`${path}/members/granted?${query}`);if(generation!==tenantGeneration||token!==props.accessToken||path!==selectedPath.value)return;if(!Array.isArray(page.items)||!(page.nextCursor===null||(typeof page.nextCursor?.issuer==='string'&&typeof page.nextCursor?.subject==='string'))||page.items.some(item=>typeof item?.issuer!=='string'||typeof item.subject!=='string'||!Array.isArray(item.permissions)||typeof item.active!=='boolean'||!Number.isSafeInteger(item.revision)))throw new Error('成员授权列表暂不可用。');if(cursor&&page.nextCursor?.issuer===cursor.issuer&&page.nextCursor?.subject===cursor.subject)throw new Error('成员授权分页异常，请刷新重试。');const previous=more?granted.value??[]:[],seen=new Set(previous.map(x=>JSON.stringify([x.issuer,x.subject])));granted.value=[...previous,...page.items.filter(x=>!seen.has(JSON.stringify([x.issuer,x.subject])))];grantedCursor.value=page.nextCursor}
 catch(cause){if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value){granted.value=null;grantedCursor.value=null;if(cause instanceof WorkflowError&&cause.status===403){selectedCanManage.value=false;member.value=null;actions.value=[];candidates.value=null;candidatesIncomplete.value=false;issuer.value='';subject.value=''}failed(cause)}}finally{if(generation===tenantGeneration&&token===props.accessToken&&path===selectedPath.value)busy.value=false}
}
async function manageGranted(candidate:GrantedMember):Promise<void>{if(busy.value||memberDirty.value)return;issuer.value=candidate.issuer;subject.value=candidate.subject;await nextTick();await queryMember()}

function failed(cause: unknown): void {
  if (cause instanceof WorkflowError && cause.status === 401) { emit('session-expired'); return }
  error.value = cause instanceof Error ? cause.message : '服务暂不可用，请稍后重试。'
}
async function loadTenants(): Promise<void> {
  if (!props.accessToken || busy.value || pendingCreate.value || memberDirty.value || inviteDirty.value) return
  const generation = tenantGeneration; const token = props.accessToken
  tenantLookupAttempted = true; loadingTenants.value = true; busy.value = true; error.value = ''; notice.value = ''
  try {
    const choices = await workflowRequest<TenantChoices>(token, '/api/v1/my/tenants')
    if (generation !== tenantGeneration) return
    tenants.value = choices
    if (tenants.value.items.length === 1) tenant.value = tenants.value.items[0]!.id.value
    else if (!tenants.value.items.some(item => item.id.value === tenant.value)) tenant.value = ''
  } catch (cause) { if (generation === tenantGeneration) { tenants.value = null; tenant.value = ''; failed(cause) } } finally { if (generation === tenantGeneration) { loadingTenants.value = false; busy.value = false } }
}
watch(() => [props.active, props.discoverTenants, props.accessToken, busy.value], () => { if (props.active && props.discoverTenants && props.accessToken && !busy.value && !tenantLookupAttempted) void loadTenants() }, { immediate: true })
// Open the selected organization's directory once. A failed read stays available for manual retry.
watch(() => [props.active, props.discoverTenants, props.accessToken, tenant.value] as const,
  async ([active, discover, token, organization]) => {
    if (active && discover && token && organization && !projects.value) {
      await nextTick()
      if (active === props.active && token === props.accessToken && organization === tenant.value) await load()
    }
  }, {flush:'post'})
async function select(project: Project, ownerTenant = tenant.value.trim(), resolveName = false): Promise<boolean> {
  if (memberDirty.value) { error.value = '成员权限尚未保存，请先保存或撤销更改。'; return false }
  if (inviteDirty.value) { error.value = '邀请内容尚未处理，请先创建或清空。'; return false }
  if (props.allowSelection && !props.allowSelection()) { error.value = '需求或工作项尚有未保存内容，请处理后再切换项目。'; return false }
  const token = props.accessToken; const generation = tenantGeneration; const home = tenant.value; const inheritedBusy = busy.value
  busy.value = true; selecting.value = true; error.value = ''
  try {
    const path = `/api/v1/tenants/${encodeURIComponent(ownerTenant)}/projects/${encodeURIComponent(project.project.localId)}/my-permissions`
    let permissions = await workflowRequest<Action[]>(token, path)
    if (token !== props.accessToken || generation !== tenantGeneration || tenant.value !== home) return false
    if (!permissions.includes('VIEW')) throw new WorkflowError(403)
    let selectedProject=project
    if(resolveName){const summary=await workflowRequest<{project:{tenantId:{value:string};localId:string};name:string}>(token,`${path.slice(0,-'/my-permissions'.length)}/summary`);if(token!==props.accessToken || generation!==tenantGeneration || tenant.value!==home)return false;if(!summary || typeof summary.name!=='string' || !summary.name.trim() || summary.project?.tenantId?.value!==ownerTenant || summary.project?.localId!==project.project.localId)throw new Error('项目资料暂不可用，请稍后重试。');permissions=await workflowRequest<Action[]>(token,path);if(token!==props.accessToken || generation!==tenantGeneration || tenant.value!==home)return false;if(!permissions.includes('VIEW'))throw new WorkflowError(403);selectedProject={project:{localId:summary.project.localId},name:summary.name}}
    if (memberDirty.value || inviteDirty.value || (props.allowSelection && !props.allowSelection())) { error.value = '需求或工作项尚有未保存内容，请处理后再切换项目。'; return false }
    selected.value = selectedProject; selectedTenant.value = ownerTenant; selectedCanManage.value = permissions.includes('MANAGE_PROJECT'); member.value = null; memberConflict.value = false; actions.value = []; changes.value = null; sent.value = null; sentCursor.value=null; invitationHistory.value = null
    if(selectedCanManage.value)restoreInvite(token,ownerTenant,selectedProject.project.localId)
    emit('select', { tenant: ownerTenant, project: selectedProject.project.localId, name: selectedProject.name, permissions: [...permissions] })
    return true
  } catch (cause) {
    if (token === props.accessToken && generation === tenantGeneration) {
      if (cause instanceof WorkflowError && cause.status === 403) {
        if (ownerTenant === tenant.value.trim() && projects.value) projects.value = projects.value.filter(value => value.project.localId !== project.project.localId)
        if (incoming.value) incoming.value = incoming.value.filter(value => value.project.tenantId.value !== ownerTenant || value.project.localId !== project.project.localId)
      }
      failed(cause)
    }
    return false
  }
  finally { if (token === props.accessToken && generation === tenantGeneration) { selecting.value = false; if (!inheritedBusy) busy.value = false } }
}
async function load(more = false): Promise<void> {
  if (!canQuery.value || (more && !projectCursor.value)) return
  const generation = tenantGeneration; const token = props.accessToken; const path = base.value
  const cursor = more ? projectCursor.value : null
  busy.value = true; loadingDirectory.value = true; error.value = ''; notice.value = ''
  try {
    const query = new URLSearchParams({ limit: '100' }); if (cursor) query.set('after', cursor)
    const result = await workflowRequest<ProjectPage>(token, `${path}/page?${query}`)
    if (generation !== tenantGeneration || path !== base.value) return
    const existing = more ? projects.value ?? [] : []
    const ids = new Set(existing.map(value => value.project.localId))
    projects.value = [...existing, ...result.items.filter(value => !ids.has(value.project.localId))]
    projectCursor.value = result.nextCursor === cursor ? null : result.nextCursor
    if (result.nextCursor && result.nextCursor === cursor) error.value = '项目列表分页异常，请刷新重试。'
  } catch (cause) {
    if (generation === tenantGeneration && path === base.value) { if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { projects.value = null; projectCursor.value = null }; failed(cause) }
  } finally { if (generation === tenantGeneration) { loadingDirectory.value = false; busy.value = false } }
}
async function create(): Promise<void> {
  if (!props.accessToken || !tenant.value.trim() || !projectId.value.trim() || !name.value.trim() || busy.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = base.value; const owner = tenant.value.trim()
  busy.value = true; pendingCreate.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Project>(token, path, 'POST', { projectId: projectId.value.trim(), name: name.value })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    pendingCreate.value = false; projectId.value = ''; name.value = ''
    const entered = await select(result, owner)
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    notice.value = entered ? '项目已创建' : '项目已创建，但未能进入，请检查权限或未保存内容。'
    try { const page = await workflowRequest<ProjectPage>(token, `${path}/page?limit=100`); if (generation === tenantGeneration && token === props.accessToken && path === base.value) { projects.value = page.items; projectCursor.value = page.nextCursor } } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === base.value) failed(cause) }
  } catch (cause) {
    if (generation !== tenantGeneration || token !== props.accessToken || path !== base.value) return
    if (cause instanceof WorkflowError && [400, 401, 403, 409].includes(cause.status)) pendingCreate.value = false
    failed(cause)
  } finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function queryMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !issuer.value.trim() || !subject.value.trim()) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Member>(token, `${path}/members/permissions/query`, 'POST', { issuer: issuer.value, subject: subject.value })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    member.value = result; actions.value = [...result.permissions]; memberConflict.value = false
  } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) failed(cause) }
  finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function saveMember(): Promise<void> {
  if (!canQuery.value || !selected.value || !member.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try {
    const result = await workflowRequest<Member>(token, `${path}/members/permissions`, 'PUT', {
      issuer: member.value.issuer, subject: member.value.subject, permissions: actions.value, expectedRevision: member.value.revision,
    })
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    member.value = result; actions.value = [...result.permissions]; notice.value = '成员权限已保存'; changes.value = null;granted.value=null;grantedCursor.value=null
    emit('permissions-changed', { tenant: selectedTenant.value, project: selected.value.project.localId })
  } catch (cause) {
    if (generation !== tenantGeneration || token !== props.accessToken || path !== selectedPath.value) return
    if (cause instanceof WorkflowError && cause.status === 409) { member.value = null; memberConflict.value = true; error.value = '成员权限已发生变化，请重新查询并核对后保存。' }
    else failed(cause)
  } finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
async function loadHistory(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation = tenantGeneration; const token = props.accessToken; const path = selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try { const result = await workflowRequest<Change[]>(token, `${path}/permission-history`); if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) changes.value = result }
  catch (cause) { if (generation === tenantGeneration && token === props.accessToken && path === selectedPath.value) failed(cause) }
  finally { if (generation === tenantGeneration && token === props.accessToken) busy.value = false }
}
const actionText = (values: Action[]): string => values.length ? values.map(value => options.find(option => option.value === value)?.label ?? value).join('、') : '无权限'
const identityText = (subject: string, issuer?: string): string => `${subject}（${issuer || '身份来源未记录'}）`
function failManagedInvitation(cause:unknown):void{if(cause instanceof WorkflowError && (cause.status===401||cause.status===403)){sent.value=null;sentCursor.value=null;invitationHistory.value=null;selectedCanManage.value=false;granted.value=null;grantedCursor.value=null;candidates.value=null;candidatesIncomplete.value=false;member.value=null;actions.value=[];changes.value=null;issuer.value='';subject.value=''}failed(cause)}
function discardMemberEdits(): void { actions.value = member.value ? [...member.value.permissions] : []; memberConflict.value = false; error.value = '' }
function clearInvite(): void { if (pendingInvite.value) return; sharedInvite.value='';inviteIssuer.value = ''; inviteSubject.value = ''; inviteHome.value = ''; inviteExpiry.value = ''; inviteActions.value = ['VIEW']; error.value = '' }
function abandonInviteRetry():void{if(!pendingInvite.value||!selected.value||busy.value)return;if(!window.confirm('只清除本地重试信息，不会撤销可能已创建的邀请。请先核对已发邀请，确定继续吗？'))return;if(!forgetInvite(props.accessToken,selectedTenant.value,selected.value.project.localId,pendingInvite.value.id)){error.value='无法清除本地重试信息，请检查浏览器存储。';return}pendingInvite.value=null;inviteUncertain.value=false;inviteStorageWarning.value=false;notice.value='已放弃本地重试，请核对已发邀请。'}
async function loadIncoming(more = false): Promise<void> {
  if (!canQuery.value || (more && !incomingCursor.value)) return
  const generation = tenantGeneration; const token = props.accessToken; const home = tenant.value.trim()
  const cursor = more ? incomingCursor.value : null
  busy.value = true; loadingIncoming.value = true; error.value = ''; notice.value = ''
  try {
    const query = new URLSearchParams({ limit: '100' })
    if (cursor) { query.set('afterTenant', cursor.ownerTenant); query.set('afterProject', cursor.projectId); query.set('afterId', cursor.id) }
    const result = await workflowRequest<InvitationPage>(token, `/api/v1/tenants/${encodeURIComponent(home)}/invitations/page?${query}`)
    if (generation !== tenantGeneration || tenant.value.trim() !== home) return
    const existing = more ? incoming.value ?? [] : []
    const keys = new Set(existing.map(value => JSON.stringify([value.project.tenantId.value, value.project.localId, value.id])))
    incoming.value = [...existing, ...result.items.filter(value => !keys.has(JSON.stringify([value.project.tenantId.value, value.project.localId, value.id])))]
    incomingCursor.value = JSON.stringify(result.nextCursor) === JSON.stringify(cursor) ? null : result.nextCursor
    if (result.nextCursor && JSON.stringify(result.nextCursor) === JSON.stringify(cursor)) error.value = '邀请列表分页异常，请刷新重试。'
  } catch (cause) {
    if (generation === tenantGeneration && tenant.value.trim() === home) { if (cause instanceof WorkflowError && (cause.status === 401 || cause.status === 403)) { incoming.value = null; incomingCursor.value = null }; failed(cause) }
  } finally { if (generation === tenantGeneration) { loadingIncoming.value = false; busy.value = false } }
}
async function acceptInvite(invitation: Invitation): Promise<void> {
  if (!canQuery.value) return
  const token = props.accessToken; const generation = tenantGeneration; const home = tenant.value.trim()
  busy.value = true; acceptingInvitation.value = true; error.value = ''; notice.value = ''
  try {
    const path = `/api/v1/tenants/${encodeURIComponent(home)}/invitations/${encodeURIComponent(invitation.project.tenantId.value)}/${encodeURIComponent(invitation.project.localId)}/${encodeURIComponent(invitation.id)}/accept`
    const accepted = await workflowRequest<Invitation>(token, path, 'POST')
    if (generation !== tenantGeneration || token !== props.accessToken || home !== tenant.value.trim()) return
    incoming.value = incoming.value?.map(item => item.id === accepted.id && item.project.tenantId.value === accepted.project.tenantId.value && item.project.localId === accepted.project.localId ? accepted : item) ?? null
    notice.value = '邀请已接受，可以进入项目。'
  } catch (cause) { if (generation === tenantGeneration && token === props.accessToken && home === tenant.value.trim()) failed(cause) }
  finally { if (generation === tenantGeneration) { acceptingInvitation.value = false; busy.value = false } }
}
async function sentPage(token:string,path:string,cursor:SentCursor|null):Promise<SentPage>{
  const query=new URLSearchParams({limit:'50'});if(cursor){query.set('beforeCreated',cursor.createdAt);query.set('beforeId',cursor.id)}
  const page=await workflowRequest<SentPage>(token,`${path}/invitations/managed-page?${query}`)
  if(!Array.isArray(page.items)||!(page.nextCursor===null||(typeof page.nextCursor?.createdAt==='string'&&typeof page.nextCursor?.id==='string')))throw new Error('邀请列表暂不可用。')
  if(cursor && page.nextCursor?.id===cursor.id && page.nextCursor?.createdAt===cursor.createdAt)throw new Error('邀请分页异常，请刷新重试。')
  return page
}
async function loadSent(more=false): Promise<void> {
  if (!canQuery.value || !selected.value || (more&&!sentCursor.value)) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value,cursor=more?sentCursor.value:null
  busy.value=true; error.value=''; notice.value=''
  try { const page=await sentPage(token,path,cursor); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value){const previous=more?sent.value??[]:[],seen=new Set(previous.map(item=>item.id));sent.value=[...previous,...page.items.filter(item=>!seen.has(item.id))];sentCursor.value=page.nextCursor} }
  catch(cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value){sent.value=null;sentCursor.value=null;invitationHistory.value=null;failManagedInvitation(cause)} }
  finally { if(generation===tenantGeneration && token===props.accessToken) busy.value=false }
}
async function createInvite(): Promise<void> {
  if (!canQuery.value || !selected.value) return
  if (!pendingInvite.value) {
    const expiry = new Date(inviteExpiry.value)
    if (!inviteIssuer.value.trim() || !inviteSubject.value.trim() || !inviteHome.value.trim() || !Number.isFinite(expiry.getTime()) || expiry.getTime() <= Date.now() || !inviteActions.value.includes('VIEW')) { error.value = '请填写受邀人、所属租户和未来的有效期，并保留查看项目权限。'; return }
    pendingInvite.value = { id: crypto.randomUUID(), issuer: inviteIssuer.value.trim(), subject: inviteSubject.value.trim(), homeTenant: inviteHome.value.trim(), permissions: [...inviteActions.value], expiresAt: expiry.toISOString() }
  }
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value,owner=selectedTenant.value,project=selected.value.project.localId,request=pendingInvite.value,wasUncertain=inviteUncertain.value
  storeInvite(token,owner,project,request)
  busy.value = true; error.value = ''; notice.value = ''
  try {
    await workflowRequest<Invitation>(token, `${path}/invitations`, 'POST', request)
    if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return
    if(!forgetInvite(token,owner,project,request.id)){inviteUncertain.value=true;inviteStorageWarning.value=true;notice.value='邀请已创建，但本地重试信息无法清除；请检查浏览器存储。';return}pendingInvite.value = null;inviteUncertain.value=false;inviteStorageWarning.value=false; clearInvite(); notice.value = '邀请已创建，请将项目入口告知受邀人。'
    const page=await sentPage(token,path,null)
    if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value){sent.value=page.items;sentCursor.value=page.nextCursor}
  } catch (cause) { if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return; if(pendingInvite.value){if(cause instanceof WorkflowError && [400,409].includes(cause.status) && !wasUncertain){if(forgetInvite(token,owner,project,request.id)){pendingInvite.value=null;inviteUncertain.value=false}else{inviteUncertain.value=true;inviteStorageWarning.value=true}}else if(cause instanceof WorkflowError && [401,403].includes(cause.status)){pendingInvite.value=null;inviteUncertain.value=false;clearInvite()}else inviteUncertain.value=true}failManagedInvitation(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
async function revokeInvite(invitation: Invitation): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value = true; error.value = ''; notice.value = ''
  try { await workflowRequest(token, `${path}/invitations/${encodeURIComponent(invitation.id)}/revoke`, 'POST'); if(generation!==tenantGeneration || token!==props.accessToken || path!==selectedPath.value)return; const page=await sentPage(token,path,null); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value){sent.value=page.items;sentCursor.value=page.nextCursor;notice.value='邀请已撤销。'} } catch (cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)failManagedInvitation(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
async function loadInviteHistory(invitation: Invitation): Promise<void> {
  if (!canQuery.value || !selected.value) return
  const generation=tenantGeneration, token=props.accessToken, path=selectedPath.value
  busy.value = true; error.value = ''
  try { const result=await workflowRequest<InvitationEvent[]>(token, `${path}/invitations/${encodeURIComponent(invitation.id)}/history`); if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)invitationHistory.value=result } catch (cause) { if(generation===tenantGeneration && token===props.accessToken && path===selectedPath.value)failManagedInvitation(cause) } finally { if(generation===tenantGeneration && token===props.accessToken)busy.value = false }
}
const isValidInvite = (item: Invitation): boolean => new Date(item.expiresAt).getTime() > Date.now()
const invitationStatus=(item:Invitation):string=>item.status==='REVOKED'?'已撤销':!isValidInvite(item)?'已过期':item.status==='ACCEPTED'?'已接受':item.status==='PENDING'?'待接受':'状态未知'
</script>

<template>
  <section id="project-workspace" class="content-panel ai-workspace" aria-labelledby="projects-title">
    <h3 id="projects-title" class="sr-only">项目</h3>
    <div class="workspace-form">
      <template v-if="discoverTenants"><div class="project-organization"><label><Building2 :size="17" aria-hidden="true" />所属组织<select v-model="tenant" aria-label="选择所属组织" :disabled="busy || pendingCreate || memberDirty || inviteDirty || !tenants"><option value="">请选择组织</option><option v-for="item in tenants?.items" :key="item.id.value" :value="item.id.value">{{ item.name }}{{ (duplicateTenantNames.get(item.name) ?? 0) > 1 ? `（${item.id.value}）` : '' }}</option></select></label><button class="button button-secondary" type="button" :disabled="busy || !accessToken || memberDirty || inviteDirty" @click="loadTenants" :aria-label="tenants ? '刷新所属组织' : '加载所属组织'" :title="tenants ? '刷新所属组织' : '加载所属组织'" :data-refresh="tenants ? '' : undefined"><RefreshCw v-if="tenants" :size="15" aria-hidden="true" /><span v-else>加载所属组织</span></button></div><p v-if="loadingTenants" role="status">正在加载所属组织…</p><p v-if="tenants && !tenants.items.length">当前账号没有可用的所属组织。</p><p v-if="tenants?.incomplete">所属组织超过 100 个，请联系管理员协助查找。</p></template>
      <label v-else>租户标识<input v-model="tenant" aria-label="项目目录租户标识" :disabled="busy || pendingCreate || memberDirty || inviteDirty" /></label>
      <details class="project-create-entry"><summary>创建项目</summary><div class="workspace-form project-create">
        <label>项目标识<input v-model="projectId" aria-label="新项目标识" :disabled="busy || pendingCreate" placeholder="小写字母、数字、横线或下划线" /></label>
        <label>项目名称<input v-model="name" aria-label="新项目名称" :disabled="busy || pendingCreate" maxlength="160" /></label>
        <button class="button button-primary" type="button" :disabled="busy || !accessToken || !tenant.trim() || !projectId.trim() || !name.trim()" @click="create">{{ pendingCreate ? '重试创建项目' : '创建项目' }}</button>
        <p v-if="pendingCreate" class="workspace-meta">结果尚未确认，请重试以核对，避免重复创建。</p>
      </div></details>
      <div class="review-actions"><button class="button button-secondary" type="button" :disabled="!canQuery" @click="load()" :aria-label="projects ? '刷新项目列表' : '查看我的项目'" :title="projects ? '刷新项目列表' : '查看我的项目'" :data-refresh="projects ? '' : undefined"><RefreshCw v-if="projects" :size="15" aria-hidden="true" /><span v-else>查看我的项目</span></button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadIncoming()"><Mail :size="15" aria-hidden="true" />查看收到的邀请</button></div>
      <details v-if="myInviteIdentity"><summary>我的邀请信息</summary><label>复制并发给项目管理员<textarea readonly aria-label="我的邀请信息" :value="myInviteIdentity" rows="3" @focus="($event.target as HTMLTextAreaElement).select()" /></label></details>
      <div v-if="incoming" class="workspace-history"><p>收到的项目邀请</p><p v-if="!incoming.length">暂无邀请。</p><ul v-else>
        <li v-for="item in incoming" :key="JSON.stringify([item.project.tenantId.value, item.project.localId, item.id])"><span><strong>{{ item.project.localId }}</strong> · 所属租户 {{ item.project.tenantId.value }} · {{ isValidInvite(item) ? (item.status === 'ACCEPTED' ? '已接受' : '待接受') : '已过期' }} · {{ actionText(item.permissions) }} · 有效期至 {{ new Date(item.expiresAt).toLocaleString() }}</span>
          <button v-if="item.status === 'PENDING' && isValidInvite(item)" class="button button-secondary" type="button" :disabled="busy" @click="acceptInvite(item)">接受邀请</button>
          <button v-if="item.status === 'ACCEPTED' && isValidInvite(item)" class="button button-secondary" type="button" :disabled="busy" @click="select({ project: { localId: item.project.localId }, name: item.project.localId }, item.project.tenantId.value, true)">进入受邀项目</button>
        </li></ul><button v-if="incomingCursor" class="button button-secondary" type="button" :disabled="busy" @click="loadIncoming(true)">加载更多邀请</button></div>
      <div v-if="projects" class="workspace-history directory-list"><p>我的项目</p><p v-if="!projects.length">没有可查看的项目。</p>
        <ul v-else><li v-for="project in projects" :key="project.project.localId"><span class="directory-name"><Folders :size="20" aria-hidden="true" /><strong>{{ project.name }}</strong><small>{{ project.project.localId }}</small></span><button class="button button-secondary" type="button" :disabled="busy" :aria-label="`选择 ${project.name}`" @click="select(project)">选择<ArrowRight :size="15" aria-hidden="true" /></button></li></ul>
        <button v-if="projectCursor" class="button button-secondary" type="button" :disabled="busy" @click="load(true)">加载更多项目</button>
      </div>

      <div v-if="selected && selectedCanManage" class="project-members">
        <h4>成员权限 · {{ selected.name }}</h4>
        <p>项目管理员可管理项目所属租户中的有效成员；跨中心协作请使用邀请。</p>
        <button class="button button-secondary" type="button" :disabled="busy || memberDirty" @click="loadGranted()">查看本组织授权</button>
        <section v-if="granted" aria-label="本组织授权成员"><p v-if="!granted.length">暂无本组织授权成员。</p><ul v-else class="requirement-linked-list"><li v-for="entry in granted" :key="JSON.stringify([entry.issuer,entry.subject])"><strong>{{identityText(entry.subject,entry.issuer)}}</strong><span v-if="!entry.active">组织成员已停用</span><span>{{actionText(entry.permissions)}}</span><button class="button button-secondary" type="button" :disabled="busy || memberDirty" :aria-label="`管理权限 ${identityText(entry.subject,entry.issuer)}`" @click="manageGranted(entry)">管理权限</button></li></ul><button v-if="grantedCursor" class="button button-secondary" type="button" :disabled="busy || memberDirty" @click="loadGranted(true)">加载更多授权成员</button></section>
        <div class="workspace-row member-search"><label>搜索组织成员<input v-model="candidateQuery" aria-label="搜索组织成员" maxlength="80" :disabled="busy || memberDirty" placeholder="输入账号" @keyup.enter="searchCandidates" /></label><button class="button button-secondary" type="button" :disabled="busy || memberDirty || !candidateQuery.trim()" @click="searchCandidates">搜索成员</button></div>
        <p v-if="candidatesIncomplete" class="workspace-meta">结果可能不完整。 <button v-if="!candidateDone" type="button" class="button button-secondary" :disabled="busy || memberDirty" @click="moreCandidates">查找更多本地成员</button><span v-else>本地成员已查找完毕。</span></p><p v-if="candidates && !candidates.length && !candidatesIncomplete">没有找到匹配的成员。</p><ul v-if="candidates?.length" class="requirement-linked-list"><li v-for="candidate in candidates" :key="JSON.stringify([candidate.issuer,candidate.subject])"><button class="record-title-button" type="button" :aria-label="`选择成员 ${candidate.displayName || identityText(candidate.subject,candidate.issuer)}`" @click="chooseCandidate(candidate)">{{ candidate.displayName || identityText(candidate.subject,candidate.issuer) }}</button></li></ul>
        <div class="workspace-row"><label>身份签发方<input v-model="issuer" aria-label="成员身份签发方" :disabled="busy || memberDirty" /></label><label>账号标识<input v-model="subject" aria-label="成员账号标识" :disabled="busy || memberDirty" /></label></div>
        <button class="button button-secondary" type="button" :disabled="!canQuery || !issuer.trim() || !subject.trim() || (memberDirty && !memberConflict)" @click="queryMember">查询成员权限</button>
        <div class="workspace-row member-template"><label>权限模板<select v-model="permissionTemplate" aria-label="项目权限模板" :disabled="!member || busy"><option value="">请选择</option><option value="developer">开发</option><option value="tester">测试</option><option value="technical-manager">技术经理</option><option value="test-manager">测试经理</option><option value="product">产品经理</option><option value="manager">项目经理</option></select></label><button class="button button-secondary" type="button" :disabled="!member || busy || !permissionTemplate" @click="applyPermissionTemplate">应用权限模板</button></div>
        <fieldset class="project-permissions" :disabled="!member || busy"><legend>权限</legend><label v-for="option in options" :key="option.value"><input v-model="actions" type="checkbox" :value="option.value" /> {{ option.label }}</label></fieldset>
        <p class="workspace-meta">模板可调整，保存后生效；授予权限须包含“查看项目”，全部取消则移除项目权限。</p>
        <div class="review-actions"><button class="button button-primary" type="button" :disabled="!member || !canQuery" @click="saveMember">保存成员权限</button><button v-if="memberDirty" class="button button-secondary" type="button" :disabled="busy" @click="discardMemberEdits">撤销未保存的更改</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadHistory">查看授权记录</button></div>
        <div v-if="changes" class="workspace-history"><p>最近 100 条授权记录</p><p v-if="!changes.length">暂无授权变更记录。</p><ul v-else><li v-for="(change,index) in changes" :key="index"><span>{{ new Date(change.occurredAt).toLocaleString() }} · {{ identityText(change.actorSubject, change.actorIssuer) }} → {{ identityText(change.targetSubject, change.targetIssuer) }}：{{ actionText(change.previousPermissions) }} → {{ actionText(change.permissions) }}</span></li></ul></div>
        <details :open="inviteExpanded" @toggle="inviteExpanded=($event.target as HTMLDetailsElement).open"><summary>跨中心邀请</summary><div class="workspace-form">
          <p>受邀人须属于有效的其他租户。邀请只授权当前项目，系统不会自动发送通知。</p>
          <label>受邀人信息<textarea v-model="sharedInvite" aria-label="粘贴受邀人信息" rows="2" maxlength="2048" :disabled="busy || !!pendingInvite" /></label><button class="button button-secondary" type="button" :disabled="busy || !!pendingInvite || !sharedInvite.trim()" @click="fillInvite">填充受邀人</button>
          <div class="workspace-row"><label>身份签发方<input v-model="inviteIssuer" aria-label="受邀人身份签发方" :disabled="busy || !!pendingInvite" /></label><label>账号标识<input v-model="inviteSubject" aria-label="受邀人账号标识" :disabled="busy || !!pendingInvite" /></label></div>
          <div class="workspace-row"><label>所属租户<input v-model="inviteHome" aria-label="受邀人所属租户" :disabled="busy || !!pendingInvite" /></label><label>有效期至<input v-model="inviteExpiry" aria-label="邀请有效期至" type="datetime-local" :disabled="busy || !!pendingInvite" /></label></div>
          <div class="workspace-row member-template"><label>权限模板<select v-model="invitePermissionTemplate" aria-label="邀请权限模板" :disabled="busy || !!pendingInvite"><option value="">请选择</option><option value="developer">开发</option><option value="tester">测试</option><option value="technical-manager">技术经理</option><option value="test-manager">测试经理</option><option value="product">产品经理</option><option value="manager">项目经理</option></select></label><button class="button button-secondary" type="button" :disabled="busy || !!pendingInvite || !invitePermissionTemplate" @click="applyInvitePermissionTemplate">应用邀请权限模板</button></div>
          <fieldset class="project-permissions" :disabled="busy || !!pendingInvite"><legend>授予的项目权限</legend><label v-for="option in options" :key="option.value"><input v-model="inviteActions" type="checkbox" :aria-label="`邀请权限：${option.label}`" :value="option.value" :disabled="option.value === 'VIEW'" /> {{ option.label }}</label></fieldset>
          <div class="review-actions"><button class="button button-primary" type="button" :disabled="!canQuery" @click="createInvite">{{ pendingInvite ? '重试创建邀请' : '创建邀请' }}</button><button v-if="inviteDirty && !pendingInvite" class="button button-secondary" type="button" :disabled="busy" @click="clearInvite">清空邀请内容</button><button class="button button-secondary" type="button" :disabled="!canQuery" @click="loadSent()">查看已发邀请</button><button v-if="pendingInvite && !busy" class="button button-secondary" type="button" @click="abandonInviteRetry">放弃本地重试</button></div>
          <p v-if="pendingInvite" class="workspace-meta">创建结果尚未确认，请重试核对；确认前无法切换项目。</p>
          <p v-if="inviteStorageWarning && pendingInvite" class="workspace-alert" role="status">浏览器存储不可用，请保留当前页面并核对重试信息。</p>
          <div v-if="sent" class="workspace-history"><p>已发邀请</p><p v-if="!sent.length">暂无邀请。</p><ul v-else><li v-for="item in sent" :key="item.id"><span>{{ identityText(item.targetSubject, item.targetIssuer) }} · {{ item.homeTenant.value }} · {{ invitationStatus(item) }} · {{ actionText(item.permissions) }} · {{ new Date(item.expiresAt).toLocaleString() }}</span><button v-if="item.status !== 'REVOKED'" class="button button-secondary" type="button" :disabled="busy" @click="revokeInvite(item)">撤销邀请</button><button class="button button-secondary" type="button" :disabled="busy" @click="loadInviteHistory(item)">查看邀请记录</button></li></ul><button v-if="sentCursor" class="button button-secondary" type="button" :disabled="busy" @click="loadSent(true)">加载更多已发邀请</button></div>
          <div v-if="invitationHistory" class="workspace-history"><p>邀请操作记录</p><ul><li v-for="(event,index) in invitationHistory" :key="index"><span>{{ new Date(event.occurredAt).toLocaleString() }} · {{ identityText(event.actorSubject, event.actorIssuer) }} · {{ event.type }}</span></li></ul></div>
        </div></details>
      </div>
    </div>
    <p v-if="error" class="workspace-alert" role="alert">{{ error }}</p><p v-if="notice" class="workspace-notice" role="status">{{ notice }}</p>
  </section>
</template>
