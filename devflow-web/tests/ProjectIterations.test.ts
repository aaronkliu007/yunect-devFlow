import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectIterations from '../src/components/ProjectIterations.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
it('refreshes iterations when returning to the page',async()=>{
 const row={id:'i1',name:'旧迭代',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{...row,name:'新迭代',revision:2}],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true}});await screen.findByText('旧迭代');await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByText('新迭代')).toBeVisible();expect(screen.queryByText('旧迭代')).toBeNull()
})
it('retains an iteration draft until it is cancelled before refreshing',async()=>{
 const row={id:'i1',name:'旧迭代',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{...row,name:'新迭代',revision:2}],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true}});await screen.findByText('旧迭代');await fireEvent.click(screen.getByRole('button',{name:'编辑旧迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'草稿');await view.rerender({active:false});await view.rerender({active:true});expect(screen.getByDisplayValue('草稿')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1);await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(await screen.findByText('新迭代')).toBeVisible()
})
it('recovers an uncertain iteration creation for the same local account',async()=>{
 const token='a'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}));let firstBody='',failed=false;const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(init?.method==='POST'){if(!failed){failed=true;firstBody=String(init.body);throw new Error('offline')}expect(String(init.body)).toBe(firstBody);return ok({})}return ok({items:[],nextCursor:null})});vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection,active:true};const view=render(ProjectIterations,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'恢复迭代');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-12-14');await fireEvent.click(screen.getByRole('button',{name:'保存迭代'}));await screen.findByRole('button',{name:'重试保存'});view.unmount();render(ProjectIterations,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复待确认迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复待确认迭代'}));expect(await screen.findByDisplayValue('恢复迭代')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));expect(await screen.findByText('迭代已保存。')).toBeVisible()
})
it('shows business numbers on linked requirements, tasks and defects',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.includes('/requirements/public-numbers'))return ok({r:123});if(url.includes('/work-items/public-numbers'))return ok({t:456,b:123456});if(url.includes('/requirements/by-iteration/'))return ok({items:[{id:'r',title:'同名事项',version:1}],nextCursor:null});if(url.includes('/work-items/by-iteration/'))return url.includes('/summary')?ok({items:[]}):ok({items:[{id:'t',title:'同名事项',type:'TASK',status:'TODO'},{id:'b',title:'同名事项',type:'DEFECT',status:'TODO'}],nextCursor:null});return ok({items:[row],nextCursor:null})}));render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,workItemReferencesEnabled:true,publicNumberEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));expect(await screen.findByText('REQ-00123')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看迭代一关联工作项'}));expect(await screen.findByText('TASK-00456')).toBeVisible();expect(screen.getByText('BUG-123456')).toBeVisible()
})
it('clears iteration data when linked object number access is revoked',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/public-numbers')?{ok:false,status:403}:url.includes('/requirements/by-iteration/')?ok({items:[{id:'r',title:'敏感需求',version:1}],nextCursor:null}):ok({items:[row],nextCursor:null})));const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,publicNumberEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403,'']));expect(screen.queryByText('敏感需求')).not.toBeInTheDocument();expect(screen.queryByText('迭代一')).not.toBeInTheDocument()
})
it('flags unfinished iterations past the planned end date',async()=>{
 const rows=[{id:'a',name:'未结束迭代',startDate:'1999-12-01',endDate:'2000-01-01',status:'ACTIVE',revision:1},{id:'b',name:'完成迭代',startDate:'1999-12-01',endDate:'2000-01-01',status:'COMPLETED',revision:1}];vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:rows,nextCursor:null})))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true}});await screen.findByText('未结束迭代');expect(screen.getAllByText('已过计划结束',{selector:'span'})).toHaveLength(1)
})
it('creates an iteration with dates and shows it in the list',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(row)).mockResolvedValueOnce(ok({items:[row],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}))
 await fireEvent.update(screen.getByLabelText('迭代名称'),'迭代一');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-12-14')
 await fireEvent.click(screen.getByRole('button',{name:'保存迭代'}))
 expect(await screen.findByText('迭代一')).toBeVisible();expect(fetcher.mock.calls[1]![1].method).toBe('POST')
})
it('does not show editing actions without management permission',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}],nextCursor:null})))
 render(ProjectIterations,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW']},active:true}})
 await screen.findByText('迭代一');expect(screen.queryByRole('button',{name:'新建迭代'})).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'开始迭代一'})).not.toBeInTheDocument()
})
it('clears data and preserves a draft for copying on access denial',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403})
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'草稿');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-12-14');await fireEvent.click(screen.getByRole('button',{name:'保存迭代'}))
 await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));const event=view.emitted('access-denied')![0] as [number,string];expect(event[0]).toBe(403);expect(event[1]).toContain('草稿')
})
it('retries an uncertain creation with the same identifier and payload',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok(row)).mockResolvedValueOnce(ok({items:[row],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'迭代一');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-12-14');await fireEvent.click(screen.getByRole('button',{name:'保存迭代'}))
 await fireEvent.click(await screen.findByRole('button',{name:'重试保存'}));await screen.findByText('迭代一')
 expect(fetcher.mock.calls[1]![1].body).toBe(fetcher.mock.calls[2]![1].body)
})
it('confirms a transition and refreshes the project iteration list',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({...row,status:'ACTIVE',revision:2})).mockResolvedValueOnce(ok({items:[{...row,status:'ACTIVE',revision:2}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'开始迭代一'}));await fireEvent.click(screen.getByRole('button',{name:'确认'}));expect(await screen.findByText('进行中')).toBeVisible()
 expect(JSON.parse(fetcher.mock.calls[1]![1].body).target).toBe('ACTIVE')
})
it('shows the operation and dates in the iteration history',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 const event={requestId:'r1',action:'CREATED',...row,actorSubject:'张三',occurredAt:'2026-11-20T08:00:00Z'}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[event],nextCursor:null})))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一历史'}))
 expect(await screen.findByText(/创建 · 迭代一 · 计划中 · 2026-12-01 至 2026-12-14 · 张三/)).toBeVisible()
})
it('opens a requirement linked to the iteration',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})))
 const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'客户登记'}));expect((view.emitted('open-requirement')?.[0] as unknown[])?.[0]).toMatchObject({id:'r1',version:2})
})
it('opens a work item linked to the iteration',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'开发接口',type:'TASK',status:'TODO'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'TODO',count:1}]})))
 const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开发接口'}));expect((view.emitted('open-work-item')?.[0] as unknown[])?.[0]).toBe('w1')
})
it('shows current work item counts by type and status',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'IN_PROGRESS',count:3},{type:'DEFECT',status:'BLOCKED',count:2}]})))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));expect(await screen.findByText('任务 · 进行中')).toBeVisible();expect(screen.getByText('缺陷 · 已阻塞')).toBeVisible();expect(screen.getByText('3')).toBeVisible();expect(screen.getByText('2')).toBeVisible()
})

