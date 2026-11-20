import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalWork from '../src/components/PersonalWork.vue'

const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
const selection = { tenant: 't', project: 'p', name: '交付项目' }
afterEach(() => vi.unstubAllGlobals())

it('loads the selected project only while its overview is active and opens a work item', async () => {
  const fetcher = vi.fn().mockResolvedValue(ok({ items: [{ id: { value: 'i1' }, title: '完成接口', status: 'TODO', type: 'TASK' }], nextCursor: null }))
  vi.stubGlobal('fetch', fetcher)
  const view = render(PersonalWork, { props: { accessToken: 'token', selection, enabled: true, hideHeading: true, overview: true, active: false } })
  expect(fetcher).not.toHaveBeenCalled()
  await view.rerender({ active: true })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 完成接口' }))
  expect(view.emitted('open')?.[0]).toEqual(['i1'])
  expect(screen.queryByText(/跨项目待办正在完善/)).not.toBeInTheDocument()
  expect(screen.queryByText(/当前项目：/)).not.toBeInTheDocument()
})

it('clears the previous project results while a new project loads', async () => {
  let finish!: (value: unknown) => void
  const next = new Promise(resolve => { finish = resolve })
  const fetcher = vi.fn().mockResolvedValueOnce(ok({ items: [{ id: { value: 'i1' }, title: '旧项目任务', status: 'TODO' }], nextCursor: null })).mockReturnValueOnce(next)
  vi.stubGlobal('fetch', fetcher)
  const view = render(PersonalWork, { props: { accessToken: 'token', selection, enabled: true, hideHeading: true, overview: true, active: true } })
  await screen.findByText('旧项目任务')
  await view.rerender({ selection: { tenant: 't', project: 'p2', name: '新项目' } })
  expect(screen.queryByText('旧项目任务')).not.toBeInTheDocument()
  finish(ok({ items: [], nextCursor: null }))
  await waitFor(() => expect(screen.getByText('当前项目没有分配给你的工作项。')).toBeVisible())
})
