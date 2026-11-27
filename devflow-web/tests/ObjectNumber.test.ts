import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ObjectNumber from '../src/components/ObjectNumber.vue'

afterEach(()=>vi.unstubAllGlobals())
it('copies the displayed reference and leaves it selectable when clipboard access fails',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:123})}))
 const writeText=vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
 Object.defineProperty(navigator,'clipboard',{configurable:true,value:{writeText}})
 render(ObjectNumber,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},kind:'REQ',objectId:'id'}})
 const copy=await screen.findByRole('button',{name:'复制编号 REQ-00123'})
 await fireEvent.click(copy)
 expect(writeText).toHaveBeenCalledWith('REQ-00123')
 expect(await screen.findByRole('status')).toHaveTextContent('编号已复制')
 await fireEvent.click(copy)
 expect(await screen.findByRole('status')).toHaveTextContent('无法自动复制')
 expect(screen.getByLabelText('编号 REQ-00123')).toHaveTextContent('REQ-00123')
})
