import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DeliveryWorkOverview from '../src/components/DeliveryWorkOverview.vue'
afterEach(()=>vi.unstubAllGlobals())
it('opens the project anomaly view for unknown states',async()=>{const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},summary:[{type:'TASK',status:'UNKNOWN',count:2}]};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}));const view=render(DeliveryWorkOverview,{props:{accessToken:'token',active:true,unknownDetailsEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看交付项目状态未知工作项'}));expect(view.emitted()['open-unknown']?.[0]).toEqual([{tenant:'t',project:'p',name:'交付项目'}])})
it('does not interpret malformed or duplicate status groups as valid counts',async()=>{const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},summary:[{type:'TASK',status:'TODO',count:1},{type:'TASK',status:'TODO',count:1}]};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}));render(DeliveryWorkOverview,{props:{accessToken:'token',active:true}});await screen.findByRole('button',{name:'交付项目'});expect(screen.queryByRole('button',{name:'查看交付项目未完成任务'})).not.toBeInTheDocument();expect(screen.getAllByText('不可用').length).toBeGreaterThan(0)})
it('shows project work counts separately and opens the project',async()=>{const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},summary:[{type:'TASK',status:'DONE',count:3},{type:'TASK',status:'BLOCKED',count:2},{type:'DEFECT',status:'UNKNOWN',count:1}]};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}));const view=render(DeliveryWorkOverview,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'交付项目'}));expect(screen.getByText('3')).toBeVisible();expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'}])})

it('opens completed tasks from their count',async()=>{const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},summary:[{type:'TASK',status:'DONE',count:3}]};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}));const view=render(DeliveryWorkOverview,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看交付项目已完成任务'}));expect(view.emitted()['open-filter']![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},'TASK','DONE'])})

it('opens the matching unfinished and blocked work filters',async()=>{
  const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},summary:[{type:'TASK',status:'BLOCKED',count:2},{type:'DEFECT',status:'IN_PROGRESS',count:1}]}
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}))
  const view=render(DeliveryWorkOverview,{props:{accessToken:'token',active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'查看交付项目未完成任务'}))
  await fireEvent.click(screen.getByRole('button',{name:'查看交付项目未完成缺陷'}))
  await fireEvent.click(screen.getByRole('button',{name:'查看交付项目已阻塞工作项'}))
  expect(view.emitted()['open-filter']).toEqual([
    [{tenant:'t',project:'p',name:'交付项目'},'TASK','UNFINISHED'],
    [{tenant:'t',project:'p',name:'交付项目'},'DEFECT','UNFINISHED'],
    [{tenant:'t',project:'p',name:'交付项目'},'ALL','BLOCKED'],
  ])
})
