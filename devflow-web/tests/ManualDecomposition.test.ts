import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ManualDecomposition from '../src/components/ManualDecomposition.vue'
it('loads further eligible project members for task decomposition without duplicates',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const member=(subject:string)=>({issuer:'local',subject,displayName:subject});const fetcher=vi.fn(async(url:string)=>url.includes('/members/local-choices')?url.includes('after=next')?ok({members:[member('late')],nextCursor:null}):ok({members:[member('first'),member('middle')],nextCursor:'next'}):ok({members:[member('first')],incomplete:true}));vi.stubGlobal('fetch',fetcher)
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 实现接口 选择负责人'}));await screen.findByRole('button',{name:'选择任务负责人 first（local）'});await fireEvent.click(screen.getByRole('button',{name:'加载更多本地成员'}));expect(await screen.findByRole('button',{name:'选择任务负责人 middle（local）'})).toBeVisible();expect(screen.getAllByRole('button',{name:'选择任务负责人 first（local）'})).toHaveLength(1);await fireEvent.click(screen.getByRole('button',{name:'加载更多本地成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 late（local）'}));expect(screen.getByRole('button',{name:'为 实现接口 选择负责人'})).toHaveTextContent('late');expect(fetcher.mock.calls.some(([url])=>url.includes('after=next'))).toBe(true)
})
it('drops old member results and ignores delayed pages after search changes',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve}),ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/local-choices')?delayed:ok({members:[{issuer:'local',subject:'old'}],incomplete:true})))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 接口 选择负责人'}));await screen.findByRole('button',{name:'选择任务负责人 old（local）'});await fireEvent.click(screen.getByRole('button',{name:'加载更多本地成员'}));await fireEvent.update(screen.getByLabelText('搜索任务负责人'),'new');expect(screen.queryByRole('button',{name:'选择任务负责人 old（local）'})).not.toBeInTheDocument();finish(ok({members:[{issuer:'local',subject:'late'}],nextCursor:null}));await waitFor(()=>expect(screen.queryByRole('button',{name:'选择任务负责人 late（local）'})).not.toBeInTheDocument());expect(screen.queryByRole('button',{name:'加载更多本地成员'})).not.toBeInTheDocument()
})
it('clears the picker on access denial during member pagination',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/local-choices')?{ok:false,status:403}:ok({members:[{issuer:'local',subject:'old'}],incomplete:true})));const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 接口 选择负责人'}));await screen.findByRole('button',{name:'选择任务负责人 old（local）'});await fireEvent.click(screen.getByRole('button',{name:'加载更多本地成员'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByRole('button',{name:'选择任务负责人 old（local）'})).not.toBeInTheDocument()
})
it('keeps decomposition editable when a planned date is outside the supported range',async()=>{
 const fetcher=vi.fn(async(_url:string,options:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((task:{id:string})=>({id:task.id,outcome:'LINKED'}))})}));vi.stubGlobal('fetch',fetcher)
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('接口 计划完成'),'0999-01-01');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}))
 expect(screen.getByRole('alert')).toHaveTextContent('日期');expect(fetcher).not.toHaveBeenCalled();expect(screen.getByLabelText('接口 计划完成')).toBeEnabled()
 await fireEvent.update(screen.getByLabelText('接口 计划完成'),'2026-12-15');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('已创建并关联')).toBeVisible()
})
it('does not fill candidate plans with an out-of-range batch date',async()=>{
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口\n测试');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('批量计划完成日期'),'0999-01-01');await fireEvent.click(screen.getByRole('button',{name:'填充未设置的完成日期'}))
 expect(screen.getByRole('alert')).toHaveTextContent('日期');expect(screen.getByLabelText('接口 计划完成')).toHaveValue('');expect(screen.getByLabelText('测试 计划完成')).toHaveValue('')
})

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); sessionStorage.clear() })

