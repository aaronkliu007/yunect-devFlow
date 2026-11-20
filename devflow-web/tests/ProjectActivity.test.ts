import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectActivity from '../src/components/ProjectActivity.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目'}
const task={itemId:{value:'i'},title:'修复任务',type:'TASK',version:2,from:'TODO',to:'IN_PROGRESS',actorSubject:'开发',occurredAt:'2026-11-20T08:00:00Z'}
const requirement={id:'r',version:2,title:'客户登记',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T09:00:00Z'}
const execution={id:'e',caseId:'c',caseVersion:3,caseTitle:'登录测试',result:'PASS',executedAt:'2026-11-20T10:00:00'}
afterEach(()=>vi.unstubAllGlobals())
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
