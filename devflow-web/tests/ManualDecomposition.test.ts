import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ManualDecomposition from '../src/components/ManualDecomposition.vue'

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); sessionStorage.clear() })

it('edits, removes and adds preview tasks without losing the other task schedule',async()=>{
 const fetcher=vi.fn(async(_path:string,options:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'LINKED'}))})}));vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口\n测试');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('接口 计划完成'),'2026-12-05');await fireEvent.click(screen.getByRole('button',{name:'编辑任务 接口'}));expect(screen.getByLabelText('编辑候选任务标题')).toHaveFocus();await fireEvent.update(screen.getByLabelText('编辑候选任务标题'),'接口开发');expect(screen.getByRole('button',{name:'确认创建任务'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'保存任务标题'}));expect(screen.getByLabelText('接口开发 计划完成')).toHaveValue('2026-12-05');await fireEvent.click(screen.getByRole('button',{name:'移除任务 测试'}));await fireEvent.click(screen.getByRole('button',{name:'添加候选任务'}));expect(screen.getByLabelText('新增候选任务标题')).toHaveFocus();await fireEvent.update(screen.getByLabelText('新增候选任务标题'),'回归测试');await fireEvent.click(screen.getByRole('button',{name:'确认添加任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findAllByText('已创建并关联');const body=JSON.parse(fetcher.mock.calls[0]![1].body as string);expect(body.tasks.map((item:{title:string})=>item.title)).toEqual(['接口开发','回归测试']);expect(body.tasks[0].planning.dueDate).toBe('2026-12-05')
})
it('keeps the original task when an invalid title is cancelled',async()=>{
 const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'原任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'编辑任务 原任务'}));await fireEvent.update(screen.getByLabelText('编辑候选任务标题'),'   ');await fireEvent.click(screen.getByRole('button',{name:'保存任务标题'}));expect(screen.getByRole('alert')).toHaveTextContent('单行任务标题');expect(fetcher).not.toHaveBeenCalled();await fireEvent.click(screen.getByRole('button',{name:'取消编辑'}));expect(screen.getByText('原任务')).toBeVisible();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeEnabled()
})

it('warns that an unavailable assignee may still have an existing task',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(_path:string,options:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'ASSIGNEE_UNAVAILABLE'}))})})));render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('负责人当前不可用，请先核对任务是否已创建')).toBeVisible();expect(screen.getByRole('button',{name:'重试核对结果'})).toBeEnabled()
})

it('explains a creation conflict without presenting it as an uncertain result',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(_path:string,options:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'CREATE_CONFLICT'}))})})));render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'冲突任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('任务编号或创建内容冲突，请核对现有工作项')).toBeVisible();expect(screen.queryByText('创建未确认，请检查后重试')).not.toBeInTheDocument()
})
it('explains when the selected assignee or task data is rejected',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(_path:string,options:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'CREATE_REJECTED'}))})})));render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('任务信息不符合要求，请核对后重新分解')).toBeVisible()
})

it('preserves the selected assignee and dates in a retried task request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const calls:string[]=[];let submissions=0;vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.includes('/members/choices'))return {ok:true,json:async()=>({success:true,result:{members:[{issuer:'issuer',subject:'bob'}],incomplete:false}})};calls.push(options?.body as string);if(++submissions===1)throw new Error('offline');return {ok:true,json:async()=>({success:true,result:JSON.parse(options!.body as string).tasks.map((t:{id:string})=>({id:t.id,outcome:'LINKED'}))})}}));const props={accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'},planningEnabled:true};const view=render(ManualDecomposition,{props});await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 实现接口 选择负责人'}));await fireEvent.update(screen.getByLabelText('搜索任务负责人'),'bob');await fireEvent.click(screen.getByRole('button',{name:'搜索任务负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 bob（issuer）'}));await fireEvent.update(screen.getByLabelText('实现接口 计划开始'),'2026-12-01');await fireEvent.update(screen.getByLabelText('实现接口 计划完成'),'2026-12-05');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByRole('alert');view.unmount();render(ManualDecomposition,{props});await fireEvent.click(screen.getByRole('button',{name:'重试核对结果'}));await screen.findByText('已创建并关联');expect(calls[1]).toBe(calls[0]);expect(JSON.parse(calls[0]!).tasks[0].planning).toEqual({assigneeIssuer:'issuer',assigneeSubject:'bob',startDate:'2026-12-01',dueDate:'2026-12-05'})
})
it('rejects an inverted initial task schedule before any write',async()=>{
 const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'开发');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('开发 计划开始'),'2026-12-10');await fireEvent.update(screen.getByLabelText('开发 计划完成'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(screen.getByRole('alert')).toHaveTextContent('计划完成日期不能早于开始日期');expect(fetcher).not.toHaveBeenCalled()
})
it('keeps the task stable while its assignee picker is open',async()=>{
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 任务 选择负责人'}));expect(screen.getByRole('button',{name:'编辑任务 任务'})).toBeDisabled();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'不指定'}));expect(screen.queryByLabelText('搜索任务负责人')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeEnabled()
})

