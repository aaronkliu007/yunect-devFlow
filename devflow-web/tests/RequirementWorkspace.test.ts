import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import RequirementWorkspace from '../src/components/RequirementWorkspace.vue'

afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); vi.unstubAllEnvs(); sessionStorage.clear() })
it('shows a local acceptance owner by name rather than exposing the account id',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',item={id:'r1',version:1,title:'验收需求',description:''},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptanceOutdated:false},ownerIssuer:'https://devflow.local.invalid',ownerSubject:id}}):url.endsWith('/members/local-names')?ok({[id]:'张三'}):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true,localNamesEnabled:true}})
 expect(await screen.findByText('张三')).toBeVisible();expect(screen.queryByText(id)).toBeNull()
})
it.each([503,403])('handles local owner directory failure %s without exposing the account id',async status=>{
 const id='123e4567-e89b-42d3-a456-426614174000',item={id:'r1',version:1,title:'验收需求',description:''},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptanceOutdated:false},ownerIssuer:'https://devflow.local.invalid',ownerSubject:id}}):url.endsWith('/members/local-names')?{ok:false,status}:ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true,localNamesEnabled:true}})
 if(status===503)expect(await screen.findByText('成员名称暂不可用')).toBeVisible()
 else await waitFor(()=>expect(screen.queryByRole('button',{name:'查看详情 验收需求'})).toBeNull())
 expect(screen.queryByText(id)).toBeNull()
})
it('ignores a late local owner name after switching projects',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',item={id:'r1',version:1,title:'旧项目需求',description:''},ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptanceOutdated:false},ownerIssuer:'https://devflow.local.invalid',ownerSubject:id}}):url.endsWith('/members/local-names')?new Promise(resolve=>{finish=resolve}):ok(url.includes('/projects/p/')?[item]:[])))
 const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true,localNamesEnabled:true}})
 await screen.findByText('成员名称加载中');await view.rerender({selection:{tenant:'a',project:'p2',name:'新项目',permissions:['VIEW']}});finish(ok({[id]:'旧项目成员'}));await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.queryByText('旧项目成员')).toBeNull();expect(screen.queryByText(id)).toBeNull()
})
it('allows task decomposition from requirement details and keeps the detail open',async()=>{
 const item={id:'r1',version:2,title:'客户注册',description:'需求正文'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/versions/2')?item:[item]})})))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,manualDecompositionEnabled:true,manualSourceBoundEnabled:true},global:{stubs:{ManualDecomposition:{props:['requirement'],template:'<div>分解 {{requirement.title}} 第 {{requirement.version}} 版<button @click="$emit(\'close\')">关闭分解</button></div>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 客户注册'}))
 const dialog=await screen.findByRole('dialog',{name:'客户注册'})
 await fireEvent.click(within(dialog).getByRole('button',{name:'分解任务'}))
 expect(within(dialog).getByText('分解 客户注册 第 2 版')).toBeVisible()
 await fireEvent.click(within(dialog).getByRole('button',{name:'关闭需求详情'}))
 expect(screen.getByRole('dialog',{name:'客户注册'})).toBeVisible()
 await fireEvent.click(within(dialog).getByRole('button',{name:'关闭分解'}))
 expect(screen.getByRole('dialog',{name:'客户注册'})).toBeVisible()
})
it('does not offer task decomposition in details without create and update permissions',async()=>{
 const item={id:'r1',version:1,title:'只读需求',description:''}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/versions/1')?item:[item]})})))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,manualDecompositionEnabled:true,manualSourceBoundEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 只读需求'}))
 expect(within(await screen.findByRole('dialog',{name:'只读需求'})).queryByRole('button',{name:'分解任务'})).toBeNull()
})
it('does not restore an older linked-work list after decomposition changes tasks',async()=>{
 const item={id:'r1',version:1,title:'分解需求',description:''},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 let finish!:(result:unknown)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items?')?new Promise(resolve=>{finish=resolve}):url.includes('/versions/1')?ok(item):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,manualDecompositionEnabled:true,manualSourceBoundEnabled:true},global:{stubs:{ManualDecomposition:{template:'<button @click="$emit(\'tasks-may-have-changed\',{tenant:\'a\',project:\'p\'})">模拟任务创建</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 分解需求'}))
 await screen.findByRole('dialog',{name:'分解需求'})
 await fireEvent.click(screen.getByRole('button',{name:'分解任务'}))
 await fireEvent.click(screen.getByRole('button',{name:'查看关联工作项'}))
 await fireEvent.click(screen.getByRole('button',{name:'模拟任务创建'}))
 finish(ok({items:[],nextCursor:null}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'查看关联工作项'})).toBeEnabled())
 expect(screen.queryByText('暂无关联工作项。')).toBeNull()
})
it('still handles access denial from an invalidated linked-work query',async()=>{
 const item={id:'r1',version:1,title:'受限需求',description:''},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 let finish!:(result:unknown)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items?')?new Promise(resolve=>{finish=resolve}):url.includes('/versions/1')?ok(item):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,manualDecompositionEnabled:true,manualSourceBoundEnabled:true},global:{stubs:{ManualDecomposition:{template:'<button @click="$emit(\'tasks-may-have-changed\',{tenant:\'a\',project:\'p\'})">模拟任务创建</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 受限需求'}));await screen.findByRole('dialog',{name:'受限需求'})
 await fireEvent.click(screen.getByRole('button',{name:'分解任务'}));await fireEvent.click(screen.getByRole('button',{name:'查看关联工作项'}));await fireEvent.click(screen.getByRole('button',{name:'模拟任务创建'}))
 finish({ok:false,status:403})
 await waitFor(()=>expect(screen.queryByRole('dialog',{name:'受限需求'})).toBeNull())
 expect(screen.queryByText('受限需求')).toBeNull()
})
it('refreshes the last applied requirement filter on return without applying edited input',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn().mockResolvedValueOnce(ok([{id:'r1',version:1,title:'初始',description:''}])).mockResolvedValueOnce(ok({items:[{id:'r1',version:1,title:'旧需求',description:''}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',version:2,title:'新需求',description:''}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);const props={accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}
 const view=render(RequirementWorkspace,{props});await screen.findByRole('button',{name:'查看详情 初始'});await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'),'旧条件');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await screen.findByRole('button',{name:'查看详情 旧需求'});await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'),'未应用')
 await view.rerender({...props,active:false});await view.rerender({...props,active:true})
 expect(await screen.findByRole('button',{name:'查看详情 新需求'})).toBeVisible();expect(screen.getByLabelText('需求标题或编号筛选')).toHaveValue('未应用');expect(String(fetcher.mock.calls[2]![0])).toContain(encodeURIComponent('旧条件'))
})
it('preserves a requirement draft across navigation and refreshes after clearing it',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),fetcher=vi.fn().mockResolvedValueOnce(ok([{id:'r1',version:1,title:'旧需求',description:''}])).mockResolvedValueOnce(ok([{id:'r1',version:2,title:'新需求',description:''}]))
 vi.stubGlobal('fetch',fetcher);const props={accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true};const view=render(RequirementWorkspace,{props})
 await screen.findByRole('button',{name:'查看详情 旧需求'});await fireEvent.click(screen.getByRole('button',{name:'新建需求'}));await fireEvent.update(screen.getByLabelText('需求管理标题'),'未完成需求')
 await view.rerender({...props,active:false});await view.rerender({...props,active:true});expect(screen.getByLabelText('需求管理标题')).toHaveValue('未完成需求');expect(fetcher).toHaveBeenCalledTimes(1)
 await fireEvent.click(screen.getByRole('button',{name:'清空内容'}));expect(await screen.findByRole('button',{name:'查看详情 新需求'})).toBeVisible()
})
it('opens the configured messaging product with only the requirement locator',async()=>{
 vi.stubEnv('VITE_MSGFLOW_ORIGIN','https://msgflow.example.test');const id='48ce90ea-6206-46a6-b00a-a2c7356a9046',item={id,version:1,title:'交付需求',description:'敏感需求正文'}
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/1')?ok(item):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'secret-token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 交付需求'}));const link=await screen.findByRole('link',{name:'在 msgFlow 查看讨论'});expect(link.getAttribute('href')).toBe(`https://msgflow.example.test/#/requirement-source?tenant=a&project=p&id=${id}`);expect(link.getAttribute('href')).not.toContain('secret-token');expect(link.getAttribute('href')).not.toContain('敏感需求正文')
})
it('clears the underlying requirement tree when a detail component loses access',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:'r1',version:1,title:'保密根需求',description:'保密正文'};let rejectDetailNumber!:(value:unknown)=>void;const pending=new Promise(resolve=>{rejectDetailNumber=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/r1/public-number')?pending:url.includes('/public-numbers?')?ok({r1:1}):url.includes('/tree/roots')?ok({items:[item],nextCursor:null}):url.endsWith('/versions/1')?ok(item):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true,publicNumberEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 保密根需求'});await fireEvent.click(screen.getByRole('button',{name:'需求树'}));await fireEvent.click(await screen.findByRole('button',{name:'保密根需求'}));await screen.findByRole('dialog',{name:'保密根需求'});rejectDetailNumber({ok:false,status:403});await waitFor(()=>expect(screen.queryByRole('dialog',{name:'保密根需求'})).not.toBeInTheDocument());expect(screen.queryByRole('button',{name:'保密根需求',hidden:true})).not.toBeInTheDocument()
})
it('does not open a late requirement detail after project access is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:'r1',version:1,title:'保密需求详情',description:'保密正文'};let deny!:(value:unknown)=>void,finish!:(value:unknown)=>void;const numbers=new Promise(resolve=>{deny=resolve}),detail=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers?')?numbers:url.endsWith('/versions/1')?detail:ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 保密需求详情'}));deny({ok:false,status:403});await waitFor(()=>expect(screen.queryByText('保密需求详情')).not.toBeInTheDocument());finish(ok(item));await detail;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('dialog',{name:'保密需求详情'})).not.toBeInTheDocument();expect(screen.queryByText('保密正文')).not.toBeInTheDocument()
})
it('retains a copy of an edited requirement when access is lost during save',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:'r1',version:1,title:'原需求',description:'原内容'};let rejectNumber!:(value:unknown)=>void,finishSave!:(value:unknown)=>void;const numbers=new Promise(resolve=>{rejectNumber=resolve}),save=new Promise(resolve=>{finishSave=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.includes('/public-numbers?')?numbers:init?.method==='PUT'?save:ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'编辑 原需求'}));await fireEvent.update(screen.getByLabelText('需求管理内容'),'需要保留的修改');await fireEvent.click(screen.getByRole('button',{name:'预览修改'}));await fireEvent.click(screen.getByRole('button',{name:'确认保存修改'}));rejectNumber({ok:false,status:403})
 expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('需要保留的修改');expect(screen.queryByRole('button',{name:'编辑 原需求'})).not.toBeInTheDocument();finishSave(ok({...item,version:2,description:'需要保留的修改'}));await save;await new Promise(resolve=>setTimeout(resolve,0));expect((screen.getByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('需要保留的修改');expect(screen.queryByText('需求已保存')).not.toBeInTheDocument()
})
it('clears the requirement tree when a number lookup loses project access',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:'r1',version:1,title:'保密需求树',description:''};let rejectNumber!:(value:unknown)=>void;const pending=new Promise(resolve=>{rejectNumber=resolve})
 let numberCalls=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers?')?(++numberCalls===1?pending:ok({r1:1})):url.includes('/tree/roots')?ok({items:[item],nextCursor:null}):ok([item])))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true,publicNumberEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 保密需求树'});await fireEvent.click(screen.getByRole('button',{name:'需求树'}));await screen.findByRole('button',{name:'保密需求树'});await waitFor(()=>expect(numberCalls).toBeGreaterThan(1));rejectNumber({ok:false,status:403});await waitFor(()=>expect(screen.queryByRole('button',{name:'保密需求树',hidden:true})).not.toBeInTheDocument())
})
it('does not restore a late requirement list after another request loses access',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:'r1',version:1,title:'保密需求列表',description:''};let rejectNumber!:(value:unknown)=>void,finishList!:(value:unknown)=>void;const numbers=new Promise(resolve=>{rejectNumber=resolve}),list=new Promise(resolve=>{finishList=resolve});let calls=0,numberCalls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers?')?(++numberCalls===1?numbers:ok({r1:1})):++calls===1?ok([item]):list))
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,publicNumberEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 保密需求列表'});await fireEvent.click(screen.getByRole('button',{name:'刷新列表'}));await waitFor(()=>expect(calls).toBe(2));rejectNumber({ok:false,status:403});await waitFor(()=>expect(screen.queryByText('保密需求列表')).not.toBeInTheDocument());finishList(ok([item]));await list;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('保密需求列表')).not.toBeInTheDocument()
})
it('refreshes the applied iteration filter after changing a requirement iteration',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:'r1',version:1,title:'需求一',description:''};let linked=true;const urls:string[]=[];const mock=vi.fn(async(url:string,init?:RequestInit)=>{urls.push(url);if(url.endsWith('/r1/iteration')&&init?.method==='PUT'){linked=false;return ok({revision:2,targetId:null,targetRevision:null,targetName:null})}if(url.endsWith('/r1/iteration'))return ok(linked?{revision:1,targetId:'it1',targetRevision:1,targetName:'迭代一'}:{revision:2,targetId:null,targetRevision:null,targetName:null});if(url.endsWith('/iterations/it1'))return ok({id:'it1',name:'迭代一',revision:1,status:'ACTIVE'});if(url.endsWith('/iterations'))return ok({items:[{id:'it1',name:'迭代一',revision:1,status:'ACTIVE'}],nextCursor:null});if(url.includes('/lifecycle/page'))return ok({items:linked?[item]:[],nextCursor:null});if(url.endsWith('/r1/versions/1'))return ok(item);return ok([item])});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,iterationEnabled:true}});await screen.findByRole('button',{name:'查看详情 需求一'});await fireEvent.focus(screen.getByLabelText('需求迭代筛选'));await screen.findByRole('option',{name:'迭代一'});await fireEvent.update(screen.getByLabelText('需求迭代筛选'),'it1');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await waitFor(()=>expect(screen.getByRole('button',{name:'查看详情 需求一'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'查看详情 需求一'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置所属迭代'}));await waitFor(()=>expect(screen.getByLabelText('所属迭代')).toBeEnabled());await fireEvent.update(screen.getByLabelText('所属迭代'),'');await fireEvent.click(screen.getByRole('button',{name:'保存所属迭代'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看详情 需求一'})).not.toBeInTheDocument());expect(urls.filter(x=>x.includes('/lifecycle/page')&&x.includes('iterationId=it1'))).toHaveLength(2)
})
it('filters requirements by iteration with status and keyword on the server',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:'r1',version:1,title:'身份核验',description:''};const mock=vi.fn(async(url:string)=>{if(url.includes('/iterations'))return ok({items:[{id:'it1',name:'第一迭代'}],nextCursor:null});if(url.includes('/lifecycle/page'))return ok({items:[item],nextCursor:null});if(url.includes('/lifecycle/batch'))return ok({});return ok([item])});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,iterationEnabled:true,lifecycleEnabled:true}});await screen.findByRole('button',{name:'查看详情 身份核验'});await fireEvent.focus(screen.getByLabelText('需求迭代筛选'));await screen.findByRole('option',{name:'第一迭代'});await fireEvent.update(screen.getByLabelText('需求迭代筛选'),'it1');await fireEvent.update(screen.getByLabelText('需求状态筛选'),'PLANNED');await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'),'身份');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>String(url).includes('/lifecycle/page') && String(url).includes('iterationId=it1') && String(url).includes('status=PLANNED') && String(url).includes('keyword='))).toBe(true))
})
it('retains the applied iteration when loading another requirement page',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const a={id:'r1',version:1,title:'需求一',description:''},b={id:'r2',version:1,title:'需求二',description:''};const mock=vi.fn(async(url:string)=>{if(url.includes('/iterations'))return ok({items:[{id:'it1',name:'第一迭代'}],nextCursor:null});if(url.includes('/lifecycle/page'))return url.includes('after=r1')?ok({items:[b],nextCursor:null}):ok({items:[a],nextCursor:'r1'});return ok([a])});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,iterationEnabled:true}});await screen.findByRole('button',{name:'查看详情 需求一'});await fireEvent.focus(screen.getByLabelText('需求迭代筛选'));await screen.findByRole('option',{name:'第一迭代'});await fireEvent.update(screen.getByLabelText('需求迭代筛选'),'it1');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多'}));await screen.findByRole('button',{name:'查看详情 需求二'});expect(mock.mock.calls.some(([url])=>String(url).includes('after=r1')&&String(url).includes('iterationId=it1'))).toBe(true)
})
it('does not show iteration choices returned after switching projects',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let resolveOld!:(value:unknown)=>void;const pending=new Promise(resolve=>{resolveOld=resolve});const item={id:'r1',version:1,title:'需求',description:''};const mock=vi.fn(async(url:string)=>url.includes('/iterations')?pending:ok([item]));vi.stubGlobal('fetch',mock)
 const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,iterationEnabled:true}});await screen.findByRole('button',{name:'查看详情 需求'});await fireEvent.focus(screen.getByLabelText('需求迭代筛选'));await view.rerender({selection:{tenant:'a',project:'other',name:'其他项目',permissions:['VIEW']}});resolveOld(ok({items:[{id:'secret',name:'原项目迭代'}],nextCursor:null}));await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'原项目迭代'})).not.toBeInTheDocument()
})
it('opens the import flow and refreshes the list after confirmation',async()=>{const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:'r1',version:1,title:'导入需求',description:'内容'};const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/requirement-imports') && init?.method==='POST')return ok({id:'batch',state:'PREVIEW',items:[item]});if(url.endsWith('/batch/confirm'))return ok({id:'batch',state:'COMMITTED',items:[item]});return ok([item])});vi.stubGlobal('fetch',mock);render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,excelImportEnabled:true}});await screen.findByRole('button',{name:'查看详情 导入需求'});await fireEvent.click(screen.getByRole('button',{name:'导入'}));expect(screen.queryByRole('button',{name:'导入'})).not.toBeInTheDocument();await fireEvent.change(screen.getByLabelText('选择需求表格'),{target:{files:[new File(['data'],'a.xlsx')]}});await fireEvent.click(screen.getByRole('button',{name:'预览'}));await fireEvent.click(await screen.findByRole('button',{name:'确认导入'}));expect(await screen.findByText('需求已导入。')).toBeVisible();expect(screen.queryByLabelText('选择需求表格')).not.toBeInTheDocument()})
it('blocks switching projects when an import preview cannot be recovered',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const item={id:'r1',version:1,title:'待导入',description:'内容'}
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/requirement-imports') && init?.method==='POST'?ok({id:'batch',state:'PREVIEW',items:[item]}):url.endsWith('/batch/cancel')?ok(true):ok([item])))
 const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,excelImportEnabled:true}});await screen.findByRole('button',{name:'查看详情 待导入'});await fireEvent.click(screen.getByRole('button',{name:'导入'}));await fireEvent.change(screen.getByLabelText('选择需求表格'),{target:{files:[new File(['data'],'a.xlsx')]}});await fireEvent.click(screen.getByRole('button',{name:'预览'}));await screen.findByText('当前会话无法保存恢复信息，请保持页面打开直到导入完成。')
 const exposed=(view.container.firstElementChild as any).__vueParentComponent.exposed;expect(exposed.canSwitchProject()).toBe(false);await fireEvent.click(screen.getByRole('button',{name:/^关闭$/}));await waitFor(()=>expect(exposed.canSwitchProject()).toBe(true))
})
it('switches to the tree and opens a child requirement detail',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const root={id:'r1',version:1,title:'根需求',description:''},child={id:'c1',version:1,title:'子需求',description:'细节'}
 const mock=vi.fn().mockResolvedValueOnce(ok([root])).mockResolvedValueOnce(ok({items:[root],nextCursor:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null})).mockResolvedValueOnce(ok(child)).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,hierarchyEnabled:true}});await screen.findByRole('button',{name:'查看详情 根需求'});await fireEvent.click(screen.getByRole('button',{name:'需求树'}));await fireEvent.click(await screen.findByRole('button',{name:'展开 根需求'}));await fireEvent.click(await screen.findByRole('button',{name:'子需求'}));expect(await screen.findByRole('dialog',{name:'子需求'})).toBeVisible();expect(screen.getByText('细节')).toBeVisible()
})
it('refreshes the tree after a child is created from a tree detail',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const root={id:'r1',version:1,title:'根需求',description:''};let rootsLoaded=0
 const mock=vi.fn(async(input:unknown,init?:RequestInit)=>{const path=String(input);if(path.includes('/tree/roots')){rootsLoaded++;return ok({items:[root],nextCursor:null})}if(path.endsWith('/r1/versions/1'))return ok(root);if(path.endsWith('/r1/parent'))return ok({revision:0,parentId:null});if(path.endsWith('/r1/children') && init?.method==='POST')return ok({id:'new',title:'子需求',version:1});if(path.endsWith('/r1/children'))return ok({items:[],nextCursor:null});return ok([root])});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,hierarchyEnabled:true}});await screen.findByRole('button',{name:'查看详情 根需求'});await fireEvent.click(screen.getByRole('button',{name:'需求树'}));await fireEvent.click(await screen.findByRole('button',{name:'根需求'}));await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'子需求');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));await screen.findByText('子需求已创建。');await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));await waitFor(()=>expect(rootsLoaded).toBe(2))
})

