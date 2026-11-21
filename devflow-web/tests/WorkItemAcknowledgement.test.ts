import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import WorkItemAcknowledgement from '../src/components/WorkItemAcknowledgement.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',tenant:'t',project:'p',workItemId:'w1'}
afterEach(()=>vi.unstubAllGlobals())
it('confirms the assigned work without changing its status',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true})).mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:true,acknowledgedAt:'2026-11-20T08:00:00Z',canAcknowledge:false}));vi.stubGlobal('fetch',fetcher);render(WorkItemAcknowledgement,{props});await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect(await screen.findByText('已接手')).toBeVisible();expect(screen.getByLabelText('接手时间')).toHaveAttribute('datetime','2026-11-20T08:00:00Z');expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toMatchObject({assignmentVersion:2,requestId:expect.any(String)});expect(fetcher.mock.calls[1]![1].method).toBe('POST')
})
it('reconciles an uncertain result before allowing another confirmation',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:true,acknowledgedAt:'2026-11-20T08:00:00Z',canAcknowledge:false}));vi.stubGlobal('fetch',fetcher);render(WorkItemAcknowledgement,{props});await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));await fireEvent.click(await screen.findByRole('button',{name:'核对接手状态'}));expect(await screen.findByText('已接手')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(3)
})
it('hides the action when the viewer is not the assignee or history is unknown',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:false})));render(WorkItemAcknowledgement,{props});expect(await screen.findByText('待接手')).toBeVisible();expect(screen.queryByRole('button',{name:'确认接手'})).not.toBeInTheDocument()
})
it('clears state and reports access loss',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:false,status:403}));const view=render(WorkItemAcknowledgement,{props});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByRole('button',{name:'确认接手'})).not.toBeInTheDocument()
})

it('refreshes after reassignment without treating it as project permission loss',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({assignmentVersion:3,acknowledged:false,acknowledgedAt:null,canAcknowledge:false}));vi.stubGlobal('fetch',fetcher);const view=render(WorkItemAcknowledgement,{props});await fireEvent.click(await screen.findByRole('button',{name:'确认接手'}));expect(await screen.findByText('分派或接手状态已变化，请核对。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'核对接手状态'}));expect(await screen.findByText('待接手')).toBeVisible();expect(screen.queryByRole('button',{name:'确认接手'})).not.toBeInTheDocument();expect(view.emitted('access-denied')).toBeUndefined()
})

it('does not label an unverifiable assignment as pending',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({assignmentVersion:null,acknowledged:null,acknowledgedAt:null,canAcknowledge:false})));render(WorkItemAcknowledgement,{props});expect(await screen.findByText('未知或未分派')).toBeVisible();expect(screen.queryByText('待接手')).not.toBeInTheDocument()
})

it('loads paged acknowledgement history and clears it on access loss',async()=>{
 const state={assignmentVersion:4,acknowledged:true,acknowledgedAt:'2026-11-20T08:00:00Z',canAcknowledge:false};const fetcher=vi.fn().mockResolvedValueOnce(ok(state)).mockResolvedValueOnce(ok({items:[{assignmentVersion:4,actorIssuer:'issuer',actorSubject:'alice',acknowledgedAt:'2026-11-20T08:00:00Z'}],nextBefore:4})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher);const view=render(WorkItemAcknowledgement,{props:{...props,historyEnabled:true}});await screen.findByText('已接手');await fireEvent.click(screen.getByRole('button',{name:'接手记录'}));expect(await screen.findByText('alice')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'更多接手记录'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText('alice')).not.toBeInTheDocument()
})

it('does not let an older history response overwrite the confirmation refresh',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:false,acknowledgedAt:null,canAcknowledge:true})).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({assignmentVersion:2,acknowledged:true,acknowledgedAt:'2026-11-20T08:00:00Z',canAcknowledge:false})).mockResolvedValueOnce(ok({items:[{assignmentVersion:2,actorIssuer:'issuer',actorSubject:'new',acknowledgedAt:'2026-11-20T08:00:00Z'}],nextBefore:null}));vi.stubGlobal('fetch',fetcher);render(WorkItemAcknowledgement,{props:{...props,historyEnabled:true}});await screen.findByRole('button',{name:'确认接手'});await fireEvent.click(screen.getByRole('button',{name:'接手记录'}));await fireEvent.click(screen.getByRole('button',{name:'确认接手'}));expect(await screen.findByText('new')).toBeVisible();finish(ok({items:[{assignmentVersion:1,actorIssuer:'issuer',actorSubject:'stale',acknowledgedAt:'2026-11-19T08:00:00Z'}],nextBefore:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('stale')).not.toBeInTheDocument()
})
