import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTime from '../src/components/PersonalTime.vue'
it('uses the selected time project to offer assigned work for registration',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>url.includes('/my/search/projects')||url.endsWith('/time-entries/projects')?ok({items:[project],incomplete:false}):url.includes('/work-items/mine/unfinished')?ok({items:[{id:{value:'i'},title:'接口开发',status:'TODO',type:'TASK'}],nextCursor:null}):ok({items:[],incomplete:false}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,projectFilterEnabled:true,projectChoicesEnabled:true,searchProjectEnabled:true,serverUnfinishedEnabled:true}})
 expect(screen.getByRole('heading',{name:'我的工时'})).toHaveClass('sr-only')
 await screen.findByRole('option',{name:'项目甲'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),JSON.stringify(['t','p']));await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 await waitFor(()=>expect(screen.getByLabelText('搜索项目')).toHaveValue(JSON.stringify(['t','p'])))
 await fireEvent.click(await screen.findByRole('button',{name:'登记工时 接口开发'}))
 expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p',name:'项目甲'},timeRegistration:true}])
})
it('searches later accessible project batches when choosing work for time registration',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p2'},name:'后续项目'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/my/search/batches')?url.includes('cursor=next')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'后续项目任务',type:'TASK',status:'TODO',version:1,code:'TASK-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({groups:[],nextCursor:'next',incomplete:false}):ok({items:[],incomplete:false}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchBatchEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 后续项目任务'}))
 expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p2',name:'后续项目'},timeRegistration:true}])
})
it('opens time registration scoped to the planned project and date',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/capacity/plans?')?ok({items:[{project,plannedHours:4,version:1}],incomplete:false}):url.includes('/capacity/day?')?ok({date:'2026-11-22',reportedHours:0,scopeIncomplete:false,projects:[]}):url.includes('/my/search/projects')?ok({items:[project],incomplete:false}):url.includes('/work-items/public-numbers')?ok({i:123}):url.includes('/work-items/mine')?ok({items:[{id:{value:'i'},title:'接口开发',status:'TODO',type:'TASK'}],nextCursor:null}):ok({items:[],incomplete:false})))
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchProjectEnabled:true,capacityFactsEnabled:true,capacityPlansEnabled:true,publicNumberEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(within(screen.getByRole('region',{name:'当天项目工时'})).getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'登记 项目甲 的工时'}));expect(await screen.findByText('登记日期：2026-11-22')).toBeVisible();await waitFor(()=>expect(screen.getByLabelText('搜索项目')).toHaveValue(JSON.stringify(['t','p'])));expect(await screen.findByText('TASK-00123')).toBeVisible();await fireEvent.click(await screen.findByRole('button',{name:'登记工时 接口开发'}));expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p',name:'项目甲'},timeRegistration:true,registrationDate:'2026-11-22'}])
})
it('requests unfinished assigned work directly for project time registration',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/capacity/plans?')?ok({items:[{project,plannedHours:4}],incomplete:false}):url.includes('/capacity/day?')?ok({date:'2026-11-22',reportedHours:0,scopeIncomplete:false,projects:[]}):url.includes('/my/search/projects')?ok({items:[project],incomplete:false}):url.includes('/work-items/mine/unfinished')?ok({items:[{id:{value:'i'},title:'待办任务',status:'TODO',type:'TASK'}],nextCursor:null}):ok({items:[],nextCursor:null,incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchProjectEnabled:true,capacityFactsEnabled:true,capacityPlansEnabled:true,serverUnfinishedEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(within(screen.getByRole('region',{name:'当天项目工时'})).getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'登记 项目甲 的工时'}));expect(await screen.findByRole('button',{name:'登记工时 待办任务'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.includes('/work-items/mine/unfinished'))).toBe(true)
})

it('opens inline registration for a searched work item without leaving personal time',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p2'},name:'项目'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/my/search/batches')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口任务',type:'TASK',status:'TODO',version:1,code:'TASK-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({items:[],incomplete:false})))
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchBatchEnabled:true,inlineRegistrationEnabled:true},global:{stubs:{PersonalInlineTime:{props:['workItemId'],template:'<div>原地登记 {{workItemId}}</div>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口任务'}))
 expect(await screen.findByText('原地登记 i')).toBeVisible();expect(view.emitted('register')).toBeUndefined()
})
it('prevents starting another registration from a day or existing record while a draft is open',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/my/search')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口任务',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false}):ok({items:[{project,entry,workItemTitle:'接口任务'}],incomplete:false})))
 render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,repeatRegistrationEnabled:true,inlineRegistrationEnabled:true},global:{stubs:{PersonalInlineTime:{template:'<div><button @click="$emit(\'dirty-change\',true)">填写草稿</button><button @click="$emit(\'dirty-change\',false)">完成草稿</button></div>'}}}})
 await screen.findByText('有效工时 2.00 小时');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-11-19');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByText('按日汇总'));await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口任务'}));await fireEvent.click(screen.getByRole('button',{name:'填写草稿'}))
 expect(screen.getByRole('button',{name:'登记 2026-11-19 工时'})).toBeDisabled();expect(screen.getByRole('button',{name:'为工作项 接口任务 再次登记工时'})).toBeDisabled();expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'完成草稿'}));expect(screen.getByRole('button',{name:'登记 2026-11-19 工时'})).toBeEnabled()
})

