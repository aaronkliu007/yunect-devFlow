import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectReleaseVersions from '../src/components/ProjectReleaseVersions.vue'
afterEach(()=>vi.unstubAllGlobals())
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},active:true}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('creates a planned project version and shows it in the list',async()=>{
 const item={id:'v1',name:'V1.0',plannedDate:'2026-12-31',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(item)).mockResolvedValueOnce(ok({items:[item],nextCursor:null}));vi.stubGlobal('fetch',mock);render(ProjectReleaseVersions,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'V1.0');await fireEvent.update(screen.getByLabelText('计划日期'),'2026-12-31');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));expect(await screen.findByText('V1.0')).toBeVisible();expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({name:'V1.0',plannedDate:'2026-12-31'})
})
it('shows no editing actions to a read-only project member',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'v1',name:'V1.0',status:'PLANNED',revision:1}],nextCursor:null})));render(ProjectReleaseVersions,{props:{...props,selection:{...props.selection,permissions:['VIEW']}}});expect(await screen.findByText('V1.0')).toBeVisible();expect(screen.queryByRole('button',{name:'新建版本'})).not.toBeInTheDocument()
})
it('retains entered version data while clearing project results on access denial',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'old',name:'保密版本',status:'PLANNED',revision:1}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props});await screen.findByText('保密版本');await fireEvent.click(screen.getByRole('button',{name:'新建版本'}));await fireEvent.update(screen.getByLabelText('版本名称'),'我的输入');await fireEvent.click(screen.getByRole('button',{name:'保存版本'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(JSON.stringify(view.emitted('access-denied'))).toContain('我的输入');expect(screen.queryByText('保密版本')).not.toBeInTheDocument()
})
it('retries a version state change with the same request id',async()=>{
 const item={id:'v1',name:'V1.0',plannedDate:null,status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[item],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({...item,status:'RELEASED',revision:2})).mockResolvedValueOnce(ok({items:[{...item,status:'RELEASED',revision:2}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(ProjectReleaseVersions,{props});await fireEvent.click(await screen.findByRole('button',{name:'标记版本已发布 V1.0'}));await fireEvent.click(screen.getByRole('button',{name:'确认'}));await fireEvent.click(await screen.findByRole('button',{name:'重试状态变更'}));expect(await screen.findByText('已发布')).toBeVisible();expect(JSON.parse(mock.mock.calls[1]![1].body as string).requestId).toBe(JSON.parse(mock.mock.calls[2]![1].body as string).requestId)
})

it('shows version requirements and opens a selected requirement',async()=>{
 const version={id:'v1',name:'V1.0',status:'PLANNED',revision:1};const linked={id:'r1',title:'用户登录',version:2};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[linked],nextCursor:null})));const view=render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1.0'}));await fireEvent.click(await screen.findByRole('button',{name:'用户登录'}));expect(view.emitted('open-requirement')?.[0]).toEqual([linked])
})

it('paginates version requirements and clears results when access is revoked',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'r1',title:'私有需求',version:1}],nextCursor:'r1'})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props:{...props,requirementReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));await screen.findByText('私有需求');await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('私有需求')).not.toBeInTheDocument();expect(mock.mock.calls[2]![0]).toContain('after=r1')
})

it('shows linked work items and opens their detail',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const item={id:'w1',title:'接口开发',type:'TASK',status:'TODO'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[item],nextCursor:null})));const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'接口开发'}));expect(view.emitted('open-work-item')?.[0]).toEqual(['w1'])
})

it('clears version work items on access denial while loading another page',async()=>{
 const version={id:'v1',name:'V1',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'w1',title:'受限任务',type:'TASK',status:'TODO'}],nextCursor:'w1'})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(ProjectReleaseVersions,{props:{...props,workItemReferencesEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await screen.findByText('受限任务');await fireEvent.click(screen.getByRole('button',{name:'加载更多'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('受限任务')).not.toBeInTheDocument();expect(mock.mock.calls[2]![0]).toContain('after=w1')
})
