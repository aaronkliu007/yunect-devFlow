import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'
import TestManagement from '../src/components/TestManagement.vue'
afterEach(() => { vi.unstubAllGlobals(); sessionStorage.clear() })
const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
const item = { id: 'r1', version: 2, title: '登录校验', steps: '输入错误密码', expected: '提示错误', requirementId: null, requirementVersion: null }
it('shows cases and records a real execution with idempotent retry', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok([item])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({ id: 'e', caseVersion: 2, result: 'FAIL', notes: '页面无提示', actorSubject: 'tester', executedAt: '2026-11-20T00:00:00' })).mockResolvedValueOnce(ok({items:[],nextCursor:null}))
  vi.stubGlobal('fetch', mock)
  render(TestManagement, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'EXECUTE_TESTS'] }, active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '执行 登录校验' }))
  await fireEvent.update(screen.getByLabelText('执行结果'), 'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'), '页面无提示')
  await fireEvent.click(screen.getByRole('button', { name: '记录执行' }))
  expect(await screen.findByText(/结果尚未确认/)).toBeVisible()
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
  const assignment={id:'a1',caseId:item.id,caseVersion:1,title:item.title,status:'PENDING'}
  const mock=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(assignment)).mockResolvedValueOnce(ok(old)).mockResolvedValueOnce(ok({...assignment,status:'COMPLETED'})).mockResolvedValueOnce(ok({items:[],nextCursor:null}))
  vi.stubGlobal('fetch',mock)
  let component: {openAssignment:(id:string)=>Promise<boolean>} | null = null
  const wrapper=defineComponent({setup(){return ()=>h(TestManagement,{ref:(value:unknown)=>{component=value as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS']},active:true})}})
  render(wrapper)
  await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled())
  expect(await component!.openAssignment('a1')).toBe(true)
  expect(await screen.findByText(/历史测试步骤/)).toBeVisible()
  await fireEvent.update(screen.getByLabelText('执行结果'),'FAIL')
  await fireEvent.update(screen.getByLabelText('执行说明'),'测试失败')
  await fireEvent.click(screen.getByRole('button',{name:'记录执行'}))
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5))
  expect(String(mock.mock.calls[3]![0])).toContain('/assignments/a1/execute')
  expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({result:'FAIL',notes:'测试失败'})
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
it('opens a personal review against its pinned version and records a conclusion', async()=>{
 const review={id:'review1',caseId:'r1',caseVersion:1,title:'登录校验',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'reviewer'}
 const old={...item,version:1,steps:'旧版步骤'}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(old)).mockResolvedValueOnce(ok({...review,status:'COMPLETED'}))
 vi.stubGlobal('fetch',mock);let component:{openReview:(id:string)=>Promise<boolean>}|null=null
 const wrapper=defineComponent({setup(){return ()=>h(TestManagement,{ref:(v:unknown)=>{component=v as typeof component},accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW']},active:true})}});render(wrapper)
 await waitFor(()=>expect(screen.getByRole('button',{name:'刷新列表'})).toBeEnabled());expect(await component!.openReview('review1')).toBe(true)
 expect(await screen.findByText(/旧版步骤/)).toBeVisible();await fireEvent.update(screen.getByLabelText('评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('评审说明'),'补充异常场景');await fireEvent.click(screen.getByRole('button',{name:'提交评审结论'}))
 expect(await screen.findByText(/评审结论已提交/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({decision:'CHANGES_REQUESTED',notes:'补充异常场景'})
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

it('reassigns a review with an idempotent retry', async()=>{
 const row={id:'review1',caseId:'r1',caseVersion:2,title:'登录校验',reviewerIssuer:'iss',reviewerSubject:'old',status:'PENDING',decision:null,notes:null}
 const mock=vi.fn().mockResolvedValueOnce(ok([item])).mockResolvedValueOnce(ok({items:[row],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'new'}],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({...row,id:'review2',reviewerSubject:'new'})).mockResolvedValueOnce(ok({items:[{...row,status:'CANCELLED'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(TestManagement,{props:{accessToken:'token',selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','MANAGE_TEST_CASES']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'评审 登录校验'}));await fireEvent.click(await screen.findByRole('button',{name:'重新分派 old 的评审'}));await fireEvent.update(screen.getByLabelText('搜索接手评审人'),'new');await fireEvent.click(screen.getByRole('button',{name:'搜索接手评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择接手评审人 new（iss）'}));await fireEvent.update(screen.getByLabelText('评审调整原因'),'人员调整');await fireEvent.click(screen.getByRole('button',{name:'确认重新分派评审'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const body=JSON.parse(mock.mock.calls[3]![1].body as string);await fireEvent.click(screen.getByRole('button',{name:'重试评审调整'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(6));expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(body);expect(body).toMatchObject({reviewerSubject:'new',reason:'人员调整'})
})
