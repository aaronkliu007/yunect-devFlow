import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProductShell from '../src/components/ProductShell.vue'

afterEach(()=>{vi.unstubAllGlobals();history.replaceState(null,'',location.pathname)})

it('warns in the workspace when a member creation was pending during a token change',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!:(value:{ok:boolean;status:number})=>void
 const pending=new Promise<{ok:boolean;status:number}>(resolve=>{finish=resolve})
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'},name:'研发中心'}],incomplete:false})
  if(path.endsWith('/local-members/capability'))return {ok:true,status:200,json:async()=>({canManage:true})}
  if(path.endsWith('/local-members')&&options?.method==='POST')return pending
  return ok({items:[],incomplete:false,nextCursor:null})
 }))
 const view=render(ProductShell,{props:{productVersion:'test',modules:['project'],capabilities:['project-directory'],projectName:'',projectIdentifier:'',accessToken:'old',showLogout:true}})
 await fireEvent.click(screen.getByRole('button',{name:'成员管理'}))
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026')
 await fireEvent.click(screen.getByRole('button',{name:'创建账号'}));await view.rerender({accessToken:'new'})
 expect(await screen.findByRole('alert')).toHaveTextContent('添加操作结果可能已生效')
 expect(screen.queryByLabelText('初始密码')).not.toBeInTheDocument()
 finish({ok:false,status:401});await waitFor(()=>expect(view.emitted('session-expired')).toBeUndefined())
})

it('warns in the workspace if a key creation was pending during a token change',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!:(value:{ok:boolean;status:number;json:()=>Promise<unknown>})=>void
 const pending=new Promise<{ok:boolean;status:number;json:()=>Promise<unknown>}>(resolve=>{finish=resolve})
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/local-auth/api-keys'&&options?.method==='POST')return pending
  if(path==='/api/local-auth/api-keys')return {ok:true,status:200,json:async()=>[]}
  return ok({items:[],incomplete:false,nextCursor:null})
 }))
 const view=render(ProductShell,{props:{productVersion:'test',modules:['project'],capabilities:['project-directory'],projectName:'',projectIdentifier:'',accessToken:'old',showLogout:true}})
 await fireEvent.click(screen.getByRole('button',{name:'账号管理'}));await fireEvent.click(screen.getByRole('button',{name:'API 密钥'}));await fireEvent.click(screen.getByRole('button',{name:'创建密钥'}));await view.rerender({accessToken:'new'})
 expect(await screen.findByRole('alert')).toHaveTextContent('密钥可能已生成');finish({ok:true,status:200,json:async()=>({secret:'dfk_old_secret'})})
 await waitFor(()=>expect(view.emitted('session-expired')).toBeUndefined());expect(screen.queryByLabelText('新建的 API 密钥')).not.toBeInTheDocument()
})