it('keeps the original target version snapshot when retrying task creation',async()=>{
 const bodies:any[]=[];let reads=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.endsWith('/target-version')){reads++;return {ok:true,json:async()=>({success:true,result:{revision:3,targetId:'target-v1',targetRevision:2}})}}
  const body=JSON.parse(options!.body as string);bodies.push(body)
  return {ok:true,json:async()=>({success:true,result:body.tasks.map((task:{id:string})=>({id:task.id,outcome:bodies.length===1?'TARGET_PENDING':'LINKED'}))})}
 }))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},inheritTargetEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}))
 expect(await screen.findByText('已关联需求，目标版本待重试核对')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试核对结果'}));expect(await screen.findByText('已创建并关联')).toBeVisible()
 expect(reads).toBe(1);expect(bodies[0].inheritTarget).toEqual({linkRevision:3,targetId:'target-v1',targetRevision:2});expect(bodies[1].inheritTarget).toEqual(bodies[0].inheritTarget);expect(bodies[1].tasks[0].id).toBe(bodies[0].tasks[0].id)
})

it('does not create tasks when the requirement target cannot be read',async()=>{
 const fetcher=vi.fn(async()=>({ok:false,status:503}));vi.stubGlobal('fetch',fetcher)
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},inheritTargetEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}))
 expect(await screen.findByText('暂时无法获取需求目标版本，请重试。')).toBeVisible();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeEnabled();expect(fetcher).toHaveBeenCalledTimes(1)
})

it('shows the selected member name before and after creating tasks without sending presentation data', async () => {
 const subject='123e4567-e89b-42d3-a456-426614174000';let submitted: any
 vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.includes('/members/choices'))return {ok:true,json:async()=>({success:true,result:{members:[{issuer:'https://devflow.local.invalid',subject,displayName:'林晓'}],incomplete:false}})}
  submitted=JSON.parse(options!.body as string);return {ok:true,json:async()=>({success:true,result:submitted.tasks.map((task:{id:string})=>({id:task.id,outcome:'LINKED'}))})}
 }))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}))
 expect(screen.getByRole('button',{name:'为 实现接口 选择负责人'})).toHaveAccessibleDescription('当前负责人：未指定负责人')
 await fireEvent.click(screen.getByRole('button',{name:'为 实现接口 选择负责人'}))
 await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 林晓（https://devflow.local.invalid）'}))
 expect(screen.getByRole('button',{name:'为 实现接口 选择负责人'})).toHaveTextContent('林晓')
 expect(screen.getByRole('button',{name:'为 实现接口 选择负责人'})).toHaveAccessibleDescription('当前负责人：林晓')
 await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByText('已创建并关联')
 expect(screen.queryByRole('button',{name:'重试核对结果'})).toBeNull()
 expect(screen.queryByText(/结果以逐项状态为准/)).toBeNull()
 expect(screen.getByRole('button',{name:'结束并关闭'})).toBeEnabled()
 expect(screen.getByText(/林晓 · 未设开始/)).toBeVisible();expect(screen.queryByText(new RegExp(subject))).not.toBeInTheDocument()
 expect(submitted.tasks[0].planning).toEqual({assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:subject,startDate:null,dueDate:null})
})

it('does not expose an internal UUID when recovering an assignee without a cached name', async () => {
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
 const subject='123e4567-e89b-42d3-a456-426614174000'
 sessionStorage.setItem(`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r'])}`,JSON.stringify({version:1,tasks:[{id:'00000000-0000-4000-8000-000000000011',title:'恢复任务',planning:{assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:subject,startDate:null,dueDate:null}}],results:null,stale:false}))
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:{items:[{version:1}]}})})))
 render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 expect(await screen.findByText(/已指定负责人 · 未设开始/)).toBeVisible()
 expect(screen.queryByText(new RegExp(subject))).not.toBeInTheDocument()
})

