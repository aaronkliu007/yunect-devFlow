import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import DefectVerification from '../src/components/DefectVerification.vue'

it('only offers verification outcomes permitted by project workflow', () => {
  render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'READY_FOR_TEST',version:1,canVerify:true,canUpdate:true,allowPass:true,allowReturn:false}})
  expect(screen.getByRole('button',{name:'复测通过'})).toBeVisible()
  expect(screen.queryByRole('button',{name:'复测未通过'})).not.toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'撤回修复'})).not.toBeInTheDocument()
})
const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
afterEach(() => vi.unstubAllGlobals())
it('retains notes and asks for reconciliation when the verification response does not match',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({id:{value:'other'},status:'DONE',version:3})).mockResolvedValueOnce(ok({id:{value:'i'},status:'DONE',version:3})))
 const view=render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'READY_FOR_TEST',version:2,canVerify:true,canUpdate:false}})
 await fireEvent.update(screen.getByLabelText('复测说明'),'保存成功');await fireEvent.click(screen.getByRole('button',{name:'复测通过'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('结果尚未确认')
 expect(screen.getByLabelText('复测说明')).toHaveValue('保存成功');expect(view.emitted('changed')).toBeUndefined()
 expect(screen.getByRole('button',{name:'复测通过'})).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'查看最新状态'}))
 await waitFor(()=>expect(view.emitted('changed')?.[0]).toEqual([{id:{value:'i'},status:'DONE',version:3}]))
})
it('shows local reviewer names and hides unresolved internal identifiers',async()=>{
 const id='11111111-1111-1111-1111-111111111111',missing='22222222-2222-2222-2222-222222222222';const issuer='https://devflow.local.invalid';const rows=[{version:1,result:'PASS',notes:'通过',actorIssuer:issuer,actorSubject:id,occurredAt:'2026-12-11T00:00:00Z'},{version:2,result:'FAIL',notes:'重测',actorIssuer:issuer,actorSubject:missing,occurredAt:'2026-12-11T00:00:00Z'}]
 const mock=vi.fn(async(url:string)=>url.endsWith('/local-names')?ok({[id]:'测试人员'}):ok(rows));vi.stubGlobal('fetch',mock)
 render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'DONE',version:2,canVerify:false,canUpdate:false}});await fireEvent.click(screen.getByRole('button',{name:'查看复测记录'}));expect(await screen.findByText(/测试人员/)).toBeVisible();expect(screen.getByText(/成员名称暂不可用/)).toBeVisible();expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument();expect(String(mock.mock.calls[1]?.[0])).toContain('/projects/p/members/local-names')
})
it('discards delayed reviewer names after switching projects',async()=>{
 const id='11111111-1111-1111-1111-111111111111';let finish!:(value:ReturnType<typeof ok>)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/local-names')?await new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve}):ok([{version:1,result:'PASS',notes:'原项目',actorIssuer:'https://devflow.local.invalid',actorSubject:id,occurredAt:'2026-12-11T00:00:00Z'}])))
 const view=render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'DONE',version:2,canVerify:false,canUpdate:false}});await fireEvent.click(screen.getByRole('button',{name:'查看复测记录'}));await waitFor(()=>expect(finish).toBeTypeOf('function'));await view.rerender({project:'other'});finish(ok({[id]:'旧项目成员'}));await waitFor(()=>expect(screen.queryByText(/旧项目成员|原项目/)).not.toBeInTheDocument())
})
it('clears verification history when reviewer lookup is forbidden',async()=>{
 const id='11111111-1111-1111-1111-111111111111';vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/local-names')?{ok:false,status:403}:ok([{version:1,result:'PASS',notes:'受限记录',actorIssuer:'https://devflow.local.invalid',actorSubject:id,occurredAt:'2026-12-11T00:00:00Z'}])))
 render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'DONE',version:2,canVerify:false,canUpdate:false}});await fireEvent.click(screen.getByRole('button',{name:'查看复测记录'}));expect(await screen.findByRole('alert')).toBeVisible();expect(screen.queryByText(/受限记录/)).not.toBeInTheDocument()
})
it('keeps verification notes and requests updated workflow rules after rejection',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:false,status:400}))
 const view=render(DefectVerification,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',status:'READY_FOR_TEST',version:2,canVerify:true,canUpdate:false}})
 await fireEvent.update(screen.getByLabelText('复测说明'),'仍有问题');await fireEvent.click(screen.getByRole('button',{name:'复测未通过'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('核对最新状态与流程规则');expect(screen.getByLabelText('复测说明')).toHaveValue('仍有问题');expect(view.emitted('workflow-stale')).toHaveLength(1)
 await view.rerender({allowReturn:false});expect(screen.queryByRole('button',{name:'复测未通过'})).not.toBeInTheDocument();expect(screen.getByLabelText('复测说明')).toHaveValue('仍有问题')
})

it('records a verification outcome and notes using the current work item version', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'DONE', version: 3 }))
  vi.stubGlobal('fetch', mock)
  const view = render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 2, canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '测试环境 A 保存成功')
  await fireEvent.click(screen.getByRole('button', { name: '复测通过' }))
  expect(await screen.findByText('复测结果已记录。')).toBeVisible()
  expect(String(mock.mock.calls[0]?.[0])).toContain('/work-items/i/verification')
  expect(JSON.parse(mock.mock.calls[0]![1].body as string)).toEqual({ expectedVersion: 2, result: 'PASS', notes: '测试环境 A 保存成功' })
  expect(view.emitted('changed')?.[0]).toEqual([{ id: { value: 'i' }, status: 'DONE', version: 3 }])
})

