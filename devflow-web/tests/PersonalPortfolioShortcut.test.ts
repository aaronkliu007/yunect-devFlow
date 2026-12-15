import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'
import {clearQuickStatuses,setQuickStatus} from '../src/quickStatusMemory'

afterEach(() => { vi.unstubAllGlobals(); clearQuickStatuses() })

it('offers reopening completed tasks and defects from the completed work filter',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 vi.stubGlobal('fetch',vi.fn(async()=>ok({items:[{project,item:{id:{value:'task'},title:'已完成任务',status:'DONE',type:'TASK'}},{project,item:{id:{value:'defect'},title:'已完成缺陷',status:'DONE',type:'DEFECT'}}],incomplete:false})))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true}})
 await screen.findByRole('button',{name:'已完成'});await fireEvent.click(screen.getByRole('button',{name:'已完成'}))
 expect(await screen.findByRole('button',{name:'重新打开 已完成任务'})).toBeVisible();expect(screen.getByRole('button',{name:'重新打开 已完成缺陷'})).toBeVisible()
})

it('recovers an in-memory pending operation when the completed task is absent from the refreshed list',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','t','p','task'])}`
 setQuickStatus(key,JSON.stringify({itemId:'task',request:{requestId:'c088b515-7639-4af0-a91e-6b3f0e370ad1',expectedVersion:3,status:'DONE'}}))
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[],incomplete:false}):url.endsWith('/my-permissions')?ok(['UPDATE_WORK_ITEM']):ok({id:{value:'task'},title:'已完成任务',status:'DONE',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})))
 render(PersonalPortfolio,{props:{accessToken:token,active:true,serverAggregation:true,quickStartEnabled:true}})
 expect(await screen.findByRole('button',{name:'重试完成任务 已完成任务'})).toBeVisible()
})
it('does not recover an in-memory task after project access is revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow.quick-status.v2:${JSON.stringify(['issuer','alice','t','p','task'])}`
 setQuickStatus(key,JSON.stringify({itemId:'task',request:{requestId:'c088b515-7639-4af0-a91e-6b3f0e370ad1',expectedVersion:3,status:'BLOCKED',reason:'内部信息'}}))
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[],incomplete:false}):url.endsWith('/my-permissions')?ok([]):ok({id:{value:'task'},title:'私有任务',status:'BLOCKED',type:'TASK',assigneeIssuer:'issuer',assigneeSubject:'alice'})))
 render(PersonalPortfolio,{props:{accessToken:token,active:true,serverAggregation:true,quickStartEnabled:true}})
 await screen.findByText(/不完整/);expect(screen.queryByText('私有任务')).toBeNull();expect(screen.queryByText('内部信息')).toBeNull();expect(screen.queryByRole('button',{name:/重试/})).toBeNull()
})

it('offers time registration only in projects that grant it',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const row=(project:string,title:string)=>({project:{project:{tenantId:{value:'t'},localId:project},name:project},item:{id:{value:project},title,status:'TODO',type:'TASK'}})
 const fetcher=vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[row('allow','可登记'),row('deny','无权限'),row('deny','同项目任务')],incomplete:false}):url.includes('/allow/my-permissions')?ok(['VIEW','LOG_TIME']):ok(['VIEW']))
 vi.stubGlobal('fetch',fetcher);render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,timeEnabled:true}})
 expect(await screen.findByRole('button',{name:'登记工时 可登记'})).toBeVisible();expect(screen.queryByRole('button',{name:'登记工时 无权限'})).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'登记工时 同项目任务'})).not.toBeInTheDocument();expect(fetcher.mock.calls.filter(([url])=>url.includes('/deny/my-permissions'))).toHaveLength(1)
})
it('explains when the project time permission cannot be loaded',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item:{id:{value:'i'},title:'任务',status:'TODO',type:'TASK'}};let checks=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[row],incomplete:false}):++checks===1?{ok:false,status:503}:ok(['VIEW','LOG_TIME'])));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,timeEnabled:true}})
 expect(await screen.findByText('工时权限暂不可用，请刷新')).toBeVisible();expect(screen.queryByRole('button',{name:'登记工时 任务'})).not.toBeInTheDocument()
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}));expect(await screen.findByRole('button',{name:'登记工时 任务'})).toBeVisible();expect(screen.queryByText('工时权限暂不可用，请刷新')).not.toBeInTheDocument()
})
it('discards an old permission response when the identity changes',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item:{id:{value:'i'},title:'任务',status:'TODO',type:'TASK'}};let resolveOld!:(value:ReturnType<typeof ok>)=>void;let checks=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[row],incomplete:false}):++checks===1?await new Promise<ReturnType<typeof ok>>(resolve=>{resolveOld=resolve}):ok(['VIEW'])))
 const view=render(PersonalPortfolio,{props:{accessToken:'old',active:true,serverAggregation:true,timeEnabled:true}});await waitFor(()=>expect(resolveOld).toBeTypeOf('function'));await view.rerender({accessToken:'new'});await waitFor(()=>expect(checks).toBe(2));resolveOld(ok(['VIEW','LOG_TIME']));await waitFor(()=>expect(screen.queryByRole('button',{name:'登记工时 任务'})).not.toBeInTheDocument())
})

