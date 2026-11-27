import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import UnknownStatusRepair from '../src/components/UnknownStatusRepair.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM','MANAGE_PROJECT']}
const row={id:'abc',title:'异常任务',rawStatus:'unknown',version:3}
afterEach(()=>{sessionStorage.clear();vi.unstubAllGlobals()})
it('requires a reason and retries the exact same operation after an uncertain response',async()=>{
 const fetcher=vi.fn().mockRejectedValueOnce(new Error('offline')).mockImplementationOnce(async (_url,options)=>ok({requestId:JSON.parse(options.body).requestId}));vi.stubGlobal('fetch',fetcher)
 const view=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}})
 await fireEvent.update(screen.getByLabelText('更正为'), 'IN_PROGRESS')
 expect(screen.getByRole('button',{name:'确认更正'})).toBeDisabled()
 await fireEvent.update(screen.getByLabelText('更正原因'),'经负责人确认')
 await fireEvent.click(screen.getByRole('button',{name:'确认更正'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'重试更正'}))
 await waitFor(()=>expect(view.emitted('repaired')).toBeTruthy())
 expect(JSON.parse(fetcher.mock.calls[0]![1].body)).toEqual(JSON.parse(fetcher.mock.calls[1]![1].body))
})
it('restores an uncertain operation after reload and checks live permissions before retry',async()=>{
 const fetcher=vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(selection.permissions)).mockImplementationOnce(async (_url,options)=>ok({requestId:JSON.parse(options.body).requestId}));vi.stubGlobal('fetch',fetcher)
 const first=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}})
 await fireEvent.update(screen.getByLabelText('更正为'),'TODO');await fireEvent.update(screen.getByLabelText('更正原因'),'核实原因');await fireEvent.click(screen.getByRole('button',{name:'确认更正'}));await screen.findByText(/提交结果尚未确认。/);first.unmount()
 const second=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row:null}})
 expect(await screen.findByRole('button',{name:'重试更正'})).toBeVisible();expect(screen.getByText(/工作项编号：abc/)).toBeVisible();expect(screen.getByText(/原始状态：unknown/)).toBeVisible();expect(screen.getByLabelText('更正为')).toHaveValue('TODO');expect(screen.getByLabelText('更正原因')).toHaveValue('核实原因');expect(String(fetcher.mock.calls[1]![0])).toContain('/my-permissions');await fireEvent.click(screen.getByRole('button',{name:'重试更正'}));await waitFor(()=>expect(second.emitted('repaired')).toBeTruthy());expect(JSON.parse(fetcher.mock.calls[0]![1].body)).toEqual(JSON.parse(fetcher.mock.calls[2]![1].body))
})
it('does not expose project data when management permission is revoked during recovery',async()=>{
 const fetcher=vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(['VIEW']));vi.stubGlobal('fetch',fetcher)
 const first=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}});await fireEvent.update(screen.getByLabelText('更正为'),'TODO');await fireEvent.update(screen.getByLabelText('更正原因'),'个人原因');await fireEvent.click(screen.getByRole('button',{name:'确认更正'}));await screen.findByText(/提交结果尚未确认。/);first.unmount()
 render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row:null}});expect(await screen.findByText(/当前无权继续更正/)).toBeVisible();expect(screen.queryByText('异常任务')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'保留原因并关闭'}));expect(screen.getByDisplayValue('个人原因')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(2)
})
it('rechecks access before showing an unfinished form after returning to the page',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok(['VIEW'])))
 const view=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}});expect(screen.getByText('异常任务')).toBeVisible();await fireEvent.update(screen.getByLabelText('更正原因'),'待保留原因');await view.rerender({active:false});await view.rerender({active:true});expect(await screen.findByText(/当前无权继续更正/)).toBeVisible();expect(screen.queryByText('异常任务')).not.toBeInTheDocument();expect(screen.getByDisplayValue('待保留原因')).toBeVisible()
})
it('does not offer to replay a definitively rejected repair after a version conflict',async()=>{
 const fetcher=vi.fn().mockResolvedValue({ok:false,status:409});vi.stubGlobal('fetch',fetcher)
 const first=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}});await fireEvent.update(screen.getByLabelText('更正为'),'TODO');await fireEvent.update(screen.getByLabelText('更正原因'),'需要保留');await fireEvent.click(screen.getByRole('button',{name:'确认更正'}));expect(await screen.findByText(/记录已变化或请求无效/)).toBeVisible();expect(screen.queryByRole('button',{name:'重新检查权限'})).not.toBeInTheDocument();first.unmount();render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row:null}});expect(screen.getByText(/该次更正已被拒绝/)).toBeVisible();expect(screen.queryByRole('button',{name:'重试更正'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'保留原因并关闭'}));expect(screen.getByDisplayValue('需要保留')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(1)
})
it('keeps the confirmed receipt visible when browser storage cannot remove the pending request',async()=>{
 const fetcher=vi.fn().mockImplementation(async (_url,options)=>ok({requestId:JSON.parse(options.body).requestId}));vi.stubGlobal('fetch',fetcher);const remove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('blocked')})
 const view=render(UnknownStatusRepair,{props:{accessToken:token,active:true,selection,row}});await fireEvent.update(screen.getByLabelText('更正为'),'TODO');await fireEvent.update(screen.getByLabelText('更正原因'),'核实');await fireEvent.click(screen.getByRole('button',{name:'确认更正'}));expect(await screen.findByText(/本地重试记录未能清除/)).toBeVisible();expect(view.emitted('repaired')).toBeTruthy();expect(screen.getByRole('button',{name:'重试清理'})).toBeVisible();remove.mockRestore();await fireEvent.click(screen.getByRole('button',{name:'重试清理'}));expect(screen.queryByText(/本地重试记录未能清除/)).not.toBeInTheDocument();expect(fetcher).toHaveBeenCalledTimes(1)
})
