import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseRequirementWorkGaps from '../src/components/ReleaseRequirementWorkGaps.vue'

const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},active:true,requirements:[{id:'r1',version:2}],includedIds:['included'],version:{id:'v1',revision:1,status:'PLANNED'}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())

it('finds requirement work outside the version across pages and opens it',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('after=next')?ok({items:[{item:{id:{value:'gap'},title:'历史任务',type:'TASK',status:'IN_PROGRESS'},requirementVersion:1}],nextCursor:null}):ok({items:[{item:{id:{value:'included'},title:'已关联版本',type:'TASK',status:'TODO'},requirementVersion:2}],nextCursor:'next'})))
 const view=render(ReleaseRequirementWorkGaps,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}))
 expect(await screen.findByText('需求关联但未列入本版本 1 项')).toBeVisible();expect(screen.getByText('任务 · 进行中 · 需求第 1 版')).toBeVisible();expect(screen.queryByText('已关联版本')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'历史任务'}));expect(view.emitted('open-work-item')?.[0]).toEqual(['gap'])
})
it('never presents a failed scan as complete and permits retry',async()=>{
 let calls=0;vi.stubGlobal('fetch',vi.fn(async()=>++calls===1?{ok:false,status:503}:ok({items:[],nextCursor:null})))
 render(ReleaseRequirementWorkGaps,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}));expect(await screen.findByRole('alert')).toHaveTextContent('无法核对');expect(screen.queryByText(/未发现需求关联/)).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'继续核对需求工作项'}));expect(await screen.findByText('未发现需求关联但未列入本版本的工作项。')).toBeVisible()
})
it('clears results and reports revoked access',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));const view=render(ReleaseRequirementWorkGaps,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText(/未发现需求关联/)).toBeNull()
})
it('stops a pending scan and ignores its late response',async()=>{
 let finish!:(value:unknown)=>void;vi.stubGlobal('fetch',vi.fn(()=>new Promise(resolve=>{finish=resolve})))
 render(ReleaseRequirementWorkGaps,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}));await fireEvent.click(screen.getByRole('button',{name:'停止核对'}))
 finish(ok({items:[{item:{id:{value:'late'},title:'过期结果',type:'TASK',status:'TODO'},requirementVersion:1}],nextCursor:null}))
 await waitFor(()=>expect(screen.queryByText('过期结果')).toBeNull());expect(screen.getByRole('button',{name:'继续核对需求工作项'})).toBeEnabled()
})
it('adds an unassigned work item to the version after rechecking its scope',async()=>{
 let sent:any
 vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.includes('/requirements/r1/work-items'))return ok({items:[{item:{id:{value:'gap'},title:'历史任务',type:'TASK',status:'TODO'},requirementVersion:1}],nextCursor:null})
  if(options?.method==='PUT'){sent=JSON.parse(options.body as string);return ok({targetId:'v1',revision:1})}
  if(url.endsWith('/requirement-link'))return ok({link:{requirementId:'r1',requirementVersion:1}})
  if(url.endsWith('/work-items/gap/target-version'))return ok({revision:0,targetId:null})
  if(url.endsWith('/requirements/r1/target-version'))return ok({targetId:'v1'})
  if(url.endsWith('/versions/v1'))return ok({id:'v1',revision:1,status:'PLANNED'})
  if(url.endsWith('/work-items/gap'))return ok({version:2})
  throw Error(url)
 }))
 const view=render(ReleaseRequirementWorkGaps,{props:{...props,selection:{...props.selection,permissions:['UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}));await fireEvent.click(await screen.findByRole('button',{name:'将 历史任务 加入本版本'}))
 await waitFor(()=>expect(view.emitted('changed')).toHaveLength(1));expect(sent).toMatchObject({expectedItemRevision:2,expectedLinkRevision:0,targetId:'v1',targetRevision:1});expect(sent.requestId).toBeTruthy()
})
it('does not overwrite a work item already assigned to another version',async()=>{
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  if(options?.method==='PUT')throw Error('must not write')
  if(url.includes('/requirements/r1/work-items'))return ok({items:[{item:{id:{value:'gap'},title:'历史任务',type:'TASK',status:'TODO'},requirementVersion:1}],nextCursor:null})
  if(url.endsWith('/requirement-link'))return ok({link:{requirementId:'r1',requirementVersion:1}})
  if(url.endsWith('/work-items/gap/target-version'))return ok({revision:1,targetId:'v2'})
  if(url.endsWith('/requirements/r1/target-version'))return ok({targetId:'v1'})
  if(url.endsWith('/versions/v1'))return ok({id:'v1',revision:1,status:'PLANNED'})
  if(url.endsWith('/work-items/gap'))return ok({version:2})
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 render(ReleaseRequirementWorkGaps,{props:{...props,selection:{...props.selection,permissions:['UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'核对需求工作项范围'}));await fireEvent.click(await screen.findByRole('button',{name:'将 历史任务 加入本版本'}));expect(await screen.findByRole('alert')).toHaveTextContent('已有其他目标版本');expect(fetcher.mock.calls.some(([,options])=>options?.method==='PUT')).toBe(false)
})
