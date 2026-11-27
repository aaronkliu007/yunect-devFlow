import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementBulkTarget from '../src/components/RequirementBulkTarget.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('changes a selected requirement iteration using current revisions',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{id:'it',name:'迭代一',status:'ACTIVE',revision:2}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{version:3}]})).mockResolvedValueOnce(ok({revision:1,targetId:null})).mockResolvedValueOnce(ok({revision:2}));vi.stubGlobal('fetch',fetcher)
 render(RequirementBulkTarget,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'需求一'}],iterationEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'加载迭代'}));await screen.findByRole('option',{name:'迭代一'});await fireEvent.update(screen.getByLabelText('需求批量目标'),'it');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[3]![1].body as string)).toMatchObject({expectedRequirementRevision:3,expectedLinkRevision:1,targetId:'it',targetRevision:2})
})
it('moves an in-progress requirement to ready for acceptance without recording an acceptance decision',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[{version:3}]})).mockResolvedValueOnce(ok({revision:2,status:'IN_PROGRESS'})).mockResolvedValueOnce(ok({revision:3,status:'READY_FOR_ACCEPTANCE'}));vi.stubGlobal('fetch',fetcher)
 render(RequirementBulkTarget,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'需求一'}],lifecycleEnabled:true}});await fireEvent.update(screen.getByLabelText('需求批量操作'),'STATUS');await fireEvent.update(screen.getByLabelText('需求批量状态'),'READY_FOR_ACCEPTANCE');await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toMatchObject({expectedRequirementVersion:3,expectedRevision:2,target:'READY_FOR_ACCEPTANCE'})
})
it('assigns an eligible acceptance owner using current requirement and owner revisions',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'corp',subject:'alice'}],incomplete:false})).mockResolvedValueOnce(ok({items:[{version:3}]})).mockResolvedValueOnce(ok({revision:2,issuer:null,subject:null})).mockResolvedValueOnce(ok({revision:3}));vi.stubGlobal('fetch',fetcher)
 render(RequirementBulkTarget,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'需求一'}],acceptanceOwnerEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'查找验收成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择验收成员 alice'}));await fireEvent.click(screen.getByRole('button',{name:'应用到已选 1 项'}));expect(await screen.findByText(/已更新/)).toBeVisible();expect(String(fetcher.mock.calls[0]![0])).toContain('purpose=requirement-acceptance');expect(JSON.parse(fetcher.mock.calls[3]![1].body as string)).toMatchObject({expectedRequirementVersion:3,expectedRevision:2,issuer:'corp',subject:'alice'})
})