it('opens a successfully decomposed task and shows its business number',async()=>{
 let id='';vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(options?.method==='POST'){id=JSON.parse(options.body as string).tasks[0].id;return {ok:true,json:async()=>({success:true,result:[{id,outcome:'LINKED'}]})}}if(url.includes('/public-numbers'))return {ok:true,json:async()=>({success:true,result:{[id]:123}})};throw new Error('unexpected request')}))
 const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},publicNumberEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('TASK-00123')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'打开任务 接口任务'}));expect(view.emitted('open-work-item')?.[0]).toEqual([id])
})

it('does not open a task while any decomposition outcome needs reconciliation',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>({ok:true,json:async()=>({success:true,result:JSON.parse(options!.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'LINK_PENDING'}))})})))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('已创建，关联待重试')).toBeVisible();expect(screen.queryByRole('button',{name:'打开任务 接口任务'})).not.toBeInTheDocument()
})

it.each(['LINKED','LINKED_SOURCE_CHANGED','LINKED_SOURCE_UNVERIFIED'])('opens a confirmed task in a partial result while retaining recovery data: %s',async outcome=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
 const key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r'])}`
 let first=''
 vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>{const tasks=JSON.parse(options!.body as string).tasks;first=tasks[0].id;return {ok:true,json:async()=>({success:true,result:[{id:first,outcome},{id:tasks[1].id,outcome:'LINK_PENDING'}]})}}))
 const view=render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务\n测试任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}))
 const open=await screen.findByRole('button',{name:'打开任务 接口任务'});expect(screen.queryByRole('button',{name:'打开任务 测试任务'})).not.toBeInTheDocument()
 await fireEvent.click(open);expect(view.emitted('open-work-item')?.[0]).toEqual([first]);expect(sessionStorage.getItem(key)).toContain('LINK_PENDING')
})

it('does not leave a partial result when recovery data cannot be stored',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>{const tasks=JSON.parse(options!.body as string).tasks;return {ok:true,json:async()=>({success:true,result:[{id:tasks[0].id,outcome:'LINKED'},{id:tasks[1].id,outcome:'LINK_PENDING'}]})}}))
 const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务\n测试任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}))
 expect(await screen.findByText(/当前会话无法保存重试信息/)).toBeVisible();expect(screen.queryByRole('button',{name:'打开任务 接口任务'})).not.toBeInTheDocument();expect(view.emitted('open-work-item')).toBeUndefined()
})

it('shows a link conflict and lets the user inspect the existing work item',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let taskId='';const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(options?.method==='POST'){taskId=JSON.parse(options.body as string).tasks[0].id;return ok([{id:taskId,outcome:'LINK_CONFLICT'}])}if(url.endsWith('/requirement-link'))return ok({link:{requirementId:'other',requirementVersion:1}});return ok({id:{value:taskId}})});vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(await screen.findByText('关联冲突，请检查现有工作项')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'核对已有任务'}));expect(await screen.findByText('查询时已存在 · 已关联其他需求')).toBeVisible();expect(fetcher.mock.calls.filter(([,options])=>options?.method==='POST')).toHaveLength(1)
})

it('sets missing due dates together without overwriting schedules or partially applying conflicts',async()=>{
 let submitted:any;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(_url:string,options?:RequestInit)=>{submitted=JSON.parse(options!.body as string);return ok(submitted.tasks.map((task:any)=>({id:task.id,outcome:'LINKED'})))}))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口\n前端\n测试');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('接口 计划完成'),'2026-12-12');await fireEvent.update(screen.getByLabelText('测试 计划开始'),'2026-12-20');await fireEvent.update(screen.getByLabelText('批量计划完成日期'),'2026-12-15');await fireEvent.click(screen.getByRole('button',{name:'填充未设置的完成日期'}));expect(screen.getByRole('alert')).toHaveTextContent('不能早于任务的计划开始日期');expect(screen.getByLabelText('前端 计划完成')).toHaveValue('');await fireEvent.update(screen.getByLabelText('批量计划完成日期'),'2026-12-21');await fireEvent.click(screen.getByRole('button',{name:'填充未设置的完成日期'}));expect(screen.getByLabelText('接口 计划完成')).toHaveValue('2026-12-12');expect(screen.getByLabelText('前端 计划完成')).toHaveValue('2026-12-21');expect(screen.getByLabelText('测试 计划完成')).toHaveValue('2026-12-21');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findAllByText('已创建并关联');expect(submitted.tasks.map((task:any)=>task.planning.dueDate)).toEqual(['2026-12-12','2026-12-21','2026-12-21'])
})

