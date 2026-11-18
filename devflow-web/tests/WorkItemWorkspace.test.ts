import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

it('creates and lists a project work item with the signed-in token', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '实现用户验收' }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond(item)).mockResolvedValueOnce(respond([item]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'tenant-a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p1')
  await fireEvent.update(screen.getByLabelText('工作项标题'), '实现用户验收')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  expect(await screen.findByText('实现用户验收')).toBeVisible()
  expect(fetchMock.mock.calls[0]?.[1].headers.Authorization).toBe('Bearer token')
  expect(fetchMock.mock.calls[0]?.[0]).toContain('/tenants/tenant-a/projects/p1/work-items')
  await waitFor(() => expect(screen.getByText('工作项已创建')).toBeVisible())
})

it('does not duplicate a create request after a lost response', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockRejectedValueOnce(new Error('lost')).mockResolvedValueOnce(respond({ id: { value: 'x' }, title: '任务' })).mockResolvedValueOnce(respond([]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.update(screen.getByLabelText('工作项标题'), '任务')
  await fireEvent.click(screen.getByRole('button', { name: '创建工作项' }))
  await screen.findByRole('alert')
  await fireEvent.click(screen.getByRole('button', { name: '重试创建' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(3))
  expect(JSON.parse(fetchMock.mock.calls[0]?.[1].body as string).id).toBe(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string).id)
})
