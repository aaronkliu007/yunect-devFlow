import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalWeekly from '../src/components/PersonalWeekly.vue'
afterEach(()=>vi.unstubAllGlobals())
it('filters actionable weekly reports and restores the chosen period after navigation',async()=>{const item=(name:string,id:string,state:string)=>({project:{project:{tenantId:{value:'t'},localId:id},name},progress:{state}});const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item('项目甲','a','DRAFT'),item('项目乙','b','SUBMITTED'),item('项目丙','c','MISSING_SNAPSHOT')],incomplete:false}})}));vi.stubGlobal('fetch',fetcher);const view=render(PersonalWeekly,{props:{accessToken:'token',active:true,opening:false}});await screen.findByRole('button',{name:'项目甲'});await fireEvent.update(screen.getByLabelText('周报状态筛选'),'pending');expect(screen.queryByRole('button',{name:'项目乙'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'项目丙'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'上一周'}));await screen.findByRole('button',{name:'项目甲'});await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByRole('button',{name:'项目甲'})).toBeVisible();expect(screen.getByLabelText('我的周报周期')).toHaveValue('2026-11-09');expect(screen.getByLabelText('周报状态筛选')).toHaveValue('pending');expect(screen.queryByRole('button',{name:'项目乙'})).not.toBeInTheDocument()})
it('shows the responsible project and opens the selected week',async()=>{
 const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},progress:{state:'DRAFT'}}
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item],incomplete:true}})})))
 const view=render(PersonalWeekly,{props:{accessToken:'token',active:true,opening:false}})
 await fireEvent.click(await screen.findByRole('button',{name:'交付项目'}))
 expect(screen.getByLabelText('我的周报周期')).toHaveValue('2026-11-16')
 expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},(screen.getByLabelText('我的周报周期') as HTMLInputElement).value])
 expect(screen.getByRole('cell',{name:'待提交'})).toBeVisible()
 expect(screen.getByText('部分项目数据暂不可用，列表可能不完整。')).toBeVisible()
})
it('switches weeks and opens the project in the displayed period',async()=>{
 const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},progress:{state:'DRAFT'}}
 const fetcher=vi.fn(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item],incomplete:false}})}));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalWeekly,{props:{accessToken:'token',active:true,opening:false}})
 await screen.findByRole('button',{name:'交付项目'});await fireEvent.click(screen.getByRole('button',{name:'上一周'}));await screen.findByRole('button',{name:'交付项目'});expect(screen.getByLabelText('我的周报周期')).toHaveValue('2026-11-09');expect(fetcher).toHaveBeenCalledWith(expect.stringContaining('week=2026-11-09'),expect.anything());await fireEvent.click(screen.getByRole('button',{name:'交付项目'}));expect((view.emitted().open![0] as unknown[])[1]).toBe('2026-11-09')
})