it('assigns only unassigned tasks together and submits their selected owners',async()=>{
 let submitted:{tasks:{title:string;planning:{assigneeIssuer:string|null;assigneeSubject:string|null}}[]}|undefined
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url.includes('/members/choices'))return ok({members:[{issuer:'local',subject:'alice',displayName:'小林'},{issuer:'local',subject:'bob',displayName:'小陈'}],incomplete:false});submitted=JSON.parse(options!.body as string);return ok(submitted!.tasks.map((item:any)=>({id:item.id,outcome:'LINKED'})))}))
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口\n前端\n测试');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 接口 选择负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 小林（local）'}));await fireEvent.click(screen.getByRole('button',{name:'为未指定任务选择负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 小陈（local）'}));expect(screen.getByRole('button',{name:'为 接口 选择负责人'})).toHaveTextContent('小林');expect(screen.getByRole('button',{name:'为 前端 选择负责人'})).toHaveTextContent('小陈');expect(screen.getByRole('button',{name:'为 测试 选择负责人'})).toHaveTextContent('小陈');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findAllByText('已创建并关联');expect(submitted?.tasks.map(item=>[item.title,item.planning.assigneeSubject])).toEqual([['接口','alice'],['前端','bob'],['测试','bob']])
})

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
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;const calls:string[]=[];let submissions=0;vi.stubGlobal('fetch',vi.fn(async(path:string,options?:RequestInit)=>{if(path.includes('/members/choices'))return {ok:true,json:async()=>({success:true,result:{members:[{issuer:'issuer',subject:'bob'}],incomplete:false}})};if(path.endsWith('/my-permissions'))return {ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']})};if(path.includes('/versions/page'))return {ok:true,json:async()=>({success:true,result:{items:[{version:2}]}})};calls.push(options?.body as string);if(++submissions===1)throw new Error('offline');return {ok:true,json:async()=>({success:true,result:JSON.parse(options!.body as string).tasks.map((t:{id:string})=>({id:t.id,outcome:'LINKED'}))})}}));const props={accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'},planningEnabled:true};const view=render(ManualDecomposition,{props});await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 实现接口 选择负责人'}));await fireEvent.update(screen.getByLabelText('搜索任务负责人'),'bob');await fireEvent.click(screen.getByRole('button',{name:'搜索任务负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择任务负责人 bob（issuer）'}));await fireEvent.update(screen.getByLabelText('实现接口 计划开始'),'2026-12-01');await fireEvent.update(screen.getByLabelText('实现接口 计划完成'),'2026-12-05');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByRole('alert');view.unmount();render(ManualDecomposition,{props});await fireEvent.click(await screen.findByRole('button',{name:'重试核对结果'}));await screen.findByText('已创建并关联');expect(calls[1]).toBe(calls[0]);expect(JSON.parse(calls[0]!).tasks[0].planning).toEqual({assigneeIssuer:'issuer',assigneeSubject:'bob',startDate:'2026-12-01',dueDate:'2026-12-05'})
})
it('rejects an inverted initial task schedule before any write',async()=>{
 const fetcher=vi.fn();vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'开发');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('开发 计划开始'),'2026-12-10');await fireEvent.update(screen.getByLabelText('开发 计划完成'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));expect(screen.getByRole('alert')).toHaveTextContent('计划完成日期不能早于开始日期');expect(fetcher).not.toHaveBeenCalled()
})
it('keeps the task stable while its assignee picker is open',async()=>{
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 任务 选择负责人'}));expect(screen.getByRole('button',{name:'编辑任务 任务'})).toBeDisabled();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'不指定'}));expect(screen.queryByLabelText('搜索任务负责人')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeEnabled()
})

