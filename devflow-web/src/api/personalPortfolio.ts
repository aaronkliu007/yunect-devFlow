import { WorkflowError, workflowRequest } from './workflow'
import type { ProjectSelection } from '../types'

export type DependencySummary = {total:number;unfinished:number;unknown:number}
export type PortfolioItem = { id: { value: string }; title: string; status: 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'; type?: 'TASK' | 'DEFECT'; publicNumber?:number|null; priority?: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'; dueDate?: string | null; deferred?: boolean | null; manualRank?:number|null; blockReason?:string|null; iterationId?:string|null; iterationName?:string|null; iterationAvailable?:boolean; acknowledged?:boolean|null; handoffExpectedBy?:string|null; handoffKind?:string|null; handoffAvailable?:boolean|null; dependency?:DependencySummary|null; project: ProjectSelection }
type Page<T, C> = { items: T[]; nextCursor: C | null }
type TenantChoices = { items: { id: { value: string } }[]; incomplete: boolean }
type ProjectSummary = { project: { localId: string }; name: string }
type Invitation = { status: string; project: { tenantId: { value: string }; localId: string } }
type InvitationCursor = { ownerTenant: string; projectId: string; id: string }
type WorkItem = Omit<PortfolioItem, 'project'>
const maxPages = 20
const maxProjects = 200

