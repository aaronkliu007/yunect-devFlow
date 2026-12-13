import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectReleaseVersions from '../src/components/ProjectReleaseVersions.vue'
afterEach(()=>vi.unstubAllGlobals())
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}
it('shows business numbers in version requirement and work item lists',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.includes('/requirements/public-numbers'))return ok({r:123});if(url.includes('/work-items/public-numbers'))return ok({t:456,b:123456});if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r',title:'同名事项',version:1}],nextCursor:null});if(url.includes('/work-items/by-target-version/'))return ok({items:[{id:'t',title:'同名事项',type:'TASK',status:'TODO'},{id:'b',title:'同名事项',type:'DEFECT',status:'TODO'}],nextCursor:null});return ok({items:[version],nextCursor:null})}));render(ProjectReleaseVersions,{props:{...props,publicNumberEnabled:true,requirementReferencesEnabled:true,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));expect(await screen.findByText('REQ-00123')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看关联工作项 V1'}));expect(await screen.findByText('TASK-00456')).toBeVisible();expect(screen.getByText('BUG-123456')).toBeVisible()
})
it('does not restore an in-flight version list after number access is revoked',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let deny!:(value:unknown)=>void,finish!:(value:unknown)=>void;const denied=new Promise(resolve=>{deny=resolve}),delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.includes('/requirements/public-numbers'))return denied;if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r',title:'需求',version:1}],nextCursor:null});if(url.includes('/work-items/by-target-version/'))return delayed;return ok({items:[version],nextCursor:null})}));const view=render(ProjectReleaseVersions,{props:{...props,publicNumberEnabled:true,requirementReferencesEnabled:true,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));await screen.findByText('需求');await fireEvent.click(screen.getByRole('button',{name:'查看关联工作项 V1'}));deny({ok:false,status:403});await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));finish(ok({items:[{id:'x',title:'不应恢复的任务',type:'TASK',status:'TODO'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('不应恢复的任务')).not.toBeInTheDocument();expect(screen.queryByText('V1')).not.toBeInTheDocument()
})
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('prevents a new release of an outdated version and allows refreshing after cancellation',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let listReads=0;const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[{...version,revision:++listReads===1?1:2}],nextCursor:null});if(url.endsWith('/versions/v1'))return ok({...version,revision:2});if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null});throw Error(url)});vi.stubGlobal('fetch',fetcher)
 render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'标记版本已发布 V1'}));expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();expect(screen.getByRole('button',{name:'确认'})).toBeDisabled();expect(fetcher.mock.calls.some(([url])=>url.endsWith('/transition'))).toBe(false);await fireEvent.click(screen.getByRole('button',{name:'刷新版本列表'}));await waitFor(()=>expect(listReads).toBe(2));await waitFor(()=>expect(screen.getByRole('button',{name:'标记版本已发布 V1'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'标记版本已发布 V1'}));await waitFor(()=>expect(screen.getByRole('button',{name:'确认'})).toBeEnabled());expect(await screen.findByText('未完成任务 0')).toBeVisible()
})
it('does not keep outdated versions when refreshing from a stale check fails',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let reads=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions')){if(++reads===2)throw Error('刷新失败');return ok({items:[{...version,revision:reads===1?1:2}],nextCursor:null})}if(url.endsWith('/versions/v1'))return ok({...version,revision:2});if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新版本列表'}));expect(await screen.findByText('服务暂不可用，请稍后再试。')).toBeVisible();expect(screen.queryByRole('button',{name:'标记版本已发布 V1'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'刷新列表'}));expect(await screen.findByRole('button',{name:'标记版本已发布 V1'})).toBeEnabled();expect(reads).toBe(3)
})
it('preserves an unsaved version edit when a stale release check finishes',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions')?ok({items:[version],nextCursor:null}):url.endsWith('/versions/v1')?pending:url.includes('/work-items/by-target-version/')?ok({items:[],nextCursor:null}):Promise.reject(Error(url))))
 render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));await fireEvent.click(screen.getByRole('button',{name:'编辑版本 V1'}));await fireEvent.update(screen.getByLabelText('版本名称'),'未保存的新名称');finish(ok({...version,revision:2}));expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();expect(screen.queryByRole('button',{name:'刷新版本列表'})).not.toBeInTheDocument();expect(screen.getByLabelText('版本名称')).toHaveValue('未保存的新名称')
})
it('allows retrying an unconfirmed release even if its revision has advanced',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let revisionReads=0,posts=0,original='';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok({...version,revision:++revisionReads===1?1:2});if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null});if(url.endsWith('/transition')){posts++;if(!original)original=String(init?.body);else expect(init?.body).toBe(original);if(posts===1)throw Error('offline');return ok({...version,status:'RELEASED',revision:2})}throw Error(url)});vi.stubGlobal('fetch',fetcher)
 render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'标记版本已发布 V1'}));await screen.findByText('未完成任务 0');await fireEvent.click(screen.getByRole('button',{name:'确认'}));expect(await screen.findByRole('button',{name:'重试状态变更'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新发布检查'}));expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();expect(screen.queryByRole('button',{name:'刷新版本列表'})).not.toBeInTheDocument();const retry=screen.getByRole('button',{name:'重试状态变更'});expect(retry).toBeEnabled();await fireEvent.click(retry);expect(await screen.findByText('项目版本状态已更新。')).toBeVisible();expect(posts).toBe(2)
})
it.each(['list','detail'])('clears version data when release test access is revoked during %s',async deniedAt=>{
 const version={id:'v1',name:'保密版本',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions/v1/test-plans'))return deniedAt==='list'?{ok:false,status:403}:ok([{id:'p1',title:'回归测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/execution-summary'))return ok({total:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page'))return {ok:false,status:403}
  throw Error(url)
 }))
 const view=render(ProjectReleaseVersions,{props:{...props,selection:{...props.selection,permissions:['VIEW']},testPlansEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 保密版本'}))
 if(deniedAt==='detail')await fireEvent.click(await screen.findByRole('button',{name:'查看执行明细 回归测试'}))
 await waitFor(()=>expect(view.emitted('access-denied')).toEqual([[403,expect.any(String)]]))
 expect(screen.queryByText('保密版本')).not.toBeInTheDocument()
})
it('refreshes versions when returning to the page',async()=>{
 const version={id:'v1',name:'旧版本',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{...version,name:'已更新版本',revision:2}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectReleaseVersions,{props});await screen.findByText('旧版本')
 await view.rerender({active:false});await view.rerender({active:true})
 expect(await screen.findByText('已更新版本')).toBeVisible();expect(screen.queryByText('旧版本')).toBeNull()
})
it('preserves a version draft on return and refreshes after cancellation',async()=>{
 const version={id:'v1',name:'旧版本',status:'PLANNED',revision:1}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{...version,name:'已更新版本',revision:2}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectReleaseVersions,{props});await screen.findByText('旧版本')
 await fireEvent.click(screen.getByRole('button',{name:'编辑版本 旧版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'未保存草稿')
 await view.rerender({active:false});await view.rerender({active:true})
 expect(screen.getByDisplayValue('未保存草稿')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1)
 await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(await screen.findByText('已更新版本')).toBeVisible()
})
it('opens only enabled release review capabilities',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/review-summary')?ok({versionRevision:1,pending:0,approved:0,rejected:0,cancelled:0,unknown:0,oldPending:0}):ok({items:url.endsWith('/versions')?[version]:[],nextCursor:null,next:null}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectReleaseVersions,{props:{...props,releaseReviewEnabled:true,releaseAssignmentEnabled:false}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审记录 V1'}))
 expect(screen.queryByRole('region',{name:'发布评审任务'})).not.toBeInTheDocument()
 expect(fetcher.mock.calls.some(([url])=>url.includes('/review-assignments')||url.endsWith('/review-summary'))).toBe(false)
 view.unmount();fetcher.mockClear()
 render(ProjectReleaseVersions,{props:{...props,releaseReviewEnabled:false,releaseAssignmentEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审记录 V1'}))
 expect(await screen.findByRole('region',{name:'发布评审任务'})).toBeVisible()
 expect(fetcher.mock.calls.some(([url])=>url.endsWith('/reviews'))).toBe(false)
 await waitFor(()=>expect(screen.getByRole('button',{name:'关闭评审'})).toBeEnabled())
 await fireEvent.click(screen.getByRole('button',{name:'关闭评审'}));expect(screen.queryByRole('region',{name:'发布评审任务'})).not.toBeInTheDocument()
})
it('shows requirement test coverage in the version release check',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/test-cases/summary')?ok({currentVersion:1,olderVersion:0,newerVersion:0,unknownVersion:0}):url.endsWith('/versions/v1')?ok(version):ok({items:[version],nextCursor:null})))
 render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true,testCoverageEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 expect(await screen.findByText('当前版本有用例 1/1 项需求')).toBeVisible()
})
it('creates a planned project version and shows it in the list',async()=>{
 const item={id:'v1',name:'V1.0',plannedDate:'2026-12-31',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok({items:[item],nextCursor:null}));vi.stubGlobal('fetch',mock);render(ProjectReleaseVersions,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'V1.0');await fireEvent.update(screen.getByLabelText('计划日期'),'2026-12-31');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));expect(await screen.findByText('V1.0')).toBeVisible();expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({name:'V1.0',plannedDate:'2026-12-31'})
})
it('shows no editing actions to a read-only project member',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'v1',name:'V1.0',status:'PLANNED',revision:1}],nextCursor:null})));render(ProjectReleaseVersions,{props:{...props,selection:{...props.selection,permissions:['VIEW']}}});expect(await screen.findByText('V1.0')).toBeVisible();expect(screen.queryByRole('button',{name:'新建版本'})).not.toBeInTheDocument()
})
it('retains entered version data while clearing project results on access denial',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'old',name:'保密版本',status:'PLANNED',revision:1}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props});await screen.findByText('保密版本');await fireEvent.click(screen.getByRole('button',{name:'新建版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'我的输入');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(JSON.stringify(view.emitted('access-denied'))).toContain('我的输入');expect(screen.queryByText('保密版本')).not.toBeInTheDocument()
})
it('retries a version state change with the same request id',async()=>{
 const item={id:'v1',name:'V1.0',plannedDate:null,status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({...item,status:'RELEASED',revision:2})).mockResolvedValueOnce(ok({items:[{...item,status:'RELEASED',revision:2}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(ProjectReleaseVersions,{props});await fireEvent.click(await screen.findByRole('button',{name:'标记版本已发布 V1.0'}));await fireEvent.click(screen.getByRole('button',{name:'确认'}));await fireEvent.click(await screen.findByRole('button',{name:'重试状态变更'}));expect(await screen.findByText('已发布')).toBeVisible();expect(JSON.parse(mock.mock.calls[1]![1].body as string).requestId).toBe(JSON.parse(mock.mock.calls[2]![1].body as string).requestId)
})

it('shows version requirements and opens a selected requirement',async()=>{
 const version={id:'v1',name:'V1.0',status:'PLANNED',revision:1};const linked={id:'r1',title:'用户登录',version:2};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[linked],nextCursor:null})));const view=render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1.0'}));await fireEvent.click(await screen.findByRole('button',{name:'用户登录'}));expect(view.emitted('open-requirement')?.[0]).toEqual([linked])
})

it('paginates version requirements and clears results when access is revoked',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'私有需求',version:1}],nextCursor:'r1'})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));await screen.findByText('私有需求');await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('私有需求')).not.toBeInTheDocument();expect(mock.mock.calls[2]![0]).toContain('after=r1')
})

