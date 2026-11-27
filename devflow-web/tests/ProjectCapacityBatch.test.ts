import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectCapacityBatch from '../src/components/ProjectCapacityBatch.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('retries an unconfirmed day with the original request',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'alice'}],incomplete:false})).mockResolvedValueOnce(ok({items:[],incomplete:false})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCapacityBatch,{props:{accessToken:'token',tenant:'t',project:'p',startDate:'2026-11-22'}});await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'alice'}));await fireEvent.update(screen.getByLabelText('每日计划小时'),'4');await fireEvent.click(screen.getByRole('button',{name:'生成计划'}));await screen.findByText('保存结果未确认，请使用原请求重试。');const first=JSON.parse(fetcher.mock.calls[2]![1].body);await fireEvent.click(screen.getByRole('button',{name:'重试未确认记录'}));await screen.findByText('2026-11-22：已创建');expect(JSON.parse(fetcher.mock.calls[3]![1].body)).toEqual(first)
})
it('creates a date range while preserving existing plans',async()=>{
 const fetcher=vi.fn(async(url:string,options:RequestInit)=>url.includes('/members/choices')?ok({members:[{issuer:'iss',subject:'alice'}],incomplete:false}):url.includes('/history?')?ok({items:url.includes('2026-11-23')?[{version:1}]:[],incomplete:false}):options.method==='PUT'?ok({}):ok({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCapacityBatch,{props:{accessToken:'token',tenant:'t',project:'p',startDate:'2026-11-22'}});await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'alice'}));await fireEvent.update(screen.getByLabelText('批量结束日期'),'2026-11-24');await fireEvent.update(screen.getByLabelText('每日计划小时'),'4');await fireEvent.click(screen.getByRole('button',{name:'生成计划'}));await waitFor(()=>expect(screen.getByText('2026-11-24：已创建')).toBeVisible());expect(screen.getByText('2026-11-23：已有计划，已跳过')).toBeVisible();const writes=fetcher.mock.calls.filter(([,options])=>options.method==='PUT');expect(writes).toHaveLength(2);expect(writes.map(([,options])=>JSON.parse(options.body as string).date)).toEqual(['2026-11-22','2026-11-24'])
})
