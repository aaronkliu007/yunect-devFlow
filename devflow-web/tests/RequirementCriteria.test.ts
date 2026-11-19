import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementCriteria from '../src/components/RequirementCriteria.vue'
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'r1',version:1}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('saves acceptance criteria as a new requirement version',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({version:1,criteria:''})).mockResolvedValueOnce(ok({version:2,criteria:'客户可完成登录'}));vi.stubGlobal('fetch',fetcher);const view=render(RequirementCriteria,{props});await fireEvent.click(await screen.findByRole('button',{name:'编辑验收条件'}));await fireEvent.update(screen.getByLabelText('验收条件'),'客户可完成登录');await fireEvent.click(screen.getByRole('button',{name:'保存验收条件'}));await waitFor(()=>expect(view.emitted('changed')?.[0]).toEqual([2]));expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({expectedVersion:1,criteria:'客户可完成登录'})
})
it('protects the draft on access denial',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({version:1,criteria:''})).mockResolvedValueOnce({ok:false,status:403}));const view=render(RequirementCriteria,{props});await fireEvent.click(await screen.findByRole('button',{name:'编辑验收条件'}));await fireEvent.update(screen.getByLabelText('验收条件'),'保留的条件');await fireEvent.click(screen.getByRole('button',{name:'保存验收条件'}));await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(JSON.stringify(view.emitted('access-denied'))).toContain('保留的条件')})
