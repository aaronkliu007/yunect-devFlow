import {afterEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import PersonalQuickStart from '../src/components/PersonalQuickStart.vue'
import {clearQuickStatuses} from '../src/quickStatusMemory'

const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
const item={id:{value:'task-id'},title:'处理需求',status:'TODO' as const,type:'TASK' as const,project:{tenant:'tenant',project:'project',name:'项目'}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const receipt=(path:string,options?:RequestInit)=>{const body=JSON.parse(String(options?.body)),parts=path.split('/');return {id:{value:decodeURIComponent(parts[parts.length-2]!)},status:body.status,version:body.expectedVersion+1}}

it('retains an in-memory uncertain request after a status refresh when browser storage is unavailable',async()=>{
 const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw Error('storage disabled')});const requests:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(String(options.body));if(requests.length===1)throw Error('lost');return ok(receipt(path,options))}return ok({version:requests.length?4:3,status:requests.length?'IN_PROGRESS':'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 try{const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByText(/操作结果未确认/);await view.rerender({item:{...item,status:'IN_PROGRESS'}});await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));expect(requests[1]).toBe(requests[0])}finally{storage.mockRestore()}
})
it('retains the original request when the task row is remounted and browser storage is unavailable',async()=>{
 const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw Error('storage disabled')});const requests:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(String(options.body));if(requests.length===1)throw Error('lost');return ok(receipt(path,options))}return ok({version:requests.length?4:3,status:requests.length?'IN_PROGRESS':'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 try{const first=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByText(/操作结果未确认/);first.unmount();const warning=new Event('beforeunload',{cancelable:true});window.dispatchEvent(warning);expect(warning.defaultPrevented).toBe(true);const second=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'IN_PROGRESS'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理需求'}));await waitFor(()=>expect(second.emitted().changed).toHaveLength(1));expect(requests[1]).toBe(requests[0]);const clean=new Event('beforeunload',{cancelable:true});window.dispatchEvent(clean);expect(clean.defaultPrevented).toBe(false)}finally{storage.mockRestore()}
})
it('does not carry an in-memory uncertain request to a different task or account',async()=>{
 const storage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw Error('storage disabled')})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH')throw Error('lost');return ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 try{const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByText(/操作结果未确认/);await view.rerender({item:{...item,id:{value:'other'},title:'其他任务'}});expect(screen.queryByRole('button',{name:/重试/})).toBeNull();expect(screen.getByRole('button',{name:'开始处理 其他任务'})).toBeVisible();await view.rerender({accessToken:`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`,item});expect(screen.queryByRole('button',{name:/重试/})).toBeNull()}finally{storage.mockRestore()}
})

