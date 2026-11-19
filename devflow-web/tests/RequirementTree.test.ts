import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementTree from '../src/components/RequirementTree.vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},active:true}
it('loads roots, expands a child, pages, and opens the selected requirement',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'r1',version:1,title:'主需求'}],nextCursor:'r1'})).mockResolvedValueOnce(ok({items:[{id:'c1',version:2,title:'子需求'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r2',version:1,title:'其他需求'}],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props});await fireEvent.click(await screen.findByRole('button',{name:'展开 主需求'}));expect(await screen.findByRole('button',{name:'子需求'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'子需求'}));expect(view.emitted().open?.[0]).toEqual([{id:'c1',version:2,title:'子需求'}]);await fireEvent.click(screen.getByRole('button',{name:'加载更多根需求'}));expect(await screen.findByRole('button',{name:'其他需求'})).toBeVisible();expect(String(mock.mock.calls[2]![0])).toContain('after=r1')
})
it('clears loaded names when project access is revoked',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'r1',version:1,title:'受保护需求'}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props});await fireEvent.click(await screen.findByRole('button',{name:'展开 受保护需求'}));await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受保护需求')).not.toBeInTheDocument()
})
it('renders work item roots and children using the shared tree pattern',async()=>{
 const root={id:{value:'p1'},version:1,title:'父任务',status:'IN_PROGRESS',type:'TASK'},child={id:{value:'c1'},version:1,title:'子缺陷',status:'TODO',type:'DEFECT'};const mock=vi.fn().mockResolvedValueOnce(ok({items:[root],nextCursor:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(RequirementTree,{props:{...props,kind:'work-item'}});await fireEvent.click(await screen.findByRole('button',{name:'展开 父任务'}));await fireEvent.click(await screen.findByRole('button',{name:'子缺陷'}));expect(view.emitted().open?.[0]).toEqual([{id:'c1',version:1,title:'子缺陷',status:'TODO',type:'DEFECT'}]);expect(String(mock.mock.calls[0]![0])).toContain('/work-items/tree/roots');expect(screen.getByText('进行中')).toBeVisible()
})

it('shows lifecycle status for roots and expanded child requirements',async()=>{
 const root={id:'r1',version:1,title:'主需求'},child={id:'c1',version:2,title:'子需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok(url.includes('c1')?{r1:{requirementVersion:1,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false}},c1:{requirementVersion:2,lifecycle:{status:'ACCEPTED',acceptanceOutdated:true}}}:{r1:{requirementVersion:1,lifecycle:{status:'IN_PROGRESS',acceptanceOutdated:false}}}):url.includes('/tree/roots')?ok({items:[root],nextCursor:null}):ok({items:[child],nextCursor:null})));render(RequirementTree,{props:{...props,lifecycleEnabled:true}});expect(await screen.findByText('进行中')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'展开 主需求'}));expect(await screen.findByText('需重新验收')).toBeVisible()
})

it('removes tree content when lifecycle lookup reports revoked access',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?{ok:false,status:403}:ok({items:[{id:'r1',version:1,title:'受限需求'}],nextCursor:null})));const view=render(RequirementTree,{props:{...props,lifecycleEnabled:true}});await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByText('受限需求')).not.toBeInTheDocument()
})

it('shows the acceptance owner in the requirement tree',async()=>{const root={id:'r1',version:1,title:'主需求'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/lifecycle/batch')?ok({r1:{requirementVersion:1,lifecycle:{status:'READY_FOR_ACCEPTANCE',acceptanceOutdated:false},ownerIssuer:'iss',ownerSubject:'product'}}):ok({items:[root],nextCursor:null})));render(RequirementTree,{props:{...props,lifecycleEnabled:true,acceptanceOwnerEnabled:true}});expect(await screen.findByText('product')).toBeVisible();expect(screen.getByRole('columnheader',{name:'验收负责人'})).toBeVisible()})
