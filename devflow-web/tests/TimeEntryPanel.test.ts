import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import TimeEntryPanel from '../src/components/TimeEntryPanel.vue'
import { beijingDate } from '../src/planDates'
it('shows progress before an uncertain registration and keeps the original retry',async()=>{
 let rejectRequest!:(error:Error)=>void;const first=new Promise((_resolve,reject)=>{rejectRequest=reject});let body='';const fetcher=vi.fn(async(_url:string,init?:RequestInit)=>{body=String(init?.body);return first});vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,registrationOnly:true}});await fireEvent.update(screen.getByLabelText('登记小时'),'1.5');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));expect(screen.getByText('正在登记工时…')).toBeVisible();expect(screen.getByRole('button',{name:'登记中…'})).toBeDisabled();expect(screen.queryByText(/登记结果尚未确认，重试/)).not.toBeInTheDocument();rejectRequest(new Error('network'));await waitFor(()=>expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled());expect(screen.getByText(/登记结果尚未确认，重试/)).toBeVisible();expect(JSON.parse(body).hours).toBe(1.5)
})
it('uses local member names in project time while retaining the identity filter',async()=>{
 const issuer='https://devflow.local.invalid',id='11111111-1111-1111-1111-111111111111',person={actorIssuer:issuer,actorSubject:id,hours:2,entryCount:1}
 const row={actorIssuer:issuer,actorSubject:id,entry:{id:'entry',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false}}
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>ok(url.endsWith('/members/local-names')?{[id]:'林晓'}:url.includes('/summary')?{entryCount:1,hours:2,people:[person],workItems:[],activities:[]}: {items:[row],nextCursor:null})))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:false,canManage:true,canManageRecords:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}));expect(await screen.findByRole('button',{name:'代为更正 林晓 entry'})).toBeVisible();expect(screen.getByRole('option',{name:'林晓（本地账号）'})).toHaveValue(JSON.stringify([issuer,id]));expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('retries member names without reloading project time or losing its filter',async()=>{
 const issuer='https://devflow.local.invalid',id='11111111-1111-1111-1111-111111111111',person={actorIssuer:issuer,actorSubject:id,hours:2,entryCount:1};let names=0
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/members/local-names')?(++names===1?{ok:false,status:503}:ok({[id]:'林晓'})):ok(url.includes('/summary')?{entryCount:1,hours:2,people:[person],workItems:[],activities:[]}:{items:[],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:false,canManage:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}));await fireEvent.update(await screen.findByLabelText('项目工时人员筛选'),JSON.stringify([issuer,id]));await fireEvent.click(await screen.findByRole('button',{name:'重试成员名称'}))
 expect(await screen.findByRole('option',{name:'林晓（本地账号）'})).toBeVisible();expect(screen.getByLabelText('项目工时人员筛选')).toHaveValue(JSON.stringify([issuer,id]));expect(fetcher.mock.calls.filter(([url])=>url.includes('/summary'))).toHaveLength(1)
})
it('defaults a new time entry to today without creating a draft',async()=>{
 const props={accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true};const view=render(TimeEntryPanel,{props})
 expect(screen.getByLabelText('工作日期')).toHaveValue(beijingDate(Date.now()));expect(view.emitted('dirty-change')?.slice(-1)[0]).toEqual([false])
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');expect(view.emitted('dirty-change')?.slice(-1)[0]).toEqual([true])
})
it('preserves a selected registration date instead of replacing it with today',()=>{
 const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,registrationOnly:true,initialRegistrationDate:'2026-11-19'}})
 expect(screen.getByLabelText('工作日期')).toHaveValue('2026-11-19');expect(view.emitted('dirty-change')?.slice(-1)[0]).toEqual([false])
})
it('resolves every visible personal time item when a title request overlaps pagination',async()=>{
 const current='11111111-1111-1111-1111-111111111111',first='22222222-2222-2222-2222-222222222222',second='33333333-3333-3333-3333-333333333333'
 const row=(id:string)=>({entry:{id,workItemId:{value:id},workDate:'2026-12-11',hours:2,activity:'研发',description:'开发',version:1,voided:false}})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let resolveFirst!:(value:ReturnType<typeof ok>)=>void;let titleCalls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.includes('/work-items/titles')){if(++titleCalls===1)return await new Promise<ReturnType<typeof ok>>(resolve=>{resolveFirst=resolve});const q=new URL(url,'http://localhost').searchParams.getAll('ids');return ok(Object.fromEntries(q.map(id=>[id,id===first?'第一项':'第二项'])))}return url.includes('before=')?ok({items:[row(second)],nextCursor:null}):ok({items:[row(first)],nextCursor:'next'})}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:current,title:'当前工作项',canLog:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看我的登记记录'}));await screen.findByRole('button',{name:'加载更多工时'});await fireEvent.click(screen.getByRole('button',{name:'加载更多工时'}))
 expect(await screen.findByText('（工作项 第一项）')).toBeVisible();expect(await screen.findByText('（工作项 第二项）')).toBeVisible()
 resolveFirst(ok({[first]:'旧名称'}));await waitFor(()=>expect(screen.queryByText('（工作项 旧名称）')).not.toBeInTheDocument())
})
it('keeps loading personal work item names when opening an entry history',async()=>{
 const current='11111111-1111-1111-1111-111111111111',other='22222222-2222-2222-2222-222222222222'
 const row={entry:{id:'entry-1',workItemId:{value:other},workDate:'2026-12-11',hours:2,activity:'研发',description:'开发',version:1,voided:false}};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let resolveTitle!:(value:ReturnType<typeof ok>)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items/titles')?await new Promise<ReturnType<typeof ok>>(resolve=>{resolveTitle=resolve}):url.endsWith('/history')?ok([]):ok({items:[row],nextCursor:null})))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:current,title:'当前工作项',canLog:true}});await fireEvent.click(screen.getByRole('button',{name:'查看我的登记记录'}));await fireEvent.click(await screen.findByRole('button',{name:'工时历史 entry-1'}));await screen.findByText('暂无变更记录。')
 resolveTitle(ok({[other]:'缺陷修复'}));expect(await screen.findByText('（工作项 缺陷修复）')).toBeVisible()
})
it('shows readable work item names in personal time records',async()=>{
 const current='11111111-1111-1111-1111-111111111111',other='22222222-2222-2222-2222-222222222222'
 const row=(id:string)=>({entry:{id,workItemId:{value:id},workDate:'2026-12-11',hours:2,activity:'研发',description:'开发',version:1,voided:false}})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items/titles')?ok({[other]:'缺陷修复'}):ok({items:[row(current),row(other)],nextCursor:null})))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:current,title:'接口联调',canLog:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看我的登记记录'}))
 expect(await screen.findByText('（工作项 接口联调）')).toBeVisible()
 expect(await screen.findByText('（工作项 缺陷修复）')).toBeVisible()
 expect(screen.queryByText(new RegExp(current))).not.toBeInTheDocument()
})
it('restores an uncertain local time registration after a new session',async()=>{
 const first='a'.repeat(43),next='b'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000'
 sessionStorage.setItem('devflow:local-token',first);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}))
 let posted=0;const requests:string[]=[];vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return {ok:true,json:async()=>({success:true,result:['VIEW','LOG_TIME']})};if(options?.method==='POST'){requests.push(String(options.body));if(++posted===1)throw new Error('offline');const body=JSON.parse(String(options.body));return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})}}throw new Error('unexpected')}))
 const props={accessToken:first,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true};const view=render(TimeEntryPanel,{props})
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'2');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await screen.findByRole('alert');view.unmount()
 sessionStorage.setItem('devflow:local-token',next);render(TimeEntryPanel,{props:{...props,accessToken:next}});await fireEvent.click(await screen.findByRole('button',{name:'重试登记'}));await screen.findByText('工时已登记。');expect(requests[0]).toBe(requests[1])
})
it('shows work item titles for project time rows across pages',async()=>{
 const id1='11111111-1111-1111-1111-111111111111',id2='22222222-2222-2222-2222-222222222222'
 const row=(id:string)=>({entry:{id,workItemId:{value:id},workDate:'2026-11-19',hours:2,activity:'研发',description:'开发',version:1,voided:false},actorIssuer:'issuer',actorSubject:'alice'})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-items/titles')?ok(url.includes(id1)?{[id1]:'接口开发'}:{[id2]:'缺陷修复'}):url.includes('/summary')?ok({entryCount:2,hours:4,people:[],workItems:[],activities:[]}):url.includes('before=')?ok({items:[row(id2)],nextCursor:null}):ok({items:[row(id1)],nextCursor:'next'})))
 const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,canOpenWorkItem:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}))
 const first=await screen.findByRole('button',{name:'打开工时对应的工作项 接口开发'});await fireEvent.click(first)
 expect(view.emitted()['open-work-item']?.[0]).toEqual([id1,{from:'',to:''}])
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目工时'}))
 expect(await screen.findByText('缺陷修复')).toBeVisible()
 expect(screen.getByText('接口开发')).toBeVisible()
})
it('opens a work item from project time without losing its identity',async()=>{
 const id='11111111-1111-1111-1111-111111111111'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/work-items/titles')?{[id]:'登录接口'}:url.includes('/summary')?{entryCount:1,hours:2,people:[],workItems:[{workItemId:id,hours:2,entryCount:1}],activities:[]}:{items:[],nextCursor:null}})})))
 const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,canOpenWorkItem:true,initialRange:{from:'2026-11-01',to:'2026-11-07'}}});await fireEvent.click(await screen.findByRole('button',{name:`打开工作项 ${id}`}));expect(view.emitted()['open-work-item']?.[0]).toEqual([id,{from:'2026-11-01',to:'2026-11-07'}])
})
it('resolves project time work item titles through the project-scoped endpoint',async()=>{
 const id='11111111-1111-1111-1111-111111111111'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/work-items/titles')?{[id]:'登录接口'}:url.includes('/summary')?{entryCount:1,hours:2,people:[],workItems:[{workItemId:id,hours:2,entryCount:1}],activities:[]}:{items:[],nextCursor:null}})})))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true}});await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}));expect(await screen.findByText('登录接口')).toBeVisible()
})
it('drills project time into a work item and can return to all items',async()=>{
 const id='11111111-1111-1111-1111-111111111111',urls:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);return {ok:true,json:async()=>({success:true,result:url.includes('/summary')?{entryCount:1,hours:2,people:[],workItems:[{workItemId:id,hours:2,entryCount:1}],activities:[]}:{items:[],nextCursor:null}})}}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}));await fireEvent.click(await screen.findByRole('button',{name:`查看工作项 ${id} 工时`}));await waitFor(()=>expect(urls.filter(url=>url.includes('workItemId='+id))).toHaveLength(2));await fireEvent.click(await screen.findByRole('button',{name:'查看全部工作项工时'}));await waitFor(()=>expect(urls.filter(url=>url.includes('/project-page')&&!url.includes('workItemId='))).toHaveLength(2))
})
it('loads a contributor time drilldown with the full identity and date range',async()=>{
 const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/summary')?{entryCount:0,hours:0,people:[],workItems:[],activities:[]}:{items:[],nextCursor:null}})}));vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,initialRange:{from:'2026-11-01',to:'2026-11-07',actorIssuer:'company',actorSubject:'zhang',activeOnly:true}}})
 await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));const urls=fetcher.mock.calls.map(call=>String(call[0]));expect(urls.every(url=>url.includes('actorIssuer=company')&&url.includes('actorSubject=zhang')&&url.includes('activeOnly=true'))).toBe(true)
})
it('preserves a registration draft and explains a locked period',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:false,status:423}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}})
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('工时周期已锁定');expect(screen.getByLabelText('工作日期')).toHaveValue('2026-11-19');expect(screen.getByLabelText('登记小时')).toHaveValue(1);expect(screen.queryByRole('button',{name:'重试登记'})).not.toBeInTheDocument()
})
it('shows the project lock date before time is registered',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/time-period-lock')?{ok:true,json:async()=>({success:true,result:{lockedThrough:'2026-11-19',revision:1}})}:{ok:true,json:async()=>({success:true,result:[]})}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,periodLockEnabled:true}})
 expect(await screen.findByText(/2026-11-19 及之前的工时已锁定/)).toBeVisible()
})
it('prevents new entries in a known locked period and permits them after the lock is refreshed',async()=>{
 let locked=true
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/time-period-lock')?{ok:true,json:async()=>({success:true,result:{lockedThrough:locked?'2026-11-19':null,revision:1}})}:{ok:true,json:async()=>({success:true,result:[]})}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,periodLockEnabled:true}})
 await screen.findByText(/2026-11-19 及之前的工时已锁定/)
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19')
 await fireEvent.update(screen.getByLabelText('登记小时'),'1')
 expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled()
 expect(screen.getByText('所选日期已锁定，请选择其他日期或重新检查。')).toBeVisible()
 locked=false
 await fireEvent.click(screen.getByRole('button',{name:'重新检查锁定状态'}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'登记工时'})).toBeEnabled())
})
it('keeps an uncertain registration retry available after the period becomes locked',async()=>{
 let locked=false
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/time-period-lock')?{ok:true,json:async()=>({success:true,result:{lockedThrough:locked?'2026-11-19':null}})}:Promise.reject(new Error('offline'))))
 const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,periodLockEnabled:true}})
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19')
 await fireEvent.update(screen.getByLabelText('登记小时'),'1')
 await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled())
 locked=true
 await view.rerender({periodLockEnabled:false})
 await view.rerender({periodLockEnabled:true})
 await screen.findByText(/2026-11-19 及之前的工时已锁定/)
 expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled()
})
it('refreshes the lock after a registration is rejected by a newly locked period',async()=>{
 let locked=false
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.endsWith('/time-period-lock'))return {ok:true,json:async()=>({success:true,result:{lockedThrough:locked?'2026-11-19':null}})}
  if(options?.method==='POST'){locked=true;return {ok:false,status:423}}
  return {ok:true,json:async()=>({success:true,result:[]})}
 })
 vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,periodLockEnabled:true}})
 await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(1))
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19')
 await fireEvent.update(screen.getByLabelText('登记小时'),'1')
 await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 expect(await screen.findByText(/2026-11-19 及之前的工时已锁定/)).toBeVisible()
 expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled()
 expect(screen.getByLabelText('登记小时')).toHaveValue(1)
 expect(screen.queryByText('工时周期已锁定，请联系项目工时管理人员。')).not.toBeInTheDocument()
})
it('opens approval for a personal time entry from its registration list',async()=>{
 const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'接口',version:1,voided:false}
 const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.includes('/approval')?{status:'DRAFT',revision:0,entryVersion:1}:{items:[{entry,actorIssuer:'issuer',actorSubject:'alice'}],nextCursor:null}})}));vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,approvalEnabled:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看我的登记记录'}));await fireEvent.click(await screen.findByRole('button',{name:'审批工时 e1'}));await fireEvent.click(screen.getByRole('button',{name:'审批状态'}));expect(await screen.findByRole('button',{name:'提交审批'})).toBeVisible()
})

