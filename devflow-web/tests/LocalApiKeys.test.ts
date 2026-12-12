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
  await screen.findByRole('button',{name:'撤销 msgFlow id-1'})
  expect(screen.getByTitle('查看工作项')).toBeVisible()
  await fireEvent.click(screen.getByRole('checkbox',{name:'测试用例'}))
  await fireEvent.click(screen.getByRole('checkbox',{name:'创建工作项'}))
  await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}))
  expect(await screen.findByLabelText('新建的 API 密钥')).toHaveValue('dfk_secret')
  expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys',expect.objectContaining({method:'POST'}))
  const request=fetcher.mock.calls.find(([,options])=>options?.method==='POST')?.[1]
  expect(JSON.parse(String(request?.body)).scopes).toContain('test-cases:read')
  expect(JSON.parse(String(request?.body)).scopes).toContain('work-items:write')
  await fireEvent.click(await screen.findByRole('button',{name:'撤销 msgFlow id-1'}))
  await waitFor(()=>expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys/id-1',expect.objectContaining({method:'DELETE'})))
})

it('allows explicitly granting requirement creation without granting it by default',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>({ok:true,status:200,json:async()=>init?.method==='POST'?{id:'id-2',secret:'dfk_secret'}:[]}));vi.stubGlobal('fetch',fetcher)
 render(LocalApiKeys,{props:{accessToken:'session'}});const write=screen.getByRole('checkbox',{name:'创建需求'});expect(write).not.toBeChecked();await fireEvent.click(write);await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));await screen.findByLabelText('新建的 API 密钥');const request=fetcher.mock.calls.find(([,options])=>options?.method==='POST')?.[1];expect(JSON.parse(String(request?.body)).scopes).toContain('requirements:write')
})

it('clears an issued secret when the access token changes',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>({ok:true,status:200,json:async()=>init?.method==='POST'?{id:'id-2',secret:'dfk_secret'}:[]})))
 const view=render(LocalApiKeys,{props:{accessToken:'old'}});await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));await screen.findByLabelText('新建的 API 密钥')
 await view.rerender({accessToken:'new'});expect(screen.queryByLabelText('新建的 API 密钥')).not.toBeInTheDocument();expect(view.emitted('context-changed')?.[0]).toEqual(['issued']);expect(view.emitted('close')).toHaveLength(1)
})

it('ignores a late key response after the access token changes',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!:(value:{ok:boolean;status:number;json:()=>Promise<unknown>})=>void
 const pending=new Promise<{ok:boolean;status:number;json:()=>Promise<unknown>}>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>init?.method==='POST'?pending:{ok:true,status:200,json:async()=>[]}))
 const view=render(LocalApiKeys,{props:{accessToken:'old'}});await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));expect(screen.getByRole('button',{name:'关闭'})).toBeDisabled()
 await view.rerender({accessToken:'new'});finish({ok:true,status:200,json:async()=>({secret:'dfk_old_secret'})})
 await waitFor(()=>expect(view.emitted('context-changed')?.[0]).toEqual(['create']));expect(screen.queryByLabelText('新建的 API 密钥')).not.toBeInTheDocument();expect(view.emitted('session-expired')).toBeUndefined()
})

it('warns that a lost create response may have issued a key',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>{if(init?.method==='POST')throw new TypeError('network');return {ok:true,status:200,json:async()=>[]}}))
 render(LocalApiKeys,{props:{accessToken:'session'}});await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));expect(await screen.findByRole('alert')).toHaveTextContent('密钥可能已生成')
})

it('refreshes the list after an uncertain creation and can revoke the key',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}});vi.stubGlobal('confirm',()=>true)
 let issued=false,revoked=false
 const key={id:'orphan',name:'msgFlow',scopes:['work-items:read'],expiresAt:'2026-12-31T00:00:00Z',status:'ACTIVE'}
 const fetcher=vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>{
  if(init?.method==='POST'){issued=true;throw new TypeError('lost response')}
  if(init?.method==='DELETE'){revoked=true;return {ok:true,status:204}}
  return {ok:true,status:200,json:async()=>issued&&!revoked?[key]:[]}
 });vi.stubGlobal('fetch',fetcher)
 render(LocalApiKeys,{props:{accessToken:'session'}});await screen.findByText('暂无密钥');await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));await screen.findByText(/密钥可能已生成/)
 await fireEvent.click(screen.getByRole('button',{name:'刷新密钥列表'}));await screen.findByRole('button',{name:'撤销 msgFlow orphan'});await fireEvent.click(screen.getByRole('button',{name:'撤销 msgFlow orphan'}))
 await waitFor(()=>expect(screen.getByText('暂无密钥')).toBeVisible());expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys/orphan',expect.objectContaining({method:'DELETE'}))
})

it('distinguishes same-named keys before revocation',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const confirm=vi.fn(()=>true);vi.stubGlobal('confirm',confirm)
 const keys=['first-id','second-id'].map((id,index)=>({id,name:'msgFlow',scopes:['work-items:read'],createdAt:`2026-12-12T12:00:0${index}Z`,expiresAt:'2027-01-11T12:00:00Z',status:'ACTIVE'}))
 const fetcher=vi.fn(async(_url:RequestInfo|URL,init?:RequestInit)=>init?.method==='DELETE'?{ok:true,status:204}:{ok:true,status:200,json:async()=>keys});vi.stubGlobal('fetch',fetcher)
 render(LocalApiKeys,{props:{accessToken:'session'}});await screen.findByRole('button',{name:'撤销 msgFlow second-id'})
 expect(screen.getByTitle(/密钥标识：first-id/)).toBeVisible();expect(screen.getByTitle(/密钥标识：second-id/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'撤销 msgFlow second-id'}));expect(confirm).toHaveBeenCalledWith(expect.stringContaining('密钥标识：second-id'));expect(fetcher).toHaveBeenCalledWith('/api/local-auth/api-keys/second-id',expect.objectContaining({method:'DELETE'}))
})

it('does not claim there are no keys when the list could not be loaded',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async()=>{throw new TypeError('network')}));render(LocalApiKeys,{props:{accessToken:'session'}})
 await screen.findByRole('alert');expect(screen.queryByText('暂无密钥')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'刷新密钥列表'})).toBeEnabled()
})
