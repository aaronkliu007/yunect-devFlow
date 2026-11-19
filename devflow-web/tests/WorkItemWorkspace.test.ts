import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

it('links a work item to a selected project requirement version without AI', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实施事项', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item]))
    .mockResolvedValueOnce(respond([{ id: 'r1', version: 2, title: '需求一' }]))
    .mockResolvedValueOnce(respond({ ...item, version: 2 }))
    .mockResolvedValueOnce(respond({ link: { requirementId: 'r1', requirementVersion: 2 } }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '关联需求 实施事项' }))
  await screen.findByRole('option', { name: '需求一 · 第 2 版' })
  await fireEvent.update(screen.getByLabelText('选择需求版本'), 'r1:2')
  await fireEvent.click(screen.getByRole('button', { name: '保存关联' }))
  expect(await screen.findByText('关联需求：需求一 · 第 2 版')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toEqual({ expectedVersion: 1, requirementId: 'r1', requirementVersion: 2 })
})

it('reads the title of the linked historical version', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'i1' }, title: '事项', status: 'TODO', version: 2 }]))
    .mockResolvedValueOnce(respond({ link: { requirementId: 'r1', requirementVersion: 1 } }))
    .mockResolvedValueOnce(respond({ id: 'r1', version: 1, title: '历史需求标题' })))
  render(WorkItemWorkspace, { props: { accessToken: 'token', requirementLinksEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看关联 事项' }))
  expect(await screen.findByText('关联需求：历史需求标题 · 第 1 版')).toBeVisible()
})

it('assigns a work item with the current version and displays the responsible person', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '交付事项', status: 'TODO', version: 1, assigneeIssuer: null, assigneeSubject: null }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce(respond({ ...item, version: 2, assigneeIssuer: 'issuer', assigneeSubject: 'bob' }))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分派负责人 交付事项' }))
  await fireEvent.update(screen.getByLabelText('负责人身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('负责人账号标识'), 'bob')
  await fireEvent.click(screen.getByRole('button', { name: '保存负责人' }))
  expect(await screen.findByText('负责人：bob')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual({ expectedVersion: 1, issuer: 'issuer', subject: 'bob' })
})

it('hides operations not included in a guest invitation and clears stale data after access is revoked', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ id: { value: 'x' }, title: '受邀事项', status: 'TODO', version: 1 }])).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(WorkItemWorkspace, { props: { accessToken: 'token', selection: { tenant: 'owner', project: 'p1', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  expect(await screen.findByText('受邀事项')).toBeVisible()
  expect(screen.queryByRole('button', { name: '创建工作项' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '开始处理 受邀事项' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无权访问')
  expect(screen.queryByText('受邀事项')).not.toBeInTheDocument()
})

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

it('updates status with optimistic version and displays its history', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '工作事项', status: 'TODO', version: 1 }
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([item]))
    .mockResolvedValueOnce(respond({ ...item, status: 'IN_PROGRESS', version: 2 }))
    .mockResolvedValueOnce(respond([{ version: 2, from: 'TODO', to: 'IN_PROGRESS', actorSubject: 'alice', occurredAt: '2026-11-18T00:00:00Z' }]))
  vi.stubGlobal('fetch', fetchMock)
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '开始处理 工作事项' }))
  expect(await screen.findByText('进行中')).toBeVisible()
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual({ expectedVersion: 1, status: 'IN_PROGRESS' })
  await fireEvent.click(screen.getByRole('button', { name: '查看记录 工作事项' }))
  expect(await screen.findByText(/alice/)).toBeVisible()
})

it('reloads the latest state after a concurrent update instead of overwriting it', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'item-1' }, title: '并发事项', status: 'TODO', version: 1 }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([item])).mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(respond([{ ...item, status: 'IN_PROGRESS', version: 2 }])))
  render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('工作项租户标识'), 'a')
  await fireEvent.update(screen.getByLabelText('工作项项目标识'), 'p')
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '开始处理 并发事项' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已显示最新结果')
  expect(screen.getByText('进行中')).toBeVisible()
})

it('applies project selection only when there is no unsaved title', async () => {
  const view = render(WorkItemWorkspace, { props: { accessToken: 'token' } })
  await view.rerender({ accessToken: 'token', selection: { tenant: 'a', project: 'p1', name: '项目一' } })
  expect(screen.getByLabelText('工作项项目标识')).toHaveValue('p1')
  expect(screen.getByLabelText('工作项项目标识')).toBeDisabled()
  await fireEvent.update(screen.getByLabelText('工作项标题'), '尚未保存')
  await view.rerender({ accessToken: 'token', selection: { tenant: 'a', project: 'p2', name: '项目二' } })
  expect(screen.getByLabelText('工作项项目标识')).toHaveValue('p1')
  expect(screen.getByText(/当前工作项尚未保存/)).toBeVisible()
})
