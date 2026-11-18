import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProjectWorkspace from '../src/components/ProjectWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

it('lists only returned projects and emits the selected project', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(respond([{ project: { tenantId: { value: 'a' }, localId: 'p1' }, name: '交付项目' }])))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 交付项目' }))
  const selections = view.emitted('select') as unknown as Array<[unknown]> | undefined
  expect(selections?.[0]?.[0]).toEqual({ tenant: 'a', project: 'p1', name: '交付项目' })
})

it('loads the member version before saving permissions', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn()
    .mockResolvedValueOnce(respond([{ project: { tenantId: { value: 'a' }, localId: 'p1' }, name: '项目一' }]))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW'], revision: 3 }))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW', 'CREATE_WORK_ITEM'], revision: 4 }))
  vi.stubGlobal('fetch', fetchMock)
  render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目一' }))
  await fireEvent.update(screen.getByLabelText('成员身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('成员账号标识'), 'bob')
  expect(screen.getByRole('button', { name: '保存成员权限' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询成员权限' }))
  await fireEvent.click(await screen.findByLabelText('创建工作项'))
  await fireEvent.click(screen.getByRole('button', { name: '保存成员权限' }))
  await waitFor(() => expect(screen.getByText('成员权限已保存')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedRevision: 3, issuer: 'issuer', subject: 'bob' })
})

it('does not change the selected project when another form cannot switch safely', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(respond([{ project: { localId: 'p2' }, name: '项目二' }])))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token', allowSelection: () => false } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目二' }))
  expect(view.emitted('select')).toBeUndefined()
  expect(screen.getByRole('alert')).toHaveTextContent('尚有未保存内容')
  expect(screen.queryByText('成员权限 · 项目二')).not.toBeInTheDocument()
})

it('protects unsaved member permission edits from an accidental context change', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond([{ project: { localId: 'p1' }, name: '项目一' }, { project: { localId: 'p2' }, name: '项目二' }]))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW'], revision: 1 })))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目一' }))
  await fireEvent.update(screen.getByLabelText('成员身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('成员账号标识'), 'bob')
  await fireEvent.click(screen.getByRole('button', { name: '查询成员权限' }))
  await fireEvent.click(await screen.findByLabelText('创建工作项'))
  expect(screen.getByLabelText('成员账号标识')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '选择 项目二' }))
  expect((view.emitted('select') as unknown[]).length).toBe(1)
  expect(screen.getByRole('alert')).toHaveTextContent('权限尚未保存')
  await fireEvent.click(screen.getByRole('button', { name: '撤销未保存的更改' }))
  expect(screen.getByLabelText('成员账号标识')).not.toBeDisabled()
})
