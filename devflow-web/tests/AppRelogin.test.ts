import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'

const identity = vi.hoisted(() => ({ getUser: vi.fn(), signinRedirect: vi.fn(), removeUser: vi.fn() }))
vi.mock('../src/auth', () => ({ createIdentityClient: () => identity }))
vi.mock('../src/components/ProductShell.vue', () => ({ default: defineComponent({ emits: ['login-requested'], setup: (_, { emit }) => () => h('button', { onClick: () => emit('login-requested') }, '从草稿重新登录') }) }))
import App from '../src/App.vue'

afterEach(() => { vi.unstubAllGlobals(); vi.clearAllMocks() })

it('starts the identity login directly when the user chooses to reauthenticate from a draft', async () => {
  identity.getUser.mockResolvedValue({ access_token: 'token', expired: false })
  identity.signinRedirect.mockResolvedValue(undefined)
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { productVersion: 'test', modules: [], capabilities: [] } }) }))
  render(App)
  await fireEvent.click(await screen.findByRole('button', { name: '从草稿重新登录' }))
  expect(identity.signinRedirect).toHaveBeenCalledTimes(1)
})

it('keeps the workspace available when redirecting to login fails', async () => {
  identity.getUser.mockResolvedValue({ access_token: 'token', expired: false })
  identity.signinRedirect.mockRejectedValue(new Error('offline'))
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { productVersion: 'test', modules: [], capabilities: [] } }) }))
  render(App)
  await fireEvent.click(await screen.findByRole('button', { name: '从草稿重新登录' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无法打开登录页面')
  expect(screen.getByRole('button', { name: '从草稿重新登录' })).toBeVisible()
})
