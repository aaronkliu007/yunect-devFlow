import { fireEvent,render,screen } from '@testing-library/vue'
import { afterEach,beforeEach,expect,it,vi } from 'vitest'
import ProductShell from '../src/components/ProductShell.vue'
import { saveMsgFlowRecovery } from '../src/msgFlowRecovery'
const id='11111111-1111-4111-8111-111111111111'
beforeEach(()=>{sessionStorage.clear();history.replaceState(null,'',location.pathname);saveMsgFlowRecovery({tenant:'team',project:'project',id})})
afterEach(()=>{sessionStorage.clear();vi.unstubAllGlobals()})
it('shows the previously saved locator in the real product shell after reload',async()=>{
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW']):path.endsWith('/summary')?ok({name:'测试项目'}):path.endsWith(`/work-items/${id}`)?ok({id:{value:id},project:{tenantId:{value:'team'},localId:'project'},title:'核对的工作项'}):ok([])))
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api'],projectName:'test',projectIdentifier:'test',accessToken:'token'}})
 await screen.findByText('上次交接的工作项结果尚待核对。');await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}));await screen.findByText('核对的工作项');expect(screen.getByRole('button',{name:'打开工作项'})).toBeTruthy()
})
