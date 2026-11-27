import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalWork from '../src/components/PersonalWork.vue'

const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
const selection = { tenant: 't', project: 'p', name: '交付项目' }
afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks() })

it('loads the selected project only while its overview is active and opens a work item', async () => {
  const fetcher = vi.fn().mockResolvedValue(ok({ items: [{ id: { value: 'i1' }, title: '完成接口', status: 'TODO', type: 'TASK' }], nextCursor: null }))
  vi.stubGlobal('fetch', fetcher)
  const view = render(PersonalWork, { props: { accessToken: 'token', selection, enabled: true, hideHeading: true, overview: true, active: false } })
  expect(fetcher).not.toHaveBeenCalled()
  await view.rerender({ active: true })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 完成接口' }))
  expect(view.emitted('open')?.[0]).toEqual(['i1'])
  expect(screen.queryByText(/跨项目待办正在完善/)).not.toBeInTheDocument()
  expect(screen.queryByText(/当前项目：/)).not.toBeInTheDocument()
})

it('clears the previous project results while a new project loads', async () => {
  let finish!: (value: unknown) => void
  const next = new Promise(resolve => { finish = resolve })
  const fetcher = vi.fn().mockResolvedValueOnce(ok({ items: [{ id: { value: 'i1' }, title: '旧项目任务', status: 'TODO' }], nextCursor: null })).mockReturnValueOnce(next)
  vi.stubGlobal('fetch', fetcher)
  const view = render(PersonalWork, { props: { accessToken: 'token', selection, enabled: true, hideHeading: true, overview: true, active: true } })
  await screen.findByText('旧项目任务')
  await view.rerender({ selection: { tenant: 't', project: 'p2', name: '新项目' } })
  expect(screen.queryByText('旧项目任务')).not.toBeInTheDocument()
  finish(ok({ items: [], nextCursor: null }))
  await waitFor(() => expect(screen.getByText('当前项目没有分配给你的工作项。')).toBeVisible())
})

it('focuses the overview on unfinished work and lets users include completed items',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:{value:'a'},title:'待处理任务',status:'TODO',type:'TASK'},{id:{value:'b'},title:'已完成任务',status:'DONE',type:'TASK'}],nextCursor:null})))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true}})
 expect(await screen.findByText('待处理任务')).toBeVisible()
 expect(screen.queryByText('已完成任务')).not.toBeInTheDocument()
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}))
 expect(screen.getByText('已完成任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'未完成工作项'}))
 expect(screen.queryByText('已完成任务')).not.toBeInTheDocument()
})

it('does not claim there is no unfinished work when more pages are available',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{id:{value:'a'},title:'已完成任务',status:'DONE'}],nextCursor:'cursor'})).mockResolvedValueOnce(ok({items:[{id:{value:'b'},title:'后续待办',status:'TODO'}],nextCursor:null})))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true}})
 expect(await screen.findByText('已加载的记录中没有未完成工作项。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多'}))
 expect(await screen.findByText('后续待办')).toBeVisible()
})
it('requests unfinished work on the server before pagination and reloads when the scope changes',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{id:{value:'a'},title:'未完成',status:'TODO'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:{value:'b'},title:'已完成',status:'DONE'}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher)
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true,serverUnfinishedEnabled:true}})
 await screen.findByText('未完成');expect(String(fetcher.mock.calls[0]![0])).toContain('/work-items/mine/unfinished')
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}))
 await screen.findByRole('button',{name:'处理 已完成'});expect(String(fetcher.mock.calls[1]![0])).toMatch(/\/work-items\/mine$/)
})
it('ignores a late unfinished response after switching to all work',async()=>{
 let finish!:(value:unknown)=>void
 vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok({items:[{id:{value:'b'},title:'全部记录',status:'DONE'}],nextCursor:null})))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true,serverUnfinishedEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}));await screen.findByText('全部记录')
 finish(ok({items:[{id:{value:'a'},title:'过期请求',status:'TODO'}],nextCursor:null}))
 await waitFor(()=>expect(screen.queryByText('过期请求')).not.toBeInTheDocument())
 expect(screen.getByText('全部记录')).toBeVisible()
})
it('shows actual priority and planned completion for unfinished work',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{item:{id:{value:'a'},title:'接口任务',status:'TODO',type:'TASK'},priority:'HIGH',dueDate:'2026-12-04',blockReason:null}],nextCursor:null})))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true,serverUnfinishedEnabled:true,serverUnfinishedPlansEnabled:true}})
 expect(await screen.findByText('接口任务')).toBeVisible();expect(screen.getByText('高')).toBeVisible();expect(screen.getByText('2026-12-04')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}))
 expect(await screen.findByText('接口任务')).toBeVisible()
 expect(String(vi.mocked(fetch).mock.calls[1]![0])).toMatch(/\/work-items\/mine\/planned$/)
})
it('marks overdue and today using local dates and updates when the page becomes visible',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime())
 const entry=(id:string,title:string,status:string,dueDate:string|null)=>({item:{id:{value:id},title,status,type:'TASK'},priority:'NORMAL',dueDate,blockReason:null})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[entry('1','逾期任务','TODO','2026-11-19'),entry('2','明日任务','IN_PROGRESS','2026-11-21'),entry('3','异常日期','TODO','2026-02-30'),entry('4','已完成任务','DONE','2026-11-19'),entry('5','无日期','TODO',null)],nextCursor:null})))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true,serverUnfinishedEnabled:true,serverUnfinishedPlansEnabled:true}})
 expect(await screen.findByText('逾期任务')).toBeVisible()
 expect(within(screen.getByText('逾期任务').closest('tr')!).getByText('已逾期')).toBeVisible()
 expect(within(screen.getByText('异常日期').closest('tr')!).getByText('日期无效')).toBeVisible()
 clock.mockReturnValue(new Date(2026,10,21,12).getTime());await fireEvent(document,new Event('visibilitychange'))
 expect(await within(screen.getByText('明日任务').closest('tr')!).findByText('今天到期')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}))
 expect(within((await screen.findByText('已完成任务')).closest('tr')!).queryByText('已逾期')).not.toBeInTheDocument()
 clock.mockRestore()
})
it('does not classify unknown project work status as unfinished or overdue',async()=>{
 const items=[{id:{value:'1'},title:'状态缺失',type:'TASK',dueDate:'2020-01-01'},{id:{value:'2'},title:'待办',type:'TASK',status:'TODO',dueDate:'2020-01-01'}]
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,nextCursor:null}})}))
 render(PersonalWork,{props:{accessToken:'token',selection,enabled:true,hideHeading:true,overview:true,active:true}})
 await screen.findByText('待办');expect(screen.queryByText('状态缺失')).not.toBeInTheDocument()
 expect(screen.getByText('部分工作项状态未知，请在“全部”中查看。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'全部工作项'}))
 const row=screen.getByText('状态缺失').closest('tr')!
 expect(within(row).getByText('状态未知')).toBeVisible();expect(within(row).queryByText('已逾期')).not.toBeInTheDocument()
})