it('blocks navigation while inline time has unsaved content and refreshes after saving',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p2'},name:'项目'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/my/search/batches')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口任务',type:'TASK',status:'TODO',version:1,code:'TASK-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchBatchEnabled:true,inlineRegistrationEnabled:true},global:{stubs:{PersonalInlineTime:{template:'<div><button @click="$emit(\'dirty-change\',true)">填写草稿</button><button @click="$emit(\'dirty-change\',false);$emit(\'saved\')">完成登记</button></div>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口任务'}))
 await fireEvent.click(screen.getByRole('button',{name:'填写草稿'}));expect((view.container.firstElementChild as any).__vueParentComponent.exposed.canSwitchProject()).toBe(false)
 const before=fetcher.mock.calls.filter(([url])=>url.startsWith('/api/v1/my/time-entries')).length
 await fireEvent.click(screen.getByRole('button',{name:'完成登记'}));await waitFor(()=>expect(fetcher.mock.calls.filter(([url])=>url.startsWith('/api/v1/my/time-entries')).length).toBeGreaterThan(before))
})
it('updates the assigned work list when the registration project changes',async()=>{
 const first={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'},second={project:{tenantId:{value:'t'},localId:'q'},name:'项目乙'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/capacity/plans?')?ok({items:[{project:first,plannedHours:4}],incomplete:false}):url.includes('/capacity/day?')?ok({date:'2026-11-22',reportedHours:0,scopeIncomplete:false,projects:[]}):url.includes('/my/search/projects')?ok({items:[first,second],incomplete:false}):url.includes('/projects/p/work-items/mine')?ok({items:[{id:{value:'a'},title:'甲任务',status:'TODO',type:'TASK'}],nextCursor:null}):url.includes('/projects/q/work-items/mine')?ok({items:[{id:{value:'b'},title:'乙任务',status:'TODO',type:'TASK'}],nextCursor:null}):ok({items:[],incomplete:false})));const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchProjectEnabled:true,capacityFactsEnabled:true,capacityPlansEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(within(screen.getByRole('region',{name:'当天项目工时'})).getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'登记 项目甲 的工时'}));await screen.findByRole('button',{name:'登记工时 甲任务'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','q']));await fireEvent.click(await screen.findByRole('button',{name:'登记工时 乙任务'}));expect(screen.queryByRole('button',{name:'登记工时 甲任务'})).not.toBeInTheDocument();expect(view.emitted('register')?.[0]).toEqual([{id:{value:'b'},project:{tenant:'t',project:'q',name:'项目乙'},timeRegistration:true,registrationDate:'2026-11-22'}])
})
it('hides the selected project work list when search pagination reports access revoked',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my/search/projects')?ok({items:[project],incomplete:false}):url.includes('/work-items/mine')?ok({items:[{id:{value:'i'},title:'项目待办',status:'TODO',type:'TASK'}],nextCursor:null}):url.includes('/my/search/project?')?{ok:false,status:403}:url.includes('/my/search?')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'搜索任务',type:'TASK',status:'TODO',version:1}],nextCursor:'next'}],incomplete:false}):ok({items:[],incomplete:false})))
 render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchProjectEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}))
 await screen.findByRole('option',{name:'项目甲'})
 await fireEvent.update(screen.getByLabelText('搜索项目'),'["t","p"]')
 await screen.findByRole('button',{name:'登记工时 项目待办'})
 await fireEvent.update(screen.getByLabelText('搜索工作项'),'任务')
 await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多 项目甲 工作项'}))
 await waitFor(()=>expect(screen.queryByRole('button',{name:'登记工时 项目待办'})).not.toBeInTheDocument())
 expect(screen.getByText('项目权限已变化，请重新搜索。')).toBeVisible()
})
it('starts time registration by searching accessible work items, including when there is no prior entry',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const fetcher=vi.fn(async(url:string)=>url.includes('/my/search?')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口联调',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false}):ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口联调'}));expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p',name:'项目'},timeRegistration:true}]);expect(String(fetcher.mock.calls.find(([url])=>url.includes('/my/search?'))?.[0])).toContain('kind=WORK_ITEM')
})
afterEach(() => vi.unstubAllGlobals())
it('lets a user submit their own entry for approval directly from personal time',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'联调',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let approvalStatus='DRAFT';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/approval-states'))return ok({e:{status:approvalStatus,revision:approvalStatus==='DRAFT'?0:1,entryVersion:1}});if(url.endsWith('/approval')){if(init?.method==='POST')approvalStatus='SUBMITTED';return ok({status:approvalStatus,revision:approvalStatus==='DRAFT'?0:1,entryVersion:1})}return ok({items:[{project,entry}],incomplete:false})});vi.stubGlobal('fetch',fetcher)
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'审批工时 e'}));await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));await fireEvent.click(await screen.findByRole('button',{name:'提交审批'}));expect(await within(screen.getByRole('region',{name:'工时审批详情'})).findByText('待审批')).toBeVisible();expect(await screen.findByText('· 待审批')).toBeVisible();expect(fetcher.mock.calls.some(([url])=>String(url).endsWith('/tenants/t/projects/p/time-entries/e/approval'))).toBe(true);const post=fetcher.mock.calls.find(([url,init])=>String(url).endsWith('/approval')&&init?.method==='POST');expect(JSON.parse(post![1]!.body as string).action).toBe('SUBMIT')
})
it('removes a revoked project from personal time after approval access is denied',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'保密项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'秘密事项',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/approval-states')?ok({e:{status:'DRAFT',revision:0,entryVersion:1}}):url.endsWith('/approval')?{ok:false,status:403}:ok({items:[{project,entry}],incomplete:false})))
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'审批工时 e'}));await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));expect(await screen.findByText('项目访问权限已变化，相关工时已隐藏。')).toBeVisible();expect(screen.queryByText('秘密事项')).not.toBeInTheDocument()
})
it('includes child projects for manual filtering and exports the same scope',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'记录',voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/export')?{ok:true,blob:async()=>new Blob(['csv'])}:url.endsWith('/projects')?ok({items:[project],incomplete:false}):ok({items:[{project,entry}],incomplete:false}));vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});
 render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true,hierarchyFilterEnabled:true}});await screen.findByRole('option',{name:'交付项目'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["t","p"]');expect(screen.getByLabelText('工时包含子项目')).toBeChecked();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>String(url).includes('descendants=true'))).toBe(true));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls.find(([url])=>String(url).includes('/export'))?.[0])).toContain('descendants=true');click.mockRestore()
})
it('reapplies the last submitted query after return while preserving an unapplied edit',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValue(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('当前筛选条件下没有工时记录。');await fireEvent.update(screen.getByLabelText('开始日期'),'2026-10-01');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls[1]![0]).toContain('from=2026-10-01'));await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-01');await view.rerender({active:false});await view.rerender({active:true});await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(fetcher.mock.calls[2]![0]).toContain('from=2026-10-01');expect(screen.getByLabelText('开始日期')).toHaveValue('2026-11-01');expect(await screen.findByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible()
})

