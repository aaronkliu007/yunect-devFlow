import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,beforeEach,expect,it,vi} from 'vitest'
import LocalProfile from '../src/components/LocalProfile.vue'
beforeEach(()=>{HTMLDialogElement.prototype.showModal=function(){this.setAttribute('open','')}})
afterEach(()=>{vi.unstubAllGlobals();vi.restoreAllMocks()})
it('lets the account owner update their name without changing the login',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({displayName:'developer'})}).mockResolvedValueOnce({ok:true,json:async()=>({displayName:'林晓'})})
 vi.stubGlobal('fetch',fetcher);render(LocalProfile,{props:{accessToken:'token'}})
 await screen.findByDisplayValue('developer');await fireEvent.update(screen.getByLabelText('显示名称'),'林晓');await fireEvent.click(screen.getByRole('button',{name:'保存'}))
 expect(await screen.findByText('显示名称已更新。')).toBeVisible();expect(JSON.parse(String(fetcher.mock.calls[1]![1].body))).toEqual({displayName:'林晓'})
})
it('discards the old account response if the signed-in account changes',async()=>{
 let resolve!:(value:unknown)=>void;const pending=new Promise(done=>{resolve=done});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce({ok:true,json:async()=>({displayName:'新账号'})}))
 const view=render(LocalProfile,{props:{accessToken:'old'}});await view.rerender({accessToken:'new'});await screen.findByDisplayValue('新账号');resolve({ok:true,json:async()=>({displayName:'旧账号'})});await new Promise(done=>setTimeout(done,0));expect(screen.queryByDisplayValue('旧账号')).not.toBeInTheDocument()
})
