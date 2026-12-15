import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h, nextTick, ref } from 'vue'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'
it('lets a verifier reopen only their own defect and recover an uncertain request',async()=>{
 sessionStorage.clear();const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`;const own={id:{value:'i1'},title:'我的缺陷',status:'DONE',type:'DEFECT',version:5,assigneeIssuer:'issuer',assigneeSubject:'alice'},other={...own,id:{value:'i2'},title:'他人缺陷',assigneeSubject:'bob'},task={...own,id:{value:'i3'},title:'普通任务',type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const requests:string[]=[];const updated={...own,status:'IN_PROGRESS',version:6,assigneeIssuer:null,assigneeSubject:null}
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(options?.method==='PATCH'){requests.push(String(options.body));if(requests.length===1)throw Error('offline');return ok(updated)}return url.endsWith('/i1')?ok(updated):ok([requests.length?updated:own,other,task])});vi.stubGlobal('fetch',fetcher);const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VERIFY_DEFECT']},statusRetryEnabled:true}
 const first=render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'重新打开 我的缺陷'}));await fireEvent.update(screen.getByLabelText('重开说明'),'问题仍存在');await fireEvent.click(screen.getByRole('button',{name:'确认重开'}));await screen.findByRole('button',{name:'重试状态变更'});expect(screen.queryByRole('button',{name:'重新打开 他人缺陷'})).toBeNull();expect(screen.queryByRole('button',{name:'重新打开 普通任务'})).toBeNull();first.unmount()
 render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'重试状态变更'}));await waitFor(()=>expect(requests).toHaveLength(2));expect(JSON.parse(requests[1]!)).toEqual(JSON.parse(requests[0]!));expect(JSON.parse(requests[0]!).reason).toBe('问题仍存在');await waitFor(()=>expect(screen.queryByRole('button',{name:'重试状态变更'})).toBeNull());expect(screen.getByText('缺陷已重新打开，未找到可用的负责人，请重新分派。')).toBeVisible();sessionStorage.clear()
})

afterEach(() => vi.unstubAllGlobals())
it('hides stale assignee choices when the search text changes',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/members/choices')?ok({members:[{issuer:'local',subject:'li',displayName:'李四'}],incomplete:false}):ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'分派负责人 任务'}));await fireEvent.update(screen.getByLabelText('搜索可分派成员'),'李');await fireEvent.click(screen.getByRole('button',{name:'搜索可分派成员'}));await screen.findByRole('button',{name:'分派给 李四（local）'});await fireEvent.update(screen.getByLabelText('搜索可分派成员'),'王');expect(screen.queryByRole('button',{name:'分派给 李四（local）'})).not.toBeInTheDocument()
})
it('hides previous new-item and filter members when their search text changes',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/members/choices')?ok({members:[{issuer:'local',subject:'li',displayName:'李四'}],incomplete:false}):ok([])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}})
 await screen.findByLabelText('搜索负责人');await fireEvent.update(screen.getByLabelText('搜索负责人'),'李');await fireEvent.click(screen.getByRole('button',{name:'搜索项目成员'}));await screen.findByRole('button',{name:'选择成员 李四（local）'});await fireEvent.update(screen.getByLabelText('搜索负责人'),'王');expect(screen.queryByRole('button',{name:'选择成员 李四（local）'})).not.toBeInTheDocument()
 await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.click(screen.getByRole('button',{name:'选择新工作项负责人'}));await screen.findByRole('button',{name:'新建负责人 李四'});await fireEvent.update(screen.getByLabelText('搜索新工作项负责人'),'王');expect(screen.queryByRole('button',{name:'新建负责人 李四'})).not.toBeInTheDocument()
})
it('opens the reopen explanation inside the compact work item detail',async()=>{
 const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`,item={id:{value:'i1'},title:'已完成缺陷',status:'DONE',version:3,type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:'alice'},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:3,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:4,assigneeSubject:'developer'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VERIFY_DEFECT']},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 已完成缺陷'}));const panel=await screen.findByRole('dialog',{name:'已完成缺陷'});await fireEvent.click(within(panel).getByRole('button',{name:'重新打开'}));await fireEvent.update(within(panel).getByLabelText('重开说明'),'新问题');await fireEvent.click(within(panel).getByRole('button',{name:'确认重开'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(JSON.parse(fetcher.mock.calls[2]![1].body)).toMatchObject({status:'IN_PROGRESS',reason:'新问题'})
})
it('loads later local candidates when assigning a work item',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/members/local-choices')?ok(url.includes('after=next')?{members:[{issuer:'local',subject:'later',displayName:'李四'}],nextCursor:null}:{members:[],nextCursor:'next'}):url.includes('/members/choices')?ok({members:[],incomplete:true}):ok([item]))
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'分派负责人 任务'}));await fireEvent.update(screen.getByLabelText('搜索可分派成员'),'李');await fireEvent.click(screen.getByRole('button',{name:'搜索可分派成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地可分派成员'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.includes('local-choices'))).toBe(true));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地可分派成员'}));await fireEvent.click(await screen.findByRole('button',{name:'分派给 李四（local）'}));expect(screen.getByLabelText('负责人账号标识')).toHaveValue('later')
})
it('continues local member search when choosing a new item assignee',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/members/local-choices')?ok({members:[{issuer:'local',subject:'later',displayName:'李四'}],nextCursor:null}):url.includes('/members/choices')?ok({members:[],incomplete:true}):ok([item]))
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.click(screen.getByRole('button',{name:'选择新工作项负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'新建负责人 李四'}));expect(screen.getByRole('button',{name:'选择新工作项负责人'})).toHaveTextContent('李四')
})
it('continues local member search for the assignee filter',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/members/local-choices')?ok({members:[{issuer:'local',subject:'later',displayName:'李四'}],nextCursor:null}):url.includes('/members/choices')?ok({members:[],incomplete:true}):ok([]))
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}}); await fireEvent.click(await screen.findByText('筛选工作项'))
 await screen.findByLabelText('搜索负责人');await fireEvent.click(screen.getByRole('button',{name:'搜索项目成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地筛选成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成员 李四（local）'}));expect(screen.getByText(/负责人：李四/)).toBeVisible()
})
it('applies a custom field condition to the server list and its next page',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'};const row={item,priority:'NORMAL',startDate:null,dueDate:null};const fetcher=vi.fn(async(url:string)=>url.includes('/work-item-custom-fields')?ok([{id:'f1',name:'客户',type:'TEXT',enabled:true}]):url.includes('before=')?ok({items:[],nextCursor:null}):ok({items:[row],nextCursor:'i1'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,customFieldFilterEnabled:true}});await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.focus(screen.getByLabelText('自定义字段筛选'));await screen.findByRole('option',{name:'客户'});await fireEvent.update(screen.getByLabelText('自定义字段筛选'),'f1');await fireEvent.update(screen.getByLabelText('自定义字段筛选值'),'A%1');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('customFieldValue=A%251'))).toBe(true));const more=screen.getByRole('button',{name:'加载更早工作项'});await waitFor(()=>expect(more).toBeEnabled());await fireEvent.click(more);await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('before=i1') && String(call[0]).includes('customFieldId=f1') && String(call[0]).includes('customFieldValue=A%251'))).toBe(true))
})
it('offers readable boolean choices for custom field filtering',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/work-item-custom-fields')?ok([{id:'f1',name:'客户确认',type:'BOOLEAN',enabled:true}]):ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,customFieldFilterEnabled:true}});await screen.findByText('当前筛选条件下暂无工作项。');await fireEvent.focus(screen.getByLabelText('自定义字段筛选'));await screen.findByRole('option',{name:'客户确认'});await fireEvent.update(screen.getByLabelText('自定义字段筛选'),'f1');await fireEvent.update(screen.getByLabelText('自定义字段筛选值'),'true');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('customFieldValue=true'))).toBe(true))
})
it('exports only selected custom columns while retaining the applied filters',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const exportBlob=new Blob(['csv'],{type:'text/csv'});const fetcher=vi.fn(async(url:string)=>url.includes('/work-item-custom-fields')?ok([{id:'f1',name:'客户',type:'TEXT',enabled:true},{id:'f2',name:'来源',type:'SELECT',enabled:false}]):url.includes('/export.csv')?{ok:true,blob:async()=>exportBlob}:ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=> 'blob:export'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,exportEnabled:true,customFieldFilterEnabled:true,customFieldExportEnabled:true}});await screen.findByText('当前筛选条件下暂无工作项。');await fireEvent.focus(screen.getByLabelText('自定义字段筛选'));await screen.findByRole('option',{name:'客户'});await fireEvent.update(screen.getByLabelText('自定义字段筛选'),'f1');await fireEvent.update(screen.getByLabelText('自定义字段筛选值'),'ACME');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工作项'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'导出工作项'}));await screen.findByLabelText('客户');await fireEvent.click(screen.getByLabelText('客户'));await fireEvent.click(screen.getByRole('button',{name:'确认导出'}));await screen.findByText('工作项已导出。');const request=String(fetcher.mock.calls.find(call=>String(call[0]).includes('/export.csv'))?.[0]);expect(request).toContain('exportField=f1');expect(request).toContain('customFieldId=f1');expect(request).toContain('customFieldValue=ACME');expect(request).not.toContain('exportField=f2');expect(click).toHaveBeenCalled();click.mockRestore()
})
it('distinguishes same-name members when creating a work item and submits the selected identity', async () => {
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const item={id:{value:'i1'},title:'待分派任务',status:'TODO',version:1,type:'TASK'}
 const members=[{issuer:'issuer',subject:'a',displayName:'李明'},{issuer:'issuer',subject:'b',displayName:'李明'}]
 const mock=vi.fn(async (url:string,init?:RequestInit)=>init?.method==='POST' ? ok(item) : url.includes('/members/choices') ? ok({members,incomplete:false}) : ok([item]))
 vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 待分派任务'})
 await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}))
 await fireEvent.update(screen.getByLabelText('工作项标题'),'新任务')
 await fireEvent.click(screen.getByRole('button',{name:'选择新工作项负责人'}))
 expect(await screen.findByRole('button',{name:'新建负责人 李明 · a'})).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'新建负责人 李明 · b'}))
 expect(screen.getByRole('button',{name:'选择新工作项负责人'})).toHaveTextContent('李明 · b')
 await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
 await waitFor(()=>expect(mock.mock.calls.some(call=>call[1]?.method==='POST')).toBe(true))
 expect(JSON.parse(String(mock.mock.calls.find(call=>call[1]?.method==='POST')![1]!.body))).toMatchObject({assigneeIssuer:'issuer',assigneeSubject:'b'})
})
it('distinguishes same-name members in assignment choices without displaying identity providers', async () => {
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 const members=[{issuer:'provider',subject:'a',displayName:'李明'},{issuer:'provider',subject:'b',displayName:'李明'}]
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>url.includes('/members/choices') ? ok({members,incomplete:false}) : ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'分派负责人 任务'}))
 await fireEvent.click(screen.getByRole('button',{name:'搜索可分派成员'}))
 const choice=await screen.findByRole('button',{name:'分派给 李明 · b（provider）'})
 expect(choice).toHaveTextContent('李明 · b')
 expect(choice).not.toHaveTextContent('provider')
 await fireEvent.click(choice)
 expect(screen.getByLabelText('负责人账号标识')).toHaveValue('b')
 expect(screen.getByText('已选择负责人：李明 · b')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('负责人账号标识'),'a')
 expect(screen.queryByText('已选择负责人：李明 · b')).not.toBeInTheDocument()
})
it('keeps compact project list actions together and offers each only once', async () => {
 const result = {items: [], nextCursor: null}
 vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ok: true, json: async () => ({success: true, result})}))
 const {container} = render(WorkItemWorkspace, {props: {accessToken: 'token', selection: {tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'VIEW_PROJECT_TIME']}, compact: true, active: true, plannedListEnabled: true, exportEnabled: true, hierarchyEnabled: true, timeEnabled: true}})
 await screen.findByRole('button', {name: '导出工作项'})
 const toolbar = container.querySelector('.work-item-toolbar') as HTMLElement
 for (const name of ['刷新列表', '项目工时管理', '列表', '工作项树', '导出工作项']) {
  expect(within(toolbar).getByRole('button', {name})).toBeVisible()
  expect(screen.getAllByRole('button', {name})).toHaveLength(1)
 }
})
it('warns that the list may have changed when a batch write loses its response',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'};const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,plan:{title:'任务',priority:'NORMAL',startDate:null,dueDate:null}})).mockRejectedValueOnce(new Error('network'));vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.click(screen.getByLabelText('选择 任务'));await fireEvent.update(screen.getByLabelText('批量优先级'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/结果未确认/)).toBeVisible();expect(screen.getByText(/工作项可能有变化/)).toBeVisible()
})
it('clears selections no longer present after applying a new filter',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const row=(id:string)=>({item:{id:{value:id},title:id,status:'TODO',version:1,type:'TASK'},priority:'NORMAL',startDate:null,dueDate:null});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row('原任务')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('新任务')],nextCursor:null})));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,plannedListEnabled:true}});await screen.findByRole('button',{name:'查看详情 原任务'});await fireEvent.click(screen.getByLabelText('选择 原任务'));expect(screen.getByLabelText('批量操作')).toBeVisible();await fireEvent.click(screen.getByLabelText('仅显示未分派'));await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await screen.findByRole('button',{name:'查看详情 新任务'});expect(screen.queryByLabelText('批量操作')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'清除选择'})).not.toBeInTheDocument()
})
it('limits selecting a long work list to the first 50 items',async()=>{
 const rows=Array.from({length:51},(_,index)=>({id:{value:`i${index}`},title:`任务${index}`,status:'TODO',type:'TASK',version:1}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:rows})}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 任务0'});await fireEvent.click(screen.getByRole('button',{name:'选择当前列表前 50 项'}));expect(screen.getByLabelText('选择 任务0')).toBeChecked();expect(screen.getByLabelText('选择 任务49')).toBeChecked();expect(screen.getByLabelText('选择 任务50')).not.toBeChecked();expect(screen.getByRole('button',{name:'应用到已选 50 项'})).toBeDisabled()
},15000)
it('selects and clears visible work items for batch operations',async()=>{
 const rows=['接口','测试'].map((title,index)=>({id:{value:`i${index}`},title,status:'TODO',type:'TASK',version:1}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:rows})}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 接口'});await fireEvent.click(screen.getByRole('button',{name:'选择当前列表'}));expect(screen.getByLabelText('选择 接口')).toBeChecked();expect(screen.getByLabelText('选择 测试')).toBeChecked();expect(screen.getByLabelText('批量操作')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除选择'}));expect(screen.getByLabelText('选择 接口')).not.toBeChecked();expect(screen.queryByLabelText('批量操作')).not.toBeInTheDocument()
})
it('removes a newly assigned item from the unassigned view and offers to refresh',async()=>{
 const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'待分派任务',status:'TODO',type:'TASK',version:1,assigneeIssuer:null,assigneeSubject:null};const mock=vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({items:[item],nextCursor:null})).mockResolvedValueOnce(respond({members:[{issuer:'issuer-a',subject:'alex'}],incomplete:false})).mockResolvedValueOnce(respond({...item,version:2,assigneeIssuer:'issuer-a',assigneeSubject:'alex'}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'}}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await screen.findByText('待分派任务');await fireEvent.click(screen.getByLabelText('仅显示未分派'));await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await fireEvent.click(await screen.findByRole('button',{name:'分派负责人 待分派任务'}));await fireEvent.click(screen.getByRole('button',{name:'搜索可分派成员'}));await fireEvent.click(await screen.findByRole('button',{name:'分派给 alex（issuer-a）'}));await fireEvent.click(screen.getByRole('button',{name:'保存负责人'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'分派负责人 待分派任务'})).not.toBeInTheDocument());expect(screen.getByText(/工作项可能有变化/)).toBeVisible()
})
it('requests and preserves the unassigned filter when paging',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const row=(id:string)=>({item:{id:{value:id},title:id,status:'TODO',version:1,type:'TASK'},priority:'NORMAL',startDate:null,dueDate:null});const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('first')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('second')],nextCursor:'cursor'})).mockResolvedValueOnce(ok({items:[row('third')],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true}});await screen.findByRole('button',{name:'查看详情 first'});await fireEvent.click(screen.getByLabelText('仅显示未分派'));await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await screen.findByRole('button',{name:'查看详情 second'});await fireEvent.click(screen.getByRole('button',{name:'加载更早工作项'}));await screen.findByRole('button',{name:'查看详情 third'});expect(String(fetcher.mock.calls[1]![0])).toContain('unassigned=true');expect(String(fetcher.mock.calls[2]![0])).toContain('unassigned=true')
})
it('refreshes the last applied work filter on return without applying edited input',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),row=(title:string)=>({item:{id:{value:'i1'},title,status:'TODO',version:1,type:'TASK'},priority:'HIGH',startDate:null,dueDate:null})
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('初始任务')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('旧任务')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('新任务')],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true}
 const view=render(WorkItemWorkspace,{props});await screen.findByRole('button',{name:'查看详情 初始任务'});await fireEvent.update(screen.getByLabelText('工作项关键字'),'旧条件');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await screen.findByRole('button',{name:'查看详情 旧任务'});await fireEvent.update(screen.getByLabelText('工作项关键字'),'未应用')
 await view.rerender({...props,active:false});await view.rerender({...props,active:true})
 expect(await screen.findByRole('button',{name:'查看详情 新任务'})).toBeVisible();expect(screen.getByLabelText('工作项关键字')).toHaveValue('未应用');expect(String(fetcher.mock.calls[2]![0])).toContain(encodeURIComponent('旧条件'))
})
it('preserves a work item draft across navigation and refreshes after it is cleared',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),row=(title:string)=>({id:{value:'i1'},title,status:'TODO',version:1,type:'TASK'})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([row('旧任务')])).mockResolvedValueOnce(ok([row('新任务')]));vi.stubGlobal('fetch',fetcher)
 const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true};const view=render(WorkItemWorkspace,{props})
 await screen.findByRole('button',{name:'查看详情 旧任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'未完成任务')
 await view.rerender({...props,active:false});await view.rerender({...props,active:true});expect(screen.getByLabelText('工作项标题')).toHaveValue('未完成任务');expect(fetcher).toHaveBeenCalledTimes(1)
 await fireEvent.update(screen.getByLabelText('工作项标题'),'');expect(await screen.findByRole('button',{name:'查看详情 新任务'})).toBeVisible()
})
it('opens status repair audit for the current work item in its detail',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:3,type:'TASK'},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.includes('/status-repairs?')?ok({items:[{requestId:'r',oldStatus:'broken',newStatus:'TODO',reason:'已核实',actorIssuer:'org',actorSubject:'alice',resultVersion:3,createdAt:'2026-11-22'}],nextBefore:null}):url.endsWith('/details')?ok({version:3,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item]));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,statusRepairEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看异常状态更正记录'}));expect(await screen.findByText(/已核实/)).toBeVisible();expect(String(fetcher.mock.calls[fetcher.mock.calls.length-1]?.[0])).toContain('/work-items/i1/status-repairs?')
})
it('refreshes the applied project filters after editing a matching plan without applying pending filters',async()=>{
 const item={id:{value:'i1'},title:'原任务',status:'TODO',version:1,type:'TASK'},updated={...item,version:2},entry={item,priority:'HIGH',startDate:null,dueDate:'2026-12-10'},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let saved=false;const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/i1/plan')&&init?.method==='PUT'){saved=true;return ok(updated)};if(url.endsWith('/i1/plan'))return ok({version:1,plan:{title:'原任务',priority:'HIGH',startDate:null,dueDate:'2026-12-10'}});if(url.includes('/planned-page'))return ok(saved ? {items:[],nextCursor:null} : url.includes('priority=HIGH') ? {items:[entry],nextCursor:'i1'}:{items:[entry],nextCursor:null});throw new Error(url)});vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,plannedListEnabled:true,priorityFilterEnabled:true}});await screen.findByRole('button',{name:'查看详情 原任务'});await fireEvent.update(screen.getByLabelText('项目工作项优先级筛选'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await fireEvent.click(await screen.findByRole('button',{name:'更多操作 原任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看计划 原任务'}));await fireEvent.update(screen.getByLabelText('优先级'),'LOW');await fireEvent.update(screen.getByLabelText('工作项关键字'),'待应用');await fireEvent.click(screen.getByRole('button',{name:'保存计划'}));expect(await screen.findByRole('button',{name:'更新当前结果'})).toBeEnabled();expect(screen.getByRole('button',{name:'加载更早工作项'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'更新当前结果'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(5));const request=String(fetcher.mock.calls[4]![0]);expect(request).toContain('priority=HIGH');expect(request).not.toContain('keyword=');expect(screen.getByLabelText('工作项关键字')).toHaveValue('待应用');await waitFor(()=>expect(screen.queryByRole('button',{name:'更新当前结果'})).not.toBeInTheDocument());expect(screen.queryByRole('button',{name:'查看详情 原任务'})).not.toBeInTheDocument()
})
it('applies completion date filters before paging and rejects reversed dates',async()=>{
 const row=(id:string,title:string)=>({item:{id:{value:id},title,status:'TODO',version:1,type:'TASK'},priority:'HIGH',startDate:null,dueDate:'2026-12-10'});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('a','初始任务')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('b','范围内任务')],nextCursor:'b'})).mockResolvedValueOnce(ok({items:[row('c','范围内后续')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('a','初始任务')],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,dueDateFilterEnabled:true}});await screen.findByText('初始任务');await fireEvent.update(screen.getByLabelText('计划完成日期起'),'2026-12-01');await fireEvent.update(screen.getByLabelText('计划完成日期止'),'2026-12-31');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await screen.findByText('范围内任务');await fireEvent.update(screen.getByLabelText('计划完成日期起'),'2027-01-01');await fireEvent.click(screen.getByRole('button',{name:'加载更早工作项'}));await screen.findByText('范围内后续');expect(String(fetcher.mock.calls[2]![0])).toContain('dueFrom=2026-12-01');expect(String(fetcher.mock.calls[2]![0])).toContain('dueTo=2026-12-31');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));expect(await screen.findByText('计划完成日期起不能晚于结束日期。')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3);expect(screen.getByText('范围内任务')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}));expect(screen.getByLabelText('计划完成日期起')).toHaveValue('');expect(screen.getByLabelText('计划完成日期止')).toHaveValue('')
})
it('shows priority and planned dates on project rows without opening each plan',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:1,type:'TASK'},entry={item,priority:'HIGH',startDate:'2026-12-01',dueDate:'2026-12-10'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string)=>{if(url.includes('/planned-page'))return ok({items:[entry],nextCursor:null});throw new Error(url)});vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true}});const row=(await screen.findByRole('button',{name:'查看详情 接口任务'})).closest('li')!;expect(row).toHaveTextContent('优先级：高');expect(row).toHaveTextContent('2026-12-10');expect(mock).toHaveBeenCalledTimes(1)
})
it('keeps plan data and applied filters when loading the next page',async()=>{
 const row=(id:string,title:string,priority:string)=>({item:{id:{value:id},title,status:'TODO',version:1,type:'TASK'},priority,startDate:null,dueDate:null});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('a','首次','NORMAL')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('a','首次','NORMAL')],nextCursor:'a'})).mockResolvedValueOnce(ok({items:[row('b','后续','URGENT')],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true}});await screen.findByText('首次');await fireEvent.update(screen.getByLabelText('工作项状态筛选'),'TODO');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更早工作项'}));expect((await screen.findByText('后续')).closest('li')).toHaveTextContent('优先级：紧急');expect(String(fetcher.mock.calls[2]![0])).toContain('status=TODO');expect(String(fetcher.mock.calls[2]![0])).toContain('before=a')
})
it('filters project work by priority on the server before pagination',async()=>{
 const row=(id:string,title:string)=>({item:{id:{value:id},title,status:'TODO',version:1,type:'TASK'},priority:'HIGH',startDate:null,dueDate:null});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('a','初始')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('b','高优先级')],nextCursor:'b'})).mockResolvedValueOnce(ok({items:[row('c','另一高优先级')],nextCursor:null})).mockResolvedValueOnce(ok({items:[row('a','初始')],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,priorityFilterEnabled:true}});await screen.findByText('初始');await fireEvent.update(screen.getByLabelText('项目工作项优先级筛选'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));expect(await screen.findByText('高优先级')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更早工作项'}));expect(await screen.findByText('另一高优先级')).toBeVisible();expect(String(fetcher.mock.calls[1]![0])).toContain('priority=HIGH');expect(String(fetcher.mock.calls[2]![0])).toContain('priority=HIGH');await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}));expect(screen.getByLabelText('项目工作项优先级筛选')).toHaveValue('ALL')
})
it('discards planned pages returned after the identity changes',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const row=(id:string,title:string)=>({item:{id:{value:id},title,status:'TODO',version:1,type:'TASK'},priority:'NORMAL',startDate:null,dueDate:null});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let calls=0;vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>{if((options?.headers as Record<string,string>)?.Authorization==='Bearer new')return ok({items:[row('n','新身份任务')],nextCursor:null});return ++calls===1?ok({items:[row('a','原任务')],nextCursor:'a'}):await delayed}));const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true}});await screen.findByText('原任务');await fireEvent.click(screen.getByRole('button',{name:'加载更早工作项'}));await view.rerender({accessToken:'new'});finish(ok({items:[row('secret','旧身份分页')],nextCursor:null}));expect(await screen.findByText('新身份任务')).toBeVisible();expect(screen.queryByText('旧身份分页')).not.toBeInTheDocument()
})
it('refreshes the applied iteration after changing a work item while preserving pending filters',async()=>{
 const item={id:{value:'i1'},title:'迭代任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let linked=true;const urls:string[]=[];const mock=vi.fn(async(url:string,init?:RequestInit)=>{urls.push(url);if(url.endsWith('/i1/iteration')&&init?.method==='PUT'){linked=false;return ok({revision:2,targetId:null,targetRevision:null,targetName:null})}if(url.endsWith('/i1/iteration'))return ok(linked?{revision:1,targetId:'it1',targetRevision:1,targetName:'迭代一'}:{revision:2,targetId:null,targetRevision:null,targetName:null});if(url.endsWith('/iterations/it1'))return ok({id:'it1',name:'迭代一',revision:1,status:'ACTIVE'});if(url.endsWith('/iterations'))return ok({items:[{id:'it1',name:'迭代一',revision:1,status:'ACTIVE'}],nextCursor:null});if(url.includes('/work-items/page'))return ok({items:linked?[item]:[],nextCursor:null});if(url.endsWith('/i1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok([item])});vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,iterationEnabled:true}});await screen.findByRole('button',{name:'查看详情 迭代任务'});await fireEvent.focus(screen.getByLabelText('迭代筛选'));await screen.findByRole('option',{name:'迭代一'});await fireEvent.update(screen.getByLabelText('迭代筛选'),'it1');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(screen.getByRole('button',{name:'查看详情 迭代任务'})).toBeEnabled());await fireEvent.update(screen.getByLabelText('工作项关键字'),'尚未应用');await fireEvent.click(screen.getByRole('button',{name:'查看详情 迭代任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置所属迭代'}));await waitFor(()=>expect(screen.getByLabelText('所属迭代')).toBeEnabled());await fireEvent.update(screen.getByLabelText('所属迭代'),'');await fireEvent.click(screen.getByRole('button',{name:'保存所属迭代'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看详情 迭代任务'})).not.toBeInTheDocument());expect(await screen.findByLabelText('工作项关键字')).toHaveValue('尚未应用');expect(urls.filter(x=>x.includes('/work-items/page')&&x.includes('iterationId=it1'))).toHaveLength(2)
})
it('filters work items by iteration together with status on the server',async()=>{
 const item={id:{value:'i1'},title:'迭代任务',status:'TODO',version:1,type:'TASK'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const mock=vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({items:[{id:'iter1',name:'第一迭代',status:'ACTIVE',revision:1}],nextCursor:null})).mockResolvedValueOnce(respond({items:[item],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,iterationEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 迭代任务'});await fireEvent.focus(screen.getByLabelText('迭代筛选'));await screen.findByRole('option',{name:'第一迭代'});await fireEvent.update(screen.getByLabelText('迭代筛选'),'iter1');await fireEvent.update(screen.getByLabelText('工作项状态筛选'),'TODO');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(3));expect(String(mock.mock.calls[2]![0])).toContain('iterationId=iter1');expect(String(mock.mock.calls[2]![0])).toContain('status=TODO')
})
it('loads further iteration choices without losing the current choice',async()=>{
 const item={id:{value:'i1'},title:'迭代任务',status:'TODO',version:1,type:'TASK'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const mock=vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({items:[{id:'a',name:'早期迭代'}],nextCursor:'a'})).mockResolvedValueOnce(respond({items:[{id:'b',name:'后续迭代'}],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,iterationEnabled:true}}); await fireEvent.click(await screen.findByText('筛选工作项'))
 await screen.findByRole('button',{name:'查看详情 迭代任务'});await fireEvent.focus(screen.getByLabelText('迭代筛选'));await screen.findByRole('option',{name:'早期迭代'});await fireEvent.update(screen.getByLabelText('迭代筛选'),'a');await fireEvent.click(screen.getByRole('button',{name:'更多迭代'}));expect(await screen.findByRole('option',{name:'后续迭代'})).toBeVisible();expect(screen.getByLabelText('迭代筛选')).toHaveValue('a');expect(String(mock.mock.calls[2]![0])).toContain('after=a')
})
it('shows primary work item actions inline with the list',async()=>{const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:1,type:'TASK'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:[item]})}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 接口任务'});expect(screen.getByRole('button',{name:'开始处理 接口任务'})).toBeVisible();expect(screen.getByRole('button',{name:'分派负责人 接口任务'})).toBeVisible();expect(screen.getByRole('button',{name:'更多操作 接口任务'})).toBeVisible()})
it('opens a work item from the shared tree view',async()=>{
 const parent={id:{value:'p1'},title:'父任务',status:'TODO',version:1,type:'TASK'},child={id:{value:'c1'},title:'子缺陷',status:'TODO',version:1,type:'DEFECT'};const details={version:1,details:{description:'子项说明',reproduction:'',expected:'',actual:''}};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([parent])).mockResolvedValueOnce(respond({items:[parent],nextCursor:null})).mockResolvedValueOnce(respond({items:[child],nextCursor:null})).mockResolvedValueOnce(respond(child)).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true}});await screen.findByRole('button',{name:'查看详情 父任务'});await fireEvent.click(screen.getByRole('button',{name:'工作项树'}));await fireEvent.click(await screen.findByRole('button',{name:'展开 父任务'}));await fireEvent.click(await screen.findByRole('button',{name:'子缺陷'}));expect(await screen.findByRole('dialog',{name:'子缺陷'})).toBeVisible()
})
it('opens a tree search result and returns to the search without changing list filters',async()=>{
 const parent={id:{value:'p1'},title:'父任务',status:'TODO',version:1,type:'TASK'},child={id:{value:'c1'},title:'深层缺陷',status:'TODO',version:1,type:'DEFECT'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.includes('/tree/roots'))return ok({items:[parent],nextCursor:null});if(url.includes('/page?keyword='))return ok({items:[child],nextCursor:null});if(url.endsWith('/c1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/c1/parent'))return ok({revision:0,parentId:null});if(url.endsWith('/c1/children'))return ok({items:[],nextCursor:null});if(url.endsWith('/c1'))return ok(child);return ok([parent])}));
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true}});await screen.findByRole('button',{name:'查看详情 父任务'});await fireEvent.click(screen.getByRole('button',{name:'工作项树'}));await screen.findByRole('button',{name:'父任务'});await fireEvent.update(screen.getByLabelText('搜索工作项树'),'深层');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'深层缺陷'}));expect(await screen.findByRole('dialog',{name:'深层缺陷'})).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}));expect(screen.getByLabelText('搜索工作项树')).toHaveValue('深层');expect(screen.getByRole('button',{name:'深层缺陷'})).toBeVisible();
})
it('preserves list filters and results when opening a tree item outside the filter',async()=>{
 const defect={id:{value:'d1'},title:'已筛选缺陷',status:'TODO',version:1,type:'DEFECT'},task={id:{value:'t1'},title:'树中任务',status:'TODO',version:1,type:'TASK'},details={version:1,details:{description:'任务描述',reproduction:'',expected:'',actual:''}};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([defect])).mockResolvedValueOnce(respond({items:[defect],nextCursor:null})).mockResolvedValueOnce(respond({items:[task],nextCursor:null})).mockResolvedValueOnce(respond(task)).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true}});await screen.findByRole('button',{name:'查看详情 已筛选缺陷'});await fireEvent.update(screen.getByLabelText('筛选工作项类型'),'DEFECT');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(screen.getByRole('button',{name:'工作项树'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'工作项树'}));await fireEvent.click(await screen.findByRole('button',{name:'树中任务'}));expect(await screen.findByRole('dialog',{name:'树中任务'})).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}));await fireEvent.click(screen.getByRole('button',{name:'列表'}));expect(screen.getByLabelText('筛选工作项类型')).toHaveValue('DEFECT');expect(screen.getByRole('button',{name:'查看详情 已筛选缺陷'})).toBeVisible()
})

