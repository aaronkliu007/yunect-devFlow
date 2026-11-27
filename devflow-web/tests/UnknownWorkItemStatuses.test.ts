import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import UnknownWorkItemStatuses from '../src/components/UnknownWorkItemStatuses.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目'}
afterEach(()=>vi.unstubAllGlobals())
it('offers repair only to authorized managers when a usable record version is present',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:'a',title:'异常任务',rawStatus:'todo',version:3},{id:'b',title:'版本缺失',rawStatus:'old'}],nextCursor:null})))
 const view=render(UnknownWorkItemStatuses,{props:{accessToken:'token',active:true,selection:{...selection,permissions:['VIEW','UPDATE_WORK_ITEM','MANAGE_PROJECT']},type:'TASK',repairEnabled:true}})
 await screen.findByText('异常任务');const actions=screen.getAllByRole('button',{name:'更正状态'});expect(actions).toHaveLength(1);await fireEvent.click(actions[0]!);expect(view.emitted('repair')).toEqual([[expect.objectContaining({id:'a',version:3,rawStatus:'todo'})]])
 await view.rerender({selection:{...selection,permissions:['VIEW','UPDATE_WORK_ITEM']}});expect(screen.queryByRole('button',{name:'更正状态'})).not.toBeInTheDocument()
})
it('pages the selected project diagnostic list and shows raw values',async()=>{
 const request=vi.fn().mockResolvedValueOnce(ok({items:[{id:'a',title:'异常任务',rawStatus:'todo'}],nextCursor:'a'})).mockResolvedValueOnce(ok({items:[{id:'b',title:'另一个任务',rawStatus:'FUTURE'}],nextCursor:null}));vi.stubGlobal('fetch',request);render(UnknownWorkItemStatuses,{props:{accessToken:'token',active:true,selection,type:'TASK'}});expect(await screen.findByText('异常任务')).toBeVisible();expect(screen.getByText('todo')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多异常工作项'}));expect(await screen.findByText('另一个任务')).toBeVisible();expect(String(request.mock.calls[1]![0])).toContain('after=a')
})
it('clears protected details on access denial during pagination',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{id:'a',title:'保密任务',rawStatus:'todo'}],nextCursor:'a'})).mockResolvedValueOnce({ok:false,status:403}));const view=render(UnknownWorkItemStatuses,{props:{accessToken:'token',active:true,selection,type:'TASK'}});await screen.findByText('保密任务');await fireEvent.click(screen.getByRole('button',{name:'加载更多异常工作项'}));await waitFor(()=>expect(view.emitted('scope-denied')).toBeTruthy());expect(screen.queryByText('保密任务')).not.toBeInTheDocument()
})
it('ignores a late response after the project changes',async()=>{
 let finish!:(result:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({items:[{id:'b',title:'新项目任务',rawStatus:'todo'}],nextCursor:null})));const view=render(UnknownWorkItemStatuses,{props:{accessToken:'token',active:true,selection,type:'TASK'}});await view.rerender({selection:{tenant:'t',project:'new',name:'新项目'}});expect(await screen.findByText('新项目任务')).toBeVisible();finish(ok({items:[{id:'a',title:'旧项目保密任务',rawStatus:'todo'}],nextCursor:null}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('旧项目保密任务')).not.toBeInTheDocument()
})
