import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import WorkItemBulkPlan from '../src/components/WorkItemBulkPlan.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('distinguishes same-named members and submits the selected identity',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'local',subject:'alice-id',displayName:'李明'},{issuer:'local',subject:'bob-id',displayName:'李明'}],incomplete:false})).mockResolvedValueOnce(ok({id:{value:'a'},version:3,assigneeIssuer:null,assigneeSubject:null})).mockResolvedValueOnce(ok({id:{value:'a'},version:4}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}]}})
 await fireEvent.update(screen.getByLabelText('批量操作'),'ASSIGNEE');await fireEvent.click(screen.getByRole('button',{name:'查询成员'}))
 await fireEvent.click(await screen.findByRole('button',{name:/选择负责人 李明.*bob-id/}));expect(screen.getByText(/已选择：李明/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));await screen.findByText(/已更新/);expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toMatchObject({issuer:'local',subject:'bob-id'})
})
it('does not start a bulk update with a date outside the supported database range',async()=>{
 const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'},{id:'b',title:'任务二'}]}})
 await fireEvent.update(screen.getByLabelText('批量结束日期操作'),'SET');await fireEvent.update(screen.getByLabelText('批量计划结束'),'0999-01-01')
 expect(screen.getByRole('button',{name:'应用到已选 2 项'})).toBeDisabled();expect(fetcher).not.toHaveBeenCalled()
 await fireEvent.update(screen.getByLabelText('批量计划结束'),'1000-01-01');expect(screen.getByRole('button',{name:'应用到已选 2 项'})).toBeEnabled()
})
it('requests a list refresh when a batch write is uncertain and stops remaining items',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:3,plan:{title:'任务一',priority:'LOW',startDate:null,dueDate:null}})).mockRejectedValueOnce(new Error('network'));vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'},{id:'b',title:'任务二'}]}});await fireEvent.update(screen.getByLabelText('批量优先级'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 2 项'}));expect(await screen.findByText(/结果未确认/)).toBeVisible();expect(screen.getByText(/未执行/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2);expect(view.emitted('changed')).toHaveLength(1)
})
it('requests a list refresh after a version conflict even if nothing else changed',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:3,plan:{title:'任务一',priority:'LOW',startDate:null,dueDate:null}})).mockResolvedValueOnce({ok:false,status:409});vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}]}});await fireEvent.update(screen.getByLabelText('批量优先级'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/版本冲突/)).toBeVisible();expect(view.emitted('changed')).toHaveLength(1)
})
it('updates each selected priority without changing the existing plan and reports conflicts',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:3,plan:{title:'任务一',priority:'LOW',startDate:'2026-11-01',dueDate:'2026-11-30'}})).mockResolvedValueOnce(ok({id:'a'})).mockResolvedValueOnce(ok({version:4,plan:{title:'任务二',priority:'LOW',startDate:null,dueDate:null}})).mockResolvedValueOnce({ok:false,status:409});vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'},{id:'b',title:'任务二'}]}});await fireEvent.update(screen.getByLabelText('批量优先级'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 2 项'}));expect(await screen.findByText('任务一')).toBeVisible();expect(await screen.findByText(/版本冲突/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toEqual({expectedVersion:3,title:'任务一',priority:'HIGH',startDate:'2026-11-01',dueDate:'2026-11-30'})
})
it('updates only explicitly selected dates and skips items whose resulting range is invalid',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:1,plan:{title:'任务一',priority:'HIGH',startDate:'2026-11-01',dueDate:'2026-11-20'}})).mockResolvedValueOnce(ok({id:'a'})).mockResolvedValueOnce(ok({version:1,plan:{title:'任务二',priority:'LOW',startDate:'2026-11-25',dueDate:'2026-11-30'}}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'},{id:'b',title:'任务二'}]}});await fireEvent.update(screen.getByLabelText('批量结束日期操作'),'SET');await fireEvent.update(screen.getByLabelText('批量计划结束'),'2026-11-21');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 2 项'}));expect(await screen.findByText(/结束日期早于开始日期/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toEqual({expectedVersion:1,title:'任务一',priority:'HIGH',startDate:'2026-11-01',dueDate:'2026-11-21'});expect(fetcher).toHaveBeenCalledTimes(3)
})
it('assigns selected work items to a project member using current versions',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'company',subject:'alice'}],incomplete:false})).mockResolvedValueOnce(ok({id:{value:'a'},version:3,assigneeIssuer:null,assigneeSubject:null})).mockResolvedValueOnce(ok({id:{value:'a'},version:4}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}]}});await fireEvent.update(screen.getByLabelText('批量操作'),'ASSIGNEE');await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择负责人 alice'}));await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toEqual({expectedVersion:3,issuer:'company',subject:'alice'})
})
it('transitions selected work items using the current version and a reason when blocking',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:3,status:'IN_PROGRESS',type:'TASK'})).mockResolvedValueOnce(ok({version:4,status:'BLOCKED'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}]}});await fireEvent.update(screen.getByLabelText('批量操作'),'STATUS');await fireEvent.update(screen.getByLabelText('批量目标状态'),'BLOCKED');await fireEvent.update(screen.getByLabelText('批量状态说明'),'依赖未就绪');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(fetcher.mock.calls[1]![0]).toContain('/a/status');expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({expectedVersion:3,status:'BLOCKED',reason:'依赖未就绪'})
})
it('sets the iteration using the current item, link and iteration revisions',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{id:'it1',name:'迭代一',status:'ACTIVE',revision:5}],nextCursor:null})).mockResolvedValueOnce(ok({version:3})).mockResolvedValueOnce(ok({revision:2,targetId:null})).mockResolvedValueOnce(ok({revision:3,targetId:'it1'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}],iterationEnabled:true}});await fireEvent.update(screen.getByLabelText('批量操作'),'ITERATION');await fireEvent.click(screen.getByRole('button',{name:'加载迭代'}));await screen.findByRole('option',{name:'迭代一'});await fireEvent.update(screen.getByLabelText('批量选择迭代'),'it1');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[3]![1].body as string)).toMatchObject({expectedItemRevision:3,expectedLinkRevision:2,targetId:'it1',targetRevision:5})
})

