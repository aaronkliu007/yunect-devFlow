import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectCustomFields from '../src/components/ProjectCustomFields.vue'
import WorkItemCustomFields from '../src/components/WorkItemCustomFields.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT','UPDATE_WORK_ITEM']}
afterEach(()=>{vi.unstubAllGlobals();vi.restoreAllMocks()})
it('creates and disables a project field without deleting its definition',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1};const fetcher=vi.fn().mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok(field)).mockResolvedValueOnce(ok({...field,enabled:false,revision:2}));vi.stubGlobal('fetch',fetcher)
 render(ProjectCustomFields,{props:{accessToken:'token',selection,active:true}});await screen.findByText('暂无自定义字段。');await fireEvent.click(screen.getByRole('button',{name:'新建字段'}));await fireEvent.update(screen.getByLabelText('字段名称'),'客户编号');await fireEvent.click(screen.getByRole('button',{name:'保存字段'}));await screen.findByText('字段已保存。');await fireEvent.click(screen.getByRole('button',{name:'编辑字段 客户编号'}));await fireEvent.click(screen.getByRole('checkbox',{name:'启用'}));await fireEvent.click(screen.getByRole('button',{name:'保存字段'}));await screen.findByText('停用');expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toEqual({expectedRevision:1,name:'客户编号',enabled:false})
})
it('edits a value, shows its history, and protects an unfinished draft',async()=>{
 const field={id:'f1',name:'客户编号',type:'TEXT',enabled:true,revision:1},row={field,value:null,revision:0};const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce(ok({field,value:'C-01',revision:1})).mockResolvedValueOnce(ok({items:[{revision:1,oldValue:null,newValue:'C-01',actorIssuer:'iss',actorSubject:'alice',occurredAt:'2026-12-13T10:00:00'}],nextBefore:null}));vi.stubGlobal('fetch',fetcher)
 const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 客户编号'}));await fireEvent.update(screen.getByLabelText('字段值 客户编号'),'C-01');expect(view.emitted('dirty-change')).toContainEqual([true]);await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));expect(await screen.findByText('字段值已保存。')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({expectedRevision:0,fieldRevision:1,value:'C-01'});await fireEvent.click(screen.getByRole('button',{name:'字段记录 客户编号'}));expect(await screen.findByText(/未填写 → C-01/)).toBeVisible()
})
it('retries an uncertain value with the same request id',async()=>{
 const field={id:'f1',name:'进度说明',type:'TEXT',enabled:true,revision:1},row={field,value:null,revision:0};const fetcher=vi.fn().mockResolvedValueOnce(ok([row])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({field,value:'完成',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await fireEvent.click(await screen.findByRole('button',{name:'编辑字段值 进度说明'}));await fireEvent.update(screen.getByLabelText('字段值 进度说明'),'完成');await fireEvent.click(screen.getByRole('button',{name:'保存字段值'}));await screen.findByRole('button',{name:'重试保存'});await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await screen.findByText('字段值已保存。');expect(fetcher.mock.calls[1]![1].body).toBe(fetcher.mock.calls[2]![1].body)
})
it('does not offer editing disabled fields or expose values after revocation',async()=>{
 const row={field:{id:'f1',name:'历史字段',type:'TEXT',enabled:false,revision:2},value:'历史值',revision:1};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok([row])).mockResolvedValueOnce({ok:false,status:403}));const view=render(WorkItemCustomFields,{props:{accessToken:'token',selection,itemId:'i1',canEdit:true}});await screen.findByText('历史值');expect(screen.queryByRole('button',{name:'编辑字段值 历史字段'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'刷新'}));await waitFor(()=>expect(view.emitted('access-denied')).toContainEqual([403,'']));expect(screen.queryByText('历史值')).not.toBeInTheDocument()
})
