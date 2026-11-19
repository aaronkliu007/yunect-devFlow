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