it('keeps the original request when the status response does not confirm the work item',async()=>{
 const requests:string[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(String(options.body));return requests.length===1?ok({}):ok({id:{value:'task-id'},status:'IN_PROGRESS',version:3})}return ok({version:2,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}))
 expect(await screen.findByText(/操作结果未确认/)).toBeVisible();expect(view.emitted().changed).toBeUndefined()
 await fireEvent.click(screen.getByRole('button',{name:/重试/}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));expect(requests[1]).toBe(requests[0])
})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear();clearQuickStatuses()})
it('reopens an assigned completed task when the workflow permits it',async()=>{
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/TASK')?ok({edges:[{from:'DONE',to:'IN_PROGRESS'}]}):options?.method==='PATCH'?ok(receipt(path,options)):ok({version:5,status:'DONE',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'DONE'},blocked:false,workflowEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));const call=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({expectedVersion:5,status:'IN_PROGRESS'})
})
it('respects a workflow that disallows reopening',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/TASK')?ok({edges:[]}):ok({version:5,status:'DONE',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'DONE'},blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));expect(await screen.findByText(/当前流程不允许重新打开/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3);view.unmount()
})
it('does not let verification permission start ordinary tasks',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW','VERIFY_DEFECT']):ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));expect(await screen.findByText(/权限或处理人已变化/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
})
it('restores a reopen draft only after checking current assignment and permission',async()=>{
 const defect={...item,status:'DONE' as const,type:'DEFECT' as const};const first=render(PersonalQuickStart,{props:{accessToken:token,item:defect,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await fireEvent.update(screen.getByLabelText('重开说明'),'需要继续修复');first.unmount()
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW','VERIFY_DEFECT']):ok({version:5,status:'DONE',type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:'alice'})));render(PersonalQuickStart,{props:{accessToken:token,item:defect,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));expect(await screen.findByLabelText('重开说明')).toHaveValue('需要继续修复');await fireEvent.click(screen.getByRole('button',{name:'取消'}))
})
it('does not reveal a reopen draft after assignment changes',async()=>{
 const defect={...item,status:'DONE' as const,type:'DEFECT' as const};const first=render(PersonalQuickStart,{props:{accessToken:token,item:defect,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await fireEvent.update(screen.getByLabelText('重开说明'),'内部说明');first.unmount()
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW','VERIFY_DEFECT']):ok({version:6,status:'DONE',type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:'bob'})));render(PersonalQuickStart,{props:{accessToken:token,item:defect,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));expect(await screen.findByText(/权限或处理人已变化/)).toBeVisible();expect(screen.queryByDisplayValue('内部说明')).toBeNull()
})
it('reopens a defect and reports when the developer is unavailable',async()=>{
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>path.endsWith('/my-permissions')?ok(['VIEW','VERIFY_DEFECT']):path.endsWith('/work-item-workflows/DEFECT')?ok({edges:[{from:'DONE',to:'IN_PROGRESS'}]}):options?.method==='PATCH'?ok({...receipt(path,options),assigneeIssuer:null,assigneeSubject:null}):ok({version:5,status:'DONE',type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:'alice'}))
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'DONE',type:'DEFECT'},blocked:false,workflowEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await fireEvent.update(screen.getByLabelText('重开说明'),'仍然无法保存');await fireEvent.click(screen.getByRole('button',{name:'确认重开'}));await waitFor(()=>expect(view.emitted().changed).toEqual([[false,true]]))
})
it('retries an uncertain defect reopen after assignment changes using the original request',async()=>{
 const requests:string[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['VIEW','VERIFY_DEFECT']);if(options?.method==='PATCH'){requests.push(String(options.body));if(requests.length===1)throw Error('lost');return ok({...receipt(path,options),assigneeIssuer:'issuer',assigneeSubject:'developer'})}return ok({version:requests.length?6:5,status:requests.length?'IN_PROGRESS':'DONE',type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:requests.length?'developer':'alice'})}))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'DONE',type:'DEFECT'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await fireEvent.update(screen.getByLabelText('重开说明'),'仍然无法保存');await fireEvent.click(screen.getByRole('button',{name:'确认重开'}));await screen.findByText(/操作结果未确认/);await fireEvent.click(screen.getByRole('button',{name:'重试重新打开 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toEqual([[true,false]]));expect(requests[1]).toBe(requests[0])
})
it('retries an uncertain reopen with the original request after the task refreshes',async()=>{
 const requests:string[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(String(options.body));if(requests.length===1)throw Error('lost');return ok(receipt(path,options))}return ok({version:requests.length?6:5,status:requests.length?'IN_PROGRESS':'DONE',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const first=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'DONE'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重新打开 处理需求'}));await screen.findByText(/操作结果未确认/);first.unmount();const second=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'IN_PROGRESS'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重试重新打开 处理需求'}));await waitFor(()=>expect(second.emitted().changed).toEqual([[true]]));expect(requests[1]).toBe(requests[0])
})
it('marks an assigned task blocked from the workbench with a reason and allowed workflow',async()=>{
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(path.endsWith('/work-item-workflows/TASK'))return ok({edges:[{from:'TODO',to:'BLOCKED'}]});if(options?.method==='PATCH')return ok(receipt(path,options));return ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})})
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));expect(screen.getByRole('button',{name:'确认阻塞'})).toBeDisabled()
 await fireEvent.update(screen.getByLabelText('阻塞原因'),' 等待接口 ');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}))
 await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));const call=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({expectedVersion:3,status:'BLOCKED',reason:'等待接口'});expect(sessionStorage.length).toBe(0)
})
it('clears a block draft when the user cancels it',async()=>{
 render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'不再需要');expect(sessionStorage.length).toBe(1)
 await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(sessionStorage.length).toBe(0)
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));expect(screen.getByLabelText('阻塞原因')).toHaveValue('')
})
it('restores an unsent block reason after rechecking access and assignment',async()=>{
 const first=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'等待外部接口');first.unmount()
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):ok({status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}))
 expect(await screen.findByLabelText('阻塞原因')).toHaveValue('等待外部接口');expect(fetcher).toHaveBeenCalledTimes(2)
})
it('does not reveal an unsent block reason when access has been revoked',async()=>{
 const first=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'内部依赖');first.unmount()
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}))
 expect(await screen.findByText(/权限或处理人已变化/)).toBeVisible();expect(screen.queryByDisplayValue('内部依赖')).toBeNull()
})
it('reuses the original block request after an uncertain response and remount',async()=>{
 const requests:unknown[]=[];let attempts=0
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(JSON.parse(String(options.body)));if(++attempts===1)throw Error('lost');return ok(receipt(path,options))}return ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const first=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'等待依赖');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));await screen.findByText(/操作结果未确认/);first.unmount()
 const second=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'BLOCKED'},blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'重试标记阻塞 处理需求'}));await waitFor(()=>expect(second.emitted().changed).toHaveLength(1));expect(requests[0]).toEqual(requests[1])
})
it('does not block if the workflow disallows the transition',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/TASK')?ok({edges:[]}):ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}))
 vi.stubGlobal('fetch',fetcher);render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'标记阻塞 处理需求'}));await fireEvent.update(screen.getByLabelText('阻塞原因'),'等待依赖');await fireEvent.click(screen.getByRole('button',{name:'确认阻塞'}));expect(await screen.findByText(/当前流程不允许标记阻塞/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('does not clear another item’s older pending request when starting this item',async()=>{
 const key=`devflow.quick-status.v1:${JSON.stringify(['issuer','alice','tenant','project'])}`,previous={itemId:'other',request:{requestId:'c088b515-7639-4af0-a91e-6b3f0e370ad1',expectedVersion:3,status:'DONE'}};sessionStorage.setItem(key,JSON.stringify(previous))
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):options?.method==='PATCH'?ok(receipt(path,options)):ok({version:2,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));expect(JSON.parse(sessionStorage.getItem(key)!)).toEqual(previous)
})
it('checks current assignment, permissions and workflow before starting',async()=>{
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['VIEW','UPDATE_WORK_ITEM']);if(path.endsWith('/work-items/task-id'))return ok({version:3,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'});if(path.endsWith('/work-item-workflows/TASK'))return ok({edges:[{from:'TODO',to:'IN_PROGRESS'}]});if(options?.method==='PATCH')return ok(receipt(path,options));throw Error(path)})
 vi.stubGlobal('fetch',fetcher);const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1))
 const call=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({expectedVersion:3,status:'IN_PROGRESS'});expect(fetcher).toHaveBeenCalledTimes(4)
})
it('does not start a task reassigned to another person',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):ok({version:1,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'bob'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));expect(await screen.findByText(/处理人已变化/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
})
it('does not start when the project workflow forbids it',async()=>{
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/TASK')?ok({edges:[]}):ok({version:1,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));expect(await screen.findByText(/当前流程不允许/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('retries an uncertain status request with the same request id',async()=>{
 let patches=0;const requests:unknown[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(JSON.parse(String(options.body)));if(++patches===1)throw Error('offline');return ok(receipt(path,options))}return ok({version:2,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByText(/操作结果未确认/);await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));expect(requests[0]).toEqual(requests[1])
})
it('restores an uncertain operation after remount and confirms the current state',async()=>{
 let patches=0;const requests:unknown[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(JSON.parse(String(options.body)));if(++patches===1)throw Error('offline');return ok(receipt(path,options))}return ok({version:2,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const first=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByText(/操作结果未确认/);first.unmount()
 const second=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理需求'}));await waitFor(()=>expect(second.emitted().changed).toHaveLength(1));expect(requests[0]).toEqual(requests[1])
})
it('keeps uncertain operations for different items in the same project independent',async()=>{
 const calls:Record<string,string[]>={};const attempts:Record<string,number>={};const second={...item,id:{value:'task-two'},title:'处理测试'}
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){const id=path.includes('task-two')?'task-two':'task-id';(calls[id]??=[]).push(String(options.body));attempts[id]=(attempts[id]??0)+1;if(attempts[id]===1)throw Error('offline');return ok(receipt(path,options))}return ok({version:2,status:'TODO',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const firstView=render(PersonalQuickStart,{props:{accessToken:token,item,blocked:false,workflowEnabled:false}});const secondView=render(PersonalQuickStart,{props:{accessToken:token,item:second,blocked:false,workflowEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理需求'}));await screen.findByRole('button',{name:'重试开始处理 处理需求'})
 await fireEvent.click(screen.getByRole('button',{name:'开始处理 处理测试'}));await screen.findByRole('button',{name:'重试开始处理 处理测试'})
 const key=(id:string)=>`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','tenant','project',id])}`;expect(sessionStorage.getItem(key('task-id'))).not.toBeNull();expect(sessionStorage.getItem(key('task-two'))).not.toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理需求'}));await waitFor(()=>expect(firstView.emitted().changed).toHaveLength(1));expect(sessionStorage.getItem(key('task-id'))).toBeNull();expect(sessionStorage.getItem(key('task-two'))).not.toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'重试开始处理 处理测试'}));await waitFor(()=>expect(secondView.emitted().changed).toHaveLength(1));expect(calls['task-id']![0]).toEqual(calls['task-id']![1]);expect(calls['task-two']![0]).toEqual(calls['task-two']![1]);expect(sessionStorage.getItem(key('task-two'))).toBeNull()
})
it('completes an assigned task through an allowed workflow edge',async()=>{
 const ongoing={...item,status:'IN_PROGRESS' as const};const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH')return ok(receipt(path,options));if(path.endsWith('/work-item-workflows/TASK'))return ok({edges:[{from:'IN_PROGRESS',to:'DONE'}]});return ok({version:4,status:'IN_PROGRESS',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})});vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:ongoing,blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'完成任务 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));const call=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({expectedVersion:4,status:'DONE'})
})
it('does not complete when workflow disallows completion',async()=>{
 const ongoing={...item,status:'IN_PROGRESS' as const};const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/TASK')?ok({edges:[]}):ok({version:4,status:'IN_PROGRESS',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item:ongoing,blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'完成任务 处理需求'}));expect(await screen.findByText(/当前流程不允许完成任务/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('never offers direct completion for a defect',()=>{
 render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'IN_PROGRESS',type:'DEFECT'},blocked:false,workflowEnabled:false}});expect(screen.queryByRole('button',{name:/完成任务/})).toBeNull()
})
it('retries an uncertain completion with the same request id',async()=>{
 const ongoing={...item,status:'IN_PROGRESS' as const};let patches=0;const requests:unknown[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(JSON.parse(String(options.body)));if(++patches===1)throw Error('offline');return ok(receipt(path,options))}return ok({version:4,status:'IN_PROGRESS',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:ongoing,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'完成任务 处理需求'}));await screen.findByText(/操作结果未确认/);await fireEvent.click(screen.getByRole('button',{name:'重试完成任务 处理需求'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));expect(requests[0]).toEqual(requests[1])
})