it('shows requirement counts for the whole iteration when supported',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:'r1'})).mockResolvedValueOnce(ok({PLANNED:3,STALE:1})))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));expect(await screen.findByText('规划中')).toBeVisible();expect(screen.getByText('需重新验收')).toBeVisible();expect(screen.getByText('3')).toBeVisible()
})

it('keeps the requirement list usable when the summary is unavailable',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})).mockRejectedValueOnce(new Error('network')))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));expect(await screen.findByText('需求状态统计暂不可用。')).toBeVisible();expect(screen.getByRole('button',{name:'客户登记'})).toBeVisible()
})
it('clears iteration details if summary access is denied',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}))
 const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('客户登记')).not.toBeInTheDocument()
})

it('does not display malformed summary counts as reliable data',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})).mockResolvedValueOnce(ok({PLANNED:-1})))
 render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));expect(await screen.findByText('需求状态统计暂不可用。')).toBeVisible();expect(screen.queryByText('-1')).not.toBeInTheDocument()
})

it('ignores an old summary after leaving and returning to iterations',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1}
 let resolveOld!:(value:unknown)=>void;const old=new Promise(resolve=>resolveOld=resolve)
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'old',title:'旧需求',version:1}],nextCursor:null})).mockReturnValueOnce(old).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'new',title:'当前需求',version:1}],nextCursor:null})).mockResolvedValueOnce(ok({PLANNED:1}))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));await view.rerender({active:false});await view.rerender({active:true});const button=await screen.findByRole('button',{name:'查看迭代一关联需求'});expect(button).toBeEnabled();await fireEvent.click(button);expect(await screen.findByText('当前需求')).toBeVisible();resolveOld(ok({PLANNED:9}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧需求')).not.toBeInTheDocument();expect(screen.queryByText('9')).not.toBeInTheDocument()
})

