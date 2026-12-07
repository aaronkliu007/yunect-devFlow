import {afterEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen} from '@testing-library/vue'
import PersonalPortfolio from '../src/components/PersonalPortfolio.vue'

afterEach(()=>vi.unstubAllGlobals())
it('keeps advanced filters discoverable and shows active conditions when collapsed',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})}))
 render(PersonalPortfolio,{props:{accessToken:'token',active:true,serverAggregation:true,acknowledgementEnabled:true,dependencyEnabled:true,iterationEnabled:true}})
 const toggle=screen.getByRole('button',{name:'更多筛选'})
 expect(toggle).toHaveAttribute('aria-expanded','false')
 expect(screen.getByLabelText('优先级筛选')).not.toBeVisible()
 await fireEvent.click(toggle)
 expect(toggle).toHaveAttribute('aria-expanded','true')
 await fireEvent.update(screen.getByLabelText('优先级筛选'),'HIGH')
 await fireEvent.update(screen.getByLabelText('前置工作筛选'),'waiting')
 await fireEvent.click(toggle)
 expect(screen.getByRole('button',{name:'更多筛选（2）'})).toHaveAttribute('aria-expanded','false')
 await fireEvent.click(screen.getByRole('button',{name:'清除筛选'}))
 expect(screen.getByRole('button',{name:'更多筛选'})).toBeVisible()
})
