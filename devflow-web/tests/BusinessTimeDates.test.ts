import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalTime from '../src/components/PersonalTime.vue'
import TimeEntryPanel from '../src/components/TimeEntryPanel.vue'
import ProjectTimeMetrics from '../src/components/ProjectTimeMetrics.vue'
import DeliveryTimeOverview from '../src/components/DeliveryTimeOverview.vue'

// Sunday in Los Angeles is already Monday in Beijing.
const instant=Date.parse('2026-12-13T16:30:00Z')
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})
it('defaults registration to the Beijing business date and preserves a chosen date',()=>{
 vi.spyOn(Date,'now').mockReturnValue(instant)
 const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',title:'任务',canLog:true}})
 expect(screen.getByLabelText('工作日期')).toHaveValue('2026-12-14')
 view.unmount()
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'i',title:'任务',canLog:true,initialRegistrationDate:'2026-12-10'}})
 expect(screen.getByLabelText('工作日期')).toHaveValue('2026-12-10')
})
it('queries this and last Beijing business week across the week boundary',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(instant)
 const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})})
 vi.stubGlobal('fetch',fetcher)
 render(PersonalTime,{props:{accessToken:'token',active:true}})
 await screen.findByText('当前筛选条件下没有工时记录。')
 await fireEvent.click(screen.getByRole('button',{name:'本周'}))
 await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2))
 expect(screen.getByLabelText('开始日期')).toHaveValue('2026-12-14')
 expect(screen.getByLabelText('结束日期')).toHaveValue('2026-12-20')
 await fireEvent.click(screen.getByRole('button',{name:'上周'}))
 await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3))
 expect(String(fetcher.mock.calls[2]![0])).toContain('from=2026-12-07&to=2026-12-13')
})
it('uses the same seven Beijing dates for project and delivery metrics',()=>{
 vi.spyOn(Date,'now').mockReturnValue(instant)
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false,entryCount:0,hours:0,activities:[]}})}))
 render(ProjectTimeMetrics,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW_PROJECT_TIME']}}})
 render(DeliveryTimeOverview,{props:{accessToken:'token',active:true}})
 expect(screen.getByLabelText('项目工时开始日期')).toHaveValue('2026-12-08')
 expect(screen.getByLabelText('项目工时结束日期')).toHaveValue('2026-12-14')
 expect(screen.getByLabelText('交付工时开始日期')).toHaveValue('2026-12-08')
 expect(screen.getByLabelText('交付工时结束日期')).toHaveValue('2026-12-14')
})