it('shows linked work items and opens their detail',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const item={id:'w1',title:'接口开发',type:'TASK',status:'TODO'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[item],nextCursor:null})));const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'接口开发'}));expect(view.emitted('open-work-item')?.[0]).toEqual(['w1'])
})

it('clears version work items on access denial while loading another page',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'受限任务',type:'TASK',status:'TODO'}],nextCursor:'w1'})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await screen.findByText('受限任务');await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('受限任务')).not.toBeInTheDocument();expect(mock.mock.calls[2]![0]).toContain('after=w1')
})
it('ignores a late access failure after leaving versions and allows a fresh query',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};let finish!:(value:unknown)=>void
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'当前任务',type:'TASK',status:'TODO'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}))
 await view.rerender({active:false});await view.rerender({active:true})
 await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}))
 expect(await screen.findByText('当前任务')).toBeVisible()
 finish({ok:false,status:403});await new Promise(resolve=>setTimeout(resolve,0))
 expect(view.emitted('access-denied')).toBeUndefined();expect(screen.getByText('当前任务')).toBeVisible()
})
it('keeps a pending version save tracked across navigation and refreshes on return',async()=>{
 let finish!:(value:unknown)=>void;const version={id:'v1',name:'新版本',plannedDate:null,status:'PLANNED',revision:1}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok({items:[version],nextCursor:null}))
 vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'新版本');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}))
 await view.rerender({active:false});finish(ok(version));await waitFor(()=>expect(screen.queryByLabelText('版本名称')).not.toBeInTheDocument())
 await view.rerender({active:true});expect(await screen.findByText('新版本')).toBeVisible();expect(mock).toHaveBeenCalledTimes(3)
})
it('retries an uncertain version edit with the same request and immutable values',async()=>{
 const original={id:'v1',name:'原版本',plannedDate:null,status:'PLANNED',revision:1};const updated={...original,name:'新版本',revision:2}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[original],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok(updated)).mockResolvedValueOnce(ok({items:[updated],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(ProjectReleaseVersions,{props});await fireEvent.click(await screen.findByRole('button',{name:'编辑版本 原版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'新版本');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));expect(await screen.findByRole('button',{name:'重试保存'})).toBeVisible();expect(screen.getByLabelText('版本名称')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));expect(await screen.findByText('新版本')).toBeVisible();const first=JSON.parse(mock.mock.calls[1]![1].body as string),second=JSON.parse(mock.mock.calls[2]![1].body as string);expect(first).toEqual(second);expect(first.requestId).toBeTruthy();expect(first.expectedRevision).toBe(1)
})
it('recovers an uncertain edit after reload only after checking current project permission',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,version={id:'v1',name:'原版本',plannedDate:null,status:'PLANNED',revision:1},updated={...version,name:'待恢复版本',revision:2}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok(version)).mockResolvedValueOnce(ok(updated)).mockResolvedValueOnce(ok({items:[updated],nextCursor:null}))
 vi.stubGlobal('fetch',mock);const first=render(ProjectReleaseVersions,{props:{...props,accessToken:token}})
 await fireEvent.click(await screen.findByRole('button',{name:'编辑版本 原版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'待恢复版本');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));await screen.findByRole('button',{name:'重试保存'});const saved=JSON.parse(mock.mock.calls[1]![1].body as string);first.unmount()
 render(ProjectReleaseVersions,{props:{...props,accessToken:token}});expect(await screen.findByRole('button',{name:'重试保存'})).toBeVisible();expect(screen.getByLabelText('版本名称')).toHaveValue('待恢复版本');expect(String(mock.mock.calls[2]![0])).toContain('/my-permissions');await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));expect(await screen.findByText('待恢复版本')).toBeVisible();expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(saved)
 sessionStorage.clear()
})
it('does not reveal a saved edit after project permission is revoked or to another user',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,other=`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`,key=`devflow:version-edit:${JSON.stringify(['issuer','alice','t','p'])}`
 sessionStorage.setItem(key,JSON.stringify({id:'v1',revision:1,requestId:'r1',name:'保密草稿',plannedDate:null}))
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock)
 const view=render(ProjectReleaseVersions,{props:{...props,accessToken:other}});await waitFor(()=>expect(mock).toHaveBeenCalledTimes(1));expect(screen.queryByDisplayValue('保密草稿')).not.toBeInTheDocument();await view.rerender({accessToken:token});await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByDisplayValue('保密草稿')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).toBeNull();sessionStorage.clear()
})
it('allows retrying a temporary recovery check without revealing the draft early',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:version-edit:${JSON.stringify(['issuer','alice','t','p'])}`,version={id:'v1',name:'原版本',plannedDate:null,status:'PLANNED',revision:1}
 sessionStorage.setItem(key,JSON.stringify({id:'v1',revision:1,requestId:'r1',name:'待恢复版本',plannedDate:null}));vi.stubGlobal('fetch',vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok(version)))
 render(ProjectReleaseVersions,{props:{...props,accessToken:token}});expect(await screen.findByRole('button',{name:'重试核对'})).toBeVisible();expect(screen.queryByDisplayValue('待恢复版本')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'重试核对'}));expect(await screen.findByDisplayValue('待恢复版本')).toBeVisible();sessionStorage.clear()
})
it('keeps the request recoverable when the original save responds after unmount',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:version-edit:${JSON.stringify(['issuer','alice','t','p'])}`,version={id:'v1',name:'原版本',plannedDate:null,status:'PLANNED',revision:1};let finish!:(value:unknown)=>void
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockReturnValueOnce(new Promise(resolve=>{finish=resolve})))
 const view=render(ProjectReleaseVersions,{props:{...props,accessToken:token}});await fireEvent.click(await screen.findByRole('button',{name:'编辑版本 原版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'新版本');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));expect(sessionStorage.getItem(key)).not.toBeNull();view.unmount();finish(ok({...version,name:'新版本',revision:2}));await new Promise(resolve=>setTimeout(resolve,0));expect(sessionStorage.getItem(key)).not.toBeNull();sessionStorage.clear()
})
it('checks release scope across pages without claiming approval',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:1,title:'需求'}],nextCursor:null});if(url.includes('/work-items/by-target-version/')&&url.includes('after=w1'))return ok({items:[{id:'w2',title:'阻塞缺陷',type:'DEFECT',status:'BLOCKED'}],nextCursor:null});if(url.includes('/work-items/by-target-version/'))return ok({items:[{id:'w1',title:'开发任务',type:'TASK',status:'TODO'}],nextCursor:'w1'});throw Error(url)})
 vi.stubGlobal('fetch',fetcher);render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));expect(await screen.findByText('未完成任务 1')).toBeVisible();expect(screen.getByText('未关闭缺陷 1')).toBeVisible();expect(screen.getByText('阻塞事项 1')).toBeVisible();expect(screen.getByText('关联需求 1')).toBeVisible();expect(screen.getByText(/不能代替发布评审/)).toBeVisible()
})
it('opens a pending requirement from the release acceptance check',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1},requirement={id:'r1',version:1,title:'客户授权需求'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.includes('/requirements/by-target-version/'))return ok({items:[requirement],nextCursor:null});if(url.includes('/requirements/public-numbers'))return ok({r1:23});if(url.includes('/requirements/lifecycle/batch'))return ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptedRequirementVersion:null,acceptanceOutdated:false}}});throw Error(url)}))
 const view=render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true,acceptanceEnabled:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}))
 expect(await screen.findByText('REQ-00023')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'打开需求 客户授权需求'}))
 expect(view.emitted('open-requirement')?.[0]).toEqual([requirement])
})
it('does not infer release scope when one source is unavailable',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.includes('/requirements/by-target-version/'))throw Error('offline');if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));expect(await screen.findByText('关联需求 不可用')).toBeVisible();expect(screen.getByText('未完成任务 0')).toBeVisible()
})
it('does not count duplicate requirements or work items in the same release-scope page',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:1},{id:'r1',version:1}],nextCursor:null});if(url.includes('/work-items/by-target-version/'))return ok({items:[{id:'w1',type:'TASK',status:'TODO'},{id:'w1',type:'TASK',status:'TODO'}],nextCursor:null});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true,workItemReferencesEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 expect(await screen.findByText('关联需求 不可用')).toBeVisible();expect(screen.getByText('未完成任务 不可用')).toBeVisible()
})

