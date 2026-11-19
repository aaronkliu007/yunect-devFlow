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
