import { afterEach, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/vue'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'

afterEach(() => { vi.unstubAllEnvs(); vi.unstubAllGlobals() })
it('offers a configured discussion link for a visible work item without putting its title in the URL', async () => {
  vi.stubEnv('VITE_MSGFLOW_ORIGIN', 'https://messages.example.test')
  const id='48ce90ea-6206-46a6-b00a-a2c7356a9046'
  const item={id:{value:id},title:'内部任务标题',status:'TODO',version:1,type:'TASK'}
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/details')?ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item])))
  render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'查看详情 内部任务标题'}))
  const link=await screen.findByRole('link',{name:'查看关联讨论'})
  expect(link).toHaveAttribute('href',`https://messages.example.test/#/discussion?project=p&id=${id}`)
  expect(link.getAttribute('href')).not.toContain('内部任务标题')
  expect(link).toHaveAttribute('rel','noopener noreferrer')
})

it('does not render an entry for an untrusted destination', async () => {
  vi.stubEnv('VITE_MSGFLOW_ORIGIN','http://external.example.test')
  const item={id:{value:'48ce90ea-6206-46a6-b00a-a2c7356a9046'},title:'任务',status:'TODO',version:1,type:'TASK'}
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/details')?ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}}):ok([item])))
  render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'查看详情 任务'}))
  expect(screen.queryByRole('link',{name:'查看关联讨论'})).not.toBeInTheDocument()
})
