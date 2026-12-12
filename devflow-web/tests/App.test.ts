import { render, screen, waitFor } from '@testing-library/vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../src/App.vue'
beforeEach(() => { vi.stubEnv('VITE_LOCAL_AUTH','false'); history.replaceState(null,'',location.pathname) })
afterEach(() => { vi.unstubAllGlobals();vi.unstubAllEnvs() })
describe('App loading states', () => {
  it('opens the workbench after reading available capabilities', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok:true, json:async()=>({success:true,result:{productVersion:'1.0',modules:['project','work-item'],capabilities:['work-item-api']}}) }))
    render(App)
    expect(screen.getByText('正在加载工作空间…')).toBeVisible()
    expect(await screen.findByRole('heading',{name:'工作台'})).toBeVisible()
    expect(screen.queryByText(/装配/)).not.toBeInTheDocument()
  })
  it('shows a recoverable, user-facing error when loading fails', async () => {
    vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')))
    render(App)
    expect(await screen.findByRole('alert')).toHaveTextContent('暂时无法加载工作空间')
    expect(screen.getByRole('button',{name:'重新加载'})).toBeVisible()
  })
  it('does not fabricate an empty task count when work items are unavailable',async()=>{
    vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{productVersion:'1.0',modules:['tenant']}})}))
    render(App)
    await waitFor(()=>expect(screen.getByText('工作项暂不可用')).toBeVisible())
  })
})
