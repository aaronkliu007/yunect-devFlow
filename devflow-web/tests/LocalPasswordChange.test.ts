import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import LocalPasswordChange from '../src/components/LocalPasswordChange.vue'
afterEach(()=>vi.unstubAllGlobals())
it('keeps the form on an incorrect password and requires reauthentication after success',async()=>{
 Object.defineProperty(HTMLDialogElement.prototype,'showModal',{configurable:true,value:function(this:HTMLDialogElement){this.open=true}})
 const fetcher=vi.fn().mockResolvedValueOnce({ok:false,status:400}).mockResolvedValueOnce({ok:true,status:204})
 vi.stubGlobal('fetch',fetcher)
 const view=render(LocalPasswordChange,{props:{accessToken:'token'}})
 await fireEvent.update(screen.getByLabelText('当前密码'),'current-password-123')
 await fireEvent.update(screen.getByLabelText('新密码'),'new-password-123')
 await fireEvent.update(screen.getByLabelText('确认新密码'),'new-password-123')
 await fireEvent.click(screen.getByRole('button',{name:'修改密码'}))
 await screen.findByText('修改失败，请检查当前密码和新密码规则。')
 expect(view.emitted()['session-expired']).toBeUndefined()
 await fireEvent.click(screen.getByRole('button',{name:'修改密码'}))
 await waitFor(()=>expect(view.emitted()['password-changed']).toHaveLength(1))
 expect(fetcher).toHaveBeenCalledWith('/api/local-auth/password',expect.objectContaining({method:'POST',cache:'no-store'}))
})