it('does not emit an access denial from an inactive request after returning',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};let resolveOld!:(value:unknown)=>void;const old=new Promise(resolve=>resolveOld=resolve)
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'old',title:'旧需求',version:1}],nextCursor:null})).mockReturnValueOnce(old).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'new',title:'当前需求',version:1}],nextCursor:null})).mockResolvedValueOnce(ok({PLANNED:1}))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));await view.rerender({active:false});await view.rerender({active:true});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await screen.findByText('当前需求');resolveOld({ok:false,status:403});await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('access-denied')).toBeUndefined();expect(screen.getByText('当前需求')).toBeVisible();expect(screen.queryByRole('alert')).not.toBeInTheDocument()
})

it('preserves an uncertain iteration creation when the page is left',async()=>{
 const row={id:'i1',name:'新迭代',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};let resolveOld!:(value:unknown)=>void;const old=new Promise(resolve=>resolveOld=resolve)
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockReturnValueOnce(old).mockResolvedValueOnce(ok(row)).mockResolvedValueOnce(ok({items:[row],nextCursor:null}));vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'新迭代');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-12-14');await fireEvent.click(screen.getByRole('button',{name:'保存迭代'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));await view.rerender({active:false});await view.rerender({active:true});expect(screen.getByLabelText('迭代名称')).toHaveValue('新迭代');await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));expect(await screen.findByText('新迭代')).toBeVisible();expect(fetcher.mock.calls[1]![1].body).toBe(fetcher.mock.calls[2]![1].body);resolveOld(ok(row));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByText('新迭代')).toBeVisible()
})

it('keeps work items usable and retries their summary independently',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'开发接口',type:'TASK',status:'TODO'}],nextCursor:'w1'})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'TODO',count:5}]}));vi.stubGlobal('fetch',fetcher);render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));expect(await screen.findByRole('button',{name:'开发接口'})).toBeVisible();expect(await screen.findByText('工作项统计暂不可用。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试工作项统计'}));expect(await screen.findByText('5')).toBeVisible();expect(screen.getAllByText('任务 · 待处理').length).toBeGreaterThan(0);expect(screen.getByRole('button',{name:'开发接口'})).toBeVisible();expect(fetcher.mock.calls[3]![0]).toContain('/work-items/by-iteration/i1/summary')
})
it('allows retrying requirement summary without replacing the loaded list',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({PLANNED:2}));vi.stubGlobal('fetch',fetcher);render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'重试需求统计'}));expect(await screen.findByText('规划中')).toBeVisible();expect(screen.getByRole('button',{name:'客户登记'})).toBeVisible();expect(fetcher.mock.calls[3]![0]).toContain('/requirements/by-iteration/i1/summary')
})

it('discards invalid work item counts and permits a clean retry',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'开发接口',type:'TASK',status:'TODO'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'TODO',count:-3}]})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'TODO',count:1}]})));render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));expect(await screen.findByText('工作项统计暂不可用。')).toBeVisible();expect(screen.queryByText('-3')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'重试工作项统计'}));expect(await screen.findByText('1')).toBeVisible()
})
it('clears the work item list if a summary retry loses permission',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'开发接口',type:'TASK',status:'TODO'}],nextCursor:null})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ok:false,status:403}));const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'重试工作项统计'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('开发接口')).not.toBeInTheDocument()
})

