import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import LocalApiKeys from '../src/components/LocalApiKeys.vue'

afterEach(()=>vi.unstubAllGlobals())
it('creates a scoped key, shows its secret once, and revokes it',async()=>{
  Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
  vi.stubGlobal('confirm',()=>true)
  const key={id:'id-1',name:'msgFlow',scopes:['work-items:read'],expiresAt:'2026-12-31T00:00:00Z',status:'ACTIVE'}
  const fetcher=vi.fn(async (_url:RequestInfo|URL,init?:RequestInit)=>({ok:true,status:200,json:async()=>init?.method==='POST'?{id:'id-1',secret:'dfk_secret'}:[key]}))
  vi.stubGlobal('fetch',fetcher)
  render(LocalApiKeys,{props:{accessToken:'session'}})
  await screen.findByRole('button',{name:'撤销'})
  await fireEvent.click(screen.getByRole('checkbox',{name:'测试用例'}))
  await fireEvent.click(screen.getByRole('checkbox',{name:'创建工作项'}))
  await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}))
  expect(await screen.findByLabelText('新建的 API 密钥')).toHaveValue('dfk_secret')
  expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys',expect.objectContaining({method:'POST'}))
  const request=fetcher.mock.calls.find(([,options])=>options?.method==='POST')?.[1]
  expect(JSON.parse(String(request?.body)).scopes).toContain('test-cases:read')
  expect(JSON.parse(String(request?.body)).scopes).toContain('work-items:write')
  await fireEvent.click(await screen.findByRole('button',{name:'撤销'}))
  await waitFor(()=>expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys/id-1',expect.objectContaining({method:'DELETE'})))
})

it('allows explicitly granting requirement creation without granting it by default',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>({ok:true,status:200,json:async()=>init?.method==='POST'?{id:'id-2',secret:'dfk_secret'}:[]}));vi.stubGlobal('fetch',fetcher)
 render(LocalApiKeys,{props:{accessToken:'session'}});const write=screen.getByRole('checkbox',{name:'创建需求'});expect(write).not.toBeChecked();await fireEvent.click(write);await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));await screen.findByLabelText('新建的 API 密钥');const request=fetcher.mock.calls.find(([,options])=>options?.method==='POST')?.[1];expect(JSON.parse(String(request?.body)).scopes).toContain('requirements:write')
})
