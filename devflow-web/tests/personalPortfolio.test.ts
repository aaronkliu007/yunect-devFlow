import { afterEach, expect, it, vi } from 'vitest'
import { waitFor } from '@testing-library/vue'
import { loadPersonalPortfolio } from '../src/api/personalPortfolio'
afterEach(() => vi.unstubAllGlobals())
it('does not expose a project when its personal-work pagination repeats an item', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/mine')) return ok({ items: [{ id: { value: 'i' }, title: '任务', status: 'TODO' }], nextCursor: 'next' })
    return ok({ items: [{ id: { value: 'i' }, title: '任务', status: 'DONE' }], nextCursor: null })
  }))
  const result = await loadPersonalPortfolio('token', () => true)
  expect(result.incomplete).toBe(true)
  expect(result.items).toEqual([])
})
it('stops and drops a project when its personal-work cursor cycles', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const fetcher = vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    const next = path.endsWith('/mine') ? 'a' : path.endsWith('before=a') ? 'b' : 'a'
    return ok({ items: [{ id: { value: path }, title: '任务', status: 'TODO' }], nextCursor: next })
  })
  vi.stubGlobal('fetch', fetcher)
  const result = await loadPersonalPortfolio('token', () => true)
  expect(result.incomplete).toBe(true)
  expect(result.items).toEqual([])
  expect(fetcher.mock.calls.filter(([path]) => path.includes('/work-items/mine'))).toHaveLength(3)
})
it('collects paged work from authorized and accepted guest projects', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const responses: Record<string, unknown> = {
    '/api/v1/my/tenants': { items: [{ id: { value: 'home' } }], incomplete: false },
    '/api/v1/tenants/home/projects/page?limit=100': { items: [{ project: { localId: 'one' }, name: '项目一' }], nextCursor: 'one' },
    '/api/v1/tenants/home/projects/page?limit=100&after=one': { items: [{ project: { localId: 'two' }, name: '项目二' }], nextCursor: null },
    '/api/v1/tenants/home/invitations/page?limit=100': { items: [{ status: 'ACCEPTED', project: { tenantId: { value: 'other' }, localId: 'guest' } }, { status: 'PENDING', project: { tenantId: { value: 'other' }, localId: 'pending' } }], nextCursor: null },
    '/api/v1/tenants/home/projects/one/work-items/mine': { items: [{ id: { value: 'i1' }, title: '任务一', status: 'TODO' }], nextCursor: 'c1' },
    '/api/v1/tenants/home/projects/one/work-items/mine?before=c1': { items: [{ id: { value: 'i2' }, title: '任务二', status: 'DONE' }], nextCursor: null },
    '/api/v1/tenants/home/projects/two/work-items/mine': { items: [], nextCursor: null },
    '/api/v1/tenants/other/projects/guest/summary': { project: { tenantId: { value: 'other' }, localId: 'guest' }, name: '受邀交付项目' },
    '/api/v1/tenants/other/projects/guest/work-items/mine': { items: [{ id: { value: 'i1' }, title: '受邀任务', status: 'IN_PROGRESS' }], nextCursor: null },
  }
  vi.stubGlobal('fetch', vi.fn(async (path: string) => { if (!(path in responses)) throw new Error(`unexpected ${path}`); return ok(responses[path]) }))
  const result = await loadPersonalPortfolio('token', () => true)
  expect(result.items.map(item => [item.project.tenant, item.title])).toEqual([['home', '任务一'], ['home', '任务二'], ['other', '受邀任务']])
  expect(result.items[2]?.project.name).toBe('受邀交付项目')
  expect(result.incomplete).toBe(false)
})
it('removes earlier pages when access to a project is revoked', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: true })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/mine')) return ok({ items: [{ id: { value: 'secret' }, title: '已撤权', status: 'TODO' }], nextCursor: 'next' })
    return { ok: false, status: 403 }
  }))
  const result = await loadPersonalPortfolio('token', () => true)
  expect(result.items).toEqual([])
  expect(result.incomplete).toBe(true)
})
it('loads several projects concurrently with a bounded number of requests', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const pending: Array<(value: unknown) => void> = []
  const projects = Array.from({ length: 5 }, (_, n) => ({ project: { localId: `p${n}` }, name: `项目${n}` }))
  const mock = vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: projects, nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.includes('/p4/')) return ok({ items: [], nextCursor: null })
    return await new Promise(resolve => { pending.push(resolve) })
  })
  vi.stubGlobal('fetch', mock)
  const loading = loadPersonalPortfolio('token', () => true)
  await waitFor(() => expect(pending).toHaveLength(4))
  expect(mock.mock.calls.filter(call => call[0].includes('/work-items/mine'))).toHaveLength(4)
  for (const complete of pending) complete(ok({ items: [], nextCursor: null }))
  expect((await loading).incomplete).toBe(false)
  expect(mock.mock.calls.filter(call => call[0].includes('/work-items/mine'))).toHaveLength(5)
})
