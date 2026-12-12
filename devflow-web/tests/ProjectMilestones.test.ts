import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectMilestones from '../src/components/ProjectMilestones.vue'
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})
it('uses the Beijing date for overdue milestone filtering',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(Date.parse('2026-12-12T16:00:00Z'))
 const row={id:'m',name:'验收里程碑',plannedDate:'2026-12-12',status:'PLANNED',revision:1},ok={ok:true,json:async()=>({success:true,result:{items:[row],nextDate:null,nextId:null}})}
 const fetcher=vi.fn().mockResolvedValue(ok);vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,serverFilterEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}})
 await screen.findByText('验收里程碑');expect(screen.getByText('已逾期',{selector:'span'})).toHaveAttribute('title','按北京时间判断');await fireEvent.update(screen.getByLabelText('里程碑筛选'),'overdue')
 await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('asOf=2026-12-13'))).toBe(true))
})
it('offers to refresh a paged overdue filter after the Beijing date changes',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(Date.parse('2026-12-12T15:59:00Z'))
 const row={id:'m',name:'待刷新里程碑',plannedDate:'2026-12-01',status:'PLANNED',revision:1},ok={ok:true,json:async()=>({success:true,result:{items:[row],nextDate:null,nextId:null}})}
 const fetcher=vi.fn().mockResolvedValue(ok);vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,serverFilterEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}})
 await screen.findByText('待刷新里程碑');await fireEvent.update(screen.getByLabelText('里程碑筛选'),'overdue');await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('asOf=2026-12-12'))).toBe(true))
 clock.mockReturnValue(Date.parse('2026-12-12T16:00:00Z'));document.dispatchEvent(new Event('visibilitychange'));await fireEvent.click(await screen.findByRole('button',{name:'刷新逾期里程碑'}))
 await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('asOf=2026-12-13'))).toBe(true));await waitFor(()=>expect(screen.queryByRole('button',{name:'刷新逾期里程碑'})).not.toBeInTheDocument())
})
it('ignores a late milestone list response after leaving and returning',async()=>{
 let finish!:(value:unknown)=>void;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok([{id:'m',name:'当前结果',plannedDate:'2026-12-01',status:'PLANNED',revision:1}]))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}})
 await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(1));await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByText('当前结果')).toBeVisible();finish(ok([{id:'old',name:'过期结果',plannedDate:'2026-12-01',status:'PLANNED',revision:1}]));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('过期结果')).toBeNull()
})
it('returns to the applied milestone search without applying the edited search text',async()=>{
 const row={id:'m',name:'上线验收',plannedDate:'2026-12-01',status:'PLANNED',revision:1},ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,nextDate:null,nextId:null}})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce(ok([row])).mockResolvedValueOnce(ok([{...row,name:'更新的验收'}]));vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,serverFilterEnabled:true,searchEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}})
 await screen.findByText('上线验收');await fireEvent.update(screen.getByLabelText('搜索里程碑'),'验收');await fireEvent.click(screen.getByRole('button',{name:'搜索里程碑'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));await fireEvent.update(screen.getByLabelText('搜索里程碑'),'尚未搜索')
 await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByText('更新的验收')).toBeVisible();expect(screen.getByDisplayValue('尚未搜索')).toBeVisible();expect(decodeURIComponent(fetcher.mock.calls[2]![0] as string)).toContain('keyword=验收')
})
it('preserves a milestone draft across navigation and refreshes after it is cancelled',async()=>{
 const row={id:'m1',name:'旧里程碑',plannedDate:'2026-12-01',status:'PLANNED',revision:1},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce(ok([{...row,name:'新里程碑',revision:2}]))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}})
 await screen.findByText('旧里程碑');await fireEvent.click(screen.getByRole('button',{name:'编辑里程碑 旧里程碑'}));await fireEvent.update(screen.getByLabelText('里程碑名称'),'未保存草稿')
 await view.rerender({active:false});await view.rerender({active:true});expect(screen.getByDisplayValue('未保存草稿')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1)
 await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(await screen.findByText('新里程碑')).toBeVisible()
})
it('keeps the same request pending when a milestone save finishes off page',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void
 const fetcher=vi.fn().mockResolvedValueOnce(ok([])).mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok([{id:'m',name:'新里程碑',plannedDate:'2026-12-01',status:'PLANNED',revision:1}]))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}})
 await screen.findByText('暂无里程碑。');await fireEvent.click(screen.getByRole('button',{name:'新建里程碑'}));await fireEvent.update(screen.getByLabelText('里程碑名称'),'新里程碑');await fireEvent.update(screen.getByLabelText('里程碑计划日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'保存'}))
 await view.rerender({active:false});expect(screen.getByDisplayValue('新里程碑')).toBeVisible();finish(ok({id:'m'}));await waitFor(()=>expect(screen.queryByLabelText('里程碑名称')).toBeNull());await view.rerender({active:true});expect(await screen.findByText('新里程碑')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('labels the time scale and tells users when the roadmap is incomplete',async()=>{
 const items=[{id:'a',name:'启动',plannedDate:'2026-12-01',status:'PLANNED',revision:1},{id:'b',name:'交付',plannedDate:'2026-12-11',status:'PLANNED',revision:1}];vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,nextDate:'2026-12-11',nextId:'b'}})}));
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('启动');await fireEvent.click(screen.getByRole('button',{name:'路线图'}));expect(screen.getByLabelText('路线图时间刻度')).toHaveTextContent('2026-12-01');expect(screen.getByText('路线图仅包含已加载的里程碑。')).toBeVisible();
})
it('shows linked versions on the roadmap and spaces dates proportionally',async()=>{
 const items=[{id:'a',name:'准备',plannedDate:'2026-12-01',status:'DONE',revision:1},{id:'b',name:'评审',plannedDate:'2026-12-02',status:'PLANNED',revision:1},{id:'c',name:'上线',plannedDate:'2026-12-12',status:'PLANNED',revision:1}];const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/version-summaries')?ok([{milestoneId:'a',versionId:null,versionName:null},{milestoneId:'b',versionId:'v',versionName:'v1.0'},{milestoneId:'c',versionId:null,versionName:null}]):ok(items)))
 render(ProjectMilestones,{props:{accessToken:'token',active:true,versionLinkEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('准备');await fireEvent.click(screen.getByRole('button',{name:'路线图'}));expect(await screen.findByText('v1.0')).toBeVisible();const nodes=screen.getByRole('region',{name:'里程碑路线图'}).querySelectorAll('li');expect(parseFloat(nodes[2]!.style.left)-parseFloat(nodes[1]!.style.left)).toBeGreaterThan(parseFloat(nodes[1]!.style.left)-parseFloat(nodes[0]!.style.left))
})
it('offers a horizontal roadmap with version actions for loaded milestones',async()=>{
 const items=[{id:'a',name:'需求评审',plannedDate:'2026-12-01',status:'DONE',revision:1},{id:'b',name:'版本发布',plannedDate:'2026-12-20',status:'PLANNED',revision:1}];vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:items})}))
 render(ProjectMilestones,{props:{accessToken:'token',active:true,versionLinkEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('需求评审');await fireEvent.click(screen.getByRole('button',{name:'路线图'}));expect(screen.getByRole('region',{name:'里程碑路线图'})).toBeVisible();expect(screen.getByRole('button',{name:'关联版本 版本发布'})).toBeVisible()
})
it('searches milestone names on the server and preserves the query for later pages',async()=>{
 const a={id:'a',name:'准备验收',plannedDate:'2026-12-01',status:'PLANNED',revision:1},b={id:'b',name:'最终验收',plannedDate:'2026-12-02',status:'PLANNED',revision:1};const response=(items:unknown[],nextDate:string|null,nextId:string|null)=>({ok:true,json:async()=>({success:true,result:{items,nextDate,nextId}})});const fetcher=vi.fn().mockResolvedValueOnce(response([a],null,null)).mockResolvedValueOnce(response([a],'2026-12-01','a')).mockResolvedValueOnce(response([b],null,null));vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,serverFilterEnabled:true,searchEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('准备验收');await fireEvent.update(screen.getByLabelText('搜索里程碑'),'验收');await fireEvent.click(screen.getByRole('button',{name:'搜索里程碑'}));await screen.findByRole('button',{name:'加载更多里程碑'});await fireEvent.click(screen.getByRole('button',{name:'加载更多里程碑'}));expect(await screen.findByText('最终验收')).toBeVisible();expect(decodeURIComponent(fetcher.mock.calls[2]![0])).toContain('keyword=验收')
})
it('applies the overdue filter on the server before pagination',async()=>{
 const a={id:'a',name:'第一项',plannedDate:'2026-12-01',status:'PLANNED',revision:1},b={id:'b',name:'过期项',plannedDate:'2000-01-01',status:'PLANNED',revision:1};const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[a],nextDate:'2026-12-01',nextId:'a'}})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[b],nextDate:null,nextId:null}})});vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,serverFilterEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('第一项');await fireEvent.update(screen.getByLabelText('里程碑筛选'),'overdue');expect(await screen.findByText('过期项')).toBeVisible();expect(screen.queryByText('第一项')).not.toBeInTheDocument();expect(fetcher.mock.calls[1]![0]).toContain('filter=overdue');expect(fetcher.mock.calls[1]![0]).toContain('asOf=')
})
it('loads further milestone pages in the current project',async()=>{
 const a={id:'a',name:'第一项',plannedDate:'2026-12-01',status:'PLANNED',revision:1},b={id:'b',name:'第二项',plannedDate:'2026-12-02',status:'PLANNED',revision:1};const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[a],nextDate:'2026-12-01',nextId:'a'}})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[b],nextDate:null,nextId:null}})});vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,paginationEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('第一项');await fireEvent.click(screen.getByRole('button',{name:'加载更多里程碑'}));expect(await screen.findByText('第二项')).toBeVisible();expect(fetcher.mock.calls[1]![0]).toContain('afterDate=2026-12-01')
})
it('shows and filters overdue planned milestones without flagging completed ones',async()=>{
 const items=[{id:'a',name:'待完成',plannedDate:'2000-01-01',status:'PLANNED',revision:1},{id:'b',name:'已完成里程碑',plannedDate:'2000-01-01',status:'DONE',revision:1}];vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:items})}))
 render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await screen.findByText('待完成');expect(screen.getByText('已逾期',{selector:'span'})).toBeVisible();await fireEvent.update(screen.getByLabelText('里程碑筛选'),'overdue');expect(screen.getByText('待完成')).toBeVisible();expect(screen.queryByText('已完成里程碑')).not.toBeInTheDocument()
})
it('creates a project milestone and refreshes the list',async()=>{
 const milestone={id:'m1',name:'上线',plannedDate:'2026-12-01',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:[]})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:milestone})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:[milestone]})});vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}});await screen.findByText('暂无里程碑。');await fireEvent.click(screen.getByRole('button',{name:'新建里程碑'}));await fireEvent.update(screen.getByLabelText('里程碑名称'),'上线');await fireEvent.update(screen.getByLabelText('里程碑计划日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'保存'}));expect(await screen.findByText('上线')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({name:'上线',plannedDate:'2026-12-01'})
})
it('shows authorized milestone history',async()=>{
 const milestone={id:'m1',name:'上线',plannedDate:'2026-12-01',status:'PLANNED',revision:1},event={requestId:'r1',revision:1,name:'上线',plannedDate:'2026-12-01',status:'PLANNED',actorIssuer:'corp',actorSubject:'alice',createdAt:'2026-11-22T10:00:00'}
 const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:[milestone]})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[event],nextCursor:null}})});vi.stubGlobal('fetch',fetcher)
 render(ProjectMilestones,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}});await fireEvent.click(await screen.findByRole('button',{name:'查看里程碑历史 上线'}));expect(await screen.findByText('alice')).toBeVisible();expect(fetcher.mock.calls[1]![0]).toContain('/milestones/m1/history')
})
