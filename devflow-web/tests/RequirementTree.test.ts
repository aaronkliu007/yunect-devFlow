import {fireEvent,render,screen,waitFor,within} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementTree from '../src/components/RequirementTree.vue'
import {defineComponent,h,ref} from 'vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true}
it.each(['work-item','requirement'] as const)('shows authorized local member names in the %s tree',async(kind)=>{
 const id='00000000-0000-4000-8000-000000000123',issuer='https://devflow.local.invalid'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/members/local-names'))return ok({[id]:'李明'})
  if(url.includes('/lifecycle/batch'))return ok({r1:{requirementVersion:1,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false},ownerIssuer:issuer,ownerSubject:id}})
  return ok({items:[kind==='work-item'?{id:{value:'w1'},version:1,title:'研发任务',status:'TODO',type:'TASK',assigneeIssuer:issuer,assigneeSubject:id}:{id:'r1',version:1,title:'需求'}],nextCursor:null})
 }))
 render(RequirementTree,{props:{...props,kind,localNamesEnabled:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true}})
 expect(await screen.findByText('李明')).toBeVisible();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('clears tree data if member-name access is revoked',async()=>{
 const id='00000000-0000-4000-8000-000000000123'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:403}:ok({items:[{id:{value:'w1'},version:1,title:'受保护任务',status:'TODO',type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}],nextCursor:null})))
 const view=render(RequirementTree,{props:{...props,kind:'work-item',localNamesEnabled:true}})
 await waitFor(()=>expect(view.emitted()['access-denied']?.[0]).toEqual([403]));expect(screen.queryByText('受保护任务')).not.toBeInTheDocument();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('does not show a delayed member name after switching projects',async()=>{
 const id='00000000-0000-4000-8000-000000000123';let finish!:(value:ReturnType<typeof ok>)=>void
 const delayed=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/members/local-names'))return delayed
  if(url.includes('/projects/p/'))return ok({items:[{id:{value:'w1'},version:1,title:'旧项目任务',status:'TODO',type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}],nextCursor:null})
  return ok({items:[],nextCursor:null})
 }))
 const view=render(RequirementTree,{props:{...props,kind:'work-item',localNamesEnabled:true}})
 await screen.findByText('成员名称加载中');await view.rerender({selection:{tenant:'t',project:'other',name:'其他'}})
 finish(ok({[id]:'旧项目成员'}));await waitFor(()=>expect(screen.queryByText('旧项目任务')).not.toBeInTheDocument())
 expect(screen.queryByText('旧项目成员')).not.toBeInTheDocument()
})
it('refreshes applied search results after an item changes without applying pending input',async()=>{
 let done=false;const item=()=>({id:{value:'i'},version:done?2:1,title:'接口任务',status:done?'DONE':'TODO',type:'TASK'});const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);return ok({items:[item()],nextCursor:null})}));
 const parent=defineComponent({setup(){const tree=ref<InstanceType<typeof RequirementTree>|null>(null);return()=>h('div',[h('button',{onClick:()=>tree.value?.refresh()},'外部刷新'),h(RequirementTree,{...props,kind:'work-item',ref:tree})])}});render(parent);await screen.findByRole('button',{name:'接口任务'});await fireEvent.update(screen.getByLabelText('搜索工作项树'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await screen.findByRole('button',{name:'接口任务'});await fireEvent.update(screen.getByLabelText('搜索工作项树'),'未应用');done=true;await fireEvent.click(screen.getByRole('button',{name:'外部刷新'}));expect(await within(await screen.findByRole('table',{name:'工作项搜索结果'})).findByText('已完成')).toBeVisible();expect(screen.getByLabelText('搜索工作项树')).toHaveValue('未应用');expect(screen.getByText('搜索结果：接口')).toBeVisible();expect(urls.filter(url=>url.includes('/page?')).slice(-1)[0]).toContain(encodeURIComponent('接口'));
})
it('discards an earlier search response when a refresh starts while it is pending',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});let searches=0;const item=(title:string)=>({id:{value:'i'},version:1,title,status:'TODO',type:'TASK'});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/page?')?(++searches===1?delayed:ok({items:[item('最新结果')],nextCursor:null})):ok({items:[],nextCursor:null})));
 const parent=defineComponent({setup(){const tree=ref<InstanceType<typeof RequirementTree>|null>(null);return()=>h('div',[h('button',{onClick:()=>tree.value?.refresh()},'外部刷新'),h(RequirementTree,{...props,kind:'work-item',ref:tree})])}});render(parent);await fireEvent.update(screen.getByLabelText('搜索工作项树'),'结果');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await fireEvent.click(screen.getByRole('button',{name:'外部刷新'}));expect(await screen.findByRole('button',{name:'最新结果'})).toBeVisible();finish(ok({items:[item('过期结果')],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('过期结果')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'最新结果'})).toBeVisible()
})
it('searches all project work items without losing the expanded tree',async()=>{
 const root={id:{value:'p1'},version:1,title:'父任务',status:'TODO',type:'TASK'},child={id:{value:'c1'},version:1,title:'深层任务',status:'IN_PROGRESS',type:'TASK'};
 const mock=vi.fn(async(url:string)=>url.includes('/page?')?ok({items:[child],nextCursor:null}):url.includes('/children')?ok({items:[child],nextCursor:null}):ok({items:[root],nextCursor:null}));vi.stubGlobal('fetch',mock);
 const view=render(RequirementTree,{props:{...props,kind:'work-item'}});await fireEvent.click(await screen.findByRole('button',{name:'展开 父任务'}));await screen.findByRole('button',{name:'深层任务'});
 await fireEvent.update(screen.getByLabelText('搜索工作项树'),'深层');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));expect(await screen.findByText('搜索结果：深层')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索工作项树'),'新的条件');expect(screen.getByText('搜索结果：深层')).toBeVisible();expect(String(mock.mock.calls[mock.mock.calls.length-1]![0])).toContain('/work-items/page?keyword=');await fireEvent.click(await screen.findByRole('button',{name:'深层任务'}));expect(view.emitted().open?.[0]).toEqual([{id:'c1',version:1,title:'深层任务',status:'IN_PROGRESS',type:'TASK'}]);
 await fireEvent.click(screen.getByRole('button',{name:'返回工作项树'}));expect(screen.getByRole('button',{name:'收起 父任务'})).toBeVisible();expect(screen.getByRole('button',{name:'深层任务'})).toBeVisible();
})
it('pages search results and removes them on access denial',async()=>{
 const item=(id:string)=>({id:{value:id},version:1,title:`搜索${id}`,status:'TODO',type:'TASK'});const mock=vi.fn().mockResolvedValueOnce(ok({items:[item('root')],nextCursor:null})).mockResolvedValueOnce(ok({items:[item('one')],nextCursor:'cursor'})).mockResolvedValueOnce(ok({items:[item('two')],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);
 const view=render(RequirementTree,{props:{...props,kind:'work-item'}});await screen.findByRole('button',{name:'搜索root'});await fireEvent.update(screen.getByLabelText('搜索工作项树'),'搜索');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await screen.findByRole('button',{name:'搜索one'});await fireEvent.click(screen.getByRole('button',{name:'加载更多搜索结果'}));await screen.findByRole('button',{name:'搜索two'});expect(String(mock.mock.calls[2]![0])).toContain('before=cursor');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('搜索root')).not.toBeInTheDocument();expect(screen.queryByText('搜索one')).not.toBeInTheDocument();
})
it('does not show delayed search results after changing project',async()=>{
 let complete!:(result:unknown)=>void;const delayed=new Promise(resolve=>{complete=resolve});const mock=vi.fn(async(url:string)=>url.includes('/page?')?delayed:ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props:{...props,kind:'work-item'}});await waitFor(()=>expect(mock).toHaveBeenCalled());await fireEvent.update(screen.getByLabelText('搜索工作项树'),'保密');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));await view.rerender({selection:{tenant:'t',project:'other',name:'其他'}});complete(ok({items:[{id:{value:'private'},version:1,title:'保密工作项',status:'TODO',type:'TASK'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('保密工作项')).not.toBeInTheDocument()
})
it('loads roots, expands a child, pages, and opens the selected requirement',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'r1',version:1,title:'主需求'}],nextCursor:'r1'})).mockResolvedValueOnce(ok({items:[{id:'c1',version:2,title:'子需求'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r2',version:1,title:'其他需求'}],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props});await fireEvent.click(await screen.findByRole('button',{name:'展开 主需求'}));expect(await screen.findByRole('button',{name:'子需求'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'子需求'}));expect(view.emitted().open?.[0]).toEqual([{id:'c1',version:2,title:'子需求'}]);await fireEvent.click(screen.getByRole('button',{name:'加载更多根需求'}));expect(await screen.findByRole('button',{name:'其他需求'})).toBeVisible();expect(String(mock.mock.calls[2]![0])).toContain('after=r1')
})
it('clears loaded names when project access is revoked',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'r1',version:1,title:'受保护需求'}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props});await fireEvent.click(await screen.findByRole('button',{name:'展开 受保护需求'}));await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受保护需求')).not.toBeInTheDocument()
})
it('renders work item roots and children using the shared tree pattern',async()=>{
 const root={id:{value:'p1'},version:1,title:'父任务',status:'IN_PROGRESS',type:'TASK'},child={id:{value:'c1'},version:1,title:'子缺陷',status:'TODO',type:'DEFECT'};const mock=vi.fn().mockResolvedValueOnce(ok({items:[root],nextCursor:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props:{...props,kind:'work-item'}});await fireEvent.click(await screen.findByRole('button',{name:'展开 父任务'}));await fireEvent.click(await screen.findByRole('button',{name:'子缺陷'}));expect(view.emitted().open?.[0]).toEqual([{id:'c1',version:1,title:'子缺陷',status:'TODO',type:'DEFECT'}]);expect(String(mock.mock.calls[0]![0])).toContain('/work-items/tree/roots');expect(screen.getByText('进行中')).toBeVisible()
})

it('shows lifecycle status for roots and expanded child requirements',async()=>{
 const root={id:'r1',version:1,title:'主需求'},child={id:'c1',version:2,title:'子需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok(url.includes('c1')?{r1:{requirementVersion:1,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false}},c1:{requirementVersion:2,lifecycle:{status:'ACCEPTED',acceptanceOutdated:true}}}:{r1:{requirementVersion:1,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false}}}):url.includes('/tree/roots')?ok({items:[root],nextCursor:null}):ok({items:[child],nextCursor:null})));render(RequirementTree,{props:{...props,lifecycleEnabled:true}});expect(await screen.findByText('进行中')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'展开 主需求'}));expect(await screen.findByText('需重新验收')).toBeVisible()
})

it('removes tree content when lifecycle lookup reports revoked access',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?{ok:false,status:403}:ok({items:[{id:'r1',version:1,title:'受限需求'}],nextCursor:null})));const view=render(RequirementTree,{props:{...props,lifecycleEnabled:true}});await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受限需求')).not.toBeInTheDocument()
})

