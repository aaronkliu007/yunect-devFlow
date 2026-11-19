import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementTargetVersion from '../src/components/RequirementTargetVersion.vue'
afterEach(()=>vi.unstubAllGlobals())
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'r1',version:2}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('sets the target from current project versions and records the selected revision',async()=>{
 const version={id:'v1',name:'V1.0',status:'PLANNED',revision:3};const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok(version));vi.stubGlobal('fetch',mock);render(RequirementTargetVersion,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1');await fireEvent.click(screen.getByRole('button',{name:'保存目标版本'}));expect(await screen.findByText('V1.0')).toBeVisible();expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({expectedRequirementRevision:2,expectedLinkRevision:0,targetId:'v1',targetRevision:3})
})
it('prevents viewers from modifying the target version',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({revision:0,targetId:null,targetRevision:null,targetName:null})));render(RequirementTargetVersion,{props:{...props,selection:{...props.selection,permissions:['VIEW']}}});expect(await screen.findByText('未设置')).toBeVisible();expect(screen.queryByRole('button',{name:'设置目标版本'})).not.toBeInTheDocument()
})
it('uses the work item endpoint, revision and update permission',async()=>{
 const version={id:'v1',name:'V1.0',status:'PLANNED',revision:3}
 const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok(version))
 vi.stubGlobal('fetch',mock)
 render(RequirementTargetVersion,{props:{...props,kind:'work-item',selection:{...props.selection,permissions:['VIEW','UPDATE_WORK_ITEM']}}})
 await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled())
 expect(String(mock.mock.calls[0]![0])).toContain('/work-items/r1/target-version')
 await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1');await fireEvent.click(screen.getByRole('button',{name:'保存目标版本'}))
 expect(await screen.findByText('V1.0')).toBeVisible()
 expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({expectedItemRevision:2,expectedLinkRevision:0,targetId:'v1',targetRevision:3})
})
it('keeps the same request id when saving the target times out',async()=>{
 const version={id:'v1',name:'V1.0',status:'PLANNED',revision:3};const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:[version],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok({revision:1,targetId:'v1',targetRevision:3,targetName:'V1.0'})).mockResolvedValueOnce(ok(version));vi.stubGlobal('fetch',mock);render(RequirementTargetVersion,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1');await fireEvent.click(screen.getByRole('button',{name:'保存目标版本'}));await fireEvent.click(await screen.findByRole('button',{name:'重试保存目标版本'}));expect(await screen.findByText('V1.0')).toBeVisible();expect(JSON.parse(mock.mock.calls[2]![1].body as string).requestId).toBe(JSON.parse(mock.mock.calls[3]![1].body as string).requestId)
})
it('reloads the current target after a version conflict is cancelled',async()=>{
 const v1={id:'v1',name:'版本一',status:'PLANNED',revision:1},v2={id:'v2',name:'版本二',status:'PLANNED',revision:1};const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:[v1],nextCursor:null})).mockResolvedValueOnce({ok:false,status:409}).mockResolvedValueOnce(ok({revision:1,targetId:'v2',targetRevision:1,targetName:'版本二'})).mockResolvedValueOnce(ok(v2));vi.stubGlobal('fetch',mock);render(RequirementTargetVersion,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'设置目标版本'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置目标版本'}));await waitFor(()=>expect(screen.getByLabelText('目标版本')).toBeEnabled());await fireEvent.update(screen.getByLabelText('目标版本'),'v1');await fireEvent.click(screen.getByRole('button',{name:'保存目标版本'}));expect(await screen.findByRole('alert')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'取消'}));expect(await screen.findByText('版本二')).toBeVisible()
})
