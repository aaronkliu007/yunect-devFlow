import { fireEvent, render, screen, within, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'
it('filters a selected project iteration and flags unavailable iteration data',async()=>{
 const project=(id:string)=>({project:{tenantId:{value:'t'},localId:id},name:id==='p'?'项目一':'项目二'});const entry=(p:string,id:string,title:string,iterationId:string|null,iterationName:string|null,iterationAvailable:boolean)=>({project:project(p),item:{id:{value:id},title,status:'TODO',type:'TASK'},iterationId,iterationName,iterationAvailable});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('p','1','本迭代','it1','迭代一',true),entry('p','2','其他迭代','it2','迭代二',true),entry('p','3','信息未知','it3',null,false),entry('other','4','另一项目','it4','迭代一',true)],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,iterationEnabled:true}});await screen.findByText('本迭代');await fireEvent.update(screen.getByLabelText('项目筛选'),'["t","p"]');await fireEvent.update(screen.getByLabelText('个人迭代筛选'),'it1');expect(screen.getByText('本迭代')).toBeVisible();expect(screen.queryByText('其他迭代')).not.toBeInTheDocument();expect(screen.queryByText('另一项目')).not.toBeInTheDocument();expect(screen.getByText('部分迭代信息不可用，筛选结果可能不完整。')).toBeVisible();await fireEvent.update(screen.getByLabelText('项目筛选'),'');expect(screen.getByLabelText('个人迭代筛选')).toHaveValue('')
})
it('shows the current iteration and distinguishes unavailable from unassigned',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,iterationId:string|null,iterationName:string|null,iterationAvailable:boolean)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},iterationId,iterationName,iterationAvailable});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','已有迭代','i1','最新迭代',true),entry('2','无迭代',null,null,true),entry('3','迭代未知','i2',null,false)],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,iterationEnabled:true}});await screen.findByText('已有迭代');expect(within(screen.getByText('已有迭代').closest('tr')!).getByText('最新迭代')).toBeVisible();expect(within(screen.getByText('无迭代').closest('tr')!).getByText('未设置')).toBeVisible();expect(within(screen.getByText('迭代未知').closest('tr')!).getByText('暂不可用')).toBeVisible()
})

afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); sessionStorage.clear() })

it('shows the current blocker without attributing stale reasons to other statuses',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,blockReason?:unknown)=>({project,item:{id:{value:id},title,status,type:'TASK'},blockReason});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','等待依赖','BLOCKED','客户接口尚未开放'),entry('2','历史无原因','BLOCKED',null),entry('3','已经恢复','IN_PROGRESS','过期原因')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('等待依赖');expect(within(screen.getByText('等待依赖').closest('tr')!).getByText('客户接口尚未开放')).toBeVisible();expect(within(screen.getByText('历史无原因').closest('tr')!).getByText('阻塞原因暂不可用')).toBeVisible();expect(within(screen.getByText('已经恢复').closest('tr')!).queryByText('过期原因')).not.toBeInTheDocument()
})

it('keeps work of unknown type visible without classifying it as a task',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,type?:string)=>({project,item:{id:{value:id},title,status:'TODO',type}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','类型缺失'),entry('2','异常类型','OTHER'),entry('3','真实任务','TASK'),entry('4','真实缺陷','DEFECT')],incomplete:false}})}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('类型缺失');expect(within(screen.getByText('类型缺失').closest('tr')!).getByText('类型未知')).toBeVisible();expect(within(screen.getByText('异常类型').closest('tr')!).getByText('类型未知')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项类型筛选'),'TASK');expect(screen.getByText('真实任务')).toBeVisible();expect(screen.queryByText('类型缺失')).not.toBeInTheDocument();expect(screen.queryByText('异常类型')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('工作项类型筛选'),'DEFECT');expect(screen.getByText('真实缺陷')).toBeVisible()
})
it('treats missing and unrecognized priorities as unknown and sorts them last',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string,title:string,priority?:string)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},priority});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','异常优先级','OTHER'),entry('2','紧急任务','URGENT'),entry('3','未提供优先级'),entry('4','保留字段名','toString')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('异常优先级');expect(within(screen.getByText('异常优先级').closest('tr')!).getByText('未知')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项排序'),'priority');expect(within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]).toHaveTextContent('紧急任务');await fireEvent.update(screen.getByLabelText('优先级筛选'),'UNKNOWN');expect(screen.getByText('异常优先级')).toBeVisible();expect(screen.getByText('未提供优先级')).toBeVisible();expect(screen.getByText('保留字段名')).toBeVisible();expect(screen.queryByText('紧急任务')).not.toBeInTheDocument()
})