it('shows only returned personal records and marks void records', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const fetchMock = vi.fn().mockResolvedValue(ok({ items: [{ project, entry: { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口联调', voided: false } }, { project, entry: { id: 'e2', workItemId: { value: 'i2' }, workDate: '2026-11-18', hours: 1, activity: '测试', description: '', voided: true } }], incomplete: false }))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('接口联调')).toBeVisible()
  expect(screen.getByText('已作废')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项 i1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: { value: 'i1' }, project: { tenant: 'a', project: 'p', name: '交付项目' } }])
  await fireEvent.update(screen.getByLabelText('开始日期'), '2026-11-01')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  expect(String(fetchMock.mock.calls[1]?.[0])).toContain('from=2026-11-01')
})

it('identifies retained results when edited filters have not been successfully applied', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const entry = { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口联调', voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})}).mockRejectedValueOnce(new Error('查询失败')).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})}))
  render(PersonalTime, {props:{accessToken:'token',active:true}})
  await screen.findByText('接口联调')
  await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-01')
  expect(screen.getByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'查询'}))
  expect(await screen.findByText('服务暂不可用，请稍后再试。')).toBeVisible()
  expect(screen.getByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible()
  expect(screen.getByText('接口联调')).toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'查询'}))
  await screen.findByText('当前筛选条件下没有工时记录。')
  expect(screen.queryByText('筛选条件已修改，以下为上次查询结果。')).not.toBeInTheDocument()
})

it('provides the full work type when a long value is visually truncated', async () => {
  const activity = '跨团队系统集成与架构设计测试超长工作类型示例'
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry: { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 1, activity, description: '联调', voided: false } }], incomplete: false } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(activity)).toHaveAttribute('title', activity)
})

it('does not claim an empty result is complete when some projects fail', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('当前筛选条件下没有工时记录。')).not.toBeInTheDocument()
})

it('opens the exact active entry for correction or voiding', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const entry = { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', version: 3, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 e1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'correct' } }])
  await fireEvent.click(screen.getByRole('button', { name: '作废工时 e1' }))
  expect(view.emitted('open')?.[1]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'void' } }])
})

it('hides editing actions when the time editing capability is unavailable', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true, canEdit: false } })
  expect(await screen.findByRole('button', { name: '查看工作项 i' })).toBeVisible()
  expect(screen.queryByRole('button', { name: '更正工时 e' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '作废工时 e' })).not.toBeInTheDocument()
})

it('exports the applied date range only after a fresh authorized server request', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  const ok = { ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }
  const mock = vi.fn().mockResolvedValueOnce(ok).mockResolvedValueOnce(ok).mockResolvedValueOnce({ ok: true, blob: async () => new Blob(['csv']) })
  vi.stubGlobal('fetch', mock); vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:test'), revokeObjectURL: vi.fn() }))
  const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  await screen.findByRole('button', { name: '查看工作项 i' })
  await fireEvent.update(screen.getByLabelText('开始日期'), '2026-11-01')
  expect(screen.getByRole('button', { name: '导出工时' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '导出工时' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '导出工时' }))
  await waitFor(() => expect(click).toHaveBeenCalled())
  expect(String(mock.mock.calls[2]?.[0])).toContain('/api/v1/my/time-entries/export?from=2026-11-01')
  expect(mock.mock.calls[2]?.[1]?.headers.Authorization).toBe('Bearer token')
  click.mockRestore()
})

it('does not export incomplete results and reports an incomplete server export', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  const ok = (incomplete: boolean) => ({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete } }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(true)).mockResolvedValueOnce(ok(false)).mockResolvedValueOnce({ ok: false, status: 400 }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/结果可能不完整/)).toBeVisible()
  expect(screen.getByRole('button', { name: '导出工时' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '导出工时' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '导出工时' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('导出失败')
})

it('clears previous records when access is denied and ignores a previous identity response', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const data = { items: [{ project, entry: { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '旧工时', voided: false } }], incomplete: false }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(data)).mockResolvedValueOnce({ ok: false, status: 403 }).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalTime, { props: { accessToken: 'old', active: true } })
  await screen.findByText('旧工时')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.queryByText('旧工时')).not.toBeInTheDocument())
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok(data))
  expect(await screen.findByText('当前筛选条件下没有工时记录。')).toBeVisible()
  expect(screen.queryByText('旧工时')).not.toBeInTheDocument()
})

it('summarizes only valid non-voided entries using exact hundredths',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,hours:number,voided:boolean)=>({project,entry:{id,workItemId:{value:id},workDate:'2026-11-19',hours,activity:'研发',description:'',voided}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('a',0.1,false),entry('b',0.2,false),entry('c',5,true)],incomplete:false}})}));render(PersonalTime,{props:{accessToken:'token',active:true}});expect(await screen.findByText('有效工时 0.30 小时')).toBeVisible();await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-01');expect(screen.getByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible()
})
it('identifies partial totals and refuses to calculate malformed hours',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(hours:unknown)=>({project,entry:{id:'a',workItemId:{value:'a'},workDate:'2026-11-19',hours,activity:'研发',description:'',voided:false}});const ok=(items:unknown[],incomplete:boolean)=>({ok:true,json:async()=>({success:true,result:{items,incomplete}})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([entry(1.25)],true)).mockResolvedValueOnce(ok([entry('bad')],false)));render(PersonalTime,{props:{accessToken:'token',active:true}});expect(await screen.findByText('已加载有效工时 1.25 小时')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('工时数据异常，无法计算合计。')).toBeVisible();expect(screen.queryByText('有效工时 0.00 小时')).not.toBeInTheDocument()
})

