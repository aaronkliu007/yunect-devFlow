import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementStatusActivity from '../src/components/RequirementStatusActivity.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目'}
afterEach(()=>vi.unstubAllGlobals())
it('opens the current requirement version from a status change',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{id:'r1',version:2,title:'客户登记',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T07:00:00Z'}])))
 const view=render(RequirementStatusActivity,{props:{accessToken:'token',selection,active:true}})
 expect(await screen.findByText('规划中 → 进行中')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'查看需求 客户登记'}))
 expect(view.emitted('open')?.[0]).toEqual([{id:'r1',version:2,title:'客户登记'}])
})
it('clears old results when project access is revoked',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([{id:'r1',version:1,title:'保密需求',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T07:00:00Z'}])).mockResolvedValueOnce({ok:false,status:403}))
 const view=render(RequirementStatusActivity,{props:{accessToken:'token',selection,active:true}})
 await screen.findByText('保密需求');await view.rerender({selection:{...selection,project:'other'}})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByText('保密需求')).not.toBeInTheDocument()
})
