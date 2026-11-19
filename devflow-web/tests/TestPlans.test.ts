import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import TestPlans from '../src/components/TestPlans.vue'
afterEach(() => vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}
it('dispatches to multiple selected testers in one retryable request',async()=>{
 const plan={id:'plan1',title:'回归',status:'DRAFT',version:2}; const people=[{issuer:'iss',subject:'one'},{issuer:'iss',subject:'two'}]
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockResolvedValueOnce(ok({members:people,incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...plan,status:'ACTIVE',version:4})).mockResolvedValueOnce(ok({items:[{...plan,status:'ACTIVE',version:4}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'发起测试计划'}));await fireEvent.click(screen.getByRole('button',{name:'搜索执行人'}))
 await fireEvent.click(await screen.findByRole('button',{name:'选择执行人 one（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'选择执行人 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起计划'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const body=JSON.parse(mock.mock.calls[3]![1].body as string)
 expect(String(mock.mock.calls[3]![0])).toContain('/dispatch-batch');expect(body).toMatchObject({expectedVersion:2,assignees:people})
 await fireEvent.click(screen.getByRole('button',{name:'重试提交'}));expect(await screen.findByText(/计划已发起/)).toBeVisible();expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(body)
})
it('retains and removes selected testers across searches',async()=>{
 const plan={id:'plan1',title:'回归',status:'ACTIVE',version:2}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'one'}],incomplete:false})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'two'}],incomplete:false}))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props});await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'追加执行人'}));await fireEvent.click(screen.getByRole('button',{name:'搜索执行人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择执行人 one（iss）'}));await fireEvent.update(screen.getByLabelText('搜索执行人'),'two');await fireEvent.click(screen.getByRole('button',{name:'搜索执行人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择执行人 two（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'移除执行人 one（iss）'}));expect(screen.queryByRole('button',{name:'移除执行人 one（iss）'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'移除执行人 two（iss）'})).toBeVisible()
})
it('creates a plan, pins a case, then dispatches to a permitted tester', async()=>{
 const plan={id:'plan1',title:'回归测试',status:'DRAFT',version:1}; const caseItem={id:'case1',title:'登录验证',version:2}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(plan)).mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok({items:[caseItem],nextCursor:null})).mockResolvedValueOnce(ok({...plan,version:2})).mockResolvedValueOnce(ok([{caseId:'case1',caseVersion:2,title:'登录验证'}])).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'tester'}],incomplete:false})).mockResolvedValueOnce(ok({...plan,status:'ACTIVE',version:3})).mockResolvedValueOnce(ok({items:[{...plan,status:'ACTIVE',version:3}],nextCursor:null}))
 vi.stubGlobal('fetch',mock); render(TestPlans,{props})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建测试计划'})).toBeEnabled())
 await fireEvent.click(screen.getByRole('button',{name:'新建测试计划'})); await fireEvent.update(screen.getByLabelText('计划名称'),'回归测试'); await fireEvent.click(screen.getByRole('button',{name:'创建计划'}))
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归测试'})); await fireEvent.click(await screen.findByRole('button',{name:'选择用例'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加入用例 登录验证 第 2 版'}))
 await fireEvent.click(await screen.findByRole('button',{name:'发起测试计划'})); await fireEvent.update(screen.getByLabelText('搜索执行人'),'tester'); await fireEvent.click(screen.getByRole('button',{name:'搜索执行人'})); await fireEvent.click(await screen.findByRole('button',{name:'选择执行人 tester（iss）'})); await fireEvent.click(screen.getByRole('button',{name:'确认发起计划'}))
 expect(await screen.findByText(/计划已发起/)).toBeVisible()
 expect(JSON.parse(mock.mock.calls[8]![1].body as string)).toMatchObject({expectedVersion:2,assigneeSubject:'tester'})
})

it('shows execution progress with outcomes for an active plan', async()=>{
 const plan={id:'plan1',title:'回归',status:'ACTIVE',version:2}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockResolvedValueOnce(ok({items:[{id:'a1',caseId:'c1',caseVersion:1,title:'登录',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'打开计划 回归'}).closest('.test-plan-row')).toHaveClass('is-selected'))
 await fireEvent.click(await screen.findByRole('button',{name:'查看计划执行'}))
 expect(await screen.findByText(/tester.*失败/)).toBeVisible()
})

it('preserves a new plan draft for reauthentication after an expired session', async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:401})
 vi.stubGlobal('fetch',mock);const view=render(TestPlans,{props})
 await waitFor(()=>expect(screen.getByRole('button',{name:'新建测试计划'})).toBeEnabled())
 await fireEvent.click(screen.getByRole('button',{name:'新建测试计划'}));await fireEvent.update(screen.getByLabelText('计划名称'),'我的回归计划');await fireEvent.click(screen.getByRole('button',{name:'创建计划'}))
 expect((await screen.findByLabelText('未保存计划草稿') as HTMLTextAreaElement).value).toContain('我的回归计划')
 await fireEvent.click(screen.getByRole('button',{name:'重新登录'}));expect(view.emitted('login-requested')).toHaveLength(1)
})

it('does not continuously retry an unauthorized plan list', async()=>{
 const mock=vi.fn().mockResolvedValue({ok:false,status:403});vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 expect(await screen.findByRole('alert')).toBeVisible();await new Promise(resolve=>setTimeout(resolve,30));expect(mock).toHaveBeenCalledTimes(1)
})

it('adds another executor to an active plan without changing its scope', async()=>{
 const plan={id:'plan1',title:'回归',status:'ACTIVE',version:4}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'second'}],incomplete:false})).mockResolvedValueOnce(ok({...plan,version:5})).mockResolvedValueOnce(ok({items:[{...plan,version:5}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'追加执行人'}))
 await fireEvent.update(screen.getByLabelText('搜索执行人'),'second');await fireEvent.click(screen.getByRole('button',{name:'搜索执行人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择执行人 second（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认追加执行人'}))
 expect(await screen.findByText(/测试待办已生成/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({expectedVersion:4,assigneeSubject:'second'})
})

it('closes a finished plan with a safe retry and keeps its outcome visible', async()=>{
 const plan={id:'plan1',title:'回归',status:'ACTIVE',version:4}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...plan,status:'CLOSED',version:5})).mockResolvedValueOnce(ok({items:[{...plan,status:'CLOSED',version:5}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'结束计划'}));await fireEvent.click(screen.getByRole('button',{name:'确认结束计划'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const body=JSON.parse(mock.mock.calls[2]![1].body as string)
 await fireEvent.click(screen.getByRole('button',{name:'重试结束'}));expect(await screen.findByText(/计划已结束/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toEqual(body)
 expect(screen.queryByRole('button',{name:'追加执行人'})).not.toBeInTheDocument()
})

it('shows who closed a plan without treating closure as test success', async()=>{
 const plan={id:'plan1',title:'回归',status:'CLOSED',version:5}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[plan],nextCursor:null})).mockResolvedValueOnce(ok([{caseId:'c1',caseVersion:1,title:'登录'}])).mockResolvedValueOnce(ok([{requestId:'r',actorIssuer:'iss',actorSubject:'manager',closedAt:'2026-11-20T00:00:00'}]))
 vi.stubGlobal('fetch',mock);render(TestPlans,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'打开计划 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'查看结束记录'}))
 expect(await screen.findByText(/manager.*2026-11-20/)).toBeVisible()
})
