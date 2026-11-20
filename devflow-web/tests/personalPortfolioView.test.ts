import { fireEvent, render, screen, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals() })

it('offers explainable priority ordering without treating missing or invalid data as overdue',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,priority?:string,dueDate?:string|null)=>({project,item:{id:{value:id},title,status,type:'TASK'},priority,dueDate});const entries=[entry('1','未排期','TODO'),entry('2','已完成','DONE','URGENT','2026-11-01'),entry('3','高优先级','TODO','HIGH'),entry('4','阻塞任务','BLOCKED'),entry('5','今天任务','TODO',undefined,'2026-11-20'),entry('6','逾期任务','TODO',undefined,'2026-11-19'),entry('7','紧急任务','TODO','URGENT'),entry('8','异常日期','TODO',undefined,'2026-02-30')];vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:entries,incomplete:true}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('未排期');await fireEvent.click(screen.getByRole('button',{name:'全部'}));await fireEvent.update(screen.getByLabelText('工作项排序'),'focus');const rows=within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row').slice(1).map(row=>row.textContent ?? '');const names=entries.map(e=>e.item.title);expect(rows.map(row=>names.find(name=>row.includes(name)))).toEqual(['逾期任务','今天任务','阻塞任务','紧急任务','高优先级','未排期','异常日期','已完成']);expect(screen.getByText('排序依据：逾期、今天到期、阻塞、紧急、高优先级；已完成置后（按本机日期）。')).toBeVisible();expect(screen.getByText('部分项目或工作项未能汇总，当前结果可能不完整。')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项类型筛选'),'DEFECT');expect(screen.queryByText('逾期任务')).not.toBeInTheDocument()
})
it('reorders suggested work when the local day changes',async()=>{const clock=vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'次日到期',status:'TODO',type:'TASK'},dueDate:'2026-11-21'},{project,item:{id:{value:'2'},title:'紧急任务',status:'TODO',type:'TASK'},priority:'URGENT'}],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('次日到期');await fireEvent.update(screen.getByLabelText('工作项排序'),'focus');const first=()=>within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]!.textContent;expect(first()).toContain('紧急任务');clock.mockReturnValue(new Date(2026,10,21,12).getTime());await fireEvent(document,new Event('visibilitychange'));expect(first()).toContain('次日到期')})
it('puts invalid completion dates after real dates when sorting by date',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,dueDate:string)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},dueDate});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','无效日期','2026-02-30'),entry('2','有效日期','2026-12-01')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('无效日期');expect(within(screen.getByText('无效日期').closest('tr')!).getByText('日期无效')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项排序'),'due');expect(within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]).toHaveTextContent('有效日期')})

it('quickly filters personal work by actual workflow state',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string)=>({project,item:{id:{value:id},title,status,type:'TASK'}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','未开始','TODO'),entry('2','研发中','IN_PROGRESS'),entry('3','等依赖','BLOCKED'),entry('4','待验收复测','READY_FOR_TEST'),entry('5','已结束','DONE')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('研发中');await fireEvent.click(screen.getByRole('button',{name:'已阻塞'}));expect(screen.getByText('等依赖')).toBeVisible();expect(screen.queryByText('研发中')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'待复测'}));expect(screen.getByText('待验收复测')).toBeVisible();expect(screen.queryByText('等依赖')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'进行中'}));expect(screen.getByText('研发中')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'待处理'}));expect(screen.getByText('未开始')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}));expect(screen.getByText('研发中')).toBeVisible();expect(screen.queryByText('已结束')).not.toBeInTheDocument()
})
it('marks and filters deadlines without flagging completed or undated work',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,dueDate:string|null)=>({project,item:{id:{value:id},title,status,type:'TASK'},dueDate});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','待处理逾期','TODO','2026-11-19'),entry('2','今天任务','IN_PROGRESS','2026-11-20'),entry('3','未来任务','TODO','2026-11-21'),entry('4','未知日期','TODO',null),entry('5','已完成旧任务','DONE','2026-11-19'),entry('6','异常日期','TODO','2026-02-30')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('待处理逾期');expect(within(screen.getByText('待处理逾期').closest('tr')!).getByText('已逾期')).toBeVisible();expect(within(screen.getByText('今天任务').closest('tr')!).getByText('今天到期')).toBeVisible();expect(within(screen.getByText('异常日期').closest('tr')!).queryByText('已逾期')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'overdue');expect(screen.getByText('待处理逾期')).toBeVisible();expect(screen.queryByText('今天任务')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'today');expect(screen.getByText('今天任务')).toBeVisible();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'unscheduled');expect(screen.getByText('未知日期')).toBeVisible();expect(screen.queryByText('异常日期')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'全部'}));await fireEvent.update(screen.getByLabelText('完成日期筛选'),'all');expect(within(screen.getByText('已完成旧任务').closest('tr')!).queryByText('已逾期')).not.toBeInTheDocument();vi.restoreAllMocks()
})
it('refreshes the deadline when the page becomes visible on a new day',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'明日任务',status:'TODO',type:'TASK'},dueDate:'2026-11-21'}],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('明日任务');const row=screen.getByText('明日任务').closest('tr')!;expect(within(row).queryByText('今天到期')).not.toBeInTheDocument();clock.mockReturnValue(new Date(2026,10,21,12).getTime());await fireEvent(document,new Event('visibilitychange'));expect(await within(row).findByText('今天到期')).toBeVisible()
})

