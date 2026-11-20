import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementIteration from '../src/components/RequirementIteration.vue'
afterEach(()=>vi.unstubAllGlobals())
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'r1',version:2}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('assigns an eligible iteration to a requirement with its revision',async()=>{
 const iteration={id:'i1',name:'迭代一',status:'ACTIVE',revision:3};const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:[iteration],nextCursor:null})).mockResolvedValueOnce(ok({revision:1,targetId:'i1',targetRevision:3,targetName:'迭代一'})).mockResolvedValueOnce(ok({revision:1,targetId:'i1',targetRevision:3,targetName:'迭代一'})).mockResolvedValueOnce(ok(iteration));vi.stubGlobal('fetch',mock);render(RequirementIteration,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置所属迭代'}));await waitFor(()=>expect(screen.getByLabelText('所属迭代')).toBeEnabled());await fireEvent.update(screen.getByLabelText('所属迭代'),'i1');await fireEvent.click(screen.getByRole('button',{name:'保存所属迭代'}));expect(await screen.findByText('迭代一')).toBeVisible();expect(String(mock.mock.calls[0]![0])).toContain('/requirements/r1/iteration');expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({expectedRequirementRevision:2,expectedLinkRevision:0,targetId:'i1',targetRevision:3})
})
it('does not offer completed or cancelled iterations for new assignments',async()=>{
 const choices=[{id:'a',name:'进行中迭代',status:'ACTIVE',revision:1},{id:'b',name:'已完成迭代',status:'COMPLETED',revision:2},{id:'c',name:'已取消迭代',status:'CANCELLED',revision:2}]
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,targetId:null,targetRevision:null,targetName:null})).mockResolvedValueOnce(ok({items:choices,nextCursor:null})))
 render(RequirementIteration,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'设置所属迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置所属迭代'}));expect(await screen.findByRole('option',{name:'进行中迭代'})).toBeVisible();expect(screen.queryByRole('option',{name:'已完成迭代'})).not.toBeInTheDocument();expect(screen.queryByRole('option',{name:'已取消迭代'})).not.toBeInTheDocument()
})
