import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h, ref } from 'vue'
import PersonalSearch from '../src/components/PersonalSearch.vue'
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})
const project={project:{tenantId:{value:'t'},localId:'p'},name:'客户交付项目'}
const group={project,kind:'REQUIREMENT',items:[{id:'1',title:'客户登录需求',type:'REQUIREMENT',status:null,version:2}],nextCursor:'next'}
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result:JSON.parse(JSON.stringify(result))})})
it('removes prior results for a project revoked while later batches load',async()=>{
 const first={...group,nextCursor:null},other={...first,project:{project:{tenantId:{value:'t'},localId:'p2'},name:'其他项目'},items:[{...first.items[0],id:'2',title:'其他需求'}]}
 const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?ok({denied:[{tenant:'t',project:'p'}]}):url.includes('cursor=next')?ok({groups:[other],nextCursor:null,incomplete:false}):ok({groups:[first],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true,batchProjectValidationEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('其他需求')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument();expect(screen.getByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible()
})
it('does not run project-result paging concurrently with project-batch loading',async()=>{
 let finishBatch!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finishBatch=resolve})
 const fetcher=vi.fn(async(url:string)=>url.includes('/search/project?')?ok({...group,items:[{...group.items[0],id:'2',title:'后续需求'}],nextCursor:null}):url.includes('cursor=batch-next')?pending:ok({groups:[group],nextCursor:'batch-next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 const more=await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'});await waitFor(()=>expect(more).toBeDisabled());await fireEvent.click(more);expect(fetcher.mock.calls.some(([url])=>url.includes('/search/project?'))).toBe(false)
 finishBatch(ok({groups:[],nextCursor:null,incomplete:false}));await waitFor(()=>expect(more).toBeEnabled());await fireEvent.click(more);expect(await screen.findByText('后续需求')).toBeVisible()
})
it('does not retry a failed project batch while a project-result page is loading',async()=>{
 let finishPage!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finishPage=resolve})
 const fetcher=vi.fn(async(url:string)=>url.includes('/search/project?')?pending:url.includes('cursor=batch-next')?{ok:false,status:503}:ok({groups:[group],nextCursor:'batch-next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('搜索暂时不可用，请重试。')
 await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 需求'}));expect(await screen.findByRole('button',{name:'继续搜索更多项目'})).toBeDisabled()
 finishPage(ok({...group,items:[],nextCursor:null}));await waitFor(()=>expect(screen.getByRole('button',{name:'继续搜索更多项目'})).toBeEnabled())
})
it('clears search results if project permissions cannot be rechecked',async()=>{
 const first={...group,nextCursor:null};const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?{ok:false,status:503}:url.includes('cursor=next')?ok({groups:[],nextCursor:null,incomplete:false}):ok({groups:[first],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true,batchProjectValidationEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('项目权限暂无法核对，请重新搜索。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument()
})
it('clears earlier search results if permission validation returns a malformed payload',async()=>{
 const first={...group,nextCursor:null};const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?ok(null):url.includes('cursor=next')?ok({groups:[],nextCursor:null,incomplete:false}):ok({groups:[first],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true,batchProjectValidationEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('项目权限暂无法核对，请重新搜索。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument()
})
it('removes revoked projects when an individual result page is loaded',async()=>{
 const first={...group,items:[{...group.items[0],code:'REQ-00123'}],nextCursor:'next'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/batches/validate')?ok({denied:[{tenant:'t',project:'p'}]}):url.includes('/search/project?')?ok({...first,items:[{...first.items[0],id:'2',title:'不应展示'}],nextCursor:null}):ok({groups:[first],nextCursor:null,incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true,batchProjectValidationEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument();expect(screen.queryByText('不应展示')).not.toBeInTheDocument()
})
it('rechecks descendants against the selected root while combining batches',async()=>{
 const child={project:{tenantId:{value:'t'},localId:'child'},name:'子项目'},second={project:child,kind:'REQUIREMENT',items:[{id:'2',title:'子项目需求',type:'REQUIREMENT',version:1,code:'REQ-00123'}],nextCursor:null}
 const fetcher=vi.fn(async(url:string,_options?:RequestInit)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/batches/validate')?ok({denied:[{tenant:'t',project:'child'}]}):url.includes('cursor=next')?ok({groups:[second],nextCursor:null,incomplete:false}):ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true,batchSearchEnabled:true,descendantBatchEnabled:true,batchProjectValidationEnabled:true}})
 await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible();expect(screen.queryByText('子项目需求')).not.toBeInTheDocument()
 const call=fetcher.mock.calls.find(([url])=>url.includes('/batches/validate'));expect(JSON.parse(String(call?.[1]?.body)).root).toEqual({tenant:'t',project:'p'})
})
it('keeps the assigned-to-me filter across project and work-item pages',async()=>{
 const first={project,kind:'WORK_ITEM',items:[{id:'w1',title:'我的任务',type:'TASK',status:'TODO',version:1,code:'TASK-00123'}],nextCursor:'item-next'}
 const other={project:{project:{tenantId:{value:'t'},localId:'p2'},name:'第二项目'},kind:'WORK_ITEM',items:[{id:'w2',title:'另一项目任务',type:'TASK',status:'TODO',version:1,code:'TASK-01123'}],nextCursor:null}
 const fetcher=vi.fn(async(url:string)=>url.includes('/search/project?')?ok({...first,items:[{...first.items[0],id:'w3',title:'后续任务',code:'TASK-02123'}],nextCursor:null}):url.includes('cursor=batch-next')?ok({groups:[other],nextCursor:null,incomplete:false}):ok({groups:[first],nextCursor:'batch-next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true,kindFilterEnabled:true,mineEnabled:true,availableKinds:['WORK_ITEM','REQUIREMENT']}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123')
 await fireEvent.click(screen.getByRole('checkbox',{name:'仅分派给我'}))
 expect(screen.getByLabelText('搜索对象类型')).toHaveValue('WORK_ITEM')
 await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('后续任务')).toBeVisible()
 expect(fetcher).toHaveBeenCalledTimes(3)
 for(const [url] of fetcher.mock.calls){const params=new URL(url,'http://localhost').searchParams;expect(params.get('mine')).toBe('true');expect(params.get('kind')).toBe('WORK_ITEM')}
 await fireEvent.update(screen.getByLabelText('搜索对象类型'),'REQUIREMENT')
 expect(screen.getByRole('checkbox',{name:'仅分派给我'})).not.toBeChecked()
})
it('indicates that a number fragment can search across object types',()=>{
 render(PersonalSearch,{props:{accessToken:'token',active:true}})
 expect(screen.getByPlaceholderText('搜索标题、编号或数字片段')).toBeVisible()
})
it('shows each matching item once when a later page repeats identifiers',async()=>{
 const first={...group,items:[{...group.items[0],code:'REQ-00123'}],nextCursor:'c1'}
 const second={...first.items[0],id:'2',title:'第二条需求',code:'REQ-01123'}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[first],nextCursor:null,incomplete:false})).mockResolvedValueOnce(ok({...first,items:[first.items[0],second,second],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('REQ-01123')).toBeVisible();expect(screen.getAllByText('第二条需求')).toHaveLength(1)
 expect(screen.getByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible()
})
it('does not render a repeated project and kind twice in a later batch',async()=>{
 const first={...group,nextCursor:null,items:[{...group.items[0],code:'REQ-00123'}]}
 const other={...first,project:{project:{tenantId:{value:'t'},localId:'p2'},name:'其他项目'}}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[first],nextCursor:'next',incomplete:false})).mockResolvedValueOnce(ok({groups:[first,other,other],nextCursor:null,incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findAllByText('其他项目')).toHaveLength(1);expect(fetcher).toHaveBeenCalledTimes(2)
 expect(screen.getByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible()
})
it('automatically loads every matching object page within each accessible project for numeric search',async()=>{
 const first={...group,items:[{...group.items[0],code:'REQ-00123'}],nextCursor:'c1'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/my/search/project?')?ok({...first,items:[{...first.items[0],id:'2',title:'第二条需求',code:'REQ-01123'}],nextCursor:null}):ok({groups:[first],nextCursor:null,incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('REQ-01123')).toBeVisible();expect(screen.getByText('REQ-00123')).toBeVisible()
})
it.each(['REQ-001','bug-123456','CASE-001'])('loads every matching page for typed code %s',async keyword=>{
 const first={...group,nextCursor:'c1'},fetcher=vi.fn(async(url:string)=>url.includes('/my/search/project?')?ok({...first,items:[{...first.items[0],id:'2',title:'后续匹配'}],nextCursor:null}):ok({groups:[first],nextCursor:null,incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),keyword);await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('后续匹配')).toBeVisible()
})
it('indicates while additional matching object pages are being loaded',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],nextCursor:null,incomplete:false})).mockReturnValueOnce(pending)
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('正在加载更多结果…')).toBeVisible()
 finish(ok({...group,items:[],nextCursor:null}));await waitFor(()=>expect(screen.queryByText('正在加载更多结果…')).not.toBeInTheDocument())
})
it('stops and offers a retry if automatic object page loading fails',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],nextCursor:null,incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...group,items:[{...group.items[0],id:'2',title:'第二条需求',code:'REQ-01123'}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('搜索暂时不可用，请重试。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 需求'}));expect(await screen.findByText('REQ-01123')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('stops cyclic object page cursors and reports incomplete results',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],nextCursor:null,incomplete:false})).mockResolvedValueOnce(ok({...group,items:[],nextCursor:'second'})).mockResolvedValueOnce(ok({...group,items:[],nextCursor:'next'}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('部分项目或对象暂不可用，结果可能不完整。')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3);expect(screen.queryByRole('button',{name:'加载更多 客户交付项目 需求'})).not.toBeInTheDocument()
})
it('removes a project when permission is revoked during automatic object page loading',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],nextCursor:null,incomplete:false})).mockResolvedValueOnce({ok:false,status:403})
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('项目权限已变化，请重新搜索。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument()
})
it('automatically searches all project batches for a number',async()=>{
 const secondProject={project:{tenantId:{value:'t'},localId:'p2'},name:'后续项目'}
 const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?ok({groups:[{project:secondProject,kind:'TEST_CASE',items:[{id:'2',title:'后续用例',type:'TEST_CASE',version:1,code:'CASE-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('CASE-00123')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
})
it('removes earlier results when an unscoped later batch is forbidden',async()=>{
 let rejectBatch!:(value:unknown)=>void;const pending=new Promise(resolve=>{rejectBatch=resolve});let attempts=0
 const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?pending:ok({groups:[{...group,items:[{...group.items[0],code:'REQ-00123'}],nextCursor:null}],nextCursor:++attempts===1?'next':null,incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('客户登录需求')).toBeVisible();await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));rejectBatch({ok:false,status:403});expect(await screen.findByText('搜索权限已变化，请重新搜索。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'继续搜索更多项目'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('客户登录需求')).toBeVisible()
})
it('retains a retry action when automatic project search fails',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({groups:[],nextCursor:null,incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('搜索暂时不可用，请重试。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'继续搜索更多项目'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(screen.getByText('客户登录需求')).toBeVisible()
})
it('stops scanning further batches when the user changes the query',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[],nextCursor:'next',incomplete:false})).mockReturnValueOnce(pending)
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}})
 const input=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果');await fireEvent.update(input,'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));await fireEvent.update(input,'456');finish(ok({groups:[],nextCursor:'third',incomplete:false}));await screen.findByText('搜索条件已改变，结果仍为上次搜索。');await new Promise(resolve=>setTimeout(resolve,0));expect(fetcher).toHaveBeenCalledTimes(2)
})
it('continues a selected project and descendants without losing its scope',async()=>{const child={project:{tenantId:{value:'t'},localId:'child'},name:'子项目'};const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('cursor=next')?ok({groups:[{project:child,kind:'REQUIREMENT',items:[{id:'2',title:'子项目需求',type:'REQUIREMENT',version:1,code:'REQ-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true,batchSearchEnabled:true,descendantBatchEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByRole('button',{name:'查看 子项目需求'})).toBeVisible();const query=new URL(String(fetcher.mock.calls[fetcher.mock.calls.length - 1]![0]),'http://localhost').searchParams;expect(query.get('tenant')).toBe('t');expect(query.get('project')).toBe('p');expect(query.get('descendants')).toBe('true')})
it('clears descendant results if the root scope changes during the next batch',async()=>{vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('cursor=next')?{ok:false,status:409}:ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false})));render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true,batchSearchEnabled:true,descendantBatchEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('项目范围已变化，请重新搜索。')).toBeVisible();expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument()})
it('clears all descendant results if the root permission is revoked',async()=>{const child={project:{tenantId:{value:'t'},localId:'child'},name:'子项目'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('cursor=next')?{ok:false,status:403}:ok({groups:[{project:child,kind:'REQUIREMENT',items:[{id:'2',title:'敏感子项目需求',type:'REQUIREMENT',version:1,code:'REQ-00123'}],nextCursor:null}],nextCursor:'next',incomplete:false})));render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true,batchSearchEnabled:true,descendantBatchEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('项目权限已变化，请重新搜索。')).toBeVisible();expect(screen.queryByText('敏感子项目需求')).not.toBeInTheDocument()})
it('loads later project choices and removes duplicates',async()=>{const nextProject={project:{tenantId:{value:'t'},localId:'p2'},name:'其他项目'};const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?ok({items:[project,nextProject],nextCursor:null,incomplete:false}):ok({items:[project],nextCursor:'next',incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesBatchEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}));expect(await screen.findByRole('option',{name:'其他项目'})).toBeVisible();expect(screen.getAllByRole('option',{name:'客户交付项目'})).toHaveLength(1);expect(screen.queryByRole('button',{name:'加载更多项目'})).not.toBeInTheDocument()})
it('continues searching later authorized project batches',async()=>{const secondProject={project:{tenantId:{value:'t'},localId:'p2'},name:'后续项目'};const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?ok({groups:[{project:secondProject,kind:'REQUIREMENT',items:[{id:'2',title:'后续需求',type:'REQUIREMENT',version:1,code:'REQ-00123'}],nextCursor:null}],nextCursor:null,incomplete:false}):ok({groups:[{...group,nextCursor:null}],nextCursor:'next',incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByRole('button',{name:'查看 后续需求'})).toBeVisible();expect(screen.getByText('客户登录需求')).toBeVisible();expect(screen.queryByRole('button',{name:'继续搜索更多项目'})).not.toBeInTheDocument()})
it('shows matching numbers across object types and opens the chosen result',async()=>{
 const groups=[
  {...group,items:[{...group.items[0],code:'REQ-00123'}],nextCursor:null},
  {project,kind:'WORK_ITEM',items:[{id:'2',title:'接口任务',type:'TASK',status:'TODO',version:1,code:'TASK-00123'},{id:'3',title:'登录缺陷',type:'DEFECT',status:'TODO',version:1,code:'BUG-01123'}],nextCursor:null},
  {project,kind:'TEST_CASE',items:[{id:'4',title:'登录用例',type:'TEST_CASE',status:null,version:1,code:'CASE-00123'}],nextCursor:null}
 ];const fetcher=vi.fn().mockResolvedValue(ok({groups,incomplete:false}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('REQ-00123');for(const code of ['TASK-00123','BUG-01123','CASE-00123'])expect(screen.getByText(code)).toBeVisible();expect(new URL(String(fetcher.mock.calls[0]![0]),'http://localhost').searchParams.get('keyword')).toBe('123');await fireEvent.click(screen.getByRole('button',{name:'查看 登录用例'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({id:'4',type:'TEST_CASE',code:'CASE-00123',project:expect.objectContaining({tenant:'t',project:'p'})})])
})
it('includes descendants by default for a selected project and preserves that scope for paging',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/my/search/project?')?ok({...group,items:[],nextCursor:null}):ok({groups:[group],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));expect(screen.getByLabelText('包含子项目')).toBeChecked();await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));const search=new URL(String(fetcher.mock.calls[1]![0]),'http://localhost').searchParams;const page=new URL(String(fetcher.mock.calls[2]![0]),'http://localhost').searchParams;expect(search.get('descendants')).toBe('true');expect(page.get('root')).toBe('p')
})
it('supports searching only the selected project and discards a page whose hierarchy changed',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/my/search/project?')?{ok:false,status:409}:ok({groups:[group],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,hierarchyFilterEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.click(screen.getByLabelText('包含子项目'));await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByRole('button',{name:'查看 客户登录需求'});expect(new URL(String(fetcher.mock.calls[1]![0]),'http://localhost').searchParams.has('descendants')).toBe(false);await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 需求'}));expect(await screen.findByText('项目范围已变化，请重新搜索。')).toBeVisible();expect(screen.queryByRole('button',{name:'查看 客户登录需求'})).not.toBeInTheDocument()
})
it('can restrict registration search to work items on the server',async()=>{
 const fetcher=vi.fn().mockResolvedValue(ok({groups:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,fixedKind:'WORK_ITEM'}});await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('没有找到匹配结果。');expect(new URL(String(fetcher.mock.calls[0]![0]),'http://localhost').searchParams.get('kind')).toBe('WORK_ITEM');expect(screen.queryByLabelText('搜索对象类型')).not.toBeInTheDocument()
})
it('shows a true empty state for fixed work-item search when type filtering is enabled',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({groups:[],incomplete:false})))
 render(PersonalSearch,{props:{accessToken:'token',active:true,fixedKind:'WORK_ITEM',kindFilterEnabled:true,availableKinds:['WORK_ITEM']}})
 await fireEvent.update(screen.getByLabelText('搜索工作项'),'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('没有找到匹配结果。')).toBeVisible();expect(screen.queryByText('搜索条件已改变，结果仍为上次搜索。')).not.toBeInTheDocument()
})
it('does not offer a non-work-item result when registration search receives an unexpected type',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({groups:[group],incomplete:false})));render(PersonalSearch,{props:{accessToken:'token',active:true,fixedKind:'WORK_ITEM'}});await fireEvent.update(screen.getByLabelText('搜索工作项'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('搜索暂时不可用，请重试。')).toBeVisible();expect(screen.queryByRole('button',{name:'查看 客户登录需求'})).not.toBeInTheDocument()
})
it('rejects unrelated objects on subsequent registration-search pages',async()=>{
 const work={project,kind:'WORK_ITEM',items:[{id:'a',title:'接口任务',type:'TASK',status:'TODO',version:1}],nextCursor:'next'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({groups:[work],incomplete:false})).mockResolvedValueOnce(ok({...work,items:[{...group.items[0]}],nextCursor:null})));render(PersonalSearch,{props:{accessToken:'token',active:true,fixedKind:'WORK_ITEM'}});await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 工作项'}));expect(await screen.findByText('搜索暂时不可用，请重试。')).toBeVisible();expect(screen.queryByRole('button',{name:'查看 客户登录需求'})).not.toBeInTheDocument()
})
it('searches the selected tenant and project without silently broadening its scope',async()=>{
 const other={project:{tenantId:{value:'other'},localId:'p'},name:project.name};const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project,other],incomplete:false}):ok({groups:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true}});await screen.findByRole('option',{name:'客户交付项目 · other/p'});await fireEvent.update(screen.getByLabelText('搜索项目'),'["other","p"]');await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('没有找到匹配结果。');const url=String(fetcher.mock.calls.find(([value])=>String(value).includes('?keyword='))![0]);const q=new URL(url,'http://localhost').searchParams;expect(q.get('tenant')).toBe('other');expect(q.get('project')).toBe('p');await fireEvent.update(screen.getByLabelText('搜索项目'),'');expect(screen.queryByText('没有找到匹配结果。')).not.toBeInTheDocument();expect(screen.getByText('搜索条件已改变，结果仍为上次搜索。')).toBeVisible()
})
it('discards project choices returned for a previous identity',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>(options?.headers as Record<string,string>)?.Authorization==='Bearer old'?await delayed:ok({items:[],incomplete:false})));const view=render(PersonalSearch,{props:{accessToken:'old',active:true,projectFilterEnabled:true}});await view.rerender({accessToken:'new'});finish(ok({items:[project],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument()
})
it('searches the selected supported object type and retains the applied scope until refreshed',async()=>{
 const fetcher=vi.fn().mockResolvedValue(ok({groups:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,kindFilterEnabled:true,availableKinds:['WORK_ITEM','TEST_CASE']}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.update(screen.getByLabelText('搜索对象类型'),'TEST_CASE');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('没有找到匹配结果。')
 expect(new URL(String(fetcher.mock.calls[0]![0]),'http://localhost').searchParams.get('kind')).toBe('TEST_CASE');expect(screen.queryByRole('option',{name:'需求'})).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('搜索对象类型'),'WORK_ITEM');expect(screen.getByText('搜索条件已改变，结果仍为上次搜索。')).toBeVisible();expect(screen.queryByText('没有找到匹配结果。')).not.toBeInTheDocument()
})
it('keeps the defect type when loading another search page',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'};const defect={project,kind:'DEFECT',items:[{id:'1',title:'登录失败',type:'DEFECT',status:'TODO',version:1}],nextCursor:'cursor1'};const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[defect],incomplete:false})).mockResolvedValueOnce(ok({...defect,items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,kindFilterEnabled:true,availableKinds:['WORK_ITEM','TASK','DEFECT']}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.update(screen.getByLabelText('搜索对象类型'),'DEFECT');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多 交付项目 缺陷'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));const q=new URL(String(fetcher.mock.calls[1]![0]),'http://localhost').searchParams;expect(q.get('kind')).toBe('DEFECT');expect(q.get('cursor')).toBe('cursor1')
})
it('searches requirements and work items and loads the next project page',async()=>{const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],incomplete:false})).mockResolvedValueOnce(ok({...group,items:[{...group.items[0],id:'2',title:'登录扩展'}],nextCursor:null}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('客户登录需求');await fireEvent.click(screen.getByRole('button',{name:'查看 客户登录需求'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({id:'1',type:'REQUIREMENT',version:2,project:expect.objectContaining({tenant:'t',project:'p'})})]);await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 需求'}));expect(await screen.findByText('登录扩展')).toBeVisible();expect(fetcher.mock.calls[1]![0]).toContain('cursor=next')})
it('discards previous results on identity change even when an old request completes',async()=>{let resolve!:(v:unknown)=>void;vi.stubGlobal('fetch',vi.fn().mockImplementationOnce(()=>new Promise(r=>resolve=r)));const page=render(PersonalSearch,{props:{accessToken:'alice',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await page.rerender({accessToken:'bob'});resolve(ok({groups:[group],incomplete:false}));await waitFor(()=>expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument())})
it('removes a project group after a forbidden page request',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({groups:[group],incomplete:false})).mockResolvedValueOnce({ok:false,status:403}));render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('客户登录需求');await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 需求'}));await waitFor(()=>expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument());expect(screen.getByText('项目权限已变化，请重新搜索。')).toBeVisible()})
it('clears loaded search results and project choices immediately when pagination returns 401',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/search/project?')?{ok:false,status:401}:ok({groups:[group],incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true}})
 await screen.findByRole('option',{name:'客户交付项目'})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录')
 await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'}))
 await waitFor(()=>expect(view.emitted('session-expired')).toBeTruthy())
 expect(screen.queryByText('客户登录需求')).not.toBeInTheDocument()
 expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument()
})
it('does not restore late project choices after the search session expires',async()=>{
 let resolveChoices!:(value:unknown)=>void
 const choices=new Promise(resolve=>{resolveChoices=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/projects')?choices:url.includes('/search/project?')?{ok:false,status:401}:ok({groups:[group],incomplete:false})))
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true}})
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录')
 await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'}))
 await waitFor(()=>expect(view.emitted('session-expired')).toBeTruthy())
 resolveChoices(ok({items:[project],incomplete:false}))
 await choices
 await new Promise(resolve=>setTimeout(resolve,0))
 await waitFor(()=>expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument())
})
it('removes a revoked project from filters and requires an explicit new scope',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/search/project?')?{ok:false,status:403}:ok({groups:[group],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),'["t","p"]');await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'}));await waitFor(()=>expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument());expect(screen.getByRole('button',{name:'搜索'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('搜索项目'),'');expect(screen.getByRole('button',{name:'搜索'})).toBeEnabled()
})
it('notifies the parent when a selected project is revoked during result pagination',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?ok({items:[project],incomplete:false}):url.includes('/search/project?')?{ok:false,status:403}:ok({groups:[group],incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true}})
 await screen.findByRole('option',{name:'客户交付项目'})
 await fireEvent.update(screen.getByLabelText('搜索项目'),'["t","p"]')
 await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录')
 await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'}))
 await screen.findByText('项目权限已变化，请重新搜索。')
 expect(view.emitted('project-change')?.slice(-1)[0]).toEqual([null])
})
it('notifies the parent when project choice pagination returns 403',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?{ok:false,status:403}:ok({items:[project],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesBatchEnabled:true}})
 await screen.findByRole('option',{name:'客户交付项目'})
 await fireEvent.update(screen.getByLabelText('搜索项目'),'["t","p"]')
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}))
 await screen.findByText('项目列表暂不可用，请重试。')
 expect(view.emitted('project-change')?.slice(-1)[0]).toEqual([null])
})
it('discards an in-flight project list after access to a project is revoked',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const other={project:{tenantId:{value:'t'},localId:'q'},name:'可访问项目'};vi.stubGlobal('fetch',vi.fn().mockImplementationOnce(()=>delayed).mockResolvedValueOnce(ok({items:[project,other],incomplete:false})));const child=ref<InstanceType<typeof PersonalSearch>|null>(null);const parent=defineComponent({setup:()=>()=>h(PersonalSearch,{ref:child,accessToken:'token',active:true,projectFilterEnabled:true})});render(parent)
 child.value!.invalidateProject('t','p');finish(ok({items:[project],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'重试'}));expect(await screen.findByRole('option',{name:'可访问项目'})).toBeVisible();expect(screen.queryByRole('option',{name:'客户交付项目'})).not.toBeInTheDocument()
})
it('keeps keyboard focus on newly loaded results when the pagination button disappears',async()=>{const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group],incomplete:false})).mockResolvedValueOnce(ok({...group,items:[{...group.items[0],id:'2',title:'第二条'}],nextCursor:null}));vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));const more=await screen.findByRole('button',{name:'加载更多 客户交付项目 需求'});more.focus();await fireEvent.click(more);await waitFor(()=>expect(screen.getByRole('button',{name:'查看 第二条'})).toHaveFocus())})
it('shows one project heading when both requirements and work items match',async()=>{const task={project,kind:'WORK_ITEM',items:[{id:'2',title:'登录任务',type:'TASK',status:'TODO',version:1}],nextCursor:null};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({groups:[group,task],incomplete:false})));render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('登录任务');expect(screen.getAllByText('客户交付项目')).toHaveLength(1)})
it('distinguishes same-named projects across organizations for display and paging',async()=>{
 const other={project:{tenantId:{value:'other'},localId:'p'},name:project.name};const otherGroup={...group,project:other,items:[{...group.items[0],id:'2',title:'另一组织的需求'}]}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({groups:[group,otherGroup],incomplete:false})).mockResolvedValueOnce(ok({...otherGroup,items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
 expect(await screen.findByText('客户交付项目 · t/p')).toBeVisible();expect(screen.getByText('客户交付项目 · other/p')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'查看 另一组织的需求'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({project:expect.objectContaining({tenant:'other',project:'p'})})])
 await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 · other/p 需求'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));const q=new URL(String(fetcher.mock.calls[1]![0]),'http://localhost').searchParams;expect(q.get('tenant')).toBe('other');expect(q.get('project')).toBe('p')
})
it('restores keyboard focus to a refreshed search result or the search field if it disappears',async()=>{
 let calls=0;const fetcher=vi.fn(async()=>ok({groups:++calls<3?[group]:[],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});const field=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果');await fireEvent.update(field,'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));let result=await screen.findByRole('button',{name:'查看 客户登录需求'});result.focus();await fireEvent.click(result);await view.rerender({active:false});(document.activeElement as HTMLElement)?.blur();await view.rerender({active:true});result=await screen.findByRole('button',{name:'查看 客户登录需求'});await waitFor(()=>expect(result).toHaveFocus())
 await fireEvent.click(result);await view.rerender({active:false});(document.activeElement as HTMLElement)?.blur();await view.rerender({active:true});await screen.findByText('没有找到匹配结果。');await waitFor(()=>expect(field).toHaveFocus())
})
it('restores focus to a result that returns in a later project batch',async()=>{
 const later={...group,project:{project:{tenantId:{value:'t'},localId:'later'},name:'后续项目'},items:[{...group.items[0],id:'later',title:'后续项目需求',code:'REQ-00123'}],nextCursor:null}
 let batchCalls=0,finish!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next-batch')?(++batchCalls===1?ok({groups:[later],nextCursor:null,incomplete:false}):pending):ok({groups:[],nextCursor:'next-batch',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}});const field=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')
 await fireEvent.update(field,'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));let hit=await screen.findByRole('button',{name:'查看 后续项目需求'});hit.focus();await fireEvent.click(hit)
 await view.rerender({active:false});(document.activeElement as HTMLElement)?.blur();await view.rerender({active:true});await waitFor(()=>expect(batchCalls).toBe(2));expect(field).not.toHaveFocus()
 finish(ok({groups:[later],nextCursor:null,incomplete:false}));hit=await screen.findByRole('button',{name:'查看 后续项目需求'});await waitFor(()=>expect(hit).toHaveFocus())
})
it('does not steal focus if the user starts typing while a later project batch reloads',async()=>{
 const later={...group,project:{project:{tenantId:{value:'t'},localId:'later'},name:'后续项目'},items:[{...group.items[0],id:'later',title:'后续项目需求',code:'REQ-00123'}],nextCursor:null}
 let batchCalls=0,finish!:(value:ReturnType<typeof ok>)=>void;const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('cursor=next-batch')?(++batchCalls===1?ok({groups:[later],nextCursor:null,incomplete:false}):pending):ok({groups:[],nextCursor:'next-batch',incomplete:false})))
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}});const field=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')
 await fireEvent.update(field,'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 后续项目需求'}));await view.rerender({active:false});await view.rerender({active:true})
 await waitFor(()=>expect(batchCalls).toBe(2));field.focus();finish(ok({groups:[later],nextCursor:null,incomplete:false}));await screen.findByRole('button',{name:'查看 后续项目需求'});expect(field).toHaveFocus()
})
it('returns focus to search after all project batches finish without the previous result',async()=>{
 const later={...group,project:{project:{tenantId:{value:'t'},localId:'later'},name:'后续项目'},items:[{...group.items[0],id:'later',title:'后续项目需求',code:'REQ-00123'}],nextCursor:null};let batchCalls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('cursor=next-batch')?ok({groups:++batchCalls===1?[later]:[],nextCursor:null,incomplete:false}):ok({groups:[],nextCursor:'next-batch',incomplete:false})))
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,batchSearchEnabled:true}});const field=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')
 await fireEvent.update(field,'123');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));const hit=await screen.findByRole('button',{name:'查看 后续项目需求'});hit.focus();await fireEvent.click(hit)
 await view.rerender({active:false});(document.activeElement as HTMLElement)?.blur();await view.rerender({active:true});await screen.findByText('没有找到匹配结果。');await waitFor(()=>expect(field).toHaveFocus())
})
it('does not steal focus when a user acts while search refresh is pending',async()=>{
 let calls=0,finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async()=>++calls===1?ok({groups:[group],incomplete:false}):delayed))
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});const field=screen.getByLabelText('搜索需求、工作项、测试用例和设计成果');await fireEvent.update(field,'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 客户登录需求'}));await view.rerender({active:false});await view.rerender({active:true});field.focus();finish(ok({groups:[group],incomplete:false}));await screen.findByRole('button',{name:'查看 客户登录需求'});expect(field).toHaveFocus()
})
it('restores the search criteria and refreshes results after returning to the workbench',async()=>{
 let resolveRefresh!:(v:unknown)=>void,calls=0;const delayed=new Promise(resolve=>{resolveRefresh=resolve})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/projects'))return ok({items:[project],incomplete:false});if(url.includes('/my/search?'))return ++calls===1?ok({groups:[group],incomplete:false}):delayed;throw new Error(url)});vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalSearch,{props:{accessToken:'token',active:true,kindFilterEnabled:true,availableKinds:['REQUIREMENT'],projectFilterEnabled:true}});await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','p']));await fireEvent.update(screen.getByLabelText('搜索对象类型'),'REQUIREMENT');await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByRole('button',{name:'查看 客户登录需求'});await view.rerender({active:false});await view.rerender({active:true})
 expect(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')).toHaveValue('登录');expect(screen.getByLabelText('搜索对象类型')).toHaveValue('REQUIREMENT');expect(screen.getByLabelText('搜索项目')).toHaveValue(JSON.stringify(['t','p']));expect(screen.queryByRole('button',{name:'查看 客户登录需求'})).not.toBeInTheDocument();await waitFor(()=>expect(calls).toBe(2));resolveRefresh(ok({groups:[],incomplete:false}));expect(await screen.findByText('没有找到匹配结果。')).toBeVisible();const query=new URL(String(fetcher.mock.calls.filter(([url])=>url.includes('/my/search?'))[1]![0]),'http://localhost').searchParams;expect(query.get('tenant')).toBe('t');expect(query.get('project')).toBe('p');expect(query.get('kind')).toBe('REQUIREMENT')
 await view.rerender({accessToken:'another'});expect(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')).toHaveValue('')
})
it('displays test case matches and returns the fixed version when opened',async()=>{const cases={project,kind:'TEST_CASE',items:[{id:'case-1',title:'登录安全测试',type:'TEST_CASE',status:null,version:3}],nextCursor:'next'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({groups:[cases],incomplete:false})).mockResolvedValueOnce(ok({...cases,items:[{...cases.items[0],id:'case-2',title:'登录异常测试'}],nextCursor:null})));const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('测试用例')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看 登录安全测试'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({id:'case-1',type:'TEST_CASE',version:3})]);await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 测试用例'}));expect(await screen.findByText('登录异常测试')).toBeVisible()})
it('displays design references with their requirement identity',async()=>{const artifact={project,kind:'DESIGN_ARTIFACT',items:[{id:'a',title:'登录交互原型',type:'DESIGN_ARTIFACT',status:null,version:2,parentId:'r',parentVersion:3}],nextCursor:'next'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({groups:[artifact],incomplete:false})).mockResolvedValueOnce(ok({...artifact,items:[],nextCursor:null})));const view=render(PersonalSearch,{props:{accessToken:'token',active:true}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));expect(await screen.findByText('设计成果')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看 登录交互原型'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({id:'a',type:'DESIGN_ARTIFACT',parentId:'r',parentVersion:3})]);await fireEvent.click(screen.getByRole('button',{name:'加载更多 客户交付项目 设计成果'}))})

it('searches authorized project choices by name without changing the selected search scope',async()=>{
 const later={project:{tenantId:{value:'t'},localId:'later'},name:'后续交付项目'}
 const fetcher=vi.fn(async(url:string)=>url.includes('keyword=')?ok({items:[later],nextCursor:null,incomplete:false}):ok({items:[project],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher);render(PersonalSearch,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesBatchEnabled:true,projectChoicesQueryEnabled:true}})
 await screen.findByRole('option',{name:'客户交付项目'});await fireEvent.click(screen.getByText('查找项目'));await fireEvent.update(screen.getByLabelText('项目名称或标识'),'后续');await fireEvent.click(screen.getByRole('button',{name:'查找'}))
 expect(await screen.findByRole('option',{name:'后续交付项目'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.includes('keyword=%E5%90%8E%E7%BB%AD'))).toBe(true)
 await fireEvent.update(screen.getByLabelText('搜索项目'),JSON.stringify(['t','later']));expect((screen.getByLabelText('搜索项目') as HTMLSelectElement).value).toBe(JSON.stringify(['t','later']))
})
