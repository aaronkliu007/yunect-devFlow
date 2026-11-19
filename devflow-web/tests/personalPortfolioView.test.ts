import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(() => vi.unstubAllGlobals())

it('shows work across projects without requiring a current project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '交付项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: 'i' }, title: '完成接口', status: 'TODO', type: 'TASK' }], nextCursor: null })
  }))
  const view = render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('完成接口')).toBeVisible()
  expect(screen.getByText('交付项目')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '处理 完成接口' }))
  expect(view.emitted('open')).toEqual([[expect.objectContaining({ id: { value: 'i' }, project: expect.objectContaining({ tenant: 't', project: 'p' }) })]])
})
it('does not display a late portfolio response after the account changes', async () => {
  let finish!: (result: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalPortfolio, { props: { accessToken: 'old', active: true } })
  await view.rerender({ accessToken: 'new' })
  expect(await screen.findByText('暂无分配给你的工作项。')).toBeVisible()
  finish(ok({ items: [{ id: { value: 'old' } }], incomplete: false }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.getByText('暂无分配给你的工作项。')).toBeVisible()
})
it('shows an incomplete result rather than an empty-state claim when discovery is incomplete', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/当前结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('暂无分配给你的工作项。')).not.toBeInTheDocument()
})
it('shows unfinished work first and lets the user inspect completed work', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: '1' }, title: '进行中的任务', status: 'IN_PROGRESS' }, { id: { value: '2' }, title: '已经完成的任务', status: 'DONE' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('进行中的任务')).toBeVisible()
  expect(screen.queryByText('已经完成的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '已完成' }))
  expect(screen.getByText('已经完成的任务')).toBeVisible()
  expect(screen.queryByText('进行中的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '全部' }))
  expect(screen.getByText('进行中的任务')).toBeVisible()
})
it('renders a bounded number of rows and lets the user show more', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const rows = Array.from({ length: 51 }, (_, index) => ({ id: { value: String(index) }, title: `任务 ${index}`, status: 'TODO' }))
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: rows, nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('任务 0')).toBeVisible()
  expect(screen.queryByText('任务 50')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '显示更多' }))
  expect(screen.getByText('任务 50')).toBeVisible()
})
