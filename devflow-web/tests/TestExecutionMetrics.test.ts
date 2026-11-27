import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import TestExecutionMetrics from '../src/components/TestExecutionMetrics.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const props={accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}
afterEach(()=>vi.unstubAllGlobals())
it('loads the requested execution result and date scope from delivery overview',async()=>{const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'登录验证',result:'FAIL',executedAt:'2026-11-20T10:00:00'};const fetcher=vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({items:[row],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(TestExecutionMetrics,{props:{...props,pageEnabled:true,dateFilterEnabled:true,initialDrilldown:{from:'2026-11-01',to:'2026-11-30',result:'FAIL'}}});expect(await screen.findByText('登录验证 · 第 1 版')).toBeVisible();const summary=new URL(fetcher.mock.calls[0]![0],'http://localhost'),list=new URL(fetcher.mock.calls[1]![0],'http://localhost');expect(summary.searchParams.get('from')).toBe('2026-11-01');expect(summary.searchParams.get('to')).toBe('2026-11-30');expect(list.searchParams.get('result')).toBe('FAIL');expect(list.searchParams.get('from')).toBe('2026-11-01');expect(list.searchParams.get('to')).toBe('2026-11-30')})
it('exports the selected execution result scope',async()=>{
 const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'登录验证',result:'FAIL',executedAt:'2026-11-20T10:00:00'};const fetcher=vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce({ok:true,blob:async()=>new Blob(['csv'])});vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true,exportEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}));await screen.findByText('登录验证 · 第 1 版');await fireEvent.click(screen.getByRole('button',{name:'导出当前结果'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(fetcher.mock.calls[2]![0]).toContain('result=FAIL');click.mockRestore()
})
it('counts execution records and exposes the repeat-execution scope',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PASS:2,FAIL:3})));render(TestExecutionMetrics,{props});expect(await screen.findByTestId('test-execution-total')).toHaveTextContent('5');expect(screen.getByTestId('test-execution-fail')).toHaveTextContent('3');expect(screen.getByText(/包含重复执行/)).toBeVisible()})
it('does not report invalid results as zero',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PASS:-1})));render(TestExecutionMetrics,{props});expect(await screen.findByRole('alert')).toHaveTextContent('不完整');expect(screen.queryByTestId('test-execution-total')).not.toBeInTheDocument()})
it('clears results if project permission is revoked',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(TestExecutionMetrics,{props});await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());expect(screen.queryByTestId('test-execution-total')).not.toBeInTheDocument()})
it('ignores previous project results that arrive late',async()=>{let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({})));const view=render(TestExecutionMetrics,{props});await view.rerender({selection:{...props.selection,project:'other'}});finish(ok({PASS:7}));await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('0'))})

it('opens a filtered execution list and forwards the selected record',async()=>{const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'登录测试',result:'FAIL',executedAt:'2026-11-20T10:00:00'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({items:[row],nextCursor:null})));const view=render(TestExecutionMetrics,{props:{...props,pageEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 登录测试'}));expect(view.emitted()['open-execution']?.[0]).toEqual([{caseId:'case1',executionId:'run1'}])})
it('hides unsupported drilldown for an older server',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({FAIL:1})));render(TestExecutionMetrics,{props});await screen.findByTestId('test-execution-fail');expect(screen.queryByRole('button',{name:'查看失败执行记录'})).not.toBeInTheDocument()})

it('clears previously loaded records when access is lost during pagination',async()=>{const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'登录测试',result:'FAIL',executedAt:'2026-11-20T10:00:00'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({FAIL:2})).mockResolvedValueOnce(ok({items:[row],nextCursor:'cursor'})).mockResolvedValueOnce({ok:false,status:403}));const view=render(TestExecutionMetrics,{props:{...props,pageEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}));await screen.findByRole('button',{name:'查看测试执行 登录测试'});await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());expect(screen.queryByText('登录测试 · 第 1 版')).not.toBeInTheDocument()})

it('does not restore a previous project execution page after switching projects',async()=>{let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'旧项目测试',result:'FAIL',executedAt:'2026-11-20T10:00:00'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockReturnValueOnce(pending).mockResolvedValueOnce(ok({})));const view=render(TestExecutionMetrics,{props:{...props,pageEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}));await view.rerender({selection:{...props.selection,project:'other'}});finish(ok({items:[row],nextCursor:null}));await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('0'));expect(screen.queryByText('旧项目测试 · 第 1 版')).not.toBeInTheDocument()})

it('invalidates an in-flight execution page when the summary is refreshed',async()=>{
 let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'过期执行记录',result:'FAIL',executedAt:'2026-11-20T10:00:00'}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockReturnValueOnce(pending).mockResolvedValueOnce(ok({})))
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}))
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('0'))
 finish(ok({items:[row],nextCursor:null}))
 await waitFor(()=>expect(screen.queryByText('正在加载执行记录…')).not.toBeInTheDocument())
 expect(screen.queryByText('过期执行记录 · 第 1 版')).not.toBeInTheDocument()
})

