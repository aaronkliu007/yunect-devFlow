import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(() => { vi.unstubAllGlobals() })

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
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: false } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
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