it('resumes an assigned blocked task with a required explanation',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(path.endsWith('/work-item-workflows/TASK'))return ok({edges:[{from:'BLOCKED',to:'IN_PROGRESS'}]});if(options?.method==='PATCH')return ok(receipt(path,options));return ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})});vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(screen.getByRole('button',{name:'确认恢复'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('恢复说明'),'  依赖已完成  ');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));const patch=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(patch?.[1]?.body))).toMatchObject({expectedVersion:5,status:'IN_PROGRESS',reason:'依赖已完成'})
})
it('restores the same resume request and explanation after an uncertain response',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const requests:unknown[]=[];let patchCount=0;vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH'){requests.push(JSON.parse(String(options.body)));if(++patchCount===1)throw Error('offline');return ok(receipt(path,options))}return ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 const first=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'依赖已经解除');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));await screen.findByText(/操作结果未确认/);first.unmount();const second=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});expect(screen.queryByDisplayValue('依赖已经解除')).toBeNull();await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(await screen.findByDisplayValue('依赖已经解除')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试恢复'}));await waitFor(()=>expect(second.emitted().changed).toHaveLength(1));expect(requests[0]).toEqual(requests[1])
})

it('does not resume a blocked task after it is reassigned',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'bob'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'问题已解决');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));expect(await screen.findByText(/处理人已变化/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
})
it('respects a workflow that forbids resuming a blocked defect',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const,type:'DEFECT' as const};const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):path.endsWith('/work-item-workflows/DEFECT')?ok({edges:[]}):ok({version:5,status:'BLOCKED',type:'DEFECT',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'问题已解决');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));expect(await screen.findByText(/当前流程不允许恢复处理/)).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})