it('queries the Beijing current and previous week across the year boundary',async()=>{
 vi.useFakeTimers({toFake:['Date']});vi.setSystemTime(new Date('2027-01-03T04:00:00Z'));try{const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('当前筛选条件下没有工时记录。');await fireEvent.click(screen.getByRole('button',{name:'本周'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));expect(screen.getByLabelText('开始日期')).toHaveValue('2026-12-28');expect(screen.getByLabelText('结束日期')).toHaveValue('2027-01-03');expect(String(fetcher.mock.calls[1]![0])).toContain('from=2026-12-28&to=2027-01-03');await fireEvent.click(screen.getByRole('button',{name:'上周'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(String(fetcher.mock.calls[2]![0])).toContain('from=2026-12-21&to=2026-12-27')}finally{vi.useRealTimers()}
})

it('keeps the previous applied result and disables export when a weekly query fails',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'原结果',voided:false};const ok={ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok).mockRejectedValueOnce(new Error('offline')));render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('原结果');await fireEvent.click(screen.getByRole('button',{name:'本周'}));expect(await screen.findByRole('alert')).toBeVisible();expect(screen.getByText('原结果')).toBeVisible();expect(screen.getByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
})

it('applies the same status to the list and export while preserving stale-query protection',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'记录',version:1,voided:false};const response={ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})};const fetcher=vi.fn().mockResolvedValueOnce(response).mockResolvedValueOnce(response).mockResolvedValueOnce({ok:true,blob:async()=>new Blob(['csv'])});vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:true}});await screen.findByText('记录');await fireEvent.update(screen.getByLabelText('工时状态筛选'),'active');expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());expect(String(fetcher.mock.calls[1]![0])).toContain('status=active');await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls[2]![0])).toContain('status=active');click.mockRestore()
})

it('hides the status filter when the server does not advertise it',async()=>{const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:false}});await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByLabelText('工时状态筛选')).not.toBeInTheDocument();expect(String(fetcher.mock.calls[0]![0])).not.toContain('status=')})

it('filters by the tenant-qualified project and exports the same scope',async()=>{
 const project=(tenant:string)=>({project:{tenantId:{value:tenant},localId:'same'},name:'同名项目'});const entry=(id:string)=>({id,workItemId:{value:id},workDate:'2026-11-19',hours:1,activity:'研发',description:id,version:1,voided:false});const ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})});const fetcher=vi.fn().mockResolvedValueOnce(ok([{project:project('a'),entry:entry('第一条')},{project:project('b'),entry:entry('第二条')}])).mockResolvedValueOnce(ok([{project:project('b'),entry:entry('第二条')}])).mockResolvedValueOnce({ok:true,blob:async()=>new Blob(['csv'])});vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true}});await screen.findByText('第一条');expect(screen.getByRole('option',{name:'同名项目 · a/same'})).toBeVisible();await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["b","same"]');expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());expect(String(fetcher.mock.calls[1]![0])).toContain('projectTenant=b&projectId=same');expect(screen.queryByText('第一条')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls[2]![0])).toContain('projectTenant=b&projectId=same');click.mockRestore()
})

it('clears cached project choices and scope when the signed-in user changes',async()=>{const project={project:{tenantId:{value:'a'},localId:'p'},name:'旧身份项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'记录',voided:false};const ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})});const fetcher=vi.fn().mockResolvedValueOnce(ok([{project,entry}])).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'old',active:true,projectFilterEnabled:true}});await screen.findByRole('option',{name:'旧身份项目'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["a","p"]');await view.rerender({accessToken:'new'});await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByRole('option',{name:'旧身份项目'})).not.toBeInTheDocument();expect(String(fetcher.mock.calls[1]![0])).not.toContain('projectId=')})

it('loads authorized project choices even when they have no time entries',async()=>{const response=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?response({items:[{project:{tenantId:{value:'t'},localId:'new'},name:'尚无工时'}],incomplete:false}):response({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});expect(await screen.findByRole('option',{name:'尚无工时'})).toBeVisible();await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["t","new"]');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('projectTenant=t&projectId=new'))).toBe(true))})
it('clears project choices when an identity changes before an older response arrives',async()=>{let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/projects'))return (options?.headers as Record<string,string>)?.Authorization==='Bearer old'?await pending:ok({items:[],incomplete:false});return ok({items:[],incomplete:false})});vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'old',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).endsWith('/projects'))).toBe(true));await view.rerender({accessToken:'new'});finish(ok({items:[{project:{tenantId:{value:'t'},localId:'secret'},name:'旧身份私有项目'}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'旧身份私有项目'})).not.toBeInTheDocument()})

it('marks a partial project directory and retries after a failed lookup',async()=>{let tries=0;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/projects')){tries++;return tries===1?{ok:false,status:500}:ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:true})}return ok({items:[],incomplete:false})}));render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});expect(await screen.findByText(/项目列表暂不可用/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试'}));expect(await screen.findByRole('option',{name:'项目'})).toBeVisible();expect(screen.getByText('项目列表可能不完整。')).toBeVisible()})

it.each(['partial', 'failure', 'missing'] as const)('keeps the selected project scope when its directory lookup is %s', async (outcome) => {
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'原项目'};let directoryCalls=0
 const fetcher=vi.fn(async(url:string)=>{
  if(url.endsWith('/projects')){directoryCalls++;if(directoryCalls===1)return ok({items:[project],incomplete:false});return outcome==='failure'?{ok:false,status:500}:ok({items:[],incomplete:outcome==='partial'})}
  return ok({items:[],incomplete:false})
 })
 vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}})
 await screen.findByRole('option',{name:'原项目'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["t","p"]')
 await view.rerender({active:false});await view.rerender({active:true})
 if(outcome==='missing')await screen.findByRole('option',{name:'已选项目（列表中暂不可用）'});else await screen.findByText(outcome==='failure'?/项目列表暂不可用/:/项目列表可能不完整/)
 await waitFor(()=>expect(screen.getByLabelText('工时项目筛选')).toBeEnabled())
 await waitFor(()=>expect(screen.getByRole('button',{name:'查询'})).toBeEnabled())
 expect(screen.getByLabelText('工时项目筛选')).toHaveValue('["t","p"]')
 const before=fetcher.mock.calls.length
 await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 await waitFor(()=>expect(fetcher.mock.calls.slice(before).some(call=>String(call[0]).includes('projectTenant=t&projectId=p'))).toBe(true))
})

