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
 const view=render(ReleaseReadiness,{props:{...props,reviewEnabled}});expect(await screen.findByText('版本已变化，请关闭检查并刷新版本列表后重新操作。')).toBeVisible();expect(view.emitted('stale')?.slice(-1)[0]).toEqual([true]);expect(screen.queryByText('未完成任务 0')).not.toBeInTheDocument();expect(screen.queryByText('评审通过 1')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试'})).not.toBeInTheDocument()
})
