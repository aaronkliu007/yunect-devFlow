import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTime from '../src/components/PersonalTime.vue'
afterEach(() => vi.unstubAllGlobals())

it('shows only returned personal records and marks void records', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const fetchMock = vi.fn().mockResolvedValue(ok({ items: [{ project, entry: { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口联调', voided: false } }, { project, entry: { id: 'e2', workItemId: { value: 'i2' }, workDate: '2026-11-18', hours: 1, activity: '测试', description: '', voided: true } }], incomplete: false }))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('接口联调')).toBeVisible()
  expect(screen.getByText('已作废')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '查看工作项 i1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: { value: 'i1' }, project: { tenant: 'a', project: 'p', name: '交付项目' } }])
  await fireEvent.update(screen.getByLabelText('开始日期'), '2026-11-01')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  expect(String(fetchMock.mock.calls[1]?.[0])).toContain('from=2026-11-01')
})

it('does not claim an empty result is complete when some projects fail', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('当前筛选条件下没有工时记录。')).not.toBeInTheDocument()
})

it('opens the exact active entry for correction or voiding', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '交付项目' }
  const entry = { id: 'e1', workItemId: { value: 'i1' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', version: 3, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  const view = render(PersonalTime, { props: { accessToken: 'token', active: true } })
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 e1' }))
  expect(view.emitted('open')?.[0]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'correct' } }])
  await fireEvent.click(screen.getByRole('button', { name: '作废工时 e1' }))
  expect(view.emitted('open')?.[1]).toEqual([{ id: entry.workItemId, project: { tenant: 'a', project: 'p', name: '交付项目' }, timeEdit: { entry, mode: 'void' } }])
})

it('hides editing actions when the time editing capability is unavailable', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }))
  render(PersonalTime, { props: { accessToken: 'token', active: true, canEdit: false } })
  expect(await screen.findByRole('button', { name: '查看工作项 i' })).toBeVisible()
  expect(screen.queryByRole('button', { name: '更正工时 e' })).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '作废工时 e' })).not.toBeInTheDocument()
})

it('exports the applied date range only after a fresh authorized server request', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  const ok = { ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete: false } }) }
  const mock = vi.fn().mockResolvedValueOnce(ok).mockResolvedValueOnce(ok).mockResolvedValueOnce({ ok: true, blob: async () => new Blob(['csv']) })
  vi.stubGlobal('fetch', mock); vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:test'), revokeObjectURL: vi.fn() }))
  const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  await screen.findByRole('button', { name: '查看工作项 i' })
  await fireEvent.update(screen.getByLabelText('开始日期'), '2026-11-01')
  expect(screen.getByRole('button', { name: '导出工时' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '导出工时' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '导出工时' }))
  await waitFor(() => expect(click).toHaveBeenCalled())
  expect(String(mock.mock.calls[2]?.[0])).toContain('/api/v1/my/time-entries/export?from=2026-11-01')
  expect(mock.mock.calls[2]?.[1]?.headers.Authorization).toBe('Bearer token')
  click.mockRestore()
})

it('does not export incomplete results and reports an incomplete server export', async () => {
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 1, voided: false }
  const ok = (incomplete: boolean) => ({ ok: true, json: async () => ({ success: true, result: { items: [{ project, entry }], incomplete } }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(true)).mockResolvedValueOnce(ok(false)).mockResolvedValueOnce({ ok: false, status: 400 }))
  render(PersonalTime, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/结果可能不完整/)).toBeVisible()
  expect(screen.getByRole('button', { name: '导出工时' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.getByRole('button', { name: '导出工时' })).toBeEnabled())
  await fireEvent.click(screen.getByRole('button', { name: '导出工时' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('导出失败')
})

it('clears previous records when access is denied and ignores a previous identity response', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 'a' }, localId: 'p' }, name: '项目' }
  const data = { items: [{ project, entry: { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '旧工时', voided: false } }], incomplete: false }
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok(data)).mockResolvedValueOnce({ ok: false, status: 403 }).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalTime, { props: { accessToken: 'old', active: true } })
  await screen.findByText('旧工时')
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await waitFor(() => expect(screen.queryByText('旧工时')).not.toBeInTheDocument())
  await fireEvent.click(screen.getByRole('button', { name: '查询' }))
  await view.rerender({ accessToken: 'new' })
  finish(ok(data))
  expect(await screen.findByText('当前筛选条件下没有工时记录。')).toBeVisible()
  expect(screen.queryByText('旧工时')).not.toBeInTheDocument()
})