it('removes time data if the project directory reports lost access',async()=>{let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const project={project:{tenantId:{value:'t'},localId:'p'},name:'受限项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'受限工时',voided:false};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/projects')?await delayed:{ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})}));render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByText('受限工时');finish({ok:false,status:403});await waitFor(()=>expect(screen.queryByText('受限工时')).not.toBeInTheDocument());expect(screen.getByText(/项目访问权限已变化/)).toBeVisible()})

it('discards late project choices when the personal time request loses access',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?await delayed:{ok:false,status:403});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByRole('alert');finish(ok({items:[{project:{tenantId:{value:'t'},localId:'private'},name:'已撤权项目'}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'已撤权项目'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
})
it('does not claim an unqueried filter has no time records',async()=>{
 const ok={ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok));render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:true}});await screen.findByText('当前筛选条件下没有工时记录。');await fireEvent.update(screen.getByLabelText('工时状态筛选'),'active');expect(screen.queryByText('当前筛选条件下没有工时记录。')).not.toBeInTheDocument();expect(screen.getByText('筛选条件已修改，以下为上次查询结果。')).toBeVisible()
})

it('clears project choices when export loses access',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'工时',voided:false};const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?await pending:url.includes('/export')?{ok:false,status:403}:{ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByText('工时');await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await screen.findByRole('alert');finish({ok:true,json:async()=>({success:true,result:{items:[project],incomplete:false}})});await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'项目'})).not.toBeInTheDocument();expect(screen.queryByText('工时')).not.toBeInTheDocument()
})
it('distinguishes same-named projects in personal time records', async()=>{
 const items=['a','b'].map((tenant,i)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},entry:{id:`e${i}`,workItemId:{value:`i${i}`},workDate:'2026-11-19',hours:1,activity:'研发',description:`记录${i}`,voided:false}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})}))
 render(PersonalTime,{props:{accessToken:'token',active:true}})
 expect((await screen.findByText('记录0')).closest('tr')).toHaveTextContent('同名项目 · a/p')
 expect(screen.getByText('记录1').closest('tr')).toHaveTextContent('同名项目 · b/p')
})