it('sorts and filters using actual priority and planned dates, leaving unknown dates last', async () => {
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const entry = (id: string, title: string, priority?: string, dueDate?: string | null) => ({ project, item: { id: { value: id }, title, status: 'TODO', type: 'TASK' }, priority, dueDate })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [entry('1', '未排期', 'URGENT', null), entry('2', '较晚', 'LOW', '2026-12-10'), entry('3', '较早', 'HIGH', '2026-12-01'), entry('4', '未知计划')], incomplete: false } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  await screen.findByText('较早')
  const rows = () => within(screen.getByRole('table', { name: '分配给我的工作项' })).getAllByRole('row').slice(1).map(row => row.textContent ?? '')
  await fireEvent.update(screen.getByLabelText('工作项排序'), 'due')
  expect(rows().map(row => ['未排期', '较晚', '较早', '未知计划'].find(title => row.includes(title)))).toEqual(['较早', '较晚', '未排期', '未知计划'])
  await fireEvent.update(screen.getByLabelText('工作项排序'), 'priority')
  expect(rows().map(row => ['未排期', '较晚', '较早', '未知计划'].find(title => row.includes(title)))).toEqual(['未排期', '较早', '较晚', '未知计划'])
  await fireEvent.update(screen.getByLabelText('优先级筛选'), 'HIGH')
  expect(screen.getByText('较早')).toBeVisible()
  expect(screen.queryByText('未知计划')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  expect(screen.getByText('未知计划')).toBeVisible()
})

it('uses server-side portfolio aggregation when the server advertises it', async () => {
  const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project: { project: { tenantId: { value: 't' }, localId: 'p' }, name: '交付项目' }, item: { id: { value: 'i' }, title: '服务端待办', status: 'TODO', type: 'TASK' }, priority: 'HIGH', dueDate: '2026-12-01' }], incomplete: false } }) })
  vi.stubGlobal('fetch', fetchMock)
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  expect(await screen.findByText('服务端待办')).toBeVisible()
  expect(screen.getByRole('cell', { name: '交付项目' })).toBeVisible()
  expect(screen.getByRole('cell', { name: '高' })).toBeVisible()
  expect(screen.getByRole('cell', { name: '2026-12-01' })).toBeVisible()
  expect(fetchMock).toHaveBeenCalledTimes(1)
  expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/v1/my/work-items')
})

