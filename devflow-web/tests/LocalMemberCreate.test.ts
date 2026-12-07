import { fireEvent,render,screen,waitFor } from '@testing-library/vue'
import { afterEach,expect,it,vi } from 'vitest'
import LocalMemberCreate from '../src/components/LocalMemberCreate.vue'
afterEach(()=>vi.unstubAllGlobals())
it('lets a tenant administrator create a local member',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})};if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})};return {ok:true,status:201,json:async()=>({id:'1',username:JSON.parse(String(options?.body)).username})}})
 vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026');await fireEvent.click(screen.getByRole('button',{name:'创建账号'}))
 await waitFor(()=>expect(screen.getByRole('status')).toHaveTextContent('账号 developer 已创建'))
 expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/local-members',expect.objectContaining({method:'POST'}));expect(screen.getByLabelText('初始密码')).toHaveValue('')
})
it('distinguishes a pending or failed permission check from a denial',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!: (value: {ok:boolean;status:number})=>void
 const capability=new Promise<{ok:boolean;status:number}>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path==='/api/v1/my/tenants'
   ? {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
   : capability))
 render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByText('正在检查成员管理权限…')
 expect(screen.queryByText('当前账号没有该租户的成员管理权限。')).not.toBeInTheDocument()
 finish({ok:false,status:503})
 await screen.findByText('无法检查成员管理权限。')
 expect(screen.queryByText('当前账号没有该租户的成员管理权限。')).not.toBeInTheDocument()
})
it('ignores a previous tenant permission response after changing tenants',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!: (value: {ok:boolean;json:()=>Promise<{canManage:boolean}>})=>void
 const first=new Promise<{ok:boolean;json:()=>Promise<{canManage:boolean}>}>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'a'},name:'甲'},{id:{value:'b'},name:'乙'}],incomplete:false}})}
  return path.includes('/a/')?first:{ok:true,json:async()=>({canManage:false})}
 }))
 render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByRole('option',{name:'甲'})
 await fireEvent.update(screen.getByLabelText('租户'),'a')
 await screen.findByText('正在检查成员管理权限…')
 await fireEvent.update(screen.getByLabelText('租户'),'b')
 await screen.findByText('当前账号没有该租户的成员管理权限。')
 finish({ok:true,json:async()=>({canManage:true})})
 await waitFor(()=>expect(screen.queryByLabelText('登录名')).not.toBeInTheDocument())
 expect(screen.getByText('当前账号没有该租户的成员管理权限。')).toBeVisible()
})
it('lists tenant members and suspends only after confirmation',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('confirm',()=>true)
 const member={id:'123e4567-e89b-42d3-a456-426614174000',username:'developer',status:'ACTIVE'}
 let deny=false
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(options?.method==='POST'){if(deny)return {ok:false,status:403};member.status=path.endsWith('/restore')?'ACTIVE':'SUSPENDED';return {ok:true,status:204}}
  return {ok:true,json:async()=>({items:[{...member}],nextCursor:null})}
 })
 vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.click(screen.getByRole('button',{name:'成员列表'}))
 expect(await screen.findByText('developer')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'停用 developer'}))
 await waitFor(()=>expect(screen.getByText('已停用')).toBeVisible())
 expect(fetcher).toHaveBeenCalledWith(`/api/v1/tenants/t/local-members/${member.id}/suspend`,expect.objectContaining({method:'POST'}))
 await fireEvent.click(screen.getByRole('button',{name:'恢复 developer'}));await waitFor(()=>expect(screen.getByText('正常')).toBeVisible())
 deny=true;await fireEvent.click(screen.getByRole('button',{name:'停用 developer'}));await screen.findByText('当前账号没有该租户的成员管理权限。')
 expect(screen.queryByText('developer')).not.toBeInTheDocument()
})
it('keeps a draft in its original tenant unless the administrator confirms switching',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const confirm=vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true);vi.stubGlobal('confirm',confirm)
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path==='/api/v1/my/tenants'
  ? {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'a'},name:'甲'},{id:{value:'b'},name:'乙'}],incomplete:false}})}
  : {ok:true,json:async()=>({canManage:true})}))
 render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByRole('option',{name:'甲'});await fireEvent.update(screen.getByLabelText('租户'),'a')
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026')
 await fireEvent.update(screen.getByLabelText('租户'),'b')
 expect(screen.getByLabelText('租户')).toHaveValue('a');expect(screen.getByLabelText('登录名')).toHaveValue('developer')
 await fireEvent.update(screen.getByLabelText('租户'),'b')
 await waitFor(()=>expect(screen.getByLabelText('租户')).toHaveValue('b'))
 await screen.findByLabelText('登录名');expect(screen.getByLabelText('登录名')).toHaveValue('');expect(screen.getByLabelText('初始密码')).toHaveValue('')
})
