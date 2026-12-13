import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseTestPlans from '../src/components/ReleaseTestPlans.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']}
afterEach(()=>vi.unstubAllGlobals())
it('does not present inconsistent execution totals as release facts',async()=>{
 let summary={total:0,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/execution-summary')?ok(summary):ok([{id:'plan',title:'回归测试',status:'ACTIVE',version:1}])))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText('执行统计暂不可用')).toBeVisible()
 expect(screen.queryByText('尚未派发')).not.toBeInTheDocument()
 summary={total:1,pending:1,blocked:2,passed:0,failed:0,skipped:0,cancelled:0,unknown:0}
 await fireEvent.click(screen.getByRole('button',{name:'重新加载统计'}))
 expect(await screen.findByText('执行统计暂不可用')).toBeVisible()
 expect(screen.queryByText(/其中阻塞 2/)).not.toBeInTheDocument()
})
it('links a plan and shows execution facts',async()=>{
 let linked=false
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{
  if(url.endsWith('/versions/v/test-plans') && init.method==='GET')return ok(linked?[{id:'plan',title:'回归测试',status:'ACTIVE',version:1}]:[])
  if(url.includes('/plans/page'))return ok({items:[{id:'plan',title:'回归测试',status:'ACTIVE',version:1}],nextCursor:null})
  if(url.endsWith('/versions/v/test-plans/plan')&&init.method==='PUT'){linked=true;return ok(true)}
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:2,pending:1,blocked:1,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText('未关联测试计划')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'关联测试计划'}))
 await screen.findByRole('option',{name:'回归测试'});await fireEvent.update(screen.getByLabelText('选择测试计划'),'plan')
 await fireEvent.click(screen.getByRole('button',{name:/^关联$/}))
 expect(await screen.findByText(/失败 1/)).toBeVisible()
 expect(screen.getByText(/其中阻塞 1/)).toBeVisible()
})
it('does not request test results without permission',()=>{
 const fetch=vi.fn();vi.stubGlobal('fetch',fetch)
 render(ReleaseTestPlans,{props:{accessToken:'token',selection:{...selection,permissions:[]},versionId:'v',active:true}})
 expect(screen.getByText('测试执行：无查看权限')).toBeVisible();expect(fetch).not.toHaveBeenCalled()
})

it('lets a project viewer inspect release test evidence without offering edits',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/execution-summary')?ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0}):url.includes('/assignments/page')?ok({items:[{id:'a',caseId:'c',caseVersion:1,title:'登录用例',assigneeSubject:'tester',status:'COMPLETED',outcome:'PASS'}],nextCursor:null}):ok([{id:'plan',title:'回归测试',status:'ACTIVE',version:1}])))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW']},versionId:'v',active:true}})
 expect(await screen.findByText(/通过 1/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归测试'}));expect(await screen.findByText('登录用例')).toBeVisible()
 expect(screen.queryByRole('button',{name:'关联测试计划'})).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'移除测试计划 回归测试'})).not.toBeInTheDocument()
})

it('opens and pages the execution records for a linked plan',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'plan',title:'回归测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/execution-summary'))return ok({total:2,pending:1,blocked:1,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page') && !url.includes('after='))return ok({items:[{id:'a',caseId:'c',caseVersion:1,title:'登录失败用例',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL'}],nextCursor:'a'})
  if(url.includes('/assignments/page') && url.includes('after=a'))return ok({items:[{id:'b',caseId:'d',caseVersion:1,title:'支付用例',assigneeSubject:'tester',status:'PENDING',outcome:'BLOCKED'}],nextCursor:null})
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText(/失败 1/)
 await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归测试'}))
 expect(await screen.findByText('登录失败用例')).toBeVisible()
 expect(screen.getByText('失败')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多执行明细'}))
 expect(await screen.findByText('支付用例')).toBeVisible()
 expect(screen.getByText('阻塞')).toBeVisible()
})

