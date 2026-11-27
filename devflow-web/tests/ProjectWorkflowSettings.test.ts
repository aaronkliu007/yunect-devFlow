import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProjectWorkflowSettings from '../src/components/ProjectWorkflowSettings.vue'
const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
afterEach(() => vi.unstubAllGlobals())
it('loads and saves a project workflow with its observed revision', async () => {
  const edges = [{ from: 'TODO', to: 'IN_PROGRESS' }, { from: 'TODO', to: 'BLOCKED' }]
  const fetcher = vi.fn().mockResolvedValueOnce(ok({ revision: 2, edges })).mockResolvedValueOnce(ok(3)).mockResolvedValueOnce(ok({ revision: 3, edges: [edges[0]] }))
  vi.stubGlobal('fetch', fetcher)
  render(ProjectWorkflowSettings, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW','MANAGE_PROJECT'] }, active: true } })
  const option = await screen.findByRole('checkbox', { name: '待处理到已阻塞' })
  await fireEvent.click(option)
  await fireEvent.click(screen.getByRole('button', { name: '保存规则' }))
  await waitFor(() => expect(fetcher).toHaveBeenCalledTimes(3))
  const body=JSON.parse(fetcher.mock.calls[1]![1].body as string)
  expect(body.expectedRevision).toBe(2); expect(body.requestId).toBeTruthy(); expect(body.edges).toEqual([edges[0]])
  expect(await screen.findByText('规则已保存。')).toBeVisible()
})
it('retains the draft when the configuration was changed by another manager', async () => {
  vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:1,edges:[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}]})).mockResolvedValueOnce({ok:false,status:409}))
  render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
  await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}))
  await fireEvent.click(screen.getByRole('button',{name:'保存规则'}))
  expect(await screen.findByRole('alert')).toHaveTextContent('已被其他人修改')
  expect(screen.getByRole('checkbox',{name:'待处理到已阻塞'})).not.toBeChecked()
})
it('reviews the latest revision and keeps the draft for a deliberate retry',async()=>{
 const initial=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}]
 const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:1,edges:initial})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({revision:2,edges:initial})).mockResolvedValueOnce(ok(3)).mockResolvedValueOnce(ok({revision:3,edges:[initial[0]]}))
 vi.stubGlobal('fetch',fetcher);render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}));await fireEvent.click(screen.getByRole('button',{name:'保存规则'}));await screen.findByRole('alert')
 await fireEvent.click(screen.getByRole('button',{name:'查看最新规则'}));expect(await screen.findByText(/最新规则版本：2/)).toBeVisible();expect(screen.getByRole('checkbox',{name:'待处理到已阻塞'})).not.toBeChecked()
 await fireEvent.click(screen.getByRole('button',{name:'保留当前选择并继续'}));await fireEvent.click(screen.getByRole('button',{name:'保存规则'}));await screen.findByText('规则已保存。')
 expect(JSON.parse(fetcher.mock.calls[3]![1].body as string).expectedRevision).toBe(2)
})
it('retries an uncertain save using exactly the same request',async()=>{
 const edges=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}];const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:0,edges})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(1)).mockResolvedValueOnce(ok({revision:1,edges:[edges[0]]}))
 vi.stubGlobal('fetch',fetcher);render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}));await fireEvent.click(screen.getByRole('button',{name:'保存规则'}));await screen.findByText(/保存结果尚未确认/)
 await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await screen.findByText('规则已保存。');expect(fetcher.mock.calls[1]![1].body).toEqual(fetcher.mock.calls[2]![1].body)
})
it('shows the rule changes with the operator and clears them after management access is revoked',async()=>{
 const initial=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}]
 const events=[{requestId:'r',revision:2,previous:initial,current:[initial[0]],actorIssuer:'corp',actorSubject:'alice',occurredAt:'2026-11-22T06:00:00Z'}]
 const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:2,edges:[initial[0]]})).mockResolvedValueOnce(ok(events)).mockResolvedValueOnce({ok:false,status:403})
 vi.stubGlobal('fetch',fetcher);render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await screen.findByRole('checkbox',{name:'待处理到已阻塞'});await fireEvent.click(screen.getByRole('button',{name:'查看变更记录'}))
 expect(await screen.findByText(/alice/)).toBeVisible();expect(screen.getByText(/停用：待处理 → 已阻塞/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'刷新变更记录'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权查看');expect(screen.queryByText(/alice/)).not.toBeInTheDocument()
})
it('ignores history responses from a previous project',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:0,edges:[]})).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({revision:0,edges:[]}))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await screen.findByRole('button',{name:'查看变更记录'});await fireEvent.click(screen.getByRole('button',{name:'查看变更记录'}));await view.rerender({selection:{tenant:'t',project:'other',name:'其他项目',permissions:['VIEW','MANAGE_PROJECT']}})
 finish(ok([{requestId:'r',revision:1,previous:[],current:[],actorIssuer:'corp',actorSubject:'old',occurredAt:'2026-11-22T06:00:00Z'}]));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(screen.queryByText(/old/)).not.toBeInTheDocument()
})
it('preserves a copyable draft but closes the editor when write permission is revoked',async()=>{
 const initial=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}]
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,edges:initial})).mockResolvedValueOnce({ok:false,status:403}))
 render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}));await fireEvent.click(screen.getByRole('button',{name:'保存规则'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('无权修改');expect(screen.queryByRole('checkbox',{name:'待处理到已阻塞'})).not.toBeInTheDocument()
 expect((screen.getByLabelText('未保存的流程规则') as HTMLTextAreaElement).value).toContain('待处理 → 进行中')
 await fireEvent.click(screen.getByRole('button',{name:'清除已复制规则'}));expect(screen.queryByLabelText('未保存的流程规则')).not.toBeInTheDocument()
})
it('loads older rule changes with a revision cursor',async()=>{
 const event=(revision:number)=>({requestId:`r${revision}`,revision,previous:[],current:[],actorIssuer:'corp',actorSubject:'alice',occurredAt:'2026-11-22T06:00:00Z'})
 const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:3,edges:[]})).mockResolvedValueOnce(ok({items:[event(3),event(2)],nextBefore:2})).mockResolvedValueOnce(ok({items:[event(1)],nextBefore:null}))
 vi.stubGlobal('fetch',fetcher);render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,historyPageEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看变更记录'}));expect(await screen.findByText('第 3 版')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更早记录'}));expect(await screen.findByText('第 1 版')).toBeVisible();expect(String(fetcher.mock.calls[2]![0])).toContain('before=2');expect(screen.queryByRole('button',{name:'加载更早记录'})).not.toBeInTheDocument()
})
it('closes management controls and keeps a draft when audit access is revoked',async()=>{
 const initial=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}];vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,edges:initial})).mockResolvedValueOnce({ok:false,status:403}))
 render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}));await fireEvent.click(screen.getByRole('button',{name:'查看变更记录'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('无权查看');expect(screen.queryByRole('button',{name:'保存规则'})).not.toBeInTheDocument();expect((screen.getByLabelText('未保存的流程规则') as HTMLTextAreaElement).value).toContain('待处理 → 进行中')
})
it('clears stale rules when latest-rule access is revoked after a conflict',async()=>{
 const initial=[{from:'TODO',to:'IN_PROGRESS'},{from:'TODO',to:'BLOCKED'}];vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,edges:initial})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce({ok:false,status:403}))
 render(ProjectWorkflowSettings,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('checkbox',{name:'待处理到已阻塞'}));await fireEvent.click(screen.getByRole('button',{name:'保存规则'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'查看最新规则'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('无权查看');expect(screen.queryByRole('checkbox',{name:'待处理到已阻塞'})).not.toBeInTheDocument();expect(screen.getByLabelText('未保存的流程规则')).toBeVisible()
})
