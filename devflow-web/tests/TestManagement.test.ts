import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'
import TestManagement from '../src/components/TestManagement.vue'
afterEach(() => { vi.unstubAllGlobals(); sessionStorage.clear() })
const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
const executionReceipt = (_url: string, init: RequestInit) => ok({ ...JSON.parse(init.body as string), caseId:'r1', actorIssuer:'issuer', actorSubject:'alice', executedAt:'2026-11-20T00:00:00' })
const item = { id: 'r1', version: 2, title: '登录校验', steps: '输入错误密码', expected: '提示错误', requirementId: null, requirementVersion: null }
it('opens a newly created bulk case through its authorized version endpoint',async()=>{
 let created:{id:string;title:string;steps:string;expected:string;requirementId:null;requirementVersion:null}|null=null
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  if(init?.method==='POST' && url.endsWith('/test-cases')){created=JSON.parse(init.body as string);return ok(created)}
  if(url.includes('/versions/1'))return ok({...created,version:1})
  return ok([])
 });vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'批量新建'}));await fireEvent.update(screen.getByLabelText('批量用例内容'),'新用例\t实际步骤\t预期结果');await fireEvent.click(screen.getByRole('button',{name:'预览用例'}));await fireEvent.click(screen.getByRole('button',{name:'创建 1 个用例'}))
 await fireEvent.click(await screen.findByRole('button',{name:'查看新建用例 新用例'}));expect(await screen.findByText('实际步骤')).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.includes('/versions/1'))).toBe(true)
})
it.each([401,403])('clears the newly created batch when opening a case returns %s',async status=>{
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  if(init?.method==='POST' && url.endsWith('/test-cases'))return ok(JSON.parse(init.body as string))
  if(url.includes('/versions/1'))return {ok:false,status}
  return ok([])
 });vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'批量新建'}));await fireEvent.update(screen.getByLabelText('批量用例内容'),'保密用例\t实际步骤\t预期结果');await fireEvent.click(screen.getByRole('button',{name:'预览用例'}));await fireEvent.click(screen.getByRole('button',{name:'创建 1 个用例'}))
 await fireEvent.click(await screen.findByRole('button',{name:'查看新建用例 保密用例'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看新建用例 保密用例'})).toBeNull());expect(screen.queryByText('实际步骤')).toBeNull()
})
it('automatically reports a newer case without changing the version being executed',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/test-cases/r1')?ok({...item,version:3,steps:'新版步骤'}):ok([item]));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,autoVersionCheckEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));expect(await screen.findByText('已有用例第 3 版；当前处理仍使用第 2 版。')).toBeVisible();expect(screen.getByText('步骤：输入错误密码')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看用例第 3 版'}));expect(screen.getByText('输入错误密码')).toBeVisible();expect(screen.getByText('新版步骤')).toBeVisible();expect(screen.getByRole('button',{name:'记录执行'})).toBeDisabled()
})
it('shows pinned requirement acceptance criteria while executing a test case',async()=>{
 const pinned={...item,requirementId:'req1',requirementVersion:2};const fetcher=vi.fn(async(url:string)=>url.endsWith('/requirements/req1/versions/2')?ok({id:'req1',version:2,title:'原需求',description:'固定版本正文'}):url.endsWith('/acceptance-criteria/2')?ok({version:2,criteria:'错误密码不得登录'}):ok([pinned]));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,requirementEnabled:true,criteriaEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(await screen.findByText('错误密码不得登录')).toBeVisible();expect(screen.getByText('固定版本正文')).toBeVisible()
})
it('resolves local reviewers in review history and keeps external names',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',local={id:'one',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'https://devflow.local.invalid',reviewerSubject:id,status:'PENDING',decision:null,notes:null},external={...local,id:'two',reviewerIssuer:'external',reviewerSubject:'alice',status:'COMPLETED',decision:'CHANGES_REQUESTED',notes:'补充边界'}
 const mock=vi.fn(async(url:string)=>url.endsWith('/reviews/page')?ok({items:[local,external],nextCursor:null}):url.endsWith('/members/local-names')?ok({[id]:'测试负责人'}):ok([item]));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));expect(await screen.findByText('测试负责人')).toBeVisible();expect(screen.getByText('alice')).toBeVisible();expect(screen.getByRole('button',{name:'取消 测试负责人 的评审'})).toBeVisible();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('hides a local reviewer identity if name resolution is unavailable',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',row={id:'one',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'https://devflow.local.invalid',reviewerSubject:id,status:'COMPLETED',decision:'APPROVED',notes:''}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/reviews/page')?ok({items:[row],nextCursor:null}):url.endsWith('/members/local-names')?{ok:false,status:503}:ok([item])))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));expect(await screen.findByText('成员名称暂不可用')).toBeVisible();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('clears review history if project access is revoked while resolving a reviewer',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',row={id:'one',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'https://devflow.local.invalid',reviewerSubject:id,status:'COMPLETED',decision:'APPROVED',notes:'保密评审意见'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/reviews/page')?ok({items:[row],nextCursor:null}):url.endsWith('/members/local-names')?{ok:false,status:403}:ok([item])))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await screen.findByRole('alert');expect(screen.queryByText('保密评审意见')).not.toBeInTheDocument();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('distinguishes loading and temporary failure when resolving execution authors',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';let finish!:(value:{ok:boolean;status:number})=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?await new Promise<{ok:boolean;status:number}>(resolve=>{finish=resolve}):url.endsWith('/executions/page')?ok({items:[{id:'e1',caseVersion:2,result:'PASS',notes:'',actorIssuer:'https://devflow.local.invalid',actorSubject:id,executedAt:'2026-11-20T00:00:00'}],nextCursor:null}):ok([item])))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}));expect(await screen.findByText(/成员名称加载中/)).toBeVisible();finish({ok:false,status:503});expect(await screen.findByText(/成员名称暂不可用/)).toBeVisible();expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument()
})
it('refreshes the current case list after returning from another workspace',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok([{...item,version:3,requirementId:'req1',requirementVersion:1}]))
 vi.stubGlobal('fetch',fetcher)
 const props={accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true}
 const view=render(TestManagement,{props});await screen.findByRole('button',{name:'查看用例 登录校验'});expect(screen.getByText('第 2 版')).toBeVisible()
 await view.rerender({...props,active:false});await view.rerender({...props,active:true})
 expect(await screen.findByText('第 3 版')).toBeVisible();expect(screen.queryByText('第 2 版')).toBeNull()
})
it('keeps an unfinished case draft on return and refreshes only after it is cancelled',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok([{...item,version:3}]))
 vi.stubGlobal('fetch',fetcher)
 const props={accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}
 const view=render(TestManagement,{props});await screen.findByRole('button',{name:'查看用例 登录校验'})
 await fireEvent.click(screen.getByRole('button',{name:'新建用例'}));await fireEvent.update(screen.getByLabelText('用例标题'),'未完成草稿')
 await view.rerender({...props,active:false});await view.rerender({...props,active:true})
 expect(screen.getByLabelText('用例标题')).toHaveValue('未完成草稿');expect(fetcher).toHaveBeenCalledTimes(1)
 await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(await screen.findByText('第 3 版')).toBeVisible()
})
it('resolves local execution authors through the project-scoped name endpoint',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000'
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.endsWith('/members/local-names')){expect(JSON.parse(String(init?.body)).ids).toEqual([id]);return ok({[id]:'林晓'})}
  if(url.endsWith('/executions/page'))return ok({items:[{id:'e1',caseVersion:2,result:'PASS',notes:'',actorIssuer:'https://devflow.local.invalid',actorSubject:id,executedAt:'2026-11-20T00:00:00'}],nextCursor:null})
  return ok([item])
 })
 vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}))
 expect(await screen.findByText(/通过 · 林晓 ·/)).toBeVisible()
 expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument()
})
it('clears execution history when the author lookup reports project access revoked',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000'
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:403}:url.endsWith('/executions/page')?ok({items:[{id:'e1',caseVersion:2,result:'PASS',notes:'保密记录',actorIssuer:'https://devflow.local.invalid',actorSubject:id,executedAt:'2026-11-20T00:00:00'}],nextCursor:null}):ok([item]));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}))
 await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/members/local-names'))).toBe(true))
 await waitFor(()=>expect(screen.queryByText('保密记录')).not.toBeInTheDocument())
 expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument()
})
it('brings the pinned historical case into a defect from execution history',async()=>{const run={id:'e1',caseVersion:1,result:'FAIL',notes:'失败',actorSubject:'alice',executedAt:'2026-11-20'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/executions/page')?ok({items:[run],nextCursor:null}):url.endsWith('/executions/e1/defects')?ok({items:[],nextCursor:null}):url.endsWith('/executions/e1')?ok(run):url.endsWith('/versions/1')?ok({...item,version:1,steps:'旧版操作',expected:'旧版预期'}):ok([item])));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},active:true,defectLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看执行 e1 的关联缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'新建缺陷'}));await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));await waitFor(()=>expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue('旧版操作'));expect(screen.getByLabelText('新缺陷预期结果')).toHaveValue('旧版预期');expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('失败')})
it('opens defect linking for the just-recorded failed execution after rechecking it',async()=>{let id='';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){id=JSON.parse(String(init.body)).id;return executionReceipt(url,init)}if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null});if(url.endsWith(`/executions/${id}`))return ok({id,caseVersion:2,result:'FAIL',notes:'未通过',actorSubject:'alice',executedAt:'2026-11-20'});if(url.endsWith('/versions/2'))return ok(item);if(url.endsWith('/defects'))return ok({items:[],nextCursor:null});return ok([item])});vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},active:true,defectLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL');await fireEvent.update(screen.getByLabelText('执行说明'),'未通过');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await waitFor(()=>expect(screen.getByRole('button',{name:'关联本次失败的缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关联本次失败的缺陷'}));expect(await screen.findByRole('region',{name:'执行记录关联缺陷'})).toBeVisible();expect(fetcher.mock.calls.some(call=>call[0].endsWith(`/executions/${id}`))).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'新建缺陷'}));await fireEvent.click(screen.getByRole('button',{name:'带入第 2 版测试记录'}));expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue(item.steps);expect(screen.getByLabelText('新缺陷预期结果')).toHaveValue(item.expected);expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('未通过')})
it('does not open the failure follow-up if access is revoked',async()=>{let id='';vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){id=JSON.parse(String(init.body)).id;return executionReceipt(url,init)}if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null});if(url.endsWith(`/executions/${id}`))return {ok:false,status:403};return ok([item])}));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL');await fireEvent.update(screen.getByLabelText('执行说明'),'未通过');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await waitFor(()=>expect(screen.getByRole('button',{name:'关联本次失败的缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关联本次失败的缺陷'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'关联本次失败的缺陷'})).not.toBeInTheDocument());expect(screen.queryByRole('region',{name:'执行记录关联缺陷'})).not.toBeInTheDocument()})
it('offers failure follow-up for a confirmed assigned execution',async()=>{let executionId='';vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){executionId=JSON.parse(String(init.body)).id;return ok({id:'a1',caseId:'r1',caseVersion:2,status:'COMPLETED',executionId,outcome:'FAIL'})}if(url.endsWith('/assignments/mine/a1'))return ok({id:'a1',caseId:'r1',caseVersion:2,status:'PENDING'});if(url.endsWith('/versions/2'))return ok(item);if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null});if(url.endsWith(`/executions/${executionId}`))return ok({id:executionId,caseVersion:2,result:'FAIL',notes:'失败',actorSubject:'alice',executedAt:'2026-11-20'});if(url.endsWith('/defects'))return ok({items:[],nextCursor:null});return ok([item])}));let child:{openAssignment:(id:string)=>Promise<boolean>}|null=null;render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openAssignment('a1')).toBe(true);await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL');await fireEvent.update(screen.getByLabelText('执行说明'),'失败');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await waitFor(()=>expect(screen.getByRole('button',{name:'关联本次失败的缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关联本次失败的缺陷'}));expect(await screen.findByRole('region',{name:'执行记录关联缺陷'})).toBeVisible()})
it('checks the case version during a review while keeping its draft',async()=>{const review={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok({...item,version:3,steps:'新步骤'})));let child:{openReview:(id:string)=>Promise<boolean>}|null=null;render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openReview('review1')).toBe(true);await fireEvent.update(screen.getByLabelText('评审说明'),'保留评审意见');await fireEvent.click(screen.getByRole('button',{name:'检查用例更新'}));expect(await screen.findByText(/已有用例第 3 版/)).toBeVisible();expect(screen.getByLabelText('评审说明')).toHaveValue('保留评审意见')})
it('preserves an execution draft when case-version checking loses access',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:403}));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行说明'),'未提交测试记录');await fireEvent.click(screen.getByRole('button',{name:'检查用例更新'}));expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('未提交测试记录');expect(screen.queryByLabelText('执行说明')).not.toBeInTheDocument()})
it('checks a newer case version without changing an in-progress test execution',async()=>{
 const latest={...item,version:3,steps:'新的测试步骤',expected:'新的预期'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/test-cases/r1')?ok(latest):ok([item])));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行说明'),'正在测试');await fireEvent.click(screen.getByRole('button',{name:'检查用例更新'}));expect(await screen.findByText(/已有用例第 3 版/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看用例第 3 版'}));expect(screen.getByText('新的测试步骤')).toBeVisible();expect(screen.getByLabelText('执行说明')).toHaveValue('正在测试');expect(screen.getByLabelText('执行说明').closest('.requirement-editor')).toHaveTextContent('登录校验 · 第 2 版')
})
it('updates a case requirement version only after the user reviews and selects it',async()=>{
 const pinned={...item,requirementId:'req1',requirementVersion:2},old={id:'req1',version:2,title:'原需求',description:'原范围'},latest={id:'req1',version:3,title:'新需求',description:'新增范围'};let saved:Record<string,unknown>|null=null;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='PUT'){saved=JSON.parse(String(init.body));return ok({...pinned,version:3,requirementVersion:3})}if(url.endsWith('/requirements/req1/versions/2'))return ok(old);if(url.includes('/requirements/req1/versions/page'))return ok({items:[latest]});return ok([pinned])}));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,requirementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}));await fireEvent.update(screen.getByLabelText('测试步骤'),'更新测试步骤');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await screen.findByText('原范围');await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await screen.findByText('已有第 3 版，请核对测试范围。');expect(screen.queryByRole('button',{name:'使用需求第 3 版'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'查看第 3 版'}));await fireEvent.click(screen.getByRole('button',{name:'使用需求第 3 版'}));expect(screen.getByText(/新需求 · 第 3 版/)).toBeVisible();expect(screen.getByLabelText('测试步骤')).toHaveValue('更新测试步骤');expect(saved).toBeNull();await fireEvent.click(screen.getByRole('button',{name:'保存用例'}));await waitFor(()=>expect(saved).toMatchObject({expectedVersion:2,requirementId:'req1',requirementVersion:3,steps:'更新测试步骤'}))
})
it('preserves edited case text when requirement preview permission is revoked',async()=>{
 const pinned={...item,requirementId:'req1',requirementVersion:2};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([pinned])).mockResolvedValueOnce({ok:false,status:403}));render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,requirementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}));await fireEvent.update(screen.getByLabelText('测试步骤'),'保留的步骤修改');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('保留的步骤修改');expect(screen.queryByLabelText('测试步骤')).not.toBeInTheDocument()
})
it('compares the linked requirement while editing without losing test case changes',async()=>{
 const pinned={...item,requirementId:'req1',requirementVersion:2};const fetcher=vi.fn(async(url:string)=>url.endsWith('/requirements/req1/versions/2')?ok({id:'req1',version:2,title:'原需求',description:'原范围'}):url.includes('/requirements/req1/versions/page')?ok({items:[{id:'req1',version:3,title:'新需求',description:'新增范围'}]}):ok([pinned]));vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,requirementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}));await fireEvent.update(screen.getByLabelText('测试步骤'),'正在修改的步骤');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(await screen.findByText('原范围')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'查看第 3 版'}));expect(screen.getByText('新增范围')).toBeVisible();expect(screen.getByLabelText('测试步骤')).toHaveValue('正在修改的步骤')
})
it('ignores a delayed latest case after leaving the test workspace',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):url.endsWith('/test-cases/r1')?await delayed:ok([item]));vi.stubGlobal('fetch',fetcher);const view=render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看用例 登录校验'}));await fireEvent.click(screen.getByRole('button',{name:'编辑最新用例'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>call[0].endsWith('/test-cases/r1'))).toBe(true));await view.rerender({active:false});finish(ok({...item,version:3}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByLabelText('测试步骤')).not.toBeInTheDocument();expect(fetcher.mock.calls.filter(call=>call[0].endsWith('/my-permissions'))).toHaveLength(1)
})
it('edits the latest case from a linked historical detail after checking current permissions',async()=>{
 const latest={...item,version:3,steps:'最新步骤'},fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):url.endsWith('/test-cases/r1')?ok(latest):ok([item]));vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看用例 登录校验'}));await fireEvent.click(screen.getByRole('button',{name:'编辑最新用例'}));expect(await screen.findByLabelText('测试步骤')).toHaveValue('最新步骤');expect(screen.queryByLabelText('用例详情')).not.toBeInTheDocument();expect(fetcher.mock.calls.filter(call=>call[0].endsWith('/my-permissions'))).toHaveLength(2);await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(screen.getByLabelText('用例详情')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'关闭详情'}))
})
it('does not open editing when management permission has been revoked',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看用例 登录校验'}));await fireEvent.click(screen.getByRole('button',{name:'编辑最新用例'}));await waitFor(()=>expect(screen.queryByLabelText('用例详情')).not.toBeInTheDocument());expect(screen.queryByLabelText('测试步骤')).not.toBeInTheDocument();expect(fetcher.mock.calls.some(call=>call[0].endsWith('/test-cases/r1'))).toBe(false)
})
it('searches test cases by title and prevents exporting an unapplied filter',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockResolvedValueOnce(ok({items:[item],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true,caseFilterEnabled:true,exportEnabled:true}});await screen.findByRole('button',{name:'查看用例 登录校验'});await fireEvent.update(screen.getByLabelText('测试用例标题或编号筛选'),'登录');expect(screen.getByRole('button',{name:'导出用例'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await waitFor(()=>expect(fetcher.mock.calls[1]![0]).toContain('keyword='));await waitFor(()=>expect(screen.getByRole('button',{name:'导出用例'})).toBeEnabled())
})
it('filters the test case list by a chosen requirement',async()=>{
 const requirement={id:'r2',version:1,title:'账号注册',description:''};const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockResolvedValueOnce(ok({items:[requirement],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true,caseFilterEnabled:true,caseRequirementFilterEnabled:true,requirementEnabled:true}});await screen.findByRole('button',{name:'查看用例 登录校验'});await fireEvent.click(screen.getByRole('button',{name:'查找需求'}));await fireEvent.click(await screen.findByRole('button',{name:'按需求筛选 账号注册'}));await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await waitFor(()=>expect(fetcher.mock.calls[2]![0]).toContain('requirementId=r2'))
})
it('can narrow a requirement filter to its selected version',async()=>{
 const requirement={id:'r2',version:3,title:'账号注册',description:''};const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockResolvedValueOnce(ok({items:[requirement],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true,caseFilterEnabled:true,caseRequirementFilterEnabled:true,caseRequirementVersionFilterEnabled:true,requirementEnabled:true}});await screen.findByRole('button',{name:'查看用例 登录校验'});await fireEvent.click(screen.getByRole('button',{name:'查找需求'}));await fireEvent.click(await screen.findByRole('button',{name:'按需求筛选 账号注册'}));await fireEvent.click(screen.getByLabelText('仅所选需求版本'));await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await waitFor(()=>expect(fetcher.mock.calls[2]![0]).toContain('requirementVersion=3'))
})
it('does not open a linked test case after the originating page changes',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(delayed);vi.stubGlobal('fetch',fetcher)
 let child:{openCase:(id:string,version:number,current:()=>boolean)=>Promise<boolean>}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}))
 await screen.findByRole('button',{name:'查看用例 登录校验'});let current=true;const opening=child!.openCase('r1',2,()=>current);current=false;finish(ok(item))
 expect(await opening).toBe(false);expect(screen.queryByRole('dialog',{name:'登录校验'})).not.toBeInTheDocument()
})
it('rejects a linked test case response with a different version',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({...item,version:3})));let child:{openCase:(id:string,version:number)=>Promise<boolean>}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}))
 await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openCase('r1',2)).toBe(false);expect(screen.queryByRole('dialog',{name:'登录校验'})).not.toBeInTheDocument()
})
it('keeps an uncertain execution for retry when the success receipt is incomplete', async () => {
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let request:Record<string,unknown>|null=null;let attempt=0
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.endsWith('/r1/executions') && options?.method==='POST'){
   const body=JSON.parse(options.body as string);if(request)expect(body).toEqual(request);else request=body
   if(++attempt===1)return ok({})
   return ok({...body,caseId:'r1',actorIssuer:'issuer',actorSubject:'alice',executedAt:'2026-11-22T00:00:00'})
  }
  if(url.includes('/r1/executions/page'))return ok({items:[],nextCursor:null})
  return ok([item])
 });vi.stubGlobal('fetch',mock)
 const view=render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();expect(view.emitted('assignments-changed')).toBeUndefined();expect(sessionStorage.length).toBeGreaterThan(0)
 await fireEvent.click(screen.getByRole('button',{name:'重试记录'}));expect(await screen.findByText('执行结果已记录。')).toBeVisible();expect(attempt).toBe(2);expect(sessionStorage.length).toBe(0)
})
it('does not complete an assignment when its execution receipt refers to another case', async () => {
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let posted='';let attempt=0
 const mock=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.endsWith('/assignments/a1/execute')){if(posted)expect(init!.body).toBe(posted);else posted=init!.body as string;return ok({id:'a1',caseId:++attempt===1?'other':'r1',caseVersion:2,status:'COMPLETED',executionId:JSON.parse(posted).id,outcome:'PASS'})}
  if(url.endsWith('/assignments/mine/a1'))return ok({id:'a1',caseId:'r1',caseVersion:2,status:'PENDING'})
  if(url.endsWith('/r1/versions/2'))return ok(item)
  if(url.includes('/r1/executions/page'))return ok({items:[],nextCursor:null})
  return ok([item])
 });vi.stubGlobal('fetch',mock);let child:{openAssignment:(id:string)=>Promise<boolean>}|null=null
 const view=render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}))
 await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openAssignment('a1')).toBe(true)
 await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
 expect(await screen.findByText(/执行结果尚未确认/)).toBeVisible();expect(view.emitted('assignments-changed')).toBeUndefined()
 await fireEvent.click(screen.getByRole('button',{name:'重试记录'}));expect(await screen.findByText('执行结果已记录。')).toBeVisible();expect(attempt).toBe(2)
})
it('verifies the exact assigned execution before confirming a changed assignment receipt',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let sent:{id:string;result:string;notes:string}|null=null,reads=0,posts=0
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/assignments/a1/execute')){const body=JSON.parse(String(init?.body));if(sent)expect(body).toEqual(sent);else sent=body;posts++;return ok({id:'a1',caseId:'r1',caseVersion:2,status:'COMPLETED',executionId:'another-execution',outcome:'FAIL'})}if(url.endsWith('/assignments/mine/a1'))return ok({id:'a1',caseId:'r1',caseVersion:2,status:'PENDING'});if(url.endsWith('/r1/versions/2'))return ok(item);if(sent && url.endsWith(`/r1/executions/${sent.id}`)){reads++;return reads===1?{ok:false,status:409}:ok({id:sent.id,caseId:'r1',caseVersion:2,result:reads===2?'FAIL':sent.result,notes:sent.notes})}if(url.includes('/r1/executions/page'))return ok({items:[],nextCursor:null});return ok([item])});vi.stubGlobal('fetch',fetcher)
 let child:{openAssignment:(id:string)=>Promise<boolean>}|null=null;const view=render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openAssignment('a1')).toBe(true);await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));expect(await screen.findByText(/执行结果尚未确认/)).toBeVisible();expect(view.emitted('assignments-changed')).toBeUndefined();expect(sessionStorage.length).toBeGreaterThan(0);await waitFor(()=>expect(screen.getByRole('button',{name:'重试记录'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'重试记录'}));await waitFor(()=>expect(reads).toBe(2));expect(screen.getByText(/执行结果尚未确认/)).toBeVisible();expect(sessionStorage.length).toBeGreaterThan(0);await waitFor(()=>expect(screen.getByRole('button',{name:'重试记录'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'重试记录'}));expect(await screen.findByText('执行结果已记录。')).toBeVisible();expect(posts).toBe(3);expect(reads).toBe(3);expect(sessionStorage.length).toBe(0)
})
it('ignores a delayed execution response after the initiating view changes',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve}),fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockReturnValueOnce(delayed);vi.stubGlobal('fetch',fetcher);let component:{openExecution:(caseId:string,executionId:string,restore:boolean,current:()=>boolean)=>Promise<boolean>}|null=null;render(defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}}));await screen.findByRole('button',{name:'查看用例 登录校验'});let active=true;const result=component!.openExecution('r1','e1',true,()=>active);active=false;finish(ok({id:'e1',caseVersion:1,result:'FAIL',notes:'不应显示',actorSubject:'tester',executedAt:'2026-11-20'}));expect(await result).toBe(false);expect(fetcher).toHaveBeenCalledTimes(2);expect(screen.queryByText('不应显示')).not.toBeInTheDocument()
})
it('shows saving while a case creation request is in flight',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn((url:string,init?:RequestInit)=>url.endsWith('/test-cases') && init?.method==='POST'?pending:Promise.resolve(ok([item]))))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建用例'}));await fireEvent.update(screen.getByLabelText('用例标题'),'新用例');await fireEvent.update(screen.getByLabelText('测试步骤'),'步骤');await fireEvent.update(screen.getByLabelText('预期结果'),'结果');await fireEvent.click(screen.getByRole('button',{name:'保存用例'}))
 expect(screen.getByRole('button',{name:'正在保存…'})).toBeDisabled();expect(screen.queryByText('创建结果尚未确认，请重试同一请求。')).not.toBeInTheDocument()
 finish(ok(item));expect(await screen.findByText('用例已保存。')).toBeVisible()
})
it('restores an uncertain case creation with its original id and content',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let original='';let reload=false
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_TEST_CASES']);if(url.endsWith('/test-cases') && options?.method==='POST'){if(!reload){original=options.body as string;throw new Error('offline')}expect(options.body).toBe(original);return ok(item)}return ok([item])});vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}
 const first=render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建用例'}));await fireEvent.update(screen.getByLabelText('用例标题'),'待恢复用例');await fireEvent.update(screen.getByLabelText('测试步骤'),'验证步骤');await fireEvent.update(screen.getByLabelText('预期结果'),'正确结果');await fireEvent.click(screen.getByRole('button',{name:'保存用例'}));await screen.findByText('创建结果尚未确认，请重试同一请求。')
 first.unmount();reload=true;render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认用例'}));expect(await screen.findByLabelText('用例标题')).toHaveValue('待恢复用例');expect(screen.getByLabelText('用例标题')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试创建'}));expect(await screen.findByText('用例已保存。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('restores a pending test case for a local account after permission checks',async()=>{
 const token='a'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}));sessionStorage.setItem(`devflow:test-case-create-pending:${JSON.stringify([issuer,subject,'a','p'])}`,JSON.stringify({id:'12345678-1234-4234-8234-123456789abc',title:'本地待恢复用例',steps:'步骤',expected:'结果',requirementId:null,requirementVersion:null}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认用例'}));expect(await screen.findByLabelText('用例标题')).toHaveValue('本地待恢复用例')
})
it('does not reveal a saved case creation when project management permission is revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-case-create-pending:${JSON.stringify(['issuer','alice','a','p'])}`
 sessionStorage.setItem(key,JSON.stringify({id:'12345678-1234-4234-8234-123456789abc',title:'敏感标题',steps:'敏感步骤',expected:'结果',requirementId:null,requirementVersion:null}))
 const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认用例'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true));expect(screen.queryByDisplayValue('敏感标题')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('retains the original unknown case request after a later validation failure',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-case-create-pending:${JSON.stringify(['issuer','alice','a','p'])}`
 const saved={id:'12345678-1234-4234-8234-123456789abc',title:'待核对用例',steps:'步骤',expected:'结果',requirementId:null,requirementVersion:null};sessionStorage.setItem(key,JSON.stringify(saved))
 const mock=vi.fn(async(url:string,options?:RequestInit)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):options?.method==='POST'?{ok:false,status:400}:ok([item]));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认用例'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认用例'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建'}));await screen.findByRole('alert');expect(JSON.parse(sessionStorage.getItem(key)!)).toEqual(saved);expect(screen.getByRole('button',{name:'重试创建'})).toBeEnabled()
})
it('keeps an unresolved creation visible after editing another case',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-case-create-pending:${JSON.stringify(['issuer','alice','a','p'])}`
 const saved={id:'12345678-1234-4234-8234-123456789abc',title:'待核对用例',steps:'步骤',expected:'结果',requirementId:null,requirementVersion:null};sessionStorage.setItem(key,JSON.stringify(saved))
 vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>options?.method==='PUT'?ok(item):ok([item])))
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}));await fireEvent.update(screen.getByLabelText('用例标题'),'修改标题');await fireEvent.click(screen.getByRole('button',{name:'保存用例'}));await screen.findByText('用例已保存。');expect(screen.getByRole('button',{name:'恢复未确认用例'})).toBeVisible();expect(JSON.parse(sessionStorage.getItem(key)!)).toEqual(saved)
})
it.each([true,false])('restores an uncertain single review with batch capability %s',async(batchEnabled)=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let original='';let reload=false
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_TEST_CASES']);if(url.endsWith('/r1/reviews')){if(!reload){original=options!.body as string;throw new Error('offline')}expect(options!.body).toBe(original);return ok({})}if(url.endsWith('/versions/2'))return ok(item);if(url.endsWith('/reviews/page'))return ok({items:[],nextCursor:null});if(url.includes('/members/choices'))return ok({members:[{issuer:'iss',subject:'one'}],incomplete:false});return ok([item])});vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:batchEnabled}
 const first=render(TestManagement,{props});await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.click(await screen.findByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起评审'}));await screen.findByText('结果尚未确认，请重试同一请求。')
 first.unmount();reload=true;render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复单人评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复单人评审'}));expect(await screen.findByRole('button',{name:'重试发起评审'})).toBeEnabled();await fireEvent.click(screen.getByRole('button',{name:'重试发起评审'}));expect(await screen.findByText('评审已发起。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('rechecks permission before restoring a single review request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-review-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`
 sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,reviewers:[{issuer:'iss',subject:'one'}]}}))
 const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:false}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'恢复单人评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复单人评审'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true))
 expect(screen.queryByRole('button',{name:'重试发起评审'})).not.toBeInTheDocument();expect(mock.mock.calls.some(([url])=>url.endsWith('/versions/2'))).toBe(false);expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('shows progress while a test assignment is being submitted',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn((url:string,init?:RequestInit)=>init?.method==='POST'?pending:Promise.resolve(url.includes('/members')?ok({members:[{issuer:'issuer',subject:'one'}],incomplete:false}):ok([item]))))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（issuer）'}));await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}))
 expect(screen.getByRole('button',{name:'正在分派…'})).toBeDisabled();expect(screen.queryByText('分派结果尚未确认，请重试同一请求。')).not.toBeInTheDocument();finish(ok({}));expect(await screen.findByText('测试已分派。')).toBeVisible()
})
it('shows progress while a test execution is being submitted',async()=>{
 let finish!:(value:unknown)=>void;let sent:Record<string,unknown>={};const pending=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn((url:string,init?:RequestInit)=>{if(init?.method==='POST'){sent=JSON.parse(String(init.body));return pending}return Promise.resolve(url.endsWith('/executions/page')?ok({items:[],nextCursor:null}):ok([item]))}))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
 expect(screen.getByRole('button',{name:'正在记录…'})).toBeDisabled();expect(screen.queryByText('执行结果尚未确认，请重试同一请求。')).not.toBeInTheDocument();finish(ok({...sent,caseId:'r1'}));expect(await screen.findByText('执行结果已记录。')).toBeVisible()
})
it('restores an uncertain single-person assignment and retries its original request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let firstBody='';let reload=false
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_TEST_CASES'])
  if(url.endsWith('/members/choices?purpose=testing&query='))return ok({members:[{issuer:'iss',subject:'one'}],incomplete:false})
  if(url.endsWith('/r1/versions/2'))return ok(item)
  if(url.endsWith('/r1/assignments')){if(!reload){firstBody=options!.body as string;throw new Error('offline')}expect(options!.body).toBe(firstBody);return ok({})}
  return ok([item])
 });vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}
 const first=render(TestManagement,{props});await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（iss）'}));await fireEvent.update(screen.getByLabelText('测试截止日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}));await screen.findByText('分派结果尚未确认，请重试同一请求。')
 first.unmount();reload=true;render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复单人测试分派'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复单人测试分派'}));expect(await screen.findByLabelText('测试截止日期')).toHaveValue('2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'重试分派'}));expect(await screen.findByText('测试已分派。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('does not restore a single assignment after project management permission is revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-assignment-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`
 sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,assignees:[{issuer:'iss',subject:'one'}],dueDate:null}}))
 const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'恢复单人测试分派'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复单人测试分派'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true))
 expect(screen.queryByText('one ×')).not.toBeInTheDocument();expect(mock.mock.calls.some(([url])=>url.endsWith('/versions/2'))).toBe(false);expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('keeps the single assignment retry available when session storage is unavailable',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('quota')})
 try{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'one'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')))
 render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}))
 expect(await screen.findByText('浏览器无法保存分派批次，请保持当前页面并重试。')).toBeVisible();expect(screen.getByRole('button',{name:'重试分派'})).toBeEnabled()
 }finally{storage.mockRestore()}
})
it('shows the linked requirement number and opens its pinned version',async()=>{
 const linked={...item,requirementId:'req1',requirementVersion:3}
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>url.includes('/requirements/public-numbers')?ok({req1:12}):url.includes('/test-cases/public-numbers')?ok({r1:7}):url.includes('/public-number')?ok(7):ok([linked])))
 const view=render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true,requirementEnabled:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'查看用例 登录校验'}))
 const link=await screen.findByRole('button',{name:'查看关联需求 REQ-00012 第 3 版'})
 await fireEvent.click(link)
 expect(view.emitted('open-requirement')).toEqual([[{id:'req1',version:3,title:''}]])
})
it('shows the linked requirement without a navigation action when the requirement module is unavailable', async () => {
 const linked = { ...item, requirementId: 'req1', requirementVersion: 3 }
 vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([linked])))
 render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true, requirementEnabled: false } })
 await fireEvent.click(await screen.findByRole('button', { name: '查看用例 登录校验' }))
 expect(screen.getByLabelText('用例详情')).toHaveTextContent('req1 · 第 3 版')
 expect(screen.queryByRole('button', { name: /查看关联需求/ })).not.toBeInTheDocument()
})
it('opens the exact execution from a test plan and returns to the same plan',async()=>{
 const plan={id:'p1',title:'版本回归',status:'ACTIVE',version:2},row={id:'a1',caseId:'r1',caseVersion:1,title:'登录校验',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'e1'},run={id:'e1',caseVersion:1,result:'FAIL',notes:'校验失败',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'};const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'r1',caseVersion:1,title:'登录校验'}])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok(run)).mockResolvedValueOnce(ok({...item,version:1,title:'旧版登录'}));vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await screen.findByRole('button',{name:'测试计划'});await fireEvent.click(screen.getByRole('button',{name:'测试计划'}));await fireEvent.click(await screen.findByRole('button',{name:'打开计划 版本回归'}));await fireEvent.click(await screen.findByRole('button',{name:'查看计划执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试结果 登录校验 tester'}));expect(await screen.findByText('旧版登录 · 执行记录')).toBeVisible();expect(screen.getByText('校验失败')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'测试计划'}));expect(screen.getByText('版本回归 · 已发起')).toBeVisible();expect(screen.getByRole('button',{name:'查看测试结果 登录校验 tester'})).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(6)
})
it('clears retained plan details if access is denied while opening its execution',async()=>{
 const plan={id:'p1',title:'敏感计划',status:'ACTIVE',version:2},row={id:'a1',caseId:'r1',caseVersion:1,title:'登录校验',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'e1'};const fetcher=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'r1',caseVersion:1,title:'登录校验'}])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await screen.findByRole('button',{name:'测试计划'});await fireEvent.click(screen.getByRole('button',{name:'测试计划'}));await fireEvent.click(await screen.findByRole('button',{name:'打开计划 敏感计划'}));await fireEvent.click(await screen.findByRole('button',{name:'查看计划执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试结果 登录校验 tester'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'测试计划'}));expect(screen.queryByText('敏感计划 · 已发起')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'打开计划 敏感计划'})).not.toBeInTheDocument()
})
it('assigns one test case to multiple people with a safe batch retry',async()=>{const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({members:[{issuer:'issuer',subject:'one'},{issuer:'issuer',subject:'two'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（issuer）'}));await fireEvent.click(screen.getByRole('button',{name:'选择测试人员 two（issuer）'}));await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}));expect(await screen.findByText('分派结果尚未确认，请重试同一请求。')).toBeVisible();const first=JSON.parse(mock.mock.calls[2]![1].body as string);expect(mock.mock.calls[2]![0]).toContain('/assignments/batch');expect(first.assignees).toEqual([{issuer:'issuer',subject:'one'},{issuer:'issuer',subject:'two'}]);await fireEvent.click(screen.getByRole('button',{name:'重试分派'}));await screen.findByText('测试已分派。');expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toEqual(first)})
it('restores an unconfirmed assignment batch after reload with its original request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let firstBody='';let reload=false;
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_TEST_CASES']);if(url.endsWith('/assignments/batch')){if(!reload){firstBody=options!.body as string;throw new Error('offline')}expect(options!.body).toBe(firstBody);return ok([])}if(url.endsWith('/versions/2'))return ok(item);if(url.includes('/members/choices'))return ok({members:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],incomplete:false});return ok([item])});vi.stubGlobal('fetch',mock);
 const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true};const first=render(TestManagement,{props});await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择测试人员 two（iss）'}));await fireEvent.update(screen.getByLabelText('测试截止日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}));await screen.findByText('分派结果尚未确认，请重试同一请求。');first.unmount();reload=true;
 render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人测试分派'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人测试分派'}));expect(await screen.findByLabelText('测试截止日期')).toHaveValue('2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'重试分派'}));expect(await screen.findByText('测试已分派。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('isolates an assignment batch by identity and rechecks permissions before restoration',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.s`;const key=`devflow:test-assignment-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,assignees:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],dueDate:null}}));
 const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock);const view=render(TestManagement,{props:{accessToken:token('bob'),selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await screen.findByRole('button',{name:'刷新列表'});expect(screen.queryByRole('button',{name:'恢复多人测试分派'})).not.toBeInTheDocument();await view.rerender({accessToken:token('alice')});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人测试分派'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人测试分派'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true));expect(screen.queryByText('one ×')).not.toBeInTheDocument();expect(mock.mock.calls.some(([url])=>url.endsWith('/versions/2'))).toBe(false);expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('rejects restoring an assignment batch for a different case version',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-assignment-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,assignees:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],dueDate:null}}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):url.endsWith('/versions/2')?ok({...item,version:3}):ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人测试分派'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人测试分派'}));expect(await screen.findByText('用例版本已变化，请核对。')).toBeVisible();expect(screen.queryByRole('button',{name:'重试分派'})).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('keeps an assignment batch retry on the page when session storage is unavailable',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('quota')});try{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择测试人员 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}));expect(await screen.findByText('浏览器无法保存分派批次，请保持当前页面并重试。')).toBeVisible();expect(screen.getByRole('button',{name:'重试分派'})).toBeEnabled()}finally{storage.mockRestore()}
})
it('restores a pending execution after reload and retries the original request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(['VIEW','EXECUTE_TESTS'])).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok(['VIEW','EXECUTE_TESTS'])).mockImplementationOnce(async (url:string,init:RequestInit)=>executionReceipt(url,init)).mockResolvedValueOnce(ok([item]));vi.stubGlobal('fetch',mock)
 const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true};const first=render(TestManagement,{props});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL');await fireEvent.update(screen.getByLabelText('执行说明'),'重试');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await screen.findByText(/结果尚未确认/);const body=JSON.parse(mock.mock.calls[1]![1].body as string);first.unmount()
 render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));expect(await screen.findByLabelText('执行说明')).toHaveValue('重试');await fireEvent.click(screen.getByRole('button',{name:'重试记录'}));expect(await screen.findByText('执行结果已记录。')).toBeVisible();expect(JSON.parse(mock.mock.calls[6]![1].body as string)).toEqual(body)
})
it('keeps pending executions isolated between identities and projects',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.s`;const key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id:'11111111-1111-4111-8111-111111111111',caseVersion:2,result:'FAIL',notes:'仅本人'}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([item])))
 const view=render(TestManagement,{props:{accessToken:token('bob'),selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await screen.findByText('登录校验');expect(screen.queryByRole('button',{name:'恢复未确认执行'})).not.toBeInTheDocument();await view.rerender({accessToken:token('alice')});expect(await screen.findByRole('button',{name:'恢复未确认执行'})).toBeVisible();await view.rerender({selection:{tenant:'a',project:'other',name:'其他',permissions:['VIEW','EXECUTE_TESTS']}});expect(screen.queryByRole('button',{name:'恢复未确认执行'})).not.toBeInTheDocument()
})
it('checks current execution permissions before restoring a saved result',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`,key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id:'11111111-1111-4111-8111-111111111111',caseVersion:2,result:'FAIL',notes:'仅本人'}}));const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await waitFor(()=>expect(mock.mock.calls.some(call=>String(call[0]).endsWith('/my-permissions'))).toBe(true));expect(screen.queryByDisplayValue('仅本人')).not.toBeInTheDocument();expect(mock.mock.calls.some(call=>String(call[0]).includes('/versions/'))).toBe(false);expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('rechecks execution permission after loading the saved case version',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`,key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id:'11111111-1111-4111-8111-111111111111',caseVersion:2,result:'FAIL',notes:'不应展示'}}));let checks=0;const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(++checks===1?['VIEW','EXECUTE_TESTS']:['VIEW']):url.endsWith('/versions/2')?ok(item):ok([item]));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await waitFor(()=>expect(checks).toBe(2));expect(screen.queryByDisplayValue('不应展示')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('can defer a slow execution recovery without exposing a late response',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`,key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id:'11111111-1111-4111-8111-111111111111',caseVersion:2,result:'FAIL',notes:'保留内容'}}));let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?pending:ok([item]));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await fireEvent.click(await screen.findByRole('button',{name:'稍后核对执行'}));expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled();expect(sessionStorage.getItem(key)).not.toBeNull();finish(ok(['VIEW','EXECUTE_TESTS']));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByDisplayValue('保留内容')).not.toBeInTheDocument();expect(mock.mock.calls.some(call=>String(call[0]).includes('/versions/'))).toBe(false)
})
it('does not let a delayed recovery unlock a different identity execution',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.s`;const key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id:'11111111-1111-4111-8111-111111111111',caseVersion:2,result:'FAIL',notes:'私有内容'}}));let finishOld!:(v:unknown)=>void,finishNew!:(v:unknown)=>void,posted:RequestInit;const old=new Promise(resolve=>{finishOld=resolve}),pending=new Promise(resolve=>{finishNew=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/my-permissions')?old:init?.method==='POST'?(posted=init,pending):ok([item])));const view=render(TestManagement,{props:{accessToken:token('alice'),selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await view.rerender({accessToken:token('bob')});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));expect(screen.getByLabelText('执行结果')).toBeDisabled();finishOld(ok(['VIEW','EXECUTE_TESTS']));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByLabelText('执行结果')).toBeDisabled();expect(screen.queryByDisplayValue('私有内容')).not.toBeInTheDocument();finishNew(executionReceipt('',posted!));await waitFor(()=>expect(screen.queryByLabelText('执行结果')).not.toBeInTheDocument())
})
it('warns and retains the in-page retry when browser storage is unavailable',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('quota')});try{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));expect(await screen.findByText('浏览器无法保存恢复记录，请保持当前页面并重试。')).toBeVisible();expect(screen.getByRole('button',{name:'重试记录'})).toBeVisible()}finally{storage.mockRestore()}})
it('recovers a dispatched assignment using the original execution id',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({id:'a1',caseId:'r1',caseVersion:2,status:'PENDING'})).mockResolvedValueOnce(ok(item)).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(['VIEW','EXECUTE_TESTS'])).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok(['VIEW','EXECUTE_TESTS'])).mockImplementationOnce((_url:string,init:RequestInit)=>Promise.resolve(ok({id:'a1',caseId:'r1',caseVersion:2,status:'COMPLETED',executionId:JSON.parse(String(init.body)).id,outcome:'PASS'}))).mockResolvedValueOnce(ok([item]));vi.stubGlobal('fetch',mock);let child:{openAssignment:(id:string)=>Promise<boolean>}|null=null;const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true};const wrapper=defineComponent({setup(){return()=>h(TestManagement,{...props,ref:(v:unknown)=>{child=v as typeof child}})}});const first=render(wrapper);await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openAssignment('a1')).toBe(true);await fireEvent.update(await screen.findByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await screen.findByText(/结果尚未确认/);const original=JSON.parse(mock.mock.calls[3]![1].body as string);first.unmount();render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await fireEvent.click(await screen.findByRole('button',{name:'重试记录'}));await screen.findByText('执行结果已记录。');expect(mock.mock.calls[8]![0]).toContain('/assignments/a1/execute');expect(JSON.parse(mock.mock.calls[8]![1].body as string)).toEqual(original)})
it('does not start a rerun when execution permission has been revoked',async()=>{const historical={...item,version:1};const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):url.endsWith('/r1/executions/e1')?ok({id:'e1',caseVersion:1,result:'FAIL',notes:'失败'}):url.endsWith('/r1/versions/1')?ok(historical):ok([item]));vi.stubGlobal('fetch',mock);let component:{openExecution:(caseId:string,executionId:string)=>Promise<boolean>}|null=null;render(defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await component!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true));await waitFor(()=>expect(screen.queryByLabelText('执行结果')).not.toBeInTheDocument());expect(mock.mock.calls.filter(([url])=>url.endsWith('/r1/versions/1'))).toHaveLength(1)})
it('can rerun a linked failure using its exact historical version after permission checks',async()=>{const historical={...item,version:1,title:'旧版登录校验',steps:'原始步骤',expected:'原始预期'};const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(url.endsWith('/r1/executions/e1'))return ok({id:'e1',caseVersion:1,result:'FAIL',notes:'登录失败',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'});if(url.endsWith('/r1/versions/1'))return ok(historical);if(url.endsWith('/r1/executions')&&init?.method==='POST'){const body=JSON.parse(String(init.body));return ok({...body,caseId:'r1'})}return ok([item])});vi.stubGlobal('fetch',mock);let component:{openExecution:(caseId:string,executionId:string)=>Promise<boolean>}|null=null;render(defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await component!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));expect(await screen.findByText('步骤：原始步骤')).toBeVisible();await fireEvent.update(screen.getByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await waitFor(()=>expect(mock.mock.calls.some(([url,init])=>url.endsWith('/r1/executions')&&init?.method==='POST'&&JSON.parse(String(init.body)).caseVersion===1)).toBe(true));expect(mock.mock.calls.filter(([url])=>url.endsWith('/my-permissions'))).toHaveLength(2)})
it('opens the exact linked execution using its recorded case version',async()=>{const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({id:'e1',caseVersion:1,result:'FAIL',notes:'登录失败',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'})).mockResolvedValueOnce(ok({...item,version:1,title:'旧版登录校验'}));vi.stubGlobal('fetch',mock);let component:{openExecution:(caseId:string,executionId:string)=>Promise<boolean>}|null=null;const wrapper=defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}});render(wrapper);await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await component!.openExecution('r1','e1')).toBe(true);expect(await screen.findByText('旧版登录校验 · 执行记录')).toBeVisible();expect(screen.getByText('登录失败')).toBeVisible();expect(mock.mock.calls[1]![0]).toContain('/r1/executions/e1');expect(mock.mock.calls[2]![0]).toContain('/r1/versions/1')})
it('closes an evidence preview when leaving the test workspace',async()=>{const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[{id:'e1',caseVersion:2,result:'PASS',notes:'',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'a',filename:'说明.txt',length:5,uploaderIssuer:'iss',uploaderSubject:'u',createdAt:'2026-11-22',canDelete:false}],nextCursor:null})).mockResolvedValueOnce({ok:true,status:200,blob:async()=>new Blob(['预览内容'])});vi.stubGlobal('fetch',mock);const view=render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,evidenceEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看执行 e1 的附件'}));await fireEvent.click(await screen.findByRole('button',{name:'预览附件 说明.txt'}));await screen.findByText('预览内容');await view.rerender({active:false});expect(screen.queryByRole('dialog',{name:'预览 说明.txt'})).not.toBeInTheDocument()})
it('keeps an unfinished evidence upload open when switching context',async()=>{const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[{id:'e1',caseVersion:2,result:'PASS',notes:'',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,evidenceEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看执行 e1 的附件'}));await screen.findByText('暂无附件。');await fireEvent.change(screen.getByLabelText('选择附件'),{target:{files:[new File(['hello'],'notes.txt',{type:'text/plain'})]}});expect(screen.getByRole('button',{name:'关闭附件'})).toBeDisabled();expect(screen.getByRole('button',{name:'刷新列表'})).toBeDisabled()})
it('shows cases and records a real execution with idempotent retry', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (url:string,init:RequestInit)=>executionReceipt(url,init)).mockResolvedValueOnce(ok({items:[],nextCursor:null}))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  await fireEvent.update(screen.getByLabelText('执行结果'), 'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'), '页面无提示')
  await fireEvent.click(screen.getByRole('button', { name: '记录执行' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '重试记录' })).toBeEnabled())
  expect(screen.getByText(/结果尚未确认/)).toBeVisible()
  const original = JSON.parse(mock.mock.calls[1]![1].body as string)
  await fireEvent.click(screen.getByRole('button', { name: '重试记录' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(4))
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toEqual(original)
  expect(original).toMatchObject({ caseVersion: 2, result: 'FAIL', notes: '页面无提示' })
})
it('hides modification and execution for a read-only member', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([item])))
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true } })
  await screen.findByText('登录校验')
  expect(screen.queryByRole('button', { name: '新建用例' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '执行 登录校验' })).not.toBeInTheDocument()
})
it('opens a read-only case with its steps and expected result', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([item])))
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看用例 登录校验' }))
  expect(screen.getByText('输入错误密码')).toBeVisible()
  expect(screen.getByText('提示错误')).toBeVisible()
})
it('clears project contents and preserves only newly entered test notes on access denial', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ ok: false, status: 403 })
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  await fireEvent.update(screen.getByLabelText('执行结果'), 'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'), '我的观察')
  await fireEvent.click(screen.getByRole('button', { name: '记录执行' }))
  const draft = (await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value
  expect(draft).toContain('我的观察')
  expect(draft).toContain(JSON.parse(mock.mock.calls[1]![1].body as string).id)
  expect(screen.queryByText('输入错误密码')).not.toBeInTheDocument()
  expect(screen.queryByText('登录校验')).not.toBeInTheDocument()
})
it('allows a user to sign in again after an expired session without losing entered test notes', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ ok: false, status: 401 })
  vi.stubGlobal('fetch', mock)
  const view = render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  await fireEvent.update(screen.getByLabelText('执行结果'), 'PASS')
  await fireEvent.update(screen.getByLabelText('执行说明'), '测试说明')
  await fireEvent.click(screen.getByRole('button', { name: '记录执行' }))
  expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('测试说明')
  await fireEvent.click(screen.getByRole('button', { name: '重新登录' }))
  expect(view.emitted('login-requested')).toHaveLength(1)
})
it('requires an explicit execution outcome instead of defaulting to pass', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([item])))
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  expect(screen.getByLabelText('执行结果')).toHaveValue('')
  expect(screen.getByRole('button', { name: '记录执行' })).toBeDisabled()
})
it('selects an authorized requirement and pins its version for a new test case', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok([{ id: 'req1', version: 4, title: '身份核验' }])).mockResolvedValueOnce(ok({ id: 'new', version: 1 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'MANAGE_TEST_CASES'] }, active: true, requirementEnabled: true } })
  await waitFor(() => expect(screen.getByRole('button', { name: '新建用例' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '新建用例' }))
  await fireEvent.update(screen.getByLabelText('用例标题'), '身份验证')
  await fireEvent.update(screen.getByLabelText('测试步骤'), '输入凭据')
  await fireEvent.update(screen.getByLabelText('预期结果'), '正常登录')
  await fireEvent.click(screen.getByRole('button', { name: '选择需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联身份核验 第 4 版' }))
  await fireEvent.click(screen.getByRole('button', { name: '保存用例' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(4))
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({ requirementId: 'req1', requirementVersion: 4 })
})
it('opens the historical case version used for a recorded execution', async () => {
  const old = { ...item, version: 1, steps: '旧版步骤', expected: '旧版预期' }
  const execution = { id: 'e1', caseVersion: 1, result: 'PASS', notes: '通过', actorSubject: '测试', actorIssuer: 'issuer', executedAt: '2026-11-20T00:00:00' }
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[execution],nextCursor:null})).mockResolvedValueOnce(ok(old))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行记录 登录校验' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看执行用例第 1 版' }))
  expect(await screen.findByText('旧版步骤')).toBeVisible()
  expect(String(mock.mock.calls[2]![0])).toContain('/test-cases/r1/versions/1')
})
it('keeps an unsaved execution draft for copying when the session expires externally', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([item])))
  const view = render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  await fireEvent.update(screen.getByLabelText('执行结果'), 'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'), '需要保留')
  await view.rerender({ accessToken: '' })
  expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('需要保留')
  expect(screen.queryByText('登录校验')).not.toBeInTheDocument()
  await view.rerender({ accessToken: 'other-token' })
  expect(screen.queryByDisplayValue(/需要保留/)).not.toBeInTheDocument()
})
it('loads the new identity after an earlier case list request completes late', async () => {
  let finish!: (value: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  const mock = vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok([{ ...item, id: 'new', title: '新账号用例' }]))
  vi.stubGlobal('fetch', mock)
  const view = render(TestManagement, { props: { accessToken: 'old', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true } })
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(1))
  await view.rerender({ accessToken: 'new' })
  finish(ok([{ ...item, title: '旧账号用例' }]))
  expect(await screen.findByRole('button', { name: '查看用例 新账号用例' })).toBeVisible()
  expect(screen.queryByText('旧账号用例')).not.toBeInTheDocument()
})
it('assigns a pinned case version to a project member with execution permission', async () => {
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({members:[{issuer:'issuer',subject:'tester'}],incomplete:false})).mockResolvedValueOnce(ok({id:'a1',status:'PENDING'}))
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 tester（issuer）'}))
  await fireEvent.update(screen.getByLabelText('测试截止日期'),'2026-11-25')
  await fireEvent.click(screen.getByRole('button',{name:'确认分派测试'}))
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(3))
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({caseVersion:2,assigneeIssuer:'issuer',assigneeSubject:'tester',dueDate:'2026-11-25'})
})
it('opens an assigned historical version and records its result against the assignment', async () => {
  const old={...item,version:1,steps:'历史测试步骤'}
  const assignment={id:'a1',caseId:item.id,caseVersion:1,title:item.title,status:'PENDING',planId:'plan1',planTitle:'登录回归'}
  const mock=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(assignment)).mockResolvedValueOnce(ok(old)).mockImplementationOnce((_url:string,init:RequestInit)=>Promise.resolve(ok({...assignment,status:'COMPLETED',executionId:JSON.parse(String(init.body)).id,outcome:'FAIL'}))).mockResolvedValueOnce(ok({items:[],nextCursor:null}))
  vi.stubGlobal('fetch',mock)
  let component: {openAssignment:(id:string)=>Promise<boolean>} | null = null
  const wrapper=defineComponent({setup(){return ()=>h(TestManagement,{ref:(value:unknown)=>{component=value as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}})
  render(wrapper)
  await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled())
  expect(await component!.openAssignment('a1')).toBe(true)
  expect(await screen.findByText(/历史测试步骤/)).toBeVisible()
  expect(screen.getByText('测试计划：登录回归')).toBeVisible()
  await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'),'测试失败')
  await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5))
  expect(String(mock.mock.calls[3]![0])).toContain('/assignments/a1/execute')
  expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({result:'FAIL',notes:'测试失败'})
})
it.each([401,403])('clears the parent case cache and preserves a plan draft when member lookup returns %s',async status=>{
 const id='11111111-1111-4111-8111-111111111111',plan={id:'p1',title:'敏感计划',status:'ACTIVE',version:2},row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id,status:'PENDING'};let deny!:(value:unknown)=>void,requested=false;const pending=new Promise(resolve=>{deny=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/test-cases'))return ok([item]);if(url.endsWith('/plans/page'))return ok({items:[plan],nextCursor:null});if(url.endsWith('/plans/p1/cases'))return ok([]);if(url.endsWith('/plans/p1/assignments/page'))return ok({items:[row],nextCursor:null});if(url.endsWith('/members/local-names')){requested=true;return pending}throw Error(url)}))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,planAssignmentCancelEnabled:true}});await screen.findByRole('button',{name:'分派记录 登录校验'});await fireEvent.click(screen.getByRole('button',{name:'测试计划'}));await fireEvent.click(await screen.findByRole('button',{name:'打开计划 敏感计划'}));await fireEvent.click(await screen.findByRole('button',{name:'查看计划执行'}));await waitFor(()=>expect(requested).toBe(true));await fireEvent.click(await screen.findByRole('button',{name:'取消测试待办 登录校验 成员名称加载中'}));await fireEvent.update(screen.getByLabelText('取消测试待办原因'),'尚未提交的原因');deny({ok:false,status});expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('尚未提交的原因');expect(screen.queryByRole('button',{name:'打开计划 敏感计划'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'测试用例'}));expect(screen.queryByRole('button',{name:'分派记录 登录校验'})).not.toBeInTheDocument()
})
it('lets the manager inspect pending and completed assignments', async () => {
  const rows=[{id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:'tester',assigneeIssuer:'issuer',dueDate:null,status:'COMPLETED',outcome:'FAIL'},{id:'a2',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:'another',assigneeIssuer:'issuer',dueDate:null,status:'PENDING',outcome:'BLOCKED'}]
  vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:rows,nextCursor:null})))
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}))
  expect(await screen.findByText(/tester/)).toBeVisible()
  expect(screen.getByText(/已完成 · 失败/)).toBeVisible()
  expect(screen.getByText(/待执行 · 阻塞/)).toBeVisible()
})
it('shows local member names in assignment and adjustment records',async()=>{
 const issuer='https://devflow.local.invalid',assignee='11111111-1111-4111-8111-111111111111',operator='22222222-2222-4222-8222-222222222222';const rows=[{id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:assignee,assigneeIssuer:issuer,dueDate:null,status:'CANCELLED'}]
 vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/test-cases'))return ok([item]);if(url.endsWith('/r1/assignments/page'))return ok({items:rows,nextCursor:null});if(url.endsWith('/r1/assignments/a1/transitions'))return ok([{action:'CANCEL',actorIssuer:issuer,actorSubject:operator,reason:'计划变更',createdAt:'2026-12-13'}]);if(url.endsWith('/members/local-names')){const ids=JSON.parse(String(options?.body)).ids as string[];return ok(Object.fromEntries(ids.map(id=>[id,id===assignee?'张测试':'李经理'])))}throw Error(url)}))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 张测试 的调整记录'}));expect(await screen.findByText(/李经理.*计划变更/)).toBeVisible();expect(screen.queryByText(new RegExp(assignee))).toBeNull();expect(screen.queryByText(new RegExp(operator))).toBeNull()
})
it('retries unavailable member names without closing assignment records',async()=>{
 const id='11111111-1111-4111-8111-111111111111',row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:id,assigneeIssuer:'https://devflow.local.invalid',dueDate:null,status:'PENDING'};let calls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/test-cases'))return ok([item]);if(url.endsWith('/assignments/page'))return ok({items:[row],nextCursor:null});if(url.endsWith('/members/local-names')){if(++calls===1)throw Error('offline');return ok({[id]:'张测试'})}throw Error(url)}))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'重试成员名称'}));expect(await screen.findByRole('button',{name:'取消 张测试 的测试待办'})).toBeVisible()
})
it('does not expose an internal identifier if an old assignment lacks its issuer',async()=>{
 const id='11111111-1111-4111-8111-111111111111',row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:id,dueDate:null,status:'PENDING'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/test-cases')?ok([item]):ok({items:[row],nextCursor:null})))
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}));expect(await screen.findByRole('button',{name:'取消 成员不可用 的测试待办'})).toBeVisible();expect(screen.queryByText(new RegExp(id))).toBeNull()
})
it('removes assignment records when member-name lookup loses project access',async()=>{
 const id='11111111-1111-4111-8111-111111111111',row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:id,assigneeIssuer:'https://devflow.local.invalid',dueDate:null,status:'PENDING'}
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/test-cases')?ok([item]):url.endsWith('/assignments/page')?ok({items:[row],nextCursor:null}):{ok:false,status:403});vi.stubGlobal('fetch',fetcher)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/members/local-names'))).toBe(true));await waitFor(()=>expect(screen.queryByLabelText('测试分派记录')).not.toBeInTheDocument());expect(screen.queryByText(new RegExp(id))).toBeNull()
})
it('clears manager assignment records if project permission is revoked', async () => {
  const rows=[{id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeSubject:'秘密人员',assigneeIssuer:'issuer',dueDate:null,status:'PENDING'}]
  vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:rows,nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}))
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}))
  expect(await screen.findByText(/秘密人员/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'分派测试 登录校验'}))
  await screen.findByRole('alert')
  expect(screen.queryByText(/秘密人员/)).not.toBeInTheDocument()
})

it('loads additional test cases without hiding records beyond the first page', async () => {
  const first = Array.from({ length: 100 }, (_, i) => ({ ...item, id: `case-${i}`, title: `用例${i}` }))
  const mock = vi.fn().mockResolvedValueOnce(ok(first)).mockResolvedValueOnce(ok({ items: [{ ...item, id: 'case-more', title: '后续用例' }], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多用例' }))
  expect(await screen.findByRole('button', { name: '查看用例 后续用例' })).toBeVisible()
  expect(String(mock.mock.calls[1]![0])).toContain('after=case-99')
})
it('pages authorized requirements and pins the selected version', async () => {
  const first = Array.from({ length: 100 }, (_, i) => ({ id: `req-${i}`, version: 1, title: `需求${i}` }))
  const mock = vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(first)).mockResolvedValueOnce(ok({ items: [{ id: 'req-more', version: 3, title: '目标需求' }], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'MANAGE_TEST_CASES'] }, active: true, requirementEnabled: true } })
  await waitFor(() => expect(screen.getByRole('button', { name: '新建用例' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '新建用例' }))
  await fireEvent.click(screen.getByRole('button', { name: '选择需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '加载更多需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联目标需求 第 3 版' }))
  expect(screen.getByText(/目标需求 · 第 3 版/)).toBeVisible()
  expect(String(mock.mock.calls[2]![0])).toContain('after=req-99')
})

it('searches requirements by title and clears project data on denied pagination', async () => {
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok([{ id:'req-a',version:1,title:'需求A' }])).mockResolvedValueOnce(ok({items:[{id:'req-b',version:2,title:'搜索目标'}],nextCursor:'next'})).mockResolvedValueOnce({ok:false,status:403})
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,requirementEnabled:true}})
  await waitFor(()=>expect(screen.getByRole('button',{name:'新建用例'})).toBeEnabled())
  await fireEvent.click(screen.getByRole('button',{name:'新建用例'}))
  await fireEvent.update(screen.getByLabelText('用例标题'),'草稿')
  await fireEvent.click(screen.getByRole('button',{name:'选择需求'}))
  await fireEvent.update(await screen.findByLabelText('搜索需求'),'目标')
  await fireEvent.click(screen.getByRole('button',{name:'搜索'}))
  expect(await screen.findByRole('button',{name:'关联搜索目标 第 2 版'})).toBeVisible()
  expect(decodeURIComponent(String(mock.mock.calls[2]![0]))).toContain('keyword=目标')
  await fireEvent.click(screen.getByRole('button',{name:'加载更多需求'}))
  expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('草稿')
  expect(screen.queryByText('登录校验')).not.toBeInTheDocument()
  expect(screen.queryByText('搜索目标')).not.toBeInTheDocument()
})

it('loads further execution and assignment history pages', async () => {
  const run={id:'run1',caseVersion:1,result:'PASS',notes:'第一页',actorSubject:'tester',actorIssuer:'issuer',executedAt:'2026-11-20T00:00:00'}
  const row={id:'a1',caseId:'r1',caseVersion:1,title:'登录校验',assigneeIssuer:'issuer',assigneeSubject:'tester',dueDate:null,status:'PENDING'}
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[run],nextCursor:'runs-next'})).mockResolvedValueOnce(ok({items:[{...run,id:'run2',notes:'第二页'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[row],nextCursor:'assign-next'})).mockResolvedValueOnce(ok({items:[{...row,id:'a2',assigneeSubject:'other'}],nextCursor:null}))
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录校验'}))
  await fireEvent.click(await screen.findByRole('button',{name:'加载更多执行记录'}))
  expect(await screen.findByText('第二页')).toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'分派记录 登录校验'}))
  await fireEvent.click(await screen.findByRole('button',{name:'加载更多分派记录'}))
  expect(await screen.findByText(/other/)).toBeVisible()
})

it('cancels a pending assignment with a reason and refreshes history', async () => {
  const row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeIssuer:'issuer',assigneeSubject:'tester',dueDate:null,status:'PENDING'}
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({...row,status:'CANCELLED'})).mockResolvedValueOnce(ok({items:[{...row,status:'CANCELLED'}],nextCursor:null}))
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}))
  await fireEvent.click(await screen.findByRole('button',{name:'取消 tester 的测试待办'}))
  await fireEvent.update(screen.getByLabelText('调整原因'),'计划变更')
  await fireEvent.click(screen.getByRole('button',{name:'确认取消待办'}))
  expect(await screen.findByText(/已取消/)).toBeVisible()
  expect(String(mock.mock.calls[2]![0])).toContain('/assignments/a1/cancel')
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({reason:'计划变更'})
})

it('reassigns a pending test with an idempotent retry and shows its audit reason', async () => {
  const row={id:'a1',caseId:'r1',caseVersion:2,title:'登录校验',assigneeIssuer:'issuer',assigneeSubject:'tester',dueDate:null,status:'PENDING'}
  const changed={...row,status:'CANCELLED'}
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'issuer',subject:'next'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...row,id:'a2',assigneeSubject:'next'})).mockResolvedValueOnce(ok({items:[changed],nextCursor:null})).mockResolvedValueOnce(ok([{action:'REASSIGN',actorSubject:'manager',actorIssuer:'issuer',reason:'人员交接',createdAt:'2026-11-20'}]))
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'分派记录 登录校验'}))
  await fireEvent.click(await screen.findByRole('button',{name:'重新分派 tester 的测试待办'}))
  await fireEvent.update(screen.getByLabelText('搜索接手人员'),'next')
  await fireEvent.click(screen.getByRole('button',{name:'搜索接手人员'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择接手人员 next（issuer）'}))
  await fireEvent.update(screen.getByLabelText('调整原因'),'人员交接')
  await fireEvent.click(screen.getByRole('button',{name:'确认重新分派'}))
  expect(await screen.findByText(/操作结果尚未确认/)).toBeVisible()
  const body=JSON.parse(mock.mock.calls[3]![1].body as string)
  await fireEvent.click(screen.getByRole('button',{name:'重试提交'}))
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(6))
  expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(body)
  expect(body).toMatchObject({assigneeSubject:'next',reason:'人员交接'})
  await fireEvent.click(await screen.findByRole('button',{name:'查看 tester 的调整记录'}))
  expect(await screen.findByText(/人员交接/)).toBeVisible()
})

it('keeps a conflicting edit and lets the user compare and explicitly continue on the latest version', async () => {
  const latest={...item,version:3,title:'他人修改标题',steps:'他人修改步骤'}
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok(latest)).mockResolvedValueOnce(ok({...latest,version:4,title:'我的标题'})).mockResolvedValueOnce(ok([{...latest,version:4,title:'我的标题'}]))
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}))
  await fireEvent.update(screen.getByLabelText('用例标题'),'我的标题')
  await fireEvent.click(screen.getByRole('button',{name:'保存用例'}))
  await fireEvent.click(await screen.findByRole('button',{name:'查看最新版本'}))
  expect(await screen.findByText(/步骤：他人修改步骤/)).toBeVisible()
  expect(screen.getByLabelText('用例标题')).toHaveValue('我的标题')
  await fireEvent.click(screen.getByRole('button',{name:'基于最新版本继续编辑'}))
  expect(screen.getByLabelText('测试步骤')).toHaveValue('他人修改步骤')
  await fireEvent.click(screen.getByRole('button',{name:'保存用例'}))
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5))
  expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({expectedVersion:3,title:'我的标题'})
})

it('retains only the user draft when access is revoked while fetching a conflict', async () => {
  const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce({ok:false,status:403})
  vi.stubGlobal('fetch',mock)
  render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'编辑 登录校验'}))
  await fireEvent.update(screen.getByLabelText('用例标题'),'我的草稿')
  await fireEvent.click(screen.getByRole('button',{name:'保存用例'}))
  await fireEvent.click(await screen.findByRole('button',{name:'查看最新版本'}))
  expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('我的草稿')
  expect(screen.queryByText('登录校验')).not.toBeInTheDocument()
  expect(screen.queryByText('输入错误密码')).not.toBeInTheDocument()
})

it('opens test plans within project testing without leaving the product workflow', async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'测试计划'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'测试计划'}))
 expect(await screen.findByRole('button',{name:'新建测试计划'})).toBeVisible();expect(screen.getByRole('button',{name:'测试计划'})).toHaveAttribute('aria-current','page');expect(String(mock.mock.calls[1]![0])).toContain('/test-cases/plans/page')
})

it('requests a review of a specific test case version', async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'reviewer'}],incomplete:false})).mockResolvedValueOnce(ok({id:'review',status:'PENDING'})).mockResolvedValueOnce(ok({items:[{id:'review',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'reviewer',status:'PENDING'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.update(screen.getByLabelText('搜索评审人'),'reviewer');await fireEvent.click(screen.getByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 reviewer（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起评审'}))
 expect(await screen.findByText(/评审已发起/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({caseVersion:2,reviewerSubject:'reviewer'})
})
it('explains review conflicts and keeps the selected reviewers editable',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],incomplete:false})).mockResolvedValueOnce({ok:false,status:409,json:async()=>({})}).mockResolvedValueOnce(ok({items:[{id:'existing',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'one',status:'PENDING'}],nextCursor:null}));
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:true}});
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.click(await screen.findByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择评审人 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起评审'}));
 expect(await screen.findByText('评审可能已存在或状态已变化，请核对评审记录和用例版本后重试。')).toBeVisible();
 expect(screen.getByRole('button',{name:'移除评审人 one（iss）'})).toBeEnabled();expect(screen.getByRole('button',{name:'移除评审人 two（iss）'})).toBeEnabled();expect(screen.queryByText('结果尚未确认，请重试同一请求。')).not.toBeInTheDocument();
 await fireEvent.click(screen.getByRole('button',{name:'刷新评审记录'}));expect(await screen.findByRole('button',{name:'取消 one 的评审'})).toBeDisabled();expect(screen.getByRole('button',{name:'移除评审人 one（iss）'})).toBeEnabled();
 await fireEvent.click(screen.getByRole('button',{name:'移除评审人 one（iss）'}));expect(screen.getByRole('button',{name:'确认发起评审'})).toBeEnabled();
})
it('requests a review from multiple people with one safe batch retry',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.click(await screen.findByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择评审人 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起评审'}));expect(await screen.findByText('结果尚未确认，请重试同一请求。')).toBeVisible();const body=JSON.parse(mock.mock.calls[3]![1].body as string);expect(mock.mock.calls[3]![0]).toContain('/reviews/batch');expect(body.reviewers).toEqual([{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}]);await fireEvent.click(screen.getByRole('button',{name:'重试发起评审'}));expect(await screen.findByText('评审已发起。')).toBeVisible();expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(body)
})
it('restores a review batch after reload using the same request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const ok=(value:unknown)=>({ok:true,status:200,json:async()=>({success:true,result:value})});let original='';let reload=false;const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_TEST_CASES']);if(url.endsWith('/reviews/batch')){if(!reload){original=options!.body as string;throw new Error('offline')}expect(options!.body).toBe(original);return ok([])}if(url.endsWith('/versions/2'))return ok(item);if(url.endsWith('/reviews/page'))return ok({items:[],nextCursor:null});if(url.includes('/members/choices'))return ok({members:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}],incomplete:false});return ok([item])});vi.stubGlobal('fetch',mock);const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:true};const first=render(TestManagement,{props});await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.click(await screen.findByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择评审人 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起评审'}));await screen.findByText('结果尚未确认，请重试同一请求。');first.unmount();reload=true;render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人评审'}));expect(await screen.findByRole('button',{name:'重试发起评审'})).toBeEnabled();await fireEvent.click(screen.getByRole('button',{name:'重试发起评审'}));expect(await screen.findByText('评审已发起。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('isolates a saved review batch and rechecks current project permissions before revealing it',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.s`;const key=`devflow:test-review-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,reviewers:[{issuer:'iss',subject:'secret-one'},{issuer:'iss',subject:'secret-two'}]}}));const mock=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok([item]));vi.stubGlobal('fetch',mock);const view=render(TestManagement,{props:{accessToken:token('bob'),selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:true}});await screen.findByRole('button',{name:'刷新列表'});expect(screen.queryByRole('button',{name:'恢复多人评审'})).not.toBeInTheDocument();await view.rerender({accessToken:token('alice')});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人评审'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true));expect(screen.queryByText('secret-one ×')).not.toBeInTheDocument();expect(mock.mock.calls.some(([url])=>url.endsWith('/versions/2'))).toBe(false);expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('does not restore a batch against a different case version',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-review-batch-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',request:{requestId:'12345678-1234-4234-8234-123456789abc',caseVersion:2,reviewers:[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}]}}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):url.endsWith('/versions/2')?ok({...item,version:3}):ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true,reviewBatchEnabled:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复多人评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复多人评审'}));expect(await screen.findByText('用例版本已变化，请核对。')).toBeVisible();expect(screen.queryByRole('button',{name:'重试发起评审'})).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('opens a personal review against its pinned version and records a conclusion', async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'}
 const old={...item,version:1,steps:'旧版步骤'}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(old)).mockResolvedValueOnce(ok({...review,status:'COMPLETED',decision:'CHANGES_REQUESTED',notes:'补充异常场景'}))
 vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null
 const wrapper=defineComponent({setup(){return ()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}});render(wrapper)
 await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());expect(await component!.openReview('review1')).toBe(true)
 expect(await screen.findByText(/旧版步骤/)).toBeVisible();await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'补充异常场景');await fireEvent.click(screen.getByRole('button',{name:'提交评审结论'}))
 expect(await screen.findByText(/评审结论已提交/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({decision:'CHANGES_REQUESTED',notes:'补充异常场景'})
})
it('does not confirm a test review if the response identifies a different case version',async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',status:'PENDING',reviewerIssuer:'issuer',reviewerSubject:'alice'};const requests:string[]=[]
 const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/conclusion')){requests.push(String(options?.body));return ok({...review,caseVersion:requests.length===1?3:2,status:'COMPLETED',decision:requests.length===2?'CHANGES_REQUESTED':'APPROVED',notes:''})}if(url.includes('/reviews/mine/'))return ok(review);if(url.endsWith('/versions/2'))return ok(item);return ok([item])});vi.stubGlobal('fetch',mock)
 let component:{openReview:(id:string)=>Promise<boolean>}|null=null;const wrapper=defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}});render(wrapper);await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());expect(await component!.openReview('review1')).toBe(true);await fireEvent.update(screen.getByLabelText('评审结论'),'APPROVED');await fireEvent.click(screen.getByRole('button',{name:'提交评审结论'}));await screen.findByText('结果尚未确认，请重试同一请求。');await waitFor(()=>expect(screen.getByRole('button',{name:'重试提交评审'})).toBeEnabled());expect(screen.queryByText('评审结论已提交。')).toBeNull();await fireEvent.click(screen.getByRole('button',{name:'重试提交评审'}));await waitFor(()=>expect(requests).toHaveLength(2));await waitFor(()=>expect(screen.getByRole('button',{name:'重试提交评审'})).toBeEnabled());expect(screen.queryByText('评审结论已提交。')).toBeNull();await fireEvent.click(screen.getByRole('button',{name:'重试提交评审'}));await screen.findByText('评审结论已提交。');expect(requests[1]).toBe(requests[0]);expect(requests[2]).toBe(requests[0])
})
it('recovers an uncertain review conclusion after reload using the original request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const review={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',status:'PENDING',reviewerIssuer:'issuer',reviewerSubject:'alice'};let submitted='';let reload=false;const mock=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/reviews/review1/conclusion')){if(!reload){submitted=options!.body as string;throw new Error('offline')}expect(options!.body).toBe(submitted);return ok({...review,status:'COMPLETED',...JSON.parse(submitted)})}if(url.includes('/reviews/mine/'))return ok(reload?{...review,status:'COMPLETED'}:review);if(url.endsWith('/versions/2'))return ok(item);return ok([item])});vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null;const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true};const wrapper=defineComponent({setup(){return()=>h(TestManagement,{...props,ref:(v:unknown)=>{component=v as typeof component}})}});const first=render(wrapper);await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());expect(await component!.openReview('review1')).toBe(true);await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'补充边界');await fireEvent.click(screen.getByRole('button',{name:'提交评审结论'}));await screen.findByText('结果尚未确认，请重试同一请求。');first.unmount();reload=true;render(TestManagement,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认评审'}));expect(await screen.findByLabelText('评审说明')).toHaveValue('补充边界');await fireEvent.click(screen.getByRole('button',{name:'重试提交评审'}));expect(await screen.findByText('评审结论已提交。')).toBeVisible();expect(sessionStorage.length).toBe(0)
})
it('does not expose saved review notes to another account or after permission loss',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.s`;const key=`devflow:test-review-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({reviewId:'review1',caseId:'r1',caseVersion:2,request:{requestId:'12345678-1234-4234-8234-123456789abc',decision:'CHANGES_REQUESTED',notes:'保密评审意见'}}));const mock=vi.fn(async(url:string)=>url.includes('/reviews/mine/')?{ok:false,status:403}:ok([item]));vi.stubGlobal('fetch',mock);const view=render(TestManagement,{props:{accessToken:token('bob'),selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true}});await screen.findByRole('button',{name:'刷新列表'});expect(screen.queryByRole('button',{name:'恢复未确认评审'})).not.toBeInTheDocument();await view.rerender({accessToken:token('alice')});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认评审'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认评审'}));await waitFor(()=>expect(mock.mock.calls.some(([url])=>url.includes('/reviews/mine/'))).toBe(true));expect(screen.queryByDisplayValue('保密评审意见')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})

it('keeps review notes but clears project content after permission is revoked', async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok({...item,version:1})).mockResolvedValueOnce({ok:false,status:403})
 vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null
 const wrapper=defineComponent({setup(){return ()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}});render(wrapper)
 await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());await component!.openReview('review1');await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'我的评审说明');await fireEvent.click(screen.getByRole('button',{name:'提交评审结论'}))
 expect((await screen.findByLabelText('未保存测试草稿') as HTMLTextAreaElement).value).toContain('我的评审说明');expect(screen.queryByText('登录校验')).not.toBeInTheDocument()
})

it('cancels a pending review with a reason and shows its audit trail', async()=>{
 const row={id:'r1',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'reviewer',status:'PENDING',decision:null,notes:null}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({...row,status:'CANCELLED'})).mockResolvedValueOnce(ok({items:[{...row,status:'CANCELLED'}],nextCursor:null})).mockResolvedValueOnce(ok([{requestId:'q',action:'CANCEL',actorSubject:'manager',actorIssuer:'iss',reason:'不再需要',createdAt:'2026-11-20'}]))
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'取消 reviewer 的评审'}));await fireEvent.update(screen.getByLabelText('评审调整原因'),'不再需要');await fireEvent.click(screen.getByRole('button',{name:'确认取消评审'}))
 await fireEvent.click(await screen.findByRole('button',{name:'查看 reviewer 的评审调整'}));expect(await screen.findByText(/不再需要/)).toBeVisible()
})

it('keeps a review reassignment draft while refreshing after a conflict',async()=>{
 const row={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'old',status:'PENDING',decision:null,notes:null};
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'new'}],incomplete:false})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({items:[row,{...row,id:'review2',reviewerSubject:'new'}],nextCursor:null}));
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'重新分派 old 的评审'}));await fireEvent.click(screen.getByRole('button',{name:'搜索接手评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择接手评审人 new（iss）'}));await fireEvent.update(screen.getByLabelText('评审调整原因'),'人员调整');await fireEvent.click(screen.getByRole('button',{name:'确认重新分派评审'}));
 expect(await screen.findByText('评审可能已存在或状态已变化，请核对评审记录和用例版本后重试。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新评审记录'}));expect(await screen.findByRole('button',{name:'取消 new 的评审'})).toBeDisabled();expect(screen.getByLabelText('评审调整原因')).toHaveValue('人员调整');
})
it('reassigns a review with an idempotent retry', async()=>{
 const row={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'old',status:'PENDING',decision:null,notes:null}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'new'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...row,id:'review2',reviewerSubject:'new'})).mockResolvedValueOnce(ok({items:[{...row,status:'CANCELLED'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'重新分派 old 的评审'}));await fireEvent.update(screen.getByLabelText('搜索接手评审人'),'new');await fireEvent.click(screen.getByRole('button',{name:'搜索接手评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择接手评审人 new（iss）'}));await fireEvent.update(screen.getByLabelText('评审调整原因'),'人员调整');await fireEvent.click(screen.getByRole('button',{name:'确认重新分派评审'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const body=JSON.parse(mock.mock.calls[3]![1].body as string);await fireEvent.click(screen.getByRole('button',{name:'重试评审调整'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(6));expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(body);expect(body).toMatchObject({reviewerSubject:'new',reason:'人员调整'})
})
it('previews the pinned requirement during a personal review without losing the review draft',async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'},pinned={...item,version:1,requirementId:'req1',requirementVersion:2};const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(pinned)).mockResolvedValueOnce(ok({id:'req1',version:2,title:'授权需求旧版',description:'旧版验收范围'}));vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null;const wrapper=defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},requirementEnabled:true,active:true})}});render(wrapper);await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());expect(await component!.openReview('review1')).toBe(true);await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'补充边界');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(await screen.findByText('授权需求旧版')).toBeVisible();expect(screen.getByText('旧版验收范围')).toBeVisible();expect(screen.getByLabelText('评审说明')).toHaveValue('补充边界');expect(String(mock.mock.calls[3]![0])).toContain('/requirements/req1/versions/2');await fireEvent.click(screen.getByRole('button',{name:'收起需求'}));expect(screen.queryByText('旧版验收范围')).not.toBeInTheDocument();expect(screen.getByLabelText('评审说明')).toHaveValue('补充边界')
})
it('previews the linked requirement while entering a test execution',async()=>{
 const pinned={...item,requirementId:'req1',requirementVersion:2};const mock=vi.fn().mockResolvedValueOnce(ok([pinned])).mockResolvedValueOnce(ok({id:'req1',version:2,title:'原需求',description:'固定版本的说明'}));vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,requirementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'执行 登录校验'}));await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL');await fireEvent.update(screen.getByLabelText('执行说明'),'保留这份记录');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(await screen.findByText('固定版本的说明')).toBeVisible();expect(screen.getByLabelText('执行说明')).toHaveValue('保留这份记录');expect(String(mock.mock.calls[1]![0])).toContain('/requirements/req1/versions/2')
})
it('retains the review draft when requirement preview access is revoked',async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'},pinned={...item,version:1,requirementId:'req1',requirementVersion:2};const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(pinned)).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null;const wrapper=defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},requirementEnabled:true,active:true})}});render(wrapper);await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());await component!.openReview('review1');await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'需要保存的评审');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(((await screen.findByLabelText('未保存测试草稿')) as HTMLTextAreaElement).value).toContain('需要保存的评审');expect(screen.queryByLabelText('评审说明')).not.toBeInTheDocument()
})
it('keeps an in-progress review while comparing its pinned requirement with the latest',async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'},pinned={...item,version:1,requirementId:'req1',requirementVersion:2};const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(pinned)).mockResolvedValueOnce(ok({id:'req1',version:2,title:'原需求',description:'原说明'})).mockResolvedValueOnce(ok({items:[{id:'req1',version:3,title:'新需求',description:'增加边界'}],nextBefore:2}));vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null;const wrapper=defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},requirementEnabled:true,active:true})}});render(wrapper);await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());await component!.openReview('review1');await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'保留评审意见');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));await screen.findByText('原说明');await fireEvent.click(screen.getByRole('button',{name:'检查需求更新'}));await fireEvent.click(await screen.findByRole('button',{name:'查看第 3 版'}));expect(screen.getByText('增加边界')).toBeVisible();expect(screen.getByLabelText('评审说明')).toHaveValue('保留评审意见');expect(screen.getByLabelText('评审结论')).toHaveValue('CHANGES_REQUESTED')
})

it('prepares a new case against the verified requirement version',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','MANAGE_TEST_CASES']):url.includes('/requirements/r2/versions/3')?ok({id:'r2',version:3,title:'已核验的需求'}):ok([item]));vi.stubGlobal('fetch',fetcher);let child:{prepareCreateForRequirement:(r:{id:string;version:number;title:string})=>Promise<boolean>}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},requirementEnabled:true,active:true})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.prepareCreateForRequirement({id:'r2',version:3,title:'旧标题'})).toBe(true);expect(await screen.findByText(/已核验的需求 · 第 3 版/)).toBeVisible();expect(fetcher.mock.calls.filter(([url])=>String(url).endsWith('/my-permissions'))).toHaveLength(2)
})
it('does not prepare a case if permission is revoked while loading the requirement',async()=>{
 let permissions=0;const fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(++permissions===1?['VIEW','MANAGE_TEST_CASES']:['VIEW']):url.includes('/requirements/r2/versions/3')?ok({id:'r2',version:3,title:'需求'}):ok([item]));vi.stubGlobal('fetch',fetcher);let child:{prepareCreateForRequirement:(r:{id:string;version:number;title:string})=>Promise<boolean>;wasCaseOpenDenied:()=>boolean}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},requirementEnabled:true,active:true})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.prepareCreateForRequirement({id:'r2',version:3,title:'需求'})).toBe(false);expect(child!.wasCaseOpenDenied()).toBe(true);expect(screen.queryByText(/需求 · 第 3 版/)).not.toBeInTheDocument()
})
it('offers to link a passing rerun to its originating defect',async()=>{const historical={...item,version:1};const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(url.endsWith('/r1/executions/e1'))return ok({id:'e1',caseVersion:1,result:'FAIL',notes:'失败',actorSubject:'tester',executedAt:'2026-11-20'});if(url.endsWith('/r1/versions/1'))return ok(historical);if(url.endsWith('/r1/executions')&&init?.method==='POST'){const body=JSON.parse(String(init.body));return ok({...body,caseId:'r1'})}return ok(url.endsWith('/r1/executions')?{items:[],nextCursor:null}:[item])});vi.stubGlobal('fetch',mock);let component:{openExecution:(caseId:string,executionId:string)=>Promise<boolean>}|null=null;render(defineComponent({setup(){return()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true,sourceDefect:{id:'d1',caseId:'r1',executionId:'e1'}})}}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await component!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));await fireEvent.update(await screen.findByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));expect(await screen.findByRole('button',{name:'关联本次复测到原缺陷'})).toBeVisible()})
it('restores the originating defect after saving a rerun and reloading',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let newId='';const historical={...item,version:1};const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(url.endsWith('/r1/executions/e1'))return ok({id:'e1',caseVersion:1,result:'FAIL',notes:'失败'});if(url.endsWith('/r1/versions/1'))return ok(historical);if(url.endsWith('/r1/executions')&&init?.method==='POST'){const body=JSON.parse(String(init.body));newId=body.id;return ok({...body,caseId:'r1'})}if(newId && url.endsWith(`/r1/executions/${newId}`))return ok({id:newId,caseVersion:1,result:'PASS',notes:''});if(url.endsWith('/work-items/d1'))return ok({id:{value:'d1'},type:'DEFECT',title:'登录失败',status:'READY_FOR_TEST'});if(url.endsWith('/defects'))return ok({items:[],nextCursor:null});if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null});return ok([item])});vi.stubGlobal('fetch',fetcher);let child:{openExecution:(a:string,b:string)=>Promise<boolean>}|null=null;const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true,sourceDefect:{id:'d1',caseId:'r1',executionId:'e1'}};const first=render(defineComponent({setup:()=>()=>h(TestManagement,{...props,ref:(v:unknown)=>{child=v as typeof child}})}));await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));await fireEvent.update(await screen.findByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}));await screen.findByRole('button',{name:'关联本次复测到原缺陷'});first.unmount();render(TestManagement,{props:{...props,sourceDefect:null}});await waitFor(()=>expect(screen.getByRole('button',{name:'关联本次复测到原缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关联本次复测到原缺陷'}));expect(await screen.findByRole('button',{name:'关联原缺陷 登录失败'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/r1/executions/${newId}`))).toBe(true)})
it('retains the originating defect when an uncertain rerun is restored and retried',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const id='12345678-1234-4234-8234-123456789abc';const key=`devflow:test-run-pending:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify({caseId:'r1',assignmentId:null,request:{id,caseVersion:1,result:'PASS',notes:''},retestDefectId:'d1'}));vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>url.endsWith('/my-permissions')?ok(['VIEW','EXECUTE_TESTS']):url.endsWith('/versions/1')?ok({...item,version:1}):init?.method==='POST'?ok({...JSON.parse(String(init.body)),caseId:'r1'}):url.endsWith('/executions/page')?ok({items:[],nextCursor:null}):ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'恢复未确认执行'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'恢复未确认执行'}));await fireEvent.click(await screen.findByRole('button',{name:'重试记录'}));expect(await screen.findByRole('button',{name:'关联本次复测到原缺陷'})).toBeVisible();expect(sessionStorage.getItem(key)).toBeNull();expect(sessionStorage.getItem(`devflow:test-retest-followups:${JSON.stringify(['issuer','alice','a','p'])}`)).toContain(id)})
it('hides a saved rerun follow-up if current project access is denied',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-retest-followups:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify([{caseId:'r1',executionId:'e2',defectId:'d1'}]));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/r1/executions/e2')?{ok:false,status:403}:ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'关联本次复测到原缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关联本次复测到原缺陷'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'关联本次复测到原缺陷'})).not.toBeInTheDocument());expect(sessionStorage.getItem(key)).not.toBeNull();expect(screen.queryByText('登录失败')).not.toBeInTheDocument()})
it('keeps other pending reruns when dismissing a local follow-up',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;const key=`devflow:test-retest-followups:${JSON.stringify(['issuer','alice','a','p'])}`;sessionStorage.setItem(key,JSON.stringify([{caseId:'r1',executionId:'e2',defectId:'d1'},{caseId:'r2',executionId:'e3',defectId:'d2'}]));vi.stubGlobal('fetch',vi.fn(async()=>ok([item])));render(TestManagement,{props:{accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true}});await waitFor(()=>expect(screen.getByRole('button',{name:'移除本地待关联记录'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'移除本地待关联记录'}));expect(JSON.parse(sessionStorage.getItem(key)!)).toEqual([{caseId:'r2',executionId:'e3',defectId:'d2'}]);expect(screen.getByRole('button',{name:'关联本次复测到原缺陷'})).toBeVisible()})

it('automatically links a confirmed retest to its originating defect',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let runId='';const historical={...item,version:1}
 const mock=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS'])
  if(url.endsWith('/r1/executions/e1'))return ok({id:'e1',caseVersion:1,result:'FAIL',notes:'失败'})
  if(url.endsWith('/r1/versions/1'))return ok(historical)
  if(url.endsWith('/r1/executions')&&init?.method==='POST'){const body=JSON.parse(String(init.body));runId=body.id;return ok({...body,caseId:'r1'})}
  if(url.endsWith('/defects')&&init?.method==='POST'){const body=JSON.parse(String(init.body));return ok({requestId:body.requestId,defectId:body.defectId,executionId:runId})}
  if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null})
  return ok([item])
 });vi.stubGlobal('fetch',mock);let child:{openExecution:(a:string,b:string)=>Promise<boolean>}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true,sourceDefect:{id:'d1',caseId:'r1',executionId:'e1'}})}))
 await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));await fireEvent.update(await screen.findByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
 expect(await screen.findByText('复测结果已记录并关联原缺陷。')).toBeVisible();expect(screen.queryByRole('button',{name:'关联本次复测到原缺陷'})).toBeNull()
 const link=mock.mock.calls.find(([url,init])=>url.endsWith('/defects')&&init?.method==='POST');expect(JSON.parse(String(link![1]!.body))).toEqual({requestId:runId,defectId:'d1'})
})

it('retries an uncertain automatic retest link with the same request id',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`;let runId='',calls=0;const historical={...item,version:1}
 const mock=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS'])
  if(url.endsWith('/r1/executions/e1'))return ok({id:'e1',caseVersion:1,result:'FAIL',notes:'失败'})
  if(url.endsWith('/r1/versions/1'))return ok(historical)
  if(url.endsWith('/r1/executions')&&init?.method==='POST'){const body=JSON.parse(String(init.body));runId=body.id;return ok({...body,caseId:'r1'})}
  if(url.endsWith('/defects')&&init?.method==='POST'){calls++;if(calls===1)throw Error('lost response');const body=JSON.parse(String(init.body));return ok({requestId:body.requestId,defectId:body.defectId,executionId:runId})}
  if(url.endsWith(`/r1/executions/${runId}`))return ok({id:runId,caseVersion:1,result:'PASS',notes:''})
  if(url.endsWith('/work-items/d1'))return ok({id:{value:'d1'},type:'DEFECT',title:'登录失败',status:'READY_FOR_TEST'})
  if(url.endsWith('/defects'))return ok({items:[],nextCursor:null})
  if(url.endsWith('/executions/page'))return ok({items:[],nextCursor:null})
  return ok([item])
 });vi.stubGlobal('fetch',mock);let child:{openExecution:(a:string,b:string)=>Promise<boolean>}|null=null
 render(defineComponent({setup:()=>()=>h(TestManagement,{ref:(v:unknown)=>{child=v as typeof child},accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true,defectLinksEnabled:true,sourceDefect:{id:'d1',caseId:'r1',executionId:'e1'}})}))
 await screen.findByRole('button',{name:'查看用例 登录校验'});expect(await child!.openExecution('r1','e1')).toBe(true);await fireEvent.click(await screen.findByRole('button',{name:'按第 1 版再次执行'}));await fireEvent.update(await screen.findByLabelText('执行结果'),'PASS');await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
 await fireEvent.click(await screen.findByRole('button',{name:'关联本次复测到原缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'关联原缺陷 登录失败'}));await waitFor(()=>expect(calls).toBe(2))
 const attempts=mock.mock.calls.filter(([url,init])=>url.endsWith('/defects')&&init?.method==='POST').map(([,init])=>JSON.parse(String(init!.body)).requestId);expect(attempts).toEqual([runId,runId]);await waitFor(()=>expect(screen.queryByRole('button',{name:'关联本次复测到原缺陷'})).toBeNull())
})

it('finds later eligible local testers for assignment',async()=>{
 const first={issuer:'iss',subject:'one',displayName:'小王'},later={issuer:'iss',subject:'two',displayName:'小李'};const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({members:[first],incomplete:true})).mockResolvedValueOnce(ok({members:[first,later],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'分派测试 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地测试人员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 小李（iss）'}));expect(screen.getByRole('button',{name:'移除测试人员 小李（iss）'})).toBeVisible();expect(String(mock.mock.calls[2]![0])).toContain('purpose=testing')
})

it('finds a later local reviewer for a test case review',async()=>{
 const first={issuer:'iss',subject:'one',displayName:'小王'},later={issuer:'iss',subject:'two',displayName:'小李'};const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({members:[first],incomplete:true})).mockResolvedValueOnce(ok({members:[first,later],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'发起评审'}));await fireEvent.click(screen.getByRole('button',{name:'搜索评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择评审人 小李（iss）'}));expect(screen.getByText('评审人：小李')).toBeVisible()
})
