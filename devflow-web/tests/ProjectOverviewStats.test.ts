import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProjectOverviewStats from '../src/components/ProjectOverviewStats.vue'
const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
const selection = { tenant: 't', project: 'p', name: '项目' }
afterEach(() => vi.unstubAllGlobals())

it('keeps known counts but blocks unsafe drilldown when statuses are unknown', async () => {
 const fetcher=vi.fn().mockResolvedValue(ok([{type:'TASK',status:'IN_PROGRESS',count:2},{type:'TASK',status:'UNKNOWN',count:1}]));vi.stubGlobal('fetch',fetcher)
 render(ProjectOverviewStats,{props:{accessToken:'token',selection,active:true,unknownStatusEnabled:true}})
 expect(await screen.findByText(/部分工作项状态未知/)).toBeVisible();expect(screen.getByRole('button',{name:'进行中任务 2'})).toBeDisabled();expect(screen.getByRole('button',{name:'进行中缺陷 0'})).toBeEnabled();expect(fetcher.mock.calls[0]![0]).toContain('status-v2')
})

it('summarizes actual statuses and opens the chosen filtered list', async () => {
 vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{type:'TASK',status:'IN_PROGRESS',count:3},{type:'DEFECT',status:'READY_FOR_TEST',count:2}])))
 const view=render(ProjectOverviewStats,{props:{accessToken:'token',selection,active:true}})
 expect(await screen.findByRole('button',{name:'进行中任务 3'})).toBeVisible()
 expect(screen.getByRole('button',{name:'已阻塞任务 0'})).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'待复测缺陷 2'}))
 expect(view.emitted('open-items')?.[0]).toEqual(['DEFECT','READY_FOR_TEST'])
})

it('does not display stale or invalid results as valid counts', async () => {
 let finish!: (value:unknown)=>void
 vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok([{type:'TASK',status:'IN_PROGRESS',count:-1}])))
 const view=render(ProjectOverviewStats,{props:{accessToken:'token',selection,active:true}})
 await view.rerender({selection:{...selection,project:'p2'}})
 finish(ok([{type:'TASK',status:'IN_PROGRESS',count:10}]))
 await waitFor(()=>expect(screen.getByRole('alert')).toHaveTextContent('数据暂不可用'))
 expect(screen.queryByRole('button',{name:'进行中任务 10'})).not.toBeInTheDocument()
})

it('clears the scope when access is revoked', async () => {
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}))
 const view=render(ProjectOverviewStats,{props:{accessToken:'token',selection,active:true}})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1))
 expect(screen.queryByRole('button',{name:/进行中任务/})).not.toBeInTheDocument()
})
