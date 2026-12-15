import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ReleaseRequirementTestEvidence from '../src/components/ReleaseRequirementTestEvidence.vue'
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},active:true,versionId:'v',requirements:[{id:'r',version:2,title:'客户登录'}]}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('shows plan-specific evidence for the exact requirement version',async()=>{
 const fetcher=vi.fn(async(_url:string)=>ok({plannedCases:2,pending:1,blocked:0,passed:1,failed:1,skipped:0,cancelled:0,unknown:0}));vi.stubGlobal('fetch',fetcher)
 const view=render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}))
 expect(await screen.findByText(/计划用例 2 · 待执行 1 · 通过 1 · 失败 1/)).toBeVisible()
 expect(fetcher.mock.calls[0]![0]).toContain('/versions/v/requirements/r/test-evidence?requirementVersion=2')
 await fireEvent.click(screen.getByRole('button',{name:'客户登录'}));expect(view.emitted('open')?.[0]).toEqual([{id:'r',version:2,title:'客户登录'}])
})
it('leaves the batch incomplete after failure and retries',async()=>{
 let calls=0;vi.stubGlobal('fetch',vi.fn(async()=>++calls===1?{ok:false,status:503}:ok({plannedCases:0,pending:0,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})))
 render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));expect(await screen.findByRole('alert')).toHaveTextContent('暂不可用');expect(screen.getByText('已核对 0 / 1 项需求')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'继续核对测试执行'}));expect(await screen.findByText(/计划用例 0/)).toBeVisible()
})
it('clears evidence after access is revoked',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})));const view=render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText('客户登录')).toBeNull()
})
it('opens execution details and follows a result while retaining plan context',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/assignments?')?ok({items:[{id:'a',planId:'p1',planTitle:'回归计划',caseId:'c1',caseVersion:1,caseTitle:'登录失败',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'COMPLETED',executionId:'e1',result:'FAIL'}],nextCursor:null}):ok({plannedCases:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})))
 const view=render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 客户登录'}))
 expect(await screen.findByText('回归计划')).toBeVisible();expect(screen.getByText('tester')).toBeVisible();expect(screen.getByRole('button',{name:'查看测试结果 登录失败'}).parentElement).toHaveTextContent('失败')
 await fireEvent.click(screen.getByRole('button',{name:'查看测试结果 登录失败'}));expect(view.emitted('open-execution')?.[0]).toEqual([{caseId:'c1',executionId:'e1',planId:'p1'}])
})
it('clears summary and detail when access is revoked while opening assignments',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/assignments?')?{ok:false,status:403}:ok({plannedCases:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})))
 const view=render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 客户登录'}))
 await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByText('客户登录')).toBeNull()
})
it('opens the assigned case snapshot even when no result exists',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/assignments?')?ok({items:[{id:'a',planId:'p1',planTitle:'回归计划',caseId:'c1',caseVersion:3,caseTitle:'待执行用例',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'PENDING',executionId:null,result:null}],nextCursor:null}):ok({plannedCases:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})))
 const view=render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 客户登录'}));await fireEvent.click(await screen.findByRole('button',{name:'查看用例 待执行用例'}))
 expect(view.emitted('open-case')?.[0]).toEqual([{caseId:'c1',caseVersion:3,planId:'p1'}]);expect(screen.queryByRole('button',{name:'查看测试结果 待执行用例'})).toBeNull()
})
it('offers execution only for the current assignee with test permission',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'tester'}))}.signature`
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/assignments?')?ok({items:[{id:'a',planId:'p1',planTitle:'回归计划',caseId:'c1',caseVersion:3,caseTitle:'我的用例',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'PENDING',executionId:null,result:null},{id:'b',planId:'p1',planTitle:'回归计划',caseId:'c2',caseVersion:1,caseTitle:'别人的用例',assigneeIssuer:'issuer',assigneeSubject:'other',status:'PENDING',executionId:null,result:null}],nextCursor:null}):ok({plannedCases:2,pending:2,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})))
 const view=render(ReleaseRequirementTestEvidence,{props:{...props,accessToken:token,selection:{...props.selection,permissions:['VIEW','EXECUTE_TESTS']}}});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 客户登录'}))
 await fireEvent.click(await screen.findByRole('button',{name:'处理我的测试 我的用例'}));expect(view.emitted('open-assignment')?.[0]).toEqual([{assignmentId:'a',planId:'p1'}]);expect(screen.queryByRole('button',{name:'处理我的测试 别人的用例'})).toBeNull()
})
it('identifies blocked tests and rejects inconsistent counts',async()=>{
 let blocked=2
 vi.stubGlobal('fetch',vi.fn(async()=>ok({plannedCases:1,pending:1,blocked,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})))
 render(ReleaseRequirementTestEvidence,{props});await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}));expect(await screen.findByRole('alert')).toHaveTextContent('暂不可用')
 blocked=1;await fireEvent.click(screen.getByRole('button',{name:'继续核对测试执行'}));expect(await screen.findByText(/待执行 1（阻塞 1）/)).toBeVisible()
})

it('shows the failure and retest explanations inside a release review', async () => {
  const assignment = {caseId:'c', caseTitle:'回执验收', caseVersion:1, assigneeIssuer:'issuer', assigneeSubject:'qa', status:'COMPLETED'}
  const attempts = [
    {...assignment, id:'a', planId:'p1', planTitle:'首轮验收', executionId:'e1', result:'FAIL', notes:'回执内容为空'},
    {...assignment, id:'b', planId:'p2', planTitle:'修复复测', executionId:'e2', result:'PASS', notes:'修复后回执可见'}
  ]
  vi.stubGlobal('fetch', vi.fn(async (url:string) => url.includes('/assignments?')
    ? ok({items:attempts, nextCursor:null})
    : ok({plannedCases:1, pending:0, blocked:0, passed:1, failed:1, skipped:0, cancelled:0, unknown:0})))
  render(ReleaseRequirementTestEvidence, {props:{...props, inlineReview:true}})
  await fireEvent.click(screen.getByRole('button',{name:'核对需求测试执行'}))
  await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 客户登录'}))
  for (const row of attempts) {
    const label = await screen.findByText(row.planTitle)
    const detail = label.parentElement!.querySelector('details')!
    expect(detail).toBeTruthy()
    await fireEvent.click(detail.querySelector('summary')!)
    expect(detail.textContent).toContain(row.notes)
  }
})
