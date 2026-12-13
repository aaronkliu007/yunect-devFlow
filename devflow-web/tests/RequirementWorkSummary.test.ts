import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementWorkSummary from '../src/components/RequirementWorkSummary.vue'
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},requirementId:'r',version:2,active:true}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('shows all work progress and distinguishes requirement versions',async()=>{
 const fetcher=vi.fn(async(_url:string)=>ok({total:3,todo:1,inProgress:0,blocked:1,readyForTest:0,done:1,unknown:0,older:1,current:1,newer:1,unknownVersion:0}));vi.stubGlobal('fetch',fetcher)
 render(RequirementWorkSummary,{props});expect(await screen.findByText('关联 3')).toBeVisible();expect(screen.getByText('阻塞 1')).toBeVisible();expect(screen.getByText('关联版本：当前 1 · 较早 1 · 较新 1')).toBeVisible();expect(fetcher.mock.calls[0]![0]).toContain('/requirements/r/work-items/summary?version=2')
})
it('does not display inconsistent summary counts',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>ok({total:2,todo:0,inProgress:0,blocked:0,readyForTest:0,done:1,unknown:0,older:0,current:2,newer:0,unknownVersion:0})))
 render(RequirementWorkSummary,{props});expect(await screen.findByText('工作项进展暂不可用。')).toBeVisible();expect(screen.queryByText('关联 2')).toBeNull()
})
it('clears the summary when project access is revoked',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));const view=render(RequirementWorkSummary,{props});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText(/关联 \d/)).toBeNull()
})
it('emits a status when drilling into its count',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>ok({total:2,todo:1,inProgress:0,blocked:1,readyForTest:0,done:0,unknown:0,older:0,current:2,newer:0,unknownVersion:0})))
 const view=render(RequirementWorkSummary,{props:{...props,filterEnabled:true,selected:null}});await fireEvent.click(await screen.findByRole('button',{name:'阻塞 1'}));expect(view.emitted('filter')?.[0]).toEqual(['BLOCKED'])
})
