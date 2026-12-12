import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import RequirementTestCases from '../src/components/RequirementTestCases.vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},requirement:{id:'r1',version:3}}
it('shows missing or invalid linked versions as unknown without claiming they are older',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'c1',version:1,title:'历史用例',requirementVersion:null},{id:'c2',version:1,title:'异常用例',requirementVersion:0}],nextCursor:null})));render(RequirementTestCases,{props});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findAllByText(/关联需求版本未知/)).toHaveLength(2);expect(screen.queryByText(/关联需求第 0 版/)).not.toBeInTheDocument();expect(screen.queryByText('关联版本早于当前查看版本，请核对')).not.toBeInTheDocument()
})
it('shows the linked test case public number',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({c1:123}):ok({items:[{id:'c1',version:2,title:'登录验证',requirementVersion:3}],nextCursor:null})))
 render(RequirementTestCases,{props:{...props,publicNumberEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findByText('CASE-00123')).toBeVisible();expect(screen.getByRole('button',{name:'打开测试用例 登录验证'})).toBeVisible()
})
it('distinguishes linked test cases on the viewed requirement version from older versions',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({currentVersion:2,olderVersion:3,newerVersion:0,unknownVersion:0}));vi.stubGlobal('fetch',fetcher);render(RequirementTestCases,{props:{...props,summaryEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findByText(/关联所查看版本 2 个/)).toHaveTextContent('关联更早版本 3 个');expect(fetcher.mock.calls[1]![0]).toContain('/summary?version=3')
})
it('lists current test cases with the linked requirement version and opens the selected case',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{id:'c1',version:2,title:'登录验证',requirementVersion:2}],nextCursor:'c1'})).mockResolvedValueOnce(ok({items:[{id:'c2',version:1,title:'异常验证',requirementVersion:3}],nextCursor:null}));vi.stubGlobal('fetch',fetcher);const view=render(RequirementTestCases,{props});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findByText(/关联需求第 2 版/)).toBeVisible();expect(screen.getByText('关联版本早于当前查看版本，请核对')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多关联测试用例'}));await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 异常验证'}));expect(view.emitted('open')?.[0]).toEqual([{id:'c2',version:1}]);expect(String(fetcher.mock.calls[1]![0])).toContain('after=c1')
})
it('warns when a linked test case refers to a newer requirement version',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'c1',version:1,title:'更新后的用例',requirementVersion:4}],nextCursor:null})));render(RequirementTestCases,{props});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findByText('关联版本晚于当前查看版本，请核对')).toBeVisible()
})
it('clears data and reports revoked access while loading a later page',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{id:'c1',version:1,title:'敏感测试',requirementVersion:3}],nextCursor:'c1'})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher);const view=render(RequirementTestCases,{props});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await screen.findByText('敏感测试');await fireEvent.click(screen.getByRole('button',{name:'加载更多关联测试用例'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText('敏感测试')).not.toBeInTheDocument()
})
it('ignores late test cases from a previously selected requirement',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({items:[{id:'c2',version:1,title:'当前用例',requirementVersion:1}],nextCursor:null})));const view=render(RequirementTestCases,{props});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await view.rerender({requirement:{id:'r2',version:1}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));expect(await screen.findByText('当前用例')).toBeVisible();finish(ok({items:[{id:'secret',version:1,title:'旧需求用例',requirementVersion:1}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧需求用例')).not.toBeInTheDocument()
})

it('only offers case creation to test case managers',async()=>{
 const view=render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}}});await fireEvent.click(screen.getByRole('button',{name:'新建测试用例'}));expect(view.emitted('create')).toHaveLength(1);await view.rerender({selection:{...props.selection,permissions:['VIEW']}});expect(screen.queryByRole('button',{name:'新建测试用例'})).not.toBeInTheDocument()
})

