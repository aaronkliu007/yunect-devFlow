import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectCustomFields from '../src/components/ProjectCustomFields.vue'
import WorkItemCustomFields from '../src/components/WorkItemCustomFields.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT','UPDATE_WORK_ITEM']}
afterEach(()=>{vi.unstubAllGlobals();vi.restoreAllMocks()})
it('can retry loading project configuration after a temporary failure',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([])))
 render(ProjectCustomFields,{props:{accessToken:'token',selection,active:true}});await screen.findByText('字段配置暂不可用，请重试。');expect(screen.getByRole('button',{name:'新建字段'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试加载'}));await screen.findByText('暂无自定义字段。');expect(screen.getByRole('button',{name:'新建字段'})).toBeEnabled()
})
it('shows paginated field configuration changes and retries a failed history page',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:false,revision:2},change={revision:2,name:'客户编号',enabled:false,actorIssuer:'iss',actorSubject:'alice',occurredAt:'2026-12-13T10:00:00Z'};const fetcher=vi.fn().mockResolvedValueOnce(ok([field])).mockResolvedValueOnce(ok({items:[change],nextBefore:2})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({items:[{...change,revision:1,enabled:true}],nextBefore:null}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCustomFields,{props:{accessToken:'token',selection,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看字段记录 客户编号'}));await screen.findByText(/alice/);expect(screen.getByText(/客户编号 · 停用/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多记录'}));await screen.findByText(/字段记录暂不可用/);await fireEvent.click(screen.getByRole('button',{name:'重试'}));await screen.findByText(/客户编号 · 启用/);expect(fetcher.mock.calls[2]![0]).toBe(fetcher.mock.calls[3]![0])
})
it('creates and disables a project field without deleting its definition',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(field)).mockResolvedValueOnce(ok({...field,enabled:false,revision:2}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCustomFields,{props:{accessToken:'token',selection,active:true}});await screen.findByText('暂无自定义字段。');await fireEvent.click(screen.getByRole('button',{name:'新建字段'}));await fireEvent.update(screen.getByLabelText('字段名称'),'客户编号');await fireEvent.click(screen.getByRole('button',{name:'保存字段'}));await screen.findByText('字段已保存。');await fireEvent.click(screen.getByRole('button',{name:'编辑字段 客户编号'}));await fireEvent.click(screen.getByRole('checkbox',{name:'启用'}));await fireEvent.click(screen.getByRole('button',{name:'保存字段'}));await screen.findByText('停用');expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toEqual({expectedRevision:1,name:'客户编号',enabled:false})
})
it('creates a single choice field with validated options',async()=>{
 const field={id:'f1',name:'来源',type:'SELECT',enabled:true,revision:1,options:['客户','内部']};const fetcher=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(field));vi.stubGlobal('fetch',fetcher)
 render(ProjectCustomFields,{props:{accessToken:'token',selection,active:true}});await screen.findByText('暂无自定义字段。');await fireEvent.click(screen.getByRole('button',{name:'新建字段'}));await fireEvent.update(screen.getByLabelText('字段名称'),'来源');await fireEvent.update(screen.getByLabelText('字段类型'),'SELECT');await fireEvent.update(screen.getByLabelText('字段选项'),'客户\n客户');expect(screen.getByRole('button',{name:'保存字段'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('字段选项'),'客户\n内部');await fireEvent.click(screen.getByRole('button',{name:'保存字段'}));await screen.findByText('字段已保存。');expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({type:'SELECT',options:['客户','内部']})
})
it('preserves a removed selection and allows choosing a current option',async()=>{
 const field={id:'f1',name:'来源',type:'SELECT',enabled:true,revision:2,options:['内部','合作伙伴']};const fetcher=vi.fn().mockResolvedValueOnce(ok([{field,value:'客户',revision:1}])).mockResolvedValueOnce(ok({field,value:'合作伙伴',revision:2}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await screen.findByText('客户');await fireEvent.click(screen.getByRole('button',{name:'编辑字段值 来源'}));expect(screen.getByText('客户（已移除）')).toBeInTheDocument();expect(screen.getByRole('button',{name:'保存字段值'})).toBeDisabled();await fireEvent.update(screen.getByLabelText('字段值 来源'),'合作伙伴');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await screen.findByText('字段值已保存。');expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({fieldRevision:2,expectedRevision:1,value:'合作伙伴'})
})
it('edits a value, shows its history, and protects an unfinished draft',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1},row={field,value:null,revision:0};const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce(ok({field,value:'C-01',revision:1})).mockResolvedValueOnce(ok({items:[{revision:1,oldValue:null,newValue:'C-01',actorIssuer:'iss',actorSubject:'alice',occurredAt:'2026-12-13T10:00:00'}],nextBefore:null}));vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户编号'}));await fireEvent.update(screen.getByLabelText('字段值 客户编号'),'C-01');expect(view.emitted('dirty-change')).toContainEqual([true]);await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));expect(await screen.findByText('字段值已保存。')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({expectedRevision:0,fieldRevision:1,value:'C-01'});await fireEvent.click(screen.getByRole('button',{name:'字段记录 客户编号'}));expect(await screen.findByText(/未填写 → C-01/)).toBeVisible()
})
it('retries an uncertain value with the same request id',async()=>{
 const field={id:'f1',name:'进度说明',type:'TEXT',enabled:true,revision:1},row={field,value:null,revision:0};const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({field,value:'完成',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 进度说明'}));await fireEvent.update(screen.getByLabelText('字段值 进度说明'),'完成');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await screen.findByRole('button',{name:'重试保存'});await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await screen.findByText('字段值已保存。');expect(fetcher.mock.calls[1]![1].body).toBe(fetcher.mock.calls[2]![1].body)
})
it('keeps the draft when a conflicting value is refreshed and saves against the latest revision',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1},row={field,value:'旧值',revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok([{field,value:'其他人修改',revision:2}])).mockResolvedValueOnce(ok({field,value:'我的输入',revision:3}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户编号'}));await fireEvent.update(screen.getByLabelText('字段值 客户编号'),'我的输入');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await fireEvent.click(await screen.findByRole('button',{name:'刷新核对'}));await screen.findByText('已载入最新值，输入已保留，请核对后保存。');expect(screen.getByText('其他人修改')).toBeVisible();expect(screen.getByLabelText('字段值 客户编号')).toHaveValue('我的输入');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await screen.findByText('字段值已保存。');expect(JSON.parse(fetcher.mock.calls[3]![1].body as string)).toMatchObject({expectedRevision:2,value:'我的输入'})
})
it('preserves the draft if refreshing a conflict fails or the field was disabled',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok([{field,value:'旧值',revision:1}])).mockResolvedValueOnce({ok:false,status:409}).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok([{field:{...field,enabled:false,revision:2},value:'新值',revision:2}]));vi.stubGlobal('fetch',fetcher)
 render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户编号'}));await fireEvent.update(screen.getByLabelText('字段值 客户编号'),'我的输入');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await fireEvent.click(await screen.findByRole('button',{name:'刷新核对'}));await screen.findByText('字段值暂不可用，请重试。');expect(screen.getByLabelText('字段值 客户编号')).toHaveValue('我的输入');await fireEvent.click(screen.getByRole('button',{name:'刷新核对'}));await screen.findByText('字段已停用或不可用，请复制输入后取消编辑。');expect(screen.getByLabelText('字段值 客户编号')).toHaveValue('我的输入');expect(screen.getByRole('button',{name:'取消'})).toBeEnabled()
})
it('does not offer editing disabled fields or expose values after revocation',async()=>{
 const row={field:{id:'f1',name:'历史字段',type:'TEXT',enabled:false,revision:2},value:'历史值',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce({ok:false,status:403}));const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await screen.findByText('历史值');expect(screen.queryByRole('button',{name:'编辑字段值 历史字段'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'刷新'}));await waitFor(()=>expect(view.emitted('access-denied')).toContainEqual([403,'']));expect(screen.queryByText('历史值')).not.toBeInTheDocument()
})


it('reports externally changed field values after refresh but not the initial read',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1},initial={field,value:null,revision:0}
 const fetcher=vi.fn().mockResolvedValueOnce(ok([initial])).mockResolvedValueOnce(ok([{field,value:'C-01',revision:1}])).mockResolvedValueOnce(ok([{field,value:'C-01',revision:1}]))
 vi.stubGlobal('fetch',fetcher);const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}})
 await screen.findByText('未填写');expect(view.emitted('changed')).toBeUndefined()
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}));await screen.findByText('C-01');expect(view.emitted('changed')).toEqual([['f1']])
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));expect(view.emitted('changed')).toEqual([['f1']])
})


it('ignores a refresh response after the detail is closed',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1};let finish!:(v:unknown)=>void
 const waiting=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([{field,value:null,revision:0}])).mockReturnValueOnce(waiting))
 const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await screen.findByText('未填写');await fireEvent.click(screen.getByRole('button',{name:'刷新'}));view.unmount();finish(ok([{field,value:'C-01',revision:1}]));await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('changed')).toBeUndefined()
})