it('shows current review progress in release checks and opens its review tasks',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.endsWith('/review-summary'))return ok({versionRevision:1,pending:2,approved:1,rejected:1,cancelled:0,unknown:0,oldPending:0});if(url.endsWith('/review-assignments'))return ok({items:[],next:null});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,releaseReviewEnabled:true,releaseAssignmentEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));expect(await screen.findByText('待评审 2')).toBeVisible();expect(screen.getByText('评审通过 1')).toBeVisible();expect(screen.getByText('评审不通过 1')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看评审任务'}));expect(await screen.findByText('暂无评审任务。')).toBeVisible()
})

it('does not show stale review counts when the version changes during checks',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok({...version,revision:2});if(url.endsWith('/review-summary'))return ok({versionRevision:1,pending:0,approved:2,rejected:0,cancelled:0,unknown:0,oldPending:0});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,releaseReviewEnabled:true,releaseAssignmentEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();expect(screen.queryByText('评审通过 2')).not.toBeInTheDocument()
})

it('shows current review and unfinished work when confirming release',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.endsWith('/review-summary'))return ok({versionRevision:1,pending:2,approved:1,rejected:0,cancelled:0,unknown:0,oldPending:0});if(url.includes('/work-items/by-target-version/'))return ok({items:[{id:'w1',type:'TASK',status:'TODO'}],nextCursor:null});throw Error(url)}))
 render(ProjectReleaseVersions,{props:{...props,releaseAssignmentEnabled:true,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'标记版本已发布 V1'}));expect(await screen.findByText('待评审 2')).toBeVisible();expect(screen.getByText('未完成任务 1')).toBeVisible();expect(screen.getByRole('button',{name:'确认'})).toBeEnabled();await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(screen.queryByText('待评审 2')).not.toBeInTheDocument()
})

it('forwards a test result selected from release readiness',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v1/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/plans/plan/assignments/page'))return ok({items:[{id:'a',caseId:'case-1',caseVersion:1,title:'登录故障',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'run-1'}],nextCursor:null})
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  throw Error(url)
 }))
 const view=render(ProjectReleaseVersions,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_PROJECT','MANAGE_TEST_CASES']},testPlansEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await screen.findByText(/失败 1/);await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试结果 登录故障'}))
 expect(view.emitted('open-execution')?.[0]).toEqual([{caseId:'case-1',executionId:'run-1',planId:'plan',versionId:'v1'}])
})


it('opens a high-risk defect from the version release check',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null});if(url.endsWith('/versions/v1'))return ok(version);if(url.includes('/work-items/by-target-version/'))return ok({items:[{id:'bug1',title:'登录失败',type:'DEFECT',status:'IN_PROGRESS',severity:'CRITICAL'}],nextCursor:null});throw Error(url)}))
 const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'致命或严重未关闭 1'}));await fireEvent.click(screen.getByRole('button',{name:'登录失败'}));expect(view.emitted('open-work-item')?.[0]).toEqual(['bug1'])
})