it('restores an unsent resume explanation only after rechecking project access and assignment',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'}));vi.stubGlobal('fetch',fetcher)
 const first=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'尚未提交的说明');first.unmount()
 render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(await screen.findByLabelText('恢复说明')).toHaveValue('尚未提交的说明');expect(fetcher).toHaveBeenCalledTimes(2)
})
it('does not expose an unsent explanation after project access is revoked',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const first=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'私密的恢复说明');first.unmount()
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(await screen.findByText(/权限或处理人已变化/)).toBeVisible();expect(screen.queryByDisplayValue('私密的恢复说明')).toBeNull()
})

it('removes the unsent explanation when recovery is cancelled',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const first=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'取消的内容');await fireEvent.click(screen.getByRole('button',{name:'取消'}));first.unmount();const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher);render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(screen.getByLabelText('恢复说明')).toHaveValue('');expect(fetcher).not.toHaveBeenCalled()
})
it('does not expose a pending explanation when access is revoked after remount',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH')throw Error('offline');return ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}));const first=render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'已提交的说明');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));await screen.findByText(/操作结果未确认/);first.unmount()
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));expect(await screen.findByText(/权限或处理人已变化/)).toBeVisible();expect(screen.queryByDisplayValue('已提交的说明')).toBeNull()
})

