import {afterEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import ReleaseReadiness from '../src/components/ReleaseReadiness.vue'

afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},version:{id:'v1',name:'V1',revision:1},active:true,requirementEnabled:true,workEnabled:false,testCoverageEnabled:true}

it('opens an uncovered requirement from the checked coverage results',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:2,title:'客户登录'},{id:'r2',version:1,title:'客户注册'}],nextCursor:null}):url.includes('/requirements/r1/test-cases/summary')?ok({currentVersion:0,olderVersion:1,newerVersion:0,unknownVersion:0}):url.includes('/requirements/r2/test-cases/summary')?ok({currentVersion:0,olderVersion:0,newerVersion:0,unknownVersion:1}):ok({revision:1})))
 const view=render(ReleaseReadiness,{props:props as any})
 await fireEvent.click(await screen.findByRole('button',{name:'无当前版本用例 1 项'}))
 await fireEvent.click(screen.getByRole('button',{name:'打开需求 客户登录'}))
 expect(view.emitted('open-requirement')?.[0]).toEqual([{id:'r1',version:2,title:'客户登录'}])
 expect(screen.queryByRole('button',{name:'打开需求 客户注册'})).toBeNull()
})

it('shows current requirement-version test coverage without claiming execution passed',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:2},{id:'r2',version:3}],nextCursor:null})
  if(url.includes('/requirements/r1/test-cases/summary'))return ok({currentVersion:2,olderVersion:1,newerVersion:0,unknownVersion:0})
  if(url.includes('/requirements/r2/test-cases/summary'))return ok({currentVersion:0,olderVersion:1,newerVersion:0,unknownVersion:0})
  return ok({revision:1})
 }))
 render(ReleaseReadiness,{props:props as any})
 expect(await screen.findByText('当前版本有用例 1/2 项需求')).toBeVisible()
 expect(screen.getByText('无当前版本用例 1 项')).toBeVisible()
 expect(screen.queryByText(/测试通过/)).not.toBeInTheDocument()
})

it('does not claim coverage when one requirement summary is unavailable',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/test-cases/summary')?{ok:false,status:500}:ok({revision:1})))
 render(ReleaseReadiness,{props:props as any})
 expect(await screen.findByText('用例覆盖暂不可用')).toBeVisible()
 expect(screen.queryByText(/当前版本有用例/)).not.toBeInTheDocument()
})

it('retries with a fresh requirement list after a coverage failure',async()=>{
 let failed=true, lists=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.includes('/requirements/by-target-version/')){lists++;return ok({items:[{id:'r1',version:lists}],nextCursor:null})}
  if(url.includes('/test-cases/summary')){if(failed){failed=false;return {ok:false,status:500}};return url.includes('version=2')?ok({currentVersion:1,olderVersion:0,newerVersion:0,unknownVersion:0}):{ok:false,status:500}}
  return ok({revision:1})
 }))
 render(ReleaseReadiness,{props:props as any})
 await screen.findByText('用例覆盖暂不可用')
 await fireEvent.click(screen.getByRole('button',{name:'重新检查用例覆盖'}))
 expect(await screen.findByText('当前版本有用例 1/1 项需求')).toBeVisible()
 expect(lists).toBe(2)
})

it('separates unknown case versions from confirmed missing coverage',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/test-cases/summary')?ok({currentVersion:0,olderVersion:0,newerVersion:0,unknownVersion:1}):ok({revision:1})))
 render(ReleaseReadiness,{props:props as any})
 expect(await screen.findByText('用例版本待核对 1 项需求')).toBeVisible()
 expect(screen.getByText('无当前版本用例 0 项')).toBeVisible()
})

it('does not present coverage as current when newer requirement references appear',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/test-cases/summary')?ok({currentVersion:0,olderVersion:0,newerVersion:1,unknownVersion:0}):ok({revision:1})))
 render(ReleaseReadiness,{props:props as any})
 expect(await screen.findByText('用例覆盖暂不可用')).toBeVisible()
 expect(screen.queryByText(/无当前版本用例/)).not.toBeInTheDocument()
})

it('propagates revoked project access instead of showing coverage',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/test-cases/summary')?{ok:false,status:403}:ok({revision:1})))
 const view=render(ReleaseReadiness,{props:props as any})
 await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]))
 expect(screen.queryByText(/当前版本有用例/)).not.toBeInTheDocument()
})

it('checks large versions in explicit batches and identifies partial results',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:Array.from({length:21},(_,i)=>({id:`r${i}`,version:1})),nextCursor:null}):url.includes('/test-cases/summary')?ok({currentVersion:1,olderVersion:0,newerVersion:0,unknownVersion:0}):ok({revision:1}))
 vi.stubGlobal('fetch',fetcher)
 render(ReleaseReadiness,{props:props as any})
 expect(await screen.findByText('已检查 20/21 项需求')).toBeVisible()
 expect(screen.getByText('当前版本有用例 20/20 项需求')).toBeVisible()
 expect(fetcher.mock.calls.filter(([url])=>url.includes('/test-cases/summary'))).toHaveLength(20)
 await fireEvent.click(screen.getByRole('button',{name:'继续检查剩余 1 项'}))
 expect(await screen.findByText('当前版本有用例 21/21 项需求')).toBeVisible()
 expect(screen.queryByText('已检查 20/21 项需求')).not.toBeInTheDocument()
 expect(fetcher.mock.calls.filter(([url])=>url.includes('/test-cases/summary'))).toHaveLength(21)
})

it('discards partial counts when a later batch fails',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:Array.from({length:21},(_,i)=>({id:`r${i}`,version:1})),nextCursor:null}):url.includes('/requirements/r20/test-cases/summary')?{ok:false,status:500}:url.includes('/test-cases/summary')?ok({currentVersion:1,olderVersion:0,newerVersion:0,unknownVersion:0}):ok({revision:1})))
 render(ReleaseReadiness,{props:props as any})
 await fireEvent.click(await screen.findByRole('button',{name:'继续检查剩余 1 项'}))
 expect(await screen.findByText('用例覆盖暂不可用')).toBeVisible()
 expect(screen.queryByText(/当前版本有用例/)).not.toBeInTheDocument()
})

it('refreshes release facts when requirement or work modules become available',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?ok({items:[{id:'r1',version:1}],nextCursor:null}):url.includes('/work-items/by-target-version/')?ok({items:[{id:'w1',type:'TASK',status:'TODO'}],nextCursor:null}):ok({revision:1}))
 vi.stubGlobal('fetch',fetcher);const view=render(ReleaseReadiness,{props:{...props,requirementEnabled:false,workEnabled:false,testCoverageEnabled:false} as any})
 expect(await screen.findByText('关联需求 未启用')).toBeVisible();await view.rerender({requirementEnabled:true,workEnabled:true})
 expect(await screen.findByRole('button',{name:'关联需求 1'})).toBeVisible();expect(screen.getByRole('button',{name:'未完成任务 1'})).toBeVisible()
})
it('discards old release facts when modules are disabled during loading',async()=>{
 let finish!:(v:ReturnType<typeof ok>)=>void;const delayed=new Promise<ReturnType<typeof ok>>(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/requirements/by-target-version/')?delayed:ok({revision:1})))
 const view=render(ReleaseReadiness,{props:{...props,testCoverageEnabled:false} as any});await view.rerender({requirementEnabled:false});finish(ok({items:[{id:'old',version:1}],nextCursor:null}))
 expect(await screen.findByText('关联需求 未启用')).toBeVisible();expect(screen.queryByRole('button',{name:'关联需求 1'})).toBeNull()
})