it('protects an unfinished work item parent selection in the detail',async()=>{
 const item={id:{value:'i1'},title:'子任务',status:'TODO',version:1,type:'TASK'},parent={id:{value:'i2'},title:'父任务',status:'TODO',version:1,type:'TASK'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})).mockResolvedValueOnce(respond({items:[parent],nextCursor:null})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,hierarchyEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 子任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置上级工作项'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置上级工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'选择上级工作项 父任务'}));expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();expect(screen.getByLabelText('工作说明')).toBeDisabled()
})
it('preserves the parent selection and hides the project after permission is revoked',async()=>{
 const item={id:{value:'i1'},title:'受保护工作项',status:'TODO',version:1,type:'TASK'},parent={id:{value:'i2'},title:'父任务',status:'TODO',version:1,type:'TASK'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({version:1,details:{description:'敏感描述',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})).mockResolvedValueOnce(respond({items:[parent],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,hierarchyEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 受保护工作项'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置上级工作项'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置上级工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'选择上级工作项 父任务'}));await fireEvent.click(screen.getByRole('button',{name:'保存上级工作项'}));expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('i2');expect(screen.queryByText('受保护工作项')).not.toBeInTheDocument();expect(screen.queryByDisplayValue('敏感描述')).not.toBeInTheDocument()
})
it('opens a child work item directly from its parent detail',async()=>{
 const parent={id:{value:'p1'},title:'父任务',status:'TODO',version:1,type:'TASK'},child={id:{value:'c1'},title:'子任务',status:'TODO',version:1,type:'TASK'};const details={version:1,details:{description:'',reproduction:'',expected:'',actual:''}};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([parent])).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[child],nextCursor:null})).mockResolvedValueOnce(respond(child)).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 父任务'}));await fireEvent.click(await screen.findByRole('button',{name:'子任务'}));expect(await screen.findByRole('dialog',{name:'子任务'})).toBeVisible()
})
it('marks the list stale when a child work item is created in the detail',async()=>{
 const item={id:{value:'p1'},title:'父任务',status:'TODO',version:1,type:'TASK'},child={id:{value:'c1'},title:'子任务',status:'TODO',version:1,type:'TASK'};const details={version:1,details:{description:'',reproduction:'',expected:'',actual:''}};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[],nextCursor:null})).mockResolvedValueOnce(respond(child)).mockResolvedValueOnce(respond({revision:0,parentId:null})).mockResolvedValueOnce(respond({items:[child],nextCursor:null})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM','CREATE_WORK_ITEM']},compact:true,active:true,hierarchyEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 父任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'新建子工作项'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子工作项'}));await fireEvent.update(screen.getByLabelText('子工作项标题'),'子任务');await fireEvent.click(screen.getByRole('button',{name:'创建子工作项'}));expect(await screen.findByText(/工作项可能有变化/)).toBeVisible();expect(await screen.findByRole('button',{name:'子任务'})).toBeVisible()
})

it('protects a pending work item target version while the detail is open', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ revision: 0, targetId: null, targetName: null, targetRevision: null })).mockResolvedValueOnce(respond({ items: [{ id: 'v1', name: 'V1', status: 'PLANNED', revision: 1 }], nextCursor: null })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, targetVersionEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '设置目标版本' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '设置目标版本' }))
  await waitFor(() => expect(screen.getByLabelText('目标版本')).toBeEnabled())
  await fireEvent.update(screen.getByLabelText('目标版本'), 'v1')
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeDisabled()
  expect(screen.getByLabelText('工作说明')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '取消' }))
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeEnabled()
})

it('preserves a target selection and hides project data when access is revoked', async () => {
  const item = { id: { value: 'i1' }, title: '受保护任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '项目机密', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ revision: 0, targetId: null, targetName: null, targetRevision: null })).mockResolvedValueOnce(respond({ items: [{ id: 'v1', name: 'V1', status: 'PLANNED', revision: 1 }], nextCursor: null })).mockResolvedValueOnce({ok:false,status:403}))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, targetVersionEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 受保护任务' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '设置目标版本' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '设置目标版本' }))
  await waitFor(() => expect(screen.getByLabelText('目标版本')).toBeEnabled())
  await fireEvent.update(screen.getByLabelText('目标版本'), 'v1')
  await fireEvent.click(screen.getByRole('button', { name: '保存目标版本' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('v1')
  expect(screen.queryByText('受保护任务')).not.toBeInTheDocument()
  expect(screen.queryByDisplayValue('项目机密')).not.toBeInTheDocument()
})

it('protects a pending work item iteration while the detail is open', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ revision: 0, targetId: null, targetName: null, targetRevision: null })).mockResolvedValueOnce(respond({ items: [{ id: 'v1', name: '迭代一', status: 'PLANNED', revision: 1 }], nextCursor: null })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, iterationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '设置所属迭代' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '设置所属迭代' }))
  await waitFor(() => expect(screen.getByLabelText('所属迭代')).toBeEnabled())
  await fireEvent.update(screen.getByLabelText('所属迭代'), 'v1')
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeDisabled()
  expect(screen.getByLabelText('工作说明')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '取消' }))
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeEnabled()
})

it('prevents opening another work item while an iteration selection is unsaved',async()=>{
 const first={id:{value:'i1'},title:'当前任务',status:'TODO',version:1,type:'TASK'},second={...first,id:{value:'i2'},title:'另一任务'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/work-items'))return respond([first,second]);if(url.endsWith('/i1/details'))return respond({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/iteration'))return respond({revision:0,targetId:null,targetName:null,targetRevision:null});if(url.endsWith('/iterations'))return respond({items:[{id:'it1',name:'迭代一',status:'PLANNED',revision:1}],nextCursor:null});throw new Error(`unexpected ${url}`)});vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,iterationEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 当前任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置所属迭代'}));await waitFor(()=>expect(screen.getByLabelText('所属迭代')).toBeEnabled());await fireEvent.update(screen.getByLabelText('所属迭代'),'it1');expect(screen.getByRole('button',{name:'查看详情 另一任务'})).toBeDisabled();expect(screen.getByLabelText('所属迭代')).toHaveValue('it1');expect(fetcher.mock.calls.some(([url])=>String(url).endsWith('/i2/details'))).toBe(false)
})