it('opens a child requirement and protects an unfinished parent selection',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const parent={id:'r1',version:1,title:'主需求',description:'主描述'},child={id:'r2',version:1,title:'子需求',description:'子描述'}
 const mock=vi.fn().mockResolvedValueOnce(ok([parent])).mockResolvedValueOnce(ok(parent)).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null})).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null})).mockResolvedValueOnce(ok(child)).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,hierarchyEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 主需求'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置上级需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置上级需求'}));await screen.findByRole('button',{name:'选择上级需求 子需求'});await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));expect(await screen.findByText(/请先处理尚未完成的需求关系操作/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'取消'}));await waitFor(()=>expect(screen.getByRole('button',{name:'子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'子需求'}));expect(await screen.findByRole('dialog',{name:'子需求'})).toBeVisible()
})

it('shows the public number of linked work items',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),requirement={id:'r1',version:3,title:'身份核验',description:'说明'},linked={item:{id:{value:'i1'},title:'核验接口',status:'TODO',type:'TASK'},requirementVersion:3}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items/public-numbers')?ok({i1:123}):url.includes('/requirements/public-numbers')?ok({r1:1}):url.endsWith('/public-number')?ok(1):url.includes('/requirements/r1/work-items')?ok({items:[linked],nextCursor:null}):url.includes('/versions/3')?ok(requirement):ok([requirement])))
 render(RequirementWorkspace,{props:{accessToken:'token',publicNumberEnabled:true,manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项'}));expect(await screen.findByText('TASK-00123')).toBeVisible()
})
it('shows linked work items with their pinned requirement version and opens a selected item', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const requirement = { id: 'r1', version: 3, title: '身份核验', description: '验收条件' }
  const linked = { item: { id: { value: 'i1' }, title: '实现核验接口', status: 'IN_PROGRESS', type: 'TASK' }, requirementVersion: 2 }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(requirement)).mockResolvedValueOnce(ok({ items: [linked], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, manualSourceBoundEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 身份核验' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看关联工作项' }))
  expect(await screen.findByText(/关联需求第 2 版/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '打开工作项 实现核验接口' }))
  expect(view.emitted()['open-work-item']?.[0]).toEqual(['i1'])
  expect(fetchMock.mock.calls[2]?.[0]).toContain('/requirements/r1/work-items')
})

