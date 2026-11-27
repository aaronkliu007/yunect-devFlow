import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectHierarchyTree from '../src/components/ProjectHierarchyTree.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const project=(id:string,name:string)=>({project:{tenantId:{value:'t'},localId:id},name})
afterEach(()=>vi.unstubAllGlobals())
it('expands descendants lazily, opens them, and reloads on re-expansion',async()=>{
 const fetcher=vi.fn(async()=>ok({items:[project('grand','孙项目')],nextCursor:null,incomplete:false}));vi.stubGlobal('fetch',fetcher)
 const view=render(ProjectHierarchyTree,{props:{accessToken:'token',tenant:'t',node:project('child','子项目'),active:true}})
 await fireEvent.click(screen.getByRole('button',{name:'展开 子项目'}));await fireEvent.click(await screen.findByRole('button',{name:'进入子项目 孙项目'}));expect(view.emitted('open')?.[0]).toEqual([{tenant:'t',project:'grand',name:'孙项目'}]);await fireEvent.click(screen.getByRole('button',{name:'收起 子项目'}));expect(screen.queryByText('孙项目')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'展开 子项目'}));await screen.findByText('孙项目');expect(fetcher).toHaveBeenCalledTimes(2)
})
it('does not render delayed descendants after the tree is deactivated',async()=>{
 let finish!:(value:unknown)=>void;vi.stubGlobal('fetch',vi.fn(()=>new Promise(resolve=>{finish=resolve})))
 const view=render(ProjectHierarchyTree,{props:{accessToken:'token',tenant:'t',node:project('child','子项目'),active:true}});await fireEvent.click(screen.getByRole('button',{name:'展开 子项目'}));await view.rerender({active:false});finish(ok({items:[project('hidden','不应展示')],nextCursor:null,incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('不应展示')).not.toBeInTheDocument()
})
it('clears descendants when their parent permission is revoked while paging',async()=>{
 let count=0;vi.stubGlobal('fetch',vi.fn(async()=>++count===1?ok({items:[project('g','可见子项')],nextCursor:'g',incomplete:false}):{ok:false,status:403}))
 render(ProjectHierarchyTree,{props:{accessToken:'token',tenant:'t',node:project('child','子项目'),active:true}});await fireEvent.click(screen.getByRole('button',{name:'展开 子项目'}));await fireEvent.click(await screen.findByRole('button',{name:'加载更多 子项目'}));await waitFor(()=>expect(screen.queryByText('可见子项')).not.toBeInTheDocument());expect(screen.getByText('项目权限或关系已变化，请刷新项目层级。')).toBeVisible()
})