it('preserves a iteration selection and hides project data when access is revoked', async () => {
  const item = { id: { value: 'i1' }, title: '受保护任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '项目机密', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ revision: 0, targetId: null, targetName: null, targetRevision: null })).mockResolvedValueOnce(respond({ items: [{ id: 'v1', name: '迭代一', status: 'PLANNED', revision: 1 }], nextCursor: null })).mockResolvedValueOnce({ok:false,status:403}))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, iterationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 受保护任务' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '设置所属迭代' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '设置所属迭代' }))
  await waitFor(() => expect(screen.getByLabelText('所属迭代')).toBeEnabled())
  await fireEvent.update(screen.getByLabelText('所属迭代'), 'v1')
  await fireEvent.click(screen.getByRole('button', { name: '保存所属迭代' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('v1')
  expect(screen.queryByText('受保护任务')).not.toBeInTheDocument()
  expect(screen.queryByDisplayValue('项目机密')).not.toBeInTheDocument()
})

it('hands a defect to verification and records a failed retest without closing it', async () => {
  const item = { id: { value: 'd1' }, title: '保存失败', status: 'IN_PROGRESS', version: 2, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const ready = { ...item, status: 'READY_FOR_TEST', version: 3 }; const failed = { ...item, status: 'IN_PROGRESS', version: 4 }
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 2, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce(respond(ready)).mockResolvedValueOnce(respond(failed))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM', 'VERIFY_DEFECT'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 保存失败' }))
  await fireEvent.click(await screen.findByRole('button', { name: '提交复测' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  expect(await within(screen.getByRole('dialog', { name: '保存失败' })).findByText('待复测')).toBeVisible()
  await fireEvent.update(screen.getByLabelText('复测说明'), '测试环境仍然失败')
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  expect(await screen.findByText('复测结果已记录。')).toBeVisible()
  expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({ expectedVersion: 2, reviewerIssuer: 'issuer', reviewerSubject: 'qa' })
  expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toMatchObject({ expectedVersion: 3, result: 'FAIL', notes: '测试环境仍然失败' })
})

it('does not offer verification to a project member without verification permission', async () => {
  const item = { id: { value: 'd1' }, title: '待复测缺陷', status: 'READY_FOR_TEST', version: 3, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 3, details: { description: '', reproduction: '', expected: '', actual: '' } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 待复测缺陷' }))
  await screen.findByRole('button', { name: '查看复测记录' })
  expect(screen.queryByRole('button', { name: '复测通过' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '复测未通过' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '撤回修复' })).not.toBeInTheDocument()
})

it('protects a selected reviewer from being lost while switching work items', async () => {
  const item = { id: { value: 'd1' }, title: '缺陷', status: 'IN_PROGRESS', version: 2, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 2, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 缺陷' }))
  await fireEvent.click(await screen.findByRole('button', { name: '提交复测' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeDisabled()
  expect(screen.getByLabelText('工作说明')).toBeDisabled()
})

it('keeps the selected reviewer for copying when the session expires during handoff', async () => {
  const item = { id: { value: 'd1' }, title: '缺陷', status: 'IN_PROGRESS', version: 2, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 2, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 缺陷' }))
  await fireEvent.click(await screen.findByRole('button', { name: '提交复测' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  await waitFor(() => expect(view.emitted('session-expired')).toBeTruthy())
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('qa')
})

it('clears the project contents and preserves the reviewer when handoff access is denied', async () => {
  const item = { id: { value: 'd1' }, title: '受保护缺陷', status: 'IN_PROGRESS', version: 2, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 2, details: { description: '敏感信息', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 受保护缺陷' }))
  await fireEvent.click(await screen.findByRole('button', { name: '提交复测' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('qa')
  expect(screen.queryByText('受保护缺陷')).not.toBeInTheDocument()
  expect(screen.queryByDisplayValue('敏感信息')).not.toBeInTheDocument()
})

it('keeps verification notes for copying if the session expires', async () => {
  const item = { id: { value: 'd1' }, title: '待复测缺陷', status: 'READY_FOR_TEST', version: 3, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 3, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'VERIFY_DEFECT'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 待复测缺陷' }))
  await fireEvent.update(await screen.findByLabelText('复测说明'), '测试环境 A 失败')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  await waitFor(() => expect(view.emitted('session-expired')).toBeTruthy())
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('测试环境 A 失败')
})

it('keeps the estimate draft in the work item detail and synchronizes its saved version', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }))
    .mockResolvedValueOnce(respond({ version: 1, hours: null })).mockResolvedValueOnce(respond({ ...item, version: 2 }))
    .mockResolvedValueOnce(respond({ ...item, version: 3 }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true, estimateEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '预计工时' }))
  await fireEvent.update(await screen.findByLabelText('预计工时（小时）'), '4')
  expect(screen.getByRole('button', { name: '关闭详情' })).toBeDisabled()
  expect(screen.getByLabelText('工作说明')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '保存估算' }))
  await screen.findByText('预计工时已保存。')
  await fireEvent.update(screen.getByLabelText('工作说明'), '实际工作')
  await fireEvent.click(screen.getByRole('button', { name: '保存详情' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(5))
  expect(JSON.parse(mock.mock.calls[4]![1].body as string).expectedVersion).toBe(2)
})

it('preserves an estimate draft for copying when the session expires', async () => {
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ version: 1, hours: null })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true, estimateEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '预计工时' }))
  await fireEvent.update(await screen.findByLabelText('预计工时（小时）'), '8')
  await fireEvent.click(screen.getByRole('button', { name: '保存估算' }))
  await waitFor(() => expect(view.emitted('session-expired')).toBeTruthy())
  await view.rerender({ accessToken: '' })
  const draft = (await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value
  expect(draft).toContain('预计小时'); expect(draft).toContain('8')
})

it('offers project actual time only when the project grants time-summary permission', async () => {
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ version: 1, hours: null })))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true, estimateEnabled: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '预计工时' }))
  await screen.findByLabelText('预计工时（小时）')
  expect(screen.queryByRole('button', { name: '查看工作项实际工时' })).not.toBeInTheDocument()
  await view.rerender({ selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'VIEW_PROJECT_TIME'] } })
  expect(screen.getByRole('button', { name: '查看工作项实际工时' })).toBeVisible()
})

it('loads the selected project list on entry and ignores responses from a previous identity', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce(respond([{ id: { value: 'new' }, title: '新身份工作项', status: 'TODO', version: 1 }]))
  vi.stubGlobal('fetch', mock)
  const view = render(WorkItemWorkspace, { props: { accessToken: 'old-token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(1))
  await view.rerender({ accessToken: 'new-token' })
  finish(respond([{ id: { value: 'old' }, title: '旧身份工作项', status: 'TODO', version: 1 }]))
  expect(await screen.findByText('新身份工作项')).toBeVisible()
  expect(screen.queryByText('旧身份工作项')).not.toBeInTheDocument()
  expect(mock).toHaveBeenCalledTimes(2)
})

it('keeps secondary work-item actions behind a disclosure in the project view', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: [item] }) }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  expect(await screen.findByRole('button', { name: '查看详情 接口任务' })).toBeVisible()
  expect(screen.getByRole('table', { name: '项目工作项' })).toBeVisible()
  expect(screen.getByRole('columnheader', { name: '负责人' })).toBeVisible()
  expect(screen.queryByRole('button', { name: '标记阻塞 接口任务' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '更多操作 接口任务' }))
  const block=screen.getByRole('button', { name: '标记阻塞 接口任务' });expect(block).toBeVisible()
  block.focus();await fireEvent.keyDown(block,{key:'Escape'});expect(screen.queryByRole('button',{name:'标记阻塞 接口任务'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'更多操作 接口任务'})).toHaveFocus()
  await fireEvent.click(screen.getByRole('button',{name:'更多操作 接口任务'}));await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 接口任务'}));expect(screen.getByLabelText('阻塞原因')).toBeVisible();expect(screen.getByRole('button',{name:'更多操作 接口任务'})).toHaveAttribute('aria-expanded','false')
})

it('opens a project item in a detail panel and protects unsaved edits', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '原说明', reproduction: '', expected: '', actual: '' } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  const opener = await screen.findByRole('button', { name: '查看详情 接口任务' })
  await fireEvent.click(opener)
  const panel = await screen.findByRole('dialog', { name: '接口任务' })
  const close = screen.getByRole('button', { name: '关闭详情' })
  expect(close).toHaveFocus()
  await fireEvent.update(screen.getByLabelText('工作说明'), '未保存的修改')
  expect(close).toBeDisabled()
  await fireEvent.keyDown(panel, { key: 'Escape' })
  expect(screen.getByLabelText('工作说明')).toHaveValue('未保存的修改')
  await fireEvent.click(screen.getByRole('button', { name: '放弃详情修改' }))
  await fireEvent.click(close)
  expect(screen.queryByRole('dialog', { name: '接口任务' })).not.toBeInTheDocument()
  expect(opener).toHaveFocus()
})

it('allows a user with update permission to advance work from its detail panel', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ ...item, status: 'IN_PROGRESS', version: 2 }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  const panel = await screen.findByRole('dialog', { name: '接口任务' })
  await fireEvent.update(within(panel).getByLabelText('工作说明'), '未保存内容')
  expect(within(panel).getByRole('button', { name: '开始处理' })).toBeDisabled()
  await fireEvent.click(within(panel).getByRole('button', { name: '放弃详情修改' }))
  await fireEvent.click(within(panel).getByRole('button', { name: '开始处理' }))
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({ expectedVersion: 1, status: 'IN_PROGRESS' })
  expect(await within(panel).findByText('进行中')).toBeVisible()
  expect(within(panel).getByRole('button', { name: '完成' })).toBeVisible()
})

it('registers work time in the detail panel and protects the draft from closing', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'IN_PROGRESS', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockImplementationOnce(async (_url: string, options: RequestInit) => {
    const request = JSON.parse(options.body as string)
    return respond({ ...request, workItemId: { value: request.workItemId }, version: 1, voided: false })
  })
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  const panel = await screen.findByRole('dialog', { name: '接口任务' })
  await fireEvent.click(within(panel).getByRole('button', { name: '登记工时' }))
  expect(within(panel).getByRole('heading', { name: '工时登记' })).toBeVisible()
  expect(within(panel).queryByText('登记当前工作项的实际工时，可查询本项目的个人记录。')).not.toBeInTheDocument()
  await fireEvent.update(within(panel).getByLabelText('工作日期'), '2026-11-19')
  await fireEvent.update(within(panel).getByLabelText('登记小时'), '2')
  expect(within(panel).getByRole('button', { name: '关闭详情' })).toBeDisabled()
  expect(screen.getByLabelText('筛选工作项类型')).toBeDisabled()
  expect(screen.getByRole('button', { name: '刷新列表' })).toBeDisabled()
  expect(screen.getByRole('button', { name: '应用筛选' })).toBeDisabled()
  await fireEvent.click(within(panel).getByRole('button', { name: '登记工时' }))
  await waitFor(() => expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({ workItemId: 'i1', workDate: '2026-11-19', hours: 2 }))
  expect(await within(panel).findByText('工时已登记。')).toBeVisible()
})

it('hides cached work items and preserves a time draft when time registration loses project access',async()=>{
 const item={id:{value:'i1'},title:'敏感接口任务',status:'IN_PROGRESS',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','LOG_TIME']},compact:true,active:true,timeEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 敏感接口任务'}));const panel=await screen.findByRole('dialog',{name:'敏感接口任务'});await fireEvent.click(within(panel).getByRole('button',{name:'登记工时'}));await fireEvent.update(within(panel).getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(within(panel).getByLabelText('登记小时'),'2');await fireEvent.update(within(panel).getByLabelText('工作内容'),'接口联调草稿');await fireEvent.click(within(panel).getByRole('button',{name:'登记工时'}));expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('接口联调草稿');expect(screen.queryByRole('button',{name:'查看详情 敏感接口任务'})).toBeNull();expect(screen.queryByRole('dialog',{name:'敏感接口任务'})).toBeNull()
})
it('hides cached work items if the project time view is denied',async()=>{
 const item={id:{value:'i1'},title:'项目敏感任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:403}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']},compact:true,active:true,timeEnabled:true}});await screen.findByRole('button',{name:'查看详情 项目敏感任务'});await fireEvent.click(screen.getByRole('button',{name:'项目工时管理'}));await fireEvent.click(await screen.findByRole('button',{name:'查看项目汇总'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看详情 项目敏感任务'})).toBeNull())
})
it('keeps a time-entry draft when another work-item detail is requested', async () => {
  const items = [{ id: { value: 'i1' }, title: '任务一', status: 'TODO', version: 1, type: 'TASK' }, { id: { value: 'i2' }, title: '任务二', status: 'TODO', version: 1, type: 'TASK' }]
  const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: items }) })
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '更多操作 任务一' }))
  await fireEvent.click(screen.getByRole('button', { name: '工时 任务一' }))
  await fireEvent.update(screen.getByLabelText('工作内容'), '尚未提交')
  await fireEvent.click(screen.getByRole('button', { name: '查看详情 任务二' }))
  expect(screen.getByRole('alert')).toHaveTextContent('请先保存或放弃')
  expect(screen.getByLabelText('工作内容')).toHaveValue('尚未提交')
  expect(mock).toHaveBeenCalledTimes(1)
})
it('closes its attachment preview when leaving the work item workspace',async()=>{
 const item={id:{value:'i1'},title:'附件任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/download')?{ok:true,status:200,blob:async()=>new Blob(['预览内容'])}:url.includes('work-item-attachments')?ok({items:[{id:'a',filename:'说明.txt',length:5,uploaderIssuer:'iss',uploaderSubject:'u',createdAt:'2026-11-22',canDelete:false}],nextCursor:null}):url.endsWith('/details')?ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item])));const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,attachmentsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 附件任务'}));await fireEvent.click(await screen.findByRole('button',{name:'预览附件 说明.txt'}));await screen.findByText('预览内容');await view.rerender({active:false});expect(screen.queryByRole('dialog',{name:'预览 说明.txt'})).not.toBeInTheDocument()
})
it('keeps a selected attachment safe when closing a work item detail',async()=>{
 const item={id:{value:'i1'},title:'附件任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('work-item-attachments')?ok({items:[],nextCursor:null}):url.endsWith('/details')?ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,attachmentsEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 附件任务'}));await screen.findByText('暂无附件。');await fireEvent.change(screen.getByLabelText('选择附件'),{target:{files:[new File(['hello'],'notes.txt',{type:'text/plain'})]}})
 expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();expect(screen.getByLabelText('工作说明')).toBeDisabled();expect(screen.getByRole('button',{name:'上传附件'})).toBeEnabled()
})

it('blocks creation while a time-entry draft is open and keeps the draft intact', async () => {
  const item = { id: { value: 'i1' }, title: '现有任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const fetcher = vi.fn().mockResolvedValueOnce(respond([item]))
  vi.stubGlobal('fetch', fetcher)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'CREATE_WORK_ITEM', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '新建工作项' }))
  await fireEvent.update(screen.getByLabelText('工作项标题'), '待创建任务')
  await fireEvent.click(screen.getByRole('button', { name: '更多操作 现有任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '工时 现有任务' }))
  await fireEvent.update(screen.getByLabelText('工作内容'), '需要保留的工时')
  expect(screen.getByRole('button', { name: '创建工作项' })).toBeDisabled()
  expect(screen.getByText('请先处理其他未保存的内容，再创建工作项。')).toBeVisible()
  await fireEvent.submit(screen.getByLabelText('工作项标题').closest('form')!)
  expect(fetcher).toHaveBeenCalledTimes(1)
  expect(screen.getByLabelText('工作内容')).toHaveValue('需要保留的工时')
})

it('preserves an unfinished time draft on session expiry without exposing it to the next account', async () => {
  const item = { id: { value: 'i1' }, title: '旧项目任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond([])))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'old-token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 旧项目任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '登记工时' }))
  await fireEvent.update(screen.getByLabelText('工作内容'), '待保留的工时草稿')
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('待保留的工时草稿')
  expect(screen.getByRole('button', { name: '重新登录' })).toBeVisible()
  await view.rerender({ accessToken: 'new-token' })
  await waitFor(() => expect(screen.queryByLabelText('未保存草稿')).not.toBeInTheDocument())
  expect(screen.queryByDisplayValue(/待保留的工时草稿/)).not.toBeInTheDocument()
})

it('keeps an already recovered draft if the session subsequently expires', async () => {
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, plan: { title: '任务', priority: 'NORMAL', startDate: null, dueDate: null } })).mockResolvedValueOnce({ ok: false, status: 403 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 任务' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '原先已恢复的草稿')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('原先已恢复的草稿')
  await view.rerender({ accessToken: '' })
  expect((screen.getByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('原先已恢复的草稿')
})

it('preserves a correction draft when its save reports an expired session', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const entry = { id: 'entry-1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', version: 1, voided: false }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }))
    .mockResolvedValueOnce(respond({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'alice' }], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '登记工时' }))
  await fireEvent.click(screen.getByRole('button', { name: '查看我的登记记录' }))
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 entry-1' }))
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3')
  await fireEvent.update(screen.getByLabelText('更正原因'), '补充实际工作')
  await fireEvent.update(screen.getByLabelText('更正后日期'), '2026-11-18')
  await fireEvent.update(screen.getByLabelText('更正后类型'), '设计')
  await fireEvent.update(screen.getByLabelText('更正后内容'), '未保存设计说明')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  await waitFor(() => expect(view.emitted('session-expired')).toBeTruthy())
  await view.rerender({ accessToken: '' })
  const draft = (await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value
  for (const value of ['补充实际工作', '2026-11-18', '设计', '未保存设计说明']) expect(draft).toContain(value)
})

it('retains an uncertain time submission for its original identity across reauthentication', async () => {
  sessionStorage.clear()
  const token = (subject: string) => `x.${btoa(JSON.stringify({ iss: 'issuer', sub: subject }))}.x`
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const details = { version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce({ ok: false, status: 401 })
    .mockResolvedValueOnce(respond([])).mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(details)).mockResolvedValueOnce(respond(['VIEW', 'LOG_TIME']))
  vi.stubGlobal('fetch', mock)
  const view = render(WorkItemWorkspace, { props: { accessToken: token('alice'), selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, compact: true, active: true, timeEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '登记工时' }))
  await fireEvent.update(screen.getByLabelText('工作日期'), '2026-11-19')
  await fireEvent.update(screen.getByLabelText('登记小时'), '2')
  await fireEvent.click(screen.getByRole('button', { name: '登记工时' }))
  await waitFor(() => expect(view.emitted('session-expired')).toBeTruthy())
  const submitted = JSON.parse(mock.mock.calls[2]![1].body as string)
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain(submitted.id)
  await view.rerender({ accessToken: token('bob') })
  await screen.findByText('当前筛选条件下暂无工作项。')
  expect(screen.queryByLabelText('未保存草稿')).not.toBeInTheDocument()
  await view.rerender({ accessToken: token('alice') })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await fireEvent.click(await screen.findByRole('button', { name: '登记工时' }))
  expect(await screen.findByRole('button', { name: '重试登记' })).toBeVisible()
  expect(mock.mock.calls[mock.mock.calls.length - 1]?.[0]).toContain('/my-permissions')
  expect(screen.getByText(new RegExp(submitted.id))).toBeVisible()
  sessionStorage.clear()
})