it('distinguishes links older and newer than the requirement version being viewed',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const requirement={id:'r1',version:3,title:'身份核验',description:''};const link=(id:string,version:number)=>({item:{id:{value:id},title:`任务 ${id}`,status:'TODO',type:'TASK'},requirementVersion:version});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(requirement)).mockResolvedValueOnce(ok({items:[link('old',2),link('same',3),link('new',4)],nextCursor:null})));render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项'}));const old=(await screen.findByRole('button',{name:'打开工作项 任务 old'})).closest('li')!;expect(old).toHaveTextContent('关联版本早于当前查看版本，请核对');expect(screen.getAllByText('关联版本早于当前查看版本，请核对')).toHaveLength(1);expect(screen.getByRole('button',{name:'打开工作项 任务 new'}).closest('li')).toHaveTextContent('关联版本晚于当前查看版本，请核对')
})

it('loads linked work items page by page and removes them on permission revocation', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const requirement = { id: 'r1', version: 3, title: '身份核验', description: '' }
  const linked = (id: string) => ({ item: { id: { value: id }, title: `任务 ${id}`, status: 'TODO', type: 'TASK' }, requirementVersion: 1 })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(requirement))
    .mockResolvedValueOnce(ok({ items: [linked('i1')], nextCursor: 'i1' })).mockResolvedValueOnce(ok({ items: [linked('i2')], nextCursor: 'i2' })).mockResolvedValueOnce({ ok: false, status: 403 })
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, manualSourceBoundEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 身份核验' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看关联工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多关联工作项' }))
  expect(await screen.findByText('任务 i2')).toBeVisible()
  expect(fetchMock.mock.calls[3]?.[0]).toContain('after=i1')
  await fireEvent.click(screen.getByRole('button', { name: '加载更多关联工作项' }))
  await waitFor(() => expect(screen.queryByText('任务 i2')).not.toBeInTheDocument())
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})

it('searches the full requirement list and keeps the applied keyword while paging', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([{ id: 'r0', version: 1, title: '其他需求', description: '' }]))
    .mockResolvedValueOnce(ok({ items: [{ id: 'r1', version: 1, title: '授权需求', description: '' }], nextCursor: 'r1' }))
    .mockResolvedValueOnce(ok({ items: [{ id: 'r2', version: 1, title: '授权核验', description: '' }], nextCursor: null }))
    .mockResolvedValueOnce(ok([{ id: 'r0', version: 1, title: '其他需求', description: '' }]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByText('其他需求')
  await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'), '授权')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  expect(await screen.findByText('授权需求')).toBeVisible()
  expect(screen.queryByText('其他需求')).not.toBeInTheDocument()
  await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'), '未应用')
  await fireEvent.click(screen.getByRole('button', { name: '加载更多' }))
  expect(await screen.findByText('授权核验')).toBeVisible()
  const query = new URL(String(fetchMock.mock.calls[2]?.[0]), 'http://localhost').searchParams
  expect(query.get('keyword')).toBe('授权')
  expect(query.get('after')).toBe('r1')
  expect(screen.getByText('搜索条件已修改，当前列表仍是上次搜索结果。')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  expect(await screen.findByText('其他需求')).toBeVisible()
  expect(screen.queryByText('授权核验')).not.toBeInTheDocument()
})

it('keeps prior results after a failed search and clears them after access is revoked', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([{ id: 'r1', version: 1, title: '原需求', description: '' }]))
    .mockResolvedValueOnce({ ok: false, status: 500 }).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByText('原需求')
  await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'), '授权')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.getByText('原需求')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  await waitFor(() => expect(screen.queryByText('原需求')).not.toBeInTheDocument())
})