it('does not restore tree data from a delayed refresh after access is revoked',async()=>{
 let rejectSummary!:(value:unknown)=>void,finishRefresh!:(value:unknown)=>void;let roots=0,summaries=0;
 const summary=new Promise(resolve=>{rejectSummary=resolve}),refresh=new Promise(resolve=>{finishRefresh=resolve});
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?(++summaries===1?summary:new Promise(()=>{})):url.includes('/tree/roots')?(++roots===1?ok({items:[{id:'r1',version:1,title:'受限需求'}],nextCursor:null}):refresh):ok({items:[],nextCursor:null})));
 const view=render(RequirementTree,{props:{...props,lifecycleEnabled:true}});await screen.findByRole('button',{name:'受限需求'});await fireEvent.click(screen.getByRole('button',{name:'刷新需求树'}));
 rejectSummary({ok:false,status:403});await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受限需求')).not.toBeInTheDocument();
 finishRefresh(ok({items:[{id:'r1',version:1,title:'受限需求'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,40));expect(screen.queryByText('受限需求')).not.toBeInTheDocument();
})

it('discards responses after leaving the tree and reloads on return',async()=>{
 let finishOld!:(value:unknown)=>void;const old=new Promise(resolve=>{finishOld=resolve});let roots=0;
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/tree/roots')?(++roots===1?old:ok({items:[{id:'r2',version:1,title:'最新需求'}],nextCursor:null})):ok({items:[],nextCursor:null})));
 const view=render(RequirementTree,{props});await waitFor(()=>expect(roots).toBe(1));await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByText('最新需求')).toBeVisible();finishOld(ok({items:[{id:'r1',version:1,title:'旧需求'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,40));expect(screen.queryByText('旧需求')).not.toBeInTheDocument();expect(screen.getByText('最新需求')).toBeVisible();
})

it('shows the acceptance owner in the requirement tree',async()=>{const root={id:'r1',version:1,title:'主需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false},ownerIssuer:'iss',ownerSubject:'product'}}):ok({items:[root],nextCursor:null})));render(RequirementTree,{props:{...props,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});expect(await screen.findByText('product')).toBeVisible();expect(screen.getByRole('columnheader',{name:'验收负责人'})).toBeVisible()})

it('shows requirement numbers for roots and expanded children',async()=>{
 const root={id:'r1',version:1,title:'主需求'},child={id:'c1',version:2,title:'子需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({r1:123,c1:100001}):url.includes('/children')?ok({items:[child],nextCursor:null}):ok({items:[root],nextCursor:null})));render(RequirementTree,{props:{...props,publicNumberEnabled:true}});expect(await screen.findByText('REQ-00123')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'展开 主需求'}));expect(await screen.findByText('REQ-100001')).toBeVisible()
})
it('shows task and defect numbers in the tree and its search results',async()=>{
 const task={id:{value:'t1'},version:1,title:'任务',status:'TODO',type:'TASK'},bug={id:{value:'b1'},version:1,title:'缺陷',status:'TODO',type:'DEFECT'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({t1:123,b1:123456}):url.includes('/page?')?ok({items:[bug],nextCursor:null}):ok({items:[task,bug],nextCursor:null})));render(RequirementTree,{props:{...props,kind:'work-item',publicNumberEnabled:true}});expect(await screen.findByText('TASK-00123')).toBeVisible();expect(screen.getByText('BUG-123456')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索工作项树'),'123456');await fireEvent.click(screen.getByRole('button',{name:'搜索工作项'}));const table=await screen.findByRole('table',{name:'工作项搜索结果'});expect(await within(table).findByText('BUG-123456')).toBeVisible()
})

it('clears the tree when access is revoked during public number lookup',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?{ok:false,status:403}:ok({items:[{id:'r1',version:1,title:'受保护需求'}],nextCursor:null})));const view=render(RequirementTree,{props:{...props,publicNumberEnabled:true}});await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受保护需求')).not.toBeInTheDocument()
})

it('searches requirements by number across the project and preserves expanded branches',async()=>{
 const root={id:'r1',version:1,title:'主需求'},child={id:'c1',version:2,title:'子需求'},other={id:'r2',version:1,title:'其他需求'};const urls:string[]=[];const fetcher=vi.fn(async(url:string)=>{urls.push(url);if(url.includes('/public-numbers'))return ok({r1:1,c1:123,r2:1234});if(url.includes('/children'))return ok({items:[child],nextCursor:null});if(url.includes('/page?'))return ok(url.includes('after=cursor')?{items:[other],nextCursor:null}:{items:[child],nextCursor:'cursor'});return ok({items:[root],nextCursor:null})});vi.stubGlobal('fetch',fetcher);const view=render(RequirementTree,{props:{...props,publicNumberEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'展开 主需求'}));await screen.findByRole('button',{name:'子需求'});await fireEvent.update(screen.getByLabelText('搜索需求树'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));const table=await screen.findByRole('table',{name:'需求搜索结果'});expect(await within(table).findByText('REQ-00123')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多搜索结果'}));expect(await within(table).findByText('REQ-01234')).toBeVisible();expect(urls.some(url=>url.includes('/requirements/page?')&&url.includes('after=cursor')&&url.includes('keyword=123'))).toBe(true);await fireEvent.click(within(table).getByRole('button',{name:'子需求'}));expect(view.emitted('open')?.[0]).toEqual([{id:'c1',version:2,title:'子需求'}]);await fireEvent.click(screen.getByRole('button',{name:'返回需求树'}));expect(screen.getByRole('button',{name:'收起 主需求'})).toBeVisible();expect(screen.getByRole('button',{name:'子需求'})).toBeVisible()
})
it('clears requirement search results when a later page is denied',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/page?')?(url.includes('after=')?{ok:false,status:403}:ok({items:[{id:'r',version:1,title:'保密需求'}],nextCursor:'next'})):ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher);const view=render(RequirementTree,{props});await screen.findByText('暂无需求。');await fireEvent.update(screen.getByLabelText('搜索需求树'),'保密');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));expect(await screen.findByRole('button',{name:'保密需求'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多搜索结果'}));await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('保密需求')).not.toBeInTheDocument()
})

it('displays current lifecycle and owner for requirement search results',async()=>{
 const item={id:'r2',version:2,title:'测试需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r2:{requirementVersion:2,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false},ownerSubject:'产品负责人',ownerIssuer:'issuer'}}):url.includes('/page?')?ok({items:[item],nextCursor:null}):ok({items:[],nextCursor:null})));render(RequirementTree,{props:{...props,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});await screen.findByText('暂无需求。');await fireEvent.update(screen.getByLabelText('搜索需求树'),'测试');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));const table=await screen.findByRole('table',{name:'需求搜索结果'});expect(await within(table).findByText('进行中')).toBeVisible();expect(within(table).getByText('产品负责人')).toBeVisible()
})
it('discards an old requirement search response after switching project',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/page?')?delayed:ok({items:[],nextCursor:null})));const view=render(RequirementTree,{props});await screen.findByText('暂无需求。');await fireEvent.update(screen.getByLabelText('搜索需求树'),'保密');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await view.rerender({selection:{tenant:'t',project:'other',name:'其他'}});finish(ok({items:[{id:'r',version:1,title:'旧项目需求'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧项目需求')).not.toBeInTheDocument()
})