/** Discovers sources through their public APIs; incomplete sources are never reported as a complete portfolio. */
export async function loadPersonalPortfolio(token: string, current: () => boolean, serverAggregation = false, scope?:ProjectSelection, before?:string, keyword?:string): Promise<{ items: PortfolioItem[]; incomplete: boolean; deferredIncomplete?:boolean; orderRevision?:number|null; orderIncomplete?:boolean; acknowledgementIncomplete?:boolean; handoffIncomplete?:boolean; nextCursor?:string|null }> {
  if (serverAggregation) {
    if (!current()) throw new DOMException('Cancelled', 'AbortError')
    if((before || keyword) && !scope) throw new Error('项目分页和搜索需要指定项目')
    const params=scope ? new URLSearchParams({tenant:scope.tenant,project:scope.project}) : null
    if(before) params?.set('before',before)
    if(keyword) params?.set('keyword',keyword)
    const query=params ? `?${params}` : ''
    const result = await workflowRequest<{ items: { project: { project: { tenantId: { value: string }; localId: string }; name: string }; item: WorkItem; priority?: PortfolioItem['priority']; dueDate?: string | null; deferred?:boolean|null;manualRank?:number|null; blockReason?:string|null;iterationId?:string|null;iterationName?:string|null;iterationAvailable?:boolean;acknowledged?:boolean|null;handoffExpectedBy?:string|null;handoffKind?:string|null;handoffAvailable?:boolean|null;dependency?:DependencySummary|null;publicNumber?:number|null }[]; incomplete: boolean; deferredIncomplete?:boolean;orderRevision?:number|null;orderIncomplete?:boolean; acknowledgementIncomplete?:boolean;handoffIncomplete?:boolean;nextCursor?:string|null }>(token, '/api/v1/my/work-items'+query)
    if (!current()) throw new DOMException('Cancelled', 'AbortError')
    if(result.nextCursor != null && (typeof result.nextCursor !== 'string' || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(result.nextCursor))) throw new Error('项目分页信息无效，请刷新。')
    return { items: result.items.map(entry => ({ ...entry.item, priority: entry.priority, dueDate: entry.dueDate, deferred:entry.deferred,manualRank:entry.manualRank,blockReason:entry.blockReason,iterationId:entry.iterationId,iterationName:entry.iterationName,iterationAvailable:entry.iterationAvailable,acknowledged:entry.acknowledged,handoffExpectedBy:entry.handoffExpectedBy,handoffKind:entry.handoffKind,handoffAvailable:entry.handoffAvailable,dependency:entry.dependency,publicNumber:entry.publicNumber, project: { tenant: entry.project.project.tenantId.value, project: entry.project.project.localId, name: entry.project.name } })), incomplete: result.incomplete, deferredIncomplete:result.deferredIncomplete,orderRevision:result.orderRevision,orderIncomplete:result.orderIncomplete,acknowledgementIncomplete:result.acknowledgementIncomplete,handoffIncomplete:result.handoffIncomplete,nextCursor:result.nextCursor ?? null }
  }
  let incomplete = false
  let fatal: unknown = null
  const projects = new Map<string, ProjectSelection>()
  const unnamed = new Set<string>()
  const items: PortfolioItem[] = []
  const request = async <T>(path: string): Promise<T> => {
    if (fatal) throw fatal
    if (!current()) throw new DOMException('Cancelled', 'AbortError')
    const result = await workflowRequest<T>(token, path)
    if (!current()) throw new DOMException('Cancelled', 'AbortError')
    return result
  }
  const markFailure = (cause: unknown): void => {
    if ((cause instanceof WorkflowError && cause.status === 401) || (cause instanceof DOMException && cause.name === 'AbortError')) { fatal = cause; throw cause }
    incomplete = true
  }
  const addProject = (project: ProjectSelection, knownName: boolean): void => {
    const key = JSON.stringify([project.tenant, project.project])
    if (!projects.has(key) && projects.size >= maxProjects) { incomplete = true; return }
    if (!projects.has(key)) { projects.set(key, project); if (!knownName) unnamed.add(key) }
    else if (knownName && unnamed.has(key)) { projects.set(key, project); unnamed.delete(key) }
  }
  const tenants = await request<TenantChoices>('/api/v1/my/tenants')
  incomplete ||= tenants.incomplete
  for (const tenant of tenants.items) {
    const home = tenant.id.value
    const base = `/api/v1/tenants/${encodeURIComponent(home)}`
    try {
      let cursor: string | null = null
      for (let pageNumber = 0; pageNumber < maxPages; pageNumber++) {
        const query = new URLSearchParams({ limit: '100' }); if (cursor) query.set('after', cursor)
        const page: Page<ProjectSummary, string> = await request(`${base}/projects/page?${query}`)
        for (const project of page.items) addProject({ tenant: home, project: project.project.localId, name: project.name }, true)
        if (!page.nextCursor) break
        if (page.nextCursor === cursor || pageNumber === maxPages - 1) { incomplete = true; break }
        cursor = page.nextCursor
      }
    } catch (cause) { markFailure(cause) }
    try {
      let cursor: InvitationCursor | null = null
      for (let pageNumber = 0; pageNumber < maxPages; pageNumber++) {
        const query = new URLSearchParams({ limit: '100' })
        if (cursor) { query.set('afterTenant', cursor.ownerTenant); query.set('afterProject', cursor.projectId); query.set('afterId', cursor.id) }
        const page: Page<Invitation, InvitationCursor> = await request(`${base}/invitations/page?${query}`)
        for (const invitation of page.items) if (invitation.status === 'ACCEPTED') addProject({ tenant: invitation.project.tenantId.value, project: invitation.project.localId, name: invitation.project.localId }, false)
        if (!page.nextCursor) break
        if (JSON.stringify(page.nextCursor) === JSON.stringify(cursor) || pageNumber === maxPages - 1) { incomplete = true; break }
        cursor = page.nextCursor
      }
    } catch (cause) { markFailure(cause) }
  }
  const loadProject = async (project: ProjectSelection): Promise<PortfolioItem[]> => {
    const projectItems: PortfolioItem[] = []
    try {
      let cursor: string | null = null
      const seen = new Set<string>()
      const cursors = new Set<string>()
      const projectPath = `/api/v1/tenants/${encodeURIComponent(project.tenant)}/projects/${encodeURIComponent(project.project)}`
      if (unnamed.has(JSON.stringify([project.tenant, project.project]))) {
        const summary = await request<ProjectSummary>(`${projectPath}/summary`)
        project = { ...project, name: summary.name }
      }
      const base = `${projectPath}/work-items/mine`
      for (let pageNumber = 0; pageNumber < maxPages; pageNumber++) {
        const page: Page<WorkItem, string> = await request(base + (cursor ? `?before=${encodeURIComponent(cursor)}` : ''))
        for (const item of page.items) {
          if (!item?.id?.value || seen.has(item.id.value)) throw new Error('invalid personal work page')
          seen.add(item.id.value); projectItems.push({ ...item, project })
        }
        if (!page.nextCursor) break
        if (!page.items.length || cursors.has(page.nextCursor)) throw new Error('invalid personal work cursor')
        cursors.add(page.nextCursor)
        if (pageNumber === maxPages - 1) { incomplete = true; break }
        cursor = page.nextCursor
      }
    } catch (cause) { markFailure(cause); return [] }
    return projectItems
  }
  const discovered = [...projects.values()]
  for (let index = 0; index < discovered.length; index += 4) {
    const batch = await Promise.all(discovered.slice(index, index + 4).map(loadProject))
    for (const projectItems of batch) items.push(...projectItems)
  }
  return { items, incomplete }
}