it('keeps the applied search when saving a requirement', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 1, title: '授权需求', description: '初始' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({ items: [item], nextCursor: null }))
    .mockResolvedValueOnce(ok({ ...item, version: 2, description: '修改' })).mockResolvedValueOnce(ok({ items: [{ ...item, version: 2, description: '修改' }], nextCursor: null }))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByText('授权需求')
  await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'), '授权')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
  await fireEvent.click(screen.getByRole('button', { name: '编辑 授权需求' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(4))
  expect(new URL(String(fetchMock.mock.calls[3]?.[0]), 'http://localhost').searchParams.get('keyword')).toBe('授权')
})

it('ignores a search result from a previous identity', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([{ id: 'old', version: 1, title: '旧需求', description: '' }]))
    .mockReturnValueOnce(delayed).mockResolvedValueOnce(ok([{ id: 'new', version: 1, title: '新需求', description: '' }])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await screen.findByText('旧需求')
  await fireEvent.update(screen.getByLabelText('需求标题或编号筛选'), '秘密')
  await fireEvent.click(screen.getByRole('button', { name: '搜索需求' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok({ items: [{ id: 'secret', version: 1, title: '旧账号搜索结果', description: '' }], nextCursor: null }))
  expect(await screen.findByText('新需求')).toBeVisible()
  expect(screen.queryByText('旧账号搜索结果')).not.toBeInTheDocument()
  expect(screen.getByLabelText('需求标题或编号筛选')).toHaveValue('')
})

it('does not expose a saved-list response after an identity switch', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 1, title: '需求', description: '原始' }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({ ...item, version: 2 }))
    .mockReturnValueOnce(delayed).mockResolvedValueOnce(ok([{ id: 'new', version: 1, title: '新账号需求', description: '' }]))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3))
  await view.rerender({ accessToken: 'new' })
  finish(ok([{ ...item, title: '旧账号保存后的结果' }]))
  expect(await screen.findByText('新账号需求')).toBeVisible()
  expect(screen.queryByText('旧账号保存后的结果')).not.toBeInTheDocument()
})

it('loads older requirement versions and clears history on permission revocation', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const requirement = { id: 'r1', version: 101, title: '需求', description: '' }
  const history = Array.from({ length: 100 }, (_, i) => ({ ...requirement, version: 101 - i }))
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(history))
    .mockResolvedValueOnce(ok({ items: [{ ...requirement, version: 1 }], nextBefore: 1 }))
    .mockResolvedValueOnce({ ok: false, status: 403, json: async () => ({ message: '无权限' }) })
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看版本 需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '加载更早版本' }))
  expect(await screen.findByText('第 1 版 · 需求')).toBeVisible()
  expect(fetchMock.mock.calls[2]?.[0]).toContain('/requirements/r1/versions/page?before=2')
  await fireEvent.click(screen.getByRole('button', { name: '加载更早版本' }))
  await waitFor(() => expect(screen.queryByText('第 1 版 · 需求')).not.toBeInTheDocument())
})

it('ignores version history returned for a previous identity', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 1, title: '需求', description: '' }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(delayed))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看版本 需求' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok([{ ...item, title: '旧身份历史' }]))
  await waitFor(() => expect(screen.getByRole('button', { name: '查看需求' })).toBeEnabled())
  expect(screen.queryByText('第 1 版 · 旧身份历史')).not.toBeInTheDocument()
})

it('loads further requirements and removes them if access is revoked', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `id-${i}`, version: 1, title: `需求 ${i}`, description: '' }))
  const fetchMock = vi.fn().mockResolvedValueOnce(ok(first)).mockResolvedValueOnce(ok({ items: [{ id: 'last', version: 1, title: '第 101 条', description: '' }], nextCursor: 'last' })).mockResolvedValueOnce({ ok: false, status: 403, json: async () => ({ message: '无权限' }) })
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多' }))
  expect(await screen.findByText('第 101 条')).toBeVisible()
  expect(fetchMock.mock.calls[1]?.[0]).toContain('/requirements/page?after=id-99')
  await fireEvent.click(screen.getByRole('button', { name: '加载更多' }))
  await waitFor(() => expect(screen.queryByText('第 101 条')).not.toBeInTheDocument())
})

it('ignores a page returned for a previous identity', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `id-${i}`, version: 1, title: `旧需求 ${i}`, description: '' }))
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(first)).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok([{ id: 'new', version: 1, title: '新账号需求', description: '' }])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok({ items: [{ id: 'secret', version: 1, title: '旧账号后续需求', description: '' }], nextCursor: null }))
  expect(await screen.findByText('新账号需求')).toBeVisible()
  expect(screen.queryByText('旧账号后续需求')).not.toBeInTheDocument()
})

it('loads the current project on entry without displaying a previous identity response', async () => {
  let finish!: (value: unknown) => void
  const oldRequest = new Promise(resolve => { finish = resolve })
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockReturnValueOnce(oldRequest).mockResolvedValueOnce(ok([{ id: 'new', version: 1, title: '新账号需求', description: '' }]))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1))
  await view.rerender({ accessToken: 'new' })
  finish(ok([{ id: 'old', version: 1, title: '旧账号需求', description: '' }]))
  expect(await screen.findByText('新账号需求')).toBeVisible()
  expect(screen.getByRole('table', { name: '项目需求' })).toBeVisible()
  expect(screen.getByRole('columnheader', { name: '版本' })).toBeVisible()
  expect(screen.queryByText('旧账号需求')).not.toBeInTheDocument()
})

it('opens a requirement detail through the authorized version endpoint for read-only users', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 3, title: '身份核验', description: '验收条件' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(item))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true } })
  const opener = await screen.findByRole('button', { name: '查看详情 身份核验' })
  await fireEvent.click(opener)
  expect(await screen.findByRole('dialog', { name: '身份核验' })).toHaveTextContent('验收条件')
  expect(fetchMock.mock.calls[1]?.[0]).toContain('/requirements/r1/versions/3')
  expect(screen.queryByRole('button', { name: '编辑 身份核验' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '关闭需求详情' }))
  expect(opener).toHaveFocus()
})

it('does not reveal an old identity detail after a session changes', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 3, title: '身份核验', description: '旧资料' }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok([item]))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 身份核验' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok(item))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3))
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})

it('does not open requirement details after access is denied', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: 'r1', version: 1, title: '身份核验', description: '内容' }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ ok: false, status: 403, json: async () => ({ message: '无权限' }) }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 身份核验' }))
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
  expect(screen.queryByRole('button', { name: '查看详情 身份核验' })).not.toBeInTheDocument()
})

it('previews the original and edited requirement before confirming a versioned update', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const original = { id: 'r1', version: 3, title: '身份核验', description: '原始条件' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([original])).mockResolvedValueOnce(ok({ ...original, version: 4 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 身份核验' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '经确认的新条件')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  expect(screen.getByText('原内容：原始条件')).toBeVisible()
  expect(screen.getByText('修改后内容：经确认的新条件')).toBeVisible()
  expect(fetchMock).toHaveBeenCalledTimes(1)
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toMatchObject({ expectedVersion: 3, description: '经确认的新条件' }))
})

it('requires previewing again when a draft changes after review', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 1, title: '需求', description: '原始' }])))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '第一次修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  expect(screen.getByRole('button', { name: '确认保存修改' })).toBeVisible()
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '再次修改')
  expect(screen.queryByRole('button', { name: '确认保存修改' })).not.toBeInTheDocument()
})

it('does not offer a new version when no requirement fields have changed', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 1, title: '需求', description: '原始' }])))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求' }))
  expect(screen.getByRole('button', { name: '预览修改' })).toBeDisabled()
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '新的说明')
  expect(screen.getByRole('button', { name: '预览修改' })).toBeEnabled()
})

it('closes the completed decomposition before opening the created work item',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let id='';vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>{if(options?.method==='POST'){id=JSON.parse(options.body as string).tasks[0].id;return ok([{id,outcome:'LINKED'}])}return ok([{id:'r1',version:2,title:'需求',description:''}])}));
 const view=render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await fireEvent.click(await screen.findByRole('button',{name:'打开任务 接口任务'}));await waitFor(()=>expect(view.emitted('open-work-item')?.[0]).toEqual([id]));expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument();expect((view.container as HTMLElement).querySelector('[aria-label="需求任务分解"]')).toBeNull()
})

