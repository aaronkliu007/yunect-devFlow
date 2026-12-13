import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectCapacityPlans from '../src/components/ProjectCapacityPlans.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('keeps plan data visible if local names fail and retries names',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',issuer='https://devflow.local.invalid';let names=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?(++names===1?{ok:false,status:500}:ok({[id]:'李明'})):ok({items:[{issuer,subject:id,date:'2026-11-22',version:1,plannedHours:4,note:'',actorIssuer:issuer,actorSubject:id,recordedAt:'2026-11-22'}],incomplete:false})))
 render(ProjectCapacityPlans,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}});await fireEvent.click(screen.getByRole('button',{name:'查看'}));await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('4 小时')).toBeVisible();await fireEvent.click(await screen.findByRole('button',{name:'重试成员名称'}));await fireEvent.click(await screen.findByRole('button',{name:'调整 李明 的计划'}));expect(screen.getByText('成员：李明')).toBeVisible()
})
it('finds further local project members by name without losing earlier results',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/capacity-plans?')?ok({items:[],incomplete:false}):url.includes('/members/local-choices')?ok({members:[{issuer:'local',subject:'u2',displayName:'李明'}],nextCursor:null}):ok({members:[{issuer:'local',subject:'u1',displayName:'张三'}],incomplete:true}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCapacityPlans,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}});await fireEvent.click(screen.getByRole('button',{name:'查看'}));await fireEvent.click(screen.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'添加成员计划'}));await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));expect(await screen.findByRole('button',{name:'张三'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查找更多本地成员'}));await fireEvent.click(await screen.findByRole('button',{name:'李明'}));expect(screen.getByText('成员：李明')).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.includes('/members/local-choices'))).toBe(true)
})
it('opens batch planning and protects the project context',async()=>{
 const view=render(ProjectCapacityPlans,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}});await fireEvent.click(screen.getByRole('button',{name:'查看'}));await fireEvent.click(screen.getByRole('button',{name:'批量制定计划'}));expect(screen.getByRole('region',{name:'批量制定容量计划'})).toBeVisible();expect(view.emitted('scope-denied')).toBeUndefined()
})
it('shows project time comparison only with time permission and preserves unknown plans',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{issuer:'iss',subject:'bob',plannedHours:null,reportedHours:3}],plansIncomplete:true})))
 render(ProjectCapacityPlans,{props:{accessToken:'token',active:true,comparisonEnabled:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','VIEW_PROJECT_TIME']}}});await fireEvent.click(screen.getByRole('button',{name:'查看'}));await fireEvent.click(screen.getByRole('button',{name:'核对登记工时'}));expect(await screen.findByText('bob')).toBeVisible();expect(screen.getByText('未知')).toBeVisible();expect(screen.getByText('3 小时')).toBeVisible();expect(screen.getByText(/计划只读取前 200 人/)).toBeVisible()
})
it('lets a project manager plan a visible member and refreshes the list',async()=>{
 const entry={issuer:'iss',subject:'member',date:'2026-11-22',version:1,plannedHours:4,note:'',actorSubject:'manager',recordedAt:'2026-11-22T00:00:00'}
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[],incomplete:false})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'member'}],incomplete:false})).mockResolvedValueOnce(ok(entry)).mockResolvedValueOnce(ok({items:[entry],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCapacityPlans,{props:{accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']}}});await fireEvent.click(screen.getByRole('button',{name:'查看'}));await fireEvent.update(screen.getByLabelText('容量计划日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'添加成员计划'}));await fireEvent.click(screen.getByRole('button',{name:'查询成员'}));await fireEvent.click(await screen.findByRole('button',{name:'member'}));await fireEvent.update(screen.getByLabelText('计划小时'),'4');await fireEvent.click(screen.getByRole('button',{name:'保存'}));await waitFor(()=>expect(screen.getByText('4 小时')).toBeVisible());expect(JSON.parse(fetcher.mock.calls[2]![1].body)).toMatchObject({issuer:'iss',subject:'member',date:'2026-11-22',expectedVersion:0,hours:'4'})
})