it('retries detail errors and clears data on revoked permission',async()=>{
 let attempt=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'plan',title:'回归测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page')){attempt++;if(attempt===1)return {ok:false,status:500};if(attempt===3)return {ok:false,status:403};return ok({items:[{id:'a',caseId:'c',caseVersion:1,title:'故障用例',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL'}],nextCursor:'a'})}
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText(/失败 1/)
 await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归测试'}))
 expect(await screen.findByText(/执行明细暂不可用/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'重试'}))
 expect(await screen.findByText('故障用例')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多执行明细'}))
 expect(await screen.findByText(/无权查看测试执行/)).toBeVisible()
 expect(screen.queryByText('故障用例')).toBeNull()
 expect(screen.queryByText(/失败 1/)).toBeNull()
})

it('resolves local member names in execution details',async()=>{
 const id='12345678-1234-1234-1234-123456789abc'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'plan',title:'回归测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page'))return ok({items:[{id:'a',caseId:'c',caseVersion:1,title:'测试用例',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id,status:'COMPLETED',outcome:'PASS'}],nextCursor:null})
  if(url.endsWith('/members/local-names'))return ok({[id]:'张三'})
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText(/通过 1/);await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归测试'}))
 expect(await screen.findByText('张三')).toBeVisible();expect(screen.queryByText(id)).toBeNull()
})

it('opens the actual test result from the release check',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/execution-summary'))return ok({total:2,pending:1,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page'))return ok({items:[{id:'a',caseId:'case-1',caseVersion:1,title:'登录故障',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'run-1'},{id:'b',caseId:'case-2',caseVersion:1,title:'未执行',assigneeSubject:'tester',status:'PENDING'}],nextCursor:null})
  throw Error(url)
 }))
 const view=render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText(/失败 1/);await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归'}));await screen.findByText('登录故障')
 await fireEvent.click(screen.getByRole('button',{name:'查看测试结果 登录故障'}))
 expect(view.emitted('open-execution')?.[0]).toEqual([{caseId:'case-1',executionId:'run-1',planId:'plan'}])
 expect(screen.queryByRole('button',{name:'查看测试结果 未执行'})).toBeNull()
})

it('searches and pages test plans without keeping the previous selection',async()=>{
 const fetcher=vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([])
  if(url.includes('/plans/page')){const query=new URL(url,'http://local').searchParams;if(query.get('keyword')==='支付')return query.has('after')?ok({items:[{id:'b',title:'支付安全',status:'DRAFT',version:1}],nextCursor:null}):ok({items:[{id:'a',title:'支付回归',status:'DRAFT',version:1}],nextCursor:'a'});return ok({items:[{id:'old',title:'原测试计划',status:'DRAFT',version:1}],nextCursor:null})}
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText('未关联测试计划');await fireEvent.click(screen.getByRole('button',{name:'关联测试计划'}))
 await fireEvent.update(await screen.findByLabelText('选择测试计划'),'old')
 await fireEvent.update(screen.getByLabelText('搜索测试计划'),'支付');await fireEvent.click(screen.getByRole('button',{name:'搜索计划'}))
 expect(await screen.findByRole('option',{name:'支付回归'})).toBeInTheDocument();expect(screen.getByLabelText('选择测试计划')).toHaveValue('')
 await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));expect(await screen.findByRole('option',{name:'支付安全'})).toBeInTheDocument()
 expect(fetcher.mock.calls.some(([url])=>url.includes('after=a')&&new URL(url,'http://local').searchParams.get('keyword')==='支付')).toBe(true)
})