it('loads members on opening and ignores an older response after a new search',async()=>{
 let finish!:(value:unknown)=>void;const first=new Promise(resolve=>{finish=resolve})
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(url:string)=>url.endsWith('query=')?first:ok({members:[{issuer:'local',subject:'new',displayName:'新成员'}],incomplete:false}));vi.stubGlobal('fetch',fetcher)
 render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 接口 选择负责人'}))
 expect(screen.getByText('正在加载成员…')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索任务负责人'),'new');await fireEvent.click(screen.getByRole('button',{name:'搜索任务负责人'}))
 expect(await screen.findByRole('button',{name:'选择任务负责人 新成员（local）'})).toBeVisible();finish(ok({members:[{issuer:'local',subject:'old',displayName:'旧成员'}],incomplete:false}))
 await waitFor(()=>expect(screen.queryByRole('button',{name:'选择任务负责人 旧成员（local）'})).not.toBeInTheDocument());expect(screen.getByRole('button',{name:'选择任务负责人 新成员（local）'})).toBeVisible()
})

it('allows cancelling an in-flight member lookup without losing the draft',async()=>{
 let finish!:(value:unknown)=>void;vi.stubGlobal('fetch',vi.fn(()=>new Promise(resolve=>{finish=resolve})))
 const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}})
 await fireEvent.update(screen.getByLabelText('候选任务'),'保留任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 保留任务 选择负责人'}));await fireEvent.click(screen.getByRole('button',{name:'取消'}))
 finish({ok:false,status:403});await waitFor(()=>expect(screen.getByText('保留任务')).toBeVisible());expect(view.emitted('access-denied')).toBeUndefined();expect(screen.getByRole('button',{name:'确认创建任务'})).toBeEnabled()
})

it('clears stale member choices and preserves the draft when project access is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'issuer',subject:'bob'}],incomplete:false})).mockResolvedValueOnce({ok:false,status:403}));const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'},planningEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'我的草稿');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'为 我的草稿 选择负责人'}));expect(await screen.findByRole('button',{name:'选择任务负责人 bob（issuer）'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'搜索任务负责人'}));await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(screen.queryByRole('button',{name:'选择任务负责人 bob（issuer）'})).not.toBeInTheDocument();expect(view.emitted('access-denied')?.[0]).toEqual([403,expect.stringContaining('我的草稿')])
})

it('checks existing task and source links without writing after a requirement version conflict',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let id='';const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(options?.method==='POST'){id=JSON.parse(options.body as string).tasks[0].id;return {ok:false,status:409}}if(url.endsWith('/requirement-link'))return ok({link:{requirementId:'r',requirementVersion:1}});if(url.endsWith(`/work-items/${id}`))return ok({id:{value:id},title:'当前任务标题',status:'TODO',version:2});throw new Error('unexpected')});vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口任务');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByText(/需求版本已变化/);await fireEvent.click(screen.getByRole('button',{name:'核对已有任务'}));expect(await screen.findByText('查询时已存在 · 关联当前需求第 1 版')).toBeVisible();expect(fetcher.mock.calls.filter(([,options])=>options?.method==='POST')).toHaveLength(1)
})

it('keeps an unavailable task unknown and clears checked data when access is revoked',async()=>{
 let call=0;const fetcher=vi.fn(async(_url:string,options?:RequestInit)=>{if(options?.method==='POST')return {ok:false,status:409};if(++call===1)return {ok:false,status:400};return {ok:false,status:403}});vi.stubGlobal('fetch',fetcher);const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r',version:1,title:'需求'}}});await fireEvent.update(screen.getByLabelText('候选任务'),'任务一\n任务二');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByText(/需求版本已变化/);await fireEvent.click(screen.getByRole('button',{name:'核对已有任务'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403,expect.stringContaining('任务一')]));expect(screen.queryByText('暂无法核实，请稍后重试')).not.toBeInTheDocument();expect(screen.queryByText('任务一')).not.toBeInTheDocument()
})

