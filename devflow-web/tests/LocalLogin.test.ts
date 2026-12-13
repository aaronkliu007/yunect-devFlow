import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import App from '../src/App.vue'

beforeEach(() => { vi.stubEnv('VITE_LOCAL_AUTH','true'); sessionStorage.clear(); HTMLDialogElement.prototype.showModal=function(){this.setAttribute('open','')} })
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); sessionStorage.clear() })

it('signs in locally, opens the workbench and logs out', async () => {
  const token='a'.repeat(43)
  const fetcher=vi.fn(async (input: RequestInfo | URL) => {
    const url=String(input)
    if (url.endsWith('/api/local-auth/login')) return {ok:true,json:async()=>({token})}
    if (url.endsWith('/api/local-auth/me')) return {ok:true,json:async()=>({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'})}
    if (url.endsWith('/api/local-auth/profile')) return {ok:true,json:async()=>({displayName:'林晓'})}
    if (url.endsWith('/api/local-auth/logout')) return {ok:true,status:204}
    return {ok:true,json:async()=>({success:true,result:{productVersion:'1.0',modules:['tenant'],capabilities:[]}})}
  })
  vi.stubGlobal('fetch',fetcher)
  render(App)
  await fireEvent.update(await screen.findByLabelText('账号'),'alice')
  await fireEvent.update(screen.getByLabelText('密码'),'DevFlow-test-2026')
  await fireEvent.click(screen.getByRole('button',{name:'登录'}))
  expect(await screen.findByRole('heading',{name:'工作台'})).toBeVisible()
  expect(sessionStorage.getItem('devflow:local-token')).toBe(token)
  expect(JSON.parse(sessionStorage.getItem('devflow:local-identity')!)).toEqual({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'})
  expect(screen.queryByRole('button',{name:'修改密码'})).not.toBeInTheDocument()
  await fireEvent.click(screen.getByText('账号管理'));await fireEvent.click(screen.getByRole('button',{name:'个人资料'}));expect(await screen.findByDisplayValue('林晓')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'关闭'}))
  window.history.replaceState(null,'','#/work-items')
  await fireEvent.click(screen.getByText('账号管理'))
  await fireEvent.click(screen.getByRole('button',{name:'退出登录'}))
  await waitFor(()=>expect(screen.getByLabelText('账号')).toBeVisible())
  expect(sessionStorage.getItem('devflow:local-token')).toBeNull()
  expect(sessionStorage.getItem('devflow:local-identity')).toBeNull()
  expect(window.location.hash).toBe('#/my-work')
  expect(fetcher).toHaveBeenCalledWith('/api/local-auth/logout',expect.objectContaining({method:'POST'}))
})
it('keeps the current route when logout fails',async()=>{
 const token='a'.repeat(43);sessionStorage.setItem('devflow:local-token',token)
 vi.stubGlobal('fetch',vi.fn(async(input:RequestInfo|URL)=>{const url=String(input);if(url.endsWith('/api/local-auth/logout'))return {ok:false,status:500};if(url.endsWith('/api/local-auth/me'))return {ok:true,json:async()=>({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'})};return {ok:true,json:async()=>({success:true,result:{productVersion:'1.0',modules:['tenant'],capabilities:[]}})}}))
 window.history.replaceState(null,'','#/my-work');render(App);await screen.findByRole('heading',{name:'工作台'});window.history.replaceState(null,'','#/work-items');await fireEvent.click(screen.getByText('账号管理'));await fireEvent.click(screen.getByRole('button',{name:'退出登录'}));expect(await screen.findByText('退出失败，请重试。')).toBeVisible();expect(window.location.hash).toBe('#/work-items');expect(sessionStorage.getItem('devflow:local-token')).toBe(token)
})
