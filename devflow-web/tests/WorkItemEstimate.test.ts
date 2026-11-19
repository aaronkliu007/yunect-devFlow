import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import WorkItemEstimate from '../src/components/WorkItemEstimate.vue'
afterEach(() => vi.unstubAllGlobals())
const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })

it('saves an estimate with the observed work item version and shows history', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok({ version: 2, hours: null })).mockResolvedValueOnce(ok({ id: { value: 'i' }, version: 3 })).mockResolvedValueOnce(ok([{ version: 3, previousHours: null, currentHours: 12.5, actorSubject: 'alice', occurredAt: '2026-11-19T10:00:00Z' }]))
  vi.stubGlobal('fetch', mock)
  const view = render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.update(await screen.findByLabelText('预计工时（小时）'), '12.50')
  await fireEvent.click(screen.getByRole('button', { name: '保存估算' }))
  expect(await screen.findByText('预计工时已保存。')).toBeVisible()
  expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toEqual({ expectedVersion: 2, hours: 12.5, clear: false })
  expect(view.emitted('changed')?.[0]).toEqual([{ id: { value: 'i' }, version: 3 }])
  await fireEvent.click(screen.getByRole('button', { name: '查看估算记录' }))
  expect(await screen.findByText(/未估算 → 12.5 小时/)).toBeVisible()
})

it('retains the entered estimate after a conflict and requires review of the latest value', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ version: 1, hours: 2 })).mockResolvedValueOnce({ ok: false, status: 409 }).mockResolvedValueOnce(ok({ version: 4, hours: 3 })))
  render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.update(await screen.findByLabelText('预计工时（小时）'), '5')
  await fireEvent.click(screen.getByRole('button', { name: '保存估算' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已被更新')
  expect(screen.getByLabelText('预计工时（小时）')).toHaveValue(5)
  await fireEvent.click(screen.getByRole('button', { name: '查看最新估算' }))
  expect(await screen.findByText(/最新预计工时：3 小时/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '基于最新版本继续' }))
  expect(screen.getByLabelText('预计工时（小时）')).toHaveValue(5)
})

it('retains a copyable estimate draft if permission is revoked', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ version: 1, hours: null })).mockResolvedValueOnce({ ok: false, status: 403 }))
  const view = render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.update(await screen.findByLabelText('预计工时（小时）'), '8')
  await fireEvent.click(screen.getByRole('button', { name: '保存估算' }))
  expect((await screen.findByLabelText('未保存的预计工时') as HTMLTextAreaElement).value).toContain('8')
  await waitFor(() => { const events = view.emitted('dirty-change') ?? []; expect(events[events.length - 1]).toEqual([true]) })
})

it('clears a previous identity and ignores its late estimate response', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(delayed))
  const view = render(WorkItemEstimate, { props: { accessToken: 'old', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok({ version: 1, hours: 8 }))
  await waitFor(() => expect(screen.getByRole('button', { name: '预计工时' })).toBeEnabled())
  expect(screen.queryByLabelText('预计工时（小时）')).not.toBeInTheDocument()
})

it('shows actual project time only with permission and filters to this work item', async () => {
  const mock = vi.fn().mockResolvedValueOnce(ok({ version: 1, hours: 12 })).mockResolvedValueOnce(ok({ hours: 4.5, entryCount: 2 }))
  vi.stubGlobal('fetch', mock)
  const view = render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true, canViewActual: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看工作项实际工时' }))
  expect(await screen.findByText(/工作项实际工时（查询结果）：4.5 小时/)).toBeVisible()
  expect(screen.getByText(/2 条有效登记/)).toBeVisible()
  expect(String(mock.mock.calls[1]?.[0])).toContain('/time-entries/summary?workItemId=i')
  await view.rerender({ canViewActual: false })
  expect(screen.queryByText(/工作项实际工时/)).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: /工作项实际工时/ })).not.toBeInTheDocument()
})

it('does not show stale actual time when permission is revoked during refresh', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ version: 1, hours: null })).mockResolvedValueOnce(ok({ hours: 7, entryCount: 1 })).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true, canViewActual: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看工作项实际工时' }))
  await screen.findByText(/工作项实际工时（查询结果）：7 小时/)
  await fireEvent.click(screen.getByRole('button', { name: '刷新工作项实际工时' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByText(/工作项实际工时（查询结果）：7 小时/)).not.toBeInTheDocument()
})

it('ignores actual time returned after project-time permission is removed', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ version: 1, hours: null })).mockReturnValueOnce(delayed))
  const view = render(WorkItemEstimate, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'i', canUpdate: true, canViewActual: true } })
  await fireEvent.click(screen.getByRole('button', { name: '预计工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看工作项实际工时' }))
  await view.rerender({ canViewActual: false })
  finish(ok({ hours: 9, entryCount: 1 }))
  await waitFor(() => expect(screen.queryByText(/9 小时/)).not.toBeInTheDocument())
  expect(screen.getByRole('button', { name: '收起预计工时' })).toBeEnabled()
})
