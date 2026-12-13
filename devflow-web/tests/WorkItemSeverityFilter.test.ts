import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('shows severity and sends it to the server for filtering',async()=>{
 const defect={id:{value:'i'},title:'登录失败',status:'TODO',version:1,type:'DEFECT'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/planned-page')?ok({items:[{item:defect,priority:'NORMAL',startDate:null,dueDate:null,severity:'MAJOR'}],nextCursor:null}):ok([]))
 vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,severityEnabled:true}})
 expect(await screen.findByText('严重程度：严重')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('缺陷严重程度筛选'),'MAJOR')
 await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}))
 await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>String(url).includes('/planned-page') && String(url).includes('severity=MAJOR'))).toBe(true))
})
