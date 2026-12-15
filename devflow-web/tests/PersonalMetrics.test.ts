import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalMetrics from '../src/components/PersonalMetrics.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const project={project:{tenantId:{value:'a'},localId:'p'},name:'项目甲'}
const work=(id:string,status:string)=>({project,item:{id:{value:id},title:id,status,type:'TASK'}})
const today=()=>{const d=new Date();return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
afterEach(()=>vi.unstubAllGlobals())
it('calculates personal time across project batches after an incomplete summary',async()=>{
 const second={project:{tenantId:{value:'a'},localId:'p2'},name:'项目乙'},date=today();const row=(p:typeof project,id:string,hours:number)=>({project:p,entry:{id,workDate:date,hours,voided:false}})
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/batches/validate')?ok({denied:[]}):path.includes('/batches?')?path.includes('cursor=next')?ok({items:[row(second,'b',2)],incomplete:false,nextCursor:null}):ok({items:[row(project,'a',1)],incomplete:false,nextCursor:'next'}):ok({items:[],incomplete:true}))
 vi.stubGlobal('fetch',fetcher);render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,timeBatchesEnabled:true,timeStatusFilterEnabled:true}})
 expect(await screen.findByTestId('metric-time-total')).toHaveTextContent('3 小时');expect(screen.getByText('项目乙')).toBeVisible();expect(fetcher.mock.calls.some(([path])=>path.endsWith('/batches/validate'))).toBe(true)
})
it('does not show a personal time total when project access is revoked during batch loading',async()=>{
 const row={project,entry:{id:'a',workDate:today(),hours:1,voided:false}}
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/batches/validate')?ok({denied:[{tenant:'a',project:'p'}]}):path.includes('/batches?')?ok({items:[row],incomplete:false,nextCursor:null}):ok({items:[],incomplete:true})))
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,timeBatchesEnabled:true}})
 expect(await screen.findByText('项目访问权限已变化，请刷新统计。')).toBeVisible();expect(screen.queryByTestId('metric-time-total')).toBeNull()
})
it('rejects repeated time batch cursors rather than showing an incomplete total',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.includes('/batches?')?ok({items:[],incomplete:false,nextCursor:'same'}):ok({items:[],incomplete:true})))
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,timeBatchesEnabled:true}})
 expect(await screen.findByText('工时数据不完整或异常，暂不显示统计。')).toBeVisible();expect(screen.queryByTestId('metric-time-total')).toBeNull()
})
it('discards late time batches after the signed-in user changes',async()=>{
 let finish!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve});let calls=0
 const fetcher=vi.fn((path:string)=>path.includes('/batches?')?pending:Promise.resolve(ok({items:[],incomplete:++calls===1})));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalMetrics,{props:{accessToken:'old-token',active:true,workEnabled:false,timeEnabled:true,timeBatchesEnabled:true}})
 await waitFor(()=>expect(fetcher.mock.calls.some(([path])=>path.includes('/batches?'))).toBe(true))
 await view.rerender({accessToken:'new-token'});expect(await screen.findByTestId('metric-time-total')).toHaveTextContent('0 小时')
 finish(ok({items:[{project,entry:{id:'old',workDate:today(),hours:8,voided:false}}],incomplete:false,nextCursor:null}))
 await waitFor(()=>expect(screen.getByTestId('metric-time-total')).toHaveTextContent('0 小时'));expect(screen.queryByText('8 小时')).toBeNull()
})
it('accepts calendar dates independently of the browser time zone',async()=>{
 const fetcher=vi.fn(async(path:string)=>ok({items:path.includes('from=2011-12-30')?[{project,entry:{id:'historic',workDate:'2011-12-30',hours:1,voided:false}}]:[],incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}})
 await screen.findByTestId('metric-time-total')
 await fireEvent.update(screen.getByLabelText('统计开始日期'),'2011-12-30')
 await fireEvent.update(screen.getByLabelText('统计结束日期'),'2011-12-30')
 await fireEvent.click(screen.getByRole('button',{name:'查询工时统计'}))
 await waitFor(()=>expect(screen.getByTestId('metric-time-total')).toHaveTextContent('1 小时'))
 expect(fetcher.mock.calls.some(([url])=>url.includes('from=2011-12-30'))).toBe(true)
})
it('offers a compact personal summary with navigation to details',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.startsWith('/api/v1/my/work-items')?ok({items:[work('one','TODO')],incomplete:false}):ok({items:[{project,entry:{id:'a',workDate:today(),hours:2,voided:false}}],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:true,serverAggregation:true,compact:true}});expect(await screen.findByText('2 小时')).toBeVisible();expect(screen.getByText('待处理')).toBeVisible();expect(screen.queryByLabelText('统计开始日期')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'查看个人统计'}));expect(view.emitted('open-metrics')).toHaveLength(1)
})
it('measures only current assigned work and non-void personal time',async()=>{vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.startsWith('/api/v1/my/work-items')?ok({items:[work('one','TODO'),work('two','DONE')],incomplete:false}):ok({items:[{project,entry:{id:'a',workDate:today(),hours:2.5,voided:false}},{project,entry:{id:'b',workDate:today(),hours:8,voided:true}}],incomplete:false})));render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:true,serverAggregation:true}});expect(await screen.findByTestId('metric-time-total')).toHaveTextContent('2.5 小时');expect(screen.getByText('项目甲')).toBeVisible();expect(screen.getByTestId('metric-work-total')).toHaveTextContent('2');expect(screen.getByTestId('metric-work-done')).toHaveTextContent('1')})
it('breaks down assigned items by type and opens the selected type',async()=>{
 const defect={project,item:{id:{value:'bug'},title:'缺陷',status:'IN_PROGRESS',type:'DEFECT'}};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[work('one','TODO'),defect],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true}});const button=await screen.findByRole('button',{name:'查看个人缺陷'});expect(button).toHaveTextContent('1');expect(screen.getByRole('button',{name:'查看个人任务'})).toHaveTextContent('1');await fireEvent.click(button);expect(view.emitted('open-work-type')?.[0]).toEqual(['DEFECT'])
})
it('does not infer type counts when any work item has no known type',async()=>{
 const unknown={project,item:{id:{value:'unknown'},title:'未知',status:'TODO'}};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[work('one','TODO'),unknown],incomplete:false})));render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true}});expect(await screen.findByText('工作项类型数据不完整，暂不显示类型统计。')).toBeVisible();expect(screen.queryByRole('button',{name:'查看个人任务'})).not.toBeInTheDocument();expect(screen.getByTestId('metric-work-total')).toHaveTextContent('2')
})
it('aggregates recorded time by scoped work item and opens its details',async()=>{
 const other={project:{tenantId:{value:'b'},localId:'p'},name:'项目乙'},item=(id:string,hours:number,voided=false)=>({id,workItemId:{value:'i'},workDate:today(),hours,voided});vi.stubGlobal('fetch',vi.fn(async(path:string)=>path==='/api/v1/my/work-items'?ok({items:[],incomplete:false}):ok({items:[{project,entry:item('1',0.1),workItemTitle:'接口开发',workItemCode:'TASK-00123'},{project,entry:item('2',0.2),workItemTitle:'接口开发',workItemCode:'TASK-00123'},{project:other,entry:item('3',2),workItemTitle:'另一项目事项',workItemCode:'BUG-00123'},{project,entry:item('4',5,true),workItemTitle:'接口开发'}],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:true,serverAggregation:true}});const row=await screen.findByRole('button',{name:'查看工作项 接口开发'});expect(row.closest('tr')).toHaveTextContent('0.3 小时');await fireEvent.click(row);expect(view.emitted('open-time-item')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'a',project:'p',name:'项目甲'}}]);expect(screen.getByText('另一项目事项')).toBeVisible()
})
it('does not infer per-item time when a work item identifier is missing',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'x',workDate:today(),hours:1,voided:false}}],incomplete:false})));render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});expect(await screen.findByText('部分工时缺少工作项标识，暂不显示工作项分布。')).toBeVisible();expect(screen.queryByLabelText('个人工作项工时分布')).not.toBeInTheDocument();expect(screen.getByTestId('metric-time-total')).toHaveTextContent('1 小时')
})
it('breaks down valid personal time by actual activity without counting voided entries',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[
 {project,entry:{id:'a',workDate:today(),hours:0.1,activity:'研发',voided:false}},
 {project,entry:{id:'b',workDate:today(),hours:0.2,activity:'研发',voided:false}},
 {project,entry:{id:'c',workDate:today(),hours:1,activity:'测试',voided:false}},
 {project,entry:{id:'d',workDate:today(),hours:4,activity:'研发',voided:true}},
 {project,entry:{id:'e',workDate:today(),hours:2,voided:false}}
 ],incomplete:false})))
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}})
 const table=await screen.findByRole('table',{name:'个人工时类型分布'})
 expect(table).toHaveTextContent('研发');expect(table).toHaveTextContent('0.3 小时');expect(table).toHaveTextContent('测试');expect(table).toHaveTextContent('1 小时');expect(table).toHaveTextContent('未提供类型');expect(table).toHaveTextContent('2 小时');expect(screen.getByTestId('metric-time-total')).toHaveTextContent('3.3 小时')
})
it('shows daily recorded hours and drills into that day without counting voided time',async()=>{
 const date=today();vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'a',workDate:date,hours:0.1,voided:false}},{project,entry:{id:'b',workDate:date,hours:0.2,voided:false}},{project,entry:{id:'c',workDate:date,hours:4,voided:true}}],incomplete:false})))
 const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});const table=await screen.findByRole('table',{name:'个人每日登记工时'});expect(table).toHaveTextContent(date);expect(table).toHaveTextContent('0.3 小时');await fireEvent.click(screen.getByRole('button',{name:`查看 ${date} 工时明细`}));expect(view.emitted()['open-time']?.[0]).toEqual([{from:date,to:date}])
})
it('keeps long daily breakdowns compact while allowing older dates to be opened',async()=>{
 const entries=Array.from({length:20},(_,i)=>({project,entry:{id:`entry-${i}`,workDate:`2026-01-${String(i+1).padStart(2,'0')}`,hours:1,voided:false}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[],incomplete:false})).mockResolvedValue(ok({items:entries,incomplete:false})))
 const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}})
 await screen.findByTestId('metric-time-total');await fireEvent.update(screen.getByLabelText('统计开始日期'),'2026-01-01');await fireEvent.update(screen.getByLabelText('统计结束日期'),'2026-01-20');await fireEvent.click(screen.getByRole('button',{name:'查询工时统计'}))
 await screen.findByRole('button',{name:'查看 2026-01-20 工时明细'});expect(screen.queryByRole('button',{name:'查看 2026-01-01 工时明细'})).not.toBeInTheDocument();expect(screen.getByTestId('metric-time-total')).toHaveTextContent('20 小时')
 await fireEvent.click(screen.getByRole('button',{name:'显示更多日期'}));await fireEvent.click(screen.getByRole('button',{name:'查看 2026-01-01 工时明细'}));expect(view.emitted()['open-time']?.[0]).toEqual([{from:'2026-01-01',to:'2026-01-01'}])
})
it('opens the selected activity using the applied dates when filtering is supported',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'a',workDate:today(),hours:1,activity:'研发',voided:false}}],incomplete:false})))
 const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,activityDrilldownEnabled:true}})
 const button=await screen.findByRole('button',{name:'查看 研发 类型工时明细'})
 const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value
 await fireEvent.update(screen.getByLabelText('统计开始日期'),'2020-01-01');await fireEvent.click(button)
 expect(view.emitted()['open-time']?.[0]).toEqual([{from,to,activity:'研发'}])
})
it('does not show totals from incomplete or invalid source data',async()=>{vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.startsWith('/api/v1/my/work-items')?ok({items:[work('one','TODO')],incomplete:true}):ok({items:[{project,entry:{id:'a',workDate:today(),hours:-1,voided:false}}],incomplete:false})));render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:true,serverAggregation:true}});expect(await screen.findByText('工作项数据不完整，暂不显示统计。')).toBeVisible();expect(await screen.findByText('工时数据不完整或异常，暂不显示统计。')).toBeVisible();expect(screen.queryByTestId('metric-work-total')).not.toBeInTheDocument();expect(screen.queryByTestId('metric-time-total')).not.toBeInTheDocument()})
it('calculates assigned work across batches when the summary is truncated',async()=>{
 const fetcher=vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(path==='/api/v1/my/work-items/batches')return ok({items:[work('one','TODO')],incomplete:false,nextCursor:'next'})
  if(path.includes('/batches?cursor=next'))return ok({items:[work('two','DONE')],incomplete:false,nextCursor:null})
  if(path==='/api/v1/my/work-items/batches/validate')return ok({denied:[]})
  throw Error('unexpected '+path)
 });vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true,batchEnabled:true}})
 expect(await screen.findByTestId('metric-work-total')).toHaveTextContent('2');expect(screen.getByTestId('metric-work-done')).toHaveTextContent('1')
 expect(fetcher.mock.calls.some(call=>call[0]==='/api/v1/my/work-items/batches/validate')).toBe(true)
 await fireEvent.click(screen.getByRole('button',{name:'查看已完成工作项'}));expect(view.emitted('open-work')?.[0]).toEqual(['DONE',2])
 await fireEvent.click(screen.getByRole('button',{name:'查看个人任务'}));expect(view.emitted('open-work-type')?.[0]).toEqual(['TASK',2])
})
it('does not expose batch totals after project access is revoked',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(path==='/api/v1/my/work-items/batches')return ok({items:[work('one','TODO')],incomplete:false,nextCursor:null})
  if(path==='/api/v1/my/work-items/batches/validate')return ok({denied:[{tenant:'a',project:'p'}]})
  throw Error('unexpected '+path)
 }))
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true,batchEnabled:true}})
 expect(await screen.findByText('项目访问权限已变化，请刷新统计。')).toBeVisible();expect(screen.queryByTestId('metric-work-total')).not.toBeInTheDocument()
})
it('rejects repeated batch cursors instead of showing partial totals',async()=>{
 const fetcher=vi.fn(async(path:string)=>path==='/api/v1/my/work-items'?ok({items:[],incomplete:true}):ok({items:[],incomplete:false,nextCursor:'same'}))
 vi.stubGlobal('fetch',fetcher)
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true,batchEnabled:true}})
 expect(await screen.findByText('工作项数据不完整，暂不显示统计。')).toBeVisible();expect(screen.queryByTestId('metric-work-total')).not.toBeInTheDocument();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('does not present totals when work items repeat across batches',async()=>{
 const fetcher=vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(path==='/api/v1/my/work-items/batches')return ok({items:[work('one','TODO')],incomplete:false,nextCursor:'next'})
  if(path.includes('/batches?cursor=next'))return ok({items:[work('one','DONE')],incomplete:false,nextCursor:null})
  throw Error('unexpected '+path)
 });vi.stubGlobal('fetch',fetcher)
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true,batchEnabled:true}})
 expect(await screen.findByText('工作项数据已变化，请刷新统计。')).toBeVisible();expect(screen.queryByTestId('metric-work-total')).not.toBeInTheDocument()
})
it('requests only active records for metrics when the service supports status filtering',async()=>{
 const fetcher=vi.fn().mockResolvedValue(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,timeStatusFilterEnabled:true}})
 await screen.findByTestId('metric-time-total')
 expect(new URL(String(fetcher.mock.calls[0]![0]),'http://localhost').searchParams.get('status')).toBe('active')
})
it('rejects an inverted date range without issuing a request',async()=>{const fetcher=vi.fn().mockResolvedValue(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(1));await fireEvent.update(screen.getByLabelText('统计开始日期'),'2026-12-10');await fireEvent.update(screen.getByLabelText('统计结束日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'查询工时统计'}));expect(screen.getByText('开始日期不能晚于结束日期。')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1)})
it('does not show results returned for an old identity',async()=>{let finish!:(value:unknown)=>void;const old=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockReturnValueOnce(old).mockResolvedValueOnce(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalMetrics,{props:{accessToken:'old',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true}});await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(1));await view.rerender({accessToken:'new'});finish(ok({items:[work('secret','TODO')],incomplete:false}));await waitFor(()=>expect(screen.getByTestId('metric-work-total')).toHaveTextContent('0'));expect(screen.queryByText('secret')).not.toBeInTheDocument()})
it('keeps same-named projects from different organizations distinct',async()=>{const other={project:{tenantId:{value:'b'},localId:'p'},name:'项目甲'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'a',workDate:today(),hours:1,voided:false}},{project:other,entry:{id:'a',workDate:today(),hours:2,voided:false}}],incomplete:false})));render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});expect(await screen.findByText('项目甲 · a/p')).toBeVisible();expect(screen.getByText('项目甲 · b/p')).toBeVisible();expect(screen.getByTestId('metric-time-total')).toHaveTextContent('3 小时')})
it('drills into the selected project using the applied dates',async()=>{const other={project:{tenantId:{value:'b'},localId:'p'},name:'项目甲'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'a',workDate:today(),hours:1,voided:false}},{project:other,entry:{id:'a',workDate:today(),hours:2,voided:false}}],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,projectDrilldownEnabled:true}});await screen.findByTestId('metric-time-total');const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.update(screen.getByLabelText('统计开始日期'),'2020-01-01');await fireEvent.click(screen.getByRole('button',{name:'查看 项目甲 · b/p 工时明细'}));expect(view.emitted()['open-time']?.[0]).toEqual([{from,to,project:{tenant:'b',project:'p'}}])})
it('opens details for the applied range even if the date controls have since changed',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});await screen.findByTestId('metric-time-total');const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value;const to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.update(screen.getByLabelText('统计开始日期'),'2020-01-01');await fireEvent.click(screen.getByRole('button',{name:'查看工时明细'}));expect(view.emitted()['open-time']?.[0]).toEqual([{from,to}]);expect(screen.getByText(`当前结果：${from} — ${to}`)).toBeVisible()})