it('shows work item names and marks unavailable names without hiding the entries',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string)=>({id,workItemId:{value:id},workDate:'2026-11-19',hours:2,activity:'研发',description:'',voided:false});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,entry:entry('i1'),workItemTitle:'客户身份核验任务'},{project,entry:entry('i2'),workItemTitle:null}],incomplete:false}})}));const view=render(PersonalTime,{props:{accessToken:'token',active:true}});const link=await screen.findByRole('button',{name:'查看工作项 i1'});expect(link).toHaveTextContent('客户身份核验任务');expect(link).toHaveAttribute('title','客户身份核验任务');expect(screen.getByRole('button',{name:'查看工作项 i2'})).toHaveTextContent('名称暂不可用');await fireEvent.click(link);expect(view.emitted('open')?.[0]).toEqual([{id:{value:'i1'},project:{tenant:'t',project:'p',name:'项目'}}])
})
it('summarizes valid personal time by day within the applied range',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 const entries=[{id:'a',workItemId:{value:'i'},workDate:'2026-11-19',hours:'1.25',activity:'研发',description:'',voided:false},{id:'b',workItemId:{value:'i'},workDate:'2026-11-19',hours:'2.5',activity:'研发',description:'',voided:false},{id:'c',workItemId:{value:'i'},workDate:'2026-11-20',hours:'5',activity:'研发',description:'',voided:true}]
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:entries.map(entry=>({project,entry})),incomplete:false}})}))
 render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('有效工时 3.75 小时')
 await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-11-20');await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 await fireEvent.click(await screen.findByText('按日汇总'));await screen.findByRole('table',{name:'每日有效工时'});expect(screen.getByText('3.75')).toBeVisible();expect(screen.getByText('0.00')).toBeVisible()
})
it('does not present missing daily hours as zero when results are incomplete',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:true}})}))
 render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('部分项目未能查询或记录数量达到上限，当前结果可能不完整。')
 await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-11-20');await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 await fireEvent.click(await screen.findByText('按日汇总'));expect(await screen.findByText('结果不完整，无法计算每日汇总。')).toBeVisible();expect(screen.queryByRole('table',{name:'每日有效工时'})).not.toBeInTheDocument()
})
it('narrows an incomplete result to an exact project and allows export',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'记录',voided:false}
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[],incomplete:false}):url.includes('/export')?{ok:true,blob:async()=>new Blob(['csv'])}:ok({items:[{project,entry}],incomplete:!url.includes('projectId=p')}))
 vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true,hierarchyFilterEnabled:true}})
 const narrow=await screen.findByRole('button',{name:'仅查看 项目甲 的工时'});expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
 await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-01');expect(narrow).toBeDisabled();await fireEvent.update(screen.getByLabelText('开始日期'),'');expect(narrow).toBeEnabled()
 await fireEvent.click(narrow);await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());expect(screen.getByLabelText('工时项目筛选')).toHaveValue('["t","p"]');expect(screen.getByLabelText('工时包含子项目')).not.toBeChecked()
 const query=fetcher.mock.calls.find(([url])=>String(url).includes('projectId=p'))?.[0];expect(String(query)).toContain('projectTenant=t&projectId=p');expect(String(query)).not.toContain('descendants=true')
 await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());click.mockRestore()
})
it('loads subsequent project batches and exports only after all are checked',async()=>{
 const project=(id:string)=>({project:{tenantId:{value:'t'},localId:id},name:id});const entry=(id:string)=>({id,workItemId:{value:id},workDate:'2026-11-19',hours:1,activity:'研发',description:id,voided:false})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?ok({denied:[]}):url.includes('/export')?{ok:true,blob:async()=>new Blob(['csv'])}:url.includes('cursor=next')?ok({items:[{project:project('later'),entry:entry('第二条')}],nextCursor:null,incomplete:false}):ok({items:[{project:project('first'),entry:entry('第一条')}],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(PersonalTime,{props:{accessToken:'token',active:true,timeBatchesEnabled:true}});await screen.findByText('第一条');expect(screen.getByText('还有项目未加载，当前结果不完整。')).toBeVisible();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'继续加载工时'}));await screen.findByText('第二条');expect(screen.queryByRole('button',{name:'继续加载工时'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled();expect(fetcher.mock.calls.some(([url])=>url.includes('/batches/validate'))).toBe(true)
 await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls.find(([url])=>url.includes('/export'))?.[0])).toContain('batchProjects=true');click.mockRestore()
})
it('removes a previously loaded project when validation after a batch denies it',async()=>{
 const project=(id:string)=>({project:{tenantId:{value:'t'},localId:id},name:id});const entry=(id:string)=>({id,workItemId:{value:id},workDate:'2026-11-19',hours:1,activity:'研发',description:id,voided:false});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/batches/validate')?ok({denied:[{tenant:'t',project:'first'}]}):url.includes('cursor=next')?ok({items:[{project:project('later'),entry:entry('第二条')}],nextCursor:null,incomplete:false}):ok({items:[{project:project('first'),entry:entry('第一条')}],nextCursor:'next',incomplete:false})))
 render(PersonalTime,{props:{accessToken:'token',active:true,timeBatchesEnabled:true}});await screen.findByText('第一条');await fireEvent.click(screen.getByRole('button',{name:'继续加载工时'}));await screen.findByText('第二条');expect(screen.queryByText('第一条')).not.toBeInTheDocument();expect(screen.getByText('部分项目未能查询或记录数量达到上限，当前结果可能不完整。')).toBeVisible();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
})
it('skips empty project batches in one action and retains its cursor if a later request fails',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let fail=true
 const project={project:{tenantId:{value:'t'},localId:'later'},name:'后续项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'后续工时',voided:false}
 const fetcher=vi.fn(async(url:string)=>{
  if(url.includes('/batches/validate'))return ok({denied:[]})
  const cursor=new URL(url,'http://localhost').searchParams.get('cursor')
  if(cursor==='c2' && fail){fail=false;throw new Error('网络异常')}
  if(cursor==='c2')return ok({items:[{project,entry}],nextCursor:null,incomplete:false})
  return ok({items:[],nextCursor:cursor==='c1'?'c2':'c1',incomplete:false})
 })
 vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,timeBatchesEnabled:true}})
 expect(await screen.findByRole('alert')).toHaveTextContent('服务暂不可用')
 await fireEvent.click(screen.getByRole('button',{name:'继续加载工时'}));expect(await screen.findByText('后续工时')).toBeVisible()
 expect(fetcher.mock.calls.filter(([url])=>String(url).includes('cursor=c1'))).toHaveLength(2)
 expect(screen.queryByRole('button',{name:'继续加载工时'})).not.toBeInTheDocument()
})
it('stops when empty batches repeat a cursor',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>ok({items:[],nextCursor:url.includes('cursor=c1')?'c2':'c1',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,timeBatchesEnabled:true}})
 expect(await screen.findByText('部分项目未能查询或记录数量达到上限，当前结果可能不完整。')).toBeVisible()
 expect(screen.queryByRole('button',{name:'继续加载工时'})).not.toBeInTheDocument();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('automatically finds later time records when the first project batches are empty',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const project={project:{tenantId:{value:'t'},localId:'later'},name:'后续项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'自动加载工时',voided:false}
 const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?ok({denied:[]}):url.includes('cursor=c2')?ok({items:[{project,entry}],nextCursor:null,incomplete:false}):ok({items:[],nextCursor:url.includes('cursor=c1')?'c2':'c1',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,timeBatchesEnabled:true}})
 expect(await screen.findByText('自动加载工时')).toBeVisible();expect(screen.queryByRole('button',{name:'继续加载工时'})).not.toBeInTheDocument()
 expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled()
})
it('ignores an automatic batch response after changing identity',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const project={project:{tenantId:{value:'t'},localId:'old'},name:'旧项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'旧用户工时',voided:false}
 let resolveOld!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{resolveOld=resolve})
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  const auth=(options?.headers as Record<string,string> | undefined)?.Authorization
  if(auth==='Bearer old' && url.includes('cursor=next'))return pending
  return ok({items:[],nextCursor:auth==='Bearer old'?'next':null,incomplete:false})
 })
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'old',active:true,timeBatchesEnabled:true}})
 await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.includes('cursor=next'))).toBe(true))
 await view.rerender({accessToken:'new',active:true,timeBatchesEnabled:true});resolveOld(ok({items:[{project,entry}],nextCursor:null,incomplete:false}))
 await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByText('旧用户工时')).not.toBeInTheDocument()
})
it('starts registration for a selected daily summary date',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/my/search?')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口联调',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false}):ok({items:[],incomplete:false})))
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true}});await screen.findByText('有效工时 0.00 小时')
 await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('结束日期'),'2026-11-20');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByText('按日汇总'));await fireEvent.click(screen.getByRole('button',{name:'登记 2026-11-19 工时'}))
 await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口联调'}))
 expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p',name:'项目'},timeRegistration:true,registrationDate:'2026-11-19'}])
})

it('starts a new registration from an existing time entry without copying old hours or date',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'联调',version:1,voided:false};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,entry,workItemTitle:'接口联调',workItemCode:'TASK-00123'}],incomplete:false}})}));const view=render(PersonalTime,{props:{accessToken:'token',active:true,repeatRegistrationEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'为工作项 接口联调 再次登记工时'}));expect(view.emitted('register')?.[0]).toEqual([{id:{value:'i'},project:{tenant:'t',project:'p',name:'项目'},timeRegistration:true}])
})

it('loads later accessible project choices for personal time filters',async()=>{
 const a={project:{tenantId:{value:'t'},localId:'a'},name:'项目甲'},b={project:{tenantId:{value:'t'},localId:'b'},name:'项目乙'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/projects/batches')?url.includes('cursor=next')?ok({items:[b],nextCursor:null,incomplete:false}):ok({items:[a],nextCursor:'next',incomplete:false}):ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);
 render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true,projectChoicesBatchEnabled:true}});await screen.findByRole('option',{name:'项目甲'});await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}));await screen.findByRole('option',{name:'项目乙'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),JSON.stringify(['t','b']));await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.includes('projectTenant=t')&&url.includes('projectId=b'))).toBe(true))
})

