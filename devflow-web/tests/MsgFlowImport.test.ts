import { fireEvent,render,screen,waitFor } from '@testing-library/vue'
import { afterEach,beforeEach,expect,it,vi } from 'vitest'
import MsgFlowImport from '../src/components/MsgFlowImport.vue'
import { readMsgFlowRecovery,saveMsgFlowRecovery } from '../src/msgFlowRecovery'
beforeEach(()=>sessionStorage.clear())
it.each(['confirm','publish'])('lets the user retry an unresponsive %s request',async hanging=>{
 const calls:{path:string;body:Record<string,unknown>}[]=[];let hung=false,stalledSignal:AbortSignal|null|undefined
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));calls.push({path,body});if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};if(path.endsWith('/'+hanging)&&!hung){hung=true;stalledSignal=options.signal;return new Promise(()=>{})}if(path.endsWith('/confirm'))return {ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})};if(path.endsWith('/publish'))return {ok:true,status:204};return {ok:false,status:404}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');vi.useFakeTimers();await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await vi.advanceTimersByTimeAsync(15000);vi.useRealTimers()
 expect(stalledSignal?.aborted).toBe(true);if(hanging==='confirm'){await screen.findByText('结果未确认，请保持内容不变并重试。');await fireEvent.click(screen.getByRole('button',{name:'重试创建或关联'}))}else{await screen.findByText('工作项已关联，发送结果未确认。');await fireEvent.click(screen.getByRole('button',{name:'重试发送'}))}
 await screen.findByText('已发送到原讨论。');const retried=calls.filter(c=>c.path.endsWith('/'+hanging));expect(retried).toHaveLength(2);expect(retried[0]?.body).toEqual(retried[1]?.body)
 if(hanging==='publish')expect(calls.filter(c=>c.path.endsWith('/confirm'))).toHaveLength(1)
})
it('retries sending the linked item without creating it again',async()=>{
 const calls:{path:string;body:Record<string,unknown>}[]=[];let publications=0
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));calls.push({path,body});if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};if(path.endsWith('/confirm'))return {ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})};if(path.endsWith('/publish'))return ++publications===1?{ok:false,status:503}:{ok:true,status:204};return {ok:false,status:404}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
 await screen.findByText('工作项已关联，发送结果未确认。');await fireEvent.click(screen.getByRole('button',{name:'重试发送'}));await screen.findByText('已发送到原讨论。')
 expect(calls.filter(c=>c.path.endsWith('/confirm'))).toHaveLength(1);const sent=calls.filter(c=>c.path.endsWith('/publish'));expect(sent).toHaveLength(2);expect(sent[0]?.body).toEqual(sent[1]?.body);expect(sent[0]?.body.workItemId).toBe(calls.find(c=>c.path.endsWith('/confirm'))?.body.workItemId)
})
it.each([true,false])('clears only a matching recovery record after an existing item is linked (matching: %s)',async matching=>{
 const id='11111111-1111-4111-8111-111111111111',other='22222222-2222-4222-8222-222222222222'
 saveMsgFlowRecovery({tenant:'t',project:'p',id:matching?id:other})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{
  if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})}
  if(path.includes('/work-items/public-numbers?'))return {ok:true,status:200,json:async()=>({success:true,result:{[id]:1}})}
  if(path.includes('/work-items/page?'))return {ok:true,status:200,json:async()=>({success:true,result:{items:[{id:{value:id},title:'已有事项',type:'TASK'}]}})}
  const body=JSON.parse(String(options.body));return {ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})}
 }))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('处理方式'),'link');await screen.findByText('搜索并选择要关联的工作项。')
 await fireEvent.update(screen.getByLabelText('编号或标题'),'已有');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('选择要关联的工作项。')
 await fireEvent.update(screen.getByLabelText('选择工作项'),id);await fireEvent.click(screen.getByRole('button',{name:'关联讨论'}));await screen.findByText('已关联原讨论。')
 expect(screen.getByRole('button',{name:'复制工作项链接'})).toBeTruthy();expect(screen.getByRole('button',{name:'打开工作项'})).toBeTruthy()
 expect(readMsgFlowRecovery()).toEqual(matching?null:{tenant:'t',project:'p',id:other})
})
it.each(['LINK_PENDING','error'])('retains the recovery record when linking is not confirmed: %s',async state=>{
 const id='11111111-1111-4111-8111-111111111111';const locator={tenant:'t',project:'p',id};saveMsgFlowRecovery(locator)
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{
  if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})}
  if(path.includes('/work-items/public-numbers?'))return {ok:true,status:200,json:async()=>({success:true,result:{[id]:1}})}
  if(path.includes('/work-items/page?'))return {ok:true,status:200,json:async()=>({success:true,result:{items:[{id:{value:id},title:'已有事项',type:'TASK'}]}})}
  const body=JSON.parse(String(options.body));return state==='error'?{ok:false,status:403}:{ok:true,status:200,json:async()=>({workItemId:body.workItemId,state})}
 }))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('处理方式'),'link');await screen.findByText('搜索并选择要关联的工作项。')
 await fireEvent.update(screen.getByLabelText('编号或标题'),'已有');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('选择要关联的工作项。')
 await fireEvent.update(screen.getByLabelText('选择工作项'),id);await fireEvent.click(screen.getByRole('button',{name:'关联讨论'}))
 await screen.findByText(state==='error'?'关联结果未确认，请重试或核对工作项。':'关联尚未完成，请重试。');expect(readMsgFlowRecovery()).toEqual(locator)
})
afterEach(()=>{vi.unstubAllEnvs();vi.unstubAllGlobals();vi.restoreAllMocks()})
it('imports edited discussion and retries with the same work item identifier',async()=>{
 let attempts=0;const bodies:Record<string,unknown>[]=[]
 vi.stubGlobal('fetch',vi.fn(async (path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'已整理的讨论'})};if(path.endsWith('/publish'))return {ok:true,status:204};bodies.push(body);attempts++;return attempts===1?{ok:false,status:503}:{ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})}}))
 const view=render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'11111111-1111-4111-8111-111111111111',secret:'grant1-22222222-2222-4222-8222-222222222222'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.update(screen.getByLabelText('内容'),'最终描述');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
 await screen.findByText('结果未确认，请保持内容不变并重试。');await fireEvent.click(screen.getByRole('button',{name:'重试创建或关联'}));await screen.findByText('工作项已创建并关联原讨论。')
 await fireEvent.click(screen.getByRole('button',{name:'打开工作项'}));expect(view.emitted('open-item')?.[0]).toEqual([bodies[0]?.workItemId]);
 expect(bodies).toHaveLength(2);expect(bodies[1]).toEqual(bodies[0]);expect(bodies[0]?.description).toBe('最终描述')
})
it('does not read a discussion before a project is selected',async()=>{const fetch=vi.fn();vi.stubGlobal('fetch',fetch);render(MsgFlowImport,{props:{accessToken:'token',selection:null,grant:{id:'x',secret:'y'}}});await waitFor(()=>expect(screen.getByRole('button',{name:'选择项目'})).toBeTruthy());expect(fetch).not.toHaveBeenCalled()})

