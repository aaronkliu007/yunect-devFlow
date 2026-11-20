import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectStatusActivity from '../src/components/ProjectStatusActivity.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目'}
afterEach(()=>vi.unstubAllGlobals())
it('shows recent status transitions and opens the work item',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{itemId:{value:'i1'},title:'接口开发',type:'TASK',version:2,from:'TODO',to:'IN_PROGRESS',actorSubject:'开发',occurredAt:'2026-11-20T07:00:00Z'}])))
 const view=render(ProjectStatusActivity,{props:{accessToken:'token',selection,active:true}})
 expect(await screen.findByText('待处理 → 进行中')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'查看工作项 接口开发'}))
 expect(view.emitted('open')?.[0]).toEqual(['i1'])
})
it('removes old project data and signals revoked access',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([{itemId:{value:'i1'},title:'旧任务',type:'TASK',version:2,from:'TODO',to:'IN_PROGRESS',actorSubject:'开发',occurredAt:'2026-11-20T07:00:00Z'}])).mockResolvedValueOnce({ok:false,status:403}))
 const view=render(ProjectStatusActivity,{props:{accessToken:'token',selection,active:true}})
 await screen.findByText('旧任务')
 await view.rerender({selection:{...selection,project:'other'}})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1))
 expect(screen.queryByText('旧任务')).not.toBeInTheDocument()
})