it.each(['work','requirement'] as const)('shows %s list while summary remains pending',async(kind)=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};let resolveSummary!:(value:unknown)=>void;const pending=new Promise(resolve=>resolveSummary=resolve);const item=kind==='work'?{id:'w1',title:'接口开发',type:'TASK',status:'TODO'}:{id:'r1',title:'客户需求',version:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockReturnValueOnce(pending));render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:`查看迭代一关联${kind==='work'?'工作项':'需求'}`}));const button=await screen.findByRole('button',{name:kind==='work'?'接口开发':'客户需求'});expect(button).toBeEnabled();expect(screen.getByText('正在加载统计…')).toBeVisible();resolveSummary(ok(kind==='work'?{items:[{type:'TASK',status:'TODO',count:1}]}:{PLANNED:1}));await waitFor(()=>expect(screen.queryByText('正在加载统计…')).not.toBeInTheDocument())
})

it('ignores a delayed summary after selecting another iteration',async()=>{
 const make=(id:string,name:string)=>({id,name,startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1});let resolveOld!:(value:unknown)=>void;const old=new Promise(resolve=>resolveOld=resolve);const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[make('i1','迭代一'),make('i2','迭代二')],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'旧工作',type:'TASK',status:'TODO'}],nextCursor:null})).mockReturnValueOnce(old).mockResolvedValueOnce(ok({items:[{id:'w2',title:'新工作',type:'TASK',status:'TODO'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'TODO',count:2}]}));vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await screen.findByText('旧工作');await fireEvent.click(screen.getByRole('button',{name:'查看迭代二关联工作项'}));expect(await screen.findByText('新工作')).toBeVisible();expect(await screen.findByText('2')).toBeVisible();resolveOld({ok:false,status:403});await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('access-denied')).toBeUndefined();expect(screen.getByText('新工作')).toBeVisible();expect(screen.queryByText('旧工作')).not.toBeInTheDocument()
})

it('does not restore a delayed page after the summary detects revoked access',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};let resolveSummary!:(value:unknown)=>void,resolvePage!:(value:unknown)=>void;const summary=new Promise(resolve=>resolveSummary=resolve),page=new Promise(resolve=>resolvePage=resolve);const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'已有工作',type:'TASK',status:'TODO'}],nextCursor:'w1'})).mockReturnValueOnce(summary).mockReturnValueOnce(page);vi.stubGlobal('fetch',fetcher);const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await screen.findByText('已有工作');await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));resolveSummary({ok:false,status:403});await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));resolvePage(ok({items:[{id:'w2',title:'已撤权工作',type:'TASK',status:'TODO'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('已有工作')).not.toBeInTheDocument();expect(screen.queryByText('已撤权工作')).not.toBeInTheDocument()
})

it('opens the matching iteration work item filter from a status count',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'接口开发',type:'TASK',status:'IN_PROGRESS'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{type:'TASK',status:'IN_PROGRESS',count:3}]})));const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,workItemReferencesEnabled:true,workItemFilterEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一进行中任务'}));expect(view.emitted('open-work-filter')?.[0]).toEqual([{id:'i1',name:'迭代一'},'TASK','IN_PROGRESS'])
})

it('opens a matching iteration requirement filter for a status count',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'客户登记',version:2}],nextCursor:null})).mockResolvedValueOnce(ok({STALE:2,UNKNOWN:1})));const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true,requirementFilterEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一需重新验收需求'}));expect(view.emitted('open-requirement-filter')?.[0]).toEqual([{id:'i1',name:'迭代一'},'STALE']);expect(screen.queryByRole('button',{name:'查看迭代一状态异常需求'})).not.toBeInTheDocument()
})

it('enables unknown status drilldown only when supported',async()=>{
 const row={id:'i1',name:'迭代一',startDate:'2026-12-01',endDate:'2026-12-14',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({UNKNOWN:1})));const view=render(ProjectIterations,{props:{accessToken:'token',selection,active:true,requirementReferencesEnabled:true,requirementSummaryEnabled:true,requirementFilterEnabled:true,requirementUnknownFilterEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一状态异常需求'}));expect(view.emitted('open-requirement-filter')?.[0]).toEqual([{id:'i1',name:'迭代一'},'UNKNOWN'])
})
