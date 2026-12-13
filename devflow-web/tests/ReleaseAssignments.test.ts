import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseAssignments from '../src/components/ReleaseAssignments.vue'
afterEach(()=>vi.unstubAllGlobals())
it('shows local member names when choosing and reviewing an assignment',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',issuer='https://devflow.local.invalid';let posted:Record<string,unknown>|null=null
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.includes('/members/choices?'))return ok({members:[{issuer,subject:id,displayName:'林晓'}],incomplete:false})
  if(url.endsWith('/members/local-names'))return ok({[id]:'林晓'})
  if(url.endsWith('/review-summary'))return ok({versionRevision:3,pending:1,approved:0,rejected:0,cancelled:0,unknown:0,oldPending:0})
  if(init?.method==='POST'){posted=JSON.parse(String(init.body));return ok(posted)}
  return ok({items:posted?[{...posted,sequence:1,reviewerIssuer:issuer,reviewerSubject:id,requesterIssuer:issuer,requesterSubject:id,state:'PENDING'}]:[],next:null})
 }))
 render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'指定评审人'}));await fireEvent.update(screen.getByLabelText('搜索发布评审人'),'林晓');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'林晓'}));expect(screen.getByText('评审人：林晓')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'分派评审'}))
 expect(await screen.findByText('林晓 发起',{exact:false})).toBeVisible();expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument();expect(posted).toMatchObject({reviewerIssuer:issuer,reviewerSubject:id})
})
it('clears assignments when name resolution detects revoked access',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:403}:url.endsWith('/review-summary')?ok({versionRevision:3,pending:1,approved:0,rejected:0,cancelled:0,unknown:0,oldPending:0}):ok({items:[{id:'a',sequence:1,versionRevision:3,reviewerIssuer:'https://devflow.local.invalid',reviewerSubject:id,state:'PENDING',instructions:'保密评审依据'}],next:null})))
 const view=render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}})
 await vi.waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(screen.queryByText('保密评审依据')).not.toBeInTheDocument()
})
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

it('finds a later local reviewer for release review',async()=>{
 const first={issuer:'iss',subject:'one',displayName:'小王'},later={issuer:'iss',subject:'two',displayName:'小李'},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const mock=vi.fn(async(url:string)=>url.includes('/members/local-choices')?ok({members:[first,later],nextCursor:null}):url.includes('/members/choices')?ok({members:[first],incomplete:true}):url.endsWith('/review-summary')?ok({versionRevision:3,pending:0,approved:0,rejected:0,cancelled:0,unknown:0,oldPending:0}):ok({items:[],next:null}));vi.stubGlobal('fetch',mock)
 render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'指定评审人'}));await fireEvent.update(screen.getByLabelText('搜索发布评审人'),'小');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'小李'}));expect(screen.getByText('评审人：小李')).toBeVisible()
})

it('hides release reviewer candidates if pagination loses project access',async()=>{
 const first={issuer:'iss',subject:'one',displayName:'小王'},ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const mock=vi.fn(async(url:string)=>url.includes('/members/local-choices')?{ok:false,status:403}:url.includes('/members/choices')?ok({members:[first],incomplete:true}):url.endsWith('/review-summary')?ok({versionRevision:3,pending:0,approved:0,rejected:0,cancelled:0,unknown:0,oldPending:0}):ok({items:[],next:null}));vi.stubGlobal('fetch',mock)
 const view=render(ReleaseAssignments,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']},version:{id:'v',name:'V1',revision:3,status:'PLANNED'},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'指定评审人'}));await fireEvent.update(screen.getByLabelText('搜索发布评审人'),'小');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地评审人'}));await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(screen.queryByText('小王')).not.toBeInTheDocument()
})