it('does not show a delayed work-item detail from a previous identity', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockReturnValueOnce(delayed).mockResolvedValueOnce(respond([item]))
  vi.stubGlobal('fetch', mock)
  const view = render(WorkItemWorkspace, { props: { accessToken: 'old-token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await view.rerender({ accessToken: 'new-token' })
  finish(respond({ version: 1, details: { description: '旧身份数据', reproduction: '', expected: '', actual: '' } }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  expect(screen.queryByText('旧身份数据')).not.toBeInTheDocument()
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})

it('allows copying a detail draft and reauthenticating inside the detail panel', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 1, details: { description: '原说明', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  const panel = await screen.findByRole('dialog', { name: '接口任务' })
  await fireEvent.update(within(panel).getByLabelText('工作说明'), '需要保留的输入')
  await fireEvent.click(within(panel).getByRole('button', { name: '保存详情' }))
  expect((await within(panel).findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('需要保留的输入')
  expect(view.emitted('session-expired')).toBeUndefined()
  await fireEvent.click(within(panel).getByRole('button', { name: '重新登录' }))
  expect(view.emitted('login-requested')).toHaveLength(1)
})

it('opens a specific work item from personal work without discarding an existing draft', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '接口开发', status: 'TODO', version: 1, type: 'TASK' }
  const mock = vi.fn().mockResolvedValueOnce(respond(item)).mockResolvedValueOnce(respond({ version: 1, details: { description: '说明', reproduction:'', expected:'', actual:'' } }))
  vi.stubGlobal('fetch', mock)
  let child: { openAssigned: (id: string) => Promise<boolean> } | null = null
  const Harness = defineComponent({ setup: () => () => h(WorkItemWorkspace, { accessToken:'token', selection:{tenant:'t',project:'p',name:'项目'}, ref:(v: unknown) => { child = v as typeof child } }) })
  render(Harness)
  await fireEvent.update(screen.getByLabelText('工作项标题'), '尚未保存')
  expect(await child!.openAssigned('i1')).toBe(false); expect(mock).not.toHaveBeenCalled()
  await fireEvent.update(screen.getByLabelText('工作项标题'), '')
  expect(await child!.openAssigned('i1')).toBe(true)
  await waitFor(() => expect(screen.getByDisplayValue('说明')).toBeVisible())
  expect(mock.mock.calls[0]![0]).toContain('/work-items/i1')
})

it('ignores a late personal work-item response from a previous account', async () => {
  let finish!: (response: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const fetchMock = vi.fn().mockReturnValueOnce(delayed)
  vi.stubGlobal('fetch', fetchMock)
  let child: { openAssigned: (id: string) => Promise<boolean> } | null = null
  const Harness = defineComponent({ props: { token: { type: String, required: true } }, setup: props => () => h(WorkItemWorkspace, { accessToken: props.token, selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, ref: (value: unknown) => { child = value as typeof child } }) })
  const view = render(Harness, { props: { token: 'old' } })
  const opening = child!.openAssigned('i1')
  await view.rerender({ token: 'new' })
  finish({ ok: true, json: async () => ({ success: true, result: { id: { value: 'i1' }, title: '旧身份资料', status: 'TODO', type: 'TASK', version: 1 } }) })
  expect(await opening).toBe(false)
  expect(fetchMock).toHaveBeenCalledTimes(1)
  expect(screen.queryByText('旧身份资料')).not.toBeInTheDocument()
})

it('ignores a delayed linked work item after its originating view changes', async () => {
  let finish!: (response: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const fetchMock = vi.fn().mockReturnValueOnce(delayed)
  vi.stubGlobal('fetch', fetchMock)
  let child: { openAssigned: (id: string, edit: undefined, registration: boolean, personal: boolean, current: () => boolean) => Promise<boolean> } | null = null
  const Harness = defineComponent({ setup: () => () => h(WorkItemWorkspace, { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, ref: (value: unknown) => { child = value as typeof child } }) })
  render(Harness)
  let active = true
  const opening = child!.openAssigned('i1', undefined, false, false, () => active)
  active = false
  finish({ ok: true, json: async () => ({ success: true, result: { id: { value: 'i1' }, title: '已离开页面的缺陷', status: 'TODO', type: 'DEFECT', version: 1 } }) })
  expect(await opening).toBe(false)
  expect(fetchMock).toHaveBeenCalledTimes(1)
  expect(screen.queryByRole('dialog', { name: '已离开页面的缺陷' })).not.toBeInTheDocument()
})

it('opens time entry for a work item and protects an unfinished draft from project switching', async () => {
  const item = { id: { value: 'i1' }, title: '开发接口', status: 'TODO', type: 'TASK', version: 1 }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [item] }) }))
  let child: { canSwitchProject: () => boolean } | null = null
  const Harness = defineComponent({ setup: () => () => h(WorkItemWorkspace, { accessToken: 'token', timeEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'LOG_TIME'] }, ref: (instance: unknown) => { child = instance as typeof child } }) })
  render(Harness)
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '工时 开发接口' }))
  await fireEvent.update(screen.getByLabelText('工作内容'), '接口实现')
  await waitFor(() => expect(child!.canSwitchProject()).toBe(false))
  expect(screen.getByRole('button', { name: '关闭' })).toBeDisabled()
})
it('passes project time drilldown filters to the time panel',async()=>{
 const calls:string[]=[];const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{calls.push(url);return url.includes('/summary')?ok({entryCount:0,hours:0,people:[],workItems:[],activities:[]}):ok({items:[],nextCursor:null})}));let child:{openProjectTime:(range:{from:string;to:string;activity:string;activeOnly:boolean})=>boolean}|null=null;const Harness=defineComponent({setup:()=>()=>h(WorkItemWorkspace,{accessToken:'token',timeEnabled:true,timeActivityFilterEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']},ref:(instance:unknown)=>{child=instance as typeof child}})});render(Harness);await waitFor(()=>expect(child).not.toBeNull());expect(child!.openProjectTime({from:'2026-11-01',to:'2026-11-30',activity:'研发',activeOnly:true})).toBe(true);expect(await screen.findByText(/项目有效工时：0 小时/)).toBeVisible();for(const url of calls.filter(url=>url.includes('/time-entries/'))){const q=new URL(url,'http://localhost').searchParams;expect(q.get('activity')).toBe('研发');expect(q.get('activeOnly')).toBe('true')}
})
it('returns from a work item to the applied project time range',async()=>{
 const id='11111111-1111-1111-1111-111111111111',calls:string[]=[],ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:id},title:'开发接口',status:'TODO',type:'TASK',version:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{calls.push(url);if(url.includes('/work-items/titles'))return ok({[id]:'开发接口'});if(url.includes('/time-entries/summary'))return ok({entryCount:1,hours:2,people:[],workItems:[{workItemId:id,hours:2,entryCount:1}],activities:[]});if(url.includes('/time-entries/project-page'))return ok({items:[],nextCursor:null});if(url.endsWith('/details'))return ok({version:1,details:{description:'说明',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/'+id))return ok(item);return ok([])}))
 let child:{openProjectTime:(range:{from:string;to:string})=>boolean}|null=null;const Harness=defineComponent({setup:()=>()=>h(WorkItemWorkspace,{accessToken:'token',timeEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']},ref:(instance:unknown)=>{child=instance as typeof child}})});render(Harness);await waitFor(()=>expect(child).not.toBeNull());expect(child!.openProjectTime({from:'2026-11-01',to:'2026-11-30'})).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:`打开工作项 ${id}`}));await waitFor(()=>expect(screen.getByRole('button',{name:'查看详情 开发接口'})).toHaveTextContent('收起详情'));await fireEvent.click(screen.getByRole('button',{name:'查看详情 开发接口'}));await waitFor(()=>expect(calls.filter(url=>url.includes('/time-entries/summary')&&url.includes('from=2026-11-01'))).toHaveLength(2))
})
it('opens project time management without requiring a work item', async () => {
  const mock = vi.fn().mockImplementation(async (url: string) => ({ ok: true, json: async () => ({ success: true, result: url.includes('/summary') ? { entryCount: 0, hours: 0, people: [], workItems: [], activities: [] } : { items: [], nextCursor: null } }) }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', timeEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'VIEW_PROJECT_TIME'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '项目工时管理' }))
  expect(screen.queryByRole('button', { name: '登记工时' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  expect(await screen.findByText(/项目有效工时：0 小时/)).toBeVisible()
})

it('marks only the matching project list as potentially changed without overwriting a draft', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([])).mockResolvedValueOnce(respond([]))
  vi.stubGlobal('fetch', mock)
  let child: { notifyExternalTasks: (scope: { tenant: string; project: string }) => void } | null = null
  const Harness = defineComponent({ setup: () => () => h(WorkItemWorkspace, { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, ref: (instance: unknown) => { child = instance as typeof child } }) })
  render(Harness)
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(screen.getByLabelText('工作项标题'), '尚未保存的任务')
  child!.notifyExternalTasks({ tenant: 'a', project: 'other' }); await nextTick()
  await waitFor(() => expect(screen.queryByText(/工作项可能有变化/)).not.toBeInTheDocument())
  child!.notifyExternalTasks({ tenant: 'a', project: 'p' }); await nextTick()
  expect(screen.getByText(/工作项可能有变化/)).toBeVisible()
  expect(screen.getByLabelText('工作项标题')).toHaveValue('尚未保存的任务')
  expect(mock).toHaveBeenCalledTimes(1)
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await waitFor(() => expect(screen.queryByText(/工作项可能有变化/)).not.toBeInTheDocument())
  expect(screen.getByLabelText('工作项标题')).toHaveValue('尚未保存的任务')
})

it('keeps the refresh warning when an external change arrives during a list request', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  let finish!: (result: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  const mock = vi.fn().mockResolvedValueOnce(respond([])).mockReturnValueOnce(pending)
  vi.stubGlobal('fetch', mock)
  let child: { notifyExternalTasks: (scope: { tenant: string; project: string }) => void } | null = null
  const Harness = defineComponent({ setup: () => () => h(WorkItemWorkspace, { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, ref: (instance: unknown) => { child = instance as typeof child } }) })
  render(Harness)
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '查看工作项' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(2))
  child!.notifyExternalTasks({ tenant: 'a', project: 'p' }); await nextTick()
  finish(respond([]))
  await waitFor(() => expect(screen.getByRole('button', { name: '查看工作项' })).toBeEnabled())
  expect(screen.getByText(/工作项可能有变化/)).toBeVisible()
})

it('hides the resume explanation action for older services',async()=>{const item={id:{value:'i1'},title:'等待接口',status:'BLOCKED',type:'TASK',version:2};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:[item]})}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'}}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await screen.findByRole('button',{name:'恢复处理 等待接口'});expect(screen.queryByRole('button',{name:'恢复并记录说明 等待接口'})).not.toBeInTheDocument()})
it('preserves a resume explanation if project access is revoked',async()=>{const item={id:{value:'i1'},title:'等待接口',status:'BLOCKED',type:'TASK',version:2};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:[item]})}).mockResolvedValueOnce({ok:false,status:403}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},resumeReasonEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'恢复并记录说明 等待接口'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'依赖已开放');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('依赖已开放');expect(screen.queryByRole('button',{name:'查看详情 等待接口'})).not.toBeInTheDocument()})
it('keeps a resume explanation after a concurrent update',async()=>{const item={id:{value:'i1'},title:'等待接口',status:'BLOCKED',type:'TASK',version:2};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({...item,version:3})));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},resumeReasonEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'恢复并记录说明 等待接口'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'接口已验证');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));expect(await screen.findByText('工作项已更新，请核对最新状态后再提交。')).toBeVisible();expect(screen.getByLabelText('恢复说明')).toHaveValue('接口已验证');expect(screen.getByRole('button',{name:'确认恢复'})).toBeEnabled()})
it('retries an uncertain blocker request with the same id and reloads current state',async()=>{
 const item={id:{value:'i1'},title:'等待接口',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({...item,status:'BLOCKED',version:2})).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:3}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'标记阻塞 等待接口'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'依赖接口未开放');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));expect(await screen.findByText('状态结果尚未确认，请重试同一请求。')).toBeVisible();expect(screen.getByLabelText('阻塞原因')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试状态变更'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(4));expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toEqual(JSON.parse(mock.mock.calls[2]![1].body as string));expect(await screen.findByText('进行中')).toBeVisible()
})
it('does not expose a late blocker result after the identity changes',async()=>{
 const item={id:{value:'i1'},title:'旧身份任务',status:'TODO',type:'TASK',version:1};let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(pending).mockResolvedValue(ok([]));vi.stubGlobal('fetch',mock);const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'标记阻塞 旧身份任务'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'敏感原因');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));await view.rerender({accessToken:'new'});finish(ok({...item,status:'BLOCKED',version:2}));await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧身份任务')).not.toBeInTheDocument();expect(screen.queryByText('已记录阻塞原因')).not.toBeInTheDocument()
})
it('records an explanation when resuming blocked work',async()=>{
 const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'等待接口',status:'BLOCKED',type:'TASK',version:2};const mock=vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({...item,status:'IN_PROGRESS',version:3})).mockResolvedValueOnce(respond([{version:3,from:'BLOCKED',to:'IN_PROGRESS',actorSubject:'同事',occurredAt:'2026-11-19T02:00:00Z',reason:'接口已验证'}]));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},resumeReasonEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'恢复并记录说明 等待接口'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'接口已验证');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));await fireEvent.click(await screen.findByRole('button',{name:'查看记录 等待接口'}));expect(await screen.findByText(/接口已验证/)).toBeVisible();expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({expectedVersion:2,status:'IN_PROGRESS',reason:'接口已验证'})
})
it('records a blocker with a reason and resumes the work item', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '等待接口', status: 'TODO', type: 'TASK', version: 1 }
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ ...item, status: 'BLOCKED', version: 2 }))
    .mockResolvedValueOnce(respond({ ...item, status: 'IN_PROGRESS', version: 3 }))
    .mockResolvedValueOnce(respond([{ version: 2, from: 'TODO', to: 'BLOCKED', actorSubject: '同事', occurredAt: '2026-11-19T02:00:00Z', reason: '接口尚未开放' }]))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '标记阻塞 等待接口' }))
  expect(screen.getByRole('button', { name: '确认阻塞' })).toBeDisabled()
  await fireEvent.update(screen.getByLabelText('阻塞原因'), '接口尚未开放')
  await fireEvent.click(screen.getByRole('button', { name: '确认阻塞' }))
  await fireEvent.click(await screen.findByRole('button', { name: '恢复处理 等待接口' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看记录 等待接口' }))
  expect(await screen.findByText(/接口尚未开放/)).toBeVisible()
  expect(JSON.parse(mock.mock.calls[1]?.[1].body as string)).toMatchObject({ status: 'BLOCKED', reason: '接口尚未开放', expectedVersion: 1 })
})

it('keeps a blocker reason available when project access is revoked', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '等待接口', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '标记阻塞 等待接口' }))
  await fireEvent.update(screen.getByLabelText('阻塞原因'), '重要依赖暂不可用')
  await fireEvent.click(screen.getByRole('button', { name: '确认阻塞' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('重要依赖暂不可用')
})

it('selects an authorized project member for the assignee filter', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([])).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer-a', subject: 'alex' }], incomplete: false }))
    .mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('搜索负责人'), 'ale')
  await fireEvent.click(screen.getByRole('button', { name: '搜索项目成员' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择成员 alex（issuer-a）' }))
  expect(screen.getByLabelText('负责人账号筛选')).toHaveValue('alex')
  expect(screen.getByLabelText('负责人身份签发方筛选')).toHaveValue('issuer-a')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  const url = new URL(mock.mock.calls[2]?.[0] as string, 'http://localhost')
  expect(url.searchParams.get('assigneeIssuer')).toBe('issuer-a')
  expect(url.searchParams.get('assigneeSubject')).toBe('alex')
})

it('shows readable and disambiguated assignees in the compact filter and clears only that filter',async()=>{
 const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),alice={issuer:'issuer-a',subject:'id-1',displayName:'李明'},other={issuer:'issuer-a',subject:'id-2',displayName:'李明'}
 const fetcher=vi.fn(async(path:string)=>path.includes('/members/choices')?respond({members:[alice,other],incomplete:false}):path.includes('/work-items/page')?respond({items:[],nextCursor:null}):respond([]));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}}); await fireEvent.click(await screen.findByText('筛选工作项'))
 await screen.findByLabelText('搜索负责人');await fireEvent.update(screen.getByLabelText('工作项关键字'),'接口');await fireEvent.update(screen.getByLabelText('搜索负责人'),'李明');await fireEvent.click(screen.getByRole('button',{name:'搜索项目成员'}))
 const first=await screen.findByRole('button',{name:'选择成员 李明 · id-1（issuer-a）'});expect(screen.getByRole('button',{name:'选择成员 李明 · id-2（issuer-a）'})).toBeVisible();await fireEvent.click(first)
 expect(screen.getByText(/负责人：李明 · id-1/)).toBeVisible();expect(screen.getByLabelText('搜索负责人')).toHaveValue('');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(fetcher.mock.calls.some(([path])=>path.includes('assigneeSubject=id-1'))).toBe(true))
 await fireEvent.click(screen.getByRole('button',{name:'清除负责人筛选'}));expect(screen.getByLabelText('工作项关键字')).toHaveValue('接口');expect(screen.queryByRole('button',{name:'清除负责人筛选'})).toBeNull()
})
it('does not retain a selected assignee name across project changes',async()=>{
 const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.includes('/members/choices')?respond({members:[{issuer:'issuer',subject:'user',displayName:'甲项目成员'}],incomplete:false}):path.includes('/work-items/page')?respond({items:[],nextCursor:null}):respond([])))
 const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目甲',permissions:['VIEW']},compact:true,active:true}}); await fireEvent.click(await screen.findByText('筛选工作项'));await screen.findByLabelText('搜索负责人');await fireEvent.click(screen.getByRole('button',{name:'搜索项目成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成员 甲项目成员（issuer）'}));expect(screen.getByText(/负责人：甲项目成员/)).toBeVisible()
 await view.rerender({selection:{tenant:'t',project:'other',name:'项目乙',permissions:['VIEW']}});await waitFor(()=>expect(screen.queryByText(/负责人：甲项目成员/)).toBeNull())
})

it('shows the local assignee name for a saved work item',async()=>{
 const id='11111111-1111-4111-8111-111111111111';const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/members/local-names')?respond({[id]:'developer'}):respond([{id:{value:'item'},title:'任务',status:'TODO',version:1,assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}])))
 render(WorkItemWorkspace,{props:{accessToken:'token',localNamesEnabled:true,selection:{tenant:'t',project:'p',name:'项目'}}})
 await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));expect(await screen.findByText(/负责人：developer/)).toBeVisible()
})

it('selects an eligible project member when assigning a work item', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', type: 'TASK', version: 1 }
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer-a', subject: 'alex' }], incomplete: false }))
    .mockResolvedValueOnce(respond({ ...item, version: 2, assigneeIssuer: 'issuer-a', assigneeSubject: 'alex' }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分派负责人 任务' }))
  await fireEvent.update(screen.getByLabelText('搜索可分派成员'), 'ale')
  await fireEvent.click(screen.getByRole('button', { name: '搜索可分派成员' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分派给 alex（issuer-a）' }))
  await fireEvent.click(screen.getByRole('button', { name: '保存负责人' }))
  await waitFor(() => expect(JSON.parse(mock.mock.calls[2]?.[1].body as string)).toMatchObject({ issuer: 'issuer-a', subject: 'alex', expectedVersion: 1 }))
})

it('applies status, exact assignee identity and literal keyword on the server', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([])).mockResolvedValueOnce(respond({ items: [{ id: { value: 'd1' }, title: '修复 100%', status: 'TODO', type: 'DEFECT', version: 1 }], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('工作项状态筛选'), 'TODO')
  await fireEvent.update(screen.getByLabelText('负责人身份签发方筛选'), 'issuer-a')
  await fireEvent.update(screen.getByLabelText('负责人账号筛选'), 'alex')
  await fireEvent.update(screen.getByLabelText('工作项关键字'), '100%')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(await screen.findByText('修复 100%')).toBeVisible()
  const url = new URL(mock.mock.calls[1]?.[0] as string, 'http://localhost')
  expect(Object.fromEntries(url.searchParams)).toMatchObject({ status: 'TODO', assigneeIssuer: 'issuer-a', assigneeSubject: 'alex', keyword: '100%' })
})

it('does not run an ambiguous assignee filter with an incomplete identity', async () => {
  const mock = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [] }) })
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('负责人账号筛选'), 'alex')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('同时填写')
  expect(mock).toHaveBeenCalledTimes(1)
})

it('clears all filters and reloads the unfiltered list', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([])).mockResolvedValueOnce(respond({ items: [], nextCursor: null })).mockResolvedValueOnce(respond([]))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('工作项关键字'), '待处理')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(2))
  await waitFor(() => expect(screen.getByRole('button', { name: '清除筛选' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  expect(screen.getByLabelText('工作项关键字')).toHaveValue('')
  expect(mock.mock.calls[2]?.[0]).not.toContain('/page?')
})

it('continues pagination with the applied filter when an input is edited', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([]))
    .mockResolvedValueOnce(respond({ items: [{ id: { value: 'd1' }, title: '旧关键字结果', status: 'TODO', type: 'TASK', version: 1 }], nextCursor: 'd1' }))
    .mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('工作项关键字'), '旧')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  await screen.findByText('旧关键字结果')
  await fireEvent.update(screen.getByLabelText('工作项关键字'), '新')
  await fireEvent.click(screen.getByRole('button', { name: '加载更早工作项' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  const url = new URL(mock.mock.calls[2]?.[0] as string, 'http://localhost')
  expect(url.searchParams.get('keyword')).toBe('旧')
})

it('searches the full project by type and loads older work items', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const task = { id: { value: 'task' }, title: '新任务', status: 'TODO', type: 'TASK', version: 1 }
  const defect = { id: { value: 'd1' }, title: '早期缺陷', status: 'TODO', type: 'DEFECT', version: 1 }
  const older = { id: { value: 'd2' }, title: '更早缺陷', status: 'TODO', type: 'DEFECT', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([task]))
    .mockResolvedValueOnce(respond({ items: [defect], nextCursor: 'd1' }))
    .mockResolvedValueOnce(respond({ items: [older], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await screen.findByText('新任务')
  await fireEvent.update(screen.getByLabelText('筛选工作项类型'), 'DEFECT')
  expect(fetchMock).toHaveBeenCalledTimes(1)
  expect(screen.getByText('新任务')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(await screen.findByText('早期缺陷')).toBeVisible()
  expect(fetchMock.mock.calls[1]?.[0]).toContain('type=DEFECT')
  await fireEvent.click(screen.getByRole('button', { name: '加载更早工作项' }))
  expect(await screen.findByText('更早缺陷')).toBeVisible()
  expect(screen.getByText('早期缺陷')).toBeVisible()
  expect(fetchMock.mock.calls[2]?.[0]).toContain('before=d1')
})

it('applies the pending keyword filter with Enter like the requirement list', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([{ id: { value: 't1' }, title: '原任务', status: 'TODO', type: 'TASK', version: 1 }])).mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByRole('button', { name: '查看详情 原任务' })
  const field = screen.getByLabelText('工作项关键字')
  await fireEvent.update(field, '登录')
  await fireEvent.keyDown(field, { key: 'Enter' })
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(2))
  expect(mock.mock.calls[1]?.[0]).toContain('keyword=')
})

it('keeps loaded pages when an older item has a concurrent status update', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const recent = Array.from({ length: 100 }, (_, i) => ({ id: { value: `r${i}` }, title: `新任务${i}`, status: 'TODO', type: 'TASK', version: 1 }))
  const older = { id: { value: 'old' }, title: '历史任务', status: 'TODO', type: 'TASK', version: 1 }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond(recent)).mockResolvedValueOnce(respond({ items: [older], nextCursor: null }))
    .mockResolvedValueOnce({ ok: false, status: 409 }).mockResolvedValueOnce(respond({ ...older, status: 'IN_PROGRESS', version: 2 })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByText('加载更早工作项', { selector: 'button' }))
  const olderRow = (await screen.findByText('历史任务', { selector: 'strong' })).closest('li')!
  await fireEvent.click(within(olderRow).getByRole('button', { name: '开始处理 历史任务' }))
  expect(await within(olderRow).findByRole('button', { name: '完成 历史任务' })).toBeVisible()
  expect(screen.getByText('新任务0')).toBeVisible()
}, 15000)

