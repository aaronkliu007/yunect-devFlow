import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DeliveryWeeklyOverview from '../src/components/DeliveryWeeklyOverview.vue'
afterEach(()=>vi.unstubAllGlobals())
it('opens the selected project and applied reporting week',async()=>{
 const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},progress:{state:'DRAFT',required:true,ownerSubject:'负责人',capturedAt:null,submittedAt:null}}
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item],incomplete:false}})})))
 const view=render(DeliveryWeeklyOverview,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'交付项目'}));expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},(screen.getByLabelText('周报统计周期') as HTMLInputElement).value]);expect(screen.getByRole('cell',{name:'草稿'})).toBeVisible()
})
it('shows snapshot metrics and distinguishes missing test data from zero',async()=>{
 const rows=[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目A'},progress:{state:'DRAFT'},snapshot:{metrics:[{type:'TASK',status:'TODO',count:2},{type:'DEFECT',status:'IN_PROGRESS',count:3}],quality:{availability:'READY',counts:{PASS:0,FAIL:1}}}},{project:{project:{tenantId:{value:'t'},localId:'q'},name:'项目B'},progress:{state:'MISSING_SNAPSHOT'},snapshot:null}]
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:rows,incomplete:false}})})))
 render(DeliveryWeeklyOverview,{props:{accessToken:'token',active:true}})
 expect(await screen.findByRole('cell',{name:'2'})).toBeVisible();expect(screen.getByRole('cell',{name:'3'})).toBeVisible();expect(screen.getByRole('cell',{name:'0 / 1'})).toBeVisible();expect(screen.getByRole('cell',{name:'无快照'})).toBeVisible()
})
it('shows cross-project run failures for the selected week and opens its project',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'}
 const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:url.includes('/weekly-attempts?')?{items:[{project,attempt:{id:'a',kind:'CAPTURE',at:'2026-11-23T00:00:00Z',outcome:'FAILED',actorSubject:'bot'}}],incomplete:false}:{items:[],incomplete:false}})}));vi.stubGlobal('fetch',fetcher)
 const view=render(DeliveryWeeklyOverview,{props:{accessToken:'token',active:true}});await screen.findByText('当前没有符合条件的项目。');await fireEvent.click(screen.getByRole('button',{name:'运行记录'}));expect(await screen.findByRole('cell',{name:'失败'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'交付项目'}));expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},'2026-11-16'])
})
