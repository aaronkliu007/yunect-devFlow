import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import RequirementWorkspace from '../src/components/RequirementWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

it('previews the original and edited requirement before confirming a versioned update', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const original = { id: 'r1', version: 3, title: '身份核验', description: '原始条件' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([original])).mockResolvedValueOnce(ok({ ...original, version: 4 })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 身份核验' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '经确认的新条件')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  expect(screen.getByText('原内容：原始条件')).toBeVisible()
  expect(screen.getByText('修改后内容：经确认的新条件')).toBeVisible()
  expect(fetchMock).toHaveBeenCalledTimes(1)
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toMatchObject({ expectedVersion: 3, description: '经确认的新条件' }))
})

it('requires previewing again when a draft changes after review', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 1, title: '需求', description: '原始' }])))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '第一次修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  expect(screen.getByRole('button', { name: '确认保存修改' })).toBeVisible()
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '再次修改')
  expect(screen.queryByRole('button', { name: '确认保存修改' })).not.toBeInTheDocument()
})

it('does not offer a new version when no requirement fields have changed', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 1, title: '需求', description: '原始' }])))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求' }))
  expect(screen.getByRole('button', { name: '预览修改' })).toBeDisabled()
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '新的说明')
  expect(screen.getByRole('button', { name: '预览修改' })).toBeEnabled()
})

it('opens manual decomposition only with task permissions and protects the unfinished draft', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(ok([{ id: 'r1', version: 2, title: '身份核验', description: '范围' }])))
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分解任务 身份核验' }))
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口开发')
  expect((view.container.textContent ?? '')).toContain('第 2 版')
  expect(view.getByRole('button', { name: '查看需求' })).toBeDisabled()
})

it('forwards the project scope when a decomposition request may change work items', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([{ id: 'r1', version: 2, title: '需求', description: '范围' }]))
    .mockImplementationOnce(async (_url, options) => ok(JSON.parse(options.body as string).tasks.map((task: { id: string }) => ({ id: task.id, outcome: 'LINKED' }))))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', manualDecompositionEnabled: true, selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '分解任务 需求' }))
  await fireEvent.update(screen.getByLabelText('候选任务'), '实现接口')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  await waitFor(() => expect(view.emitted()['tasks-may-have-changed']?.[0]).toEqual([{ tenant: 'a', project: 'p' }]))
})

it('creates and edits requirements without an AI service', async () => {
  const response = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const original = { id: 'r1', version: 1, title: '需求一', description: '初始内容' }
  const updated = { ...original, version: 2, title: '需求一修订' }
  const fetchMock = vi.fn().mockResolvedValueOnce(response(original)).mockResolvedValueOnce(response([original]))
    .mockResolvedValueOnce(response(updated)).mockResolvedValueOnce(response([updated]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '需求一')
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '初始内容')
  await fireEvent.click(screen.getByRole('button', { name: '创建需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求一' }))
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '需求一修订')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(screen.getByText('需求一修订')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedVersion: 1, title: '需求一修订' })
})

it('preserves an edited draft when another user has already changed the requirement', async () => {
  const response = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(response([{ id: 'r1', version: 1, title: '需求一', description: '旧内容' }]))
    .mockResolvedValueOnce({ ok: false, status: 409 }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 需求一' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '尚未保存的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('已发生变化')
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('尚未保存的修改')
})

it('allows viewing but does not show editing controls to a read-only guest', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [{ id: 'r1', version: 1, title: '只读需求', description: '' }] }) }))
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目', permissions: ['VIEW'] } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  expect(await screen.findByText('只读需求')).toBeVisible()
  expect(screen.queryByRole('button', { name: '创建需求' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '编辑 只读需求' })).not.toBeInTheDocument()
})

it('compares a conflicted edit and rebases unchanged fields onto the latest version', async () => {
  const ok = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const old = { id: 'r1', version: 1, title: '原始标题', description: '原始内容' }
  const latest = { ...old, version: 2, title: '同事的新标题' }
  const fetchMock = vi.fn().mockResolvedValueOnce(ok([old])).mockResolvedValueOnce({ ok: false, status: 409 })
    .mockResolvedValueOnce(ok([old, latest])).mockResolvedValueOnce(ok({ ...latest, version: 3, description: '我的修改' })).mockResolvedValueOnce(ok([]))
  vi.stubGlobal('fetch', fetchMock)
  render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.click(screen.getByRole('button', { name: '查看需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '编辑 原始标题' }))
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新需求' }))
  expect(await screen.findByText('同事的新标题')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '基于最新版本继续编辑' }))
  expect(screen.getByLabelText('需求管理标题')).toHaveValue('同事的新标题')
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '预览修改' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认保存修改' }))
  await waitFor(() => expect(JSON.parse(fetchMock.mock.calls[3]?.[1].body as string)).toMatchObject({ expectedVersion: 2, title: '同事的新标题', description: '我的修改' }))
})

it('keeps a copyable creation draft and its request id when the session expires', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 401 }))
  const view = render(RequirementWorkspace, { props: { accessToken: 'token', selection: { tenant: 'a', project: 'p', name: '项目' } } })
  await fireEvent.update(screen.getByLabelText('需求管理标题'), '尚未保存的需求')
  await fireEvent.update(screen.getByLabelText('需求管理内容'), '草稿正文')
  await fireEvent.click(screen.getByRole('button', { name: '创建需求' }))
  expect((await screen.findByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('草稿正文')
  expect((screen.getByLabelText('未保存需求草稿') as HTMLTextAreaElement).value).toContain('requestId')
  expect(view.emitted()['session-expired']).toBeUndefined()
  await fireEvent.click(screen.getByRole('button', { name: '重新登录' }))
  expect(view.emitted()['session-expired']).toHaveLength(1)
})