it('restores the previously applied filter if a new filter request fails', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockRejectedValueOnce(new Error('network')))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.update(await screen.findByLabelText('筛选工作项类型'), 'DEFECT')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.getByLabelText('筛选工作项类型')).toHaveValue('ALL')
  expect(screen.getByRole('button', { name: '查看计划 任务' })).toBeVisible()
})

it('loads older comments without discarding the current page or a draft', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const comment = (id: string, body: string) => ({ id, body, actorSubject: '成员', createdAt: '2026-11-19T02:00:00Z' })
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce(respond({ items: [comment('c2', '较新')], nextCursor: 'c2' }))
    .mockResolvedValueOnce(respond({ items: [comment('c1', '较早')], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '尚未发表的草稿')
  await fireEvent.click(await screen.findByRole('button', { name: '加载更早评论' }))
  expect(await screen.findByText('较早')).toBeVisible()
  expect(screen.getByText('较新')).toBeVisible()
  expect(screen.getByLabelText('评论内容')).toHaveValue('尚未发表的草稿')
  expect(screen.queryByRole('button', { name: '加载更早评论' })).not.toBeInTheDocument()
  expect(fetchMock.mock.calls[2]?.[0]).toContain('before=c2')
})

it('keeps loaded history after posting a comment', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const comment = (id: string, body: string) => ({ id, body, actorSubject: '成员', createdAt: '2026-11-19T02:00:00Z' })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce(respond({ items: [comment('c2', '已加载的记录')], nextCursor: 'c2' }))
    .mockResolvedValueOnce(respond(comment('c3', '刚发表的记录'))))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '刚发表的记录')
  await fireEvent.click(screen.getByRole('button', { name: '发表评论' }))
  expect(await screen.findByText('刚发表的记录')).toBeVisible()
  expect(screen.getByText('已加载的记录')).toBeVisible()
  expect(screen.getByRole('button', { name: '加载更早评论' })).toBeVisible()
})

it('lists and adds comments to a work item without changing its version', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', type: 'TASK', version: 1 }
  const comment = { id: 'c1', body: '请核对', actorSubject: '同事', createdAt: '2026-11-19T02:00:00Z' }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
    .mockResolvedValueOnce(respond(comment))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '请核对')
  await fireEvent.click(screen.getByRole('button', { name: '发表评论' }))
  expect(await screen.findByText('请核对')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ body: '请核对' })
})

it('retries an uncertain comment submission with the original request id', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
    .mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(respond({ id: 'c1', body: '保留内容', actorSubject: '同事', createdAt: '2026-11-19T02:00:00Z' }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '保留内容')
  await fireEvent.click(screen.getByRole('button', { name: '发表评论' }))
  await fireEvent.click(await screen.findByRole('button', { name: '重试发表评论' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(4))
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string).id).toBe(JSON.parse(fetchMock.mock.calls[3]?.[1].body as string).id)
})

it('allows copying an unsent comment before reauthentication', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce(respond({ items: [], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '需要保存的评论')
  await fireEvent.click(screen.getByRole('button', { name: '发表评论' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('需要保存的评论')
  expect(view.emitted('session-expired')).toBeUndefined()
})

it('prevents changing the project while a comment draft exists', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }])).mockResolvedValueOnce(respond({ items: [], nextCursor: null })))
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  await fireEvent.update(await screen.findByLabelText('评论内容'), '未保存')
  expect(screen.getByLabelText('工作项项目标识')).toBeDisabled()
  expect(screen.getByRole('button', { name: '查看工作项' })).toBeDisabled()
})

it('lets a read-only member view comments without offering a submit form', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce(respond({ items: [{ id: 'c1', body: '查看记录', actorSubject: '同事', createdAt: '2026-11-19T02:00:00Z' }], nextCursor: null })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看评论 任务' }))
  expect(await screen.findByText('查看记录')).toBeVisible()
  expect(screen.queryByLabelText('评论内容')).not.toBeInTheDocument()
})

it('edits a work item title, priority, and planned dates', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '原任务', status: 'TODO', type: 'TASK', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item]))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '原任务', priority: 'NORMAL', startDate: null, dueDate: null } }))
    .mockResolvedValueOnce(respond({ ...item, title: '新任务', version: 2 }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 原任务' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '新任务')
  await fireEvent.update(screen.getByLabelText('优先级'), 'HIGH')
  await fireEvent.update(screen.getByLabelText('计划开始日期'), '2026-11-20')
  await fireEvent.update(screen.getByLabelText('计划结束日期'), '2026-11-25')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  await waitFor(() => expect(screen.getByText('计划已保存')).toBeVisible())
  expect(screen.getByText('新任务')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedVersion: 1, priority: 'HIGH', startDate: '2026-11-20', dueDate: '2026-11-25' })
})

it('preserves a local plan draft when authorization is revoked during saving', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '原任务', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '原任务', priority: 'NORMAL', startDate: null, dueDate: null } }))
    .mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 原任务' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '重要的未保存输入')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无权访问')
  expect((screen.getByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('重要的未保存输入')
})

it('lets the user copy an unsaved draft before reauthentication', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '任务', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '任务', priority: 'NORMAL', startDate: null, dueDate: null } }))
    .mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 任务' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '需要保留的输入')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('需要保留的输入')
  expect(view.emitted('session-expired')).toBeUndefined()
  await fireEvent.click(screen.getByRole('button', { name: '重新登录' }))
  expect(view.emitted('login-requested')).toHaveLength(1)
})

it('preserves a new work item draft if login expires during creation', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 401 }))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('工作项标题'), '尚未提交的新工作项')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('尚未提交的新工作项')
  expect((screen.getByLabelText('未保存草稿') as HTMLTextAreaElement).value).toMatch(/请求编号：[0-9a-f-]{36}/)
  expect(view.emitted('session-expired')).toBeUndefined()
})

it('allows comparing a conflicted plan with the latest version without losing the draft', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '原任务', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '原任务', priority: 'NORMAL', startDate: null, dueDate: null } }))
    .mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(respond({ version: 2, plan: { title: '同事更新', priority: 'HIGH', startDate: null, dueDate: null } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 原任务' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新计划' }))
  expect(await screen.findByText(/同事更新/)).toBeVisible()
  expect(screen.getByLabelText('计划标题')).toHaveValue('我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '基于最新版本继续编辑' }))
  expect(screen.getByLabelText('计划标题')).toHaveValue('我的修改')
  expect(screen.getByLabelText('优先级')).toHaveValue('HIGH')
})

it('prevents editing the detail form while an open plan has unsaved changes', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '事项', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '事项', priority: 'NORMAL', startDate: null, dueDate: null } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 事项' }))
  await screen.findByLabelText('工作说明')
  await fireEvent.click(screen.getByRole('button', { name: '查看计划 事项' }))
  await fireEvent.update(await screen.findByLabelText('计划标题'), '待保存的计划')
  expect(screen.getByLabelText('工作说明')).toBeDisabled()
})

it('rejects an inverted date range without sending an update', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '计划事项', status: 'TODO', type: 'TASK', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, plan: { title: '计划事项', priority: 'NORMAL', startDate: null, dueDate: null } }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看计划 计划事项' }))
  await fireEvent.update(await screen.findByLabelText('计划开始日期'), '2026-11-25')
  await fireEvent.update(screen.getByLabelText('计划结束日期'), '2026-11-20')
  await fireEvent.click(screen.getByRole('button', { name: '保存计划' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('结束日期不能早于开始日期')
  expect(fetchMock).toHaveBeenCalledTimes(2)
})

it('edits defect reproduction and expected and actual results', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const defect = { id: { value: 'd1' }, title: '保存失败', status: 'TODO', type: 'DEFECT', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([defect]))
    .mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }))
    .mockResolvedValueOnce(respond({ ...defect, version: 2 }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 保存失败' }))
  await fireEvent.update(await screen.findByLabelText('复现步骤'), '点击保存')
  await fireEvent.update(screen.getByLabelText('期望结果'), '保存成功')
  await fireEvent.update(screen.getByLabelText('实际结果'), '页面无响应')
  await fireEvent.click(screen.getByRole('button', { name: '保存详情' }))
  await waitFor(() => expect(screen.getByText('详情已保存')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedVersion: 1, reproduction: '点击保存', expected: '保存成功', actual: '页面无响应' })
})

it('keeps unsaved defect details after a concurrent update', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'd1' }, title: '缺陷', status: 'TODO', type: 'DEFECT', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } }))
    .mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(respond({ version: 2, details: { description: '', reproduction: '同事的步骤', expected: '', actual: '' } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 缺陷' }))
  await fireEvent.update(await screen.findByLabelText('复现步骤'), '未保存的步骤')
  await fireEvent.click(screen.getByRole('button', { name: '保存详情' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('工作项已被修改')
  expect(screen.getByLabelText('复现步骤')).toHaveValue('未保存的步骤')
  await fireEvent.click(screen.getByRole('button', { name: '查看最新详情' }))
  expect(await screen.findByText(/同事的步骤/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '基于最新详情继续编辑' }))
  expect(screen.getByLabelText('复现步骤')).toHaveValue('未保存的步骤')
})

it('shows defect details read-only to a guest without update permission', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'd1' }, title: '缺陷', status: 'TODO', type: 'DEFECT', version: 1 }]))
    .mockResolvedValueOnce(respond({ version: 1, details: { description: '说明', reproduction: '步骤', expected: '成功', actual: '失败' } })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 缺陷' }))
  expect(await screen.findByLabelText('复现步骤')).toBeDisabled()
  expect(screen.queryByRole('button', { name: '保存详情' })).not.toBeInTheDocument()
})

it('creates a defect and filters work items by type', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(respond({ id: { value: 'i1' }, title: '保存失败', type: 'DEFECT', status: 'TODO', version: 1 }))
    .mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '保存失败', type: 'DEFECT', status: 'TODO', version: 1 }, { id: { value: 'i2' }, title: '交付任务', type: 'TASK', status: 'TODO', version: 1 }]))
    .mockResolvedValueOnce(respond({ items: [{ id: { value: 'i1' }, title: '保存失败', type: 'DEFECT', status: 'TODO', version: 1 }], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('工作项类型'), 'DEFECT')
  await fireEvent.update(screen.getByLabelText('工作项标题'), '保存失败')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  expect(await screen.findByText('保存失败')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[0]?.[1].body as string).type).toBe('DEFECT')
  await fireEvent.update(screen.getByLabelText('筛选工作项类型'), 'DEFECT')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(await screen.findByText('保存失败')).toBeVisible()
  await waitFor(() => expect(screen.queryByText('交付任务')).not.toBeInTheDocument())
})

it('links a work item to a selected project requirement version without AI', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item]))
    .mockResolvedValueOnce(respond([{ id: 'r1', version: 2, title: '需求一' }]))
    .mockResolvedValueOnce(respond({ ...item, version: 2 }))
    .mockResolvedValueOnce(respond({ link: { requirementId: 'r1', requirementVersion: 2 } }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await screen.findByRole('option', { name: '需求一 · 第 2 版' })
  await fireEvent.update(screen.getByLabelText('选择需求版本'), 'r1:2')
  await fireEvent.click(screen.getByRole('button', { name: '保存关联' }))
  expect(await screen.findByText('关联需求：需求一 · 第 2 版')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toEqual({ expectedVersion: 1, requirementId: 'r1', requirementVersion: 2 })
})

it('can link a requirement beyond the first page while keeping the current selection', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `r${i}`, version: 1, title: `需求${i}` }))
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(first))
    .mockResolvedValueOnce(respond({ items: [{ id: 'r100', version: 2, title: '需求一百零一' }], nextCursor: null }))
    .mockResolvedValueOnce(respond({ ...item, version: 2 })).mockResolvedValueOnce(respond({ link: { requirementId: 'r100', requirementVersion: 2 } }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await screen.findByRole('option', { name: '需求0 · 第 1 版' })
  await fireEvent.update(screen.getByLabelText('选择需求版本'), 'r0:1')
  await fireEvent.click(screen.getByRole('button', { name: '加载更多需求' }))
  expect(await screen.findByRole('option', { name: '需求一百零一 · 第 2 版' })).toBeInTheDocument()
  expect(screen.getByLabelText('选择需求版本')).toHaveValue('r0:1')
  expect(fetchMock.mock.calls[2]?.[0]).toContain('/requirements/page?after=r99')
  await fireEvent.update(screen.getByLabelText('选择需求版本'), 'r100:2')
  await fireEvent.click(screen.getByRole('button', { name: '保存关联' }))
  expect(await screen.findByText('关联需求：需求一百零一 · 第 2 版')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[3]?.[1].body as string)).toEqual({ expectedVersion: 1, requirementId: 'r100', requirementVersion: 2 })
})

it('searches all project requirements and keeps the applied keyword on later pages', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond([{ id: 'r1', version: 1, title: '其他需求' }]))
    .mockResolvedValueOnce(respond({ items: [{ id: 'r2', version: 2, title: '授权需求' }], nextCursor: 'r2' }))
    .mockResolvedValueOnce(respond({ items: [{ id: 'r3', version: 1, title: '授权核验' }], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await screen.findByRole('option', { name: '其他需求 · 第 1 版' })
  await fireEvent.update(screen.getByLabelText('搜索需求标题或编号'), '授权')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  expect(await screen.findByRole('option', { name: '授权需求 · 第 2 版' })).toBeInTheDocument()
  await fireEvent.update(screen.getByLabelText('搜索需求标题或编号'), '尚未应用')
  await fireEvent.click(screen.getByRole('button', { name: '加载更多需求' }))
  expect(await screen.findByRole('option', { name: '授权核验 · 第 1 版' })).toBeInTheDocument()
  const query = new URL(String(fetchMock.mock.calls[3]?.[0]), 'http://localhost').searchParams
  expect(query.get('keyword')).toBe('授权')
  expect(query.get('after')).toBe('r2')
})

it('prevents linking an old choice while the requirement search has unapplied changes',async()=>{
 const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'实施事项',status:'TODO',version:1};const fetchMock=vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond([{id:'r1',version:1,title:'原需求'}])).mockResolvedValueOnce({ok:false,status:500});vi.stubGlobal('fetch',fetchMock)
 render(WorkItemWorkspace,{props:{accessToken:'token',requirementLinksEnabled:true,selection:{tenant:'a',project:'p',name:'项目'}}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'关联需求 实施事项'}));await screen.findByRole('option',{name:'原需求 · 第 1 版'});await fireEvent.update(screen.getByLabelText('选择需求版本'),'r1:1');expect(screen.getByRole('button',{name:'保存关联'})).toBeEnabled();await fireEvent.update(screen.getByLabelText('搜索需求标题或编号'),'新条件');expect(screen.getByRole('button',{name:'保存关联'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await screen.findByRole('alert');expect(screen.getByLabelText('选择需求版本')).toHaveValue('r1:1');expect(screen.getByRole('button',{name:'保存关联'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('搜索需求标题或编号'),'');expect(screen.getByRole('button',{name:'保存关联'})).toBeEnabled();expect(fetchMock).toHaveBeenCalledTimes(3)
})

it('keeps the selected requirement if a search fails', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond([{ id: 'r1', version: 1, title: '原需求' }])).mockResolvedValueOnce({ ok: false, status: 500 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await screen.findByRole('option', { name: '原需求 · 第 1 版' })
  await fireEvent.update(screen.getByLabelText('选择需求版本'), 'r1:1')
  await fireEvent.update(screen.getByLabelText('搜索需求标题或编号'), '新条件')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.getByLabelText('选择需求版本')).toHaveValue('r1:1')
  expect(screen.getByText('搜索条件已修改，当前列表仍是上次搜索结果。')).toBeVisible()
})

it('clears loaded requirement choices when access is revoked during pagination', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `r${i}`, version: 1, title: `需求${i}` }))
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(first)).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多需求' }))
  await waitFor(() => expect(screen.queryByLabelText('选择需求版本')).not.toBeInTheDocument())
  expect(screen.queryByText('实施事项')).not.toBeInTheDocument()
})

it('does not display a delayed requirement page after an identity switch', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `r${i}`, version: 1, title: `需求${i}` }))
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond(first)).mockReturnValueOnce(delayed))
  const view = render(WorkItemWorkspace, { props: { accessToken: 'old', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多需求' }))
  await view.rerender({ accessToken: 'new' })
  finish(respond({ items: [{ id: 'secret', version: 1, title: '旧账号需求' }], nextCursor: null }))
  await waitFor(() => expect(screen.getByRole('button', { name: '查看工作项' })).toBeEnabled())
  expect(screen.queryByText('旧账号需求 · 第 1 版')).not.toBeInTheDocument()
  expect(screen.queryByLabelText('选择需求版本')).not.toBeInTheDocument()
})

it('reads the title of the linked historical version', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '事项', status: 'TODO', version: 2 }]))
    .mockResolvedValueOnce(respond({ link: { requirementId: 'r1', requirementVersion: 1 } }))
    .mockResolvedValueOnce(respond({ id: 'r1', version: 1, title: '历史需求标题' })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看关联 事项' }))
  expect(await screen.findByText('关联需求：历史需求标题 · 第 1 版')).toBeVisible()
})

it('assigns a work item with the current version and displays the responsible person', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '交付事项', status: 'TODO', version: 1, assigneeIssuer: null, assigneeSubject: null }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ ...item, version: 2, assigneeIssuer: 'issuer', assigneeSubject: 'bob' }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分派负责人 交付事项' }))
  await fireEvent.update(screen.getByLabelText('负责人身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('负责人账号标识'), 'bob')
  await fireEvent.click(screen.getByRole('button', { name: '保存负责人' }))
  expect(await screen.findByText('负责人：bob')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual({ expectedVersion: 1, issuer: 'issuer', subject: 'bob' })
})

it('hides operations not included in a guest invitation and clears stale data after access is revoked', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'x' }, title: '受邀事项', status: 'TODO', version: 1 }])).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'owner', project: 'p1', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  expect(await screen.findByText('受邀事项')).toBeVisible()
  expect(screen.queryByRole('button', { name: '创建工作项' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '开始处理 受邀事项' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无权访问')
  expect(screen.queryByText('受邀事项')).not.toBeInTheDocument()
})

it('creates and lists a project work item with the signed-in token', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '实现用户验收' }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond(item)).mockResolvedValueOnce(respond([item]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'tenant-a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p1')
  await fireEvent.update(screen.getByLabelText('工作项标题'), '实现用户验收')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  expect(await screen.findByText('实现用户验收')).toBeVisible()
  expect(fetchMock.mock.calls[0]?.[1].headers.Authorization).toBe('Bearer token')
  expect(fetchMock.mock.calls[0]?.[0]).toContain('/tenants/tenant-a/projects/p1/work-items')
  await waitFor(() => expect(screen.getByText('工作项已创建')).toBeVisible())
})

it('does not duplicate a create request after a lost response', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockRejectedValueOnce(new Error('lost')).mockResolvedValueOnce(respond({ id: { value: 'x' }, title: '任务' })).mockResolvedValueOnce(respond([]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.update(screen.getByLabelText('工作项标题'), '任务')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  await screen.findByRole('alert')
  await fireEvent.click(screen.getByRole('button', { name: '重试创建' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3))
  expect(JSON.parse(fetchMock.mock.calls[0]?.[1].body as string).id).toBe(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string).id)
})

it('updates status with optimistic version and displays its history', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '工作事项', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item]))
    .mockResolvedValueOnce(respond({ ...item, status: 'IN_PROGRESS', version: 2 }))
    .mockResolvedValueOnce(respond([{ version: 2, from: 'TODO', to: 'IN_PROGRESS', actorSubject: 'alice', occurredAt: '2026-11-18T00:00:00Z' }]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '开始处理 工作事项' }))
  expect(await screen.findByText('进行中')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual({ expectedVersion: 1, status: 'IN_PROGRESS' })
  await fireEvent.click(screen.getByRole('button', { name: '查看记录 工作事项' }))
  expect(await screen.findByText(/alice/)).toBeVisible()
})