it('only offers linking existing cases to test case managers',async()=>{
 const view=render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}}})
 await fireEvent.click(screen.getByRole('button',{name:'关联已有用例'}));expect(screen.getByRole('button',{name:'搜索用例'})).toBeVisible()
 await view.rerender({selection:{...props.selection,permissions:['VIEW']}});expect(screen.queryByRole('button',{name:'关联已有用例'})).toBeNull()
})

it('refreshes linked cases after an existing case is linked',async()=>{
 const fetcher=vi.fn().mockResolvedValue(ok({items:[{id:'c1',version:3,title:'已有用例',requirementVersion:3}],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}},global:{stubs:{RequirementLinkExistingCase:{template:'<button @click="$emit(\'linked\')">模拟关联</button>'}}}})
 await fireEvent.click(screen.getByRole('button',{name:'关联已有用例'}));await fireEvent.click(screen.getByRole('button',{name:'模拟关联'}))
 expect(await screen.findByRole('button',{name:'打开测试用例 已有用例'})).toBeVisible()
})

it('refreshes again when a case is linked during an existing list request',async()=>{
 let finish!:(value:unknown)=>void
 const fetcher=vi.fn().mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok({items:[{id:'c1',version:2,title:'刚关联的用例',requirementVersion:3}],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher)
 render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}},global:{stubs:{RequirementLinkExistingCase:{template:'<button @click="$emit(\'linked\')">模拟关联</button>'}}}})
 await fireEvent.click(screen.getByRole('button',{name:'关联已有用例'}))
 await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}))
 await fireEvent.click(screen.getByRole('button',{name:'模拟关联'}))
 finish(ok({items:[],nextCursor:null}))
 expect(await screen.findByRole('button',{name:'打开测试用例 刚关联的用例'})).toBeVisible()
 expect(fetcher).toHaveBeenCalledTimes(2)
})

it('does not replay a pending refresh after access is denied',async()=>{
 let finish!:(value:unknown)=>void
 const fetcher=vi.fn().mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}},global:{stubs:{RequirementLinkExistingCase:{template:'<button @click="$emit(\'linked\')">模拟关联</button>'}}}})
 await fireEvent.click(screen.getByRole('button',{name:'关联已有用例'}));await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(screen.getByRole('button',{name:'模拟关联'}))
 finish({ok:false,status:403})
 await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]))
 expect(fetcher).toHaveBeenCalledTimes(1)
})

it('drops a pending refresh when the selected requirement changes',async()=>{
 let finish!:(value:unknown)=>void
 const fetcher=vi.fn().mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve}))
 vi.stubGlobal('fetch',fetcher)
 const view=render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']}},global:{stubs:{RequirementLinkExistingCase:{template:'<button @click="$emit(\'linked\')">模拟关联</button>'}}}})
 await fireEvent.click(screen.getByRole('button',{name:'关联已有用例'}));await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(screen.getByRole('button',{name:'模拟关联'}))
 await view.rerender({requirement:{id:'r2',version:1}});finish(ok({items:[],nextCursor:null}))
 await new Promise(resolve=>setTimeout(resolve,0))
 expect(fetcher).toHaveBeenCalledTimes(1)
 expect(screen.getByRole('button',{name:'查看关联测试用例'})).toBeEnabled()
})

