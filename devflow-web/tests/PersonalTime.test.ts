import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTime from '../src/components/PersonalTime.vue'
afterEach(() => vi.unstubAllGlobals())

it('shows only returned personal records and marks void records', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const fetchMock = vi.fn().mockResolvedValue(ok({ items: [{ project, entry: { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口联调', voided: false } }, { project, entry: { id: 'e2', workItemId: { value: 'i2' }, workDate: '2026-11-18', hours: 1, activity: '测试', description: '', voided: true } }], incomplete: false }))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('接口联调')).toBeVisible()
  expect(screen.getByText('已作废')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项 i1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: { value: 'i1' }, project: { tenant: 'a', project: 'p', name: '交付项目' } }])
  await fireEvent.update(screen.getByLabelText('开始日期'), '2026-11-01')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  expect(String(fetchMock.mock.calls[1]?.[0])).toContain('from=2026-11-01')
})

it('does not claim an empty result is complete when some projects fail', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('该时间范围没有工时记录。')).not.toBeInTheDocument()
})

it('opens the exact active entry for correction or voiding', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const entry = { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', version: 3, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 e1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'correct' } }])
  await fireEvent.click(screen.getByRole('button', { name: '作废工时 e1' }))
  expect(view.emitted('open')?.[1]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'void' } }])
})

it('hides editing actions when the time editing capability is unavailable', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true, canEdit: false } })
  expect(await screen.findByRole('button', { name: '查看工作项 i' })).toBeVisible()
  expect(screen.queryByRole('button', { name: '更正工时 e' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '作废工时 e' })).not.toBeInTheDocument()
})

it('clears previous records when access is denied and ignores a previous identity response', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const data = { items: [{ project, entry: { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '旧工时', voided: false } }], incomplete: false }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(data)).mockResolvedValueOnce({ ok: false, status: 403 }).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalTime, { props: { accessToken: 'old', active: true } })
  await screen.findByText('旧工时')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.queryByText('旧工时')).not.toBeInTheDocument())
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok(data))
  expect(await screen.findByText('该时间范围没有工时记录。')).toBeVisible()
  expect(screen.queryByText('旧工时')).not.toBeInTheDocument()
})
