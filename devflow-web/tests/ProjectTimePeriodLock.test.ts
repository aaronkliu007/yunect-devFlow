import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProjectTimePeriodLock from '../src/components/ProjectTimePeriodLock.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('lets an authorized manager lock a period with a reason and observed revision',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({lockedThrough:null,revision:0})).mockResolvedValueOnce(ok(1)).mockResolvedValueOnce(ok({lockedThrough:'2026-11-19',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(ProjectTimePeriodLock,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']},active:true}})
 await fireEvent.update(await screen.findByLabelText('锁定至'),'2026-11-19');await fireEvent.update(screen.getByLabelText('调整原因'),'结算确认');await fireEvent.click(screen.getByRole('button',{name:'保存锁定设置'}))
 expect(await screen.findByText(/锁定至 2026-11-19/)).toBeVisible();const body=JSON.parse(fetcher.mock.calls[1]![1].body as string);expect(body).toMatchObject({expectedRevision:0,lockedThrough:'2026-11-19',reason:'结算确认'});expect(body.requestId).toBeTruthy()
})
it('keeps the input when another manager changed the lock',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({lockedThrough:null,revision:0})).mockResolvedValueOnce({ok:false,status:409}))
 render(ProjectTimePeriodLock,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']},active:true}})
 await fireEvent.update(await screen.findByLabelText('锁定至'),'2026-11-19');await fireEvent.update(screen.getByLabelText('调整原因'),'结算确认');await fireEvent.click(screen.getByRole('button',{name:'保存锁定设置'}));expect(await screen.findByRole('alert')).toHaveTextContent('已被其他人修改');expect(screen.getByLabelText('调整原因')).toHaveValue('结算确认')
})
it('retries an uncertain lock update without changing its request identifier',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({lockedThrough:null,revision:0})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(1)).mockResolvedValueOnce(ok({lockedThrough:'2026-11-19',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(ProjectTimePeriodLock,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']},active:true}})
 await fireEvent.update(await screen.findByLabelText('锁定至'),'2026-11-19');await fireEvent.update(screen.getByLabelText('调整原因'),'结算');await fireEvent.click(screen.getByRole('button',{name:'保存锁定设置'}));await screen.findByText(/保存结果尚未确认/)
 await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await screen.findByText('锁定设置已保存。');expect(fetcher.mock.calls[1]![1].body).toBe(fetcher.mock.calls[2]![1].body)
})
it('clears restricted data and preserves the draft when audit permission is revoked',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({lockedThrough:'2026-11-01',revision:1})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',fetcher)
 render(ProjectTimePeriodLock,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']},active:true}})
 await fireEvent.update(await screen.findByLabelText('调整原因'),'申请调整');await fireEvent.click(screen.getByRole('button',{name:'查看调整记录'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权查看');expect(screen.queryByLabelText('锁定至')).not.toBeInTheDocument();expect((screen.getByLabelText('未保存的锁定设置') as HTMLTextAreaElement).value).toContain('申请调整')
})
it('sends an explicit unlock when the manager clears the date',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({lockedThrough:'2026-11-19',revision:2})).mockResolvedValueOnce(ok(3)).mockResolvedValueOnce(ok({lockedThrough:null,revision:3}));vi.stubGlobal('fetch',fetcher)
 render(ProjectTimePeriodLock,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']},active:true}})
 await fireEvent.update(await screen.findByLabelText('锁定至'),'');await fireEvent.update(screen.getByLabelText('调整原因'),'补录批准');await fireEvent.click(screen.getByRole('button',{name:'保存锁定设置'}));await screen.findByText('锁定设置已保存。');expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({lockedThrough:null,unlock:true,expectedRevision:2})
})
