import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(()=>vi.unstubAllGlobals())
it('finds a project beyond the initial aggregation and returns to the full portfolio',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'late'},name:'后续项目'}
 const item={project:summary,item:{id:{value:'i'},title:'需要处理的任务',status:'TODO',type:'TASK'},priority:'NORMAL'}
 const fetcher=vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url==='/api/v1/my/search/projects/batches')return ok({items:[],nextCursor:'next',incomplete:false})
  if(url.includes('/api/v1/my/search/projects/batches?cursor=next'))return ok({items:[summary],nextCursor:null,incomplete:false})
  if(url==='/api/v1/my/work-items?tenant=t&project=late')return ok({items:[item],incomplete:false})
  throw Error('unexpected request '+url)
 })
 vi.stubGlobal('fetch',fetcher)
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多项目'}))
 await fireEvent.click(await screen.findByRole('button',{name:/后续项目/}))
 expect(await screen.findByText('需要处理的任务')).toBeVisible()
 expect(screen.getByLabelText('项目筛选')).toBeDisabled()
 await fireEvent.click(screen.getByRole('button',{name:'返回全部项目'}))
 await waitFor(()=>expect(screen.getByRole('button',{name:'按项目查询'})).toBeVisible())
 expect(fetcher).toHaveBeenCalledWith('/api/v1/my/work-items?tenant=t&project=late',expect.anything())
})

it('does not show stale tasks when access to the selected project is denied',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'受限项目'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[],incomplete:true}):url.includes('/projects/batches')?ok({items:[summary],nextCursor:null,incomplete:false}):({ok:false,status:403})))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/受限项目/}))
 expect(await screen.findByRole('alert')).toBeVisible()
 expect(screen.getByRole('button',{name:'返回全部项目'})).toBeVisible()
 expect(screen.queryByText('暂无分配给你的工作项。')).toBeNull()
})

it('clears previously listed projects if access is revoked during pagination',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'已撤权项目'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[],incomplete:true}):url==='/api/v1/my/search/projects/batches'?ok({items:[summary],nextCursor:'next',incomplete:false}):({ok:false,status:403})))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 expect(await screen.findByRole('button',{name:/已撤权项目/})).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('项目查询失败')
 expect(screen.queryByRole('button',{name:/已撤权项目/})).toBeNull()
})
