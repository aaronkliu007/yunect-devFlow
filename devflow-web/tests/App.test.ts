import { render, screen, waitFor } from '@testing-library/vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '../src/App.vue'

describe('App assembly states', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('renders the assembly returned by the backend', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({
        success: true,
        result: {
          productVersion: '1.0.0-SNAPSHOT',
          modules: ['module-management', 'security', 'tenant', 'project', 'work-item'],
          capabilities: ['work-item-api'],
        },
      }),
    }))

    render(App)

    expect(screen.getByText('正在读取产品装配状态…')).toBeVisible()
    expect(await screen.findByRole('link', { name: '新建工作项' })).toBeVisible()
  })

  it('shows a recoverable error state when assembly loading fails', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('network unavailable')))

    render(App)

    expect(await screen.findByRole('alert')).toHaveTextContent('暂时无法读取产品装配状态')
    expect(screen.getByRole('button', { name: '重新加载' })).toBeVisible()
  })

  it('shows an honest empty state when no business module is assembled', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({
        success: true,
        result: {
          productVersion: '1.0.0-SNAPSHOT',
          modules: ['module-management', 'security', 'tenant'],
        },
      }),
    }))

    render(App)

    await waitFor(() => expect(screen.getByText('尚未装配业务模块')).toBeVisible())
  })
})
