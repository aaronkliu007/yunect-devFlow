import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectTimeActivities from '../src/components/ProjectTimeActivities.vue'

const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
afterEach(()=>sessionStorage.clear())
it('keeps the original request when a work type receipt does not match',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;let firstBody='',attempts=0
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/policy'))return ok({strict:false,version:0});if(options?.method==='POST'){const body=String(options.body);if(firstBody)expect(body).toBe(firstBody);else firstBody=body;const request=JSON.parse(body);return ok({...request,id:++attempts===1?'wrong-id':request.id,active:true,version:1})}return ok([])})
 vi.stubGlobal('fetch',fetcher);const view=render(ProjectTimeActivities,{props:{accessToken:token,tenant:'t',project:'p',canManage:true}})
 await screen.findByText('尚未配置工作类型。');await fireEvent.update(screen.getByLabelText('新增工作类型'),'设计');await fireEvent.click(screen.getByRole('button',{name:'添加类型'}))
 expect(await screen.findByText('添加结果尚未确认，请使用原请求重试。')).toBeVisible();expect(view.emitted('changed')).toBeUndefined();expect(sessionStorage.length).toBe(1)
 await fireEvent.click(screen.getByRole('button',{name:'重试添加'}));expect(await screen.findByText('工作类型已添加。')).toBeVisible();expect(attempts).toBe(2);expect(sessionStorage.length).toBe(0)
})
it('restores an uncertain creation in the same tab only after checking management permission',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;let original='';let postCount=0
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(path.endsWith('/policy'))return ok({strict:false,version:0});if(options?.method==='POST'){postCount++;const body=String(options.body);if(postCount===1){original=body;throw new Error('offline')}expect(body).toBe(original);return ok({...JSON.parse(body),active:true,version:1})}return ok([])});vi.stubGlobal('fetch',fetcher)
 const props={accessToken:token,tenant:'t',project:'p',canManage:true};const first=render(ProjectTimeActivities,{props});await screen.findByText('尚未配置工作类型。');await fireEvent.update(screen.getByLabelText('新增工作类型'),'设计');await fireEvent.click(screen.getByRole('button',{name:'添加类型'}));await screen.findByText('添加结果尚未确认，请使用原请求重试。');first.unmount()
 const second=render(ProjectTimeActivities,{props});expect(await screen.findByRole('button',{name:'重试添加'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true);await fireEvent.click(screen.getByRole('button',{name:'重试添加'}));expect(await screen.findByText('工作类型已添加。')).toBeVisible();expect(postCount).toBe(2);second.unmount()
})
it('does not restore an uncertain creation when management permission is absent',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:pending-time-activity:${JSON.stringify(['issuer','alice','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({id:'12345678-1234-1234-1234-123456789012',name:'保密配置'}));vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW']):path.endsWith('/policy')?ok({strict:false,version:0}):ok([])))
 render(ProjectTimeActivities,{props:{accessToken:token,tenant:'t',project:'p',canManage:true}});expect(await screen.findByText('项目管理权限已变化，无法恢复添加请求。')).toBeVisible();expect(screen.queryByDisplayValue('保密配置')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试添加'})).not.toBeInTheDocument()
})
it('allows project managers to add and disable a work type',async()=>{
 const id='12345678-1234-1234-1234-123456789012';let active=true;let exists=false
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/policy'))return ok({strict:false,version:0});if(options?.method==='POST'){exists=true;return ok({...JSON.parse(String(options.body)),active:true,version:1})}if(options?.method==='PUT'){active=false;return ok({id,name:'设计',active:false,version:2})}return ok(exists?[{id,name:'设计',active,version:active?1:2}]:[])}))
 render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}})
 await screen.findByText('尚未配置工作类型。');await fireEvent.update(screen.getByLabelText('新增工作类型'),'设计');await fireEvent.click(screen.getByRole('button',{name:'添加类型'}));await screen.findByText('设计');await fireEvent.click(screen.getByRole('button',{name:'停用 设计'}));await waitFor(()=>expect(screen.getByRole('button',{name:'启用 设计'})).toBeVisible())
})
it('enables strict policy only after at least one active type exists',async()=>{
 let strict=false;let version=0;const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/policy')){if(options?.method==='PUT'){const payload=JSON.parse(String(options.body));expect(payload).toEqual({expectedVersion:0,strict:true});strict=true;version=1}return ok({strict,version})}return ok([{id:'1',name:'设计',active:true,version:1}])});vi.stubGlobal('fetch',fetcher)
 render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}});const toggle=await screen.findByRole('button',{name:'启用规范录入'});await fireEvent.click(toggle);expect(await screen.findByRole('button',{name:'关闭规范录入'})).toBeVisible()
})
it('explains why the last active type cannot be disabled under strict policy',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/policy')?ok({strict:true,version:1}):ok([{id:'1',name:'研发',active:true,version:1}]));vi.stubGlobal('fetch',fetcher);render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}})
 const button=await screen.findByRole('button',{name:'停用 研发'});expect(button).toBeDisabled();expect(button).toHaveAttribute('title','规范录入下至少保留一个启用类型');expect(fetcher).toHaveBeenCalledTimes(2)
})
it('shows configuration history to the manager and can load older records',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.includes('/history')?(path.includes('before=9')?ok({items:[{id:8,action:'TYPE_CREATED',typeName:'研发',actorIssuer:'issuer',actorSubject:'alice',changedAt:'2026-11-22T01:00:00Z'}],nextBefore:null}):ok({items:[{id:9,action:'STRICT_ENABLED',typeName:null,actorIssuer:'issuer',actorSubject:'bob',changedAt:'2026-11-22T02:00:00Z'}],nextBefore:9})):path.endsWith('/policy')?ok({strict:true,version:1}):ok([{id:'1',name:'研发',active:true,version:1}]));vi.stubGlobal('fetch',fetcher)
 render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}});await screen.findByText('研发');await fireEvent.click(screen.getByRole('button',{name:'查看配置记录'}));expect(await screen.findByText(/开启规范录入/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多配置记录'}));expect(await screen.findByText(/创建类型：研发/)).toBeVisible()
})
it('clears the policy and history when management access is revoked during a change',async()=>{
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>options?.method==='PUT'?{ok:false,status:403}:path.includes('/history')?ok({items:[{id:1,action:'TYPE_CREATED',typeName:'敏感类型',actorIssuer:'issuer',actorSubject:'alice',changedAt:'2026-11-22T01:00:00Z'}],nextBefore:null}):path.endsWith('/policy')?ok({strict:false,version:0}):ok([{id:'1',name:'敏感类型',active:true,version:1}]));vi.stubGlobal('fetch',fetcher)
 render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}});await screen.findByText('敏感类型');await fireEvent.click(screen.getByRole('button',{name:'查看配置记录'}));await screen.findByText(/创建类型：敏感类型/);await fireEvent.click(screen.getByRole('button',{name:'停用 敏感类型'}));await screen.findByText('项目权限已变化，请重新进入项目。');expect(screen.queryByText(/创建类型：敏感类型/)).not.toBeInTheDocument();expect(screen.queryByText('规范录入：未开启')).not.toBeInTheDocument()
})
it('discards a delayed directory when project permission is revoked',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>delayed));const view=render(ProjectTimeActivities,{props:{accessToken:'token',tenant:'t',project:'p',canManage:true}})
 await view.rerender({canManage:false});finish(ok([{id:'a',name:'保密类型',active:true,version:1}]));await new Promise(resolve=>setTimeout(resolve,20));expect(screen.queryByText('保密类型')).not.toBeInTheDocument()
})