it('disables case creation while the requirement workspace is busy',async()=>{
 const view=render(RequirementTestCases,{props:{...props,selection:{...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']},createBlocked:true}});expect(screen.getByRole('button',{name:'新建测试用例'})).toBeDisabled();await view.rerender({createBlocked:false});expect(screen.getByRole('button',{name:'新建测试用例'})).toBeEnabled()
})

it('updates an older linked case to the viewed requirement version after confirmation',async()=>{
 const selection={...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']};let caseVersion=2,requirementVersion=2
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/requirements/r1/test-cases'))return ok({items:[{id:'c1',version:caseVersion,title:'登录验证',requirementVersion}],nextCursor:null});if(url.endsWith('/test-cases/c1') && init?.method==='PUT'){expect(JSON.parse(init.body as string)).toEqual({expectedVersion:2,title:'登录验证',steps:'原步骤',expected:'原预期',requirementId:'r1',requirementVersion:3});caseVersion=3;requirementVersion=3;return ok({id:'c1',version:3,title:'登录验证',steps:'原步骤',expected:'原预期',requirementId:'r1',requirementVersion:3})}return ok({id:'c1',version:2,title:'登录验证',steps:'原步骤',expected:'原预期',requirementId:'r1',requirementVersion:2})});vi.stubGlobal('fetch',fetcher)
 render(RequirementTestCases,{props:{...props,selection}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(await screen.findByRole('button',{name:'更新用例关联版本 登录验证'}));expect(screen.getByText(/已分配的测试计划仍使用原版本/)).toBeVisible();expect(fetcher.mock.calls.some(([,init])=>init?.method==='PUT')).toBe(false);await fireEvent.click(screen.getByRole('button',{name:'确认更新'}));expect(await screen.findByText('关联版本已更新，请核对用例内容。')).toBeVisible();expect(await screen.findByText(/用例第 3 版 · 关联需求第 3 版/)).toBeVisible()
})
it('requires refreshing instead of overwriting a changed test case',async()=>{
 const selection={...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']};const fetcher=vi.fn(async(url:string,_init?:RequestInit)=>url.endsWith('/requirements/r1/test-cases')?ok({items:[{id:'c1',version:2,title:'旧用例',requirementVersion:2}],nextCursor:null}):ok({id:'c1',version:3,title:'他人更新',steps:'步骤',expected:'预期',requirementId:'r1',requirementVersion:2}));vi.stubGlobal('fetch',fetcher)
 render(RequirementTestCases,{props:{...props,selection}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(await screen.findByRole('button',{name:'更新用例关联版本 旧用例'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新'}));expect(await screen.findByText('用例已变化或暂不可用，请刷新后核对。')).toBeVisible();expect(fetcher.mock.calls.some(([,init])=>init?.method==='PUT')).toBe(false)
})
it('does not repeat an unconfirmed case update automatically',async()=>{
 const selection={...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']};const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/requirements/r1/test-cases'))return ok({items:[{id:'c1',version:2,title:'待更新',requirementVersion:2}],nextCursor:null});if(init?.method==='PUT')throw new Error('connection lost');return ok({id:'c1',version:2,title:'待更新',steps:'步骤',expected:'预期',requirementId:'r1',requirementVersion:2})});vi.stubGlobal('fetch',fetcher)
 render(RequirementTestCases,{props:{...props,selection}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(await screen.findByRole('button',{name:'更新用例关联版本 待更新'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新'}));expect(await screen.findByText('更新结果未确认，请刷新后核对用例。')).toBeVisible();expect(fetcher.mock.calls.filter(([,init])=>init?.method==='PUT')).toHaveLength(1);expect(screen.queryByRole('button',{name:'确认更新'})).toBeNull()
})

it('clears the confirmation and case list when update access is revoked',async()=>{
 const selection={...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requirements/r1/test-cases')?ok({items:[{id:'c1',version:2,title:'敏感用例',requirementVersion:2}],nextCursor:null}):{ok:false,status:403}));const view=render(RequirementTestCases,{props:{...props,selection}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await fireEvent.click(await screen.findByRole('button',{name:'更新用例关联版本 敏感用例'}));await fireEvent.click(screen.getByRole('button',{name:'确认更新'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText(/敏感用例/)).toBeNull();expect(screen.queryByRole('region',{name:'确认更新用例关联版本'})).toBeNull()
})
it('does not offer changing a case already linked to a newer requirement version',async()=>{
 const selection={...props.selection,permissions:['VIEW','MANAGE_TEST_CASES']};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'c1',version:2,title:'较新用例',requirementVersion:4}],nextCursor:null})));render(RequirementTestCases,{props:{...props,selection}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试用例'}));await screen.findByText('关联版本晚于当前查看版本，请核对');expect(screen.queryByRole('button',{name:'更新用例关联版本 较新用例'})).toBeNull()
})