it('filters personal time by a selected project work item',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/my/search?')?ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口开发',type:'TASK',status:'TODO',version:1,code:'TASK-00123'}],nextCursor:null}],incomplete:false}):url.includes('/my/search/projects')||url.endsWith('/time-entries/projects')?ok({items:[project],incomplete:false}):ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);
 render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true,workItemFilterEnabled:true,searchProjectEnabled:true,registerEnabled:true}});await screen.findByRole('option',{name:'项目甲'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),JSON.stringify(['t','p']));await fireEvent.click(screen.getByRole('button',{name:'选择工作项'}));expect(await screen.findByLabelText('搜索项目')).toBeDisabled();await fireEvent.update(await screen.findByLabelText('搜索工作项'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口开发'}));expect(String(fetcher.mock.calls.find(([url])=>url.includes('/my/search?'))?.[0])).toContain('tenant=t&project=p');expect(await screen.findByText('工作项：TASK-00123 接口开发')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.includes('projectTenant=t')&&url.includes('projectId=p')&&url.includes('workItemId=i'))).toBe(true));
})

it('finds an authorized project by name when registering time',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'later'},name:'交付项目'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/my/search/projects/batches')?ok({items:url.includes('keyword=')?[project]:[],nextCursor:null,incomplete:false}):ok({items:[],incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,registerEnabled:true,searchProjectEnabled:true,searchProjectChoicesBatchEnabled:true,searchProjectChoicesQueryEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await fireEvent.click(screen.getByText('查找项目'));await fireEvent.update(screen.getByLabelText('项目名称或标识'),'交付');await fireEvent.click(screen.getByRole('button',{name:'查找'}));expect(await screen.findByRole('option',{name:'交付项目'})).toBeVisible()
})

it('shows own approval status in the time list and leaves missing results unknown',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string)=>({id,workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'',version:1,voided:false});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/approval-states')?ok({a:{status:'RETURNED',revision:2,entryVersion:1,returnReason:'请补充工时说明'},b:{status:'RETURNED',revision:2,entryVersion:2,returnReason:'过期原因'}}):ok({items:[{project,entry:entry('a'),workItemTitle:'一'},{project,entry:entry('b'),workItemTitle:'二'},{project,entry:entry('c'),workItemTitle:'三'}],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}})
 expect(await screen.findByText('· 已退回')).toBeVisible();expect(screen.getByText('退回原因：请补充工时说明')).toBeVisible();expect(screen.queryByText(/过期原因/)).toBeNull();expect(await screen.findByText('· 审批状态待刷新')).toBeVisible();expect(await screen.findByText('· 审批状态暂不可用')).toBeVisible()
 const request=fetcher.mock.calls.find(([url])=>url.endsWith('/approval-states'));expect(request).toBeDefined()
})
it('hides project time entries when approval status access is revoked',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'a',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'',version:1,voided:false}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/approval-states')?{ok:false,status:403}:{ok:true,json:async()=>({success:true,result:{items:[{project,entry,workItemTitle:'敏感任务'}],incomplete:false}})}))
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});expect(await screen.findByText('项目访问权限已变化，相关工时已隐藏。')).toBeVisible();expect(screen.queryByText('敏感任务')).toBeNull()
})

it('finds returned time entries beyond the first visible page without misrepresenting totals',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const items=Array.from({length:55},(_,index)=>({project,entry:{id:`e${index}`,workItemId:{value:`i${index}`},workDate:'2026-11-19',hours:1,activity:'研发',description:'',version:1,voided:false},workItemTitle:`任务${index}`}));const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>url.includes('/export')?{ok:true,blob:async()=>new Blob(['csv'])}:url.endsWith('/approval-states')?ok(Object.fromEntries((JSON.parse(init!.body as string).ids as string[]).map(id=>[id,{status:id==='e54'?'RETURNED':'DRAFT',revision:0,entryVersion:1}]))):ok({items,incomplete:false}));vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});await screen.findByText('任务0');expect(screen.queryByText('任务54')).toBeNull();await fireEvent.update(screen.getByLabelText('审批状态筛选'),'RETURNED');expect(await screen.findByText('任务54')).toBeVisible();expect(screen.queryByText('任务0')).toBeNull();expect(await screen.findByText('筛选结果有效工时 1.00 小时')).toBeVisible();expect(screen.queryByText(/有效工时 55.00 小时/)).toBeNull();await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls.find(([url])=>url.includes('/export'))?.[0])).toContain('approvalStatus=RETURNED');click.mockRestore()
})
it('optionally includes approval statuses when exporting all time entries',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>url.includes('/export')?{ok:true,blob:async()=>new Blob(['csv'])}:url.endsWith('/approval-states')?ok({e:{status:'DRAFT',revision:0,entryVersion:1}}):ok({items:[{project,entry,workItemTitle:'任务'}],incomplete:false}));vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});await screen.findByText('任务');await fireEvent.click(screen.getByLabelText('导出包含审批状态'));await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls.find(([url])=>url.includes('/export'))?.[0])).toContain('approvalStatus=ALL');expect(await screen.findByText(/按导出时的审批状态生成/)).toBeVisible();click.mockRestore()
})
it('does not claim an empty approval filter when some statuses cannot be read',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'a',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/approval-states')?{ok:false,status:503}:ok({items:[{project,entry,workItemTitle:'任务'}],incomplete:false})));render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true}});await screen.findByText('任务');await fireEvent.update(screen.getByLabelText('审批状态筛选'),'RETURNED');expect(await screen.findByText(/部分审批状态不可用，筛选结果可能不完整/)).toBeVisible();expect(screen.queryByText('当前审批状态下没有工时记录。')).toBeNull()
})

