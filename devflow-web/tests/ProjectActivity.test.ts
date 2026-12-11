import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectActivity from '../src/components/ProjectActivity.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目'}
const task={itemId:{value:'i'},title:'修复任务',type:'TASK',version:2,from:'TODO',to:'IN_PROGRESS',actorSubject:'开发',occurredAt:'2026-11-20T08:00:00Z'}
const requirement={id:'r',version:2,title:'客户登记',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T09:00:00Z'}
const execution={id:'e',caseId:'c',caseVersion:3,caseTitle:'登录测试',result:'PASS',executedAt:'2026-11-20T10:00:00'}
afterEach(()=>vi.unstubAllGlobals())
it('shows a loading state until the local actor name resolves',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';let finish!:(value:unknown)=>void
 const fetcher=vi.fn(async(url:string)=>url.endsWith('/members/local-names')?new Promise(resolve=>{finish=resolve}):ok([{...task,actorIssuer:'https://devflow.local.invalid',actorSubject:id}]));vi.stubGlobal('fetch',fetcher)
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 expect(await screen.findByText(/成员名称加载中/)).toBeVisible();expect(screen.queryByText(/成员不可用/)).toBeNull()
 finish(ok({[id]:'林晓'}));expect(await screen.findByText(/林晓 ·/)).toBeVisible()
})
it('distinguishes a temporary name lookup failure from an unavailable member',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:503}:ok([{...task,actorIssuer:'https://devflow.local.invalid',actorSubject:id}])))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 expect(await screen.findByText(/成员名称暂不可用/)).toBeVisible();expect(screen.queryByText(/成员不可用/)).toBeNull()
})
it('shows the local tester on test activity when the service provides its identity',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000'
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?ok({[id]:'测试人员'}):ok({items:[{...execution,actorIssuer:'https://devflow.local.invalid',actorSubject:id}],nextCursor:null})))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:false,requirementEnabled:false,testEnabled:true}})
 expect(await screen.findByText(/测试人员 ·/)).toBeVisible()
})
it('resolves local actors only for the matching identity source and searches by the displayed name',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000'
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  if(url.endsWith('/members/local-names')){expect(JSON.parse(String(init?.body)).ids).toEqual([id]);return ok({[id]:'林晓'})}
  return ok([{...task,actorIssuer:'https://devflow.local.invalid',actorSubject:id}])
 });vi.stubGlobal('fetch',fetcher)
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 expect(await screen.findByText(/林晓 ·/)).toBeVisible();expect(screen.queryByText(new RegExp(id))).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('搜索动态'),'林晓');expect(screen.getByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
})
it('clears activity if project access is revoked during author resolution',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';const fetcher=vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:403}:ok([{...task,actorIssuer:'https://devflow.local.invalid',actorSubject:id}]));vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByText('修复任务')).not.toBeInTheDocument()
})
it('does not resolve an external identity as a local account with the same subject',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';const fetcher=vi.fn(async()=>ok([{...task,actorIssuer:'https://id.example',actorSubject:id}]));vi.stubGlobal('fetch',fetcher)
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 expect(await screen.findByText(new RegExp(id))).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1)
})
it('filters the loaded activity by type and keyword',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/')?ok([requirement]):ok([task])))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:true}})
 await screen.findByRole('button',{name:'查看需求 客户登记'})
 await fireEvent.update(screen.getByLabelText('动态类型'),'work')
 expect(screen.getByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
 expect(screen.queryByRole('button',{name:'查看需求 客户登记'})).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('搜索动态'),'不存在')
 expect(screen.getByText('最近动态中没有符合条件的记录。')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('搜索动态'),'修复')
 expect(screen.getByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
})
it('merges enabled sources by time and opens their respective details',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>ok(url.includes('/requirements/')?[requirement]:[task])))
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:true}})
 await screen.findByRole('button',{name:'查看需求 客户登记'})
 const buttons=screen.getAllByRole('button').filter(button=>button.getAttribute('aria-label')?.startsWith('查看'))
 expect(buttons.map(button=>button.textContent)).toEqual(['客户登记','修复任务'])
 await fireEvent.click(buttons[0]!);await fireEvent.click(buttons[1]!)
 expect(view.emitted('open-requirement')?.[0]).toEqual([{id:'r',version:2,title:'客户登记'}]);expect(view.emitted('open-work')?.[0]).toEqual(['i'])
})
it('preserves a successful source while indicating another is unavailable',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/')?{ok:false,status:500}:ok([task])))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:true}})
 expect(await screen.findByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
 expect(screen.getByRole('alert')).toHaveTextContent('需求动态暂不可用')
})
it('clears all data on project access loss',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/')?{ok:false,status:403}:ok([task])))
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:true}})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1))
 expect(screen.queryByText('修复任务')).not.toBeInTheDocument()
})
it('ignores late responses for another project and does not query disabled modules',async()=>{
 let finish!:(response:unknown)=>void
 const fetcher=vi.fn().mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok([]))
 vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 await view.rerender({selection:{...selection,project:'new'}})
 finish(ok([task]))
 await screen.findByText('暂无动态记录。')
 expect(screen.queryByText('修复任务')).not.toBeInTheDocument()
 expect(fetcher).toHaveBeenCalledTimes(2);expect(fetcher.mock.calls.every(([url])=>String(url).includes('/work-items/'))).toBe(true)
})
it('includes test executions in UTC order and opens the exact execution',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/test-cases/')?ok({items:[execution],nextCursor:null}):ok([task])))
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false,testEnabled:true}})
 const button=await screen.findByRole('button',{name:'查看测试执行 登录测试'})
 expect(screen.getByText('执行通过')).toBeVisible()
 expect(screen.getAllByRole('button').filter(value=>value.getAttribute('aria-label')?.startsWith('查看')).map(value=>value.textContent)).toEqual(['登录测试','修复任务'])
 await fireEvent.click(button);expect(view.emitted('open-test')?.[0]).toEqual([{caseId:'c',executionId:'e'}])
})
it('shows available test execution data if another source fails',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/test-cases/')?ok({items:[execution],nextCursor:null}):{ok:false,status:503}))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false,testEnabled:true}})
 expect(await screen.findByRole('button',{name:'查看测试执行 登录测试'})).toBeVisible()
 expect(screen.getByRole('alert')).toHaveTextContent('工作项动态暂不可用')
})
it('shows available activity while another source is pending and clears it if access is revoked',async()=>{
 let finish!:(response:unknown)=>void
 vi.stubGlobal('fetch',vi.fn((url:string)=>url.includes('/requirements/')?new Promise(resolve=>{finish=resolve}):Promise.resolve(ok([task]))))
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:true}})
 expect(await screen.findByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
 expect(screen.getByRole('status')).toHaveTextContent('正在加载项目动态')
 finish({ok:false,status:403})
 await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1))
 expect(screen.queryByText('修复任务')).not.toBeInTheDocument()
})
it('ignores a late permission failure after the activity panel is unmounted',async()=>{
 let finish!:(response:unknown)=>void
 vi.stubGlobal('fetch',vi.fn(()=>new Promise(resolve=>{finish=resolve})))
 const view=render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 view.unmount();finish({ok:false,status:403})
 await new Promise(resolve=>setTimeout(resolve,0))
 expect(view.emitted('scope-denied')).toBeUndefined()
})
it('allows refresh while a source is stalled and ignores its late response',async()=>{
 let finish!:(response:unknown)=>void
 vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(new Promise(resolve=>{finish=resolve})).mockResolvedValueOnce(ok([task])))
 render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 expect(await screen.findByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
 finish({ok:false,status:403})
 await new Promise(resolve=>setTimeout(resolve,0))
 expect(screen.getByRole('button',{name:'查看工作项 修复任务'})).toBeVisible()
})

it('filters source data before limiting recent activity so less frequent events remain discoverable',async()=>{
 const recent=Array.from({length:20},(_,i)=>({...task,itemId:{value:`i${i}`},title:`任务${i}`,occurredAt:'2026-11-21T08:00:00Z'}));vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/test-cases/')?ok({items:[execution],nextCursor:null}):ok(recent)));render(ProjectActivity,{props:{accessToken:'token',selection,active:true,workEnabled:true,requirementEnabled:false,testEnabled:true}});await screen.findByRole('button',{name:'查看工作项 任务0'});await fireEvent.update(screen.getByLabelText('动态类型'),'test');expect(screen.getByRole('button',{name:'查看测试执行 登录测试'})).toBeVisible();expect(screen.queryByText('最近动态中没有符合条件的记录。')).not.toBeInTheDocument()
})