it('opens manual decomposition only with task permissions and protects the unfinished draft', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 2, title: '身份核验', description: '范围' }])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, manualSourceBoundEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分解任务 身份核验' }))
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口开发')
  expect((view.container.textContent ?? '')).toContain('第 2 版')
  expect(view.getByRole('button', { name: '查看需求' })).toBeDisabled()
})

it('hides decomposition without source-bound creation while retaining linked work items',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const requirement={id:'r1',version:2,title:'需求',description:''};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(requirement)).mockResolvedValueOnce(ok({items:[],nextCursor:null})));render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:false,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true}});await screen.findByRole('button',{name:'查看详情 需求'});expect(screen.queryByRole('button',{name:'分解任务 需求'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'查看详情 需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项'}));expect(await screen.findByText('暂无关联工作项。')).toBeVisible()
})

it('preserves an unfinished decomposition when source-bound creation is disabled',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'需求',description:''}])));const view=render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'编辑中的任务');await view.rerender({manualSourceBoundEnabled:false});expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument();expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('编辑中的任务');expect(screen.queryByRole('button',{name:'分解任务 需求'})).not.toBeInTheDocument()
})

it('invalidates an in-flight decomposition response when creation is disabled',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(response:unknown)=>void;const waiting=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([{id:'r1',version:2,title:'需求',description:''}])).mockReturnValueOnce(waiting));const view=render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'待确认任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await view.rerender({manualSourceBoundEnabled:false});expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('待确认任务');expect(view.emitted('tasks-may-have-changed')?.[0]).toEqual([{tenant:'a',project:'p'}]);finish(ok([]));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument();expect((screen.getByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('待确认任务')
})

it('clears the requirement list and preserves the decomposition draft when member access is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([{id:'r1',version:2,title:'身份核验',description:'范围'}])).mockResolvedValueOnce({ok:false,status:403}));render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,manualPlanningEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 身份核验'}));await fireEvent.update(screen.getByLabelText('候选任务'),'我的任务草稿');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 我的任务草稿 选择负责人'}));await fireEvent.click(screen.getByRole('button',{name:'搜索任务负责人'}));const backup=await screen.findByLabelText('未保存草稿');expect((backup as HTMLTextAreaElement).value).toContain('我的任务草稿');expect(screen.queryByRole('button',{name:'分解任务 身份核验'})).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'搜索任务负责人'})).not.toBeInTheDocument()
})

it('preserves an unfinished decomposition for copying on logout and hides it from the next identity',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'旧账号需求',description:''}])));const view=render(RequirementWorkspace,{props:{accessToken:'old',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 旧账号需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'需要保留的草稿');await view.rerender({accessToken:''});expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('需要保留的草稿');expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument();await view.rerender({accessToken:'other'});expect(screen.queryByLabelText('未保存需求草稿')).not.toBeInTheDocument();expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument()
})

it('closes the previous identity decomposition on a direct account switch',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'旧账号需求',description:''}])));const view=render(RequirementWorkspace,{props:{accessToken:'old',manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 旧账号需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'旧账号草稿');await view.rerender({accessToken:'other'});expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument();expect(screen.queryByText('旧账号草稿')).not.toBeInTheDocument();expect(screen.queryByLabelText('未保存需求草稿')).not.toBeInTheDocument()
})

it('keeps an unfinished decomposition copy when the same identity refreshes its token',async()=>{
 const token=(signature:string)=>`x.${btoa(JSON.stringify({iss:'identity',sub:'alice'}))}.${signature}`;const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'需求',description:''}])));const view=render(RequirementWorkspace,{props:{accessToken:token('old'),manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'令牌刷新前的草稿');await view.rerender({accessToken:token('new')});expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('令牌刷新前的草稿');expect(screen.queryByLabelText('需求任务分解')).not.toBeInTheDocument()
})

it('retains a decomposition copy after the same identity signs in again',async()=>{
 const token=(sub:string,signature:string)=>`x.${btoa(JSON.stringify({iss:'identity',sub}))}.${signature}`;const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'需求',description:''}])));const view=render(RequirementWorkspace,{props:{accessToken:token('alice','old'),manualDecompositionEnabled:true,manualSourceBoundEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await fireEvent.click(await screen.findByRole('button',{name:'分解任务 需求'}));await fireEvent.update(screen.getByLabelText('候选任务'),'重新登录前的草稿');await view.rerender({accessToken:''});await screen.findByLabelText('未保存需求草稿');await view.rerender({accessToken:token('alice','new')});expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('重新登录前的草稿');expect(screen.queryByRole('button',{name:'重新登录'})).not.toBeInTheDocument();await view.rerender({accessToken:token('bob','new')});expect(screen.queryByLabelText('未保存需求草稿')).not.toBeInTheDocument()
})

it('forwards the project scope when a decomposition request may change work items', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([{ id: 'r1', version: 2, title: '需求', description: '范围' }]))
    .mockImplementationOnce(async (_url, options) => ok(JSON.parse(options.body as string).tasks.map((task: { id: string }) => ({ id: task.id, outcome: 'LINKED' }))))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, manualSourceBoundEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分解任务 需求' }))
  await fireEvent.update(screen.getByLabelText('候选任务'), '实现接口')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  await waitFor(() => expect(view.emitted()['tasks-may-have-changed']?.[0]).toEqual([{ tenant: 'a', project: 'p' }]))
})

it('creates and edits requirements without an AI service', async () => {
  const response = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const original = { id: 'r1', version: 1, title: '需求一', description: '初始内容' }
  const updated = { ...original, version: 2, title: '需求一修订' }
  const fetchMock = vi.fn().mockResolvedValueOnce(response(original)).mockResolvedValueOnce(response([original]))
    .mockResolvedValueOnce(response(updated)).mockResolvedValueOnce(response([updated]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '需求一')
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '初始内容')
  await fireEvent.click(screen.getByRole('button', { name: '创建需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求一' }))
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '需求一修订')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(screen.getByText('需求一修订')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedVersion: 1, title: '需求一修订' })
})

it('preserves an edited draft when another user has already changed the requirement', async () => {
  const response = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(response([{ id: 'r1', version: 1, title: '需求一', description: '旧内容' }]))
    .mockResolvedValueOnce({ ok: false, status: 409 }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求一' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '尚未保存的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已发生变化')
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('尚未保存的修改')
})

it('allows viewing but does not show editing controls to a read-only guest', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [{ id: 'r1', version: 1, title: '只读需求', description: '' }] }) }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  expect(await screen.findByText('只读需求')).toBeVisible()
  expect(screen.queryByRole('button', { name: '创建需求' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '编辑 只读需求' })).not.toBeInTheDocument()
})

it('compares a conflicted edit and rebases unchanged fields onto the latest version', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const old = { id: 'r1', version: 1, title: '原始标题', description: '原始内容' }
  const latest = { ...old, version: 2, title: '同事的新标题' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([old])).mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(ok([old, latest])).mockResolvedValueOnce(ok({ ...latest, version: 3, description: '我的修改' })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 原始标题' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新需求' }))
  expect(await screen.findByText('同事的新标题')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '基于最新版本继续编辑' }))
  expect(screen.getByLabelText('需求管理标题')).toHaveValue('同事的新标题')
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(JSON.parse(fetchMock.mock.calls[3]?.[1].body as string)).toMatchObject({ expectedVersion: 2, title: '同事的新标题', description: '我的修改' }))
})

it('ignores a delayed conflict comparison from the previous identity while retaining the draft', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const original = { id: 'r1', version: 1, title: '原始需求', description: '原始内容' }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([original])).mockResolvedValueOnce({ ok: false, status: 409 }).mockReturnValueOnce(delayed))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 原始需求' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '我的草稿')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新需求' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok([{ ...original, version: 2, title: '旧账号读取的最新内容' }]))
  await waitFor(() => expect(screen.getByRole('button', { name: '查看最新需求' })).toBeEnabled())
  expect(screen.queryByText('旧账号读取的最新内容')).not.toBeInTheDocument()
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('我的草稿')
})

it('keeps a copyable creation draft and its request id when the session expires', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 401 }))
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '尚未保存的需求')
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '草稿正文')
  await fireEvent.click(screen.getByRole('button', { name: '创建需求' }))
  expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('草稿正文')
  expect((screen.getByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('requestId')
  expect(view.emitted()['session-expired']).toBeUndefined()
  await fireEvent.click(screen.getByRole('button', { name: '重新登录' }))
  expect(view.emitted()['login-requested']).toHaveLength(1)
})