it('lets a user open an existing item when linking cannot be completed',async()=>{
 let item='';vi.spyOn(window,'confirm').mockReturnValue(true)
 vi.stubGlobal('fetch',vi.fn(async (path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};item=body.workItemId;return {ok:true,status:200,json:async()=>({workItemId:item,state:'CREATED_PENDING'})}}))
 const view=render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('工作项已创建，关联尚未完成，请重试。')
 expect(screen.queryByRole('button',{name:'复制工作项链接'})).toBeNull();expect(screen.queryByRole('link',{name:'查看关联讨论'})).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'放弃重试'}));await screen.findByText('工作项已创建，原讨论尚未关联。');await fireEvent.click(screen.getByRole('button',{name:'打开工作项'}));expect(view.emitted('open-item')?.[0]).toEqual([item])
 vi.restoreAllMocks()
})

it('offers the linked work item and authorized discussion directly after creation',async()=>{
 const copy=vi.fn().mockResolvedValue(undefined);Object.defineProperty(navigator,'clipboard',{configurable:true,value:{writeText:copy}});vi.stubEnv('VITE_MSGFLOW_ORIGIN','https://msgflow.test')
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{
  if(path.endsWith('/source'))return {ok:true,status:200,json:async()=>({conversationId:'room',messageIds:['one']})}
  const body=JSON.parse(String(options.body));if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论内容'})}
  return {ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})}
 }))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'grant-id',secret:'grant-secret'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('工作项已创建并关联原讨论。')
 await fireEvent.click(screen.getByRole('button',{name:'复制工作项链接'}));expect(copy).toHaveBeenCalledOnce();const shared=String(copy.mock.calls[0]?.[0]??'');expect(shared).toContain('#/work-item?tenant=t&project=p&id=');expect(shared).not.toContain('grant-secret')
 const link=await screen.findByRole('link',{name:'查看关联讨论'}) as HTMLAnchorElement;expect(link.href).toContain('https://msgflow.test/#/conversation-source?');expect(link.href).not.toContain('grant-secret');vi.unstubAllEnvs()
})