it('focuses the work search with slash without hijacking editing or dialogs', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: false } }) }))
  const view = render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  const search = await screen.findByLabelText('搜索工作项标题或编号')
  await fireEvent.keyDown(document.body, { key: '/' })
  expect(search).toHaveFocus()
  const editing = document.createElement('textarea'); document.body.append(editing); editing.focus()
  await fireEvent.keyDown(editing, { key: '/' })
  expect(editing).toHaveFocus()
  editing.remove()
  const dialog = document.createElement('div'); dialog.setAttribute('role', 'dialog'); dialog.setAttribute('aria-modal', 'true'); document.body.append(dialog)
  const button = document.createElement('button'); dialog.append(button); button.focus()
  await fireEvent.keyDown(button, { key: '/' })
  expect(button).toHaveFocus()
  dialog.remove()
  await view.rerender({ accessToken: 'token', active: false, serverAggregation: true })
  document.body.focus(); await fireEvent.keyDown(document.body, { key: '/' })
  expect(search).not.toHaveFocus()
})

it('clears only the work search with Escape while keeping focus', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project: { project: { tenantId: {value:'t'}, localId:'p' }, name:'项目' }, item: { id:{value:'i'}, title:'验收任务', status:'TODO', type:'TASK' } }], incomplete: false } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  await screen.findByText('验收任务')
  const search = await screen.findByLabelText('搜索工作项标题或编号') as HTMLInputElement
  search.focus()
  await fireEvent.update(search, 'TASK-123')
  await fireEvent.keyDown(search, { key: 'Escape' })
  expect(search.value).toBe('')
  expect(search).toHaveFocus()
  const other = document.createElement('input'); document.body.append(other); other.value = '保留'; other.focus()
  await fireEvent.keyDown(other, { key: 'Escape' })
  expect(other.value).toBe('保留')
  other.remove()
})

it('opens verification from an acknowledged in-progress defect',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,type:string,acknowledged:boolean)=>({project,item:{id:{value:id},title:id,status:'IN_PROGRESS',type},acknowledged})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{items:[entry('缺陷','DEFECT',true),entry('任务','TASK',true),entry('待接手缺陷','DEFECT',false)],incomplete:false}})}))
 const view=render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,defectVerificationEnabled:true,acknowledgementEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'提交复测 缺陷'}));expect((view.emitted('open-verification') as unknown[][] | undefined)?.[0]?.[0]).toMatchObject({id:{value:'缺陷'},type:'DEFECT'})
 expect(screen.queryByRole('button',{name:'提交复测 任务'})).toBeNull();expect(screen.queryByRole('button',{name:'提交复测 待接手缺陷'})).toBeNull()
})

