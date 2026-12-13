import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import {defineComponent,h,nextTick,ref} from 'vue'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(()=>vi.unstubAllGlobals())
it('replays metric batches for the workbench drilldown and rechecks access',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const row=(project:string,id:string)=>({project:{project:{tenantId:{value:'t'},localId:project},name:project},item:{id:{value:id},title:id,status:'DONE',type:'TASK'},priority:'NORMAL'})
 const fetcher=vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url==='/api/v1/my/work-items/batches')return ok({items:[row('p','首批任务')],incomplete:false,nextCursor:'next'})
  if(url.includes('/batches?cursor=next'))return ok({items:[row('q','后批任务')],incomplete:false,nextCursor:null})
  if(url==='/api/v1/my/work-items/batches/validate')return ok({denied:[]})
  throw Error('unexpected '+url)
 });vi.stubGlobal('fetch',fetcher)
 const Harness=defineComponent({setup(){const portfolio=ref<InstanceType<typeof PersonalPortfolio>|null>(null);return()=>h('div',[
  h('button',{onClick:()=>portfolio.value?.showStatus('DONE',2)},'统计下钻'),
  h(PersonalPortfolio,{ref:portfolio,accessToken:'token',active:true,serverAggregation:true,batchEnabled:true})
 ])}})
 render(Harness);await screen.findByText('部分项目或工作项未能汇总，当前结果可能不完整。')
 await fireEvent.click(screen.getByRole('button',{name:'统计下钻'}))
 expect(await screen.findByText('后批任务')).toBeVisible();expect(screen.getByText('首批任务')).toBeVisible()
 expect(fetcher.mock.calls.some(call=>call[0]==='/api/v1/my/work-items/batches/validate')).toBe(true)
 expect(screen.queryByRole('button',{name:'加载更多项目待办'})).not.toBeInTheDocument()
})
it.each(['status','type'] as const)('returns from a scoped project to all projects for metric %s drilldown',async(mode)=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary=(id:string)=>({project:{tenantId:{value:'t'},localId:id},name:id==='p'?'原项目':'另一项目'})
 const row=(id:string,project:string)=>({project:summary(project),item:{id:{value:id},title:id,status:'DONE',type:'DEFECT'},priority:'NORMAL'})
 let globalReads=0,scopedReads=0;let resolveStale!:(value:ReturnType<typeof ok>)=>void
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok(++globalReads===1?{items:[],incomplete:true}:{items:[row('原项目缺陷','p'),row('其他项目缺陷','q')],incomplete:false})
  if(url.includes('/projects/batches'))return ok({items:[summary('p')],nextCursor:null,incomplete:false})
  if(url==='/api/v1/my/work-items?tenant=t&project=p')return ++scopedReads===1?ok({items:[row('原项目缺陷','p')],incomplete:false,nextCursor:null}):new Promise<ReturnType<typeof ok>>(resolve=>{resolveStale=resolve})
  throw Error('unexpected request '+url)
 }))
 const Harness=defineComponent({setup(){const portfolio=ref<InstanceType<typeof PersonalPortfolio>|null>(null),active=ref(true);return()=>h('div',[
  h('button',{onClick:()=>{active.value=false}},'去统计'),
  h('button',{onClick:async()=>{active.value=true;await nextTick();if(mode==='status')await portfolio.value?.showStatus('DONE');else await portfolio.value?.showType('DEFECT')}},'统计下钻'),
  h(PersonalPortfolio,{ref:portfolio,accessToken:'token',active:active.value,serverAggregation:true})
 ])}})
 render(Harness)
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/原项目/}))
 expect(await screen.findByRole('button',{name:'返回全部项目'})).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'去统计'}))
 await fireEvent.click(screen.getByRole('button',{name:'统计下钻'}))
 expect(await screen.findByText('其他项目缺陷')).toBeVisible();expect(screen.queryByRole('button',{name:'返回全部项目'})).not.toBeInTheDocument()
 expect(scopedReads).toBe(2);resolveStale(ok({items:[row('过期范围数据','p')],incomplete:false,nextCursor:null}));await nextTick()
 expect(screen.queryByText('过期范围数据')).not.toBeInTheDocument()
 expect(screen.getByLabelText('项目筛选')).toHaveValue('')
})
it('removes an earlier project if its access is revoked while loading another batch',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const row=(project:string,id:string,title:string)=>({project:{project:{tenantId:{value:'t'},localId:project},name:project},item:{id:{value:id},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url==='/api/v1/my/work-items/batches')return ok({items:[row('revoked','a','已撤权任务')],incomplete:false,nextCursor:'batch1'})
  if(url.includes('/my/work-items/batches?cursor=batch1'))return ok({items:[row('allowed','b','仍可访问任务')],incomplete:false,nextCursor:null})
  if(url==='/api/v1/my/work-items/batches/validate')return ok({denied:[{tenant:'t',project:'revoked'}]})
  throw Error('unexpected request '+url)
 }))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,batchEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按批次查看全部待办'}))
 expect(await screen.findByText('已撤权任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目待办'}))
 expect(await screen.findByText('仍可访问任务')).toBeVisible()
 expect(screen.queryByText('已撤权任务')).toBeNull()
 expect(screen.getByRole('alert')).toHaveTextContent('权限已变化')
})
it('traverses global portfolio batches and refreshes previously loaded batches',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary=(id:string)=>({project:{tenantId:{value:'t'},localId:id},name:id})
 const row=(project:string,id:string,title:string)=>({project:summary(project),item:{id:{value:id},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 let refreshed=false
 const fetcher=vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url==='/api/v1/my/work-items/batches/validate')return ok({denied:[]})
  if(url==='/api/v1/my/work-items/batches')return ok({items:[row('first','a','第一项目任务')],incomplete:false,nextCursor:'batch1'})
  if(url.includes('/my/work-items/batches?cursor=batch1'))return ok({items:[row('later','b',refreshed?'后续任务已更新':'后续项目任务')],incomplete:false,nextCursor:null})
  throw Error('unexpected request '+url)
 })
 vi.stubGlobal('fetch',fetcher)
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,batchEnabled:true,orderEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按批次查看全部待办'}))
 expect(await screen.findByText('第一项目任务')).toBeVisible()
 expect(screen.queryByRole('option',{name:'手动排序'})).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目待办'}))
 expect(await screen.findByText('后续项目任务')).toBeVisible()
 refreshed=true;await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 expect(await screen.findByText('后续任务已更新')).toBeVisible()
 expect(screen.getByText('第一项目任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'返回待办汇总'}))
 expect(await screen.findByRole('button',{name:'按批次查看全部待办'})).toBeVisible()
})
it('stops batch traversal when the same work item reappears and allows refresh',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 const row=(title:string)=>({project,item:{id:{value:'a'},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 let revoked=false
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url==='/api/v1/my/work-items/batches')return ok({items:[row('原任务')],incomplete:false,nextCursor:'next'})
  if(url.includes('/my/work-items/batches?cursor=next'))return ok({items:[row('变化的任务')],incomplete:false,nextCursor:null})
  if(url==='/api/v1/my/work-items/batches/validate')return ok({denied:revoked?[{tenant:'t',project:'p'}]:[]})
  throw Error('unexpected request '+url)
 }))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,batchEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按批次查看全部待办'}))
 await screen.findByText('原任务');await fireEvent.click(screen.getByRole('button',{name:'加载更多项目待办'}))
 expect(await screen.findByText('待办数据已变化，请刷新工作台。')).toBeVisible()
 expect(screen.getByText('原任务')).toBeVisible();expect(screen.queryByText('变化的任务')).toBeNull()
 expect(screen.queryByRole('button',{name:'加载更多项目待办'})).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}));expect(await screen.findByText('原任务')).toBeVisible()
 revoked=true;await fireEvent.click(screen.getByRole('button',{name:'加载更多项目待办'}))
 expect(await screen.findByText('部分项目权限已变化，相关待办已移除；请刷新工作台。')).toBeVisible();expect(screen.queryByText('原任务')).toBeNull()
})
it('rejects a duplicate in the first portfolio batch',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'}
 const row={project,item:{id:{value:'a'},title:'重复任务',status:'TODO',type:'TASK'},priority:'NORMAL'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/work-items'?ok({items:[],incomplete:true}):ok({items:[row,row],incomplete:false,nextCursor:null})))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,batchEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按批次查看全部待办'}))
 expect(await screen.findByText('待办数据已变化，请刷新工作台。')).toBeVisible();expect(screen.queryByText('重复任务')).toBeNull()
})
it('searches all assigned work in the selected project and can clear the server search',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'大项目'}
 const first='00000000-0000-4000-8000-000000000001'
 const row=(id:string,title:string)=>({project:summary,item:{id:{value:id},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url.includes('/projects/batches'))return ok({items:[summary],nextCursor:null,incomplete:false})
  if(url.includes('keyword='))return ok({items:url.includes(encodeURIComponent('不存在'))?[]:[row('late','隐藏的任务')],incomplete:false,nextCursor:null})
  if(url==='/api/v1/my/work-items?tenant=t&project=p')return ok({items:[row(first,'首页任务')],incomplete:false,nextCursor:first})
  throw Error('unexpected request '+url)
 }))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/大项目/}))
 await screen.findByText('首页任务')
 await fireEvent.update(screen.getByRole('textbox',{name:'搜索工作项标题或编号'}),'隐藏')
 await fireEvent.click(screen.getByRole('button',{name:'搜索项目内我的工作'}))
 expect(await screen.findByText('隐藏的任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'取消项目搜索'}))
 expect(await screen.findByText('首页任务')).toBeVisible()
 await fireEvent.update(screen.getByRole('textbox',{name:'搜索工作项标题或编号'}),'不存在')
 await fireEvent.click(screen.getByRole('button',{name:'搜索项目内我的工作'}))
 expect(await screen.findByText('当前项目搜索没有匹配的工作项。')).toBeVisible()
 await fireEvent.update(screen.getByRole('textbox',{name:'搜索工作项标题或编号'}),'')
 await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}))
 expect(await screen.findByText('首页任务')).toBeVisible();expect(screen.queryByText(/项目搜索：/)).toBeNull()
 await fireEvent.update(screen.getByRole('textbox',{name:'搜索工作项标题或编号'}),'隐藏')
 await fireEvent.click(screen.getByRole('button',{name:'搜索项目内我的工作'}));await screen.findByText('隐藏的任务')
 await fireEvent.keyDown(screen.getByRole('textbox',{name:'搜索工作项标题或编号'}),{key:'Escape'})
 expect(await screen.findByText('首页任务')).toBeVisible();expect(screen.queryByText(/项目搜索：/)).toBeNull()
 const input=screen.getByRole('textbox',{name:'搜索工作项标题或编号'});await fireEvent.update(input,'隐藏')
 await fireEvent.keyDown(input,{key:'Enter',isComposing:true});expect(screen.queryByText(/项目搜索：/)).toBeNull()
 await fireEvent.keyDown(input,{key:'Enter'});expect(await screen.findByText('隐藏的任务')).toBeVisible()
 await fireEvent.update(input,'');await fireEvent.keyDown(input,{key:'Enter'});expect(await screen.findByText('首页任务')).toBeVisible();expect(screen.queryByText(/项目搜索：/)).toBeNull()
})
it('keeps a scoped search stable while its request is in progress',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'大项目'};let finish!:(result:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true});if(url.includes('/projects/batches'))return ok({items:[summary],nextCursor:null,incomplete:false});if(url.includes('keyword='))return delayed;if(url==='/api/v1/my/work-items?tenant=t&project=p')return ok({items:[{project:summary,item:{id:{value:'00000000-0000-4000-8000-000000000001'},title:'全部任务',status:'TODO',type:'TASK'}}],incomplete:false,nextCursor:null});throw Error('unexpected '+url)}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}));await fireEvent.click(await screen.findByRole('button',{name:/大项目/}));await screen.findByText('全部任务')
 const input=screen.getByRole('textbox',{name:'搜索工作项标题或编号'});await fireEvent.update(input,'目标');await fireEvent.click(screen.getByRole('button',{name:'搜索项目内我的工作'}));expect(screen.getByRole('button',{name:'清除筛选'})).toBeDisabled();await fireEvent.keyDown(input,{key:'Escape'});expect(input).toHaveValue('目标');await fireEvent.keyDown(input,{key:'Enter'});expect(input).toHaveValue('目标')
 finish(ok({items:[],incomplete:false,nextCursor:null}));await screen.findByText('当前项目搜索没有匹配的工作项。');await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}));expect(await screen.findByText('全部任务')).toBeVisible()
})
it('discards a project response arriving after the signed-in account changes',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'原账号项目'}
 let resolveOld!:(value:ReturnType<typeof ok>)=>void
 const oldResponse=new Promise<ReturnType<typeof ok>>(resolve=>{resolveOld=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{
  if(url.includes('/projects/batches'))return ok({items:[summary],nextCursor:null,incomplete:false})
  if(url.includes('?tenant=t&project=p'))return oldResponse
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:(init.headers as Record<string,string>).Authorization==='Bearer first'})
  throw Error('unexpected request '+url)
 }))
 const view=render(PersonalPortfolio,{props:{accessToken:'first',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/原账号项目/}))
 await view.rerender({accessToken:'second',active:true,serverAggregation:true})
 resolveOld(ok({items:[{project:summary,item:{id:{value:'old'},title:'原账号私有任务',status:'TODO',type:'TASK'}}],incomplete:false}))
 expect(await screen.findByText('暂无分配给你的工作项。')).toBeVisible()
 expect(screen.queryByText('原账号私有任务')).toBeNull()
 expect(screen.queryByRole('button',{name:'返回全部项目'})).toBeNull()
})
it('refreshes all loaded project pages and drops them if permission changes during refresh',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'分页项目'}
 const first='00000000-0000-4000-8000-000000000001',second='00000000-0000-4000-8000-000000000002'
 const row=(id:string,title:string)=>({project:summary,item:{id:{value:id},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 let round=0,denied=false
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url.includes('/projects/batches'))return ok({items:[summary],nextCursor:null,incomplete:false})
  if(url==='/api/v1/my/work-items?tenant=t&project=p'){round++;return ok({items:[row(first,'第一页任务')],incomplete:false,nextCursor:first})}
  if(url.endsWith(`before=${first}`))return denied?{ok:false,status:403}:ok({items:[row(second,round>1?'第二页已更新':'第二页任务')],incomplete:false,nextCursor:null})
  throw Error('unexpected request '+url)
 }))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/分页项目/}))
 await fireEvent.click(await screen.findByRole('button',{name:'加载更多工作项'}))
 expect(await screen.findByText('第二页任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 expect(await screen.findByText('第二页已更新')).toBeVisible()
 denied=true
 await fireEvent.click(screen.getByRole('button',{name:'刷新'}))
 expect(await screen.findByRole('alert')).toBeVisible()
 expect(screen.queryByText('第一页任务')).toBeNull()
 expect(screen.queryByText('第二页已更新')).toBeNull()
})
it('loads the next project page and clears old rows if access is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const summary={project:{tenantId:{value:'t'},localId:'p'},name:'大项目'}
 const first='00000000-0000-4000-8000-000000000001',second='00000000-0000-4000-8000-000000000002'
 const row=(id:string,title:string)=>({project:summary,item:{id:{value:id},title,status:'TODO',type:'TASK'},priority:'NORMAL'})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/work-items')return ok({items:[],incomplete:true})
  if(url.includes('/projects/batches'))return ok({items:[summary],nextCursor:null,incomplete:false})
  if(url==='/api/v1/my/work-items?tenant=t&project=p')return ok({items:[row(first,'第一页任务')],incomplete:false,nextCursor:first})
  if(url.endsWith(`before=${first}`))return ok({items:[row(second,'第二页任务')],incomplete:false,nextCursor:second})
  if(url.endsWith(`before=${second}`))return {ok:false,status:403}
  throw Error('unexpected request '+url)
 }))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'按项目查询'}))
 await fireEvent.click(await screen.findByRole('button',{name:/大项目/}))
 expect(await screen.findByText('第一页任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多工作项'}))
 expect(await screen.findByText('第二页任务')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多工作项'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('项目权限已变化')
 expect(screen.queryByText('第一页任务')).toBeNull()
 expect(screen.queryByText('第二页任务')).toBeNull()
})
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
