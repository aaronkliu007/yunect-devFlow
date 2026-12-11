import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import WeeklyReport from '../src/components/WeeklyReport.vue'
afterEach(()=>vi.unstubAllGlobals())
it('resolves a saved local report owner to a readable name',async()=>{
 const id='aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/policy')?ok({policy:{required:true,ownerIssuer:'https://devflow.local.invalid',ownerSubject:id,version:1}}):url.endsWith('/members/local-names')?ok({[id]:'李明'}):ok({report:null,snapshot:null})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,initialWeek:'2026-11-16'}})
 expect(await screen.findByText(/周报负责人：李明/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'设置'}));expect(screen.getByText('负责人：李明')).toBeVisible()
})
it('distinguishes members with the same name when selecting a report owner',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,init?:RequestInit)=>url.includes('/members/choices?')?ok({members:[{issuer:'local',subject:'alice-id',displayName:'李明'},{issuer:'local',subject:'bob-id',displayName:'李明'}],incomplete:false}):init?.method==='PUT'?ok({required:true,ownerIssuer:'local',ownerSubject:'bob-id',version:1}):url.endsWith('/policy')?ok({policy:null}):ok({report:null,snapshot:null}));vi.stubGlobal('fetch',fetcher)
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,initialWeek:'2026-11-16'}})
 await screen.findByText('本周期尚无正式快照。');await fireEvent.click(screen.getByRole('button',{name:'设置'}));await fireEvent.update(screen.getByLabelText('搜索周报负责人'),'李明');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:/李明.*bob-id/}))
 expect(screen.getByText(/负责人：李明/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'保存策略'}));await waitFor(()=>expect(fetcher.mock.calls.some(([,init])=>init?.method==='PUT'&&JSON.parse(String(init.body)).ownerSubject==='bob-id')).toBe(true))
})
it('shows frozen data and saves a responsible member draft',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const report={id:'r',state:'DRAFT',version:1,summary:'',risks:'',snapshotId:'s'}
 const fetcher=vi.fn(async(_url:string,init?:RequestInit)=>{if(init?.method==='PUT')return ok({...report,version:2,summary:'本周完成'});return ok({snapshot:{capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',scheduledAt:'2026-11-22T23:50:00Z',captureDelaySeconds:600,metrics:[{type:'TASK',status:'TODO',count:2}]},report})});vi.stubGlobal('fetch',fetcher)
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}})
 await screen.findByText('待处理任务');expect(screen.getByRole('columnheader',{name:'工作项状态（采集时）'})).toBeVisible();expect(screen.getByText(/耗时及延迟：600 秒/)).toBeVisible();await fireEvent.update(screen.getByLabelText('本周工作'),'本周完成');await fireEvent.click(screen.getByRole('button',{name:'保存草稿'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url,init])=>init?.method==='PUT' && url.includes('/weekly-reports/'))).toBe(true))
})
it('shows project policy to managers without exposing another person report',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/policy')?ok({policy:{required:true,ownerIssuer:'iss',ownerSubject:'lead',version:1}}):({ok:false,status:403})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,initialWeek:'2026-11-16'}})
 expect(await screen.findByText(/周报负责人：lead/)).toBeVisible();expect(await screen.findByText('当前账号不是本项目周报负责人，或已无权访问。')).toBeVisible()
})
it('hides snapshot and keeps unsaved text for copying after write permission is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const report={id:'r',state:'DRAFT',version:1,summary:'',risks:'',snapshotId:'s'}
 vi.stubGlobal('fetch',vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='PUT'?({ok:false,status:403}):ok({snapshot:{capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',metrics:[{type:'TASK',status:'TODO',count:2}]},report})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}})
 await screen.findByText('待处理任务');await fireEvent.update(screen.getByLabelText('本周工作'),'尚未保存');await fireEvent.click(screen.getByRole('button',{name:'保存草稿'}));expect((await screen.findByLabelText('未保存的周报内容') as HTMLTextAreaElement).value).toContain('尚未保存');expect(screen.queryByText('待处理任务')).not.toBeInTheDocument()
})
it('allows a project manager to read another owner report without edit controls',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const report={id:'r',state:'DRAFT',version:1,summary:'项目进展',risks:'',snapshotId:'s'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/policy')?ok({policy:{required:true,ownerIssuer:'iss',ownerSubject:'lead',version:1}}):url.endsWith('/management')?ok({report,snapshot:{capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',metrics:[]}}):({ok:false,status:403})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,initialWeek:'2026-11-16'}})
 expect(await screen.findByLabelText('本周工作')).toHaveValue('项目进展');expect(screen.getByLabelText('本周工作')).toBeDisabled();expect(screen.queryByRole('button',{name:'提交周报'})).not.toBeInTheDocument()
})
it('lets managers inspect snapshot attempts for the selected week',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/policy')?ok({policy:{required:true,ownerIssuer:'iss',ownerSubject:'lead',version:1}}):url.endsWith('/attempts?limit=50')?ok({items:[{id:'a',kind:'CAPTURE',at:'2026-11-23T00:00:00Z',outcome:'DENIED',actorSubject:'bot'}],next:null}):url.endsWith('/management')?ok({report:null,snapshot:null}):({ok:false,status:403})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true,initialWeek:'2026-11-16'}});await screen.findByText('本周期尚无正式快照。');await fireEvent.click(screen.getByRole('button',{name:'查看运行记录'}));expect(await screen.findByText('权限不足')).toBeVisible();expect(screen.getByText('快照采集')).toBeVisible()
})
it('shows unavailable test metrics without inventing zero counts',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/actions')?ok([]):ok({report:null,snapshot:{capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',metrics:[],quality:{availability:'UNAVAILABLE',counts:{}}}})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}});expect(await screen.findByText('测试执行数据暂不可用。')).toBeVisible();expect(screen.queryByText('通过 0')).not.toBeInTheDocument()
})
it('renders frozen test execution counts including repeated runs',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/actions')?ok([]):ok({report:null,snapshot:{capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',metrics:[],quality:{availability:'READY',counts:{PASS:3,FAIL:1,BLOCKED:0,SKIPPED:0,UNKNOWN:0}}}})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}});expect(await screen.findByRole('heading',{name:'本周期测试执行次数'})).toBeVisible();expect(screen.getByText('包含重复执行，按项目业务时区统计。')).toBeVisible();expect(screen.getByRole('cell',{name:'3'})).toBeVisible()
})
it('uses the business-zone period supplied by the server',async()=>{
 const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{report:null,snapshot:null}})}));vi.stubGlobal('fetch',fetcher)
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true}})
 await screen.findByText('本周期尚无正式快照。')
 expect(screen.getByLabelText('周报周期开始日期')).toHaveValue('2026-11-16')
 expect(fetcher.mock.calls.some(([url])=>url.endsWith('/weekly-reports/2026-11-16'))).toBe(true)
})
it('opens a selected history period',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/history?')?ok({items:[{week:'2026-11-09',state:'SUBMITTED',capturedAt:'2026-11-16T00:00:00Z'}],next:null}):ok({report:null,snapshot:null})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}})
 await screen.findByText('本周期尚无正式快照。');await fireEvent.click(screen.getByRole('button',{name:'历史周报'}));await fireEvent.click(await screen.findByRole('button',{name:'2026-11-09'}))
 await waitFor(()=>expect(screen.getByLabelText('周报周期开始日期')).toHaveValue('2026-11-09'))
})

it('compares frozen snapshots and does not invent unavailable test data',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const current={capturedAt:'2026-11-23T00:00:00Z',timezone:'Asia/Shanghai',metrics:[{type:'TASK',status:'TODO',count:3}],quality:{availability:'READY',counts:{PASS:4}}}
 const prior={capturedAt:'2026-11-16T00:00:00Z',timezone:'Asia/Shanghai',metrics:[{type:'TASK',status:'TODO',count:5}],quality:{availability:'UNAVAILABLE',counts:{}}}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/history?')?ok({items:[{week:'2026-11-09',state:'SUBMITTED',capturedAt:prior.capturedAt}],next:null}):ok({report:null,snapshot:url.endsWith('/2026-11-09')?prior:current})))
 render(WeeklyReport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true,initialWeek:'2026-11-16'}})
 await screen.findByText('待处理任务');await fireEvent.click(screen.getByRole('button',{name:'历史周报'}));await fireEvent.click(await screen.findByRole('button',{name:'对比 2026-11-09'}))
 expect(await screen.findByText('-2')).toBeVisible();expect(screen.getByText('测试执行数据未启用或不完整，无法对比。')).toBeVisible()
})