it('summarizes only valid non-voided entries using exact hundredths',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,hours:number,voided:boolean)=>({project,entry:{id,workItemId:{value:id},workDate:'2026-11-19',hours,activity:'研发',description:'',voided}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('a',0.1,false),entry('b',0.2,false),entry('c',5,true)],incomplete:false}})}));render(PersonalTime,{props:{accessToken:'token',active:true}});expect(await screen.findByText('有效工时 0.30 小时')).toBeVisible();await fireEvent.update(screen.getByLabelText('开始日期'),'2026-11-01');expect(screen.getByText('筛选条件已修改，当前列表仍是上次查询结果。')).toBeVisible()
})
it('identifies partial totals and refuses to calculate malformed hours',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(hours:unknown)=>({project,entry:{id:'a',workItemId:{value:'a'},workDate:'2026-11-19',hours,activity:'研发',description:'',voided:false}});const ok=(items:unknown[],incomplete:boolean)=>({ok:true,json:async()=>({success:true,result:{items,incomplete}})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([entry(1.25)],true)).mockResolvedValueOnce(ok([entry('bad')],false)));render(PersonalTime,{props:{accessToken:'token',active:true}});expect(await screen.findByText('已加载有效工时 1.25 小时')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查询'}));expect(await screen.findByText('工时数据异常，无法计算合计。')).toBeVisible();expect(screen.queryByText('有效工时 0.00 小时')).not.toBeInTheDocument()
})

it('queries the local current and previous week across the year boundary',async()=>{
 vi.useFakeTimers({toFake:['Date']});vi.setSystemTime(new Date(2027,0,3,12));try{const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('当前筛选条件下没有工时记录。');await fireEvent.click(screen.getByRole('button',{name:'本周'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(2));expect(screen.getByLabelText('开始日期')).toHaveValue('2026-12-28');expect(screen.getByLabelText('结束日期')).toHaveValue('2027-01-03');expect(String(fetcher.mock.calls[1]![0])).toContain('from=2026-12-28&to=2027-01-03');await fireEvent.click(screen.getByRole('button',{name:'上周'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(String(fetcher.mock.calls[2]![0])).toContain('from=2026-12-21&to=2026-12-27')}finally{vi.useRealTimers()}
})

it('keeps the previous applied result and disables export when a weekly query fails',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'原结果',voided:false};const ok={ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok).mockRejectedValueOnce(new Error('offline')));render(PersonalTime,{props:{accessToken:'token',active:true}});await screen.findByText('原结果');await fireEvent.click(screen.getByRole('button',{name:'本周'}));expect(await screen.findByRole('alert')).toBeVisible();expect(screen.getByText('原结果')).toBeVisible();expect(screen.getByText('筛选条件已修改，当前列表仍是上次查询结果。')).toBeVisible();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
})

it('applies the same status to the list and export while preserving stale-query protection',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:2,activity:'研发',description:'记录',version:1,voided:false};const response={ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})};const fetcher=vi.fn().mockResolvedValueOnce(response).mockResolvedValueOnce(response).mockResolvedValueOnce({ok:true,blob:async()=>new Blob(['csv'])});vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:true}});await screen.findByText('记录');await fireEvent.update(screen.getByLabelText('工时状态筛选'),'active');expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());expect(String(fetcher.mock.calls[1]![0])).toContain('status=active');await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls[2]![0])).toContain('status=active');click.mockRestore()
})

it('hides the status filter when the server does not advertise it',async()=>{const fetcher=vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:false}});await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByLabelText('工时状态筛选')).not.toBeInTheDocument();expect(String(fetcher.mock.calls[0]![0])).not.toContain('status=')})

it('filters by the tenant-qualified project and exports the same scope',async()=>{
 const project=(tenant:string)=>({project:{tenantId:{value:tenant},localId:'same'},name:'同名项目'});const entry=(id:string)=>({id,workItemId:{value:id},workDate:'2026-11-19',hours:1,activity:'研发',description:id,version:1,voided:false});const ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})});const fetcher=vi.fn().mockResolvedValueOnce(ok([{project:project('a'),entry:entry('第一条')},{project:project('b'),entry:entry('第二条')}])).mockResolvedValueOnce(ok([{project:project('b'),entry:entry('第二条')}])).mockResolvedValueOnce({ok:true,blob:async()=>new Blob(['csv'])});vi.stubGlobal('fetch',fetcher);vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:vi.fn(()=>'blob:test'),revokeObjectURL:vi.fn()}));const click=vi.spyOn(HTMLAnchorElement.prototype,'click').mockImplementation(()=>{});render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true}});await screen.findByText('第一条');expect(screen.getByRole('option',{name:'同名项目 · a/same'})).toBeVisible();await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["b","same"]');expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(screen.getByRole('button',{name:'导出工时'})).toBeEnabled());expect(String(fetcher.mock.calls[1]![0])).toContain('projectTenant=b&projectId=same');expect(screen.queryByText('第一条')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await waitFor(()=>expect(click).toHaveBeenCalled());expect(String(fetcher.mock.calls[2]![0])).toContain('projectTenant=b&projectId=same');click.mockRestore()
})