it('restores the same task IDs after a refresh and safely retries', async () => {
  const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
  const fetchMock=vi.fn().mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (_url, options)=>({ok:true,status:200,json:async()=>({success:true,result:JSON.parse(options.body).tasks.map((item:{id:string})=>({id:item.id,outcome:'LINKED'}))})}))
  vi.stubGlobal('fetch',fetchMock)
  const props={accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}
  const view=render(ManualDecomposition,{props});await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByRole('alert');const original=fetchMock.mock.calls[0]![1].body;view.unmount()
  render(ManualDecomposition,{props});expect(await screen.findByText('实现接口')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试核对结果'}));await screen.findByText('已创建并关联');expect(fetchMock.mock.calls[1]![1].body).toEqual(original)
})

it('does not restore another identity or retry against a newer requirement', async () => {
  const alice=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,bob=`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`
  vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')))
  const props={accessToken:alice,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}
  const view=render(ManualDecomposition,{props});await fireEvent.update(screen.getByLabelText('候选任务'),'保密草稿');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByRole('alert');view.unmount()
  const other=render(ManualDecomposition,{props:{...props,accessToken:bob}});expect(screen.queryByText('保密草稿')).not.toBeInTheDocument();other.unmount()
  const otherProject=render(ManualDecomposition,{props:{...props,project:'other'}});expect(screen.queryByText('保密草稿')).not.toBeInTheDocument();otherProject.unmount()
  render(ManualDecomposition,{props:{...props,requirement:{...props.requirement,version:3}}});expect(await screen.findByText('保密草稿')).toBeVisible();expect(screen.getByRole('button',{name:'重试核对结果'})).toBeDisabled();expect(screen.getByRole('alert')).toHaveTextContent('需求版本已变化')
})

it('ignores a late result after switching identity',async()=>{
  const alice=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,bob=`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`;let finish!:(value:unknown)=>void
  vi.stubGlobal('fetch',vi.fn().mockImplementation(()=>new Promise(resolve=>{finish=resolve})))
  const props={accessToken:alice,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}};const view=render(ManualDecomposition,{props})
  await fireEvent.update(screen.getByLabelText('候选任务'),'甲的任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await view.rerender({accessToken:bob});finish({ok:true,status:200,json:async()=>({success:true,result:[]})});await waitFor(()=>expect(screen.getByLabelText('候选任务')).toHaveValue(''));expect(screen.queryByText('甲的任务')).not.toBeInTheDocument();expect(view.emitted()['tasks-may-have-changed']).toBeFalsy()
})

it('warns when session storage is unavailable',async()=>{
  const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('denied')});vi.stubGlobal('fetch',vi.fn().mockRejectedValue(new Error('offline')))
  render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('当前会话无法保存重试信息，请在刷新前复制草稿并核对结果。')).toBeVisible();vi.restoreAllMocks()
})

it('previews manual candidates and retries an uncertain request with the same task identifiers', async () => {
  const fetchMock = vi.fn().mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: body.tasks.map(item => ({ id: item.id, outcome: 'LINKED' })) }) }
  })
  vi.stubGlobal('fetch', fetchMock)
  const view = render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '实现接口\n补充测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  expect(screen.getByText('实现接口')).toBeVisible()
  expect(fetchMock).not.toHaveBeenCalled()
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(view.emitted()['tasks-may-have-changed']?.[0]).toEqual([{ tenant: 't', project: 'p' }])
  const first = JSON.parse(fetchMock.mock.calls[0]?.[1].body as string)
  await fireEvent.click(screen.getByRole('button', { name: '重试核对结果' }))
  await waitFor(() => expect(screen.getAllByText('已创建并关联')).toHaveLength(2))
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toEqual(first)
})

it('shows partial results without discarding task identifiers when linking fails', async () => {
  vi.stubGlobal('fetch', vi.fn().mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: [
      { id: body.tasks[0]?.id, outcome: 'LINKED' }, { id: body.tasks[1]?.id, outcome: 'LINK_PENDING' },
    ] }) }
  }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口\n测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByText('已创建并关联')).toBeVisible()
  expect(screen.getByText('已创建，关联待重试')).toBeVisible()
  expect((screen.getByLabelText('分解草稿备份') as HTMLTextAreaElement).value).toContain('LINK_PENDING')
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeEnabled()
})

it('keeps candidates and requires the latest requirement when the source version changes', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 409 }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口开发')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('需求版本已变化')
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeDisabled()
  expect((screen.getByLabelText('分解草稿备份') as HTMLTextAreaElement).value).toContain('接口开发')
})

it('reports a requirement change during processing and does not claim the whole batch succeeded', async () => {
  vi.stubGlobal('fetch', vi.fn().mockImplementationOnce(async (_url, options) => {
    const body = JSON.parse(options.body as string) as { tasks: { id: string }[] }
    return { ok: true, status: 200, json: async () => ({ success: true, result: [
      { id: body.tasks[0]?.id, outcome: 'LINKED_SOURCE_CHANGED' }, { id: body.tasks[1]?.id, outcome: 'SOURCE_CHANGED' },
    ] }) }
  }))
  render(ManualDecomposition, { props: { accessToken: 'token', tenant: 't', project: 'p', requirement: { id: 'r1', version: 2, title: '身份核验' } } })
  await fireEvent.update(screen.getByLabelText('候选任务'), '接口\n测试')
  await fireEvent.click(screen.getByRole('button', { name: '预览候选任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '确认创建任务' }))
  expect(await screen.findByText('已创建并关联，但需求版本已变化')).toBeVisible()
  expect(screen.getByText('本次未处理：需求版本已变化，请核对已有任务')).toBeVisible()
  expect(screen.getByRole('button', { name: '重试核对结果' })).toBeDisabled()
})
