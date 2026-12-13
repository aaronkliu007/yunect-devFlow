import { fireEvent,render,screen,waitFor } from '@testing-library/vue'
import { afterEach,expect,it,vi } from 'vitest'
import LocalMemberCreate from '../src/components/LocalMemberCreate.vue'
afterEach(()=>vi.unstubAllGlobals())
it('continues a scoped member search and preserves results from earlier pages',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const cursor='00000000-0000-0000-0000-000000000001'
 const fetcher=vi.fn(async(path:string)=>path==='/api/v1/my/tenants'?{ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}:path.endsWith('/capability')?{ok:true,json:async()=>({canManage:true})}:path.includes('/search?')?{ok:true,json:async()=>path.includes('after=')?{items:[{id:'2',username:'dev-b',displayName:'张二',status:'ACTIVE'}],nextCursor:null,incomplete:false}:{items:[{id:'1',username:'dev-a',displayName:'张一',status:'ACTIVE'}],nextCursor:cursor,incomplete:true}}:{ok:true,json:async()=>({items:[],nextCursor:null})})
 vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}});await screen.findByLabelText('登录名');await fireEvent.click(screen.getByRole('button',{name:'成员列表'}));await fireEvent.update(screen.getByLabelText('查找成员'),'张');await fireEvent.click(screen.getByRole('button',{name:'查找'}));expect(await screen.findByText('张一')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'继续搜索'}));expect(await screen.findByText('张二')).toBeVisible();expect(screen.getByText('张一')).toBeVisible();expect(screen.queryByRole('button',{name:'继续搜索'})).not.toBeInTheDocument();expect(fetcher.mock.calls.some(([path])=>path.includes(`after=${cursor}`))).toBe(true)
})
it('creates an account with a display name and searches by name',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(options?.method==='POST')return {ok:true,json:async()=>({id:'1',username:'developer'})}
  if(path.includes('/search?'))return {ok:true,json:async()=>({items:[{id:'1',username:'developer',displayName:'林晓',status:'ACTIVE'}],nextCursor:'00000000-0000-0000-0000-000000000001',incomplete:true})}
  return {ok:true,json:async()=>({items:[],nextCursor:null})}
 });vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('显示名称（可选）'),'林晓');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026');await fireEvent.click(screen.getByRole('button',{name:'创建账号'}))
 expect(await screen.findByText(/账号 developer 已创建/)).toBeVisible();expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/local-members',expect.objectContaining({body:JSON.stringify({username:'developer',password:'DevFlow-2026',displayName:'林晓'})}))
 await fireEvent.click(screen.getByRole('button',{name:'成员列表'}));await fireEvent.update(screen.getByLabelText('查找成员'),'林晓');await fireEvent.click(screen.getByRole('button',{name:'查找'}));expect(await screen.findByText('林晓')).toBeVisible();expect(screen.getByText('developer')).toBeVisible();expect(screen.getByText(/搜索尚未结束/)).toBeVisible()
})
it('does not claim no match when the bounded search is incomplete',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path==='/api/v1/my/tenants'?{ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}:path.endsWith('/capability')?{ok:true,json:async()=>({canManage:true})}:path.includes('/search?')?{ok:true,json:async()=>({items:[],nextCursor:'00000000-0000-0000-0000-000000000001',incomplete:true})}:{ok:true,json:async()=>({items:[],nextCursor:null})}))
 render(LocalMemberCreate,{props:{accessToken:'token'}});await screen.findByLabelText('登录名');await fireEvent.click(screen.getByRole('button',{name:'成员列表'}));await fireEvent.update(screen.getByLabelText('查找成员'),'王');await fireEvent.click(screen.getByRole('button',{name:'查找'}));expect(await screen.findByText(/搜索尚未结束/)).toBeVisible();expect(screen.queryByText('未找到该成员')).not.toBeInTheDocument()
})
it('searches tenant members without paging through the directory',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(path.includes('/search?'))return {ok:true,json:async()=>({items:[{id:'1',username:'developer',status:'SUSPENDED'}],incomplete:false})}
  return {ok:true,json:async()=>({items:[],nextCursor:null})}
 })
 vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.click(screen.getByRole('button',{name:'成员列表'}))
 await fireEvent.update(screen.getByLabelText('查找成员'),'developer');await fireEvent.click(screen.getByRole('button',{name:'查找'}))
 expect(await screen.findByText('developer')).toBeVisible();expect(screen.getByText('已停用')).toBeVisible()
 expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/local-members/search?query=developer',expect.anything())
})
it('lets a new member search replace an in-flight list request',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!:(value:{ok:boolean;json:()=>Promise<unknown>})=>void
 const pending=new Promise<{ok:boolean;json:()=>Promise<unknown>}>(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(path.includes('/search?query=developer'))return {ok:true,json:async()=>({items:[{id:'2',username:'developer',status:'ACTIVE'}],incomplete:false})}
  if(path.endsWith('/local-members'))return pending
  throw Error('unexpected '+path)
 });vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.click(screen.getByRole('button',{name:'成员列表'}))
 await screen.findByText('加载中…');await fireEvent.update(screen.getByLabelText('查找成员'),'developer');await fireEvent.click(screen.getByRole('button',{name:'查找'}))
 expect(await screen.findByText('developer')).toBeVisible()
 finish({ok:true,json:async()=>({items:[{id:'1',username:'old-member',status:'ACTIVE'}],nextCursor:null})})
 await waitFor(()=>expect(screen.getByText('developer')).toBeVisible());expect(screen.queryByText('old-member')).not.toBeInTheDocument()
})
it.each(['network','server','invalid-response'])('warns that member creation may have succeeded after %s',async failure=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(options?.method==='POST'){
   if(failure==='network')throw new TypeError('network')
   if(failure==='server')return {ok:false,status:503}
   return {ok:true,status:201,json:async()=>{throw new Error('invalid json')}}
  }
  return {ok:true,json:async()=>({items:[{id:'1',username:'developer',status:'ACTIVE'}],nextCursor:null})}
 }))
 render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026');await fireEvent.click(screen.getByRole('button',{name:'创建账号'}))
 await screen.findByText(/结果未确认/)
 expect(screen.getByText(/成员列表/,{selector:'p'})).toHaveTextContent('重试前')
 await fireEvent.click(screen.getByRole('button',{name:'成员列表'}));expect(await screen.findByText('developer')).toBeVisible()
})
it.each([{status:503,expected:'添加结果未确认'},{status:400,expected:'添加失败'}])('distinguishes an uncertain add from a rejected add ($status)',async({status,expected})=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  return {ok:false,status}
 }))
 render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('添加方式'),'existing');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.click(screen.getByRole('button',{name:'添加到租户'}))
 expect(await screen.findByText(new RegExp(expected))).toBeVisible()
})
it('adds an existing account without asking for or sending its password',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}})};if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})};return {ok:true,status:201,json:async()=>({id:'1',username:'developer'})}})
 vi.stubGlobal('fetch',fetcher);render(LocalMemberCreate,{props:{accessToken:'token'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('添加方式'),'existing')
 expect(screen.queryByLabelText('初始密码')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.click(screen.getByRole('button',{name:'添加到租户'}))
 await screen.findByText(/账号 developer 已加入当前租户/)
 expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/local-members/existing',expect.objectContaining({method:'POST',body:JSON.stringify({username:'developer'})}))
})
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
it('clears member data and closes when the access token changes',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path==='/api/v1/my/tenants'
  ? {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'原租户'}],incomplete:false}})}
  : {ok:true,json:async()=>({canManage:true})}))
 const view=render(LocalMemberCreate,{props:{accessToken:'old'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026')
 await view.rerender({accessToken:'new'})
 expect(view.emitted('close')).toHaveLength(1);expect(view.emitted('context-changed')?.[0]).toEqual([false]);expect(screen.queryByLabelText('登录名')).not.toBeInTheDocument();expect(screen.queryByRole('option',{name:'原租户'})).not.toBeInTheDocument()
})
it('ignores an old create response after the access token changes',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 let finish!:(value:{ok:boolean;status:number})=>void
 const pending=new Promise<{ok:boolean;status:number}>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{
  if(path==='/api/v1/my/tenants')return {ok:true,json:async()=>({success:true,result:{items:[{id:{value:'t'},name:'原租户'}],incomplete:false}})}
  if(path.endsWith('/capability'))return {ok:true,json:async()=>({canManage:true})}
  if(options?.method==='POST')return pending
  throw Error('unexpected request '+path)
 }))
 const view=render(LocalMemberCreate,{props:{accessToken:'old'}})
 await screen.findByLabelText('登录名');await fireEvent.update(screen.getByLabelText('登录名'),'developer');await fireEvent.update(screen.getByLabelText('初始密码'),'DevFlow-2026');await fireEvent.click(screen.getByRole('button',{name:'创建账号'}))
 await view.rerender({accessToken:'new'});finish({ok:false,status:401})
 await waitFor(()=>expect(view.emitted('close')).toHaveLength(1));expect(view.emitted('context-changed')?.[0]).toEqual([true]);expect(view.emitted('session-expired')).toBeUndefined();expect(screen.queryByLabelText('初始密码')).not.toBeInTheDocument()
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