it('restores the same task IDs after a refresh and safely retries', async () => {
  const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
  let attempts=0;const fetchMock=vi.fn(async (url:string, options?:RequestInit)=>{if(url.endsWith('/my-permissions'))return {ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']})};if(url.includes('/versions/page'))return {ok:true,json:async()=>({success:true,result:{items:[{version:2}]}})};if(++attempts===1)throw new Error('offline');return {ok:true,status:200,json:async()=>({success:true,result:JSON.parse(options!.body as string).tasks.map((item:{id:string})=>({id:item.id,outcome:'LINKED'}))})}})
  vi.stubGlobal('fetch',fetchMock)
  const props={accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}
  const view=render(ManualDecomposition,{props});await fireEvent.update(screen.getByLabelText('候选任务'),'实现接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await screen.findByRole('alert');const original=fetchMock.mock.calls[0]![1]!.body;view.unmount()
  render(ManualDecomposition,{props});expect(await screen.findByText('实现接口')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试核对结果'}));await screen.findByText('已创建并关联');expect(fetchMock.mock.calls.filter(call=>call[1]?.method==='POST')[1]![1]!.body).toEqual(original)
})

it('does not restore another identity or retry against a newer requirement', async () => {
  const alice=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,bob=`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`
  vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST')throw new Error('offline');return {ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:{items:[{version:3}]}})}}))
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

it('does not reveal a saved decomposition until current access is verified',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;sessionStorage.setItem(key,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000011',title:'保密任务'}],results:null,stale:false}));let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>pending));const view=render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});expect(screen.queryByText('保密任务')).not.toBeInTheDocument();finish({ok:false,status:403});await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(screen.queryByText('保密任务')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('restores a decomposition for a locally authenticated account after permission checks',async()=>{
 const token='a'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}));sessionStorage.setItem(`devflow:manual-tasks:${JSON.stringify([issuer,subject,'t','p','r1'])}`,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000012',title:'本地账号任务'}],results:null,stale:false}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:{items:[{version:2}]}})})));render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});expect(await screen.findByText('本地账号任务')).toBeVisible()
})

it('keeps a saved decomposition hidden on permission lookup failure and restores after retry',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;sessionStorage.setItem(key,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000012',title:'保留任务'}],results:null,stale:false}));let attempts=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions')){if(++attempts===1)throw new Error('offline');return {ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']})}}return {ok:true,json:async()=>({success:true,result:{items:[{version:2}]}})}}));render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});expect(await screen.findByText(/暂时无法核对权限/)).toBeVisible();expect(screen.queryByText('保留任务')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'重新核对'}));expect(await screen.findByText('保留任务')).toBeVisible();expect(screen.getByRole('button',{name:'重试核对结果'})).toBeEnabled()
})
it('ignores late permission checks when the account changes',async()=>{
 const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;sessionStorage.setItem(key,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000013',title:'甲的分解'}],results:null,stale:false}));let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(()=>pending));const view=render(ManualDecomposition,{props:{accessToken:token('alice'),tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});await view.rerender({accessToken:token('bob')});finish({ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']})});await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('甲的分解')).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()
})
it('blocks retry if the server requirement version changed since the draft was saved',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;sessionStorage.setItem(key,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000014',title:'旧版任务'}],results:null,stale:false}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:{items:[{version:3}]}})})));render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});expect(await screen.findByText('旧版任务')).toBeVisible();expect(screen.getByRole('button',{name:'重试核对结果'})).toBeDisabled();expect(screen.getByRole('alert')).toHaveTextContent('需求版本已变化')
})

