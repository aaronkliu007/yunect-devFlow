import {afterEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import PersonalReleaseReviews from '../src/components/PersonalReleaseReviews.vue'

afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const row={project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目甲'},assignment:{id:'a',versionId:'v',versionName:'V1',versionRevision:2,outcome:'REJECTED',rationale:'请补充测试证据',reviewerSubject:'tester',resolvedAt:'2026-12-12T01:00:00Z'}}
it('lets the requester mark release feedback handled and reopen it',async()=>{
 const entry={...row,disposition:{assignmentId:'a',revision:0,handled:false}};const sent:Record<string,unknown>[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/disposition')){const body=JSON.parse(String(init?.body));sent.push(body);return ok({assignmentId:'a',revision:Number(body.expectedRevision)+1,handled:body.handled})}return url.endsWith('/requested-results')?ok({items:[entry],incomplete:false}):ok({items:[],incomplete:false})}))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));await fireEvent.click(await screen.findByRole('button',{name:'标记已处理 V1'}));await screen.findByText('已标记为处理完成。');expect(screen.queryByRole('button',{name:'标记已处理 V1'})).toBeNull();await fireEvent.update(screen.getByLabelText('发布评审处理状态'),'handled');await fireEvent.click(screen.getByRole('button',{name:'重新打开 V1'}));await screen.findByText('已重新打开。');expect(sent).toHaveLength(2);expect(sent[0]).toMatchObject({expectedRevision:0,handled:true});expect(sent[1]).toMatchObject({expectedRevision:1,handled:false})
})
it('retries an uncertain release follow-up with the same request and blocks navigation',async()=>{
 const entry={...row,disposition:{assignmentId:'a',revision:0,handled:false}};const sent:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/disposition')){sent.push(String(init?.body));if(sent.length===1)throw Error('network');return ok({assignmentId:'a',revision:1,handled:true})}return url.endsWith('/requested-results')?ok({items:[entry],incomplete:false}):ok({items:[],incomplete:false})}))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));await fireEvent.click(await screen.findByRole('button',{name:'标记已处理 V1'}));await screen.findByText(/处理结果尚未确认/);expect(screen.getByRole('button',{name:'待我评审'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试'}));await waitFor(()=>expect(sent).toHaveLength(2));expect(sent[1]).toBe(sent[0]);expect(await screen.findByText('已标记为处理完成。')).toBeVisible()
})
it('removes release feedback from a project when handling access is revoked',async()=>{
 const entry={...row,disposition:{assignmentId:'a',revision:0,handled:false}}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/disposition')?{ok:false,status:403,json:async()=>({})}:url.endsWith('/requested-results')?ok({items:[entry],incomplete:false}):ok({items:[],incomplete:false})))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));await fireEvent.click(await screen.findByRole('button',{name:'标记已处理 V1'}));expect(await screen.findByText(/部分项目或评审结果未获取/)).toBeVisible();expect(screen.queryByText('请补充测试证据')).toBeNull()
})
it('refreshes release feedback after a concurrent handling conflict',async()=>{
 const entry={...row,disposition:{assignmentId:'a',revision:0,handled:false}};let loads=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/disposition'))return {ok:false,status:409,json:async()=>({})};if(url.endsWith('/requested-results')){loads++;return ok({items:[loads===1?entry:{...entry,disposition:{assignmentId:'a',revision:1,handled:true}}],incomplete:false})}return ok({items:[],incomplete:false})}))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));await fireEvent.click(await screen.findByRole('button',{name:'标记已处理 V1'}));expect(await screen.findByText('状态已变化，请核对后重试。')).toBeVisible();await fireEvent.update(screen.getByLabelText('发布评审处理状态'),'handled');expect(await screen.findByRole('button',{name:'重新打开 V1'})).toBeVisible();expect(loads).toBe(2)
})
it('shows requested release review results and filters them by project or version',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requested-results')?ok({items:[row],incomplete:false}):ok({items:[],incomplete:false})))
 const view=render(PersonalReleaseReviews,{props:{accessToken:'token',active:true,versionOpenEnabled:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));expect(await screen.findByText('请补充测试证据')).toBeVisible();expect(screen.getByText('未通过')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'查看版本 V1'}));expect(view.emitted('open-version')?.[0]).toEqual([{project:{tenant:'t',project:'p',name:'项目甲'},versionId:'v'}]);await fireEvent.update(screen.getByLabelText('搜索发布评审结果'),'其他项目');expect(screen.queryByText('请补充测试证据')).toBeNull()
})
it('shows the version as text when version navigation is unavailable',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requested-results')?ok({items:[row],incomplete:false}):ok({items:[],incomplete:false})))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true,versionOpenEnabled:false}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));expect(await screen.findByText('V1')).toBeVisible();expect(screen.queryByRole('button',{name:'查看版本 V1'})).toBeNull()
})
it('clears previously visible results when project access fails on refresh',async()=>{
 let results=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requested-results')?(++results===1?ok({items:[row],incomplete:false}):{ok:false,status:403}):ok({items:[],incomplete:false})))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));await screen.findByText('请补充测试证据');await fireEvent.click(screen.getByRole('button',{name:'刷新结果'}));expect(await screen.findByRole('alert')).toHaveTextContent('发布评审结果暂不可用');expect(screen.queryByText('请补充测试证据')).toBeNull()
})
it('resolves local reviewer names and removes a project when name lookup detects revoked access',async()=>{
 const id='75f9984e-b5a2-4db8-8c5b-0600d1b9c104',local={...row,assignment:{...row.assignment,reviewerIssuer:'https://devflow.local.invalid',reviewerSubject:id}};let names=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/requested-results')?ok({items:[local],incomplete:false}):url.endsWith('/members/local-names')?(++names===1?ok({[id]:'李明'}):{ok:false,status:403}):ok({items:[],incomplete:false})))
 render(PersonalReleaseReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'我发起的结果'}));expect(await screen.findByText('李明')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新结果'}));expect(await screen.findByText(/列表可能不完整/)).toBeVisible();expect(screen.queryByText('请补充测试证据')).toBeNull()
})