it('moves the explanation into the pending receipt once the request is sent',async()=>{
 const blockedItem={...item,status:'BLOCKED' as const};const key=`devflow:resume-draft:${JSON.stringify(['issuer','alice','tenant','project','task-id'])}`;vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH')throw Error('offline');return ok({version:5,status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})}))
 render(PersonalQuickStart,{props:{accessToken:token,item:blockedItem,blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:'恢复处理 处理需求'}));await fireEvent.update(screen.getByLabelText('恢复说明'),'依赖已经解除');expect(sessionStorage.getItem(key)).toBe('依赖已经解除');await fireEvent.click(screen.getByRole('button',{name:'确认恢复'}));await screen.findByText(/操作结果未确认/);expect(sessionStorage.getItem(key)).toBeNull();const receipt=JSON.parse(sessionStorage.getItem(`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','tenant','project','task-id'])}`)!);expect(receipt.request.reason).toBe('依赖已经解除')
})

it('replays the original request even if the work item already has its target status',async()=>{
 const key=`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','tenant','project','task-id'])}`;const request={requestId:'c088b515-7639-4af0-a91e-6b3f0e370ad1',expectedVersion:3,status:'IN_PROGRESS',reason:'依赖已解除'};sessionStorage.setItem(key,JSON.stringify({itemId:'task-id',request}))
 const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return ok(['UPDATE_WORK_ITEM']);if(options?.method==='PATCH')return ok(receipt(path,options));return ok({version:4,status:'IN_PROGRESS',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})});vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'IN_PROGRESS'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:/重试/}));await waitFor(()=>expect(view.emitted().changed).toHaveLength(1));const patch=fetcher.mock.calls.find(([,options])=>options?.method==='PATCH');expect(JSON.parse(String(patch?.[1]?.body))).toEqual(request);expect(sessionStorage.getItem(key)).toBeNull()
})
it('preserves the resume explanation when a matching status was written by somebody else',async()=>{
 const key=`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','tenant','project','task-id'])}`;const request={requestId:'c088b515-7639-4af0-a91e-6b3f0e370ad1',expectedVersion:3,status:'IN_PROGRESS',reason:'依赖已解除'};sessionStorage.setItem(key,JSON.stringify({itemId:'task-id',request}))
 vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>path.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):options?.method==='PATCH'?{ok:false,status:409}:ok({version:4,status:'IN_PROGRESS',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})))
 const view=render(PersonalQuickStart,{props:{accessToken:token,item:{...item,status:'IN_PROGRESS'},blocked:false,workflowEnabled:false}});await fireEvent.click(screen.getByRole('button',{name:/重试/}));expect(await screen.findByText(/状态或权限已变化/)).toBeVisible();expect(view.emitted().changed).toBeUndefined();expect(sessionStorage.getItem(`devflow:resume-draft:${JSON.stringify(['issuer','alice','tenant','project','task-id'])}`)).toBe(request.reason)
})