it('does not disclose a pending decomposition if update permission was revoked',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;sessionStorage.setItem(key,JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000015',title:'无权修改的分解'}],results:null,stale:false}));const fetcher=vi.fn(async()=>({ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM']})}));vi.stubGlobal('fetch',fetcher);const view=render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(screen.queryByText('无权修改的分解')).not.toBeInTheDocument();expect(fetcher).toHaveBeenCalledTimes(1);expect(sessionStorage.getItem(key)).not.toBeNull()
})

it('allows leaving a pending recovery without deleting it or applying a late response',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`,saved=JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000016',title:'稍后处理的任务'}],results:null,stale:false});sessionStorage.setItem(key,saved);let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn(()=>pending);vi.stubGlobal('fetch',fetcher);const view=render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'}}});await fireEvent.click(screen.getByRole('button',{name:'稍后核对'}));expect(view.emitted('close')).toHaveLength(1);expect(sessionStorage.getItem(key)).toBe(saved);finish({ok:true,json:async()=>({success:true,result:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']})});await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(fetcher).toHaveBeenCalledTimes(1);expect(screen.queryByText('稍后处理的任务')).not.toBeInTheDocument()
})

it('sets individual task priorities before decomposition and retries the same values',async()=>{
 const calls:string[]=[];let submissions=0;vi.stubGlobal('fetch',vi.fn(async(_url:string,options:RequestInit)=>{calls.push(options.body as string);if(++submissions===1)throw new Error('offline');return {ok:true,json:async()=>({success:true,result:JSON.parse(options.body as string).tasks.map((t:{id:string})=>({id:t.id,outcome:'LINKED'}))})}}));render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'},planningEnabled:true,priorityEnabled:true}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口\n测试');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await fireEvent.update(screen.getByLabelText('接口 优先级'),'URGENT');await fireEvent.update(screen.getByLabelText('测试 优先级'),'LOW');await fireEvent.click(screen.getByRole('button',{name:'确认创建任务'}));await fireEvent.click(await screen.findByRole('button',{name:'重试核对结果'}));await screen.findAllByText('已创建并关联');expect(calls[1]).toBe(calls[0]);expect(JSON.parse(calls[0]!).tasks.map((item:{planning:{priority:string}})=>item.planning.priority)).toEqual(['URGENT','LOW'])
})

it('retains priority in a recovered batch and prevents replay when support is unavailable',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,key=`devflow:manual-tasks:${JSON.stringify(['issuer','alice','t','p','r1'])}`;const saved=JSON.stringify({version:2,tasks:[{id:'00000000-0000-4000-8000-000000000017',title:'重要任务',planning:{assigneeIssuer:null,assigneeSubject:null,startDate:null,dueDate:null,priority:'HIGH'}}],results:null,stale:false});sessionStorage.setItem(key,saved);const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/my-permissions')?['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']:{items:[{version:2}]}})}));vi.stubGlobal('fetch',fetcher);render(ManualDecomposition,{props:{accessToken:token,tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'},planningEnabled:true,priorityEnabled:false}});await screen.findByText('重要任务');expect(screen.getByText(/高 · 未指定负责人/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试核对结果'}));expect(screen.getByRole('alert')).toHaveTextContent('当前服务不支持恢复任务优先级');expect(fetcher).toHaveBeenCalledTimes(2);expect(sessionStorage.getItem(key)).toBe(saved)
})

it('defaults existing preview rows to normal when the priority capability becomes available',async()=>{
 const view=render(ManualDecomposition,{props:{accessToken:'token',tenant:'t',project:'p',requirement:{id:'r1',version:2,title:'需求'},planningEnabled:true,priorityEnabled:false}});await fireEvent.update(screen.getByLabelText('候选任务'),'接口');await fireEvent.click(screen.getByRole('button',{name:'预览候选任务'}));await view.rerender({priorityEnabled:true});expect(screen.getByLabelText('接口 优先级')).toHaveValue('NORMAL')
})
