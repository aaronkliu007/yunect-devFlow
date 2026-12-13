import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseReviews from '../src/components/ReleaseReviews.vue'
afterEach(()=>vi.unstubAllGlobals())
it('records an authorized release decision and shows its evidence',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const calls=vi.fn().mockResolvedValueOnce(ok({items:[],next:null})).mockImplementationOnce(async (_url:string,init:RequestInit)=>ok({...JSON.parse(String(init.body)),versionId:'v1',sequence:1,actorSubject:'alice',createdAt:'2026-11-23T00:00:00Z'})).mockResolvedValueOnce(ok({items:[{sequence:1,versionRevision:3,outcome:'APPROVED',rationale:'检查完成',evidence:'测试单 123',actorSubject:'alice',createdAt:'2026-11-23T00:00:00Z'}],next:null}));vi.stubGlobal('fetch',calls)
 render(ReleaseReviews,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v1',name:'V1',revision:3,status:'PLANNED'},active:true}})
 expect(await screen.findByText('暂无版本评审结论。')).toBeVisible();expect(screen.getByText('V1 · 版本评审结论')).toBeVisible()
 await fireEvent.click(await screen.findByRole('button',{name:'记录评审结论'}));await fireEvent.update(screen.getByLabelText('评审说明'),'检查完成');await fireEvent.update(screen.getByLabelText('评审依据'),'测试单 123');await fireEvent.click(screen.getByRole('button',{name:'保存评审'}));expect(await screen.findByText('检查完成')).toBeVisible();expect(screen.getByText('测试单 123')).toBeVisible();await waitFor(()=>expect(JSON.parse(calls.mock.calls[1]![1].body).versionRevision).toBe(3))
})
