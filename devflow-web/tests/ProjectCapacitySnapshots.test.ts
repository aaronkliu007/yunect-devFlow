import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectCapacitySnapshots from '../src/components/ProjectCapacitySnapshots.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('shows names in snapshots and clears snapshot on revoked access',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',issuer='https://devflow.local.invalid';let deny=false
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?(deny?{ok:false,status:403}:ok({[id]:'李明'})):url.includes('/attempts?')?ok({items:[],incomplete:false}):ok({snapshot:{date:'2026-11-22',capturedAt:'2026-11-23',zone:'Asia/Shanghai',members:[{issuer,subject:id,plannedHours:4,reportedHours:3}]}})))
 const view=render(ProjectCapacitySnapshots,{props:{accessToken:'token',active:true,schedulerEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']}}});await fireEvent.update(screen.getByLabelText('快照业务日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询快照'}));expect(await screen.findByText('李明')).toBeVisible();deny=true;await fireEvent.update(screen.getByLabelText('快照业务日期'),'2026-11-23');await fireEvent.click(screen.getByRole('button',{name:'查询快照'}));await vi.waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByText('李明')).toBeNull();expect(screen.queryByText('4 小时')).toBeNull()
})
it('retries the same project policy request without claiming the scheduler is enabled',async()=>{
 const policy={enabled:true,revision:1,actorSubject:'manager',changedAt:'2026-11-23T02:00:00'};const fetcher=vi.fn().mockResolvedValueOnce(ok({policy:null})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(policy)).mockResolvedValueOnce(ok({policy}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCapacitySnapshots,{props:{accessToken:'token',active:true,schedulerEnabled:false,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT']}}});await fireEvent.click(screen.getByRole('button',{name:'采集规则'}));await fireEvent.click(await screen.findByRole('button',{name:'启用本项目采集'}));await screen.findByText('保存结果未确认，请使用原请求重试。');const request=fetcher.mock.calls[1]![1].body;await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await screen.findByText(/本项目采集：已启用/);expect(fetcher.mock.calls[2]![1].body).toBe(request);expect(screen.getByText(/自动调度未启用/)).toBeVisible()
})
it('shows a frozen record and explains failed attempts',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/attempts?')?ok({items:[{id:'a',attemptedAt:'2026-11-23T02:00:00Z',outcome:'UNAVAILABLE',reasonCode:'INCOMPLETE_PLANS',actorSubject:'job'}],incomplete:false}):ok({snapshot:{date:'2026-11-22',capturedAt:'2026-11-23T02:05:00Z',zone:'Asia/Shanghai',members:[{issuer:'iss',subject:'alice',plannedHours:4,reportedHours:null}]}})))
 render(ProjectCapacitySnapshots,{props:{accessToken:'token',active:true,schedulerEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']}}});await fireEvent.update(screen.getByLabelText('快照业务日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询快照'}));expect(await screen.findByText('alice')).toBeVisible();expect(screen.getByText('无登记')).toBeVisible();expect(screen.getByText(/计划数据不完整/)).toBeVisible();expect(screen.queryByRole('button',{name:'采集规则'})).not.toBeInTheDocument()
})