it('opens the corresponding current-work status from a metric',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[work('one','TODO'),work('two','DONE')],incomplete:false})));const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:true,timeEnabled:false,serverAggregation:true}});await screen.findByTestId('metric-work-total');await fireEvent.click(screen.getByRole('button',{name:'查看已完成工作项'}));expect(view.emitted()['open-work']?.[0]).toEqual(['DONE']);await fireEvent.click(screen.getByRole('button',{name:'查看全部工作项'}));expect(view.emitted()['open-work']?.[1]).toEqual(['all'])})

it('opens personal time for the selected work item and applied project',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project,entry:{id:'1',workItemId:{value:'i'},workDate:today(),hours:1,voided:false},workItemTitle:'接口开发'}],incomplete:false})));
 const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,projectDrilldownEnabled:true,workItemDrilldownEnabled:true}});
 const button=await screen.findByRole('button',{name:'查看 接口开发 的工时明细'});
 const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;
 await fireEvent.click(button);expect(view.emitted('open-time')?.[0]).toEqual([{from,to,project:{tenant:'a',project:'p'},workItemId:'i',workItemTitle:'接口开发'}]);
})

it('uses Beijing calendar dates for the default personal time range',async()=>{
 const now=vi.spyOn(Date,'now').mockReturnValue(Date.parse('2026-12-31T16:30:00Z'))
 try{const fetcher=vi.fn().mockResolvedValue(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true}});await screen.findByTestId('metric-time-total');expect(screen.getByLabelText('统计开始日期')).toHaveValue('2026-12-26');expect(screen.getByLabelText('统计结束日期')).toHaveValue('2027-01-01');const url=String(fetcher.mock.calls[0]![0]);expect(url).toContain('from=2026-12-26');expect(url).toContain('to=2027-01-01')}finally{now.mockRestore()}
})

