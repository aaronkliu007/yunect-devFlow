import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ReleaseRequirementAcceptance from '../src/components/ReleaseRequirementAcceptance.vue'

const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},active:true,requirements:[{id:'r1',version:2},{id:'r2',version:1},{id:'r3',version:3},{id:'r4',version:1}]}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('summarizes acceptance for the versions in the release scope',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({
  r1:{requirementVersion:2,lifecycle:{status:'ACCEPTED',acceptedRequirementVersion:2,acceptanceOutdated:false}},
  r2:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptedRequirementVersion:null,acceptanceOutdated:false}},
  r3:{requirementVersion:3,lifecycle:{status:'ACCEPTED',acceptedRequirementVersion:2,acceptanceOutdated:true}},
  r4:{requirementVersion:1,lifecycle:{status:'REJECTED',acceptedRequirementVersion:null,acceptanceOutdated:false}}
 })))
 render(ReleaseRequirementAcceptance,{props});expect(await screen.findByText('已验收 1')).toBeVisible();expect(screen.getByText('待验收或处理中 1')).toBeVisible();expect(screen.getByText('需重新验收 1')).toBeVisible();expect(screen.getByText('验收未通过 1')).toBeVisible()
})
it('does not treat missing or concurrently changed versions as accepted',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({r1:{requirementVersion:3,lifecycle:{status:'ACCEPTED',acceptedRequirementVersion:3,acceptanceOutdated:false}}})))
 render(ReleaseRequirementAcceptance,{props});expect(await screen.findByText('验收状态待核对 4')).toBeVisible();expect(screen.getByText('已验收 0')).toBeVisible()
})
it('removes results and reports access loss',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(ReleaseRequirementAcceptance,{props});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText(/已验收/)).toBeNull()
})
it('checks all release requirements in bounded batches',async()=>{
 const requirements=Array.from({length:101},(_,n)=>({id:`r${n}`,version:1}))
 const fetcher=vi.fn(async(url:string)=>{const ids=new URL(url,'http://localhost').searchParams.getAll('ids');return ok(Object.fromEntries(ids.map(id=>[id,{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}])))})
 vi.stubGlobal('fetch',fetcher);render(ReleaseRequirementAcceptance,{props:{...props,requirements}})
 expect(await screen.findByText('待验收或处理中 101')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
 expect(new URL(fetcher.mock.calls[0]![0] as string,'http://localhost').searchParams.getAll('ids')).toHaveLength(100)
})
it('opens a requirement from the selected acceptance group',async()=>{
 const requirements=[{id:'r1',version:1,title:'客户授权需求'},{id:'r2',version:1,title:'上线准备'}]
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptedRequirementVersion:null,acceptanceOutdated:false}},r2:{requirementVersion:1,lifecycle:{status:'ACCEPTED',acceptedRequirementVersion:1,acceptanceOutdated:false}}})))
 const view=render(ReleaseRequirementAcceptance,{props:{...props,requirements,canOpen:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}))
 await fireEvent.click(screen.getByRole('button',{name:'打开需求 客户授权需求'}))
 expect(view.emitted('open')?.[0]).toEqual([{id:'r1',version:1,title:'客户授权需求'}]);expect(screen.queryByText('上线准备')).toBeNull()
})
it('keeps acceptance counts read-only when navigation is disabled',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}})))
 render(ReleaseRequirementAcceptance,{props:{...props,requirements:[{id:'r1',version:1,title:'需求'}],canOpen:false}})
 expect(await screen.findByText('待验收或处理中 1')).toBeVisible()
 expect(screen.queryByRole('button',{name:'待验收或处理中 1'})).toBeNull()
})
it('shows public numbers for the expanded requirements',async()=>{
 const requirements=[{id:'r1',version:1,title:'客户授权需求'}]
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({r1:123456}):ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}})))
 render(ReleaseRequirementAcceptance,{props:{...props,requirements,canOpen:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}))
 expect(await screen.findByText('REQ-123456')).toBeVisible()
})
it('clears the expanded requirements when number access is revoked',async()=>{
 let deny!:(value:unknown)=>void;const pending=new Promise(resolve=>{deny=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?pending:ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}})))
 const view=render(ReleaseRequirementAcceptance,{props:{...props,requirements:[{id:'r1',version:1,title:'保密需求'}],canOpen:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}));expect(screen.getByText('保密需求')).toBeVisible()
 deny({ok:false,status:403});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]))
 expect(screen.queryByText('保密需求')).toBeNull();expect(screen.queryByText('待验收或处理中 1')).toBeNull()
})
it('keeps the requirement accessible and reports unavailable numbers after a temporary error',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?{ok:false,status:503}:ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}})))
 render(ReleaseRequirementAcceptance,{props:{...props,requirements:[{id:'r1',version:1,title:'需求'}],canOpen:true,publicNumberEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}))
 expect(await screen.findByText('部分需求编号暂不可用。')).toBeVisible()
 expect(screen.getByRole('button',{name:'打开需求 需求'})).toBeEnabled()
})