it('previews and appends a business conclusion as a new requirement version', async () => {
  const item = { id: 'r1', version: 3, title: '身份核验', description: '原有需求' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({ ...item, version: 4 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', mock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EDIT_REQUIREMENT'] }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 身份核验' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '客户确认本期支持短信验证')
  await fireEvent.update(screen.getByLabelText('结论来源'), '客户会议纪要')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  expect(screen.getByText('客户确认本期支持短信验证')).toBeVisible()
  expect(mock).toHaveBeenCalledTimes(1)
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  expect(mock.mock.calls[1]![0]).toContain('/requirements/r1/conclusions')
  expect(mock.mock.calls[1]![1].method).toBe('POST')
  expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({ expectedVersion: 3, body: '客户确认本期支持短信验证', source: '客户会议纪要' })
})

it('reapplies a conclusion to the latest version after a concurrent edit', async () => {
  const item = { id: 'r1', version: 3, title: '需求', description: '原内容' }
  const latest = { ...item, version: 4, description: '其他人更新的内容' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ ok: false, status: 409 }).mockResolvedValueOnce(ok([latest])).mockResolvedValueOnce(ok({ ...latest, version: 5 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', mock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '保留的结论')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '基于最新版本继续编辑' }))
  expect(screen.getByLabelText('业务结论')).toHaveValue('保留的结论')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(5))
  expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({ expectedVersion: 4, body: '保留的结论' })
})

it('clears requirement contents but keeps the entered conclusion when edit permission is revoked', async () => {
  const item = { id: 'r1', version: 1, title: '敏感需求', description: '原始敏感信息' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EDIT_REQUIREMENT'] }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 敏感需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '需要保存的输入')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('需要保存的输入')
  expect(screen.queryByText(/原始敏感信息/)).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '录入结论 敏感需求' })).not.toBeInTheDocument()
})

it('does not expose conclusion entry to a read-only project member', async () => {
  const item = { id: 'r1', version: 1, title: '需求', description: '' }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [item] }) }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true } })
  await screen.findByRole('button', { name: '查看详情 需求' })
  expect(screen.queryByRole('button', { name: '录入结论 需求' })).not.toBeInTheDocument()
})

it('clears a conclusion draft and old requirement when the signed-in identity changes', async () => {
  const old = { id: 'r1', version: 1, title: '旧账号需求', description: '旧账号内容' }
  const fresh = { id: 'r2', version: 1, title: '新账号需求', description: '' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([old])).mockResolvedValueOnce(ok([fresh])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 旧账号需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '旧账号草稿')
  await view.rerender({ accessToken: 'new' })
  expect(await screen.findByRole('button', { name: '查看详情 新账号需求' })).toBeVisible()
  expect(screen.queryByDisplayValue('旧账号草稿')).not.toBeInTheDocument()
  expect(screen.queryByText('旧账号内容')).not.toBeInTheDocument()
})

it('does not expose a recovered conclusion to the next signed-in identity', async () => {
  const item = { id: 'r1', version: 1, title: '需求', description: '保密内容' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok([])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '上一位用户的结论')
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('上一位用户的结论')
  await view.rerender({ accessToken: 'new' })
  await waitFor(() => expect(screen.queryByLabelText('未保存需求草稿')).not.toBeInTheDocument())
})


it('shows auditable conclusion records and clears them after project access is revoked', async () => {
  const item = { id: 'r1', version: 2, title: '需求', description: '内容' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({ items: [{ version: 2, body: '客户确认', source: '会议纪要', actorIssuer: 'issuer', actorSubject: 'alice', occurredAt: '2026-11-19T10:00:00' }], nextBefore: 2 })).mockResolvedValueOnce({ ok: false, status: 403 })
  vi.stubGlobal('fetch', mock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看结论 需求' }))
  expect(await screen.findByText('客户确认')).toBeVisible()
  expect(screen.getByText(/会议纪要/)).toBeVisible()
  expect(screen.getByText(/alice/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '加载更早结论' }))
  await waitFor(() => expect(screen.queryByText('客户确认')).not.toBeInTheDocument())
})

it('retries an uncertain conclusion with the same request id and frozen content', async () => {
  const item = { id: 'r1', version: 1, title: '需求', description: '原内容' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('connection lost')).mockResolvedValueOnce(ok({ ...item, version: 2 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', mock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '客户确认')
  await fireEvent.update(screen.getByLabelText('结论来源'), '会议')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  expect(await screen.findByText(/结果尚未确认/)).toBeVisible()
  expect(screen.getByLabelText('业务结论')).toBeDisabled()
  expect(screen.getByLabelText('结论来源')).toBeDisabled()
  expect(view.container.querySelector('button[aria-label="查看详情 需求"]')).toBeDisabled()
  const first = JSON.parse(mock.mock.calls[1]![1].body as string)
  expect(first.requestId).toMatch(/^[0-9a-f-]{36}$/)
  await fireEvent.click(screen.getByRole('button', { name: '重试录入结论' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(4))
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toEqual(first)
  expect(await screen.findByText('需求已保存')).toBeVisible()
})

it('restores an uncertain conclusion after reload only for the same authorized identity', async () => {
  const token = (sub: string) => `x.${btoa(JSON.stringify({ iss: 'issuer', sub }))}.x`
  const item = { id: 'r1', version: 3, title: '需求', description: '原始需求' }
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok({ ...item, version: 4 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', mock)
  const props = { accessToken: token('alice'), selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EDIT_REQUIREMENT'] }, compact: true, active: true }
  const first = render(RequirementWorkspace, { props })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '待核对结论')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  await screen.findByText(/结果尚未确认/)
  const request = JSON.parse(mock.mock.calls[1]![1].body as string)
  first.unmount()
  const other = render(RequirementWorkspace, { props: { ...props, accessToken: token('bob') } })
  await screen.findByRole('button', { name: '录入结论 需求' })
  expect(screen.queryByRole('button', { name: '恢复未确认结论' })).not.toBeInTheDocument()
  other.unmount()
  render(RequirementWorkspace, { props })
  await waitFor(() => expect(screen.getByRole('button', { name: '恢复未确认结论' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '恢复未确认结论' }))
  expect(await screen.findByLabelText('业务结论')).toHaveValue('待核对结论')
  expect(String(mock.mock.calls[4]![0])).toContain('/requirements/r1/versions/3')
  await fireEvent.click(await screen.findByRole('button', { name: '重试录入结论' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(7))
  expect(JSON.parse(mock.mock.calls[5]![1].body as string)).toEqual(request)
  expect(sessionStorage.length).toBe(0)
})

it('does not expose a saved conclusion when project access is revoked before recovery', async () => {
  const token = `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'alice' }))}.x`
  const key = `devflow:conclusion-pending:${JSON.stringify(['issuer', 'alice', 'a', 'p'])}`
  sessionStorage.setItem(key, JSON.stringify({ requirementId: 'r1', requestId: '12345678-1234-4123-8123-123456789012', expectedVersion: 1, body: '秘密结论', source: '秘密来源' }))
  const item = { id: 'r1', version: 1, title: '需求', description: '旧数据' }
  const mock = vi.fn().mockResolvedValueOnce({ ok: true, json: async () => ({ success: true, result: [item] }) }).mockResolvedValueOnce({ ok: false, status: 403 })
  vi.stubGlobal('fetch', mock)
  render(RequirementWorkspace, { props: { accessToken: token, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EDIT_REQUIREMENT'] }, compact: true, active: true } })
  await waitFor(() => expect(screen.getByRole('button', { name: '恢复未确认结论' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '恢复未确认结论' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByDisplayValue('秘密结论')).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '查看详情 需求' })).not.toBeInTheDocument()
  expect(sessionStorage.getItem(key)).toContain('秘密结论')
})

it('warns when browser storage is unavailable but allows same-page retry', async () => {
  const item = { id: 'r1', version: 1, title: '需求', description: '' }
  const mock = vi.fn().mockResolvedValueOnce({ ok: true, json: async () => ({ success: true, result: [item] }) }).mockRejectedValueOnce(new Error('offline'))
  vi.stubGlobal('fetch', mock)
  const token = `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'alice' }))}.x`
  vi.spyOn(Storage.prototype, 'setItem').mockImplementationOnce(() => { throw new Error('storage disabled') })
  render(RequirementWorkspace, { props: { accessToken: token, selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 需求' }))
  await fireEvent.update(screen.getByLabelText('业务结论'), '测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览结论' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认录入结论' }))
  expect(await screen.findByText(/浏览器无法保存本次重试信息/)).toBeVisible()
  expect(screen.getByRole('button', { name: '重试录入结论' })).toBeEnabled()
  vi.restoreAllMocks()
})


it('does not overwrite a previous pending conclusion when another one is started', async () => {
  const token = `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'alice' }))}.x`
  const key = `devflow:conclusion-pending:${JSON.stringify(['issuer', 'alice', 'a', 'p'])}`
  const pending = JSON.stringify({ requirementId: 'r1', requestId: '12345678-1234-4123-8123-123456789012', expectedVersion: 1, body: '已暂存', source: '' })
  sessionStorage.setItem(key, pending)
  const item = { id: 'r2', version: 1, title: '另一个需求', description: '' }
  const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: [item] }) })
  vi.stubGlobal('fetch', mock)
  render(RequirementWorkspace, { props: { accessToken: token, selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '录入结论 另一个需求' }))
  expect(screen.getByRole('alert')).toHaveTextContent('请先恢复并核对')
  expect(screen.queryByLabelText('业务结论')).not.toBeInTheDocument()
  expect(sessionStorage.getItem(key)).toBe(pending)
})

it('only discards an uncertain local retry after explicit confirmation', async () => {
  const token = `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'alice' }))}.x`
  const key = `devflow:conclusion-pending:${JSON.stringify(['issuer', 'alice', 'a', 'p'])}`
  sessionStorage.setItem(key, JSON.stringify({ requirementId: 'r1', requestId: '12345678-1234-4123-8123-123456789012', expectedVersion: 1, body: '待核对', source: '' }))
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: [] }) }))
  const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true)
  vi.stubGlobal('confirm', confirm)
  render(RequirementWorkspace, { props: { accessToken: token, selection: { tenant: 'a', project: 'p', name: '项目' }, compact: true, active: true } })
  await waitFor(() => expect(screen.getByRole('button', { name: '放弃本地核对' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '放弃本地核对' }))
  expect(sessionStorage.getItem(key)).not.toBeNull()
  await fireEvent.click(screen.getByRole('button', { name: '放弃本地核对' }))
  expect(confirm).toHaveBeenCalledTimes(2)
  expect(sessionStorage.getItem(key)).toBeNull()
  expect(screen.queryByRole('button', { name: '恢复未确认结论' })).not.toBeInTheDocument()
})

const designOk=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('closes its attachment preview when leaving the requirement workspace',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'内容'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[{id:'a',filename:'说明.txt',length:5,requirementVersion:2}],nextCursor:null})).mockResolvedValueOnce({ok:true,status:200,blob:async()=>new Blob(['预览内容'])}));const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,attachmentsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await fireEvent.click(await screen.findByRole('button',{name:'预览附件 说明.txt'}));await screen.findByText('预览内容');await view.rerender({active:false});expect(screen.queryByRole('dialog',{name:'预览 说明.txt'})).not.toBeInTheDocument()
})
it('preserves attachment upload details on permission revocation while hiding the requirement',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'秘密需求内容'};const mock=vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[],nextCursor:null})).mockResolvedValue({ok:false,status:403});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,attachmentsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));const input=await screen.findByLabelText('选择附件');await waitFor(()=>expect(input).toBeEnabled());await fireEvent.change(input,{target:{files:[new File(['hello'],'需求材料.txt',{type:'text/plain'})]}});await fireEvent.click(screen.getByRole('button',{name:'上传附件'}));expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('需求材料.txt');expect(screen.queryByText('秘密需求内容')).not.toBeInTheDocument()
})
it('preserves selected attachment identification when the session expires',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'秘密需求内容'};const mock=vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock)
 const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,attachmentsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));const input=await screen.findByLabelText('选择附件');await waitFor(()=>expect(input).toBeEnabled());await fireEvent.change(input,{target:{files:[new File(['hello'],'待上传.txt',{type:'text/plain'})]}});await view.rerender({accessToken:''});expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('待上传.txt');expect(screen.queryByText('秘密需求内容')).not.toBeInTheDocument()
})
it('keeps a design draft inside the requirement detail until it is saved or cancelled',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'内容'}
 const mock=vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,designEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await waitFor(()=>expect(screen.getByRole('button',{name:'添加设计成果'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'添加设计成果'}));await fireEvent.update(screen.getByLabelText('成果名称'),'未完成成果');await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}))
 expect(await screen.findByRole('dialog',{name:'身份核验'})).toBeVisible();expect(screen.getByText(/请先保存或取消设计成果/)).toBeVisible();expect(screen.getByLabelText('成果名称')).toHaveValue('未完成成果')
})
it('clears requirement contents and keeps the design draft when access is revoked',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'秘密需求内容'}
 const mock=vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock)
 render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,designEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await waitFor(()=>expect(screen.getByRole('button',{name:'添加设计成果'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'添加设计成果'}));await fireEvent.update(screen.getByLabelText('成果名称'),'我的草稿');await fireEvent.update(screen.getByLabelText('成果链接'),'https://example.com');await fireEvent.click(screen.getByRole('button',{name:'保存成果'}))
 expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('我的草稿');expect(screen.queryByText('秘密需求内容')).not.toBeInTheDocument()
})