it('shows work across projects without requiring a current project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '交付项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: 'i' }, title: '完成接口', status: 'TODO', type: 'TASK' }], nextCursor: null })
  }))
  const view = render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('完成接口')).toBeVisible()
  expect(screen.getByRole('cell', { name: '交付项目' })).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '处理 完成接口' }))
  expect(view.emitted('open')).toEqual([[expect.objectContaining({ id: { value: 'i' }, project: expect.objectContaining({ tenant: 't', project: 'p' }) })]])
})
it('does not display a late portfolio response after the account changes', async () => {
  let finish!: (result: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalPortfolio, { props: { accessToken: 'old', active: true } })
  await view.rerender({ accessToken: 'new' })
  expect(await screen.findByText('暂无分配给你的工作项。')).toBeVisible()
  finish(ok({ items: [{ id: { value: 'old' } }], incomplete: false }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.getByText('暂无分配给你的工作项。')).toBeVisible()
})
it('shows an incomplete result rather than an empty-state claim when discovery is incomplete', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/当前结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('暂无分配给你的工作项。')).not.toBeInTheDocument()
})
it('shows unfinished work first and lets the user inspect completed work', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: '1' }, title: '进行中的任务', status: 'IN_PROGRESS' }, { id: { value: '2' }, title: '已经完成的任务', status: 'DONE' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('进行中的任务')).toBeVisible()
  expect(screen.queryByText('已经完成的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '已完成' }))
  expect(screen.getByText('已经完成的任务')).toBeVisible()
  expect(screen.queryByText('进行中的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '全部' }))
  expect(screen.getByText('进行中的任务')).toBeVisible()
})
it('renders a bounded number of rows and lets the user show more', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const rows = Array.from({ length: 51 }, (_, index) => ({ id: { value: String(index) }, title: `任务 ${index}`, status: 'TODO' }))
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: rows, nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('任务 0')).toBeVisible()
  expect(screen.queryByText('任务 50')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '显示更多' }))
  expect(screen.getByText('任务 50')).toBeVisible()
})

it('filters personal work by exact project, type, title and completion status', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p1' }, name: '数据项目' }, { project: { localId: 'p2' }, name: '测试项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.includes('/projects/p1/')) return ok({ items: [{ id: { value: '1' }, title: '修复授权接口', status: 'TODO', type: 'DEFECT' }, { id: { value: '2' }, title: '授权开发', status: 'DONE', type: 'TASK' }], nextCursor: null })
    return ok({ items: [{ id: { value: '3' }, title: '修复登录接口', status: 'TODO', type: 'DEFECT' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('修复授权接口')).toBeVisible()
  await fireEvent.update(screen.getByLabelText('项目筛选'), JSON.stringify(['t', 'p1']))
  await fireEvent.update(screen.getByLabelText('工作项类型筛选'), 'DEFECT')
  await fireEvent.update(screen.getByLabelText('搜索工作项标题'), '授权')
  expect(screen.getByText('修复授权接口')).toBeVisible()
  expect(screen.queryByText('修复登录接口')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '已完成' }))
  expect(screen.getByText('当前筛选条件下没有工作项。')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  expect(screen.getByText('修复登录接口')).toBeVisible()
  expect(screen.getByText('修复授权接口')).toBeVisible()
})

it('does not claim a complete empty result when portfolio discovery was incomplete', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: true })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: '1' }, title: '现有事项', status: 'TODO' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  await screen.findByText('现有事项')
  await fireEvent.update(screen.getByLabelText('搜索工作项标题'), '不存在')
  expect(screen.getByText(/当前结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('当前筛选条件下没有工作项。')).not.toBeInTheDocument()
})

it('distinguishes projects with the same name from different organizations', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 'a' } }, { id: { value: 'b' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '同名项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    const tenant = path.includes('/tenants/a/') ? 'a' : 'b'
    return ok({ items: [{ id: { value: tenant }, title: `任务 ${tenant}`, status: 'TODO' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  await screen.findByText('任务 a')
  expect(screen.getByRole('option', { name: '同名项目 · a/p' })).toBeInTheDocument()
  expect(screen.getByRole('option', { name: '同名项目 · b/p' })).toBeInTheDocument()
  await fireEvent.update(screen.getByLabelText('项目筛选'), JSON.stringify(['a', 'p']))
  expect(screen.getByText('任务 a')).toBeVisible()
  expect(screen.queryByText('任务 b')).not.toBeInTheDocument()
})
