import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import UnknownStatusRepairHistory from '../src/components/UnknownStatusRepairHistory.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('loads audit history and clears protected records if access is revoked',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{requestId:'r',oldStatus:'old',newStatus:'TODO',reason:'核实后更正',actorIssuer:'company',actorSubject:'alice',resultVersion:3,createdAt:'2026-11-22T10:00:00'}],nextBefore:3})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher)
 const view=render(UnknownStatusRepairHistory,{props:{accessToken:'token',tenant:'t',project:'p',itemId:'i'}});await fireEvent.click(screen.getByRole('button',{name:'查看异常状态更正记录'}));expect(await screen.findByText(/核实后更正/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多更正记录'}));await waitFor(()=>expect(view.emitted('access-denied')).toEqual([[403]]));expect(screen.queryByText(/核实后更正/)).not.toBeInTheDocument()
})
it('clears history on navigation and ignores an earlier delayed response',async()=>{
 let finish!:(response:unknown)=>void;vi.stubGlobal('fetch',vi.fn().mockReturnValue(new Promise(resolve=>{finish=resolve})))
 const view=render(UnknownStatusRepairHistory,{props:{accessToken:'token',tenant:'t',project:'p',itemId:'i',active:true}});await fireEvent.click(screen.getByRole('button',{name:'查看异常状态更正记录'}));await view.rerender({active:false});finish(ok({items:[{requestId:'r',oldStatus:'old',newStatus:'TODO',reason:'保密原因',actorIssuer:'company',actorSubject:'alice',resultVersion:3,createdAt:'now'}],nextBefore:null}));await new Promise(resolve=>setTimeout(resolve,0));await view.rerender({active:true});expect(screen.queryByText(/保密原因/)).not.toBeInTheDocument()
})