it('clears cached project choices and scope when the signed-in user changes',async()=>{const project={project:{tenantId:{value:'a'},localId:'p'},name:'旧身份项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'记录',voided:false};const ok=(items:unknown[])=>({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})});const fetcher=vi.fn().mockResolvedValueOnce(ok([{project,entry}])).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'old',active:true,projectFilterEnabled:true}});await screen.findByRole('option',{name:'旧身份项目'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["a","p"]');await view.rerender({accessToken:'new'});await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByRole('option',{name:'旧身份项目'})).not.toBeInTheDocument();expect(String(fetcher.mock.calls[1]![0])).not.toContain('projectId=')})

it('loads authorized project choices even when they have no time entries',async()=>{const response=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?response({items:[{project:{tenantId:{value:'t'},localId:'new'},name:'尚无工时'}],incomplete:false}):response({items:[],incomplete:false}));vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});expect(await screen.findByRole('option',{name:'尚无工时'})).toBeVisible();await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["t","new"]');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).includes('projectTenant=t&projectId=new'))).toBe(true))})
it('clears project choices when an identity changes before an older response arrives',async()=>{let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/projects'))return (options?.headers as Record<string,string>)?.Authorization==='Bearer old'?await pending:ok({items:[],incomplete:false});return ok({items:[],incomplete:false})});vi.stubGlobal('fetch',fetcher);const view=render(PersonalTime,{props:{accessToken:'old',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await waitFor(()=>expect(fetcher.mock.calls.some(call=>String(call[0]).endsWith('/projects'))).toBe(true));await view.rerender({accessToken:'new'});finish(ok({items:[{project:{tenantId:{value:'t'},localId:'secret'},name:'旧身份私有项目'}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'旧身份私有项目'})).not.toBeInTheDocument()})

it('marks a partial project directory and retries after a failed lookup',async()=>{let tries=0;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/projects')){tries++;return tries===1?{ok:false,status:500}:ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:true})}return ok({items:[],incomplete:false})}));render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});expect(await screen.findByText(/项目列表暂不可用/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试'}));expect(await screen.findByRole('option',{name:'项目'})).toBeVisible();expect(screen.getByText('项目列表可能不完整。')).toBeVisible()})

it('removes time data if the project directory reports lost access',async()=>{let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const project={project:{tenantId:{value:'t'},localId:'p'},name:'受限项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'受限工时',voided:false};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/projects')?await delayed:{ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})}));render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByText('受限工时');finish({ok:false,status:403});await waitFor(()=>expect(screen.queryByText('受限工时')).not.toBeInTheDocument());expect(screen.getByText(/项目访问权限已变化/)).toBeVisible()})

it('discards late project choices when the personal time request loses access',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?await delayed:{ok:false,status:403});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByRole('alert');finish(ok({items:[{project:{tenantId:{value:'t'},localId:'private'},name:'已撤权项目'}],incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'已撤权项目'})).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'导出工时'})).toBeDisabled()
})
it('does not claim an unqueried filter has no time records',async()=>{
 const ok={ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok));render(PersonalTime,{props:{accessToken:'token',active:true,statusFilterEnabled:true}});await screen.findByText('当前筛选条件下没有工时记录。');await fireEvent.update(screen.getByLabelText('工时状态筛选'),'active');expect(screen.queryByText('当前筛选条件下没有工时记录。')).not.toBeInTheDocument();expect(screen.getByText('筛选条件已修改，当前列表仍是上次查询结果。')).toBeVisible()
})

it('clears project choices when export loses access',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'工时',voided:false};const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects')?await pending:url.includes('/export')?{ok:false,status:403}:{ok:true,json:async()=>({success:true,result:{items:[{project,entry}],incomplete:false}})});vi.stubGlobal('fetch',fetcher);render(PersonalTime,{props:{accessToken:'token',active:true,projectFilterEnabled:true,projectChoicesEnabled:true}});await screen.findByText('工时');await fireEvent.click(screen.getByRole('button',{name:'导出工时'}));await screen.findByRole('alert');finish({ok:true,json:async()=>({success:true,result:{items:[project],incomplete:false}})});await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByRole('option',{name:'项目'})).not.toBeInTheDocument();expect(screen.queryByText('工时')).not.toBeInTheDocument()
})
