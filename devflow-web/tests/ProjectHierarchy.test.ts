import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectHierarchy from '../src/components/ProjectHierarchy.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const selection={tenant:'t',project:'p',name:'项目',permissions:['VIEW']}
afterEach(()=>vi.unstubAllGlobals())
it('shows authorized hierarchy and opens a child without assuming access to an unseen parent',async()=>{
 const child={project:{tenantId:{value:'t'},localId:'child'},name:'客户交付子项目'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/children')?ok({items:[child],nextCursor:null,incomplete:false}):ok({parent:null,revision:1})))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});expect(await screen.findByText('上级项目未显示')).toBeVisible();await fireEvent.click(await screen.findByRole('button',{name:'进入子项目 客户交付子项目'}));expect(view.emitted('open')?.[0]).toEqual([{tenant:'t',project:'child',name:'客户交付子项目'}])
})
it('keeps partial child results explicit and rejects a repeated cursor',async()=>{
 let n=0;const child={project:{tenantId:{value:'t'},localId:'c'},name:'子项目'};vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/children')?ok({items:++n===1?[child]:[],nextCursor:'c',incomplete:true}):ok({parent:null,revision:0})))
 render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});expect(await screen.findByText('子项目结果可能不完整。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多子项目'}));expect(await screen.findByText('子项目分页异常，请刷新后重试。')).toBeVisible();expect(screen.queryByRole('button',{name:'加载更多子项目'})).not.toBeInTheDocument()
})
it('clears data and emits scope denial when parent access is revoked',async()=>{
 let denied=false;vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/children')?ok({items:[],nextCursor:null,incomplete:false}):denied?{ok:false,status:403}:ok({parent:{tenantId:{value:'t'},localId:'super'},revision:1})))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});expect(await screen.findByRole('button',{name:'进入上级项目 super'})).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'刷新项目层级'})).toBeEnabled());denied=true;await fireEvent.click(screen.getByRole('button',{name:'刷新项目层级'}));await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByRole('button',{name:'进入上级项目 super'})).not.toBeInTheDocument()
})
it('discards a child page returned after leaving the overview',async()=>{
 let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/children')?delayed:ok({parent:null,revision:0})))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});await screen.findByText('正在加载子项目…');await view.rerender({active:false});finish(ok({items:[{project:{tenantId:{value:'t'},localId:'c'},name:'已离开的项目'}],nextCursor:null,incomplete:false}));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('已离开的项目')).not.toBeInTheDocument()
})
it('clears child results when access changes while loading another page',async()=>{
 let n=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/children')?(++n===1?ok({items:[{project:{tenantId:{value:'t'},localId:'c'},name:'子项目'}],nextCursor:'c',incomplete:false}):{ok:false,status:403}):ok({parent:null,revision:0})))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});await fireEvent.click(await screen.findByRole('button',{name:'加载更多子项目'}));await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByRole('button',{name:'进入子项目 子项目'})).not.toBeInTheDocument();expect(screen.queryByText('上级项目未显示')).not.toBeInTheDocument()
})
it('lets a project manager set a parent and refreshes the hierarchy',async()=>{
 let current:string|null=null;let revision=0;const calls:unknown[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{
  if(url.includes('/children'))return ok({items:[],nextCursor:null,incomplete:false})
  if(init.method==='PUT'){const body=JSON.parse(String(init.body));calls.push(body);current=body.parentId;revision++;return ok({parent:{tenantId:{value:'t'},localId:current},revision})}
  return ok({parent:current?{tenantId:{value:'t'},localId:current}:null,revision})
 }))
 render(ProjectHierarchy,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'设置上级项目'}));await fireEvent.update(screen.getByLabelText('上级项目标识'),'parent-1');await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}))
 expect(await screen.findByRole('button',{name:'进入上级项目 parent-1'})).toBeVisible();expect(calls).toHaveLength(1);expect(calls[0]).toMatchObject({parentId:'parent-1',expectedRevision:0});expect((calls[0] as {requestId:string}).requestId).toBeTruthy()
})
it('retries an uncertain save with the same request and protects the draft',async()=>{
 const calls:string[]=[];let failures=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{
  if(url.includes('/children'))return ok({items:[],nextCursor:null,incomplete:false})
  if(init.method==='PUT'){calls.push(String(init.body));if(!failures++)throw new Error('network');return ok({parent:null,revision:1})}
  return ok({parent:null,revision:0})
 }))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'设置上级项目'}));await fireEvent.click(screen.getByLabelText('设为顶级项目'));await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}))
 expect(await screen.findByText(/结果尚未确认/)).toBeVisible();expect((view.container as HTMLElement).textContent).toContain('重试确认');await fireEvent.click(screen.getByRole('button',{name:'重试确认'}));await waitFor(()=>expect(calls).toHaveLength(2));expect(calls[1]).toBe(calls[0])
})
it('does not offer editing to viewers and clears the hierarchy after a denied update',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>url.includes('/children')?ok({items:[],nextCursor:null,incomplete:false}):init.method==='PUT'?{ok:false,status:403}:ok({parent:null,revision:0})))
 const view=render(ProjectHierarchy,{props:{accessToken:'token',selection,active:true}});await screen.findByText('上级项目未显示');expect(screen.queryByRole('button',{name:'设置上级项目'})).not.toBeInTheDocument()
 await view.rerender({selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']}});await fireEvent.click(screen.getByRole('button',{name:'设置上级项目'}));await fireEvent.update(screen.getByLabelText('上级项目标识'),'parent');await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}));await waitFor(()=>expect(view.emitted('scope-denied')).toHaveLength(1));expect(screen.queryByText('上级项目未显示')).not.toBeInTheDocument()
})
it('preserves the chosen parent on a conflict and allows refreshing before resubmission',async()=>{
 let revision=0;let tries=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>url.includes('/children')?ok({items:[],nextCursor:null,incomplete:false}):init.method==='PUT'?(++tries===1?(revision=1,{ok:false,status:409}):ok({parent:{tenantId:{value:'t'},localId:'parent'},revision:2})):ok({parent:null,revision})))
 render(ProjectHierarchy,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}});await fireEvent.click(await screen.findByRole('button',{name:'设置上级项目'}));await fireEvent.update(screen.getByLabelText('上级项目标识'),'parent');await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}));expect(await screen.findByText(/项目关系已变化/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'刷新项目层级'}));await waitFor(()=>expect(screen.getByLabelText('上级项目标识')).toHaveValue('parent'));await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}));await waitFor(()=>expect(tries).toBe(2))
})
it('finds parent projects by name across pages without offering the current project',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url.includes('/projects/page'))return url.includes('after=')?ok({items:[{project:{tenantId:{value:'t'},localId:'b'},name:'客户交付平台'}],nextCursor:null}):ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'当前项目'},{project:{tenantId:{value:'t'},localId:'a'},name:'数据平台'}],nextCursor:'a'})
  return url.includes('/children')?ok({items:[],nextCursor:null,incomplete:false}):ok({parent:null,revision:0})
 }))
 render(ProjectHierarchy,{props:{accessToken:'token',selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'设置上级项目'}));expect(await screen.findByRole('button',{name:'选择上级项目 数据平台'})).toBeVisible();expect(screen.queryByRole('button',{name:'选择上级项目 当前项目'})).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}));await fireEvent.update(screen.getByLabelText('搜索项目'),'客户');await fireEvent.click(await screen.findByRole('button',{name:'选择上级项目 客户交付平台'}));expect(screen.getByLabelText('上级项目标识')).toHaveValue('b')
})
it('recovers an uncertain request after reload only after checking current project permissions',async()=>{
 sessionStorage.clear();const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'person'}))}.x`;const sent:string[]=[];let first=true
 vi.stubGlobal('fetch',vi.fn(async(url:string,init:RequestInit)=>{
  if(url.includes('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT'])
  if(url.includes('/projects/page'))return ok({items:[],nextCursor:null})
  if(url.includes('/children'))return ok({items:[],nextCursor:null,incomplete:false})
  if(init.method==='PUT'){sent.push(String(init.body));if(first){first=false;throw Error('network')}return ok({parent:null,revision:1})}
  return ok({parent:null,revision:0})
 }))
 const options={props:{accessToken:token,selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}}
 const firstView=render(ProjectHierarchy,options);await fireEvent.click(await screen.findByRole('button',{name:'设置上级项目'}));await fireEvent.click(screen.getByLabelText('设为顶级项目'));await fireEvent.click(screen.getByRole('button',{name:'保存上级项目'}));await screen.findByText(/结果尚未确认/);firstView.unmount()
 render(ProjectHierarchy,options);await fireEvent.click(await screen.findByRole('button',{name:'重试确认'}));await waitFor(()=>expect(sent).toHaveLength(2));expect(sent[1]).toBe(sent[0]);sessionStorage.clear()
})
it('does not reveal a saved request or allow a new one while permissions are being checked',async()=>{
 sessionStorage.clear();const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'person'}))}.x`;const key=`devflow:project-hierarchy:${JSON.stringify(['issuer','person','t','p'])}`;sessionStorage.setItem(key,JSON.stringify({parentId:'private-parent',expectedRevision:0,requestId:'11111111-1111-4111-8111-111111111111'}));let finish!:(value:unknown)=>void;const deferred=new Promise(resolve=>{finish=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/my-permissions')?deferred:url.includes('/children')?ok({items:[],nextCursor:null,incomplete:false}):ok({parent:null,revision:0})))
 render(ProjectHierarchy,{props:{accessToken:token,selection:{...selection,permissions:['VIEW','MANAGE_PROJECT']},active:true}});await screen.findByText('上级项目未显示');expect(screen.queryByRole('button',{name:'设置上级项目'})).not.toBeInTheDocument();expect(screen.queryByDisplayValue('private-parent')).not.toBeInTheDocument();finish(ok(['VIEW']));await waitFor(()=>expect(screen.queryByRole('button',{name:'设置上级项目'})).not.toBeInTheDocument());expect(screen.queryByDisplayValue('private-parent')).not.toBeInTheDocument();sessionStorage.clear()
})
