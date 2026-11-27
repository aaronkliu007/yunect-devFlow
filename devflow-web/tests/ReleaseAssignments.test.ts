import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseAssignments from '../src/components/ReleaseAssignments.vue'
afterEach(()=>vi.unstubAllGlobals())
it('assigns an eligible project member to review the current version',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.includes('/members/choices?'))return ok({members:[{issuer:'iss',subject:'alice'}]});if(init?.method==='POST'){const body=JSON.parse(String(init.body));return ok({...body})}return ok({items:[],next:null})}))
 render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'指定评审人'}));await fireEvent.update(screen.getByLabelText('搜索发布评审人'),'alice');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'alice'}));await fireEvent.update(screen.getByLabelText('评审任务说明'),'核对验收');await fireEvent.update(screen.getByLabelText('评审任务依据'),'测试记录 123');await fireEvent.update(screen.getByLabelText('评审期望完成日期'),'2026-12-01');await fireEvent.click(screen.getByRole('button',{name:'分派评审'}));expect(await screen.findByText('评审任务已分派。')).toBeVisible()
})
it('shows version-specific task counts and keeps older pending work separate',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>ok(url.endsWith('/review-summary')?{versionRevision:3,pending:2,approved:1,rejected:1,cancelled:0,unknown:0,oldPending:1}:{items:[],next:null})))
 render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}})
 expect(await screen.findByText('待评审 2')).toBeVisible();expect(screen.getByText('通过 1')).toBeVisible();expect(screen.getByText('其他修订待处理 1')).toBeVisible()
})
it('clears pending task results if summary authorization is revoked',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/review-summary')?{ok:false,status:403}:delayed))
 const view=render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}})
 await vi.waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));finish(ok({items:[{id:'a',sequence:1,versionRevision:3,reviewerSubject:'保密成员',state:'PENDING'}],next:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('保密成员')).not.toBeInTheDocument()
})
