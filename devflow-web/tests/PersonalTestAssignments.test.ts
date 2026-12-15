import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTestAssignments from '../src/components/PersonalTestAssignments.vue'
afterEach(() => {vi.restoreAllMocks();vi.unstubAllGlobals()})
it('loads all remaining project batches and merges their assignments',async()=>{
 const row=(id:string)=>({project:{project:{tenantId:{value:'t'},localId:id},name:id},assignment:{id,caseId:id,caseVersion:1,title:`测试${id}`,status:'PENDING',dueDate:null}})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetchMock=vi.fn(async(url:string)=>url.endsWith('/validate')?ok({denied:[]}):url.includes('cursor=two')?ok({items:[row('三')],nextCursor:null,incomplete:false}):url.includes('cursor=one')?ok({items:[row('二')],nextCursor:'two',incomplete:false}):ok({items:[row('一')],nextCursor:'one',incomplete:false}))
 vi.stubGlobal('fetch',fetchMock);render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 await screen.findByText('测试一');await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}))
 expect(await screen.findByText('测试三')).toBeVisible();expect(screen.getByText('测试二')).toBeVisible();expect(screen.queryByText('还有项目未加载。')).toBeNull()
 expect(fetchMock.mock.calls.filter(([url])=>url.includes('/batches?cursor='))).toHaveLength(2)
})
it('stops after the current batch and can continue later',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:ReturnType<typeof ok>)=>void
 const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment:{id:'a',caseId:'a',caseVersion:1,title:'已有待办',status:'PENDING',dueDate:null}}
 const fetchMock=vi.fn((url:string)=>url.includes('cursor=one')?pending:Promise.resolve(url.endsWith('/validate')?ok({denied:[]}):url.includes('cursor=two')?ok({items:[],nextCursor:null,incomplete:false}):ok({items:[row],nextCursor:'one',incomplete:false})))
 vi.stubGlobal('fetch',fetchMock);render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 await screen.findByText('还有项目未加载。');await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}));await screen.findByRole('button',{name:'停止加载'})
 await fireEvent.click(screen.getByRole('button',{name:'停止加载'}));finish(ok({items:[],nextCursor:'two',incomplete:false}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'加载全部项目'})).toBeEnabled());expect(screen.getByText('已停止，可继续加载。')).toBeVisible()
 expect(fetchMock.mock.calls.filter(([url])=>url.includes('cursor=two'))).toHaveLength(0)
 await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}));await waitFor(()=>expect(screen.queryByText('还有项目未加载。')).toBeNull());expect(screen.getByText('已有待办')).toBeVisible()
})
it('discards an in-flight automatic batch after leaving the workspace',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:ReturnType<typeof ok>)=>void
 const pending=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment:{id:'a',caseId:'a',caseVersion:1,title:'已有待办',status:'PENDING',dueDate:null}}
 const fetchMock=vi.fn((url:string)=>url.includes('cursor=one')?pending:Promise.resolve(url.endsWith('/validate')?ok({denied:[]}):ok({items:[row],nextCursor:'one',incomplete:false})))
 vi.stubGlobal('fetch',fetchMock);const view=render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 await screen.findByText('还有项目未加载。');await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}));await screen.findByRole('button',{name:'停止加载'})
 await view.rerender({active:false});finish(ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'旧项目'},assignment:{id:'a',title:'旧待办'}}],nextCursor:'two',incomplete:false}))
 await waitFor(()=>expect(screen.queryByText('还有项目未加载。')).toBeNull());expect(screen.queryByText('旧待办')).toBeNull();expect(fetchMock.mock.calls.filter(([url])=>url.includes('cursor=two'))).toHaveLength(0)
})
it('continues across project batches and removes projects whose permission was revoked',async()=>{
 const row=(project:string,title:string)=>({project:{project:{tenantId:{value:'t'},localId:project},name:project},assignment:{id:title,caseId:title,caseVersion:1,title,status:'PENDING',dueDate:null}})
 let validation=0;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/batches/validate')?ok({denied:++validation===1?[]:[{tenant:'t',project:'p1'}]}):url.includes('cursor=next')?ok({items:[row('p2','后续测试')],nextCursor:null,incomplete:false}):ok({items:[row('p1','原测试')],nextCursor:'next',incomplete:false})))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 expect(await screen.findByText('原测试')).toBeVisible();expect(screen.getByText('还有项目未加载。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目测试待办'}));expect(await screen.findByText('后续测试')).toBeVisible();expect(screen.queryByText('原测试')).toBeNull();expect(screen.getByText('部分项目或测试待办未能汇总，当前结果可能不完整。')).toBeVisible()
})
it('revalidates retained projects and retries a transient batch failure from its cursor',async()=>{
 const row=(id:string)=>({project:{project:{tenantId:{value:'t'},localId:id},name:id},assignment:{id,caseId:id,caseVersion:1,title:`待办${id}`,status:'PENDING',dueDate:null}});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 let attempts=0,validations=0;const fetchMock=vi.fn(async(url:string)=>url.endsWith('/validate')?ok({denied:++validations===2?[{tenant:'t',project:'p1'}]:[]}):url.includes('cursor=next')?(++attempts===1?{ok:false,status:503}:ok({items:[row('p3')],nextCursor:null,incomplete:false})):ok({items:[row('p1'),row('p2')],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetchMock);render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 await screen.findByText('待办p1');await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}))
 expect(await screen.findByText('加载中断，已保留有权限的结果，可继续加载。')).toBeVisible();expect(screen.queryByText('待办p1')).toBeNull();expect(screen.getByText('待办p2')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}));expect(await screen.findByText('待办p3')).toBeVisible();expect(attempts).toBe(2)
})
it('hides retained entries and requires refresh when permission revalidation fails',async()=>{
 const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'p'},assignment:{id:'a',caseId:'a',caseVersion:1,title:'敏感测试',status:'PENDING',dueDate:null}};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let validations=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/validate')?(++validations===1?ok({denied:[]}):{ok:false,status:503}):url.includes('cursor=next')?{ok:false,status:503}:ok({items:[row],nextCursor:'next',incomplete:false})))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}});await screen.findByText('敏感测试');await fireEvent.click(screen.getByRole('button',{name:'加载全部项目'}))
 expect(await screen.findByText('测试待办暂不可用，请刷新重试。')).toBeVisible();expect(screen.queryByText('敏感测试')).toBeNull();expect(screen.queryByRole('button',{name:'加载全部项目'})).toBeNull()
})
it('does not claim there are no assignments while later projects remain',async()=>{
 vi.stubGlobal('fetch',vi.fn((url:string)=>url.includes('cursor=next')?new Promise(()=>{}):Promise.resolve({ok:true,json:async()=>({success:true,result:{items:[],nextCursor:'next',incomplete:false}})})))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}});expect(await screen.findByText('还有项目未加载。')).toBeVisible();expect(screen.queryByText('暂无待执行的测试。')).toBeNull()
})
it('finds assignments after an empty first project batch without a manual click',async()=>{
 const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'后续项目'},assignment:{id:'a',caseId:'a',caseVersion:1,title:'后续测试',status:'PENDING',dueDate:null}}
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetchMock=vi.fn(async(url:string)=>url.endsWith('/validate')?ok({denied:[]}):url.includes('cursor=next')?ok({items:[row],nextCursor:null,incomplete:false}):ok({items:[],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetchMock);render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 expect(await screen.findByText('后续测试')).toBeVisible();expect(fetchMock.mock.calls.filter(([url])=>url.includes('cursor=next'))).toHaveLength(1)
})
it('bounds automatic empty-batch discovery and allows continuing',async()=>{
 let calls=0;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async()=>ok({items:[],nextCursor:`cursor${++calls}`,incomplete:false})))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true,batchesEnabled:true}})
 expect(await screen.findByText('已查找部分项目，可继续加载。')).toBeVisible();expect(calls).toBe(6);expect(screen.getByRole('button',{name:'加载更多项目测试待办'})).toBeEnabled();expect(screen.queryByText('暂无待执行的测试。')).toBeNull()
})
it('classifies testing deadlines using the Beijing business date',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(Date.parse('2026-12-12T15:59:00Z'))
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment={id:'a',caseId:'c',caseVersion:1,title:'跨日测试',status:'PENDING',dueDate:'2026-12-12'}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,assignment}],incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByText('跨日测试');expect(screen.getByText('今天到期',{selector:'span'})).toHaveAttribute('title','按北京时间判断')
 clock.mockReturnValue(Date.parse('2026-12-12T16:00:00Z'));document.dispatchEvent(new Event('visibilitychange'));expect(await screen.findByText('已逾期',{selector:'span'})).toBeVisible()
})
it('does not label uncertain execution status overdue and discloses excluded rows when filtering',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const row=(id:string,status:string)=>({project,assignment:{id,caseId:id,caseVersion:1,title:id,status,dueDate:'2000-01-01'}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[row('待执行用例','PENDING'),row('状态异常用例','UNKNOWN')],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});expect((await screen.findByText('待执行用例')).closest('tr')).toHaveTextContent('已逾期');expect(screen.getByText('状态异常用例').closest('tr')).not.toHaveTextContent('已逾期');await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'overdue');expect(screen.getByText('待执行用例')).toBeVisible();expect(screen.queryByText('状态异常用例')).not.toBeInTheDocument();expect(screen.getByText('部分测试状态异常，无法判断是否逾期或到期。')).toBeVisible()
})
it('matches short case codes with zero padding without matching a different type',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,caseNumber:123,assignment:{id:'a',caseId:'c',caseVersion:1,title:'登录验证',status:'PENDING'}}],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByText('CASE-00123');await fireEvent.update(screen.getByLabelText('搜索测试用例'),'case-123');expect(screen.getByText('登录验证')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索测试用例'),'BUG-123');expect(screen.queryByText('登录验证')).not.toBeInTheDocument()
})
it('shows and filters test assignments by case number',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,caseNumber:123,assignment:{id:'a',caseId:'c',caseVersion:1,title:'登录验证',status:'PENDING'}}],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});expect(await screen.findByText('CASE-00123')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索测试用例'),'123');expect(screen.getByText('登录验证')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索测试用例'),'456');expect(screen.queryByText('登录验证')).not.toBeInTheDocument()
})
it('distinguishes a missing deadline from an explicitly unscheduled or invalid date',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},row=(title:string,date:object)=>({project,assignment:{id:title,caseId:title,caseVersion:1,title,status:'PENDING',...date}})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[row('旧版测试',{}),row('待排期',{dueDate:null}),row('错误日期',{dueDate:''})],incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 expect((await screen.findByText('旧版测试')).closest('tr')).toHaveTextContent('日期未知')
 expect(screen.getByText('待排期').closest('tr')).toHaveTextContent('—')
 expect(screen.getByText('错误日期').closest('tr')).toHaveTextContent('日期无效')
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'unscheduled');expect(screen.getByText('待排期')).toBeVisible();expect(screen.queryByText('旧版测试')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'unknown');expect(screen.getByText('旧版测试')).toBeVisible();expect(screen.queryByText('待排期')).not.toBeInTheDocument()
})
it('preserves a visible selected project when a refreshed list no longer includes it',async()=>{
 const row=(tenant:string,title:string)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:title},assignment:{id:title,caseId:title,caseVersion:1,title,dueDate:null,status:'PENDING'}})
 const ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})})
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([row('a','原项目'),row('b','其他项目')])).mockResolvedValueOnce(ok([row('b','其他项目')])) )
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByRole('option',{name:'原项目'})
 await fireEvent.update(screen.getByLabelText('测试项目筛选'),'["a","p"]');await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 expect(await screen.findByRole('option',{name:'该项目当前没有测试待办'})).toBeVisible()
 expect(screen.getByLabelText('测试项目筛选')).toHaveValue('["a","p"]');expect(screen.queryByRole('table',{name:'待执行测试'})).not.toBeInTheDocument()
})
it('shows test plan origin and filters it without claiming older unknown data is standalone',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},row=(id:string,plan:object)=>({project,assignment:{id,caseId:id,caseVersion:1,title:id,dueDate:null,status:'PENDING',...plan}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[row('计划任务',{planId:'plan-1',planTitle:'回归计划'}),row('单独任务',{planId:null,planTitle:null}),row('旧版任务',{})],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});expect((await screen.findByText('计划任务')).closest('tr')).toHaveTextContent('回归计划');expect(screen.getByText('单独任务').closest('tr')).toHaveTextContent('单独分派');expect(screen.getByText('旧版任务').closest('tr')).toHaveTextContent('来源未提供');await fireEvent.update(screen.getByLabelText('测试计划筛选'),JSON.stringify(['t','p','plan-1']));expect(screen.getByText('计划任务')).toBeVisible();expect(screen.queryByText('单独任务')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('测试计划筛选'),'standalone');expect(screen.getByText('单独任务')).toBeVisible();expect(screen.queryByText('旧版任务')).not.toBeInTheDocument()
})
it('shows current blocked test work and filters it without guessing from invalid data',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string,title:string,outcome:unknown,blockReason?:string)=>({project,assignment:{id,caseId:id,caseVersion:1,title,dueDate:null,status:'PENDING',outcome,blockReason}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','环境阻塞','BLOCKED','测试环境不可用'),entry('2','未开始',null),entry('3','异常记录','FAIL')],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 expect((await screen.findByText('环境阻塞')).closest('tr')).toHaveTextContent('已阻塞');expect(screen.getByText('环境阻塞').closest('tr')).toHaveTextContent('测试环境不可用');expect(screen.getByText('异常记录').closest('tr')).toHaveTextContent('状态异常');await fireEvent.update(screen.getByLabelText('测试状态筛选'),'blocked');expect(screen.getByText('环境阻塞')).toBeVisible();expect(screen.queryByText('未开始')).not.toBeInTheDocument();expect(screen.queryByText('异常记录')).not.toBeInTheDocument()
})
it('does not label an execution with a missing result as ready',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment={id:'1',caseId:'c',caseVersion:1,title:'结果缺失',status:'PENDING',dueDate:null,executionId:'run',outcome:null};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,assignment}],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});expect((await screen.findByText('结果缺失')).closest('tr')).toHaveTextContent('状态异常');await fireEvent.update(screen.getByLabelText('测试状态筛选'),'ready');expect(screen.queryByText('结果缺失')).not.toBeInTheDocument()
})
it('shows assigned test work and opens the authorized project entry', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok:true, json:async()=>({ success:true, result:{ items:[{ project:{ project:{ tenantId:{value:'a'},localId:'p' },name:'项目' }, assignment:{id:'t1',caseId:'c1',caseVersion:2,title:'登录验证',dueDate:'2026-11-25',status:'PENDING'} }], incomplete:false } }) }))
  const view=render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'处理测试 登录验证'}))
  expect((view.emitted()['open'] as unknown[][])[0]?.[0]).toMatchObject({ project:{ tenant:'a',project:'p',name:'项目' }, assignment:{id:'t1',caseId:'c1',caseVersion:2} })
})
it('does not display results returned to an old identity', async () => {
  let finish!: (value:unknown)=>void
  const delayed=new Promise(resolve=>{ finish=resolve })
  const mock=vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})})
  vi.stubGlobal('fetch',mock)
  const view=render(PersonalTestAssignments,{props:{accessToken:'old',active:true}})
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(1))
  await view.rerender({accessToken:'new'})
  finish({ok:true,json:async()=>({success:true,result:{items:[{project:{project:{tenantId:{value:'a'},localId:'p'},name:'旧项目'},assignment:{id:'old',title:'秘密'}}],incomplete:false}})})
  expect(await screen.findByText('暂无待执行的测试。')).toBeVisible()
  expect(screen.queryByText('秘密')).not.toBeInTheDocument()
})
it('renders personal test assignments in manageable batches', async () => {
  const rows=Array.from({length:51},(_,i)=>({project:{project:{tenantId:{value:'a'},localId:'p'},name:'项目'},assignment:{id:`a${i}`,caseId:`c${i}`,caseVersion:1,title:`测试用例${i}`,dueDate:null,status:'PENDING'}}))
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
  render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
  await screen.findByText('测试用例0')
  expect(screen.queryByText('测试用例50')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button',{name:'显示更多'}))
  expect(screen.getByText('测试用例50')).toBeVisible()
})
it('filters test assignments by due date using the local calendar',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
 const rows=[['逾期用例',format(-1)],['今日用例',format(0)],['未排期用例',null],['异常日期','2026-02-30']].map(([title,dueDate],index)=>({project:{project:{tenantId:{value:'a'},localId:'p'},name:'项目'},assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title,dueDate,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 await screen.findByText('逾期用例');expect(screen.getByText('逾期用例').closest('tr')).toHaveTextContent('已逾期');expect(screen.getByText('今日用例').closest('tr')).toHaveTextContent('今天到期')
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'overdue');expect(screen.getByText('逾期用例')).toBeVisible();expect(screen.queryByText('今日用例')).not.toBeInTheDocument();expect(screen.queryByText('异常日期')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'unscheduled');expect(screen.getByText('未排期用例')).toBeVisible();expect(screen.queryByText('异常日期')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'invalid');expect(screen.getByText('异常日期').closest('tr')).toHaveTextContent('日期无效');expect(screen.queryByText('未排期用例')).not.toBeInTheDocument()
})
it('filters tests due within the next seven local calendar days',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
 const rows=[['逾期测试',format(-1)],['今日测试',format(0)],['明天到期',format(1)],['第七天到期',format(7)],['第八天到期',format(8)],['无日期',null],['日期不正确','2026-02-30']].map(([title,dueDate],index)=>({project:{project:{tenantId:{value:'a'},localId:'p'},name:'项目'},assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title,dueDate,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 await screen.findByText('明天到期');await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'upcoming')
 expect(screen.getByText('明天到期')).toBeVisible();expect(screen.getByText('第七天到期')).toBeVisible();for(const name of ['逾期测试','今日测试','第八天到期','无日期','日期不正确'])expect(screen.queryByText(name)).not.toBeInTheDocument()
 await fireEvent.click(screen.getByRole('button',{name:'清除测试筛选'}));expect(screen.getByText('第八天到期')).toBeVisible()
})
it('filters by project identity and case title without mixing same-named projects',async()=>{
 const rows=['a','b'].map((tenant,index)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title:index?'接口测试':'登录测试',dueDate:null,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByText('登录测试')
 await fireEvent.update(screen.getByLabelText('测试项目筛选'),JSON.stringify(['b','p']));expect(screen.queryByText('登录测试')).not.toBeInTheDocument();expect(screen.getByText('接口测试')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('搜索测试用例'),'登录');expect(screen.getByText('没有符合条件的测试待办。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'清除测试筛选'}));expect(screen.getByText('登录测试')).toBeVisible();expect(screen.getByText('接口测试')).toBeVisible()
})
it('sorts dated tests within their priority group and leaves unknown states last',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`};const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const rows=[['未排期',null,null],['较晚到期',format(6),null],['逾期较晚',format(-1),null],['较早到期',format(2),null],['逾期较早',format(-3),null],['异常状态',format(-10),'FAIL'],['无效日期','2026-02-30',null]].map(([title,dueDate,outcome],i)=>({project,assignment:{id:`${i}`,caseId:`c${i}`,caseVersion:1,title,dueDate,status:'PENDING',outcome}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByText('未排期');await fireEvent.update(screen.getByLabelText('测试待办排序'),'focus');expect(screen.getAllByRole('row').slice(1).map(row=>row.querySelector('button.record-title-button')?.textContent)).toEqual(['逾期较早','逾期较晚','较早到期','较晚到期','未排期','无效日期','异常状态'])
})
it('offers a stable suggested order without treating invalid data as overdue',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`};const project={project:{tenantId:{value:'a'},localId:'p'},name:'项目'};const rows=[['普通',null,null],['阻塞',null,'BLOCKED'],['无效日期','2026-02-30',null],['今天',format(0),null],['逾期一',format(-1),null],['状态异常',format(-1),'FAIL'],['逾期二',format(-2),null]].map(([title,dueDate,outcome],index)=>({project,assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title,dueDate,status:'PENDING',outcome}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:true}})}));const view=render(PersonalTestAssignments,{props:{accessToken:'old',active:true}});await screen.findByText('普通');const titles=()=>screen.getAllByRole('row').slice(1).map(row=>row.querySelector('button.record-title-button')?.textContent);expect(titles()[0]).toBe('普通');await fireEvent.update(screen.getByLabelText('测试待办排序'),'focus');expect(titles()).toEqual(['逾期二','逾期一','今天','阻塞','普通','无效日期','状态异常']);expect(screen.getByText(/当前结果可能不完整/)).toBeVisible();await fireEvent.update(screen.getByLabelText('测试状态筛选'),'blocked');expect(titles()).toEqual(['阻塞']);await fireEvent.click(screen.getByRole('button',{name:'清除测试筛选'}));expect(screen.getByLabelText('测试待办排序')).toHaveValue('original');await fireEvent.update(screen.getByLabelText('测试待办排序'),'focus');await view.rerender({accessToken:'new'});await waitFor(()=>expect(screen.getByLabelText('测试待办排序')).toHaveValue('original'))
})

it('opens a test assignment directly from its title',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,assignment:{id:'a',caseId:'c',caseVersion:1,title:'登录验证',status:'PENDING'}}],incomplete:false}})}));const view=render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});const title=await screen.findByRole('button',{name:'处理测试 登录验证'});expect(title).toHaveTextContent('登录验证');await fireEvent.click(title);expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({assignment:expect.objectContaining({id:'a'})})])})
