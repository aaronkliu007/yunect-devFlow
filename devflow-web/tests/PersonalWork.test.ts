import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalWork from '../src/components/PersonalWork.vue'
afterEach(() => vi.unstubAllGlobals())
it('shows an unknown type in the legacy project-scoped work list',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{id:{value:'1'},title:'旧数据',status:'TODO'}],nextCursor:null}})}));render(PersonalWork,{props:{accessToken:'token',enabled:true,selection:{tenant:'t',project:'p',name:'项目'}}});await screen.findByText('旧数据');expect(screen.getByText('类型未知')).toBeVisible()
})
it('shows an honest project scope and loads the current user work', async () => {
  const request = vi.fn().mockResolvedValue({ ok:true, json:async()=>({success:true,result:{items:[{id:{value:'1'},title:'实现接口',status:'IN_PROGRESS',version:2,type:'TASK'}],nextCursor:null}}) }); vi.stubGlobal('fetch',request)
  const view = render(PersonalWork, { props: { accessToken:'token', enabled:true, selection:{tenant:'t',project:'p',name:'交付项目'} } })
  expect(await screen.findByText('实现接口')).toBeVisible()
  expect(screen.getByText(/交付项目/)).toBeVisible()
  expect(screen.getByRole('table',{name:'分配给我的工作项'})).toBeVisible()
  expect(screen.getByRole('columnheader',{name:'状态'})).toBeVisible()
  expect(request.mock.calls[0]![0]).toContain('/projects/p/work-items/mine')
  expect(screen.getByRole('button',{name:'处理 实现接口'})).toHaveTextContent('实现接口'); await fireEvent.click(screen.getByRole('button',{name:'处理 实现接口'}))
  expect(view.emitted().open).toBeTruthy()
})
it('does not invent counts or leak the previous project when scope changes', async () => {
  const request = vi.fn().mockResolvedValueOnce({ ok:true,json:async()=>({success:true,result:{items:[{id:{value:'1'},title:'敏感任务',status:'TODO',version:1}],nextCursor:null}}) }).mockResolvedValueOnce({ok:false,status:403})
  vi.stubGlobal('fetch',request)
  const view = render(PersonalWork,{props:{ accessToken:'token',enabled:true,selection:{tenant:'t',project:'p',name:'项目一'} }})
  expect(await screen.findByText('敏感任务')).toBeVisible()
  await view.rerender({selection:{tenant:'t',project:'other',name:'项目二'}})
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByText('敏感任务')).not.toBeInTheDocument()
  expect(screen.queryByText('0 项')).not.toBeInTheDocument()
})
it('ignores a late response from the previous project', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  const request = vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[],nextCursor:null}})})
  vi.stubGlobal('fetch', request)
  const view = render(PersonalWork,{props:{accessToken:'token',enabled:true,selection:{tenant:'t',project:'one',name:'项目一'}}})
  await view.rerender({selection:{tenant:'t',project:'two',name:'项目二'}})
  expect(await screen.findByText('当前项目没有分配给你的工作项。')).toBeVisible()
  finish({ok:true,json:async()=>({success:true,result:{items:[{id:{value:'1'},title:'旧项目秘密',status:'TODO'}],nextCursor:null}})})
  await new Promise(resolve => setTimeout(resolve,0))
  expect(screen.queryByText('旧项目秘密')).not.toBeInTheDocument()
})