it('voids the preselected personal entry with its original version and reason', async () => {
  const entry = { id: 'e1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 4, voided: false }
  const mock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { ...entry, version: 5, voided: true } }) })
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发', canLog: true, initialEdit: { entry, mode: 'void' } } })
  await fireEvent.update(screen.getByLabelText('作废原因'), '重复登记')
  await fireEvent.click(screen.getByRole('button', { name: '确认作废' }))
  expect(await screen.findByText('工时已作废。')).toBeVisible()
  expect(String(mock.mock.calls[0]?.[0])).toContain('/time-entries/e1/void')
  expect(JSON.parse(String(mock.mock.calls[0]?.[1]?.body))).toMatchObject({ expectedVersion: 4, reason: '重复登记' })
})
afterEach(() => vi.unstubAllGlobals())
afterEach(() => sessionStorage.clear())
it('does not create a new registration when the saved pending request cannot be read',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const get=vi.spyOn(Storage.prototype,'getItem').mockImplementationOnce(()=>{throw new Error('unavailable')});const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher)
 try{render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});expect(await screen.findByText(/无法读取本地待确认登记/)).toBeVisible();expect(screen.getByLabelText('工作日期')).toBeDisabled();expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled();expect(fetcher).not.toHaveBeenCalled();get.mockRestore();await fireEvent.click(screen.getByRole('button',{name:'重试读取'}));await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await waitFor(()=>expect(screen.getByRole('button',{name:'登记工时'})).toBeEnabled())}finally{get.mockRestore()}
})
it('does not overwrite malformed saved registration data',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:time-pending:${JSON.stringify(['issuer','alice','t','p','item-1'])}`;sessionStorage.setItem(key,'{broken');vi.stubGlobal('fetch',vi.fn());render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});expect(await screen.findByText(/无法读取本地待确认登记/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试读取'}));expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled();expect(sessionStorage.getItem(key)).toBe('{broken')
})
it('warns when an uncertain registration cannot survive a page reload',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const failStorage=vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('unavailable')});vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')))
 try{render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));expect(await screen.findByText(/无法保存待确认登记/)).toBeVisible();const event=new Event('beforeunload',{cancelable:true});window.dispatchEvent(event);expect(event.defaultPrevented).toBe(true);expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled()}finally{failStorage.mockRestore()}
})
it('blocks another registration until a confirmed receipt can be removed locally',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const failRemove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('unavailable')});const fetcher=vi.fn(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})}});vi.stubGlobal('fetch',fetcher)
 try{render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));expect(await screen.findByText(/本地待确认记录未能清除/)).toBeVisible();expect(screen.getByText('工时已登记。')).toBeVisible();expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled();expect(screen.getByRole('button',{name:'关闭'})).toBeDisabled();expect(screen.queryByRole('button',{name:'放弃未提交内容'})).not.toBeInTheDocument();failRemove.mockRestore();await fireEvent.click(screen.getByRole('button',{name:'重试清理'}));expect(screen.queryByText(/本地待确认记录未能清除/)).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'关闭'})).toBeEnabled();expect(fetcher).toHaveBeenCalledTimes(1)}finally{failRemove.mockRestore()}
})
it('does not abandon an uncertain registration if its saved request cannot be removed',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')));vi.spyOn(window,'confirm').mockReturnValue(true);const failRemove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('unavailable')})
 try{const view=render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await waitFor(()=>expect(screen.getByRole('button',{name:'放弃核对并关闭'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'放弃核对并关闭'}));expect(await screen.findByText(/本地待确认记录未能清除/)).toBeVisible();expect(view.emitted('close')).toBeUndefined();expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled()}finally{failRemove.mockRestore();vi.restoreAllMocks()}
})
it('keeps the same pending registration when the server acknowledgement does not identify the record',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{}})}).mockImplementationOnce(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})}});vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1.5');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await waitFor(()=>expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled());expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'重试登记'}));expect(await screen.findByText('工时已登记。')).toBeVisible();expect(screen.getByText(/2026-11-19.*1.5.*研发/)).toBeVisible();expect(fetcher.mock.calls[0]![1].body).toEqual(fetcher.mock.calls[1]![1].body)
})
it('reports the current server state if a retried registration was subsequently corrected',async()=>{
 const fetcher=vi.fn(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},hours:3,version:2,voided:false}})}});vi.stubGlobal('fetch',fetcher);render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));expect(await screen.findByText(/该记录后续已变更/)).toBeVisible();expect(screen.getByText(/2026-11-19.*3.*研发/)).toBeVisible()
})
it('shows a retried registration that has since been voided as voided',async()=>{
 vi.stubGlobal('fetch',vi.fn(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:2,voided:true}})}}));render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));expect(await screen.findByText('登记记录已作废，请核对当前记录。')).toBeVisible();expect(screen.getByLabelText('登记记录')).toHaveTextContent('已作废');expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument()
})
it('does not confirm a response for a different work item',async()=>{
 vi.stubGlobal('fetch',vi.fn(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:'another-item'},version:1,voided:false}})}}));render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await waitFor(()=>expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled());expect(screen.queryByLabelText('登记记录')).not.toBeInTheDocument();expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument()
})
it('does not display a late registration receipt after logging permission is revoked',async()=>{
 let finish!:(value:unknown)=>void;let body:Record<string,unknown>={};vi.stubGlobal('fetch',vi.fn((_url,options)=>{body=JSON.parse(options.body);return new Promise(resolve=>{finish=resolve})}));const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await view.rerender({canLog:false});await view.rerender({canLog:true});finish({ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})});await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByLabelText('登记记录')).not.toBeInTheDocument();expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled()
})
it('retries an uncertain time correction with the same request and payload',async()=>{
 const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false};const fetcher=vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{...entry,hours:3,version:2}})});vi.stubGlobal('fetch',fetcher)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,changeRetryEnabled:true,initialEdit:{entry,mode:'correct'}}});await fireEvent.update(screen.getByLabelText('更正后小时'),'3');await fireEvent.update(screen.getByLabelText('更正原因'),'核对');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText('更正结果尚未确认，请重试原请求。')).toBeVisible();expect(screen.getByLabelText('更正原因')).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试更正'}));expect(await screen.findByText('工时已更正。')).toBeVisible();expect(fetcher.mock.calls[1]![1]?.body).toBe(fetcher.mock.calls[0]![1]?.body);expect(JSON.parse(String(fetcher.mock.calls[0]![1]?.body)).requestId).toBeTruthy()
})
it('restores an uncertain correction after reload only for the same authorized account',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`;const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false};let original='';let writes=0;const fetcher=vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return {ok:true,json:async()=>({success:true,result:['VIEW','LOG_TIME']})};if(options?.method==='PUT'){writes++;if(writes===1){original=String(options.body);throw new Error('offline')}expect(options.body).toBe(original);return {ok:true,json:async()=>({success:true,result:{...entry,hours:3,version:2}})}}throw new Error('unexpected')});vi.stubGlobal('fetch',fetcher)
 const props={accessToken:token('alice'),tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,changeRetryEnabled:true,initialEdit:{entry,mode:'correct' as const}};const first=render(TimeEntryPanel,{props});await fireEvent.update(screen.getByLabelText('更正后小时'),'3');await fireEvent.update(screen.getByLabelText('更正原因'),'核对');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));await screen.findByText('更正结果尚未确认，请重试原请求。');first.unmount()
 const other=render(TimeEntryPanel,{props:{...props,accessToken:token('bob'),initialEdit:null}});expect(screen.queryByText('核对')).not.toBeInTheDocument();other.unmount();render(TimeEntryPanel,{props:{...props,initialEdit:null}});expect(await screen.findByRole('button',{name:'重试更正'})).toBeVisible();expect(screen.getByLabelText('更正原因')).toHaveValue('核对');await fireEvent.click(screen.getByRole('button',{name:'重试更正'}));expect(await screen.findByText('工时已更正。')).toBeVisible()
})
it('does not expose a saved correction after its project permission is revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:time-change-pending:${JSON.stringify(['issuer','alice','t','p','item-1'])}`;sessionStorage.setItem(key,JSON.stringify({entry:{id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'敏感工作',version:1,voided:false},original:'研发',mode:'correct',owner:null,body:{requestId:'12345678-1234-1234-1234-123456789012',expectedVersion:1,reason:'敏感原因',hours:3}}));vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:['VIEW']})})))
 render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,changeRetryEnabled:true}});expect(await screen.findByText('项目权限已变化，无法恢复工时更正。')).toBeVisible();expect(screen.queryByDisplayValue('敏感原因')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试更正'})).not.toBeInTheDocument()
})
it('requires project time management permission before restoring a managed correction',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`;const key=`devflow:time-change-pending:${JSON.stringify(['issuer','manager','t','p','item-1'])}`;sessionStorage.setItem(key,JSON.stringify({entry:{id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false},original:'研发',mode:'correct',owner:{issuer:'issuer',subject:'other'},body:{requestId:'12345678-1234-1234-1234-123456789012',expectedVersion:1,reason:'敏感原因',hours:3}}));vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:['VIEW','VIEW_PROJECT_TIME']})})))
 render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,canManage:true,canManageRecords:true,changeRetryEnabled:true}});expect(await screen.findByText('项目权限已变化，无法恢复工时更正。')).toBeVisible();expect(screen.queryByDisplayValue('敏感原因')).not.toBeInTheDocument()
})
it('restores a managed correction from the project-wide time panel',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`;const key=`devflow:time-change-pending:${JSON.stringify(['issuer','manager','t','p',''])}`;sessionStorage.setItem(key,JSON.stringify({entry:{id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false},original:'研发',mode:'correct',owner:{issuer:'issuer',subject:'other'},body:{requestId:'12345678-1234-1234-1234-123456789012',expectedVersion:1,reason:'核对',hours:3}}));vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']})})))
 render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,canManageRecords:true,changeRetryEnabled:true}});expect(await screen.findByRole('button',{name:'重试更正'})).toBeVisible();expect(screen.getByLabelText('更正原因')).toHaveValue('核对')
})
it('does not restore a managed correction if manager permission changes during verification',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`;const key=`devflow:time-change-pending:${JSON.stringify(['issuer','manager','t','p',''])}`;sessionStorage.setItem(key,JSON.stringify({entry:{id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false},original:'研发',mode:'correct',owner:{issuer:'issuer',subject:'other'},body:{requestId:'12345678-1234-1234-1234-123456789012',expectedVersion:1,reason:'不应显示的原因',hours:3}}));let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>delayed))
 const view=render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,canManageRecords:true,changeRetryEnabled:true}});await view.rerender({canManageRecords:false});finish({ok:true,json:async()=>({success:true,result:['VIEW','VIEW_PROJECT_TIME','MANAGE_PROJECT_TIME']})});await new Promise(resolve=>setTimeout(resolve,20));expect(screen.queryByDisplayValue('不应显示的原因')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试更正'})).not.toBeInTheDocument()
})
it('does not leave the new account blocked when an old recovery check returns late',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`;const key=`devflow:time-change-pending:${JSON.stringify(['issuer','alice','t','p','item-1'])}`;sessionStorage.setItem(key,JSON.stringify({entry:{id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false},original:'研发',mode:'correct',owner:null,body:{requestId:'12345678-1234-1234-1234-123456789012',expectedVersion:1,reason:'不应显示',hours:3}}));let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>delayed))
 const view=render(TimeEntryPanel,{props:{accessToken:token('alice'),tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,changeRetryEnabled:true}});await view.rerender({accessToken:token('bob')});finish({ok:true,json:async()=>({success:true,result:['VIEW','LOG_TIME']})});await waitFor(()=>expect(screen.getByLabelText('工作日期')).toBeEnabled());expect(screen.queryByDisplayValue('不应显示')).not.toBeInTheDocument()
})
it('lets a user correct a work type rejected on the first registration attempt',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:400}))
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}})
 await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.update(screen.getByLabelText('工作类型'),'未配置类型');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 expect(await screen.findByText('登记未通过，请检查工作类型和填写内容。')).toBeVisible();expect(screen.getByLabelText('工作类型')).toBeEnabled();expect(screen.getByLabelText('工作类型')).toHaveValue('未配置类型')
})
it('offers active configured work types while retaining free text for unconfigured projects',async()=>{
 const mock=vi.fn(async(path:string)=>({ok:true,json:async()=>({success:true,result:path.endsWith('/policy')?{strict:false,version:0}:[{id:'1',name:'设计',active:true,version:1},{id:'2',name:'旧类型',active:false,version:2}]})}));vi.stubGlobal('fetch',mock)
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,activityDirectoryEnabled:true}})
 await waitFor(()=>expect(screen.getByText('设计',{selector:'option'})).toBeInTheDocument());expect(screen.queryByText('旧类型',{selector:'option'})).not.toBeInTheDocument();expect(screen.getByLabelText('工作类型')).toHaveAttribute('list')
})
it('requires choosing an active type when strict policy is enabled',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/policy')?ok({strict:true,version:1}):ok([{id:'1',name:'设计',active:true,version:1}])));
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,activityDirectoryEnabled:true}})
 await screen.findByRole('option',{name:'设计'});const field=screen.getByLabelText('工作类型');expect(field.tagName).toBe('SELECT');expect(field).toHaveValue('');await fireEvent.update(field,'设计');expect(field).toHaveValue('设计')
})
it('does not silently allow registration when work-type configuration cannot be loaded',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')));render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,activityDirectoryEnabled:true}})
 expect(await screen.findByText('工作类型规则暂不可用，请重试。')).toBeVisible();expect(screen.getByRole('button',{name:'登记工时'})).toBeDisabled()
})
it('allows correcting historical time without changing its discontinued type',async()=>{
 const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'旧类型',description:'',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>options?.method==='PUT'?ok({...entry,version:2}):path.endsWith('/policy')?ok({strict:true,version:1}):ok([{id:'1',name:'设计',active:true,version:1}])));
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,activityDirectoryEnabled:true,initialEdit:{entry,mode:'correct'}}})
 await screen.findByRole('option',{name:'设计'});expect(screen.getByLabelText('更正后类型')).toHaveValue('旧类型');await fireEvent.update(screen.getByLabelText('更正原因'),'核对小时');await fireEvent.click(screen.getByRole('button',{name:'保存更正'}));expect(await screen.findByText('工时已更正。')).toBeVisible()
})
it('preserves an uncertain submission and retries with the same id', async () => {
  const fetchMock = vi.fn().mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (_url,options)=>{const body=JSON.parse(options.body);return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})}})
  vi.stubGlobal('fetch', fetchMock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: true } })
  await fireEvent.update(screen.getByLabelText('工作日期'), '2026-11-19')
  await fireEvent.update(screen.getByLabelText('登记小时'), '1.5')
  await fireEvent.update(screen.getByLabelText('工作内容'), '实现接口')
  await fireEvent.click(screen.getByRole('button', { name: '登记工时' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.getByLabelText('工作内容')).toHaveValue('实现接口')
  const first = JSON.parse(fetchMock.mock.calls[0]![1].body as string)
  await fireEvent.click(screen.getByRole('button', { name: '重试登记' }))
  await waitFor(() => expect(screen.getByText('工时已登记。')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[1]![1].body as string)).toEqual(first)
})
it('restores an uncertain request after reload for the same signed-in identity only', async () => {
  const token = `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'alice' }))}.x`
  let posted=0;const mock = vi.fn(async(path:string,options?:RequestInit)=>{if(path.endsWith('/my-permissions'))return {ok:true,json:async()=>({success:true,result:['VIEW','LOG_TIME']})};if(options?.method==='POST'&&++posted===1)throw new Error('offline');const body=JSON.parse(String(options?.body));return {ok:true,json:async()=>({success:true,result:{...body,workItemId:{value:body.workItemId},version:1,voided:false}})}})
  vi.stubGlobal('fetch', mock)
  const props = { accessToken: token, tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: true }
  const first = render(TimeEntryPanel, { props })
  await fireEvent.update(screen.getByLabelText('工作日期'), '2026-11-19')
  await fireEvent.update(screen.getByLabelText('登记小时'), '1.5')
  await fireEvent.click(screen.getByRole('button', { name: '登记工时' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  const body = JSON.parse(String(mock.mock.calls[0]![1]?.body))
  first.unmount()
  const other = render(TimeEntryPanel, { props: { ...props, accessToken: `x.${btoa(JSON.stringify({ iss: 'issuer', sub: 'bob' }))}.x` } })
  expect(screen.queryByRole('button', { name: '重试登记' })).not.toBeInTheDocument()
  other.unmount()
  render(TimeEntryPanel, { props })
  await fireEvent.click(await screen.findByRole('button', { name: '重试登记' }))
  await waitFor(() => expect(screen.getByText('工时已登记。')).toBeVisible())
  expect(JSON.parse(String(mock.mock.calls.filter(call=>call[1]?.method==='POST')[1]![1]?.body))).toEqual(body)
})
it('does not display a saved registration when project access has been revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:time-pending:${JSON.stringify(['issuer','alice','t','p','item-1'])}`;sessionStorage.setItem(key,JSON.stringify({id:'12345678-1234-1234-1234-123456789012',workItemId:'item-1',workDate:'2026-11-19',hours:2,activity:'研发',description:'不应显示的内容'}));vi.stubGlobal('fetch',vi.fn(async()=>({ok:true,json:async()=>({success:true,result:['VIEW']})})))
 render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});expect(await screen.findByText('项目权限已变化，无法恢复工时登记。')).toBeVisible();expect(screen.queryByDisplayValue('不应显示的内容')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试登记'})).not.toBeInTheDocument()
})
it('does not display a saved registration if permission is removed during verification',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const key=`devflow:time-pending:${JSON.stringify(['issuer','alice','t','p','item-1'])}`;sessionStorage.setItem(key,JSON.stringify({id:'12345678-1234-1234-1234-123456789012',workItemId:'item-1',workDate:'2026-11-19',hours:2,activity:'研发',description:'不应显示的内容'}));let finish!:(value:unknown)=>void;const waiting=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>waiting));const view=render(TimeEntryPanel,{props:{accessToken:token,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await view.rerender({canLog:false});finish({ok:true,json:async()=>({success:true,result:['VIEW','LOG_TIME']})});expect(await screen.findByText('项目权限已变化，无法恢复工时登记。')).toBeVisible();await view.rerender({canLog:true});expect(screen.queryByDisplayValue('不应显示的内容')).not.toBeInTheDocument();expect(screen.getByLabelText('工作日期')).toBeDisabled();expect(screen.getByRole('button',{name:'重试读取'})).toBeVisible()
})
it('does not retry another users pending time entry after an account switch', async () => {
  const token = (sub: string) => `x.${btoa(JSON.stringify({ iss: 'issuer', sub }))}.x`
  const mock = vi.fn().mockRejectedValue(new Error('offline')); vi.stubGlobal('fetch', mock)
  const view = render(TimeEntryPanel, { props: { accessToken: token('alice'), tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: true } })
  await fireEvent.update(screen.getByLabelText('工作日期'), '2026-11-19'); await fireEvent.update(screen.getByLabelText('登记小时'), '1')
  await fireEvent.click(screen.getByRole('button', { name: '登记工时' })); expect(await screen.findByRole('alert')).toBeVisible()
  await view.rerender({ accessToken: token('bob') })
  expect(screen.queryByRole('button', { name: '重试登记' })).not.toBeInTheDocument()
  expect(screen.getByLabelText('工作日期')).toHaveValue(beijingDate(Date.now()))
  expect(mock).toHaveBeenCalledTimes(1)
})
it('clears an unsaved correction when switching to a different user',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`;const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'隐私',version:1,voided:false};const view=render(TimeEntryPanel,{props:{accessToken:token('alice'),tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,initialEdit:{entry,mode:'correct'}}});await fireEvent.update(screen.getByLabelText('更正原因'),'个人草稿');await view.rerender({accessToken:token('bob')});expect(screen.queryByDisplayValue('个人草稿')).not.toBeInTheDocument();expect(screen.queryByDisplayValue('隐私')).not.toBeInTheDocument()
})
it('keeps an unsaved correction when refreshing a token for the same user',async()=>{
 const payload=btoa(JSON.stringify({iss:'issuer',sub:'alice'}));const entry={id:'e1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'',version:1,voided:false};const view=render(TimeEntryPanel,{props:{accessToken:`x.${payload}.old`,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,initialEdit:{entry,mode:'correct'}}});await fireEvent.update(screen.getByLabelText('更正原因'),'保留草稿');await view.rerender({accessToken:`x.${payload}.new`});expect(screen.getByLabelText('更正原因')).toHaveValue('保留草稿')
})
it('keeps an in-flight registration retryable after the same user refreshes their token',async()=>{
 const payload=btoa(JSON.stringify({iss:'issuer',sub:'alice'}));let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>delayed));const view=render(TimeEntryPanel,{props:{accessToken:`x.${payload}.old`,tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}});await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}));await view.rerender({accessToken:`x.${payload}.new`});expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled();finish({ok:true,json:async()=>({success:true,result:{}})});await new Promise(resolve=>setTimeout(resolve,20));expect(screen.getByRole('button',{name:'重试登记'})).toBeEnabled();expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument()
})
it('does not apply a late registration response to a different account', async () => {
  const token = (sub: string) => `x.${btoa(JSON.stringify({ iss: 'issuer', sub }))}.x`
  let finish!:(result:unknown)=>void;const waiting=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>waiting))
  const view=render(TimeEntryPanel,{props:{accessToken:token('alice'),tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true}})
  await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-19');await fireEvent.update(screen.getByLabelText('登记小时'),'1');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
  await view.rerender({accessToken:token('bob')});finish({ok:true,json:async()=>({success:true,result:{}})});await waitFor(()=>expect(screen.getByLabelText('工作日期')).toBeEnabled())
  expect(screen.queryByRole('button',{name:'重试登记'})).not.toBeInTheDocument();expect(screen.queryByText('工时已登记。')).not.toBeInTheDocument();expect(sessionStorage.length).toBe(1)
})
it('allows the user to explicitly abandon an uncertain result after seeing the record id', async () => {
  vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')))
  vi.stubGlobal('confirm', vi.fn().mockReturnValue(true))
  const view = render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: true } })
  await fireEvent.update(screen.getByLabelText('工作日期'), '2026-11-19')
  await fireEvent.update(screen.getByLabelText('登记小时'), '1')
  await fireEvent.click(screen.getByRole('button', { name: '登记工时' }))
  expect(await screen.findByText(/登记编号/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '放弃核对并关闭' }))
  expect(view.emitted().close).toHaveLength(1)
})
it('only reads the current user history and hides the write form without permission', async () => {
  const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ entry: { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }, actorIssuer: 'issuer', actorSubject: 'alice' }], nextCursor: null } }) })
  vi.stubGlobal('fetch', fetchMock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: false } })
  expect(screen.queryByRole('button', { name: '登记工时' })).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '查看我的登记记录' }))
  expect(await screen.findByText(/2026-11-19.*2.*研发/)).toBeVisible()
  expect(fetchMock.mock.calls[0]![0]).toBe('/api/v1/tenants/t/projects/p/time-entries/page')
})
it('edits an existing entry with its version and requires a reason', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'alice' }], nextCursor: null })).mockResolvedValueOnce(respond({ ...entry, hours: 3, version: 2 }))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看我的登记记录' }))
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 1' }))
  expect(screen.getByRole('button', { name: '保存更正' })).toBeDisabled()
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3')
  await fireEvent.update(screen.getByLabelText('更正原因'), '遗漏工时')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  await waitFor(() => expect(screen.getByText('工时已更正。')).toBeVisible())
  expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({ expectedVersion: 1, hours: 3, reason: '遗漏工时' })
  expect(screen.queryByRole('button', { name: '更正工时 1' })).not.toBeInTheDocument()
})
it('keeps a correction draft when the record has changed concurrently', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const mock = vi.fn().mockResolvedValueOnce({ ok: true, json: async () => ({ success: true, result: { items: [{ entry, actorIssuer: 'issuer', actorSubject: 'alice' }], nextCursor: null } }) }).mockResolvedValueOnce({ ok: false, status: 409 })
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看我的登记记录' }))
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 1' }))
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3'); await fireEvent.update(screen.getByLabelText('更正原因'), '补记')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('内容已被更新')
  expect(screen.getByLabelText('更正后小时')).toHaveValue(3)
  expect(screen.getByLabelText('更正原因')).toHaveValue('补记')
})

it('preserves the user’s correction inputs if permission is revoked during save', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(respond({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'alice' }], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看我的登记记录' }))
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 1' }))
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3')
  await fireEvent.update(screen.getByLabelText('更正原因'), '补记实际投入')
  await fireEvent.update(screen.getByLabelText('更正后日期'), '2026-11-18')
  await fireEvent.update(screen.getByLabelText('更正后类型'), '设计')
  await fireEvent.update(screen.getByLabelText('更正后内容'), '补充设计说明')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  const recovered = (await screen.findByLabelText('未保存的工时更正') as HTMLTextAreaElement).value
  for (const value of ['补记实际投入', '2026-11-18', '设计', '补充设计说明', 'item-1']) expect(recovered).toContain(value)
  expect(screen.queryByRole('button', { name: '更正工时 1' })).not.toBeInTheDocument()
})
it('preserves the member identity when a manager loses correction permission', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ entryCount: 1, hours: 2, people: [], workItems: [], activities: [] })).mockResolvedValueOnce(ok({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'bob' }], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 403 }))
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: false, canManage: true, canManageRecords: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.click(await screen.findByRole('button', { name: '代为更正 bob 1' }))
  await fireEvent.update(screen.getByLabelText('更正原因'), '经成员确认')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  const recovered = (await screen.findByLabelText('未保存的工时更正') as HTMLTextAreaElement).value
  expect(recovered).toContain('bob'); expect(recovered).toContain('issuer'); expect(recovered).toContain('经成员确认')
})
it('preserves the correction draft and blocks submission if only record management permission is revoked', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn(async (url: string) => url.includes('/summary') ? ok({ entryCount: 1, hours: 2, people: [], workItems: [], activities: [] }) : ok({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'bob' }], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  const view = render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: false, canManage: true, canManageRecords: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.click(await screen.findByRole('button', { name: '代为更正 bob 1' }))
  await fireEvent.update(screen.getByLabelText('更正原因'), '已核对')
  await view.rerender({ canManageRecords: false })
  expect(screen.queryByRole('button', { name: '保存更正' })).not.toBeInTheDocument()
  expect((screen.getByLabelText('未保存的工时更正') as HTMLTextAreaElement).value).toContain('已核对')
  expect(screen.getByText(/项目有效工时/)).toBeVisible()
  expect(mock).toHaveBeenCalledTimes(2)
})
it('uses the same activity and active scope for a project time drilldown and pagination',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const calls:string[]=[];const row={entry:{id:'1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'开发',version:1,voided:false},actorIssuer:'issuer',actorSubject:'alice'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>{calls.push(url);return url.includes('/summary')?ok({entryCount:2,hours:4,people:[],workItems:[],activities:[]}):url.includes('before=')?ok({items:[],nextCursor:null}):ok({items:[row],nextCursor:'cursor1'})}));render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,activityFilterEnabled:true,initialRange:{from:'2026-11-01',to:'2026-11-30',activity:'研发',activeOnly:true}}});await screen.findByText(/项目有效工时/);expect(screen.getByLabelText('项目工时类型筛选')).toHaveValue('研发');expect(screen.getByLabelText('仅有效工时')).toBeChecked();await fireEvent.click(screen.getByRole('button',{name:'加载更多项目工时'}));await waitFor(()=>expect(calls).toHaveLength(3));for(const url of calls){const query=new URL(url,'http://localhost').searchParams;expect(query.get('activity')).toBe('研发');expect(query.get('activeOnly')).toBe('true');expect(query.get('from')).toBe('2026-11-01');expect(query.get('to')).toBe('2026-11-30')}expect(new URL(calls[2]!,'http://localhost').searchParams.get('before')).toBe('cursor1')
})
it('clears project time and ignores an in-flight response after management permission is lost',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string)=>url.includes('/summary')?await delayed:ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,initialRange:{from:'2026-11-01',to:'2026-11-30'}}});await waitFor(()=>expect(mock).toHaveBeenCalledTimes(2));await view.rerender({canManage:false});finish(ok({entryCount:1,hours:2,people:[{actorIssuer:'iss',actorSubject:'private',hours:2,entryCount:1}],workItems:[],activities:[]}));await new Promise(resolve=>setTimeout(resolve,20));expect(screen.queryByText(/private/)).not.toBeInTheDocument();expect(screen.queryByText(/项目有效工时/)).not.toBeInTheDocument()
})
it('clears loaded project records and preserves an unfinished manager correction when permission is lost',async()=>{
 const entry={id:'1',workItemId:{value:'item-1'},workDate:'2026-11-19',hours:2,activity:'研发',description:'开发',version:1,voided:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/summary')?ok({entryCount:1,hours:2,people:[],workItems:[],activities:[]}):ok({items:[{entry,actorIssuer:'issuer',actorSubject:'private-member'}],nextCursor:null})));const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:false,canManage:true,canManageRecords:true}});await fireEvent.click(screen.getByRole('button',{name:'查看项目汇总'}));await screen.findByText(/private-member/);await fireEvent.click(screen.getByRole('button',{name:'代为更正 private-member 1'}));await fireEvent.update(screen.getByLabelText('更正原因'),'核对后的修改');await view.rerender({canManage:false,canManageRecords:false});expect(screen.queryByText(/private-member/)).not.toBeInTheDocument();expect(screen.queryByText(/项目有效工时/)).not.toBeInTheDocument();expect((screen.getByLabelText('未保存的工时更正') as HTMLTextAreaElement).value).toContain('核对后的修改')
})
it('does not download a project export that completes after permission is lost',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});class MockURL extends URL{static createObjectURL=vi.fn().mockReturnValue('blob:test');static revokeObjectURL=vi.fn()}vi.stubGlobal('URL',MockURL);vi.stubGlobal('fetch',vi.fn(()=>delayed));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});try{const view=render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:false,canManage:true}});await fireEvent.click(screen.getByRole('button',{name:'导出项目工时'}));await view.rerender({canManage:false});finish({ok:true,blob:async()=>new Blob(['private'])});await new Promise(resolve=>setTimeout(resolve,20));expect(MockURL.createObjectURL).not.toHaveBeenCalled();expect(click).not.toHaveBeenCalled()}finally{click.mockRestore()}
})
it('discards a personal time query that completes after the account changes',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>delayed));
 const view=render(TimeEntryPanel,{props:{accessToken:'alice',tenant:'t',project:'p',workItemId:'item',title:'接口',canLog:true}})
 await fireEvent.click(screen.getByRole('button',{name:'查看我的登记记录'}));await view.rerender({accessToken:'bob'})
 finish({ok:true,json:async()=>({success:true,result:{items:[{entry:{id:'old',workItemId:{value:'item'},workDate:'2026-11-19',hours:1,activity:'研发',description:'Alice 私人工时',version:1,voided:false}}],nextCursor:null}})})
 await new Promise(resolve=>setTimeout(resolve,20));expect(screen.queryByText(/Alice 私人工时/)).not.toBeInTheDocument()
 expect(screen.getByRole('button',{name:'查看我的登记记录'})).toBeEnabled()
})
it('does not download personal time after switching projects',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});class MockURL extends URL{static createObjectURL=vi.fn().mockReturnValue('blob:test');static revokeObjectURL=vi.fn()}vi.stubGlobal('URL',MockURL);vi.stubGlobal('fetch',vi.fn(()=>delayed));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{})
 try{const view=render(TimeEntryPanel,{props:{accessToken:'alice',tenant:'t',project:'p',workItemId:'item',title:'接口',canLog:true}});await fireEvent.click(screen.getByRole('button',{name:'导出我的工时'}));await view.rerender({project:'other'});finish({ok:true,blob:async()=>new Blob(['private'])});await new Promise(resolve=>setTimeout(resolve,20));expect(MockURL.createObjectURL).not.toHaveBeenCalled();expect(click).not.toHaveBeenCalled()}finally{click.mockRestore()}
})
it('shows a permission-gated project summary and loads more project entries', async () => {
  const entry = (id: string) => ({ entry: { id, workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }, actorIssuer: 'issuer', actorSubject: 'alice' })
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond({ entryCount: 2, hours: 4, people: [{ actorIssuer: 'issuer', actorSubject: 'alice', hours: 4, entryCount: 2 }] })).mockResolvedValueOnce(respond({ items: [entry('1')], nextCursor: 'cursor1' })).mockResolvedValueOnce(respond({ items: [entry('2')], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: false, canManage: true } })
  await fireEvent.update(screen.getByLabelText('工时开始日期'), '2026-11-01')
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  expect(await screen.findByText(/项目有效工时：4 小时/)).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '加载更多项目工时' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(3))
  expect(mock.mock.calls[2]![0]).toContain('before=cursor1')
  expect(mock.mock.calls[2]![0]).toContain('from=2026-11-01')
})
it('lets an authorized project manager inspect a members audit history', async () => {
  const row = { entry: { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 2, voided: false }, actorIssuer: 'issuer', actorSubject: 'alice' }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond({ entryCount: 1, hours: 2, people: [], workItems: [], activities: [] })).mockResolvedValueOnce(respond({ items: [row], nextCursor: null })).mockResolvedValueOnce(respond([{ version: 2, action: 'CORRECT', actorSubject: 'alice', reason: '补充工时', previousHours: 1, currentHours: 2 }]))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: false, canManage: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看项目工时历史 alice 1' }))
  expect(screen.queryByRole('button', { name: '代为更正 alice 1' })).not.toBeInTheDocument()
  expect(await screen.findByText(/补充工时/)).toBeVisible()
  expect(mock.mock.calls[2]![0]).toContain('project-history?actorIssuer=issuer&actorSubject=alice')
})
it('requires a separate permission and sends the owner identity when a manager corrects an entry', async () => {
  const entry = { id: '1', workItemId: { value: 'item-1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '开发', version: 1, voided: false }
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond({ entryCount: 1, hours: 2, people: [], workItems: [], activities: [] })).mockResolvedValueOnce(respond({ items: [{ entry, actorIssuer: 'issuer', actorSubject: 'bob' }], nextCursor: null })).mockResolvedValueOnce(respond({ ...entry, hours: 3, version: 2 }))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: false, canManage: true, canManageRecords: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.click(await screen.findByRole('button', { name: '代为更正 bob 1' }))
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3'); await fireEvent.update(screen.getByLabelText('更正原因'), '成员确认遗漏')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  expect(await screen.findByText('工时已更正。')).toBeVisible()
  expect(mock.mock.calls[2]![0]).toContain('/1/project-correction')
  expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({ actorIssuer: 'issuer', actorSubject: 'bob', expectedVersion: 1, reason: '成员确认遗漏' })
})
it('filters project totals by the selected member and current work item', async () => {
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const total = { entryCount: 1, hours: 2, people: [{ actorIssuer: 'issuer', actorSubject: 'alice', hours: 2, entryCount: 1 }], workItems: [], activities: [] }
  const mock = vi.fn().mockResolvedValueOnce(respond(total)).mockResolvedValueOnce(respond({ items: [], nextCursor: null })).mockResolvedValueOnce(respond(total)).mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '开发接口', canLog: false, canManage: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.update(await screen.findByLabelText('项目工时人员筛选'), JSON.stringify(['issuer', 'alice']))
  await fireEvent.click(screen.getByLabelText('仅当前工作项'))
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await waitFor(() => expect(mock).toHaveBeenCalledTimes(4))
  expect(mock.mock.calls[2]![0]).toContain('actorSubject=alice')
  expect(mock.mock.calls[2]![0]).toContain('workItemId=item-1')
})
it('keeps member filter options when a selected person has no records in a later period', async () => {
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const alice = { actorIssuer: 'issuer', actorSubject: 'alice', hours: 2, entryCount: 1 }
  const mock = vi.fn().mockResolvedValueOnce(respond({ entryCount: 1, hours: 2, people: [alice], workItems: [], activities: [] })).mockResolvedValueOnce(respond({ items: [], nextCursor: null })).mockResolvedValueOnce(respond({ entryCount: 0, hours: 0, people: [], workItems: [], activities: [] })).mockResolvedValueOnce(respond({ items: [], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: false, canManage: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await fireEvent.update(await screen.findByLabelText('项目工时人员筛选'), JSON.stringify(['issuer', 'alice']))
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  await waitFor(() => expect(screen.getByText(/项目有效工时：0 小时/)).toBeVisible())
  expect(screen.getByLabelText('项目工时人员筛选')).toHaveValue(JSON.stringify(['issuer', 'alice']))
})
it('clears loaded project data when access is revoked', async () => {
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(respond({ entryCount: 1, hours: 2, people: [{ actorIssuer: 'issuer', actorSubject: 'private-member', hours: 2, entryCount: 1 }], workItems: [], activities: [] })).mockResolvedValueOnce(respond({ items: [], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 403 }).mockResolvedValueOnce({ ok: false, status: 403 })
  vi.stubGlobal('fetch', mock)
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: false, canManage: true } })
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  expect((await screen.findAllByText(/private-member/)).length).toBeGreaterThan(0)
  await fireEvent.click(screen.getByRole('button', { name: '查看项目汇总' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByText(/private-member/)).not.toBeInTheDocument()
  expect(screen.queryByLabelText('项目工时人员筛选')).not.toBeInTheDocument()
})
it('exports personal records with the applied filters and current bearer token', async () => {
  const fetchMock = vi.fn().mockResolvedValue({ ok: true, blob: async () => new Blob(['csv'], { type: 'text/csv' }) })
  class MockURL extends URL { static createObjectURL = vi.fn().mockReturnValue('blob:test'); static revokeObjectURL = vi.fn() }
  vi.stubGlobal('fetch', fetchMock); vi.stubGlobal('URL', MockURL)
  const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  render(TimeEntryPanel, { props: { accessToken: 'token', tenant: 't', project: 'p', workItemId: 'item-1', title: '接口', canLog: true } })
  await fireEvent.update(screen.getByLabelText('工时开始日期'), '2026-11-01')
  await fireEvent.click(screen.getByRole('button', { name: '导出我的工时' }))
  await waitFor(() => expect(click).toHaveBeenCalled())
  expect(fetchMock.mock.calls[0]![0]).toContain('/export?from=2026-11-01')
  expect(fetchMock.mock.calls[0]![1].headers.Authorization).toBe('Bearer token')
  click.mockRestore()
})
it('exports project drilldown with the activity and active filters',async()=>{
 const urls:string[]=[];const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});class MockURL extends URL{static createObjectURL=vi.fn().mockReturnValue('blob:test');static revokeObjectURL=vi.fn()}vi.stubGlobal('URL',MockURL);vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);return url.includes('project-export')?{ok:true,blob:async()=>new Blob(['csv'])}:url.includes('/summary')?ok({entryCount:0,hours:0,people:[],workItems:[],activities:[]}):ok({items:[],nextCursor:null})}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});try{render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,activityFilterEnabled:true,initialRange:{from:'2026-11-01',to:'2026-11-30',activity:'研发',activeOnly:true}}});await screen.findByText(/项目有效工时/);await fireEvent.click(screen.getByRole('button',{name:'导出项目工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());const query=new URL(urls.find(url=>url.includes('project-export'))!,'http://localhost').searchParams;expect(query.get('activity')).toBe('研发');expect(query.get('activeOnly')).toBe('true');expect(query.get('from')).toBe('2026-11-01')}finally{click.mockRestore()}
})
it('requires refreshing project results before exporting changed filters',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn(async(url:string)=>url.includes('/summary')?ok({entryCount:0,hours:0,people:[],workItems:[],activities:[]}):ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'',title:'项目工时',canLog:false,canManage:true,activityFilterEnabled:true,initialRange:{from:'2026-11-01',to:'2026-11-30',activity:'研发',activeOnly:true}}});await screen.findByText(/项目有效工时/);await fireEvent.update(screen.getByLabelText('项目工时类型筛选'),'测试');expect(screen.getByText('筛选条件已变更，汇总仍显示上次查询结果。')).toBeVisible();expect(screen.getByRole('button',{name:'导出项目工时'})).toBeDisabled();expect(mock).toHaveBeenCalledTimes(2)})
it('prefills a valid registration date selected in the personal timesheet',async()=>{
 render(TimeEntryPanel,{props:{accessToken:'token',tenant:'t',project:'p',workItemId:'item-1',title:'接口',canLog:true,initialRegistrationDate:'2026-11-19'}})
 expect(screen.getByLabelText('工作日期')).toHaveValue('2026-11-19')
})
