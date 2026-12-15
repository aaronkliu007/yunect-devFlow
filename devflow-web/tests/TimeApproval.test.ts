import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import TimeApproval from '../src/components/TimeApproval.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('submits the displayed time entry version for approval',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({status:'DRAFT',revision:0,entryVersion:2})).mockResolvedValueOnce(ok({status:'SUBMITTED',revision:1,entryVersion:2}));vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:2,canSubmit:true,canReview:false}})
 await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));await fireEvent.click(await screen.findByRole('button',{name:'提交审批'}));expect(await screen.findByText('待审批')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({action:'SUBMIT',entryVersion:2,expectedRevision:0})
})
it('requires a reason to return another member’s entry',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({status:'SUBMITTED',revision:1,entryVersion:2})).mockResolvedValueOnce(ok({status:'RETURNED',revision:2,entryVersion:2}));vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:2,canSubmit:false,canReview:true,owner:{issuer:'issuer',subject:'bob'}}})
 await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));expect(await screen.findByRole('button',{name:'退回'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('审批说明'),'请补充工作内容');await fireEvent.click(screen.getByRole('button',{name:'退回'}));expect(await screen.findByText('已退回')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({action:'RETURN',ownerIssuer:'issuer',ownerSubject:'bob',reason:'请补充工作内容'})
})
it('requires refreshing the displayed time entry when the server version differs',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({status:'DRAFT',revision:0,entryVersion:3})))
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:2,canSubmit:true,canReview:false}})
 await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));expect(await screen.findByText(/工时记录已更新/)).toBeVisible();expect(screen.queryByRole('button',{name:'提交审批'})).not.toBeInTheDocument()
})
it('shows approval history for another member using the same owner scope',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok([{requestId:'a',revision:2,entryVersion:1,action:'RETURN',previous:'SUBMITTED',current:'RETURNED',reason:'请补充说明',issuer:'issuer',subject:'reviewer',at:'2026-11-22T08:00:00Z'}]));vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:1,canSubmit:false,canReview:true,owner:{issuer:'issuer',subject:'bob'}}})
 await fireEvent.click(screen.getByRole('button',{name:'审批记录'}));expect(await screen.findByText('请补充说明')).toBeVisible();expect(screen.getByText('退回')).toBeVisible();expect(fetcher.mock.calls[0]![0]).toContain('/approval/history?ownerIssuer=issuer&ownerSubject=bob&limit=100')
})
it('clears previously loaded history when access is denied on refresh',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok([{requestId:'a',revision:1,entryVersion:1,action:'SUBMIT',previous:'DRAFT',current:'SUBMITTED',reason:'secret',issuer:'issuer',subject:'bob',at:'2026-11-22T08:00:00Z'}])).mockResolvedValueOnce({ok:false,status:403,json:async()=>({})});vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:1,canSubmit:true,canReview:false}})
 await fireEvent.click(screen.getByRole('button',{name:'审批记录'}));expect(await screen.findByText('secret')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新记录'}));expect(await screen.findByText('无权查看审批记录。')).toBeVisible();expect(screen.queryByText('secret')).not.toBeInTheDocument()
})
it('removes loaded history when a later approval operation loses permission',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok([{requestId:'a',revision:1,entryVersion:1,action:'SUBMIT',previous:'DRAFT',current:'SUBMITTED',reason:'sensitive',issuer:'issuer',subject:'bob',at:'2026-11-22T08:00:00Z'}])).mockResolvedValueOnce(ok({status:'SUBMITTED',revision:1,entryVersion:1})).mockResolvedValueOnce({ok:false,status:403,json:async()=>({})});vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:1,canSubmit:false,canReview:true,owner:{issuer:'issuer',subject:'bob'}}})
 await fireEvent.click(screen.getByRole('button',{name:'审批记录'}));expect(await screen.findByText('sensitive')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));await fireEvent.click(await screen.findByRole('button',{name:'通过'}));expect(await screen.findByText('权限已变化，无法继续审批。')).toBeVisible();expect(screen.queryByText('sensitive')).not.toBeInTheDocument()
})
it('hides the approval state if history access is revoked',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({status:'SUBMITTED',revision:1,entryVersion:1})).mockResolvedValueOnce({ok:false,status:403,json:async()=>({})}))
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:1,canSubmit:false,canReview:true,owner:{issuer:'issuer',subject:'bob'}}})
 await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));expect(await screen.findByText('待审批')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'审批记录'}));expect(await screen.findByText('无权查看审批记录。')).toBeVisible();expect(screen.queryByText('待审批')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'通过'})).not.toBeInTheDocument()
})
it('loads older approval records without replacing the current page',async()=>{
 const event=(revision:number)=>({requestId:String(revision),revision,entryVersion:1,action:'RETURN',previous:'SUBMITTED',current:'RETURNED',reason:`记录${revision}`,issuer:'issuer',subject:'bob',at:'2026-11-22T08:00:00Z'})
 const fetcher=vi.fn().mockResolvedValueOnce(ok(Array.from({length:100},(_,i)=>event(101-i)))).mockResolvedValueOnce(ok([event(1)]));vi.stubGlobal('fetch',fetcher)
 render(TimeApproval,{props:{accessToken:'token',tenant:'t',project:'p',entryId:'e',entryVersion:1,canSubmit:true,canReview:false}})
 await fireEvent.click(screen.getByRole('button',{name:'审批记录'}));await screen.findByText('记录101');await fireEvent.click(screen.getByRole('button',{name:'加载更早记录'}));expect(await screen.findByText('记录1')).toBeVisible();expect(screen.getByText('记录101')).toBeVisible();expect(fetcher.mock.calls[1]![0]).toContain('before=2');expect(screen.queryByRole('button',{name:'加载更早记录'})).not.toBeInTheDocument()
})

it('loads the selected entry immediately and retries a failed read without submitting it', async () => {
  const fetcher = vi.fn().mockResolvedValueOnce({ok:false,status:503})
    .mockResolvedValueOnce(ok({status:'RETURNED', revision:2, entryVersion:3}))
  vi.stubGlobal('fetch', fetcher)
  render(TimeApproval, {props:{accessToken:'token', tenant:'t', project:'p', entryId:'entry', entryVersion:3, canSubmit:true, canReview:false, autoOpen:true}})
  await fireEvent.click(await screen.findByRole('button', {name:'重试加载审批状态'}))
  expect(await screen.findByRole('button', {name:'提交审批'})).toBeEnabled()
  expect(fetcher.mock.calls.map(([url, init]) => [url, init.method])).toEqual([
    ['/api/v1/tenants/t/projects/p/time-entries/entry/approval', 'GET'],
    ['/api/v1/tenants/t/projects/p/time-entries/entry/approval', 'GET']
  ])
})

it('ignores an earlier read after switching the selected entry', async () => {
  let finish!: (value:ReturnType<typeof ok>) => void
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(new Promise(resolve => {finish = resolve}))
    .mockResolvedValueOnce(ok({status:'APPROVED', revision:3, entryVersion:1})))
  const view = render(TimeApproval, {props:{accessToken:'token', tenant:'t', project:'p', entryId:'first', entryVersion:1, canSubmit:true, canReview:false, autoOpen:true}})
  await view.rerender({entryId:'second'})
  expect(await screen.findByText('已通过')).toBeVisible()
  finish(ok({status:'DRAFT', revision:0, entryVersion:1}))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.getByText('已通过')).toBeVisible()
  expect(screen.queryByRole('button', {name:'提交审批'})).toBeNull()
})