it('reloads the latest state after a concurrent update instead of overwriting it', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '并发事项', status: 'TODO', version: 1 }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(respond({ ...item, status: 'IN_PROGRESS', version: 2 })))
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '开始处理 并发事项' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已显示最新结果')
  expect(screen.getByRole('button', { name: '完成 并发事项' })).toBeVisible()
})

it('applies project selection only when there is no unsaved title', async () => {
  const mock = vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:[]})})
  vi.stubGlobal('fetch',mock)
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await view.rerender({ accessToken: 'token', selection: { tenant: 'a', project: 'p1', name: '项目一' } })
  expect(screen.queryByLabelText('工作项项目标识')).not.toBeInTheDocument()
  await fireEvent.update(screen.getByLabelText('工作项标题'), '尚未保存')
  await view.rerender({ accessToken: 'token', selection: { tenant: 'a', project: 'p2', name: '项目二' } })
  expect(screen.getByText(/当前工作项尚未保存/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}))
  await waitFor(()=>expect(mock).toHaveBeenCalled())
  expect(mock.mock.calls[0]![0]).toContain('/projects/p1/work-items')
})

it('keeps a selected reviewer and prevents list filters from replacing the draft', async () => {
  const item = { id: { value: 'd1' }, title: '交接缺陷', status: 'IN_PROGRESS', version: 2, type: 'DEFECT' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ version: 2, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce(respond({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false }))
  vi.stubGlobal('fetch', mock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目', permissions: ['VIEW', 'UPDATE_WORK_ITEM'] }, compact: true, active: true, defectVerificationEnabled: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 交接缺陷' }))
  await fireEvent.click(await screen.findByRole('button', { name: '提交复测' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  expect(screen.getByLabelText('筛选工作项类型')).toBeDisabled()
  expect(screen.getByRole('button', { name: '应用筛选' })).toBeDisabled()
  expect(screen.getByRole('button', { name: '清除筛选' })).toBeDisabled()
  expect(screen.getByRole('button', { name: '确认提交复测' })).toBeEnabled()
  expect(mock).toHaveBeenCalledTimes(3)
})

it('keeps the applied list visible while a type filter request is pending', async () => {
  const task = { id: { value: 't1' }, title: '原列表任务', status: 'TODO', version: 1, type: 'TASK' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  let resolveFilter!: (response: ReturnType<typeof respond>) => void
  const pending = new Promise<ReturnType<typeof respond>>(resolve => { resolveFilter = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([task])).mockReturnValueOnce(pending))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 't', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByRole('button', { name: '查看详情 原列表任务' })
  await fireEvent.update(screen.getByLabelText('筛选工作项类型'), 'DEFECT')
  await fireEvent.click(screen.getByRole('button', { name: '应用筛选' }))
  expect(screen.getByRole('button', { name: '查看详情 原列表任务' })).toBeVisible()
  resolveFilter(respond({ items: [], nextCursor: null }))
  await waitFor(() => expect(screen.queryByRole('button', { name: '查看详情 原列表任务' })).not.toBeInTheDocument())
})

it('protects and recovers a code reference draft when access is revoked',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:1,type:'TASK'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({version:1,details:{description:'项目机密',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(respond({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}));
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,codeReferenceEnabled:true}});
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'手动补充关联'}));
 await fireEvent.update(screen.getByLabelText('仓库地址'),'https://git.example.com/team/repo');await fireEvent.update(screen.getByLabelText('提交哈希'),'0123456789012345678901234567890123456789');await fireEvent.update(screen.getByLabelText('提交页面地址'),'https://git.example.com/team/repo/commit/0123456789012345678901234567890123456789');
 expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();expect(screen.getByLabelText('工作说明')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'保存关联'}));
 expect((await screen.findByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('git.example.com');expect(screen.queryByText('接口任务')).not.toBeInTheDocument();expect(screen.queryByDisplayValue('项目机密')).not.toBeInTheDocument();
})

it('does not display a delayed filtered list from a previous identity',async()=>{
 const item={id:{value:'i'},title:'当前任务',status:'TODO',version:1,type:'TASK'};const secret={id:{value:'s'},title:'旧身份敏感任务',status:'BLOCKED',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(pending).mockResolvedValue(ok([]));vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 当前任务'});await fireEvent.update(screen.getByRole('combobox',{name:'工作项状态筛选'}),'BLOCKED');await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await view.rerender({accessToken:'new'});finish(ok({items:[secret],nextCursor:null}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(screen.queryByText('旧身份敏感任务')).not.toBeInTheDocument()
})

it('refreshes the item version after acknowledgement before saving details',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:2,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let acknowledged=false;let savedVersion=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/i1/acknowledgement')){if(init?.method==='POST')acknowledged=true;return ok({assignmentVersion:2,acknowledged,acknowledgedAt:acknowledged?'2026-11-20T08:00:00Z':null,canAcknowledge:!acknowledged})}if(url.endsWith('/i1/details')){if(init?.method==='PUT'){savedVersion=JSON.parse(String(init.body)).expectedVersion;return ok({...item,version:4})}return ok({version:acknowledged?3:2,details:{description:'',reproduction:'',expected:'',actual:''}})}if(url.endsWith('/i1/plan'))return ok({version:3,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:'2026-12-14'}});if(url.endsWith('/i1'))return ok({...item,version:3});return ok([item])}))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,acknowledgementEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect(await screen.findByText('计划完成：2026-12-14')).toBeVisible();await waitFor(()=>expect(screen.getByLabelText('工作说明')).toBeEnabled());await fireEvent.update(screen.getByLabelText('工作说明'),'已开始处理');await fireEvent.click(screen.getByRole('button',{name:'保存详情'}));await waitFor(()=>expect(savedVersion).toBe(3))
})

it('opens the saved plan for adjustment from an acknowledged work item',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:2,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let acknowledged=false
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/acknowledgement')){if(init?.method==='POST')acknowledged=true;return ok({assignmentVersion:2,acknowledged,acknowledgedAt:acknowledged?'2026-11-20T08:00:00Z':null,canAcknowledge:!acknowledged})}if(url.endsWith('/i1/details'))return ok({version:acknowledged?3:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/plan'))return ok({version:3,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:'2026-12-14'}});if(url.endsWith('/i1'))return ok({...item,version:3});return ok([item])}))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,acknowledgementEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));await screen.findByText('计划完成：2026-12-14');await fireEvent.click(screen.getByRole('button',{name:'调整计划'}));expect(await screen.findByLabelText('计划结束日期')).toHaveValue('2026-12-14')
})

it('opens the current plan from a normally opened work item',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'IN_PROGRESS',version:3,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/i1/details')?ok({version:3,details:{description:'',reproduction:'',expected:'',actual:''}}):url.endsWith('/i1/plan')?ok({version:3,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:'2026-12-14'}}):ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'调整计划'}));expect(await screen.findByLabelText('计划结束日期')).toHaveValue('2026-12-14');await fireEvent.update(screen.getByLabelText('计划结束日期'),'2026-12-15');expect(screen.getByRole('button',{name:'返回详情'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'放弃计划修改'}));await fireEvent.click(screen.getByRole('button',{name:'返回详情'}));expect(await screen.findByLabelText('工作说明')).toBeVisible()
})
it('does not offer plan adjustment to a view-only member',async()=>{
 const item={id:{value:'i1'},title:'只读任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/i1/details')?ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 只读任务'}));await screen.findByLabelText('工作说明');expect(screen.queryByRole('button',{name:'调整计划'})).toBeNull()
})

it('reloads estimate after acknowledgement changes the work item version',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:2,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let acknowledged=false,savedVersion=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/acknowledgement')){if(init?.method==='POST')acknowledged=true;return ok({assignmentVersion:2,acknowledged,acknowledgedAt:acknowledged?'2026-11-20T08:00:00Z':null,canAcknowledge:!acknowledged})}if(url.endsWith('/i1/details'))return ok({version:acknowledged?3:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/estimate')){if(init?.method==='PUT'){savedVersion=JSON.parse(String(init.body)).expectedVersion;return ok({...item,version:4})}return ok({version:acknowledged?3:2,hours:2})}if(url.endsWith('/i1/plan'))return ok({version:acknowledged?3:2,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:null}});if(url.endsWith('/i1'))return ok({...item,version:3});return ok([item])}))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,acknowledgementEnabled:true,estimateEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'预计工时'}));await screen.findByLabelText('预计工时（小时）');await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));await waitFor(()=>expect(screen.queryByLabelText('预计工时（小时）')).toBeNull());await fireEvent.click(await screen.findByRole('button',{name:'预计工时'}));await fireEvent.update(await screen.findByLabelText('预计工时（小时）'),'3');await fireEvent.click(screen.getByRole('button',{name:'保存估算'}));await waitFor(()=>expect(savedVersion).toBe(3))
})

it('blocks stale edits when reloading after acknowledgement fails and allows retry',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:2,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let acknowledged=false,attempt=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/acknowledgement')){if(init?.method==='POST')acknowledged=true;return ok({assignmentVersion:2,acknowledged,acknowledgedAt:acknowledged?'2026-11-20T08:00:00Z':null,canAcknowledge:!acknowledged})}if(url.endsWith('/i1/details'))return ok({version:acknowledged?3:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/plan'))return ok({version:acknowledged?3:2,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:null}});if(url.endsWith('/i1')){if(++attempt===1)throw Error('offline');return ok({...item,version:3})}return ok([item])}))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,acknowledgementEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect((await screen.findAllByText('已接手，但工作项刷新失败，请重试。'))[0]).toBeVisible();expect(screen.getByLabelText('工作说明')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试刷新工作项'}));await waitFor(()=>expect(screen.getByLabelText('工作说明')).toBeEnabled())
})

it('offers assignment acknowledgement inside an opened work item',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:2,type:'TASK'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/i1/details'))return ok({version:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/acknowledgement'))return ok(init?.method==='POST'?{assignmentVersion:2,acknowledged:true,acknowledgedAt:'2026-11-20T08:00:00Z',canAcknowledge:false}:{assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true});return ok([item])});vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,acknowledgementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect(await screen.findByText('已接手')).toBeVisible();expect(screen.getByRole('dialog',{name:'接口任务'})).toBeVisible()
})
it.each([['TASK',true,true],['DEFECT',true,false],['TASK',false,false]] as const)('shows the automatic date rule only for supported task acknowledgement (%s, %s)',async(type,enabled,visible)=>{
 const item={id:{value:'i1'},title:'待接手事项',status:'TODO',version:2,type},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/i1/details')?ok({version:2,details:{description:'',reproduction:'',expected:'',actual:''}}):url.endsWith('/i1/acknowledgement')?ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true}):ok([item])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,acknowledgementEnabled:true,acknowledgementAutoDueEnabled:enabled}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 待接手事项'}));await screen.findByRole('button',{name:'确认接手'})
 expect(!!screen.queryByText('未设置计划完成日期的任务，接手后自动填写下一工作日（周一至周五），不早于计划开始日期。')).toBe(visible)
})

it('protects a return draft and refreshes the reassigned work item after return',async()=>{
 const item={id:{value:'i1'},title:'交接任务',status:'TODO',version:2,type:'TASK',assigneeIssuer:'iss',assigneeSubject:'dev'};const changed={...item,version:3,assigneeSubject:'manager'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let returned=false;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/returns/availability'))return ok({version:returned?3:2,canReturn:!returned});if(url.includes('/members/choices?purpose=work-item-return'))return ok({members:[{issuer:'iss',subject:'manager'}],incomplete:false});if(url.endsWith('/returns') && init?.method==='POST'){returned=true;return ok({version:3,returnedAt:'2026-11-20T08:00:00Z'})}if(url.endsWith('/i1/details'))return ok({version:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1'))return ok(returned?changed:item);return ok([item])}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,returnEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 交接任务'}));await fireEvent.click(await screen.findByRole('button',{name:'退回工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 manager（iss）'}));await fireEvent.update(screen.getByLabelText('退回原因'),'范围需调整');expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();expect(screen.getByLabelText('工作说明')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'确认退回'}));expect(await screen.findByText('已退回工作项。')).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled())
})

it('blocks returning while acknowledgement is uncertain and allows it after reconciliation',async()=>{
 const item={id:{value:'i1'},title:'交接任务',status:'TODO',version:2,type:'TASK',assigneeIssuer:'iss',assigneeSubject:'dev'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let acknowledged=false;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/acknowledgement')){if(init?.method==='POST')throw new Error('offline');return ok({assignmentVersion:2,acknowledged,acknowledgedAt:acknowledged?'2026-11-20T08:00:00Z':null,canAcknowledge:!acknowledged})}if(url.endsWith('/returns/availability'))return ok({version:2,canReturn:true});if(url.endsWith('/i1/details'))return ok({version:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/i1/plan'))return ok({version:2,plan:{title:item.title,priority:'NORMAL',startDate:null,dueDate:null}});if(url.endsWith('/i1'))return ok(item);return ok([item])}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,returnEnabled:true,acknowledgementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 交接任务'}));await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect(await screen.findByText('接手结果尚未确认，请核对状态。')).toBeVisible();expect(screen.getByRole('button',{name:'退回工作项'})).toBeDisabled();expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();expect(screen.getByLabelText('筛选工作项类型')).toBeDisabled();acknowledged=true;await fireEvent.click(screen.getByRole('button',{name:'核对接手状态'}));expect(await screen.findByText('已接手')).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'退回工作项'})).toBeEnabled());expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled()
})

it('retries an unconfirmed quick status change with the same request and loads the latest version',async()=>{
 const item={id:{value:'i1'},title:'待开始任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:2})).mockResolvedValueOnce(ok({...item,status:'DONE',version:3}));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 待开始任务'}));expect(await screen.findByText('状态结果尚未确认，请重试同一请求。')).toBeVisible();expect(screen.getByRole('button',{name:'开始处理 待开始任务'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试状态变更'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(4));const first=JSON.parse(mock.mock.calls[1]![1].body as string);expect(first.requestId).toBeTruthy();expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toEqual(first);expect(await screen.findByText('已完成')).toBeVisible()
})

it('does not apply a quick status response after the identity changes',async()=>{
 const item={id:{value:'i1'},title:'旧身份任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(pending).mockResolvedValue(ok([]));vi.stubGlobal('fetch',mock)
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 旧身份任务'}));await view.rerender({accessToken:'new'});finish(ok({...item,status:'IN_PROGRESS',version:2}));await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧身份任务')).not.toBeInTheDocument();expect(screen.queryByText('状态已更新')).not.toBeInTheDocument()
})

it('clears a rejected quick status request and loads the current item on conflict',async()=>{
 const item={id:{value:'i1'},title:'并发任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:3}));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 并发任务'}));await fireEvent.click(await screen.findByRole('button',{name:'重试状态变更'}));expect(await screen.findByText('状态已被其他人更新，已显示最新结果，请核对后操作。')).toBeVisible();expect(screen.queryByRole('button',{name:'重试状态变更'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'完成 并发任务'})).toBeEnabled()
})
it('releases the busy state when quick status authorization is revoked',async()=>{
 const item={id:{value:'i1'},title:'权限任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock)
 const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目'},statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 权限任务'}));await waitFor(()=>expect(screen.queryByText('权限任务')).not.toBeInTheDocument());expect(view.container.querySelector('form button[type="submit"]')).not.toHaveTextContent('处理中')
})

it('recovers a pending quick status request after reload without replaying it automatically',async()=>{
 sessionStorage.clear();const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`;const item={id:{value:'i1'},title:'不应保存在浏览器的任务名',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:2})).mockResolvedValueOnce(ok({...item,status:'IN_PROGRESS',version:2}));vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目'},statusRetryEnabled:true};const first=render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 不应保存在浏览器的任务名'}));await screen.findByRole('button',{name:'重试状态变更'});const original=JSON.parse(mock.mock.calls[1]![1].body as string);expect(JSON.stringify(sessionStorage)).not.toContain(item.title);first.unmount()
 render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await screen.findByRole('button',{name:'重试状态变更'});expect(mock).toHaveBeenCalledTimes(3);await fireEvent.click(screen.getByRole('button',{name:'重试状态变更'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5));expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toEqual(original);await waitFor(()=>expect(screen.queryByRole('button',{name:'重试状态变更'})).not.toBeInTheDocument());sessionStorage.clear()
})

it('does not expose or replay another account or project pending status operation',async()=>{
 sessionStorage.clear();const token=(sub:string)=>`a.${btoa(JSON.stringify({iss:'issuer',sub}))}.c`;const item={id:{value:'i1'},title:'甲的任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValue(ok([]));vi.stubGlobal('fetch',mock);const select=(project:string)=>({tenant:'t',project,name:'项目'})
 const first=render(WorkItemWorkspace,{props:{accessToken:token('alice'),selection:select('p'),statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 甲的任务'}));await screen.findByRole('button',{name:'重试状态变更'});first.unmount()
 const second=render(WorkItemWorkspace,{props:{accessToken:token('bob'),selection:select('p'),statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(3));expect(screen.queryByRole('button',{name:'重试状态变更'})).not.toBeInTheDocument();second.unmount()
 render(WorkItemWorkspace,{props:{accessToken:token('alice'),selection:select('other'),statusRetryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(4));expect(screen.queryByRole('button',{name:'重试状态变更'})).not.toBeInTheDocument();sessionStorage.clear()
})

it('does not reveal a saved status request if project access was revoked',async()=>{
 sessionStorage.clear();const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`;const item={id:{value:'i1'},title:'权限任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目'},statusRetryEnabled:true};const first=render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'开始处理 权限任务'}));await screen.findByRole('button',{name:'重试状态变更'});first.unmount();render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(3));expect(screen.queryByRole('button',{name:'重试状态变更'})).not.toBeInTheDocument();expect(screen.queryByText('权限任务')).not.toBeInTheDocument();sessionStorage.clear()
})

