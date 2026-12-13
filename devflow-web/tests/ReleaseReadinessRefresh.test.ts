import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ReleaseReadiness from '../src/components/ReleaseReadiness.vue'

afterEach(() => vi.unstubAllGlobals())
const ok = (result: unknown) => ({ok:true,status:200,json:async()=>({success:true,result})})
const props = {accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},version:{id:'v',name:'V1',revision:1},active:true,requirementEnabled:false,workEnabled:true}

it.each([false,true])('refreshes release checks without retaining old counts while loading (embedded=%s)',async embedded=>{
 let resolve!:(value:unknown)=>void; let calls=0
 vi.stubGlobal('fetch',vi.fn((url:string)=>{
  if(url.endsWith('/versions/v'))return Promise.resolve(ok({revision:1}))
  if(url.includes('/work-items/by-target-version/')){
   calls++; if(calls===1)return Promise.resolve(ok({items:[{id:'w',type:'TASK',status:'TODO'}],nextCursor:null}))
   return new Promise(done=>{resolve=done})
  }
  throw Error(url)
 }))
 render(ReleaseReadiness,{props:{...props,embedded}})
 expect(await screen.findByText('未完成任务 1')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'刷新发布检查'}))
 expect(screen.queryByText('未完成任务 1')).toBeNull()
 expect(screen.getByText('正在检查…')).toBeVisible()
 resolve(ok({items:[{id:'w',type:'TASK',status:'DONE'}],nextCursor:null}))
 expect(await screen.findByText('未完成任务 0')).toBeVisible()
})

it('clears old counts when permission is revoked during refresh',async()=>{
 let calls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.endsWith('/versions/v'))return ok({revision:1})
  if(url.includes('/work-items/by-target-version/'))return ++calls===1?ok({items:[],nextCursor:null}):{ok:false,status:403}
  throw Error(url)
 }))
 const view=render(ReleaseReadiness,{props})
 expect(await screen.findByText('未完成任务 0')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'刷新发布检查'}))
 await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]))
 expect(screen.queryByText('未完成任务 0')).toBeNull()
})
it.each([false,true])('does not present release checks for an outdated version (review enabled=%s)',async reviewEnabled=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:2}):url.endsWith('/review-summary')?ok({versionRevision:2,pending:0,approved:1,rejected:0,cancelled:0,unknown:0,oldPending:0}):ok({items:[{id:'w',type:'TASK',status:'DONE'}],nextCursor:null})))
 const view=render(ReleaseReadiness,{props:{...props,reviewEnabled}});expect(await screen.findByText('版本已变化，请刷新版本列表后重新操作。')).toBeVisible();expect(view.emitted('stale')?.slice(-1)[0]).toEqual([true]);expect(screen.queryByText('未完成任务 0')).not.toBeInTheDocument();expect(screen.queryByText('评审通过 1')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试'})).not.toBeInTheDocument()
})


it('shows open critical and major defects and flags unclassified severity',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:1}):ok({items:[
  {id:'a',type:'DEFECT',status:'IN_PROGRESS',severity:'CRITICAL'}, {id:'b',type:'DEFECT',status:'BLOCKED',severity:'MAJOR'},
  {id:'c',type:'DEFECT',status:'TODO',severity:null}, {id:'d',type:'DEFECT',status:'TODO',severity:'UNKNOWN'},
  {id:'e',type:'DEFECT',status:'DONE',severity:'CRITICAL'}, {id:'f',type:'TASK',status:'TODO',severity:null}
 ],nextCursor:null})))
 render(ReleaseReadiness,{props});expect(await screen.findByText('未关闭缺陷 4')).toBeVisible();expect(screen.getByText('致命或严重未关闭 2')).toBeVisible();expect(screen.getByText('严重程度未明确 2')).toBeVisible()
})
it('does not report zero risk when the server omits severity',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:1}):ok({items:[{id:'a',type:'DEFECT',status:'TODO'}],nextCursor:null})))
 render(ReleaseReadiness,{props});expect(await screen.findByText('致命或严重未关闭 不可用')).toBeVisible();expect(screen.queryByText('致命或严重未关闭 0')).toBeNull()
})