it('offers a selectable link when clipboard access is unavailable',async()=>{
 Object.defineProperty(navigator,'clipboard',{configurable:true,value:{writeText:vi.fn().mockRejectedValue(new Error('denied'))}})
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));return path.endsWith('/preview')?{ok:true,status:200,json:async()=>({editableText:'讨论'})}:{ok:true,status:200,json:async()=>({workItemId:body.workItemId,state:'LINKED'})}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'grant',secret:'secret'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('工作项已创建并关联原讨论。')
 await fireEvent.click(screen.getByRole('button',{name:'复制工作项链接'}));await screen.findByText('请复制显示的工作项链接。');expect((screen.getByLabelText('工作项链接') as HTMLInputElement).value).toContain('#/work-item?tenant=t&project=p&id=')
})
it('explains an expired grant and lets the user inspect a possibly created item',async()=>{
 vi.spyOn(window,'confirm').mockReturnValue(true);vi.stubGlobal('fetch',vi.fn(async (path:string)=>path.endsWith('/preview')?{ok:true,status:200,json:async()=>({editableText:'讨论'})}:{ok:false,status:404}))
 const view=render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
 await screen.findByText('讨论授权已失效或不可访问，请先核对工作项是否已创建。');await fireEvent.click(screen.getByRole('button',{name:'放弃重试'}));await screen.findByText('未确认工作项是否创建，可先核对后再重新操作。');await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));expect(view.emitted('open-item')).toHaveLength(1)
 vi.restoreAllMocks()
})

it('keeps the same retry request when abandoning is cancelled',async()=>{
 const calls:Record<string,unknown>[]=[];vi.spyOn(window,'confirm').mockReturnValue(false)
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};calls.push(body);return {ok:false,status:503}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('结果未确认，请保持内容不变并重试。')
 await fireEvent.click(screen.getByRole('button',{name:'放弃重试'}));await fireEvent.click(screen.getByRole('button',{name:'重试创建或关联'}));await waitFor(()=>expect(calls).toHaveLength(2));expect(calls[1]).toEqual(calls[0]);vi.restoreAllMocks()
})

it('keeps the original request even when confirmation returns invalid input',async()=>{
 const calls:Record<string,unknown>[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{const body=JSON.parse(String(options.body));if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};calls.push(body);return {ok:false,status:400}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
 await screen.findByText('交接内容或目标无效，请先核对工作项是否已创建。');await fireEvent.click(screen.getByRole('button',{name:'重试创建或关联'}));await waitFor(()=>expect(calls).toHaveLength(2));expect(calls[1]).toEqual(calls[0])
})

it('saves only the item locator before sending a confirmation request',async()=>{
 let stored:unknown;vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'敏感讨论'})};stored=JSON.parse(sessionStorage.getItem('devflow:msgflow-handoff-recovery')??'null');return {ok:false,status:503}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'confidential'}}});await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('结果未确认，请保持内容不变并重试。')
 expect(stored).toEqual({tenant:'t',project:'p',id:expect.any(String)});expect(JSON.stringify(stored)).not.toContain('confidential');expect(JSON.stringify(stored)).not.toContain('敏感讨论')
})
it('does not overwrite an unfinished recovery record',async()=>{
 sessionStorage.setItem('devflow:msgflow-handoff-recovery',JSON.stringify({tenant:'t',project:'p',id:'11111111-1111-4111-8111-111111111111'}));const fetch=vi.fn(async(path:string)=>path.endsWith('/preview')?{ok:true,status:200,json:async()=>({editableText:'讨论'})}:{ok:false,status:503});vi.stubGlobal('fetch',fetch)
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}});await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByText('请先核对或移除上一次交接的记录。');expect(fetch).toHaveBeenCalledTimes(1)
})

