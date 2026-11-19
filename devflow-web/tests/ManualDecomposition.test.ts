import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ManualDecomposition from '../src/components/ManualDecomposition.vue'

afterEach(() => vi.unstubAllGlobals())

it('previews manual candidates and retries an uncertain request with the same task identifiers', async () => {
  const fetchMock = vi.fn().mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: body.tasks.map(item => ({ id: item.id, outcome: 'LINKED' })) }) }
  })
  vi.stubGlobal('fetch', fetchMock)
  const view = render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '实现接口\n补充测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  expect(screen.getByText('实现接口')).toBeVisible()
  expect(fetchMock).not.toHaveBeenCalled()
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(view.emitted()['tasks-may-have-changed']?.[0]).toEqual([{ tenant: 't', project: 'p' }])
  const first = JSON.parse(fetchMock.mock.calls[0]?.[1].body as string)
  await fireEvent.click(screen.getByRole('button', { name: '重试核对结果' }))
  await waitFor(() => expect(screen.getAllByText('已创建并关联')).toHaveLength(2))
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual(first)
})

it('shows partial results without discarding task identifiers when linking fails', async () => {
  vi.stubGlobal('fetch', vi.fn().mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: [
      { id: body.tasks[0]?.id, outcome: 'LINKED' }, { id: body.tasks[1]?.id, outcome: 'LINK_PENDING' },
    ] }) }
  }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口\n测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByText('已创建并关联')).toBeVisible()
  expect(screen.getByText('已创建，关联待重试')).toBeVisible()
  expect((screen.getByLabelText('分解草稿备份') as HTMLTextAreaElement).value).toContain('LINK_PENDING')
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeEnabled()
})

it('keeps candidates and requires the latest requirement when the source version changes', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 409 }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口开发')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('需求版本已变化')
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeDisabled()
  expect((screen.getByLabelText('分解草稿备份') as HTMLTextAreaElement).value).toContain('接口开发')
})

it('reports a requirement change during processing and does not claim the whole batch succeeded', async () => {
  vi.stubGlobal('fetch', vi.fn().mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: [
      { id: body.tasks[0]?.id, outcome: 'LINKED_SOURCE_CHANGED' }, { id: body.tasks[1]?.id, outcome: 'SOURCE_CHANGED' },
    ] }) }
  }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口\n测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByText('已创建并关联，但需求版本已变化')).toBeVisible()
  expect(screen.getByText('本次未处理：需求版本已变化，请核对已有任务')).toBeVisible()
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeDisabled()
})
