import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'

const identity = vi.hoisted(() => ({ getUser: vi.fn(), signinRedirect: vi.fn(), signinRedirectCallback: vi.fn(), removeUser: vi.fn() }))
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

it('restores a validated work item link after the identity callback',async()=>{
 const hash='#/work-item?tenant=t&project=p&id=123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:login-work-item-link',hash);history.replaceState(null,'','/oidc-callback?code=one');identity.signinRedirectCallback.mockResolvedValue(undefined);identity.getUser.mockResolvedValue({access_token:'token',expired:false});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{productVersion:'test',modules:[],capabilities:[]}})}));render(App);await screen.findByRole('button',{name:'从草稿重新登录'});expect(location.hash).toBe(hash);expect(sessionStorage.getItem('devflow:login-work-item-link')).toBeNull();history.replaceState(null,'','/')
})

it.each(['requirement','test-case','design-artifact'] as const)('restores a %s link after identity login',async kind=>{const hash=`#/${kind}?tenant=t&project=p&id=123e4567-e89b-42d3-a456-426614174000`;sessionStorage.setItem('devflow:login-work-item-link',hash);history.replaceState(null,'','/oidc-callback?code=one');identity.signinRedirectCallback.mockResolvedValue(undefined);identity.getUser.mockResolvedValue({access_token:'token',expired:false});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{productVersion:'test',modules:[],capabilities:[]}})}));render(App);await screen.findByRole('button',{name:'从草稿重新登录'});expect(location.hash).toBe(hash);history.replaceState(null,'','/')})

it('restores a discussion draft after login without putting its content in the link',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',hash=`#/discussion-draft?tenant=t&project=p&id=${id}`
 sessionStorage.setItem('devflow:login-work-item-link',hash);history.replaceState(null,'','/oidc-callback?code=one')
 identity.signinRedirectCallback.mockResolvedValue(undefined);identity.getUser.mockResolvedValue({access_token:'token',expired:false})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/completion') ? {ok:false,status:404} : url.endsWith('/summary') ? {ok:true,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'t'},localId:'p'}}})} : url.includes('/discussion-drafts/')
   ? {ok:true,json:async()=>({id,project:{tenantId:{value:'t'},localId:'p'},text:'讨论内容',conversationId:'room',messageIds:['m1']})}
   : {ok:true,json:async()=>({success:true,result:{productVersion:'test',modules:[],capabilities:[]}})}))
 render(App);expect(await screen.findByLabelText('工作说明')).toHaveValue('讨论内容');expect(location.hash).toBe(hash);expect(location.href).not.toContain('讨论内容');history.replaceState(null,'','/')
})
