import { afterEach, expect, it, vi } from 'vitest'
import { loadPersonalPortfolio } from '../src/api/personalPortfolio'
afterEach(() => vi.unstubAllGlobals())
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
    '/api/v1/tenants/other/projects/guest/work-items/mine': { items: [{ id: { value: 'i1' }, title: '受邀任务', status: 'IN_PROGRESS' }], nextCursor: null },
  }
  vi.stubGlobal('fetch', vi.fn(async (path: string) => { if (!(path in responses)) throw new Error(`unexpected ${path}`); return ok(responses[path]) }))
  const result = await loadPersonalPortfolio('token', () => true)
  expect(result.items.map(item => [item.project.tenant, item.title])).toEqual([['home', '任务一'], ['home', '任务二'], ['other', '受邀任务']])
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
