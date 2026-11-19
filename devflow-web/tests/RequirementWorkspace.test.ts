import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import RequirementWorkspace from '../src/components/RequirementWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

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
  await fireEvent.click(screen.getByRole('button', { name: '保存修改' }))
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
  await fireEvent.click(screen.getByRole('button', { name: '保存修改' }))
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
  await fireEvent.click(screen.getByRole('button', { name: '保存修改' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看最新需求' }))
  expect(await screen.findByText('同事的新标题')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '基于最新版本继续编辑' }))
  expect(screen.getByLabelText('需求管理标题')).toHaveValue('同事的新标题')
  expect(screen.getByLabelText('需求管理内容')).toHaveValue('我的修改')
  await fireEvent.click(screen.getByRole('button', { name: '保存修改' }))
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
