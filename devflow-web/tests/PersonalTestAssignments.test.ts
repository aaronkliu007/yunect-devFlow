import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTestAssignments from '../src/components/PersonalTestAssignments.vue'
afterEach(() => vi.unstubAllGlobals())
it('shows current blocked test work and filters it without guessing from invalid data',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry=(id:string,title:string,outcome:unknown,blockReason?:string)=>({project,assignment:{id,caseId:id,caseVersion:1,title,dueDate:null,status:'PENDING',outcome,blockReason}});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[entry('1','环境阻塞','BLOCKED','测试环境不可用'),entry('2','未开始',null),entry('3','异常记录','FAIL')],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 expect((await screen.findByText('环境阻塞')).closest('tr')).toHaveTextContent('已阻塞');expect(screen.getByText('环境阻塞').closest('tr')).toHaveTextContent('测试环境不可用');expect(screen.getByText('异常记录').closest('tr')).toHaveTextContent('状态异常');await fireEvent.update(screen.getByLabelText('测试状态筛选'),'blocked');expect(screen.getByText('环境阻塞')).toBeVisible();expect(screen.queryByText('未开始')).not.toBeInTheDocument();expect(screen.queryByText('异常记录')).not.toBeInTheDocument()
})
it('does not label an execution with a missing result as ready',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment={id:'1',caseId:'c',caseVersion:1,title:'结果缺失',status:'PENDING',dueDate:null,executionId:'run',outcome:null};vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{project,assignment}],incomplete:false}})}));render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});expect((await screen.findByText('结果缺失')).closest('tr')).toHaveTextContent('状态异常');await fireEvent.update(screen.getByLabelText('测试状态筛选'),'ready');expect(screen.queryByText('结果缺失')).not.toBeInTheDocument()
})
it('shows assigned test work and opens the authorized project entry', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok:true, json:async()=>({ success:true, result:{ items:[{ project:{ project:{ tenantId:{value:'a'},localId:'p' },name:'项目' }, assignment:{id:'t1',caseId:'c1',caseVersion:2,title:'登录验证',dueDate:'2026-11-25',status:'PENDING'} }], incomplete:false } }) }))
  const view=render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
  await fireEvent.click(await screen.findByRole('button',{name:'处理测试 登录验证'}))
  expect((view.emitted()['open'] as unknown[][])[0]?.[0]).toMatchObject({ project:{ tenant:'a',project:'p',name:'项目' }, assignment:{id:'t1',caseId:'c1',caseVersion:2} })
})
it('does not display results returned to an old identity', async () => {
  let finish!: (value:unknown)=>void
  const delayed=new Promise(resolve=>{ finish=resolve })
  const mock=vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})})
  vi.stubGlobal('fetch',mock)
  const view=render(PersonalTestAssignments,{props:{accessToken:'old',active:true}})
  await waitFor(()=>expect(mock).toHaveBeenCalledTimes(1))
  await view.rerender({accessToken:'new'})
  finish({ok:true,json:async()=>({success:true,result:{items:[{project:{project:{tenantId:{value:'a'},localId:'p'},name:'旧项目'},assignment:{id:'old',title:'秘密'}}],incomplete:false}})})
  expect(await screen.findByText('暂无待执行的测试。')).toBeVisible()
  expect(screen.queryByText('秘密')).not.toBeInTheDocument()
})
it('renders personal test assignments in manageable batches', async () => {
  const rows=Array.from({length:51},(_,i)=>({project:{project:{tenantId:{value:'a'},localId:'p'},name:'项目'},assignment:{id:`a${i}`,caseId:`c${i}`,caseVersion:1,title:`测试用例${i}`,dueDate:null,status:'PENDING'}}))
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
  render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
  await screen.findByText('测试用例0')
  expect(screen.queryByText('测试用例50')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button',{name:'显示更多'}))
  expect(screen.getByText('测试用例50')).toBeVisible()
})
it('filters test assignments by due date using the local calendar',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
 const rows=[['逾期用例',format(-1)],['今日用例',format(0)],['未排期用例',null],['异常日期','2026-02-30']].map(([title,dueDate],index)=>({project:{project:{tenantId:{value:'a'},localId:'p'},name:'项目'},assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title,dueDate,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}})
 await screen.findByText('逾期用例');expect(screen.getByText('逾期用例').closest('tr')).toHaveTextContent('已逾期');expect(screen.getByText('今日用例').closest('tr')).toHaveTextContent('今天到期')
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'overdue');expect(screen.getByText('逾期用例')).toBeVisible();expect(screen.queryByText('今日用例')).not.toBeInTheDocument();expect(screen.queryByText('异常日期')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'unscheduled');expect(screen.getByText('未排期用例')).toBeVisible();expect(screen.queryByText('异常日期')).not.toBeInTheDocument()
 await fireEvent.update(screen.getByLabelText('测试完成日期筛选'),'invalid');expect(screen.getByText('异常日期').closest('tr')).toHaveTextContent('日期无效');expect(screen.queryByText('未排期用例')).not.toBeInTheDocument()
})
it('filters by project identity and case title without mixing same-named projects',async()=>{
 const rows=['a','b'].map((tenant,index)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title:index?'接口测试':'登录测试',dueDate:null,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:false}})}))
 render(PersonalTestAssignments,{props:{accessToken:'token',active:true}});await screen.findByText('登录测试')
 await fireEvent.update(screen.getByLabelText('测试项目筛选'),JSON.stringify(['b','p']));expect(screen.queryByText('登录测试')).not.toBeInTheDocument();expect(screen.getByText('接口测试')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('搜索测试用例'),'登录');expect(screen.getByText('没有符合条件的测试待办。')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'清除测试筛选'}));expect(screen.getByText('登录测试')).toBeVisible();expect(screen.getByText('接口测试')).toBeVisible()
})
it('offers a stable suggested order without treating invalid data as overdue',async()=>{
 const format=(offset:number)=>{const d=new Date();d.setDate(d.getDate()+offset);return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`};const project={project:{tenantId:{value:'a'},localId:'p'},name:'项目'};const rows=[['普通',null,null],['阻塞',null,'BLOCKED'],['无效日期','2026-02-30',null],['今天',format(0),null],['逾期一',format(-1),null],['状态异常',format(-1),'FAIL'],['逾期二',format(-2),null]].map(([title,dueDate,outcome],index)=>({project,assignment:{id:`a${index}`,caseId:`c${index}`,caseVersion:1,title,dueDate,status:'PENDING',outcome}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:true}})}));const view=render(PersonalTestAssignments,{props:{accessToken:'old',active:true}});await screen.findByText('普通');const titles=()=>screen.getAllByRole('row').slice(1).map(row=>row.querySelector('strong')?.textContent);expect(titles()[0]).toBe('普通');await fireEvent.update(screen.getByLabelText('测试待办排序'),'focus');expect(titles()).toEqual(['逾期一','逾期二','今天','阻塞','普通','无效日期','状态异常']);expect(screen.getByText(/当前结果可能不完整/)).toBeVisible();await fireEvent.update(screen.getByLabelText('测试状态筛选'),'blocked');expect(titles()).toEqual(['阻塞']);await fireEvent.click(screen.getByRole('button',{name:'清除测试筛选'}));expect(screen.getByLabelText('测试待办排序')).toHaveValue('original');await fireEvent.update(screen.getByLabelText('测试待办排序'),'focus');await view.rerender({accessToken:'new'});await waitFor(()=>expect(screen.getByLabelText('测试待办排序')).toHaveValue('original'))
})
