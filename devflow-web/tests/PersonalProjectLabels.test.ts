import { render, screen, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTestReviews from '../src/components/PersonalTestReviews.vue'
import PersonalDesignReviews from '../src/components/PersonalDesignReviews.vue'
import PersonalRequirementAcceptance from '../src/components/PersonalRequirementAcceptance.vue'

afterEach(()=>vi.unstubAllGlobals())
it.each([
  {component:PersonalTestReviews, field:'review', version:'caseVersion', title:'测试用例'},
  {component:PersonalDesignReviews, field:'review', version:'artifactVersion', title:'设计成果'},
  {component:PersonalRequirementAcceptance, field:'requirement', version:'version', title:'需求验收'}
])('distinguishes same-named projects in $title rows',async({component,field,version,title})=>{
 const items=['a','b'].map((tenant,i)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},[field]:{id:`id${i}`,title:`${title}${i}`,[version]:1,status:'PENDING'}}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})}))
 render(component,{props:{accessToken:'token',active:true}})
 const first=(await screen.findByText(`${title}0`)).closest('tr')!;const second=screen.getByText(`${title}1`).closest('tr')!
 expect(within(first).getByText('同名项目 · a/p')).toBeVisible();expect(within(second).getByText('同名项目 · b/p')).toBeVisible()
})
import { fireEvent } from '@testing-library/vue'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'
import PersonalTestAssignments from '../src/components/PersonalTestAssignments.vue'

it.each([
  { component: PersonalPortfolio, kind: 'work', table: '分配给我的工作项', filter: '项目筛选' },
  { component: PersonalTestAssignments, kind: 'test', table: '待执行测试', filter: '测试项目筛选' }
])('keeps same-named $kind projects distinguishable in the table after filtering', async ({component,kind,table,filter})=>{
  const items=['a','b'].map((tenant,i)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},...(kind==='work'?{item:{id:{value:`id${i}`},title:`条目${i}`,status:'TODO',type:'TASK'}}:{assignment:{id:`id${i}`,caseId:`c${i}`,caseVersion:1,title:`条目${i}`,status:'PENDING',dueDate:null}})}))
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})}))
  render(component,{props:{accessToken:'token',active:true,serverAggregation:true}})
  await screen.findByText('条目0')
  const rows=()=>within(screen.getByRole('table',{name:table})).getAllByRole('row').slice(1)
  expect(rows()[0]).toHaveTextContent('同名项目 · a/p')
  expect(rows()[1]).toHaveTextContent('同名项目 · b/p')
  await fireEvent.update(screen.getByLabelText(filter),JSON.stringify(['b','p']))
  expect(rows()).toHaveLength(1)
  expect(rows()[0]).toHaveTextContent('同名项目 · b/p')
})