it('opens high-risk defects and clears the list during refresh',async()=>{
 let calls=0;let resolve!:(value:unknown)=>void
 const defects=Array.from({length:21},(_,i)=>({id:`risk-${i}`,title:`缺陷 ${i}`,type:'DEFECT',status:'TODO',severity:i===0?'CRITICAL':'MAJOR'}))
 vi.stubGlobal('fetch',vi.fn((url:string)=>{if(url.endsWith('/versions/v'))return Promise.resolve(ok({revision:1}));calls++;return calls===1?Promise.resolve(ok({items:defects,nextCursor:null})):new Promise(done=>{resolve=done})}))
 const view=render(ReleaseReadiness,{props});await fireEvent.click(await screen.findByRole('button',{name:'致命或严重未关闭 21'}));expect(screen.getByRole('button',{name:'缺陷 0'})).toBeVisible();expect(screen.queryByRole('button',{name:'缺陷 20'})).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多风险缺陷'}));await fireEvent.click(screen.getByRole('button',{name:'缺陷 20'}));expect(view.emitted('open-work-item')?.[0]).toEqual(['risk-20'])
 await fireEvent.click(screen.getByRole('button',{name:'刷新发布检查'}));expect(screen.queryByRole('button',{name:'缺陷 0'})).toBeNull();resolve(ok({items:[],nextCursor:null}));expect(await screen.findByText('致命或严重未关闭 0')).toBeVisible()
})
it('does not offer navigation while another operation blocks leaving',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:1}):ok({items:[{id:'a',title:'缺陷 A',type:'DEFECT',status:'TODO',severity:'MAJOR'}],nextCursor:null})))
 render(ReleaseReadiness,{props:{...props,navigationBlocked:true}});expect(await screen.findByRole('button',{name:'致命或严重未关闭 1'})).toBeDisabled()
})

it('explains the version scope and opens an unfinished task directly',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:1}):ok({items:[
  {id:'task-1',title:'完成接口联调',type:'TASK',status:'BLOCKED'},
  {id:'task-2',title:'已完成任务',type:'TASK',status:'DONE'}
 ],nextCursor:null})))
 const view=render(ReleaseReadiness,{props})
 expect(await screen.findByText('工作项统计仅包含直接关联此版本的事项')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'未完成任务 1'}))
 expect(screen.queryByText('已完成任务')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'完成接口联调'}))
 expect(view.emitted('open-work-item')?.[0]).toEqual(['task-1'])
})

it('drills into all open defects without duplicating the high-risk list',async()=>{
 const defects=Array.from({length:21},(_,i)=>({id:`bug-${i}`,title:`问题 ${i}`,type:'DEFECT',status:'TODO',severity:i===0?'MAJOR':'NORMAL'}))
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/versions/v')?ok({revision:1}):ok({items:[...defects,{id:'closed',title:'已关闭',type:'DEFECT',status:'DONE',severity:'MAJOR'}],nextCursor:null})))
 const view=render(ReleaseReadiness,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'未关闭缺陷 21'}))
 expect(screen.queryByText('已关闭')).toBeNull();expect(screen.queryByRole('button',{name:'问题 20'})).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多缺陷'}));await fireEvent.click(screen.getByRole('button',{name:'问题 20'}))
 expect(view.emitted('open-work-item')?.[0]).toEqual(['bug-20'])
 await fireEvent.click(screen.getByRole('button',{name:'致命或严重未关闭 1'}))
 expect(screen.queryByRole('button',{name:'问题 20'})).toBeNull();expect(screen.getByRole('button',{name:'问题 0'})).toBeVisible()
})

it('keeps release evidence visible but blocks navigation while edits are pending',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:1,title:'登录需求'}],nextCursor:null})
  if(url.includes('/requirements/lifecycle/batch'))return ok({r1:{requirementVersion:1,lifecycle:{status:'PLANNED',acceptedRequirementVersion:null,acceptanceOutdated:false}}})
  if(url.includes('/test-cases/summary'))return ok({currentVersion:0,olderVersion:0,newerVersion:0,unknownVersion:0})
  if(url.includes('/versions/v/test-plans'))return ok([{id:'plan',title:'回归计划',status:'ACTIVE',version:1}])
  if(url.includes('/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/assignments/page'))return ok({items:[{id:'a',caseId:'c',caseVersion:1,title:'登录用例',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'e'}],nextCursor:null})
  return ok({revision:1})
 }))
 const view=render(ReleaseReadiness,{props:{...props,selection:{...props.selection,permissions:['VIEW']},requirementEnabled:true,workEnabled:false,reviewEnabled:true,testCoverageEnabled:true,acceptanceEnabled:true,testPlansEnabled:true,navigationBlocked:true}})
 expect(await screen.findByRole('button',{name:'关联需求 1'})).toBeDisabled()
 expect(screen.getByRole('button',{name:'查看评审任务'})).toBeDisabled()
 await fireEvent.click(await screen.findByRole('button',{name:'无当前版本用例 1 项'}))
 expect(screen.getByRole('button',{name:'打开需求 登录需求'})).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'无当前版本用例 1 项'}))
 await fireEvent.click(await screen.findByRole('button',{name:'待验收或处理中 1'}))
 expect(screen.getByRole('button',{name:'打开需求 登录需求'})).toBeDisabled()
 await fireEvent.click(await screen.findByRole('button',{name:'查看执行明细 回归计划'}))
 expect(await screen.findByRole('button',{name:'查看测试结果 登录用例'})).toBeDisabled()
 expect(view.emitted('open-requirement')).toBeUndefined();expect(view.emitted('open-execution')).toBeUndefined()
})