it('does not submit without recovery storage when the user declines',async()=>{
 const fetch=vi.fn(async(path:string)=>path.endsWith('/preview')?{ok:true,status:200,json:async()=>({editableText:'讨论'})}:{ok:false,status:503});vi.stubGlobal('fetch',fetch);vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw Error('unavailable')});vi.spyOn(window,'confirm').mockReturnValue(false)
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}});await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('标题'),'处理问题');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));expect(fetch).toHaveBeenCalledTimes(1);expect(window.confirm).toHaveBeenCalledTimes(1)
})
it('links a selected existing work item without creating one',async()=>{
 const item='11111111-1111-4111-8111-111111111111';const calls:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(path:string,options:RequestInit)=>{calls.push(path);if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};if(path.includes('/work-items/public-numbers?'))return {ok:true,status:200,json:async()=>({success:true,result:{[item]:1}})};if(path.includes('/work-items/page'))return {ok:true,status:200,json:async()=>({success:true,result:{items:[{id:{value:item},title:'已有任务',type:'TASK'}]}})};if(path.endsWith('/link-existing'))return {ok:true,status:200,json:async()=>({workItemId:JSON.parse(String(options.body)).workItemId,state:'LINKED'})};return {ok:false,status:404}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('处理方式'),'link');await screen.findByText('搜索并选择要关联的工作项。')
 await fireEvent.update(screen.getByLabelText('编号或标题'),'TASK-1');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('TASK-00001 · 已有任务');await fireEvent.update(screen.getByLabelText('选择工作项'),item);await fireEvent.click(screen.getByRole('button',{name:'关联讨论'}));await screen.findByText('已关联原讨论。')
 expect(calls.some(path=>path.endsWith('/confirm'))).toBe(false)
})
it('explains a confirmed link conflict and lets the user select a different item',async()=>{
 const item='11111111-1111-4111-8111-111111111111';let calls=0
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path.endsWith('/preview'))return {ok:true,status:200,json:async()=>({editableText:'讨论'})};if(path.includes('/work-items/public-numbers?'))return {ok:true,status:200,json:async()=>({success:true,result:{[item]:1}})};if(path.includes('/work-items/page'))return {ok:true,status:200,json:async()=>({success:true,result:{items:[{id:{value:item},title:'已有任务',type:'TASK'}]}})};if(path.endsWith('/link-existing')){calls++;return {ok:false,status:409}}return {ok:false,status:404}}))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');await fireEvent.update(screen.getByLabelText('处理方式'),'link');await screen.findByText('搜索并选择要关联的工作项。');await fireEvent.update(screen.getByLabelText('编号或标题'),'已有任务');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await screen.findByText('TASK-00001 · 已有任务');await fireEvent.update(screen.getByLabelText('选择工作项'),item);await fireEvent.click(screen.getByRole('button',{name:'关联讨论'}))
 await screen.findByText('该工作项已关联其他讨论，请选择其他工作项。');expect(screen.getByRole('button',{name:'搜索'})).toBeEnabled();expect(screen.getByLabelText('选择工作项')).toBeEnabled();expect(calls).toBe(1)
})
it('leaves the selected project name to the surrounding project navigation',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,status:200,json:async()=>({editableText:'讨论'})})))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'协同项目'},grant:{id:'a',secret:'b'}}})
 await screen.findByText('检查内容后创建工作项。');expect(screen.queryByText('目标项目：协同项目')).toBeNull()
})


it('opens a recovery handoff in link-only mode without offering a duplicate creation',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,status:200,json:async()=>({editableText:'讨论'})})))
 render(MsgFlowImport,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},grant:{id:'a',secret:'b',mode:'link'}}})
 await screen.findByText('搜索并选择要关联的工作项。')
 expect(screen.queryByRole('button',{name:'创建工作项'})).toBeNull()
 expect(screen.getByRole('option',{name:'创建工作项'})).toBeDisabled()
})