it('finds a later local member and assigns multiple items',async()=>{
 const first={issuer:'local',subject:'one',displayName:'小王'},later={issuer:'local',subject:'two',displayName:'小李'}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[first],incomplete:true})).mockResolvedValueOnce(ok({members:[first,later],nextCursor:null})).mockResolvedValueOnce(ok({version:3,assigneeIssuer:null,assigneeSubject:null})).mockResolvedValueOnce(ok({version:4})).mockResolvedValueOnce(ok({version:7,assigneeIssuer:null,assigneeSubject:null})).mockResolvedValueOnce(ok({version:8}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'},{id:'b',title:'任务二'}]}});await fireEvent.update(screen.getByLabelText('批量操作'),'ASSIGNEE');await fireEvent.update(screen.getByLabelText('批量负责人搜索'),'小');await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择负责人 小李'}));await fireEvent.click(screen.getByRole('button',{name:'应用到已选 2 项'}));await waitFor(()=>expect(screen.getAllByText(/已更新/)).toHaveLength(2));expect(JSON.parse(fetcher.mock.calls[3]![1].body as string)).toMatchObject({subject:'two',expectedVersion:3});expect(JSON.parse(fetcher.mock.calls[5]![1].body as string)).toMatchObject({subject:'two',expectedVersion:7})
})

it('reports revoked project access while fetching more members',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'local',subject:'one',displayName:'小王'}],incomplete:true})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemBulkPlan,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'任务一'}]}});await fireEvent.update(screen.getByLabelText('批量操作'),'ASSIGNEE');await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地成员'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(fetcher).toHaveBeenCalledTimes(2)
})