it('offers review only for an acknowledged defect awaiting retest',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,type:string,status:string,acknowledged:boolean)=>({project,item:{id:{value:id},title:id,status,type},acknowledged})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{items:[entry('待复测','DEFECT','READY_FOR_TEST',true),entry('待接手','DEFECT','READY_FOR_TEST',false),entry('进行中','DEFECT','IN_PROGRESS',true)],incomplete:false}})}))
 const view=render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,defectVerificationEnabled:true,acknowledgementEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'复测 待复测'}));expect((view.emitted('open-defect-review') as unknown[][] | undefined)?.[0]?.[0]).toMatchObject({id:{value:'待复测'},status:'READY_FOR_TEST'});expect(screen.queryByRole('button',{name:'复测 待接手'})).toBeNull();expect(screen.queryByRole('button',{name:'复测 进行中'})).toBeNull()
})

it('offers recovery only after a blocked item has been acknowledged',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,acknowledged:boolean)=>({project,item:{id:{value:id},title:id,status:'BLOCKED',type:'TASK'},acknowledged})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{items:[entry('已接手阻塞任务',true),entry('待接手阻塞任务',false)],incomplete:false}})}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true,acknowledgementEnabled:true}})
 expect(await screen.findByRole('button',{name:'恢复处理 已接手阻塞任务'})).toBeVisible();expect(screen.queryByRole('button',{name:'恢复处理 待接手阻塞任务'})).toBeNull()
})

it('offers blocking on acknowledged ongoing defects without allowing direct completion',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,acknowledged:boolean)=>({project,item:{id:{value:id},title:id,status:'IN_PROGRESS',type:'DEFECT'},acknowledged})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{items:[entry('已接手缺陷',true),entry('待接手缺陷',false)],incomplete:false}})}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true,acknowledgementEnabled:true}})
 expect(await screen.findByRole('button',{name:'标记阻塞 已接手缺陷'})).toBeVisible();expect(screen.queryByRole('button',{name:'标记阻塞 待接手缺陷'})).toBeNull();expect(screen.queryByRole('button',{name:/完成任务 已接手缺陷/})).toBeNull()
})

it('reports a successful status change separately when refreshing the work list fails', async () => {
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 const entry={project,item:{id:{value:'i'},title:'任务',status:'TODO',type:'TASK'},acknowledged:true}
 let loads=0
 vi.stubGlobal('fetch',vi.fn(async()=>++loads===1
   ? {ok:true,status:200,json:async()=>({success:true,result:{items:[entry],incomplete:false}})}
   : {ok:false,status:500}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true},global:{stubs:{PersonalQuickStart:{template:'<button @click="$emit(\'changed\')">模拟更新</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'模拟更新'}))
 expect(await screen.findByText('操作已确认，但工作列表刷新失败，请重试刷新。')).toBeVisible()
 expect(screen.queryByText('操作已确认，工作列表已刷新。')).toBeNull()
})

it('distinguishes a retried receipt from the current state shown after refresh',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let loads=0
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,status:200,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'i'},title:'任务',status:++loads===1?'TODO':'BLOCKED',type:'TASK'}}],incomplete:false}})})))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true},global:{stubs:{PersonalQuickStart:{template:'<button @click="$emit(\'changed\', true)">确认重试</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'确认重试'}))
 expect(await screen.findByText('上次操作已确认，当前状态请以列表为准。')).toBeVisible();expect(within(screen.getByRole('table',{name:'分配给我的工作项'})).getByText('已阻塞')).toBeVisible()
})

it('does not show a stale status notice after leaving the workbench during refresh', async () => {
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 const entry={project,item:{id:{value:'i'},title:'任务',status:'TODO',type:'TASK'},acknowledged:true}
 const result={ok:true,status:200,json:async()=>({success:true,result:{items:[entry],incomplete:false}})}
 let finish!: (value: typeof result) => void
 let loads=0
 vi.stubGlobal('fetch',vi.fn(async()=>++loads===1 ? result : await new Promise<typeof result>(resolve=>{finish=resolve})))
 const view=render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,quickStartEnabled:true},global:{stubs:{PersonalQuickStart:{template:'<button @click="$emit(\'changed\')">模拟更新</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'模拟更新'}))
 await view.rerender({accessToken:'token',active:false,serverAggregation:true,quickStartEnabled:true})
 finish(result)
 await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.queryByText('操作已确认，工作列表已刷新。')).toBeNull()
})