it('refreshes the compact seven-day range after the Beijing date changes',async()=>{
 let now=Date.parse('2026-12-31T15:59:00Z');const clock=vi.spyOn(Date,'now').mockImplementation(()=>now)
 try{const fetcher=vi.fn().mockResolvedValue(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,compact:true}});await screen.findByRole('button',{name:'查看近七日工时'});expect(String(fetcher.mock.calls[0]![0])).toContain('to=2026-12-31');now=Date.parse('2026-12-31T16:01:00Z');document.dispatchEvent(new Event('visibilitychange'));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));await waitFor(()=>expect(screen.getByRole('button',{name:'查看近七日工时'})).toBeEnabled());expect(String(fetcher.mock.calls[1]![0])).toContain('from=2026-12-26');expect(String(fetcher.mock.calls[1]![0])).toContain('to=2027-01-01');await fireEvent.click(screen.getByRole('button',{name:'查看近七日工时'}));expect(view.emitted('open-time')?.[0]).toEqual([{from:'2026-12-26',to:'2027-01-01'}]);view.unmount()}finally{clock.mockRestore()}
})

it('does not let a previous-day time response overwrite the refreshed compact range',async()=>{
 let now=Date.parse('2026-12-31T15:59:00Z');const clock=vi.spyOn(Date,'now').mockImplementation(()=>now);let finish!:(value:unknown)=>void
 try{const older=new Promise(resolve=>{finish=resolve}),fetcher=vi.fn().mockReturnValueOnce(older).mockResolvedValueOnce(ok({items:[{project,entry:{id:'new',workDate:'2027-01-01',hours:3,voided:false}}],incomplete:false}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalMetrics,{props:{accessToken:'token',active:true,workEnabled:false,timeEnabled:true,compact:true}});now=Date.parse('2026-12-31T16:01:00Z');document.dispatchEvent(new Event('visibilitychange'));expect(await screen.findByText('3 小时')).toBeVisible();finish(ok({items:[{project,entry:{id:'old',workDate:'2026-12-31',hours:1,voided:false}}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByText('3 小时')).toBeVisible();expect(screen.queryByText('1 小时')).not.toBeInTheDocument();view.unmount()}finally{clock.mockRestore()}
})