it('recovers an unconfirmed blocking reason after reloading and retries the same request',async()=>{
 sessionStorage.clear();const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`;const item={id:{value:'i1'},title:'依赖任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({...item,status:'BLOCKED',version:2})).mockResolvedValueOnce(ok({...item,status:'BLOCKED',version:2}));vi.stubGlobal('fetch',mock);const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目'},statusRetryEnabled:true};const first=render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'标记阻塞 依赖任务'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'等待上游接口');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));await screen.findByRole('button',{name:'重试状态变更'});const original=JSON.parse(mock.mock.calls[1]![1].body as string);first.unmount();render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await screen.findByRole('button',{name:'重试状态变更'});expect(mock).toHaveBeenCalledTimes(3);await fireEvent.click(screen.getByRole('button',{name:'重试状态变更'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5));expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toEqual(original);expect(await screen.findByRole('button',{name:'恢复处理 依赖任务'})).toBeVisible();sessionStorage.clear()
})

it('keeps the restored blocking explanation available after a conflict',async()=>{
 sessionStorage.clear();const token=`a.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.c`;const item={id:{value:'i1'},title:'依赖任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({...item,version:2}));vi.stubGlobal('fetch',mock);const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目'},statusRetryEnabled:true};const first=render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'标记阻塞 依赖任务'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'等待重要依赖');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));await screen.findByRole('button',{name:'重试状态变更'});first.unmount();render(WorkItemWorkspace,{props});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));expect(await screen.findByText('阻塞原因：等待重要依赖')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试状态变更'}));await screen.findByText('状态已被其他人更新，已显示最新结果，请核对后操作。');expect((screen.getByLabelText('未保存草稿') as HTMLTextAreaElement).value).toContain('等待重要依赖');sessionStorage.clear()
})
it('opens the exact linked requirement version from a work item detail',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'历史需求标题'}));vi.stubGlobal('fetch',mock);const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'打开关联需求 历史需求标题 第 2 版'}));expect(view.emitted()['open-requirement']?.[0]).toEqual([{id:'r1',version:2,title:'历史需求标题'}]);expect(String(mock.mock.calls[3]![0])).toContain('/requirements/r1/versions/2')
})
it('does not load a linked requirement after the identity changes during the link lookup',async()=>{
 const item={id:{value:'i1'},title:'任务',status:'TODO',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(delayed);vi.stubGlobal('fetch',mock);const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},requirementLinksEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联 任务'}));await view.rerender({accessToken:'new'});finish(ok({link:{requirementId:'secret',requirementVersion:2}}));await delayed;await new Promise(resolve=>setTimeout(resolve,0));expect(mock).toHaveBeenCalledTimes(2);expect(screen.queryByText(/secret/)).not.toBeInTheDocument()
})
it('protects an unsaved work item edit when following the linked requirement',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'原说明',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'历史需求'})));const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));const link=await screen.findByRole('button',{name:'打开关联需求 历史需求 第 2 版'});await fireEvent.update(screen.getByLabelText('工作说明'),'尚未保存');expect(link).toBeDisabled();await fireEvent.click(link);expect(view.emitted()['open-requirement']).toBeUndefined();expect(screen.getByLabelText('工作说明')).toHaveValue('尚未保存')
})
it('clears work item details if access is revoked while loading the linked requirement',async()=>{
 const item={id:{value:'i1'},title:'保密任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'私有说明',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce({ok:false,status:403}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 保密任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await waitFor(()=>expect(screen.queryByRole('dialog',{name:'保密任务'})).not.toBeInTheDocument());expect(screen.queryByText('私有说明')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:/打开关联需求/})).not.toBeInTheDocument()
})
it('checks whether a linked requirement has a newer version without changing the link',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3}));vi.stubGlobal('fetch',mock);const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));expect(await screen.findByText('当前已有关联需求的第 4 版，请核对变更。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看最新需求 第 4 版'}));expect(view.emitted()['open-requirement']?.[0]).toEqual([{id:'r1',version:4,title:'新需求'}]);expect(screen.getByRole('button',{name:'打开关联需求 旧需求 第 2 版'})).toBeVisible();expect(String(mock.mock.calls[4]![0])).toContain('/requirements/r1/versions/page?limit=1');expect(mock.mock.calls.every(call=>!call[1]?.method || call[1].method==='GET')).toBe(true)
})
it('does not claim a linked version is current when the latest-version lookup fails',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'需求'})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({items:[{id:'r1',version:2,title:'需求'}],nextBefore:1})));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));expect(await screen.findByText('暂时无法核对最新版本，请稍后重试。')).toBeVisible();expect(screen.queryByText('核对时关联版本为最新版本。')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));expect(await screen.findByText('核对时关联版本为最新版本。')).toBeVisible()
})
it('discards a latest requirement result after the identity changes',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'需求'})).mockReturnValueOnce(delayed).mockResolvedValue(ok([])));const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await view.rerender({accessToken:'new'});finish(ok({items:[{id:'r1',version:4,title:'旧身份的敏感标题'}],nextBefore:null}));await delayed;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText(/旧身份的敏感标题/)).not.toBeInTheDocument();expect(screen.queryByText(/第 4 版，请核对变更/)).not.toBeInTheDocument()
})
it('updates a work item to the checked requirement version only after confirmation',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3})).mockResolvedValueOnce(ok({...item,version:2}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'更新关联至第 4 版'}));expect(mock).toHaveBeenCalledTimes(5);await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));await screen.findByRole('button',{name:'打开关联需求 新需求 第 4 版'});expect(JSON.parse(mock.mock.calls[5]![1].body as string)).toEqual({expectedVersion:1,requirementId:'r1',requirementVersion:4});expect(mock.mock.calls[5]![1].method).toBe('PUT')
})
it('reconciles an uncertain requirement association before another update',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...item,version:2})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:4}})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求'})).mockResolvedValueOnce(ok({...item,version:2}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'更新关联至第 4 版'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));expect(await screen.findByRole('button',{name:'核对当前关联'})).toBeVisible();expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'核对当前关联'}));expect(await screen.findByRole('button',{name:'打开关联需求 新需求 第 4 版'})).toBeVisible();expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled();expect(mock.mock.calls.filter(call=>call[1]?.method==='PUT')).toHaveLength(1)
})
it('reconciles a concurrent requirement association conflict without retrying the write',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({...item,version:3})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:3}})).mockResolvedValueOnce(ok({id:'r1',version:3,title:'他人调整后的需求'})).mockResolvedValueOnce(ok({...item,version:3}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'更新关联至第 4 版'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));await fireEvent.click(await screen.findByRole('button',{name:'核对当前关联'}));expect(await screen.findByRole('button',{name:'打开关联需求 他人调整后的需求 第 3 版'})).toBeVisible();expect(mock.mock.calls.filter(call=>call[1]?.method==='PUT')).toHaveLength(1)
})
it('does not offer requirement association updates to a read-only member',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3})));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await screen.findByRole('button',{name:'查看最新需求 第 4 版'});expect(screen.queryByRole('button',{name:'更新关联至第 4 版'})).not.toBeInTheDocument()
})
it('does not reconcile a requirement link from inconsistent work item versions',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...item,version:2})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:4}})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求'})).mockResolvedValueOnce(ok({...item,version:3}));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,requirementLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求'}));await screen.findByRole('button',{name:'打开关联需求 旧需求 第 2 版'});await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'更新关联至第 4 版'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));await fireEvent.click(await screen.findByRole('button',{name:'核对当前关联'}));expect((await screen.findAllByText('当前关联暂不可用，请重试核对。')).length).toBeGreaterThan(0);expect(screen.getByRole('button',{name:'核对当前关联'})).toBeVisible();expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled()
})
it('keeps an unsaved target version safe from list refresh and filter controls',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({revision:0,targetId:null,targetName:null,targetRevision:null})).mockResolvedValueOnce(ok({items:[{id:'v1',name:'版本一',status:'PLANNED',revision:1}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,targetVersionEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1')
 expect(screen.getByRole('button',{name:'应用筛选'})).toBeDisabled();expect(screen.getByRole('button',{name:'清除筛选'})).toBeDisabled();expect(screen.getByLabelText('工作项状态筛选')).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));expect(screen.getByLabelText('目标版本')).toHaveValue('v1');expect(fetcher).toHaveBeenCalledTimes(4)
})
it('blocks creation and top refresh until a target version draft is resolved',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',version:1,type:'TASK'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({revision:0,targetId:null,targetName:null,targetRevision:null})).mockResolvedValueOnce(ok({items:[{id:'v1',name:'版本一',status:'PLANNED',revision:1}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM','CREATE_WORK_ITEM']},compact:true,active:true,targetVersionEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 接口任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'待创建任务');await fireEvent.click(screen.getByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1')
 expect(screen.getByRole('button',{name:'刷新列表'})).toBeDisabled();expect(screen.getByRole('button',{name:'创建工作项'})).toBeDisabled();expect(fetcher).toHaveBeenCalledTimes(4)
 await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled();expect(screen.getByRole('button',{name:'创建工作项'})).toBeEnabled();expect(screen.getByLabelText('工作项标题')).toHaveValue('待创建任务')
})
it('ignores a late create response after identity switches and preserves the new user draft',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?delayed:ok([]));vi.stubGlobal('fetch',fetcher)
 const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']};const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection,compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'旧身份工作项');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>call[1]?.method==='POST')).toBe(true))
 await view.rerender({accessToken:'new'});await waitFor(()=>expect(screen.getByLabelText('工作项标题')).toBeEnabled());await fireEvent.update(screen.getByLabelText('工作项标题'),'新身份草稿')
 finish(ok({id:{value:'old-created'},title:'旧身份工作项',status:'TODO',type:'TASK',version:1}));await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.getByLabelText('工作项标题')).toHaveValue('新身份草稿');expect(screen.queryByText('工作项已创建')).not.toBeInTheDocument()
})
it('ignores a late network failure and does not unlock a new identity create',async()=>{
 let rejectOld!:(v:unknown)=>void;let finishNew!:(v:unknown)=>void;const oldRequest=new Promise((_resolve,reject)=>{rejectOld=reject});const newRequest=new Promise(resolve=>{finishNew=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?((init.headers as Record<string,string>).Authorization==='Bearer old'?oldRequest:newRequest):ok([]));vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'旧工作项');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>call[1]?.method==='POST')).toBe(true));await view.rerender({accessToken:'new'});await waitFor(()=>expect(screen.getByLabelText('工作项标题')).toBeEnabled());await fireEvent.update(screen.getByLabelText('工作项标题'),'新工作项');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await waitFor(()=>expect(fetcher.mock.calls.filter(call=>call[1]?.method==='POST')).toHaveLength(2));rejectOld(new Error('old session network failure'));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByLabelText('工作项标题')).toBeDisabled();expect(screen.getByLabelText('工作项标题')).toHaveValue('新工作项');expect(view.emitted('session-expired')).toBeUndefined();expect(screen.queryByText('old session network failure')).not.toBeInTheDocument();finishNew(ok({id:{value:'new-item'},title:'新工作项',status:'TODO',version:1,type:'TASK'}));await waitFor(()=>expect(screen.getByLabelText('工作项标题')).toBeEnabled())
})
it('does not reveal comments returned for a previous identity',async()=>{
 let finish!:(v:unknown)=>void;const oldComments=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.includes('/comments/page')?((init?.headers as Record<string,string>).Authorization==='Bearer old'?oldComments:ok({items:[],nextCursor:null})):ok([item])))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'更多操作 任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看评论 任务'}));await view.rerender({accessToken:'new'});await fireEvent.click(await screen.findByRole('button',{name:'更多操作 任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看评论 任务'}));await screen.findByLabelText('评论内容');finish(ok({items:[{id:'c1',body:'旧账号机密',actorSubject:'旧用户',createdAt:'2026-11-19T02:00:00Z'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧账号机密')).not.toBeInTheDocument()
})
it('keeps the new identity detail draft dirty after an earlier save returns',async()=>{
 let finish!:(v:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='PUT')return delayed;if(url.endsWith('/details'))return ok({version:1,details:{description:'原内容',reproduction:'',expected:'',actual:''}});return ok([item])}))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 任务'}));await fireEvent.update(await screen.findByLabelText('工作说明'),'旧草稿');await fireEvent.click(screen.getByRole('button',{name:'保存详情'}));await view.rerender({accessToken:'new'});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 任务'}));await fireEvent.update(await screen.findByLabelText('工作说明'),'新草稿');finish(ok({...item,version:2}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByLabelText('工作说明')).toHaveValue('新草稿');expect(screen.getByRole('button',{name:'保存详情'})).toBeEnabled();expect(screen.queryByText('详情已保存')).not.toBeInTheDocument()
})
it('does not overwrite a new identity comment draft with an earlier post result',async()=>{
 let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>init?.method==='POST'?pending:url.includes('/comments/page')?ok({items:[],nextCursor:null}):ok([item])))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'更多操作 任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看评论 任务'}));await fireEvent.update(await screen.findByLabelText('评论内容'),'旧草稿');await fireEvent.click(screen.getByRole('button',{name:'发表评论'}));await view.rerender({accessToken:'new'});await fireEvent.click(await screen.findByRole('button',{name:'更多操作 任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看评论 任务'}));await fireEvent.update(await screen.findByLabelText('评论内容'),'新草稿');finish(ok({id:'old-comment',body:'旧草稿',actorSubject:'旧用户',createdAt:'2026-11-19T02:00:00Z'}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByLabelText('评论内容')).toHaveValue('新草稿');expect(screen.queryByText('旧草稿')).not.toBeInTheDocument()
})
it('does not expose member search results from a previous identity',async()=>{
 let finish!:(v:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.includes('/members/choices')?((init?.headers as Record<string,string>).Authorization==='Bearer old'?delayed:ok({members:[],incomplete:false})):ok([item])))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.click(screen.getByRole('button',{name:'搜索项目成员'}));await view.rerender({accessToken:'new'});await screen.findByRole('button',{name:'查看详情 任务'});finish(ok({members:[{issuer:'private',subject:'旧身份成员'}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText(/旧身份成员/)).not.toBeInTheDocument()
})
it('does not show a previous identity plan when its request finishes late',async()=>{
 let finish!:(v:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/plan')?((init?.headers as Record<string,string>).Authorization==='Bearer old'?delayed:ok({version:1,plan:{title:'新计划',priority:'NORMAL',startDate:null,dueDate:null}})):ok([item])))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'更多操作 任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看计划 任务'}));await view.rerender({accessToken:'new'});await screen.findByRole('button',{name:'查看详情 任务'});finish(ok({version:1,plan:{title:'旧身份机密',priority:'HIGH',startDate:null,dueDate:null}}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByDisplayValue('旧身份机密')).not.toBeInTheDocument()
})
it('does not let an old list request unlock a new identity create',async()=>{
 let finishOld!:(v:unknown)=>void,finishNew!:(v:unknown)=>void;const oldList=new Promise(resolve=>{finishOld=resolve}),newCreate=new Promise(resolve=>{finishNew=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'任务',status:'TODO',version:1,type:'TASK'};let oldReads=0
 vi.stubGlobal('fetch',vi.fn(async(_url:string,init?:RequestInit)=>{const token=(init?.headers as Record<string,string>).Authorization;if(init?.method==='POST')return newCreate;if(token==='Bearer old' && ++oldReads===2)return oldList;return ok([item])}))
 const view=render(WorkItemWorkspace,{props:{accessToken:'old',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.click(screen.getByRole('button',{name:'刷新列表'}));await view.rerender({accessToken:'new'});await screen.findByRole('button',{name:'查看详情 任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'新任务');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));expect(screen.getByLabelText('工作项标题')).toBeDisabled();finishOld(ok([item]));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByRole('button',{name:'处理中…'})).toBeDisabled();finishNew(ok({...item,id:{value:'new'},title:'新任务'}));await waitFor(()=>expect(screen.getByLabelText('工作项标题')).toBeEnabled())
})
it('creates a standalone work item with its assignee and planned dates atomically',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'id'},title:'独立任务',status:'TODO',version:1,type:'TASK'};const mock=vi.fn(async(url:string,init?:RequestInit)=>url.includes('/members/choices')?ok({members:[{issuer:'issuer',subject:'alice'}],incomplete:false}):init?.method==='POST'?ok(item):ok([item]));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}});await screen.findByRole('button',{name:'查看详情 独立任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'独立任务');await fireEvent.click(screen.getByRole('button',{name:'选择新工作项负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'新建负责人 alice'}));await fireEvent.update(screen.getByLabelText('新工作项计划开始'),'2026-12-01');await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'2026-12-04');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await waitFor(()=>expect(mock.mock.calls.some(call=>call[1]?.method==='POST')).toBe(true));const call=mock.mock.calls.find(call=>call[1]?.method==='POST')!;expect(call[0]).toContain('/work-items/with-initial-plan');expect(JSON.parse(String(call[1]?.body))).toMatchObject({title:'独立任务',assigneeIssuer:'issuer',assigneeSubject:'alice',startDate:'2026-12-01',dueDate:'2026-12-04'})
})
it('retries standalone planned creation with the same immutable request and validates dates',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'id'},title:'计划任务',status:'TODO',version:1,type:'TASK'};let post=0;const mock=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?(++post===1?Promise.reject(new Error('offline')):ok(item)):ok([item]));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}});await screen.findByRole('button',{name:'查看详情 计划任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'计划任务');await fireEvent.update(screen.getByLabelText('新工作项计划开始'),'2026-12-05');await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'2026-12-04');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));expect(screen.getByText('计划完成日期不能早于开始日期。')).toBeVisible();expect(post).toBe(0);await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'2026-12-06');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));expect(await screen.findByRole('button',{name:'重试创建'})).toBeVisible();expect(screen.getByLabelText('新工作项计划开始')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试创建'}));await waitFor(()=>expect(post).toBe(2));const calls=mock.mock.calls.filter(c=>c[1]?.method==='POST');expect(calls[0]![1]!.body).toEqual(calls[1]![1]!.body)
})
it('does not offer initial planning to members without update permission',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:[]})}));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));expect(screen.queryByLabelText('新工作项计划开始')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'选择新工作项负责人'})).not.toBeInTheDocument()
})
it('keeps a planned draft visible and blocks submission if the server capability disappears',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValue(ok([]));vi.stubGlobal('fetch',mock);const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'保留草稿');await fireEvent.update(screen.getByLabelText('新工作项计划开始'),'2026-12-01');await view.rerender({standaloneInitialPlanEnabled:false});expect(screen.getByLabelText('新工作项计划开始')).toHaveValue('2026-12-01');expect(screen.getByLabelText('新工作项计划开始')).toBeDisabled();expect(screen.getByRole('button',{name:'创建工作项'})).toBeDisabled();expect(screen.getByText(/当前权限或服务能力已变化，暂不能提交带计划的创建请求。/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除计划'}));expect(screen.getByLabelText('工作项标题')).toHaveValue('保留草稿');expect(screen.getByRole('button',{name:'创建工作项'})).toBeEnabled()
})
it('restores an uncertain planned create for the same authorized identity after remount',async()=>{
 const token=(subject:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub:subject}))}.x`;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'id'},title:'恢复任务',status:'TODO',version:1,type:'TASK'};let posts=0;const mock=vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/my-permissions')?ok(['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']):init?.method==='POST'?(++posts===1?Promise.reject(new Error('offline')):ok(item)):ok([item]));vi.stubGlobal('fetch',mock)
 const props={accessToken:token('alice'),selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true};const first=render(WorkItemWorkspace,{props});await screen.findByRole('button',{name:'查看详情 恢复任务'});await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'恢复任务');await fireEvent.update(screen.getByLabelText('新工作项计划开始'),'2026-12-01');await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'2026-12-04');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByRole('button',{name:'重试创建'});const firstBody=mock.mock.calls.find(call=>call[1]?.method==='POST')![1]!.body;first.unmount()
 const other=render(WorkItemWorkspace,{props:{...props,accessToken:token('bob')}});await screen.findByRole('button',{name:'新建工作项'});expect(screen.queryByDisplayValue('恢复任务')).not.toBeInTheDocument();other.unmount()
 render(WorkItemWorkspace,{props});expect(await screen.findByRole('button',{name:'重试创建'})).toBeVisible();expect(screen.getByLabelText('工作项标题')).toHaveValue('恢复任务');expect(screen.getByLabelText('新工作项计划完成')).toHaveValue('2026-12-04');await fireEvent.click(screen.getByRole('button',{name:'重试创建'}));await waitFor(()=>expect(posts).toBe(2));expect(mock.mock.calls.filter(call=>call[1]?.method==='POST')[1]![1]!.body).toEqual(firstBody);sessionStorage.clear()
})
it('restores an uncertain work item creation for a local account',async()=>{
 const token='a'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}));sessionStorage.setItem(`devflow:work-item-create:${JSON.stringify([issuer,subject,'t','p'])}`,JSON.stringify({id:'123e4567-e89b-42d3-a456-426614174001',title:'本地待确认任务',type:'TASK',planned:false,assignee:null,startDate:'',dueDate:''}));const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','CREATE_WORK_ITEM']):ok([])));render(WorkItemWorkspace,{props:{accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});expect(await screen.findByDisplayValue('本地待确认任务')).toBeVisible();expect(screen.getByRole('button',{name:'重试创建'})).toBeVisible()
})
it('keeps the original create request after an uncertain result followed by a validation rejection',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let posts=0;vi.stubGlobal('fetch',vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?(++posts===1?Promise.reject(new Error('offline')):{ok:false,status:400}):ok([])));render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},compact:true,active:true,standaloneInitialPlanEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'原始任务');await fireEvent.update(screen.getByLabelText('新工作项计划开始'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建'}));await waitFor(()=>expect(posts).toBe(2));expect(screen.getByRole('button',{name:'重试创建'})).toBeVisible();expect(screen.getByLabelText('工作项标题')).toBeDisabled()
})
it('does not restore a pending creation without current project access and update permission',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:work-item-create:${JSON.stringify(['issuer','alice','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({id:'00000000-0000-4000-8000-000000000001',title:'敏感任务',type:'TASK',planned:true,assignee:null,startDate:'2026-12-01',dueDate:''}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:[]})})));const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']};const view=render(WorkItemWorkspace,{props:{accessToken:token,selection,compact:true,active:true,standaloneInitialPlanEnabled:true}});await screen.findByRole('button',{name:'新建工作项'});expect(screen.queryByDisplayValue('敏感任务')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull();await view.rerender({selection:{...selection,permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}});expect(await screen.findByRole('button',{name:'重试创建'})).toBeVisible();expect(screen.getByLabelText('工作项标题')).toHaveValue('敏感任务');sessionStorage.clear()
})
it('warns when an uncertain create cannot be stored in the browser session',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?Promise.reject(new Error('offline')):ok([])));const spy=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('blocked')});try{render(WorkItemWorkspace,{props:{accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'任务');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));expect(await screen.findByText(/当前浏览器无法保存重试信息/)).toBeVisible();expect(await screen.findByRole('button',{name:'重试创建'})).toBeVisible()}finally{spy.mockRestore()}
})
it('rechecks current server permissions before displaying a restored create request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:work-item-create:${JSON.stringify(['issuer','alice','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({id:'00000000-0000-4000-8000-000000000002',title:'不应展示的草稿',type:'TASK',planned:true,assignee:null,startDate:'2026-12-01',dueDate:''}));let finish!:(v:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?delayed:{ok:true,json:async()=>({success:true,result:[]})}));render(WorkItemWorkspace,{props:{accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}});expect(screen.queryByDisplayValue('不应展示的草稿')).not.toBeInTheDocument();finish({ok:true,json:async()=>({success:true,result:['VIEW']})});await waitFor(()=>expect(screen.getByText(/项目权限已变化/)).toBeVisible());expect(screen.queryByDisplayValue('不应展示的草稿')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull();sessionStorage.clear()
})
it('clears a denied recovery lock when the user moves to another authorized project',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:work-item-create:${JSON.stringify(['issuer','alice','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({id:'00000000-0000-4000-8000-000000000003',title:'旧项目草稿',type:'TASK',planned:false,assignee:null,startDate:'',dueDate:''}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?{ok:true,json:async()=>({success:true,result:['VIEW']})}:{ok:true,json:async()=>({success:true,result:[]})}));const selection={tenant:'t',project:'p',name:'旧项目',permissions:['VIEW','CREATE_WORK_ITEM']};const view=render(WorkItemWorkspace,{props:{accessToken:token,selection,compact:true,active:true}});await screen.findByText(/项目权限已变化/);await view.rerender({selection:{...selection,project:'p2',name:'新项目'}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'新项目任务');expect(screen.getByRole('button',{name:'创建工作项'})).toBeEnabled();expect(screen.queryByDisplayValue('旧项目草稿')).not.toBeInTheDocument();sessionStorage.clear()
})

it('checks a saved creation after the initial list request finishes',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:work-item-create:${JSON.stringify(['issuer','alice','t','p'])}`;let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','CREATE_WORK_ITEM']):pending));const view=render(WorkItemWorkspace,{props:{accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});sessionStorage.setItem(key,JSON.stringify({id:'00000000-0000-4000-8000-000000000004',title:'稍后恢复',type:'TASK',planned:false,assignee:null,startDate:'',dueDate:''}));await view.rerender({active:false});await view.rerender({active:true});finish(ok([]));expect(await screen.findByRole('button',{name:'重试创建'})).toBeVisible();expect(screen.getByLabelText('工作项标题')).toHaveValue('稍后恢复');sessionStorage.clear()
})
it('does not reveal a saved creation if identity changes during permission verification',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`,key=`devflow:work-item-create:${JSON.stringify(['issuer','alice','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({id:'00000000-0000-4000-8000-000000000005',title:'旧账号草稿',type:'TASK',planned:false,assignee:null,startDate:'',dueDate:''}));let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?pending:ok([])));const view=render(WorkItemWorkspace,{props:{accessToken:token('alice'),selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true}});await view.rerender({accessToken:token('bob')});finish(ok(['VIEW','CREATE_WORK_ITEM']));await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByDisplayValue('旧账号草稿')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull();sessionStorage.clear()
})

it('creates a work item with selected initial priority and retains it on retry',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let posts=0;const item={id:{value:'id'},title:'紧急任务',status:'TODO',version:1,type:'TASK'};const mock=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?(++posts===1?Promise.reject(new Error('offline')):ok(item)):ok([]));vi.stubGlobal('fetch',mock);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true,standaloneInitialPriorityEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'紧急任务');await fireEvent.update(screen.getByLabelText('新工作项优先级'),'URGENT');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建'}));await waitFor(()=>expect(posts).toBe(2));const calls=mock.mock.calls.filter(call=>call[1]?.method==='POST');expect(calls[0]![0]).toContain('/with-initial-plan');expect(JSON.parse(String(calls[0]![1]!.body)).priority).toBe('URGENT');expect(calls[1]![1]!.body).toEqual(calls[0]![1]!.body)
})

it('restores the original selected priority and blocks retry if capability disappears',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/my-permissions')?ok(['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']):init?.method==='POST'?Promise.reject(new Error('offline')):ok([]));vi.stubGlobal('fetch',mock);const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true,standaloneInitialPriorityEnabled:true};const view=render(WorkItemWorkspace,{props});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'恢复优先级');await fireEvent.update(screen.getByLabelText('新工作项优先级'),'HIGH');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByRole('button',{name:'重试创建'});view.unmount();const restored=render(WorkItemWorkspace,{props:{...props,standaloneInitialPriorityEnabled:false}});expect(await screen.findByLabelText('新工作项优先级')).toHaveValue('HIGH');expect(screen.getByRole('button',{name:'重试创建'})).toBeDisabled();await restored.rerender({standaloneInitialPriorityEnabled:true});expect(screen.getByRole('button',{name:'重试创建'})).toBeEnabled();sessionStorage.clear()
})

it('reports a malformed work list response without rendering it as a list',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:{invalid:true}})})))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
 expect(await screen.findByText('工作项列表数据格式异常，请重试。')).toBeVisible()
 expect(screen.queryByRole('table',{name:'项目工作项'})).not.toBeInTheDocument()
})

it('opens the reviewer handoff directly from personal work after reloading the defect',async()=>{
 const item={id:{value:'d1'},title:'待复测缺陷',status:'IN_PROGRESS',version:2,type:'DEFECT'};const respond=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/work-items/d1'))return respond(item);if(url.endsWith('/work-items/d1/details'))return respond({version:2,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.includes('/members/choices?'))return respond({members:[{issuer:'issuer',subject:'qa'}],incomplete:false});throw Error(`unexpected ${url}`)});vi.stubGlobal('fetch',fetcher)
 let child:{openAssigned:(id:string,a:undefined,b:boolean,c:boolean,d:undefined,e:undefined,f:boolean)=>Promise<boolean>}|null=null
 const Harness=defineComponent({setup:()=>()=>h(WorkItemWorkspace,{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,defectVerificationEnabled:true,ref:(v:unknown)=>{child=v as typeof child}})})
 render(Harness);expect(await child!.openAssigned('d1',undefined,false,false,undefined,undefined,true)).toBe(true);expect(await screen.findByRole('button',{name:'选择 qa（issuer）'})).toBeVisible();expect(screen.getByRole('button',{name:'确认提交复测'})).toBeDisabled()
})

it('retains a resolved assignee name when only the work item status changes',async()=>{
 const id='11111111-1111-4111-8111-111111111111';const item={id:{value:'i1'},title:'姓名稳定性任务',status:'TODO',version:1,type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/members/local-names'))return ok({[id]:'developer'});if(options?.method==='PATCH' && path.endsWith('/work-items/i1/status'))return ok({...item,status:'IN_PROGRESS',version:2});if(path.endsWith('/work-items'))return ok([item]);throw Error(`unexpected ${path}`)});vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',localNamesEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 expect(await screen.findByText('developer')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'开始处理 姓名稳定性任务'}));await screen.findByText('进行中');expect(screen.getByText('developer')).toBeVisible();expect(fetcher.mock.calls.filter(([url])=>url.endsWith('/members/local-names'))).toHaveLength(1)
})

it('focuses the reviewer input when opening an authorized pending defect',async()=>{
 const item={id:{value:'d1'},title:'待复测缺陷',status:'READY_FOR_TEST',version:2,type:'DEFECT'};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/work-items/d1')?ok(item):url.endsWith('/work-items/d1/details')?ok({version:2,details:{description:'',reproduction:'',expected:'',actual:''}}):Promise.reject(Error(url))))
 let child:{openAssigned:(id:string,a:undefined,b:boolean,c:boolean,d:undefined,e:undefined,f:boolean,g:boolean)=>Promise<boolean>;focusDefectReview:()=>void}|null=null
 render(defineComponent({setup:()=>()=>h(WorkItemWorkspace,{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VERIFY_DEFECT']},compact:true,defectVerificationEnabled:true,ref:(v:unknown)=>{child=v as typeof child}})}));expect(await child!.openAssigned('d1',undefined,false,false,undefined,undefined,false,true)).toBe(true);await screen.findByLabelText('复测说明');child!.focusDefectReview();expect(screen.getByLabelText('复测说明')).toHaveFocus()
})
it('keeps an out-of-range initial plan editable without sending a create request',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'?ok({}):ok([]));vi.stubGlobal('fetch',mock)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,standaloneInitialPlanEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'有计划的任务');await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'0999-01-01');await fireEvent.submit(screen.getByRole('button',{name:'创建工作项'}).closest('form')!)
 expect(await screen.findByText(/1000-01-01/)).toBeVisible();expect(mock.mock.calls.filter(call=>call[1]?.method==='POST')).toHaveLength(0);expect(screen.getByLabelText('新工作项计划完成')).toBeEnabled()
})

it('automatically checks the linked requirement when opening a task from the workbench',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}],nextBefore:3}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));expect(await screen.findByText('当前已有关联需求的第 4 版，请核对变更。')).toBeVisible();expect(screen.getByRole('button',{name:'查看最新需求 第 4 版'})).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(5)
})
it('keeps a task usable if automatic requirement version checking fails',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'正文',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockRejectedValueOnce(new Error('offline')))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));expect(await screen.findByText('暂时无法核对最新版本，请稍后重试。')).toBeVisible();expect(screen.getByLabelText('工作说明')).toHaveValue('正文');expect(screen.getByRole('button',{name:'检查需求更新'})).toBeEnabled()
})
it('allows closing a task while the automatic requirement check is pending and ignores its late response',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/requirement-link')?pending:url.endsWith('/details')?ok({version:1,details:{description:'正文',reproduction:'',expected:'',actual:''}}):ok([item]));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/requirement-link'))).toBe(true));expect(screen.getByText('正在核对关联需求…')).toBeVisible();const close=screen.getByRole('button',{name:'关闭详情'});expect(close).toBeEnabled();await fireEvent.click(close);expect(screen.queryByRole('dialog',{name:'接口任务'})).not.toBeInTheDocument();finish(ok({link:{requirementId:'r1',requirementVersion:1}}));await pending;await nextTick();expect(screen.queryByText('正在核对关联需求…')).not.toBeInTheDocument();expect(fetcher.mock.calls.some(([url])=>url.includes('/requirements/r1/versions'))).toBe(false)
})
it('does not replace a manually refreshed requirement with an older automatic response',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void,reads=0;const pending=new Promise(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/requirement-link'))return ++reads===1?pending:ok({link:{requirementId:'r2',requirementVersion:2}});if(url.endsWith('/requirements/r2/versions/2'))return ok({id:'r2',version:2,title:'手动刷新需求'});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok([item])});vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(reads).toBe(1));await fireEvent.click(screen.getByRole('button',{name:'查看关联需求'}));expect(await screen.findByRole('button',{name:'打开关联需求 手动刷新需求 第 2 版'})).toBeVisible();finish(ok({link:{requirementId:'r1',requirementVersion:1}}));await pending;await nextTick();expect(screen.getByRole('button',{name:'打开关联需求 手动刷新需求 第 2 版'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.includes('/requirements/r1/versions'))).toBe(false)
})
it('discards a previous page visit when the same task is reopened',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void,reads=0;const oldRequest=new Promise(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/requirement-link'))return ++reads===1?oldRequest:ok({link:{requirementId:'r2',requirementVersion:2}});if(url.endsWith('/requirements/r2/versions/2'))return ok({id:'r2',version:2,title:'当前需求'});if(url.includes('/requirements/r2/versions/page'))return ok({items:[{id:'r2',version:2,title:'当前需求'}]});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok([item])});vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(reads).toBe(1));await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByRole('button',{name:'打开关联需求 当前需求 第 2 版'})).toBeVisible();finish({ok:false,status:403});await oldRequest;await nextTick();expect(screen.getByRole('dialog',{name:'接口任务'})).toBeVisible();expect(screen.getByRole('button',{name:'打开关联需求 当前需求 第 2 版'})).toBeVisible()
})
it('does not display a cached requirement while a reopened task is being checked',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let reads=0;const pending=new Promise(()=>{})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/requirement-link'))return ++reads===1?ok({link:{requirementId:'r1',requirementVersion:1}}):pending;if(url.endsWith('/requirements/r1/versions/1'))return ok({id:'r1',version:1,title:'旧关联'});if(url.includes('/requirements/r1/versions/page'))return ok({items:[{id:'r1',version:1,title:'旧关联'}]});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok([item])});vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));expect(await screen.findByRole('button',{name:'打开关联需求 旧关联 第 1 版'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}));await fireEvent.click(screen.getByRole('button',{name:'查看详情 接口任务'}));await waitFor(()=>expect(reads).toBe(2));expect(screen.queryByRole('button',{name:'打开关联需求 旧关联 第 1 版'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled()
})

it('checks the linked requirement after a workbench jump activates the task page',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}]}));vi.stubGlobal('fetch',fetcher)
 let child:{openAssigned:(id:string)=>Promise<boolean>}|null=null;const active=ref(false)
 const Harness=defineComponent({setup:()=>()=>h(WorkItemWorkspace,{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:active.value,requirementLinksEnabled:true,autoRequirementCheck:true,ref:(value:unknown)=>{child=value as typeof child}})})
 render(Harness);expect(await child!.openAssigned('i1')).toBe(true);expect(fetcher).toHaveBeenCalledTimes(2);active.value=true;await nextTick();expect(await screen.findByText('当前已有关联需求的第 4 版，请核对变更。')).toBeVisible()
})

it('compares the linked and newer requirement descriptions inside the task',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'任务正文',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}]})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求',description:'旧正文'})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求',description:'新正文'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'比较需求版本 接口任务'}));expect(await screen.findByText('旧正文')).toBeVisible();expect(screen.getByText('新正文')).toBeVisible();expect(screen.getByText('验收条件请在需求详情中核对。')).toBeVisible();expect(fetcher.mock.calls.every(([,options])=>!options?.method || options.method==='GET')).toBe(true)
 await fireEvent.click(screen.getByRole('button',{name:'收起比较'}));expect(screen.queryByText('新正文')).not.toBeInTheDocument()
})

it('compares acceptance criteria alongside the requirement versions and retries a temporary failure',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}]})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求',description:'旧正文'})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求',description:'新正文'})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({version:4,criteria:'新版验收'})).mockResolvedValueOnce(ok({version:2,criteria:'旧版验收'})).mockResolvedValueOnce(ok({version:4,criteria:'新版验收'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true,requirementCriteriaEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'比较需求版本 接口任务'}));expect(await screen.findByText('验收条件暂不可用，请重试。')).toBeVisible();expect(screen.getByText('旧正文')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试验收条件'}));expect(await screen.findByText('旧版验收')).toBeVisible();expect(screen.getByText('新版验收')).toBeVisible();expect(fetcher.mock.calls.every(([,options])=>!options?.method || options.method==='GET')).toBe(true)
})
it('removes requirement comparison when criteria access is revoked',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}]})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求',description:'旧正文'})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求',description:'新正文'})).mockResolvedValueOnce({ok:false,status:403}).mockResolvedValueOnce(ok({version:4,criteria:'不可保留'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true,requirementCriteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'比较需求版本 接口任务'}));await waitFor(()=>expect(screen.queryByText('旧正文')).not.toBeInTheDocument());expect(screen.queryByText('不可保留')).not.toBeInTheDocument()
})
it('ignores late acceptance criteria after the comparison is closed',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1};const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let resolveOld!:(value:ReturnType<typeof ok>)=>void;const delayed=new Promise<ReturnType<typeof ok>>(resolve=>{resolveOld=resolve})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求'})).mockResolvedValueOnce(ok({items:[{id:'r1',version:4,title:'新需求'}]})).mockResolvedValueOnce(ok({id:'r1',version:2,title:'旧需求',description:'旧正文'})).mockResolvedValueOnce(ok({id:'r1',version:4,title:'新需求',description:'新正文'})).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({version:4,criteria:'新版验收'}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,requirementLinksEnabled:true,autoRequirementCheck:true,requirementCriteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'比较需求版本 接口任务'}));await screen.findByText('正在加载验收条件…');await fireEvent.click(screen.getByRole('button',{name:'收起比较'}));resolveOld(ok({version:2,criteria:'延迟旧验收'}));await nextTick();expect(screen.queryByText('延迟旧验收')).not.toBeInTheDocument();expect(screen.queryByText('新版验收')).not.toBeInTheDocument()
})

it('protects a custom field draft in the work item detail and saves it',async()=>{
 const item={id:{value:'i1'},title:'接口任务',status:'TODO',type:'TASK',version:1},field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})).mockResolvedValueOnce(ok([{field,value:null,revision:0}])).mockResolvedValueOnce(ok({field,value:'X-01',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,customFieldsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 接口任务'}));await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户编号'}));await fireEvent.update(screen.getByLabelText('字段值 客户编号'),'X-01');expect(screen.getByRole('button',{name:'关闭详情'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));expect(await screen.findByText('字段值已保存。')).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'关闭详情'})).toBeEnabled())
})


it('filters and exports work items with an unfilled custom field',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'缺少客户信息',status:'TODO',version:1,type:'TASK'};const row={item,priority:'NORMAL',startDate:null,dueDate:null}
 const fetcher=vi.fn(async(url:string)=>url.includes('/work-item-custom-fields')?ok([{id:'f1',name:'客户',type:'TEXT',enabled:true}]):url.includes('/export.csv')?{ok:true,blob:async()=>new Blob(['csv'])}:ok({items:[row],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=> 'blob:export'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,exportEnabled:true,customFieldFilterEnabled:true,customFieldExportEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 缺少客户信息'});await fireEvent.focus(screen.getByLabelText('自定义字段筛选'));await screen.findByRole('option',{name:'客户'});await fireEvent.update(screen.getByLabelText('自定义字段筛选'),'f1');await fireEvent.click(screen.getByLabelText('筛选未填写字段'));expect(screen.queryByLabelText('自定义字段筛选值')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.includes('customFieldId=f1')&&url.includes('customFieldEmpty=true')&&!url.includes('customFieldValue='))).toBe(true))
 await waitFor(()=>expect(screen.getByRole('button',{name:'导出工作项'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'导出工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'确认导出'}));await screen.findByText('工作项已导出。')
 const exported=String(fetcher.mock.calls.find(([url])=>url.includes('/export.csv'))?.[0]);expect(exported).toContain('customFieldEmpty=true');expect(exported).not.toContain('customFieldValue=');click.mockRestore()
})


it('refreshes the applied missing-field list after the field is filled without applying edited filters',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),item={id:{value:'i1'},title:'待补客户',status:'TODO',type:'TASK',version:1},row={item,priority:'NORMAL',startDate:null,dueDate:null},field={id:'f1',name:'客户',type:'TEXT',enabled:true,revision:1};let saved=false
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.includes('/work-item-custom-fields'))return ok([field])
  if(url.endsWith('/i1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})
  if(url.endsWith('/i1/custom-fields/f1')&&init?.method==='PUT'){saved=true;return ok({field,value:'ACME',revision:1})}
  if(url.endsWith('/i1/custom-fields'))return ok([{field,value:null,revision:0}])
  if(url.includes('/planned-page'))return ok({items:saved?[]:[row],nextCursor:null})
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,plannedListEnabled:true,customFieldFilterEnabled:true,customFieldsEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 待补客户'});await fireEvent.focus(screen.getByLabelText('自定义字段筛选'));await screen.findByRole('option',{name:'客户'});await fireEvent.update(screen.getByLabelText('自定义字段筛选'),'f1');await fireEvent.click(screen.getByLabelText('筛选未填写字段'));await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}))
 await waitFor(()=>expect(fetcher.mock.calls.filter(([url])=>url.includes('/planned-page')&&url.includes('customFieldEmpty=true')).length).toBe(1))
 await fireEvent.update(screen.getByLabelText('工作项关键字'),'未应用的输入');await fireEvent.click(screen.getByRole('button',{name:'查看详情 待补客户'}));await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户'}));await fireEvent.update(screen.getByLabelText('字段值 客户'),'ACME');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await screen.findByText('字段值已保存。');await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}))
 expect(await screen.findByText('当前筛选条件下暂无工作项。')).toBeVisible();expect(screen.getByLabelText('工作项关键字')).toHaveValue('未应用的输入')
 const calls=fetcher.mock.calls.map(([url])=>url).filter(url=>url.includes('/planned-page')&&url.includes('customFieldEmpty=true'));expect(calls).toHaveLength(2);expect(calls[1]).not.toContain('keyword=')
})
