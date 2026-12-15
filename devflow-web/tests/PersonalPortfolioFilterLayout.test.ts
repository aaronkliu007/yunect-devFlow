import {afterEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen} from '@testing-library/vue'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(()=>vi.unstubAllGlobals())
it('keeps advanced filters discoverable and shows active conditions when collapsed',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project:{project:{tenantId:{value:"t"},localId:"p"},name:"项目"},item:{id:{value:"1"},title:"验收",status:"TODO",type:"TASK"}}],incomplete:false}})}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true,dependencyEnabled:true,iterationEnabled:true}})
 await screen.findByText('验收')
 const toggle=screen.getByRole('button',{name:'更多筛选'})
 expect(toggle).toHaveAttribute('aria-expanded','false')
 expect(screen.getByLabelText('优先级筛选')).not.toBeVisible()
 await fireEvent.click(toggle)
 expect(toggle).toHaveAttribute('aria-expanded','true')
 await fireEvent.update(screen.getByLabelText('优先级筛选'),'HIGH')
 await fireEvent.update(screen.getByLabelText('前置工作筛选'),'waiting')
 await fireEvent.click(toggle)
 expect(screen.getByRole('button',{name:'更多筛选（2）'})).toHaveAttribute('aria-expanded','false')
 await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}))
 expect(screen.getByRole('button',{name:'更多筛选'})).toBeVisible()
})

it('opens the exact overdue scope and excludes completed work from overdue counts', async () => {
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const items = ['TODO', 'DONE'].map(status => ({
    project, dueDate: '2020-01-05', item: { id: { value: status }, title: '工作' + status, status, type: 'TASK' }
  }))
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items, incomplete: false } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '查看已逾期的工作项，共1项' }))
  expect(screen.getByLabelText('完成日期筛选')).toHaveValue('overdue')
  expect(screen.getByText('工作TODO')).toBeVisible()
  expect(screen.queryByText('工作DONE')).toBeNull()
  await fireEvent.click(screen.getByRole('button', { name: '查看已完成的工作项，共1项' }))
  expect(screen.getByText('工作DONE')).toBeVisible()
  expect(screen.queryByText('工作TODO')).toBeNull()
})