it('keeps a design draft on external session expiry while hiding the requirement',async()=>{
 const item={id:'r1',version:2,title:'身份核验',description:'秘密需求内容'}
 const mock=vi.fn().mockResolvedValueOnce(designOk([item])).mockResolvedValueOnce(designOk(item)).mockResolvedValueOnce(designOk({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock)
 const view=render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,designEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await waitFor(()=>expect(screen.getByRole('button',{name:'添加设计成果'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'添加设计成果'}));await fireEvent.update(screen.getByLabelText('成果名称'),'我的外部草稿');await view.rerender({accessToken:''})
 expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('我的外部草稿');expect(screen.queryByText('秘密需求内容')).not.toBeInTheDocument()
})

it('shows current lifecycle status alongside requirements',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const req={id:'r1',version:2,title:'身份核验',description:''};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requirements')?ok([req]):url.includes('/requirements/lifecycle/batch')?ok({r1:{requirementVersion:2,lifecycle:{revision:3,status:'ACCEPTED',acceptedRequirementVersion:1,acceptanceOutdated:true}}}):Promise.reject(new Error(`unexpected ${url}`))));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true}});expect(await screen.findByText('需重新验收')).toBeVisible()
})

it('marks an outdated list row instead of showing a newer status as its own',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requirements')?ok([{id:'r1',version:1,title:'旧版需求',description:''}]):ok({r1:{requirementVersion:2,lifecycle:{status:'ACCEPTED',acceptanceOutdated:false}}})));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true}});expect(await screen.findByText('内容已更新')).toBeVisible()
})

it('filters requirement status using the server across all pages',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false}}}):url.includes('/lifecycle/page')?ok({items:[{id:'r1',version:1,title:'待验收需求',description:''}],nextCursor:null}):ok([]));vi.stubGlobal('fetch',mock);render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true}});await fireEvent.update(await screen.findByLabelText('需求状态筛选'),'READY_FOR_ACCEPTANCE');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));expect(await screen.findByRole('button',{name:'查看详情 待验收需求'})).toBeVisible();expect(mock.mock.calls.some(call=>String(call[0]).includes('/lifecycle/page?') && String(call[0]).includes('status=READY_FOR_ACCEPTANCE'))).toBe(true)
})

it('refreshes the applied status filter after an acceptance changes',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const req={id:'r1',version:1,title:'待验收需求',description:''};let filtered=0;vi.stubGlobal('fetch',vi.fn(async(url:string,opts?:{method?:string})=>{if(url.includes('/lifecycle/batch'))return ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false}}});if(url.includes('/lifecycle/page'))return ok({items:++filtered===1?[req]:[],nextCursor:null});if(url.endsWith('/requirements/r1/lifecycle'))return opts?.method==='POST'?ok({revision:2,status:'ACCEPTED',acceptedRequirementVersion:1,acceptanceOutdated:false}):ok({revision:1,status:'READY_FOR_ACCEPTANCE',acceptedRequirementVersion:null,acceptanceOutdated:false});if(url.endsWith('/requirements/r1/versions/1'))return ok(req);return ok([])}));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,lifecycleEnabled:true}});await fireEvent.update(await screen.findByLabelText('需求状态筛选'),'READY_FOR_ACCEPTANCE');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 待验收需求'}));await fireEvent.click(await screen.findByRole('button',{name:'验收通过'}));await fireEvent.update(screen.getByLabelText('验收说明'),'业务已确认');await fireEvent.click(screen.getByRole('button',{name:'确认验收通过'}));await waitFor(()=>expect(filtered).toBe(2));await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));expect(await screen.findByText('没有找到匹配的需求。')).toBeVisible()
})

it('protects an unfinished criteria edit and updates the displayed requirement version after save',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const req={id:'r1',version:1,title:'用户登录',description:'登录说明'};vi.stubGlobal('fetch',vi.fn(async(url:string,opts?:{method?:string})=>{if(url.endsWith('/requirements/r1/versions/1'))return ok(req);if(url.endsWith('/acceptance-criteria/1'))return ok({version:1,criteria:''});if(url.endsWith('/acceptance-criteria/2'))return ok({version:2,criteria:'可以登录'});if(url.includes('/versions/page?'))return ok({items:[{...req,version:2}],nextBefore:null});if(url.endsWith('/acceptance-criteria') && opts?.method==='PUT')return ok({version:2,criteria:'可以登录'});return ok([req])}));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,criteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 用户登录'}));await fireEvent.click(await screen.findByRole('button',{name:'编辑验收条件'}));await fireEvent.update(screen.getByLabelText('验收条件'),'可以登录');await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));expect(await screen.findByText('请先保存或取消验收条件。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'保存验收条件'}));expect(await screen.findByText('需求 · 第 2 版')).toBeVisible();expect(await screen.findByText('可以登录')).toBeVisible()
})

it('shows the acceptance criteria for a selected historical requirement version',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const latest={id:'r1',version:2,title:'用户登录',description:'新描述'},older={...latest,version:1,description:'原描述'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/acceptance-criteria/1')?ok({version:1,criteria:'原验收标准'}):url.endsWith('/requirements/r1/versions')?ok([latest,older]):ok([latest])));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,criteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看版本 用户登录'}));await fireEvent.click(await screen.findByRole('button',{name:'查看第 1 版验收条件'}));expect(await screen.findByText('原验收标准')).toBeVisible()
})

