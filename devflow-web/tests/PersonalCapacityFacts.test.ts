import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalCapacityFacts from '../src/components/PersonalCapacityFacts.vue'
afterEach(()=>vi.unstubAllGlobals())
it.each([false,true])('shows a self-declared versus reported difference only when the visible time scope is complete: %s',async(incomplete)=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/records?')?{record:{date:'2026-11-22',version:1,standardHours:8,leaveHours:2,overtimeHours:1,note:'',recordedAt:'2026-11-22T00:00:00'}}:{date:'2026-11-22',reportedHours:4,scopeIncomplete:incomplete,attendanceAvailable:false,reportingComplete:false,projects:[]}})})))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,recordsEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await screen.findByText(/可见项目已登记/);await fireEvent.click(screen.getByRole('button',{name:'查看自填容量'}));await screen.findByText(/自填：标准 8 小时/)
 if(incomplete) expect(screen.queryByText(/自填可用估算与可见登记相差/)).not.toBeInTheDocument();else expect(screen.getByText(/自填可用估算与可见登记相差 3 小时/)).toBeVisible()
})
it('compares complete visible plans with self-declared hours as an estimate',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/records?')?{record:{date:'2026-11-22',version:1,standardHours:8,leaveHours:2,overtimeHours:1,note:'',recordedAt:'2026-11-22T00:00:00'}}:url.includes('/plans?')?{items:[{project,plannedHours:9,version:1}],incomplete:false}:{date:'2026-11-22',reportedHours:0,scopeIncomplete:false,attendanceAvailable:false,reportingComplete:false,projects:[]}})})))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,plansEnabled:true,recordsEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await screen.findByText('项目甲');await fireEvent.click(screen.getByRole('button',{name:'查看自填容量'}));expect(await screen.findByText(/可见项目计划超过自填估算 2 小时/)).toBeVisible()
})
it('does not judge capacity when plan discovery is incomplete',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/records?')?{record:{date:'2026-11-22',version:1,standardHours:8,leaveHours:2,overtimeHours:1,note:'',recordedAt:'2026-11-22T00:00:00'}}:url.includes('/plans?')?{items:[{project,plannedHours:9,version:1}],incomplete:true}:{date:'2026-11-22',reportedHours:0,scopeIncomplete:false,attendanceAvailable:false,reportingComplete:false,projects:[]}})})))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,plansEnabled:true,recordsEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await screen.findByText('项目甲');await fireEvent.click(screen.getByRole('button',{name:'查看自填容量'}));await screen.findByText(/自填：标准 8 小时/);expect(screen.queryByText(/可见项目计划超过自填估算/)).not.toBeInTheDocument();expect(screen.getByText(/计划列表可能不完整/)).toBeVisible()
})
it('shows planned projects even when no time was reported',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/plans?')?{items:[{project,plannedHours:4,version:1}],incomplete:false}:{date:'2026-11-22',reportedHours:0,scopeIncomplete:false,attendanceAvailable:false,reportingComplete:false,projects:[]}})})))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,plansEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('项目甲')).toBeVisible();expect(screen.getByText('4 小时')).toBeVisible();expect(screen.getByText('无登记')).toBeVisible()
})
it('does not treat missing time as zero when a project source failed',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/plans?')?{items:[{project,plannedHours:4,version:1}],incomplete:false}:{date:'2026-11-22',reportedHours:0,scopeIncomplete:true,attendanceAvailable:false,reportingComplete:false,projects:[]}})})))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,plansEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('未知')).toBeVisible();expect(screen.queryByText('无登记')).not.toBeInTheDocument()
})
it('shows visible project time without presenting it as capacity',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{date:'2026-11-22',reportedHours:4,scopeIncomplete:true,attendanceAvailable:false,reportingComplete:false,projects:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'},reportedHours:4}]}})}))
 render(PersonalCapacityFacts,{props:{accessToken:'token',active:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('项目甲')).toBeVisible();expect(screen.getByText(/无法计算实际容量或基线消耗/)).toBeVisible();expect(screen.getByText(/部分项目读取失败/)).toBeVisible()
})

it('allows adding time to a project that already has recorded hours',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,status:200,json:async()=>({success:true,result:url.includes('/plans?')?{items:[{project,plannedHours:8}],incomplete:false}:{date:'2026-11-22',reportedHours:4,scopeIncomplete:false,attendanceAvailable:false,reportingComplete:false,projects:[{project,reportedHours:4}]}})})));const view=render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,plansEnabled:true,registerEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByRole('button',{name:'登记 项目甲 的工时'}));expect(view.emitted('register-date')?.[0]).toEqual(['2026-11-22',{tenant:'t',project:'p',name:'项目甲'}])
})
it('disables project registration while an existing time draft is being edited',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'}
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,status:200,json:async()=>({success:true,result:{date:'2026-11-22',reportedHours:4,scopeIncomplete:false,projects:[{project,reportedHours:4}]}})})))
 const view=render(PersonalCapacityFacts,{props:{accessToken:'token',active:true,registerEnabled:true,registrationBlocked:true}});await fireEvent.click(screen.getByRole('button',{name:'查看当天项目工时'}));await fireEvent.update(screen.getByLabelText('项目工时日期'),'2026-11-22');await fireEvent.click(screen.getByRole('button',{name:'查询'}))
 const button=await screen.findByRole('button',{name:'登记 项目甲 的工时'});expect(button).toBeDisabled();await view.rerender({registrationBlocked:false});expect(button).toBeEnabled()
})