it('corrects a returned time entry in place and refreshes its approval state',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'旧说明',version:1,voided:false};let current={...entry},approvalStatus='RETURNED';const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/approval-states'))return ok({e:{status:approvalStatus,revision:2,entryVersion:current.version,returnReason:approvalStatus==='RETURNED'?'请补充说明':null}});if(url.endsWith('/approval')){if(init?.method==='POST'){const body=JSON.parse(init.body as string);expect(body.entryVersion).toBe(2);expect(body.expectedRevision).toBe(2);approvalStatus='SUBMITTED'}return ok({status:approvalStatus,revision:approvalStatus==='RETURNED'?2:3,entryVersion:current.version})}if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME']);if(url.endsWith('/work-items/i'))return ok({id:{value:'i'},title:'接口任务',type:'TASK'});if(url.endsWith('/time-entries/e') && init?.method==='PUT'){const body=JSON.parse(init.body as string);expect(body.expectedVersion).toBe(1);expect(body.reason).toBe('补充内容');current={...current,hours:body.hours,description:body.description,version:2};return ok(current)}return ok({items:[{project,entry:current,workItemTitle:'接口任务'}],incomplete:false})});vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true,inlineRegistrationEnabled:true}});await screen.findByText('退回原因：请补充说明');await fireEvent.click(screen.getByRole('button',{name:'更正工时 e'}));expect(await screen.findByRole('region',{name:'快速更正工时'})).toBeVisible();await fireEvent.update(await screen.findByLabelText('更正后小时'),'3');await fireEvent.update(screen.getByLabelText('更正后内容'),'补充测试');await fireEvent.update(screen.getByLabelText('更正原因'),'补充内容');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText('工时已更正，请按需要重新提交审批。')).toBeVisible();expect(screen.queryByRole('region',{name:'快速更正工时'})).toBeNull();expect(within(screen.getByRole('table',{name:'我的工时记录'})).getByText('3')).toBeVisible();expect(view.emitted('open')).toBeUndefined();const approval=await screen.findByRole('region',{name:'工时审批详情'});expect(await within(approval).findByRole('button',{name:'提交审批'})).toBeVisible();expect(fetcher.mock.calls.some(([url,init])=>url.endsWith('/approval')&&init?.method==='POST')).toBe(false);await fireEvent.click(within(approval).getByRole('button',{name:'提交审批'}));expect(await within(approval).findByText('待审批')).toBeVisible()
})

it('preserves an inline correction draft while hiding revoked project records',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'原说明',version:1,voided:false};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):url.endsWith('/work-items/i')?ok({id:{value:'i'},title:'接口任务',type:'TASK'}):url.endsWith('/time-entries/e')&&init?.method==='PUT'?{ok:false,status:403}:ok({items:[{project,entry,workItemTitle:'接口任务'}],incomplete:false})))
 render(PersonalTime,{props:{accessToken:'token',active:true,inlineRegistrationEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'更正工时 e'}));await fireEvent.update(await screen.findByLabelText('更正原因'),'需保留的草稿');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText(/相关工时已隐藏/)).toBeVisible();expect(screen.queryByRole('table',{name:'我的工时记录'})).toBeNull();expect((screen.getByLabelText('未保存的工时更正') as HTMLTextAreaElement).value).toContain('需保留的草稿')
})

it('clears an inline correction when the signed-in user changes',async()=>{
 const token=(subject:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub:subject}))}.x`,project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'私人说明',version:1,voided:false};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):url.endsWith('/work-items/i')?ok({id:{value:'i'},title:'接口任务',type:'TASK'}):ok({items:[{project,entry,workItemTitle:'接口任务'}],incomplete:false})));const view=render(PersonalTime,{props:{accessToken:token('alice'),active:true,inlineRegistrationEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'更正工时 e'}));await fireEvent.update(await screen.findByLabelText('更正原因'),'私人草稿');await view.rerender({accessToken:token('bob')});expect(screen.queryByRole('region',{name:'快速更正工时'})).toBeNull();expect(screen.queryByDisplayValue('私人草稿')).toBeNull()
})

it('hides the project if the automatic approval refresh is denied after correction',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'旧说明',version:1,voided:false};let current={...entry};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/approval-states'))return ok({e:{status:'RETURNED',revision:2,entryVersion:current.version,returnReason:'补充说明'}});if(url.endsWith('/approval'))return {ok:false,status:403};if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME']);if(url.endsWith('/work-items/i'))return ok({id:{value:'i'},title:'接口任务',type:'TASK'});if(url.endsWith('/time-entries/e')&&init?.method==='PUT'){current={...current,version:2};return ok(current)}return ok({items:[{project,entry:current,workItemTitle:'接口任务'}],incomplete:false})}));render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true,inlineRegistrationEnabled:true}});await screen.findByText('退回原因：补充说明');await fireEvent.click(screen.getByRole('button',{name:'更正工时 e'}));await fireEvent.update(await screen.findByLabelText('更正原因'),'补充');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText('项目访问权限已变化，相关工时已隐藏。')).toBeVisible();expect(screen.queryByRole('region',{name:'工时审批详情'})).toBeNull();expect(screen.queryByRole('table',{name:'我的工时记录'})).toBeNull()
})

it('explains when corrected time leaves the current query before resubmission',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'旧说明',version:1,voided:false};let saved=false;const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/approval-states'))return ok({e:{status:'RETURNED',revision:2,entryVersion:1,returnReason:'补充说明'}});if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME']);if(url.endsWith('/work-items/i'))return ok({id:{value:'i'},title:'接口任务',type:'TASK'});if(url.endsWith('/time-entries/e')&&init?.method==='PUT'){saved=true;return ok({...entry,version:2,workDate:'2026-12-01'})}return ok({items:saved?[]:[{project,entry,workItemTitle:'接口任务'}],incomplete:false})}));render(PersonalTime,{props:{accessToken:'token',active:true,approvalEnabled:true,inlineRegistrationEnabled:true}});await screen.findByText('退回原因：补充说明');await fireEvent.click(screen.getByRole('button',{name:'更正工时 e'}));await fireEvent.update(await screen.findByLabelText('更正后日期'),'2026-12-01');await fireEvent.update(screen.getByLabelText('更正原因'),'调整日期');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText('工时已更正，当前查询中未找到该记录，请调整查询后核对审批。')).toBeVisible();expect(screen.queryByRole('region',{name:'工时审批详情'})).toBeNull()
})
