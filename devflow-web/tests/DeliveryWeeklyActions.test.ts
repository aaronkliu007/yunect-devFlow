import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import DeliveryWeeklyActions from '../src/components/DeliveryWeeklyActions.vue'
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})
it('resolves local assignees per project and searches by their names',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'a'},title:'联调任务',status:'TODO',type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}
 const fetcher=vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-12-07',timezone:'Asia/Shanghai'}:url.endsWith('/members/local-names')?{[id]:'张明'}:{items:[{project,action:{itemId:'a',version:1,item}}],incomplete:false}})}));vi.stubGlobal('fetch',fetcher)
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});expect(await screen.findByText('张明')).toBeVisible();expect(screen.queryByText(id)).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('搜索行动项'),'张明');expect(screen.getByRole('button',{name:'联调任务'})).toBeVisible()
})
it('removes only the project whose member lookup is forbidden',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',row=(project:string)=>({project:{project:{tenantId:{value:'t'},localId:project},name:project},action:{itemId:project,version:1,item:{id:{value:project},title:`任务${project}`,status:'TODO',type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}}})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/projects/denied/members/local-names')?{ok:false,status:403}:({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-12-07',timezone:'Asia/Shanghai'}:url.endsWith('/members/local-names')?{[id]:'张明'}:{items:[row('denied'),row('allowed')],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});expect(await screen.findByText('张明')).toBeVisible();await waitFor(()=>expect(screen.queryByText('任务denied')).not.toBeInTheDocument());expect(screen.getByText('任务allowed')).toBeVisible();expect(screen.getByText('部分项目、工作项或编号不可用，列表和编号查询可能不完整。')).toBeVisible()
})
it('warns that a name search can be incomplete when name resolution fails',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'a'},title:'联调任务',status:'TODO',type:'TASK',assigneeIssuer:'https://devflow.local.invalid',assigneeSubject:id}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/members/local-names')?{ok:false,status:503}:({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-12-07',timezone:'Asia/Shanghai'}:{items:[{project,action:{itemId:'a',version:1,item}}],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});expect(await screen.findByText('名称暂不可用')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索行动项'),'张明');expect(screen.getByText('部分负责人名称暂不可用，按姓名搜索的结果可能不完整。')).toBeVisible();expect(screen.queryByText('当前没有符合条件的行动项。')).toBeNull();expect(screen.queryByText(id)).not.toBeInTheDocument()
})
it('does not claim no actions when the project aggregation is incomplete',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-12-07',timezone:'Asia/Shanghai'}:{items:[],incomplete:true}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}})
 expect(await screen.findByText('部分项目、工作项或编号不可用，列表和编号查询可能不完整。')).toBeVisible()
 expect(screen.queryByText('当前没有符合条件的行动项。')).toBeNull()
})
it('uses the Beijing day boundary for action deadlines',async()=>{
 const clock=vi.spyOn(Date,'now').mockReturnValue(Date.parse('2026-12-12T15:59:00Z'))
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'a'},title:'跨日行动项',status:'TODO',type:'TASK',assigneeSubject:null}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-12-07',timezone:'Asia/Shanghai'}:{items:[{project,action:{itemId:'a',version:1,item,planAvailable:true,dueDate:'2026-12-12'}}],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await screen.findByRole('button',{name:'跨日行动项'});expect(screen.getByText('今天到期',{selector:'span'})).toHaveAttribute('title','按北京时间判断')
 clock.mockReturnValue(Date.parse('2026-12-12T16:00:00Z'));document.dispatchEvent(new Event('visibilitychange'));expect(await screen.findByText('已逾期',{selector:'span'})).toBeVisible()
})
it('finds an action by its business number without confusing similarly named items',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},make=(id:string,type:string,number:number)=>({project,publicNumber:number,action:{itemId:id,version:1,item:{id:{value:id},title:'接口问题',status:'TODO',type,assigneeSubject:null}}});vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[make('task','TASK',123),make('bug','DEFECT',456)],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});expect(await screen.findByText('TASK-00123')).toBeVisible();expect(screen.getByText('BUG-00456')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索行动项'),'123');expect(screen.getByText('TASK-00123')).toBeVisible();expect(screen.queryByText('BUG-00456')).not.toBeInTheDocument()
})
it('matches typed and unpadded number fragments consistently with the personal workbench',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},make=(id:string,type:string,number:number)=>({project,publicNumber:number,action:{itemId:id,version:1,item:{id:{value:id},title:'接口问题',status:'TODO',type,assigneeSubject:null}}})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[make('a','TASK',123),make('b','DEFECT',123),make('c','TASK',456)],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await screen.findByText('TASK-00123')
 const input=screen.getByLabelText('搜索行动项')
 await fireEvent.update(input,'TASK-000000123');expect(screen.getByText('TASK-00123')).toBeVisible();expect(screen.queryByText('BUG-00123')).toBeNull()
 await fireEvent.update(input,'23');expect(screen.getByText('TASK-00123')).toBeVisible();expect(screen.getByText('BUG-00123')).toBeVisible();expect(screen.queryByText('TASK-00456')).toBeNull()
 await fireEvent.update(input,'0');expect(screen.queryByText('TASK-00123')).toBeNull();expect(screen.queryByText('BUG-00123')).toBeNull()
})
it('filters overdue actions without treating missing plans as overdue',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item=(id:string,title:string,status:string)=>({id:{value:id},title,status,type:'TASK',assigneeSubject:null})
 const actions=[{itemId:'a',version:1,item:item('a','逾期事项','TODO'),planAvailable:true,dueDate:'2000-01-01'},{itemId:'b',version:1,item:item('b','未知计划','TODO'),planAvailable:false,dueDate:null},{itemId:'c',version:1,item:item('c','已完成事项','DONE'),planAvailable:true,dueDate:'2000-01-01'}]
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:actions.map(action=>({project,action})),incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await screen.findByRole('button',{name:'逾期事项'});await fireEvent.update(screen.getByLabelText('行动项日期筛选'),'overdue');expect(screen.getByRole('button',{name:'逾期事项'})).toBeVisible();expect(screen.queryByRole('button',{name:'未知计划'})).not.toBeInTheDocument();await fireEvent.update(screen.getByLabelText('行动项状态'),'ALL');expect(screen.queryByRole('button',{name:'已完成事项'})).not.toBeInTheDocument()
})
it('shows overdue action items only when current status and plan are known',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'a'},title:'联调',status:'TODO',type:'TASK',assigneeSubject:'小王'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[{project,action:{itemId:'a',version:1,item,planAvailable:true,dueDate:'2000-01-01'}}],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await screen.findByRole('button',{name:'联调'});expect(screen.getByText('2000-01-01')).toBeVisible();expect(screen.getByText('已逾期',{selector:'span'})).toBeVisible()
})
it('makes unavailable or unknown action items visible from the default open view',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[{project,action:{itemId:'a',version:1,item:null}}],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'查看 1 条状态未知或不可用的行动项'}));expect(screen.getByText('工作项不可用')).toBeVisible()
})
it('filters action items by the current assignee',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},item={project,action:{itemId:'a',version:1,item:{id:{value:'a'},title:'联调接口',status:'BLOCKED',type:'TASK',assigneeSubject:'小王'}}}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item],incomplete:false}})})))
 render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await screen.findByRole('button',{name:'联调接口'});await fireEvent.update(screen.getByLabelText('搜索行动项'),'小王');expect(screen.getByRole('button',{name:'联调接口'})).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索行动项'),'小李');expect(screen.queryByRole('button',{name:'联调接口'})).not.toBeInTheDocument()
})
it('opens the current action item in its authorized project',async()=>{
 const item={project:{project:{tenantId:{value:'t'},localId:'p'},name:'交付项目'},action:{itemId:'a',version:1,item:{id:{value:'a'},title:'联调接口',status:'BLOCKED',type:'TASK',assigneeSubject:'小王'}}}
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>({ok:true,json:async()=>({success:true,result:url.endsWith('/weekly-period')?{week:'2026-11-16',timezone:'Asia/Shanghai'}:{items:[item],incomplete:false}})})))
 const view=render(DeliveryWeeklyActions,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'联调接口'}));expect(view.emitted().open![0]).toEqual([{tenant:'t',project:'p',name:'交付项目'},'a',(screen.getByLabelText('行动项周期') as HTMLInputElement).value]);expect(screen.getByRole('cell',{name:'已阻塞'})).toBeVisible()
})
