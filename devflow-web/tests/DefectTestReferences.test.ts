import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DefectTestReferences from '../src/components/DefectTestReferences.vue'
afterEach(()=>vi.unstubAllGlobals())
it('opens a linked execution with its original case version',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{linkId:'l',caseId:'c',executionId:'e',caseVersion:2,caseTitle:'登录测试',result:'FAIL',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'}],nextCursor:null}})}));const view=render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:false}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试'}));expect(await screen.findByText(/第 2 版 · 失败/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'登录测试'}));expect(view.emitted('open')).toEqual([[{caseId:'c',executionId:'e'}]])})
it('clears linked data if project access is revoked',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:false}});await fireEvent.click(screen.getByRole('button',{name:'查看关联测试'}));expect(view.emitted('scope-denied')).toHaveLength(1)})

it('loads linked execution facts for retest while blocking navigation with unsaved notes',async()=>{
 const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{linkId:'l',caseId:'c',executionId:'e',caseVersion:2,caseTitle:'支付回归',result:'PASS',actorSubject:'tester',executedAt:'2026-11-20T00:00:00'}],nextCursor:null}})});vi.stubGlobal('fetch',fetcher)
 const view=render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:true,autoLoad:true}})
 expect(await screen.findByText(/第 2 版 · 通过/)).toBeVisible();expect(screen.getByRole('button',{name:'支付回归'})).toBeDisabled()
 await view.rerender({blocked:false});expect(screen.getByRole('button',{name:'支付回归'})).toBeEnabled()
})
it('waits for the parent read operation to finish before automatic loading',async()=>{
 const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],nextCursor:null}})});vi.stubGlobal('fetch',fetcher)
 const view=render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:false,readBlocked:true,autoLoad:true}})
 expect(fetcher).not.toHaveBeenCalled();await view.rerender({readBlocked:false});expect(await screen.findByText('暂无关联测试。')).toBeVisible()
})
it('shows the local executor name instead of its internal identifier',async()=>{
 const id='a25a5b11-ea41-40e7-bac1-628169319caf'
 const fetcher=vi.fn().mockImplementation(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('local-names')?{[id]:'张测试'}:{items:[{linkId:'l',caseId:'c',executionId:'e',caseVersion:1,caseTitle:'回归验证',result:'PASS',actorIssuer:'https://devflow.local.invalid',actorSubject:id,executedAt:'2026-11-20T00:00:00'}],nextCursor:null}})}));vi.stubGlobal('fetch',fetcher)
 render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:false,autoLoad:true}})
 expect(await screen.findByText(/张测试/)).toBeVisible();expect(screen.queryByText(new RegExp(id))).toBeNull()
})
it('clears test facts when name lookup reports revoked access',async()=>{
 const id='a25a5b11-ea41-40e7-bac1-628169319caf'
 vi.stubGlobal('fetch',vi.fn().mockImplementation(async (url:string)=>url.includes('local-names')?{ok:false,status:403}:{ok:true,json:async()=>({success:true,result:{items:[{linkId:'l',caseId:'c',executionId:'e',caseVersion:1,caseTitle:'回归验证',result:'PASS',actorIssuer:'https://devflow.local.invalid',actorSubject:id,executedAt:'2026-11-20T00:00:00'}],nextCursor:null}})}))
 const view=render(DefectTestReferences,{props:{accessToken:'t',selection:{tenant:'a',project:'p',name:'项目'},defectId:'d',blocked:false,autoLoad:true}})
 await screen.findByRole('button',{name:'查看关联测试'});await vi.waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByText('回归验证')).toBeNull()
})
