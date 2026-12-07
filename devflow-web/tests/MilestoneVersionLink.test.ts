import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import MilestoneVersionLink from '../src/components/MilestoneVersionLink.vue'
afterEach(()=>vi.unstubAllGlobals())
it('loads the current link and lets a manager associate a version',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok({milestoneId:'m',versionId:null,revision:0})).mockResolvedValueOnce(ok({items:[{id:'v',name:'v1',status:'PLANNED'}],nextCursor:null})).mockResolvedValueOnce(ok({milestoneId:'m',versionId:'v',revision:1}));vi.stubGlobal('fetch',fetcher)
 render(MilestoneVersionLink,{props:{accessToken:'token',tenant:'t',project:'p',milestone:'m',canManage:true}});await screen.findByRole('option',{name:'v1'});await fireEvent.update(screen.getByLabelText('里程碑关联版本'),'v');await fireEvent.click(screen.getByRole('button',{name:'保存关联版本'}));expect(await screen.findByText('版本关联已保存。')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[2]![1]!.body as string)).toMatchObject({versionId:'v',expectedRevision:0})
})