it('clears a stale selection and retries a failed plan search',async()=>{
 let failed=true
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([])
  if(url.includes('/plans/page')){const keyword=new URL(url,'http://local').searchParams.get('keyword');if(keyword==='支付'&&failed){failed=false;return {ok:false,status:500}}return ok({items:[{id:keyword==='支付'?'new':'old',title:keyword==='支付'?'支付回归':'原计划',status:'DRAFT',version:1}],nextCursor:null})}
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 await screen.findByText('未关联测试计划');await fireEvent.click(screen.getByRole('button',{name:'关联测试计划'}));await screen.findByRole('option',{name:'原计划'})
 await fireEvent.update(screen.getByLabelText('选择测试计划'),'old');await fireEvent.update(screen.getByLabelText('搜索测试计划'),'支付');await fireEvent.click(screen.getByRole('button',{name:'搜索计划'}))
 expect(await screen.findByText(/测试计划列表暂不可用/)).toBeVisible();expect(screen.getByLabelText('选择测试计划')).toHaveValue('');expect(screen.getByRole('button',{name:/^关联$/})).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'重试搜索计划'}));expect(await screen.findByRole('option',{name:'支付回归'})).toBeInTheDocument()
})


it('keeps other release plans visible when one execution summary fails and reloads the missing result',async()=>{
 let unavailable=true
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'a',title:'核心回归',status:'ACTIVE',version:1},{id:'b',title:'兼容性测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/a/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.endsWith('/plans/b/execution-summary'))return unavailable?{ok:false,status:500}:ok({total:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText(/核心回归/)).toBeVisible()
 expect(screen.getByText(/兼容性测试/)).toBeVisible()
 expect(await screen.findByText(/通过 1/)).toBeVisible()
 expect(await screen.findByText('执行统计暂不可用')).toBeVisible()
 unavailable=false
 await fireEvent.click(screen.getByRole('button',{name:'重新加载统计'}))
 expect(await screen.findByText(/待执行 1/)).toBeVisible()
 expect(screen.queryByText('执行统计暂不可用')).toBeNull()
})

it('clears all release plans when one summary reports revoked access',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'a',title:'核心回归',status:'ACTIVE',version:1},{id:'b',title:'兼容性测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/a/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.endsWith('/plans/b/execution-summary'))return {ok:false,status:403}
  throw Error(url)
 }))
 const view=render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText(/无权查看测试执行/)).toBeVisible()
 expect(screen.queryByText(/核心回归/)).toBeNull()
 expect(view.emitted('access-denied')?.[0]).toEqual([403])
})


it('reports revoked access without waiting for an unrelated stalled summary',async()=>{
 let resolveSlow!:(value:unknown)=>void
 const slow=new Promise(resolve=>{resolveSlow=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'a',title:'核心回归',status:'ACTIVE',version:1},{id:'b',title:'兼容性测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/a/execution-summary'))return slow
  if(url.endsWith('/plans/b/execution-summary'))return {ok:false,status:403}
  throw Error(url)
 }))
 const view=render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText(/无权查看测试执行/)).toBeVisible()
 expect(view.emitted('access-denied')?.[0]).toEqual([403])
 resolveSlow(ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0}))
 await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.queryByText(/核心回归/)).toBeNull()
})


it('shows and opens an available plan while another summary is still pending',async()=>{
 let resolveSlow!:(value:unknown)=>void
 const slow=new Promise(resolve=>{resolveSlow=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v/test-plans'))return ok([{id:'a',title:'核心回归',status:'ACTIVE',version:1},{id:'b',title:'兼容性测试',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/a/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:1,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.endsWith('/plans/b/execution-summary'))return slow
  if(url.includes('/plans/a/assignments/page'))return ok({items:[{id:'r',caseId:'c',caseVersion:1,title:'登录用例',assigneeSubject:'tester',status:'COMPLETED',outcome:'PASS'}],nextCursor:null})
  throw Error(url)
 }))
 render(ReleaseTestPlans,{props:{accessToken:'token',selection,versionId:'v',active:true}})
 expect(await screen.findByText(/通过 1/)).toBeVisible()
 expect(screen.getByText('正在加载统计…')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 核心回归'}))
 expect(await screen.findByText('登录用例')).toBeVisible()
 resolveSlow(ok({total:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0}))
 expect(await screen.findByText(/待执行 1/)).toBeVisible()
})