it('allows a developer to withdraw a submitted fix with a reason', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'IN_PROGRESS', version: 4 }))
  vi.stubGlobal('fetch', mock)
  render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 3, canVerify: false, canUpdate: true } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '发现修复不完整')
  await fireEvent.click(screen.getByRole('button', { name: '撤回修复' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(1))
  expect(String(mock.mock.calls[0]?.[0])).toContain('/work-items/i/status')
  expect(JSON.parse(mock.mock.calls[0]![1].body as string)).toEqual({ expectedVersion: 3, status: 'IN_PROGRESS', reason: '发现修复不完整' })
})

it('retains the verification notes after a version conflict', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce({ ok: false, status: 409 }))
  render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 2, canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '仍然失败')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已被更新')
  expect(screen.getByLabelText('复测说明')).toHaveValue('仍然失败')
})

it('keeps a copy of notes after verification permission is revoked', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce({ ok: false, status: 403 }))
  render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 2, canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '环境 A 验证失败')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  expect((await screen.findByLabelText('未保存的复测说明') as HTMLTextAreaElement).value).toContain('环境 A 验证失败')
  expect(screen.queryByRole('button', { name: '复测通过' })).not.toBeInTheDocument()
})

it('tells the tester when the previous handler was not restored', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'IN_PROGRESS', version: 4, assigneeIssuer: 'issuer', assigneeSubject: 'qa' })))
  render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 3, assigneeIssuer: 'issuer', assigneeSubject: 'qa', canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '仍失败')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  expect(await screen.findByText(/负责人未自动变更/)).toBeVisible()
})

it('tells the tester that an unavailable original handler requires reassignment', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'IN_PROGRESS', version: 4, assigneeIssuer: null, assigneeSubject: null })))
  const view=render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 3, assigneeIssuer: 'issuer', assigneeSubject: 'qa', canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '仍失败')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  expect(await screen.findByText('结果已记录，未找到可用的原负责人，缺陷待重新分派。')).toBeVisible()
  expect(view.emitted('changed')?.[0]).toMatchObject([{assigneeIssuer:null,assigneeSubject:null,status:'IN_PROGRESS'}])
})

it('preserves a note when a refreshed status no longer allows verification', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce({ ok: false, status: 409 }).mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'IN_PROGRESS', version: 4 })))
  const view = render(DefectVerification, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', status: 'READY_FOR_TEST', version: 2, canVerify: true, canUpdate: false } })
  await fireEvent.update(screen.getByLabelText('复测说明'), '回归仍有问题')
  await fireEvent.click(screen.getByRole('button', { name: '复测未通过' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新状态' }))
  await waitFor(() => expect(view.emitted('changed')).toBeTruthy())
  await view.rerender({ status: 'IN_PROGRESS', version: 4 })
  expect(screen.getByLabelText('未提交的复测说明')).toHaveValue('回归仍有问题')
})
