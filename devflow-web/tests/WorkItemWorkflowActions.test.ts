import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('clears the work-item tree when project access is revoked by a workflow request',async()=>{
 let finish!:(value:unknown)=>void;const rules=new Promise(resolve=>{finish=resolve});const task={id:{value:'i'},title:'保密树形任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-item-workflows/TASK')?rules:url.includes('/work-item-workflows/DEFECT')?ok({revision:0,edges:[]}):url.includes('/tree/roots')?ok({items:[task],nextCursor:null}):ok([task])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,hierarchyEnabled:true,workflowConfigurationEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 保密树形任务'});await fireEvent.click(screen.getByRole('button',{name:'工作项树'}));expect(await screen.findByRole('button',{name:'保密树形任务'})).toBeVisible();finish({ok:false,status:403});await waitFor(()=>expect(screen.queryByRole('button',{name:'保密树形任务',hidden:true})).not.toBeInTheDocument())
})
it('clears project work items when workflow lookup loses view permission',async()=>{
 let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve})
 const task={id:{value:'i'},title:'保密项目任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-item-workflows/TASK')?pending:url.includes('/work-item-workflows/DEFECT')?ok({revision:0,edges:[]}):ok([task])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,workflowConfigurationEnabled:true}})
 expect(await screen.findByRole('button',{name:'查看详情 保密项目任务'})).toBeVisible();finish({ok:false,status:403});await waitFor(()=>expect(screen.queryByText('保密项目任务')).not.toBeInTheDocument())
})
it('ignores a late work-item response after workflow access is denied',async()=>{
 let finishList!:(value:unknown)=>void;let finishRules!:(value:unknown)=>void;const list=new Promise(resolve=>{finishList=resolve}),rules=new Promise(resolve=>{finishRules=resolve})
 const fetcher=vi.fn(async(url:string)=>url.includes('/work-item-workflows/TASK')?rules:url.includes('/work-item-workflows/DEFECT')?ok({revision:0,edges:[]}):list);vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,workflowConfigurationEnabled:true}})
 await waitFor(()=>expect(fetcher.mock.calls.some(call=>!String(call[0]).includes('/work-item-workflows/'))).toBe(true));finishRules({ok:false,status:403});await screen.findByText(/流程规则暂不可用/);finishList(ok([{id:{value:'i'},title:'不得显示的任务',status:'TODO',version:1,type:'TASK'}]));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('不得显示的任务')).not.toBeInTheDocument()
})
it('shows only project-approved actions and disables them until rules load',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve})
 const task={id:{value:'i'},title:'接口任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-item-workflows/TASK')?delayed:url.includes('/work-item-workflows/DEFECT')?ok({revision:0,edges:[]}):ok([task])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,workflowConfigurationEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 接口任务'});expect(screen.queryByRole('button',{name:'开始处理 接口任务'})).not.toBeInTheDocument()
 finish(ok({revision:1,edges:[{from:'TODO',to:'BLOCKED'}]}));await waitFor(()=>expect(screen.getByRole('button',{name:'更多操作 接口任务'})).toBeEnabled())
 await fireEvent.click(screen.getByRole('button',{name:'更多操作 接口任务'}));expect(await screen.findByRole('button',{name:'标记阻塞 接口任务'})).toBeVisible();expect(screen.queryByRole('button',{name:'开始处理 接口任务'})).not.toBeInTheDocument()
})
it('does not offer status actions when workflow retrieval fails',async()=>{
 const task={id:{value:'i'},title:'接口任务',status:'TODO',version:1,type:'TASK'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/work-item-workflows/')?{ok:false,status:503}:ok([task])))
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,workflowConfigurationEnabled:true}})
 await screen.findByRole('button',{name:'查看详情 接口任务'});expect(await screen.findByText(/流程规则暂不可用/)).toBeVisible();expect(screen.queryByRole('button',{name:'开始处理 接口任务'})).not.toBeInTheDocument()
})
it('refreshes the rules after a server rejects a previously available transition',async()=>{
 const task={id:{value:'i'},title:'接口任务',status:'TODO',version:1,type:'TASK'};let reads=0
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(url.includes('/work-item-workflows/TASK'))return ok({revision:reads++,edges:reads===1?[{from:'TODO',to:'IN_PROGRESS'}]:[{from:'TODO',to:'BLOCKED'}]});if(url.includes('/work-item-workflows/DEFECT'))return ok({revision:0,edges:[]});if(init?.method==='PATCH')return {ok:false,status:400};return ok([task])})
 vi.stubGlobal('fetch',fetcher);render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','UPDATE_WORK_ITEM']},compact:true,active:true,workflowConfigurationEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'开始处理 接口任务'}));expect(await screen.findByText(/状态操作未能执行，请核对最新流程规则/)).toBeVisible();await waitFor(()=>expect(screen.queryByRole('button',{name:'开始处理 接口任务'})).not.toBeInTheDocument())
})