it('offers a server-side filter for pending acceptances without an owner',async()=>{const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string)=>url.includes('/lifecycle/page')?ok({items:[],nextCursor:null}):ok([]));vi.stubGlobal('fetch',mock);render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});await fireEvent.update(await screen.findByLabelText('需求状态筛选'),'UNASSIGNED_ACCEPTANCE');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await waitFor(()=>expect(mock.mock.calls.some(call=>String(call[0]).includes('status=UNASSIGNED_ACCEPTANCE'))).toBe(true))})

it('removes an item from the unassigned filter once an acceptance owner is saved',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),req={id:'r1',version:1,title:'待验收需求',description:''};let filtered=0;vi.stubGlobal('fetch',vi.fn(async(url:string,opts?:{method?:string})=>{if(url.includes('/lifecycle/batch'))return ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false}}});if(url.includes('/lifecycle/page'))return ok({items:++filtered===1?[req]:[],nextCursor:null});if(url.endsWith('/requirements/r1/acceptance-owner'))return opts?.method==='PUT'?ok({revision:1,issuer:'iss',subject:'product',eligible:true}):ok({revision:0,issuer:null,subject:null,eligible:false});if(url.includes('/members/choices?'))return ok({members:[{issuer:'iss',subject:'product'}],incomplete:false});if(url.endsWith('/requirements/r1/versions/1'))return ok(req);return ok([])}));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});await fireEvent.update(await screen.findByLabelText('需求状态筛选'),'UNASSIGNED_ACCEPTANCE');await fireEvent.click(screen.getByRole('button',{name:'搜索需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 待验收需求'}));await waitFor(()=>expect(screen.getByRole('button',{name:'设置验收负责人'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置验收负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择验收负责人 product'}));await fireEvent.click(screen.getByRole('button',{name:'保存验收负责人'}));await waitFor(()=>expect(filtered).toBe(2));await fireEvent.click(screen.getByRole('button',{name:'关闭需求详情'}));expect(await screen.findByText('没有找到匹配的需求。')).toBeVisible()
})

it('shows the acceptance owner beside the requirement status',async()=>{const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false},ownerIssuer:'iss',ownerSubject:'product'}}):ok([{id:'r1',version:1,title:'待验收需求',description:''}])));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});expect(await screen.findByText('product')).toBeVisible();expect(screen.getByRole('columnheader',{name:'验收负责人'})).toBeVisible()})

it('refreshes to the newest requirement after an idempotent criteria retry',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),old={id:'r1',version:1,title:'原需求',description:''},latest={id:'r1',version:3,title:'其他人修改后的需求',description:''};vi.stubGlobal('fetch',vi.fn(async(url:string,opts?:{method?:string})=>{if(url.endsWith('/requirements/r1/versions/1'))return ok(old);if(url.endsWith('/acceptance-criteria/1'))return ok({version:1,criteria:''});if(url.endsWith('/acceptance-criteria/3'))return ok({version:3,criteria:'最新条件'});if(url.includes('/versions/page?'))return ok({items:[latest],nextBefore:2});if(url.endsWith('/acceptance-criteria') && opts?.method==='PUT')return ok({version:2,criteria:'我提交的条件'});return ok([old])}));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,criteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 原需求'}));await fireEvent.click(await screen.findByRole('button',{name:'编辑验收条件'}));await fireEvent.update(screen.getByLabelText('验收条件'),'我提交的条件');await fireEvent.click(screen.getByRole('button',{name:'保存验收条件'}));expect(await screen.findByRole('dialog',{name:'其他人修改后的需求'})).toBeVisible();expect(await screen.findByText('最新条件')).toBeVisible()
})

it('keeps the saved criteria result recoverable when refreshing the latest requirement fails',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),req={id:'r1',version:1,title:'用户登录',description:''};let attempts=0;vi.stubGlobal('fetch',vi.fn(async(url:string,opts?:{method?:string})=>{if(url.endsWith('/requirements/r1/versions/1'))return ok(req);if(url.endsWith('/acceptance-criteria/1'))return ok({version:1,criteria:''});if(url.endsWith('/acceptance-criteria/2'))return ok({version:2,criteria:'标准'});if(url.includes('/versions/page?')){if(++attempts===1)throw new Error('network');return ok({items:[{...req,version:2}],nextBefore:null})}if(url.endsWith('/acceptance-criteria') && opts?.method==='PUT')return ok({version:2,criteria:'标准'});return ok([req])}));render(RequirementWorkspace,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},compact:true,active:true,criteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 用户登录'}));await fireEvent.click(await screen.findByRole('button',{name:'编辑验收条件'}));await fireEvent.update(screen.getByLabelText('验收条件'),'标准');await fireEvent.click(screen.getByRole('button',{name:'保存验收条件'}));expect(await screen.findByText(/验收条件已保存，最新需求暂未加载/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试加载'}));expect(await screen.findByText('需求 · 第 2 版')).toBeVisible()
})

it('updates a linked work item to the viewed requirement version after verifying its current link',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const requirement={id:'r1',version:3,title:'身份核验',description:''};const entry={item:{id:{value:'w1'},title:'接口开发',status:'TODO',type:'TASK'},requirementVersion:2}
 const fetcher=vi.fn().mockResolvedValueOnce(ok([requirement])).mockResolvedValueOnce(ok(requirement)).mockResolvedValueOnce(ok({items:[entry],nextCursor:null})).mockResolvedValueOnce(ok({id:{value:'w1'},version:7})).mockResolvedValueOnce(ok({link:{requirementId:'r1',requirementVersion:2}})).mockResolvedValueOnce(ok({id:{value:'w1'},version:8}));vi.stubGlobal('fetch',fetcher)
 const view=render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'更新工作项关联版本 接口开发'}));expect(screen.getByText(/不会修改任务正文或状态/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
 await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));expect(await screen.findByText('工作项关联版本已更新，请刷新列表核对。')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[5]![1].body as string)).toEqual({expectedVersion:7,requirementId:'r1',requirementVersion:3});expect(view.emitted('tasks-may-have-changed')?.[0]).toEqual([{tenant:'a',project:'p'}])
})
it('does not overwrite a linked work item that moved to another requirement',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});const req={id:'r1',version:3,title:'身份核验',description:''};const entry={item:{id:{value:'w1'},title:'接口开发',status:'TODO',type:'TASK'},requirementVersion:2};const fetcher=vi.fn().mockResolvedValueOnce(ok([req])).mockResolvedValueOnce(ok(req)).mockResolvedValueOnce(ok({items:[entry],nextCursor:null})).mockResolvedValueOnce(ok({id:{value:'w1'},version:9})).mockResolvedValueOnce(ok({link:{requirementId:'r2',requirementVersion:1}}));vi.stubGlobal('fetch',fetcher)
 render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'更新工作项关联版本 接口开发'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新关联'}));expect(await screen.findByText('工作项关联已变化或暂不可用，请刷新后核对。')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(5)
})
it('filters requirement work progress on the server and preserves the filter across pages',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})}),requirement={id:'r1',version:2,title:'登录需求',description:''}
 const fetcher=vi.fn(async(url:string)=>{
  if(url.includes('/work-items/summary'))return ok({total:3,todo:1,inProgress:0,blocked:2,readyForTest:0,done:0,unknown:0,older:0,current:3,newer:0,unknownVersion:0})
  if(url.includes('/work-items?')){const query=new URL(url,'http://localhost').searchParams;if(query.get('status')!=='BLOCKED')throw Error('missing status');const id=query.has('after')?'second':'first';return ok({items:[{item:{id:{value:id},title:`阻塞 ${id}`,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'},requirementVersion:2,dueDate:'2026-12-25',priority:'HIGH',blockReason:'等待接口'}],nextCursor:id==='first'?'next':null})}
  if(url.includes('/versions/2'))return ok(requirement)
  return ok([requirement])
 });vi.stubGlobal('fetch',fetcher)
 render(RequirementWorkspace,{props:{accessToken:'token',manualDecompositionEnabled:true,workSummaryEnabled:true,workStatusFilterEnabled:true,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看详情 登录需求'}));await fireEvent.click(await screen.findByRole('button',{name:'阻塞 2'}));expect(await screen.findByRole('button',{name:'打开工作项 阻塞 first'})).toBeVisible();expect(screen.getByText('负责人：alice')).toBeVisible();expect(screen.getByText('计划完成：2026-12-25')).toBeVisible();expect(screen.getByText('阻塞原因：等待接口')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多关联工作项'}));expect(await screen.findByRole('button',{name:'打开工作项 阻塞 second'})).toBeVisible()
 expect(fetcher.mock.calls.filter(([url])=>url.includes('/work-items?')).every(([url])=>new URL(url,'http://localhost').searchParams.get('status')==='BLOCKED')).toBe(true)
})