it('manually reorders visible items without losing hidden items from the saved order',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,rank:number)=>({project,item:{id:{value:id},title,status,type:'TASK'},deferred:false,manualRank:rank});const rows=[entry('1','工作一','TODO',0),entry('2','隐藏的已完成','DONE',1),entry('3','工作二','TODO',2)];let saved=rows;const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/work-items')return ok({items:saved,incomplete:false,deferredIncomplete:false,orderRevision:0,orderIncomplete:false});const payload=JSON.parse(options!.body as string);saved=payload.items.map((key:{id:string},index:number)=>({...rows.find(row=>row.item.id.value===key.id)!,manualRank:index}));return ok(1)});vi.stubGlobal('fetch',fetcher);render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,orderEnabled:true}});await screen.findByText('工作一');await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');const move=screen.getByRole('button',{name:'上移 工作二'});move.focus();await fireEvent.click(move);await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(3));const request=JSON.parse(fetcher.mock.calls[1]![1]!.body as string);expect(request.items.map((x:{id:string})=>x.id)).toEqual(['3','2','1']);expect(await screen.findByText('工作二')).toBeVisible();const visible=within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row').slice(1);expect(visible[0]).toHaveTextContent('工作二');await waitFor(()=>expect(screen.getByRole('button',{name:'下移 工作二'})).toHaveFocus())
})
it('does not allow manual changes when portfolio or order data is incomplete',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'任务',status:'TODO',type:'TASK'},manualRank:null}],incomplete:true,orderRevision:0,orderIncomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,orderEnabled:true}});await screen.findByRole('button',{name:'处理 任务'});await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');expect(screen.getByRole('button',{name:'上移 任务'})).toBeDisabled();expect(screen.getByText('数据不完整，暂不能调整个人顺序。')).toBeVisible()})
it('recovers an uncertain manual order with the same request and reloads authoritative data',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string,title:string,rank:number)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},manualRank:rank}),initial={items:[entry('1','任务一',0),entry('2','任务二',1)],incomplete:false,orderRevision:0,orderIncomplete:false},latest={...initial,items:[entry('2','任务二',0),entry('1','任务一',1)],orderRevision:1};const ok=(value:unknown)=>({ok:true,json:async()=>({success:true,result:value})});const fetcher=vi.fn().mockResolvedValueOnce(ok(initial)).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(initial)).mockResolvedValueOnce(ok(1)).mockResolvedValueOnce(ok(latest));vi.stubGlobal('fetch',fetcher);const props={accessToken:token,active:true,serverAggregation:true,orderEnabled:true};const view=render(PersonalPortfolio,{props});await screen.findByText('任务一');await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');await fireEvent.click(screen.getByRole('button',{name:'上移 任务二'}));expect(await screen.findByRole('button',{name:'重试排序'})).toBeVisible();const body=fetcher.mock.calls[1]![1].body;view.unmount();render(PersonalPortfolio,{props});expect(await screen.findByRole('button',{name:'重试排序'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'重试排序'}));await waitFor(()=>expect(fetcher).toHaveBeenCalledTimes(5));expect(fetcher.mock.calls[3]![1].body).toEqual(body);await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');await waitFor(()=>expect(within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]).toHaveTextContent('任务二'))})
it('blocks additional moves on a concurrent order conflict until refreshed',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string,title:string,rank:number)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},manualRank:rank});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[entry('1','任务一',0),entry('2','任务二',1)],incomplete:false,orderRevision:0,orderIncomplete:false}})}).mockResolvedValueOnce({ok:false,status:409}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,orderEnabled:true}});await screen.findByText('任务一');await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');await fireEvent.click(screen.getByRole('button',{name:'上移 任务二'}));expect(await screen.findByText('排序或工作项已变化，请刷新后重试。')).toBeVisible();expect(screen.getByRole('button',{name:'上移 任务二'})).toBeDisabled()})
it('keeps the expanded list visible after reordering',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let rows=Array.from({length:51},(_,i)=>({project,item:{id:{value:`${i}`},title:`任务${i}`,status:'TODO',type:'TASK'},manualRank:i}));const ok=(value:unknown)=>({ok:true,json:async()=>({success:true,result:value})});vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/work-items')return ok({items:rows,incomplete:false,orderRevision:0,orderIncomplete:false});const order=JSON.parse(options!.body as string).items as {id:string}[];rows=order.map((key,index)=>({...rows.find(row=>row.item.id.value===key.id)!,manualRank:index}));return ok(1)}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,orderEnabled:true}});await screen.findByText('任务0');await fireEvent.update(screen.getByLabelText('工作项排序'),'manual');await fireEvent.click(screen.getByRole('button',{name:'显示更多'}));await fireEvent.click(screen.getByRole('button',{name:'上移 任务50'}));await waitFor(()=>expect(screen.getByRole('button',{name:'上移 任务50'})).toBeEnabled())})

it('moves an assigned work item to later and restores it without changing work status',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const state:Record<string,boolean>={'1':false,'2':true};const entry=(id:string,title:string)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},deferred:state[id]});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/work-items')return {ok:true,json:async()=>({success:true,result:{items:[entry('1','当前工作'),entry('2','延后工作')],incomplete:false,deferredIncomplete:false}})};const desired=JSON.parse(options!.body as string).deferred;state['1']=desired;return {ok:true,json:async()=>({success:true,result:desired})}});vi.stubGlobal('fetch',fetcher);render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,deferEnabled:true}});await screen.findByText('当前工作');expect(screen.queryByText('延后工作')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'稍后处理 当前工作'}));await screen.findByText('当前筛选条件下没有工作项。');await fireEvent.click(screen.getByRole('button',{name:'稍后处理'}));expect(screen.getByText('当前工作')).toBeVisible();expect(screen.getByText('延后工作')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'恢复待办 当前工作'}));await waitFor(()=>expect(screen.queryByText('当前工作')).not.toBeInTheDocument());await fireEvent.click(screen.getByRole('button',{name:'未完成'}));expect(await screen.findByText('当前工作')).toBeVisible();expect(fetcher.mock.calls[1]?.[1]?.method).toBe('PUT');expect(JSON.parse(fetcher.mock.calls[1]?.[1]?.body as string)).toMatchObject({deferred:true,requestId:expect.any(String)})
})
it('keeps items visible and disables changes when later markers are unavailable',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'标记未知',status:'TODO',type:'TASK'},deferred:null}],incomplete:false,deferredIncomplete:true}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,deferEnabled:true}});expect(await screen.findByText('标记未知')).toBeVisible();expect(screen.getByText('稍后处理标记暂不可用，请刷新后重试。')).toBeVisible();expect(screen.getByRole('button',{name:'稍后处理 标记未知'})).toBeDisabled()})
it('recovers an uncertain operation after refresh and retries the identical request',async()=>{const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},result={items:[{project,item:{id:{value:'1'},title:'我的任务',status:'TODO',type:'TASK'},deferred:false}],incomplete:false,deferredIncomplete:false};const ok=(value:unknown)=>({ok:true,json:async()=>({success:true,result:value})});const fetcher=vi.fn().mockResolvedValueOnce(ok(result)).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(result)).mockResolvedValueOnce(ok(true)).mockResolvedValueOnce(ok({...result,items:result.items.map(item=>({...item,deferred:true}))}));vi.stubGlobal('fetch',fetcher);const props={accessToken:token,active:true,serverAggregation:true,deferEnabled:true};const view=render(PersonalPortfolio,{props});await screen.findByText('我的任务');await fireEvent.click(screen.getByRole('button',{name:'稍后处理 我的任务'}));expect(await screen.findByRole('button',{name:'重试核对'})).toBeVisible();const body=fetcher.mock.calls[1]![1].body;view.unmount();render(PersonalPortfolio,{props});await screen.findByText('我的任务');expect(screen.getByRole('button',{name:'稍后处理 我的任务'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'重试核对'}));await waitFor(()=>expect(screen.queryByText('我的任务')).not.toBeInTheDocument());expect(fetcher.mock.calls[3]![1].body).toEqual(body)})
it('removes project data if a mark is rejected after reassignment or revocation',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'原任务',status:'TODO',type:'TASK'},deferred:false}],incomplete:false}})}).mockResolvedValueOnce({ok:false,status:403}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,deferEnabled:true}});await screen.findByText('原任务');await fireEvent.click(screen.getByRole('button',{name:'稍后处理 原任务'}));expect(await screen.findByText('任务或项目权限已变化，请刷新工作台。')).toBeVisible();expect(screen.queryByText('原任务')).not.toBeInTheDocument();expect(screen.getByRole('button',{name:'刷新'})).toBeEnabled()})
it('does not expose another identity’s pending marker request',async()=>{const token=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`;const key=`devflow:pending-deferred:${JSON.stringify(['issuer','alice'])}`;sessionStorage.setItem(key,JSON.stringify({tenant:'t',project:'p',id:'secret',deferred:true,requestId:'request'}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false,deferredIncomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:token('bob'),active:true,serverAggregation:true,deferEnabled:true}});await screen.findByText('暂无分配给你的工作项。');expect(screen.queryByRole('button',{name:'重试核对'})).not.toBeInTheDocument();expect(sessionStorage.getItem(key)).not.toBeNull()})

it('offers explainable priority ordering without treating missing or invalid data as overdue',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,priority?:string,dueDate?:string|null)=>({project,item:{id:{value:id},title,status,type:'TASK'},priority,dueDate});const entries=[entry('1','未排期','TODO'),entry('2','已完成','DONE','URGENT','2026-11-01'),entry('3','高优先级','TODO','HIGH'),entry('4','阻塞任务','BLOCKED'),entry('5','今天任务','TODO',undefined,'2026-11-20'),entry('6','逾期任务','TODO',undefined,'2026-11-19'),entry('7','紧急任务','TODO','URGENT'),entry('8','异常日期','TODO',undefined,'2026-02-30')];vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:entries,incomplete:true}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('未排期');await fireEvent.click(screen.getByRole('button',{name:'全部'}));await fireEvent.update(screen.getByLabelText('工作项排序'),'focus');const rows=within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row').slice(1).map(row=>row.textContent ?? '');const names=entries.map(e=>e.item.title);expect(rows.map(row=>names.find(name=>row.includes(name)))).toEqual(['逾期任务','今天任务','阻塞任务','紧急任务','高优先级','未排期','异常日期','已完成']);expect(screen.getByText('排序依据：逾期、今天到期、阻塞、紧急、高优先级；已完成置后（按本机日期）。')).toBeVisible();expect(screen.getByText('部分项目或工作项未能汇总，当前结果可能不完整。')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项类型筛选'),'DEFECT');expect(screen.queryByText('逾期任务')).not.toBeInTheDocument()
})
it('reorders suggested work when the local day changes',async()=>{const clock=vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'次日到期',status:'TODO',type:'TASK'},dueDate:'2026-11-21'},{project,item:{id:{value:'2'},title:'紧急任务',status:'TODO',type:'TASK'},priority:'URGENT'}],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('次日到期');await fireEvent.update(screen.getByLabelText('工作项排序'),'focus');const first=()=>within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]!.textContent;expect(first()).toContain('紧急任务');clock.mockReturnValue(new Date(2026,10,21,12).getTime());await fireEvent(document,new Event('visibilitychange'));expect(first()).toContain('次日到期')})
it('puts invalid completion dates after real dates when sorting by date',async()=>{const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,dueDate:string)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},dueDate});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','无效日期','2026-02-30'),entry('2','有效日期','2026-12-01')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('无效日期');expect(within(screen.getByText('无效日期').closest('tr')!).getByText('日期无效')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作项排序'),'due');expect(within(screen.getByRole('table',{name:'分配给我的工作项'})).getAllByRole('row')[1]).toHaveTextContent('有效日期')})

it('quickly filters personal work by actual workflow state',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string)=>({project,item:{id:{value:id},title,status,type:'TASK'}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','未开始','TODO'),entry('2','研发中','IN_PROGRESS'),entry('3','等依赖','BLOCKED'),entry('4','待验收复测','READY_FOR_TEST'),entry('5','已结束','DONE')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('研发中');await fireEvent.click(screen.getByRole('button',{name:'已阻塞'}));expect(screen.getByText('等依赖')).toBeVisible();expect(screen.queryByText('研发中')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'待复测'}));expect(screen.getByText('待验收复测')).toBeVisible();expect(screen.queryByText('等依赖')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'进行中'}));expect(screen.getByText('研发中')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'待处理'}));expect(screen.getByText('未开始')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}));expect(screen.getByText('研发中')).toBeVisible();expect(screen.queryByText('已结束')).not.toBeInTheDocument()
})
it('marks and filters deadlines without flagging completed or undated work',async()=>{
 vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,status:string,dueDate:string|null)=>({project,item:{id:{value:id},title,status,type:'TASK'},dueDate});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','待处理逾期','TODO','2026-11-19'),entry('2','今天任务','IN_PROGRESS','2026-11-20'),entry('3','未来任务','TODO','2026-11-21'),entry('4','未知日期','TODO',null),entry('5','已完成旧任务','DONE','2026-11-19'),entry('6','异常日期','TODO','2026-02-30')],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('待处理逾期');expect(within(screen.getByText('待处理逾期').closest('tr')!).getByText('已逾期')).toBeVisible();expect(within(screen.getByText('今天任务').closest('tr')!).getByText('今天到期')).toBeVisible();expect(within(screen.getByText('异常日期').closest('tr')!).queryByText('已逾期')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'overdue');expect(screen.getByText('待处理逾期')).toBeVisible();expect(screen.queryByText('今天任务')).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'today');expect(screen.getByText('今天任务')).toBeVisible();await fireEvent.update(screen.getByLabelText('完成日期筛选'),'unscheduled');expect(screen.getByText('未知日期')).toBeVisible();expect(screen.queryByText('异常日期')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'全部'}));await fireEvent.update(screen.getByLabelText('完成日期筛选'),'all');expect(within(screen.getByText('已完成旧任务').closest('tr')!).queryByText('已逾期')).not.toBeInTheDocument();vi.restoreAllMocks()
})
it('refreshes the deadline when the page becomes visible on a new day',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(new Date(2026,10,20,12).getTime());const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'明日任务',status:'TODO',type:'TASK'},dueDate:'2026-11-21'}],incomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true}});await screen.findByText('明日任务');const row=screen.getByText('明日任务').closest('tr')!;expect(within(row).queryByText('今天到期')).not.toBeInTheDocument();clock.mockReturnValue(new Date(2026,10,21,12).getTime());await fireEvent(document,new Event('visibilitychange'));expect(await within(row).findByText('今天到期')).toBeVisible()
})

it('sorts and filters using actual priority and planned dates, leaving unknown dates last', async () => {
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const entry = (id: string, title: string, priority?: string, dueDate?: string | null) => ({ project, item: { id: { value: id }, title, status: 'TODO', type: 'TASK' }, priority, dueDate })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [entry('1', '未排期', 'URGENT', null), entry('2', '较晚', 'LOW', '2026-12-10'), entry('3', '较早', 'HIGH', '2026-12-01'), entry('4', '未知计划')], incomplete: false } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  await screen.findByText('较早')
  const rows = () => within(screen.getByRole('table', { name: '分配给我的工作项' })).getAllByRole('row').slice(1).map(row => row.textContent ?? '')
  await fireEvent.update(screen.getByLabelText('工作项排序'), 'due')
  expect(rows().map(row => ['未排期', '较晚', '较早', '未知计划'].find(title => row.includes(title)))).toEqual(['较早', '较晚', '未排期', '未知计划'])
  await fireEvent.update(screen.getByLabelText('工作项排序'), 'priority')
  expect(rows().map(row => ['未排期', '较晚', '较早', '未知计划'].find(title => row.includes(title)))).toEqual(['未排期', '较早', '较晚', '未知计划'])
  await fireEvent.update(screen.getByLabelText('优先级筛选'), 'HIGH')
  expect(screen.getByText('较早')).toBeVisible()
  expect(screen.queryByText('未知计划')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  expect(screen.getByText('未知计划')).toBeVisible()
})

it('uses server-side portfolio aggregation when the server advertises it', async () => {
  const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [{ project: { project: { tenantId: { value: 't' }, localId: 'p' }, name: '交付项目' }, item: { id: { value: 'i' }, title: '服务端待办', status: 'TODO', type: 'TASK' }, priority: 'HIGH', dueDate: '2026-12-01' }], incomplete: false } }) })
  vi.stubGlobal('fetch', fetchMock)
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true, serverAggregation: true } })
  expect(await screen.findByText('服务端待办')).toBeVisible()
  expect(screen.getByRole('cell', { name: /^交付项目/ })).toBeVisible()
  expect(screen.getByRole('cell', { name: '高' })).toBeVisible()
  expect(screen.getByRole('cell', { name: '2026-12-01' })).toBeVisible()
  expect(fetchMock).toHaveBeenCalledTimes(1)
  expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/v1/my/work-items')
})

it('shows work across projects without requiring a current project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '交付项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: 'i' }, title: '完成接口', status: 'TODO', type: 'TASK' }], nextCursor: null })
  }))
  const view = render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('完成接口')).toBeVisible()
  expect(screen.getByRole('cell', { name: /^交付项目/ })).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '处理 完成接口' }))
  expect(view.emitted('open')).toEqual([[expect.objectContaining({ id: { value: 'i' }, project: expect.objectContaining({ tenant: 't', project: 'p' }) })]])
})
it('does not display a late portfolio response after the account changes', async () => {
  let finish!: (result: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({ items: [], incomplete: false })))
  const view = render(PersonalPortfolio, { props: { accessToken: 'old', active: true } })
  await view.rerender({ accessToken: 'new' })
  expect(await screen.findByText('暂无分配给你的工作项。')).toBeVisible()
  finish(ok({ items: [{ id: { value: 'old' } }], incomplete: false }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.getByText('暂无分配给你的工作项。')).toBeVisible()
})
it('shows an incomplete result rather than an empty-state claim when discovery is incomplete', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, json: async () => ({ success: true, result: { items: [], incomplete: true } }) }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText(/当前结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('暂无分配给你的工作项。')).not.toBeInTheDocument()
})
it('shows unfinished work first and lets the user inspect completed work', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: '1' }, title: '进行中的任务', status: 'IN_PROGRESS' }, { id: { value: '2' }, title: '已经完成的任务', status: 'DONE' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('进行中的任务')).toBeVisible()
  expect(screen.queryByText('已经完成的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '已完成' }))
  expect(screen.getByText('已经完成的任务')).toBeVisible()
  expect(screen.queryByText('进行中的任务')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '全部' }))
  expect(screen.getByText('进行中的任务')).toBeVisible()
})
it('renders a bounded number of rows and lets the user show more', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const rows = Array.from({ length: 51 }, (_, index) => ({ id: { value: String(index) }, title: `任务 ${index}`, status: 'TODO' }))
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: rows, nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('任务 0')).toBeVisible()
  expect(screen.queryByText('任务 50')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '显示更多' }))
  expect(screen.getByText('任务 50')).toBeVisible()
})

it('filters personal work by exact project, type, title and completion status', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p1' }, name: '数据项目' }, { project: { localId: 'p2' }, name: '测试项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.includes('/projects/p1/')) return ok({ items: [{ id: { value: '1' }, title: '修复授权接口', status: 'TODO', type: 'DEFECT' }, { id: { value: '2' }, title: '授权开发', status: 'DONE', type: 'TASK' }], nextCursor: null })
    return ok({ items: [{ id: { value: '3' }, title: '修复登录接口', status: 'TODO', type: 'DEFECT' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  expect(await screen.findByText('修复授权接口')).toBeVisible()
  await fireEvent.update(screen.getByLabelText('项目筛选'), JSON.stringify(['t', 'p1']))
  await fireEvent.update(screen.getByLabelText('工作项类型筛选'), 'DEFECT')
  await fireEvent.update(screen.getByLabelText('搜索工作项标题'), '授权')
  expect(screen.getByText('修复授权接口')).toBeVisible()
  expect(screen.queryByText('修复登录接口')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: '已完成' }))
  expect(screen.getByText('当前筛选条件下没有工作项。')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '清除筛选' }))
  expect(screen.getByText('修复登录接口')).toBeVisible()
  expect(screen.getByText('修复授权接口')).toBeVisible()
})

it('does not claim a complete empty result when portfolio discovery was incomplete', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: true })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    return ok({ items: [{ id: { value: '1' }, title: '现有事项', status: 'TODO' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  await screen.findByText('现有事项')
  await fireEvent.update(screen.getByLabelText('搜索工作项标题'), '不存在')
  expect(screen.getByText(/当前结果可能不完整/)).toBeVisible()
  expect(screen.queryByText('当前筛选条件下没有工作项。')).not.toBeInTheDocument()
})

it('distinguishes projects with the same name from different organizations', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 'a' } }, { id: { value: 'b' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '同名项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    const tenant = path.includes('/tenants/a/') ? 'a' : 'b'
    return ok({ items: [{ id: { value: tenant }, title: `任务 ${tenant}`, status: 'TODO' }], nextCursor: null })
  }))
  render(PersonalPortfolio, { props: { accessToken: 'token', active: true } })
  await screen.findByText('任务 a')
  expect(screen.getByRole('option', { name: '同名项目 · a/p' })).toBeInTheDocument()
  expect(screen.getByRole('option', { name: '同名项目 · b/p' })).toBeInTheDocument()
  await fireEvent.update(screen.getByLabelText('项目筛选'), JSON.stringify(['a', 'p']))
  expect(screen.getByText('任务 a')).toBeVisible()
  expect(screen.queryByText('任务 b')).not.toBeInTheDocument()
})
it('applies a saved project and status filter to the authorized live portfolio',async()=>{const project=(p:string)=>({project:{tenantId:{value:'t'},localId:p},name:`项目${p}`});const entry=(p:string,id:string)=>({project:project(p),item:{id:{value:id},title:`任务${id}`,status:'TODO',type:'TASK'},priority:'HIGH'});const view={id:'view-1',name:'项目一待办',filters:{status:'TODO',tenant:'t',project:'p1',type:'TASK',priority:'HIGH',deadline:'all',sort:'original',keyword:''}};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/work-item-views')?ok({revision:1,items:[view],incomplete:false}):ok({items:[entry('p1','一'),entry('p2','二')],incomplete:false})));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,savedViewsEnabled:true}});await screen.findByText('任务二');await screen.findByRole('option',{name:'项目一待办'});await fireEvent.update(screen.getByLabelText('个人视图'),'view-1');expect(screen.getByText('任务一')).toBeVisible();expect(screen.queryByText('任务二')).not.toBeInTheDocument();expect(screen.getByLabelText('项目筛选')).toHaveValue(JSON.stringify(['t','p1']));expect(screen.getByRole('button',{name:'待处理'})).toHaveAttribute('aria-pressed','true')})
it('restores an iteration saved view without broadening missing iterations',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const item={project,item:{id:{value:'1'},title:'当前任务',status:'TODO',type:'TASK'},iterationAvailable:true,iterationId:'i1',iterationName:'迭代一'};const view={id:'v1',name:'历史迭代',filters:{status:'all',tenant:'t',project:'p',type:'ALL',priority:'ALL',deadline:'all',sort:'original',keyword:'',iterationId:'missing'}};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/work-item-views')?ok({revision:1,items:[view],incomplete:false}):ok({items:[item],incomplete:false})));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,savedViewsEnabled:true,iterationEnabled:true,savedIterationEnabled:true}});await screen.findByText('当前任务');await screen.findByRole('option',{name:'历史迭代'});await fireEvent.update(screen.getByLabelText('个人视图'),'v1');expect(screen.getByLabelText('个人迭代筛选')).toHaveValue('missing');expect(screen.queryByText('当前任务')).not.toBeInTheDocument();expect(screen.getByRole('option',{name:'该迭代当前没有可用工作项'})).toBeVisible()
})
it('does not claim there are no matches when iteration data is unavailable',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const item={project,item:{id:{value:'1'},title:'待核对任务',status:'TODO',type:'TASK'},iterationAvailable:false,iterationId:'i1',iterationName:null};const view={id:'v1',name:'迭代视图',filters:{status:'all',tenant:'t',project:'p',type:'ALL',priority:'ALL',deadline:'all',sort:'original',keyword:'',iterationId:'i1'}};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/work-item-views')?ok({revision:1,items:[view],incomplete:false}):ok({items:[item],incomplete:false})));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,savedViewsEnabled:true,iterationEnabled:true,savedIterationEnabled:true}});await screen.findByRole('option',{name:'迭代视图'});await fireEvent.update(screen.getByLabelText('个人视图'),'v1');expect(await screen.findByText('部分迭代信息不可用，筛选结果可能不完整。')).toBeVisible();expect(screen.queryByText('当前筛选条件下没有工作项。')).not.toBeInTheDocument()
})

it('shows and filters assignment acknowledgement without treating unknown as pending',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const entry=(id:string,title:string,acknowledged:boolean|null)=>({project,item:{id:{value:id},title,status:'TODO',type:'TASK'},acknowledged});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','待办任务',false),entry('2','已确认任务',true),entry('3','历史任务',null)],incomplete:false,acknowledgementIncomplete:false}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true}});await screen.findByText('待办任务');expect(within(screen.getByText('待办任务').closest('tr')!).getByText('待接手')).toBeVisible();expect(within(screen.getByText('历史任务').closest('tr')!).getByText('接手状态未知')).toBeVisible();await fireEvent.update(screen.getByLabelText('接手状态筛选'),'pending');expect(screen.getByText('待办任务')).toBeVisible();expect(screen.queryByText('已确认任务')).not.toBeInTheDocument();expect(screen.queryByText('历史任务')).not.toBeInTheDocument();
})

it('does not claim an empty filtered result when acknowledgement data is unavailable',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,item:{id:{value:'1'},title:'待核对任务',status:'TODO',type:'TASK'},acknowledged:null}],incomplete:false,acknowledgementIncomplete:true}})}));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true}});await screen.findByText('待核对任务');await fireEvent.update(screen.getByLabelText('接手状态筛选'),'pending');expect(screen.getByText('部分接手状态暂不可用，请刷新后重试。')).toBeVisible();expect(screen.queryByText('当前筛选条件下没有工作项。')).not.toBeInTheDocument();
})

it('does not silently save a view without its selected acknowledgement filter',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/work-item-views')?ok({revision:1,items:[],incomplete:false}):ok({items:[{project,item:{id:{value:'1'},title:'示例任务',status:'TODO',type:'TASK'},acknowledged:false}],incomplete:false,acknowledgementIncomplete:false})));render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true,savedViewsEnabled:true}});await screen.findByText('示例任务');await screen.findByRole('button',{name:'保存视图'});await fireEvent.update(screen.getByLabelText('接手状态筛选'),'pending');expect(screen.getByRole('button',{name:'保存视图'})).toBeDisabled();expect(screen.getByRole('button',{name:'保存视图'})).toHaveAttribute('title','接手状态筛选暂不支持保存为视图');
})

it('saves and reapplies a view with acknowledgement filtering',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let snapshot:{revision:number;items:any[];incomplete:boolean}={revision:0,items:[],incomplete:false};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url.endsWith('/work-item-views')){if(!options || options.method==='GET')return ok(snapshot);const body=JSON.parse(options.body as string);snapshot={revision:1,items:[body.view],incomplete:false};return ok(1)}return ok({items:[{project,item:{id:{value:'1'},title:'待接任务',status:'TODO',type:'TASK'},acknowledged:false},{project,item:{id:{value:'2'},title:'已接任务',status:'TODO',type:'TASK'},acknowledged:true}],incomplete:false,acknowledgementIncomplete:false})});vi.stubGlobal('fetch',fetcher);render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true,savedViewsEnabled:true,savedAcknowledgementEnabled:true}});await screen.findByText('待接任务');await fireEvent.update(screen.getByLabelText('接手状态筛选'),'pending');await fireEvent.click(screen.getByRole('button',{name:'保存视图'}));await fireEvent.update(screen.getByLabelText('视图名称'),'待接手视图');await fireEvent.click(screen.getByRole('button',{name:'确认保存'}));await screen.findByRole('option',{name:'待接手视图'});expect(snapshot.items[0].filters.acknowledgement).toBe('pending');await fireEvent.update(screen.getByLabelText('接手状态筛选'),'all');await fireEvent.update(screen.getByLabelText('个人视图'),snapshot.items[0].id);expect(screen.getByLabelText('接手状态筛选')).toHaveValue('pending');expect(screen.queryByText('已接任务')).not.toBeInTheDocument();
})
