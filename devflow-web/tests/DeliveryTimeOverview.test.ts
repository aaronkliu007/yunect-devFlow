import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DeliveryTimeOverview from '../src/components/DeliveryTimeOverview.vue'
afterEach(()=>vi.unstubAllGlobals())
it('shows recorded hours and opens the project',async()=>{const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},entryCount:3,hours:12.5};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}));const view=render(DeliveryTimeOverview,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'交付项目'}));expect(screen.getByText('12.5')).toBeVisible();expect(screen.getByText(/有效登记工时/)).toBeVisible();expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'}])})
it('opens the exact applied date range for valid recorded hours',async()=>{
 const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},entryCount:3,hours:12.5}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[item],incomplete:false}})}))
 const view=render(DeliveryTimeOverview,{props:{accessToken:'token',active:true,drilldownEnabled:true}})
 const open=await screen.findByRole('button',{name:'查看交付项目工时明细'});await fireEvent.click(open)
 expect(view.emitted()['open-time']![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},{from:(screen.getByLabelText('交付工时开始日期') as HTMLInputElement).value,to:(screen.getByLabelText('交付工时结束日期') as HTMLInputElement).value,activeOnly:true}])
 await fireEvent.update(screen.getByLabelText('交付工时开始日期'),'2026-01-01');expect(open).toBeDisabled()
})