it('removes previously loaded records and pagination on refresh',async()=>{
 const row={id:'run1',caseId:'case1',caseVersion:1,caseTitle:'已加载的记录',result:'FAIL',executedAt:'2026-11-20T10:00:00'}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({FAIL:2})).mockResolvedValueOnce(ok({items:[row],nextCursor:'cursor'})).mockResolvedValueOnce(ok({})))
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}))
 await screen.findByText('已加载的记录 · 第 1 版')
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('0'))
 expect(screen.queryByText('已加载的记录 · 第 1 版')).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'加载更多'})).not.toBeInTheDocument()
})

it('applies the same UTC date range to counts and execution pages',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({FAIL:2})).mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true,dateFilterEnabled:true}})
 await screen.findByTestId('test-execution-total')
 await fireEvent.update(screen.getByLabelText('执行开始日期（UTC）'),'2026-11-01')
 await fireEvent.update(screen.getByLabelText('执行结束日期（UTC）'),'2026-11-20')
 await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('1'))
 expect(fetcher.mock.calls[1]?.[0]).toContain('from=2026-11-01&to=2026-11-20')
 await fireEvent.click(screen.getByRole('button',{name:'查看失败执行记录'}))
 await screen.findByText('暂无执行记录。')
 expect(fetcher.mock.calls[2]?.[0]).toContain('from=2026-11-01&to=2026-11-20')
})

it('retains the applied date range in drilldown while edited dates are not submitted',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({FAIL:1})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true,dateFilterEnabled:true}});await screen.findByTestId('test-execution-total')
 await fireEvent.update(screen.getByLabelText('执行开始日期（UTC）'),'2026-11-01');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2))
 await fireEvent.update(screen.getByLabelText('执行开始日期（UTC）'),'2026-11-19');await fireEvent.click(await screen.findByRole('button',{name:'查看失败执行记录'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3))
 expect(fetcher.mock.calls[2]?.[0]).toContain('from=2026-11-01')
})
it('rejects inverted dates without changing the displayed results',async()=>{
 const fetcher=vi.fn().mockResolvedValue(ok({PASS:1}));vi.stubGlobal('fetch',fetcher);render(TestExecutionMetrics,{props:{...props,dateFilterEnabled:true}});await screen.findByTestId('test-execution-total')
 await fireEvent.update(screen.getByLabelText('执行开始日期（UTC）'),'2026-11-20');await fireEvent.update(screen.getByLabelText('执行结束日期（UTC）'),'2026-11-01');await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 expect(screen.getByRole('alert')).toHaveTextContent('有效的日期范围');expect(screen.getByTestId('test-execution-total')).toHaveTextContent('1');expect(fetcher).toHaveBeenCalledTimes(1)
})
it('filters summaries and execution pages by the selected plan, with paged plan choices',async()=>{
 const fetcher=vi.fn(async(path:string)=>{if(path.includes('/plans/page?')&&path.includes('after='))return ok({items:[{id:'plan2',title:'验收测试计划'}],nextCursor:null});if(path.includes('/plans/page'))return ok({items:[{id:'plan1',title:'冒烟计划'}],nextCursor:'next'});if(path.includes('/project-page?'))return ok({items:[],nextCursor:null});return ok({PASS:1})});vi.stubGlobal('fetch',fetcher)
 render(TestExecutionMetrics,{props:{...props,pageEnabled:true,dateFilterEnabled:true,planFilterEnabled:true}})
 await screen.findByRole('option',{name:'冒烟计划'});await fireEvent.click(screen.getByRole('button',{name:'加载更多计划'}));await screen.findByRole('option',{name:'验收测试计划'})
 await fireEvent.update(screen.getByLabelText('测试计划'),'plan2');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>call[0].includes('/summary?planId=plan2'))).toBe(true))
 await fireEvent.click(await screen.findByRole('button',{name:'查看全部执行记录'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>call[0].includes('/project-page?')&&call[0].includes('planId=plan2'))).toBe(true));expect(screen.getByText(/仅包含该计划派发/)).toBeVisible()
})
it('does not restore summary or plan choices after plan access is revoked',async()=>{
 let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn((path:string)=>path.includes('/plans/page')?Promise.resolve({ok:false,status:403}):pending);vi.stubGlobal('fetch',fetcher)
 const view=render(TestExecutionMetrics,{props:{...props,planFilterEnabled:true}});await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());finish(ok({PASS:3}));await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.queryByTestId('test-execution-total')).not.toBeInTheDocument()
})
it('does not restore plan choices after summary access is revoked',async()=>{
 let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn((path:string)=>path.includes('/plans/page')?pending:Promise.resolve({ok:false,status:403}));vi.stubGlobal('fetch',fetcher)
 const view=render(TestExecutionMetrics,{props:{...props,planFilterEnabled:true}});await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());finish(ok({items:[{id:'p',title:'不应恢复的计划'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.queryByRole('option',{name:'不应恢复的计划'})).not.toBeInTheDocument()
})
