import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import DefectHandoff from '../src/components/DefectHandoff.vue'
const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
afterEach(() => vi.unstubAllGlobals())

it('displays a local login name while submitting its verified identity',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'local',subject:'internal-id',displayName:'developer'}],incomplete:false})).mockResolvedValueOnce(ok({id:{value:'i'},status:'READY_FOR_TEST',version:3}));vi.stubGlobal('fetch',mock)
 render(DefectHandoff,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',version:2,status:'IN_PROGRESS'}})
 await fireEvent.click(await screen.findByRole('button',{name:'选择 developer（local）'}));await fireEvent.click(screen.getByRole('button',{name:'确认提交复测'}));await screen.findByText('已提交复测。')
 expect(JSON.parse(mock.mock.calls[1]![1].body as string).reviewerSubject).toBe('internal-id')
})

it('selects an eligible reviewer and submits the handoff with the observed version', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'READY_FOR_TEST', version: 3, assigneeSubject: 'qa' }))
  vi.stubGlobal('fetch', mock)
  const view = render(DefectHandoff, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', version: 2, status: 'IN_PROGRESS' } })
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  expect(await screen.findByText('已提交复测。')).toBeVisible()
  expect(String(mock.mock.calls[0]?.[0])).toContain('purpose=verification')
  expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toEqual({ expectedVersion: 2, reviewerIssuer: 'issuer', reviewerSubject: 'qa' })
  expect(view.emitted('changed')?.[0]).toEqual([{ id: { value: 'i' }, status: 'READY_FOR_TEST', version: 3, assigneeSubject: 'qa' }])
})

it('keeps the selection if the target loses permission before submission', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce({ ok: false, status: 400 }))
  render(DefectHandoff, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', version: 2, status: 'IN_PROGRESS' } })
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('复测人员不可用')
  expect(screen.getByText(/已选择：qa/)).toBeVisible()
})
it('keeps the reviewer and blocks another submission when workflow rules change',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'issuer',subject:'qa'}],incomplete:false})).mockResolvedValueOnce({ok:false,status:400}))
 const view=render(DefectHandoff,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',version:2,status:'IN_PROGRESS'}})
 await fireEvent.click(await screen.findByRole('button',{name:'选择 qa（issuer）'}));await fireEvent.click(screen.getByRole('button',{name:'确认提交复测'}));expect(await screen.findByRole('alert')).toHaveTextContent('流程规则');expect(view.emitted('workflow-stale')).toHaveLength(1)
 await view.rerender({allowSubmit:false});expect(screen.getByRole('button',{name:'确认提交复测'})).toBeDisabled();expect(screen.getByText(/已选择：qa/)).toBeVisible()
})

it('keeps the selection on conflict and requires reviewing the latest item', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ members: [{ issuer: 'issuer', subject: 'qa' }], incomplete: false })).mockResolvedValueOnce({ ok: false, status: 409 }).mockResolvedValueOnce(ok({ id: { value: 'i' }, status: 'IN_PROGRESS', version: 4 })))
  const view = render(DefectHandoff, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', version: 2, status: 'IN_PROGRESS' } })
  await fireEvent.click(await screen.findByRole('button', { name: '选择 qa（issuer）' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认提交复测' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已被更新')
  await fireEvent.click(screen.getByRole('button', { name: '查看最新状态' }))
  await waitFor(() => expect(view.emitted('refreshed')).toBeTruthy())
  expect(screen.getByText(/已选择：qa/)).toBeVisible()
})

it('finds later eligible local reviewers and submits the selected identity',async()=>{
 const first={issuer:'local',subject:'one',displayName:'小王'},later={issuer:'local',subject:'two',displayName:'小李'}
 const mock=vi.fn().mockResolvedValueOnce(ok({members:[first],incomplete:true})).mockResolvedValueOnce(ok({members:[first,later],nextCursor:null})).mockResolvedValueOnce(ok({id:{value:'i'},status:'READY_FOR_TEST',version:3}));vi.stubGlobal('fetch',mock)
 render(DefectHandoff,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',version:2,status:'IN_PROGRESS'}});await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地复测人员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 小李（local）'}));await fireEvent.click(screen.getByRole('button',{name:'确认提交复测'}));await screen.findByText('已提交复测。');expect(String(mock.mock.calls[1]![0])).toContain('/members/local-verification-choices?');expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({reviewerSubject:'two',expectedVersion:2})
})

it('clears reviewer choices if project access is revoked during pagination',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'local',subject:'one',displayName:'小王'}],incomplete:true})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(DefectHandoff,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',version:2,status:'IN_PROGRESS'}});await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地复测人员'}));await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByRole('button',{name:'选择 小王（local）'})).not.toBeInTheDocument()
})
