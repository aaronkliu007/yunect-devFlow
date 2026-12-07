import { fireEvent,render,screen,waitFor } from '@testing-library/vue'
import { afterEach,beforeEach,expect,it,vi } from 'vitest'
import MsgFlowRecovery from '../src/components/MsgFlowRecovery.vue'
import { saveMsgFlowRecovery } from '../src/msgFlowRecovery'
const locator={tenant:'team',project:'project',id:'11111111-1111-4111-8111-111111111111'}
beforeEach(()=>{sessionStorage.clear();saveMsgFlowRecovery(locator)})
afterEach(()=>{vi.unstubAllGlobals();vi.restoreAllMocks()})
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('rechecks project and item permissions before showing or opening the recovered work',async()=>{
 const fetch=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW']):path.endsWith('/summary')?ok({name:'测试项目'}):ok({id:{value:locator.id},project:{tenantId:{value:'team'},localId:'project'},title:'需要跟进'}));vi.stubGlobal('fetch',fetch)
 const view=render(MsgFlowRecovery,{props:{accessToken:'token',revision:0}});expect(screen.getByText('上次交接的工作项结果尚待核对。')).toBeTruthy();expect(screen.queryByText('需要跟进')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));await screen.findByText('需要跟进');await fireEvent.click(screen.getByRole('button',{name:'打开工作项'}));expect(view.emitted('open-item')?.[0]).toEqual([{id:{value:locator.id},project:{tenant:'team',project:'project',name:'测试项目'}}]);expect(fetch).toHaveBeenCalledTimes(4)
})
it('does not reveal work item details when project access is denied',async()=>{
 const fetch=vi.fn().mockResolvedValue({ok:false,status:403});vi.stubGlobal('fetch',fetch);render(MsgFlowRecovery,{props:{accessToken:'different-user',revision:0}})
 await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));await screen.findByText('工作项不存在或当前无权查看，请检查项目权限。');expect(screen.queryByRole('button',{name:'打开工作项'})).toBeNull();expect(fetch).toHaveBeenCalledTimes(1)
})
it('does not erase the record without explicit confirmation',async()=>{
 vi.spyOn(window,'confirm').mockReturnValue(false);render(MsgFlowRecovery,{props:{accessToken:'token',revision:0}});await fireEvent.click(screen.getByRole('button',{name:'移除核对记录'}));expect(sessionStorage.length).toBe(1)
 vi.mocked(window.confirm).mockReturnValue(true);await fireEvent.click(screen.getByRole('button',{name:'移除核对记录'}));await waitFor(()=>expect(sessionStorage.length).toBe(0))
})

it('clears a verified result when the signed-in account changes',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW']):path.endsWith('/summary')?ok({name:'测试项目'}):ok({id:{value:locator.id},project:{tenantId:{value:'team'},localId:'project'},title:'需要跟进'})))
 const view=render(MsgFlowRecovery,{props:{accessToken:'first-user',revision:0}});await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));await screen.findByText('需要跟进');await view.rerender({accessToken:'second-user',revision:0});expect(screen.queryByText('需要跟进')).toBeNull();expect(screen.queryByRole('button',{name:'打开工作项'})).toBeNull()
})
it('does not display a stale response after account changes during verification',async()=>{
 let resolve:(value:unknown)=>void=()=>{};const delayed=new Promise(r=>{resolve=r});vi.stubGlobal('fetch',vi.fn(async()=>await delayed))
 const view=render(MsgFlowRecovery,{props:{accessToken:'first-user',revision:0}});await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));await view.rerender({accessToken:'second-user',revision:0});resolve(ok(['VIEW']));await waitFor(()=>expect(screen.queryByText('需要跟进')).toBeNull());expect(screen.queryByRole('button',{name:'打开工作项'})).toBeNull()
})
