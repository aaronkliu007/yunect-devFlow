import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DeliveryWeeklyRuns from '../src/components/DeliveryWeeklyRuns.vue'
afterEach(()=>vi.unstubAllGlobals())
it('filters authorized weekly runs by project and type',async()=>{
 const project=(id:string,name:string)=>({project:{tenantId:{value:'t'},localId:id},name})
 const items=[{project:project('p1','数据平台'),attempt:{id:'a',kind:'CAPTURE',at:'2026-11-23T00:00:00Z',outcome:'UNAVAILABLE',reasonCode:'OUTSIDE_WINDOW',actorSubject:'bot'}},{project:project('p2','客户项目'),attempt:{id:'b',kind:'GENERATION',at:'2026-11-23T00:01:00Z',outcome:'READY',actorSubject:'bot'}}]
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})})))
 render(DeliveryWeeklyRuns,{props:{accessToken:'token',active:true,week:'2026-11-16'}});await screen.findByRole('button',{name:'数据平台'});expect(screen.getByText('超出执行窗口')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索运行项目'),'客户');expect(screen.queryByRole('button',{name:'数据平台'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'客户项目'})).toBeVisible();await fireEvent.update(screen.getByLabelText('运行类型'),'CAPTURE');expect(screen.queryByRole('button',{name:'客户项目'})).not.toBeInTheDocument()
})
