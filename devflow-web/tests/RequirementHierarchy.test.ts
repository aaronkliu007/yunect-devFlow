import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementHierarchy from '../src/components/RequirementHierarchy.vue'
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'child',version:2}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('shows public requirement numbers for the parent, children and parent choices',async()=>{
 const mock=vi.fn(async (url:string)=>{
  if(url.includes('/public-numbers?'))return ok({parent:1,c1:123456,other:25})
  if(url.endsWith('/parent/detail'))return ok({id:'parent',version:1,title:'上级需求'})
  if(url.endsWith('/parent'))return ok({revision:1,parentId:'parent'})
  if(url.endsWith('/children'))return ok({items:[{id:'c1',version:1,title:'子需求一'}],nextCursor:null})
  if(url.includes('/page?'))return ok({items:[{id:'other',version:1,title:'其他需求'}],nextCursor:null})
  throw new Error(`unexpected ${url}`)
 });vi.stubGlobal('fetch',mock)
 render(RequirementHierarchy,{props:{...props,publicNumberEnabled:true}})
 expect(await screen.findByText('REQ-00001')).toBeVisible();expect(await screen.findByText('REQ-123456')).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'设置上级需求'}))
 expect(await screen.findByText('REQ-00025')).toBeVisible()
})
it('keeps requirement titles usable when public numbers are unavailable',async()=>{
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>{
  if(url.includes('/public-numbers?'))throw new Error('offline')
  if(url.endsWith('/parent'))return ok({revision:0,parentId:null})
  if(url.endsWith('/children'))return ok({items:[{id:'c1',version:1,title:'子需求一'}],nextCursor:null})
  throw new Error(`unexpected ${url}`)
 }))
 render(RequirementHierarchy,{props:{...props,publicNumberEnabled:true}})
 expect(await screen.findByRole('button',{name:'子需求一'})).toBeEnabled()
 expect(await screen.findByText('部分需求编号暂不可用。')).toBeVisible()
})
it('clears requirement hierarchy when number lookup loses project access',async()=>{
 vi.stubGlobal('fetch',vi.fn(async (url:string)=>{
  if(url.includes('/public-numbers?'))return {ok:false,status:403}
  if(url.endsWith('/parent'))return ok({revision:0,parentId:null})
  if(url.endsWith('/children'))return ok({items:[{id:'c1',version:1,title:'保密子需求'}],nextCursor:null})
  throw new Error(`unexpected ${url}`)
 }))
 const view=render(RequirementHierarchy,{props:{...props,publicNumberEnabled:true}})
 await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy())
 expect(screen.queryByText('保密子需求')).not.toBeInTheDocument()
})
it('selects a parent, safely retries and lists direct children',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[{id:'c1',version:1,title:'子需求'}],nextCursor:null})).mockResolvedValueOnce(ok({items:[{id:'parent',version:1,title:'上级需求'}],nextCursor:null})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({revision:1,parentId:'parent'})).mockResolvedValueOnce(ok({revision:1,parentId:'parent'})).mockResolvedValueOnce(ok({id:'parent',version:1,title:'上级需求'})).mockResolvedValueOnce(ok({items:[{id:'c1',version:1,title:'子需求'}],nextCursor:null}))
 vi.stubGlobal('fetch',mock);render(RequirementHierarchy,{props});expect(await screen.findByText('子需求')).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'设置上级需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'设置上级需求'}));await fireEvent.click(await screen.findByRole('button',{name:'选择上级需求 上级需求'}));await fireEvent.click(screen.getByRole('button',{name:'保存上级需求'}));expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const first=JSON.parse(mock.mock.calls[3]![1].body as string);expect(first).toMatchObject({expectedRequirementRevision:2,expectedLinkRevision:0,parentId:'parent'});await fireEvent.click(screen.getByRole('button',{name:'重试保存'}));await waitFor(()=>expect(mock.mock.calls.length).toBeGreaterThanOrEqual(6));expect(JSON.parse(mock.mock.calls[4]![1].body as string)).toEqual(first)
})
it('hides edit controls from project viewers',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})));render(RequirementHierarchy,{props:{...props,selection:{...props.selection,permissions:['VIEW']}}});expect(await screen.findByText('暂无子需求')).toBeVisible();expect(screen.queryByRole('button',{name:'设置上级需求'})).not.toBeInTheDocument()})
it('creates a child with one stable request after an uncertain response',async()=>{
 const child={id:'child-created',version:1,title:'新子需求',description:'验收说明'}
 const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok(child)).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(RequirementHierarchy,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'新子需求');await fireEvent.update(screen.getByLabelText('子需求描述'),'验收说明');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));expect(await screen.findByText(/结果尚未确认/)).toBeVisible();const body=JSON.parse(mock.mock.calls[2]![1].body as string);expect(body).toMatchObject({expectedParentRevision:2,title:'新子需求',description:'验收说明'});await fireEvent.click(screen.getByRole('button',{name:'重试创建'}));expect(await screen.findByRole('button',{name:'新子需求'})).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toEqual(body)
})
it('retains the child draft when creation loses permission',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}))
 const view=render(RequirementHierarchy,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'未提交子需求');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());const [status,copy]=view.emitted()['access-denied']![0] as [number,string];expect(status).toBe(403);expect(copy).toContain('未提交子需求');expect(screen.queryByLabelText('子需求标题')).not.toBeInTheDocument()
})
it('displays captured parent titles and does not invent missing historical names',async()=>{
 const events=[{requestId:'a',oldParentId:'p1',oldParentTitle:'原上级',parentId:'p2',parentTitle:'新上级',actorSubject:'editor',createdAt:'2026-11-20'},{requestId:'b',oldParentId:null,oldParentTitle:null,parentId:'p1',parentTitle:null,actorSubject:'editor',createdAt:'2026-11-19'}];vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({items:events,nextCursor:null})));render(RequirementHierarchy,{props});await waitFor(()=>expect(screen.getByRole('button',{name:'关系记录'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'关系记录'}));expect(await screen.findByText(/原上级 → 新上级/)).toBeVisible();expect(screen.getByText(/历史标题未记录/)).toBeVisible();expect(screen.queryByText(/p1/)).not.toBeInTheDocument()
})
it('restores the same child requirement request after reopening and retries it safely',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.signature`;const viewProps={...props,accessToken:token};const child={id:'c',version:1,title:'子需求',description:'验收说明'};const mock=vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(child)).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[child],nextCursor:null}));vi.stubGlobal('fetch',mock)
 const view=render(RequirementHierarchy,{props:viewProps});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'子需求');await fireEvent.update(screen.getByLabelText('子需求描述'),'验收说明');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));await screen.findByRole('button',{name:'重试创建'});const first=JSON.parse(mock.mock.calls[2]![1].body as string);view.unmount()
 render(RequirementHierarchy,{props:{...viewProps,requirement:{...viewProps.requirement,version:3}}});expect(await screen.findByDisplayValue('验收说明')).toBeVisible();await fireEvent.click(await screen.findByRole('button',{name:'重试创建'}));expect(JSON.parse(mock.mock.calls[5]![1].body as string)).toEqual(first);await screen.findByText('子需求已创建。');expect(sessionStorage.length).toBe(0)
})
it('restores a pending child requirement for the authorized local account',async()=>{
 const token='a'.repeat(43),issuer='https://devflow.local.invalid',subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject}));sessionStorage.setItem(`devflow:pending-child-requirement:${JSON.stringify([issuer,subject,'t','p','child'])}`,JSON.stringify({requestId:crypto.randomUUID(),childId:crypto.randomUUID(),expectedParentRevision:2,title:'本地子需求',description:'说明'}));vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})));render(RequirementHierarchy,{props:{...props,accessToken:token}});expect(await screen.findByDisplayValue('本地子需求')).toBeVisible()
})
it('only restores a saved child requirement after access and edit permission checks',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.signature`;const pending={requestId:crypto.randomUUID(),childId:crypto.randomUUID(),expectedParentRevision:2,title:'保密需求',description:'描述'};sessionStorage.setItem(`devflow:pending-child-requirement:${JSON.stringify(['issuer','alice','t','p','child'])}`,JSON.stringify(pending))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})));render(RequirementHierarchy,{props:{...props,accessToken:token,selection:{...props.selection,permissions:['VIEW']}}});await screen.findByText('暂无子需求');expect(screen.queryByDisplayValue('保密需求')).not.toBeInTheDocument()
})
it('does not restore a pending requirement when project access is denied',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.signature`;sessionStorage.setItem(`devflow:pending-child-requirement:${JSON.stringify(['issuer','alice','t','p','child'])}`,JSON.stringify({requestId:crypto.randomUUID(),childId:crypto.randomUUID(),expectedParentRevision:2,title:'未授权草稿',description:'未授权描述'}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(RequirementHierarchy,{props:{...props,accessToken:token}});await waitFor(()=>expect(view.emitted()['access-denied']).toBeTruthy());expect(screen.queryByDisplayValue('未授权草稿')).not.toBeInTheDocument()
})
it('does not restore a different identity’s child requirement',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.signature`;sessionStorage.setItem(`devflow:pending-child-requirement:${JSON.stringify(['issuer','alice','t','p','child'])}`,JSON.stringify({requestId:crypto.randomUUID(),childId:crypto.randomUUID(),expectedParentRevision:2,title:'Alice 的需求',description:'私有描述'}))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})));render(RequirementHierarchy,{props:{...props,accessToken:token}});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());expect(screen.queryByDisplayValue('Alice 的需求')).not.toBeInTheDocument()
})
it('warns when session storage cannot retain an uncertain request',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.signature`;vi.stubGlobal('sessionStorage',{getItem:()=>null,setItem:()=>{throw new Error('unavailable')},removeItem:()=>{}});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockRejectedValueOnce(new Error('offline')))
 render(RequirementHierarchy,{props:{...props,accessToken:token}});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'待核对需求');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));expect(await screen.findByText(/无法保存重试信息/)).toBeVisible()
})
it('keeps a pending child requirement when the old view finishes after unmount',async()=>{
 const token=`header.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.signature`;let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockReturnValueOnce(delayed).mockResolvedValueOnce(ok({revision:0,parentId:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',fetcher);const view=render(RequirementHierarchy,{props:{...props,accessToken:token}});await waitFor(()=>expect(screen.getByRole('button',{name:'新建子需求'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建子需求'}));await fireEvent.update(screen.getByLabelText('子需求标题'),'待核对需求');await fireEvent.click(screen.getByRole('button',{name:'创建子需求'}));view.unmount();render(RequirementHierarchy,{props:{...props,accessToken:token}});await screen.findByRole('button',{name:'重试创建'});finish(ok({id:'created'}));await new Promise(resolve=>setTimeout(resolve,0));expect(sessionStorage.length).toBe(1);expect(screen.getByRole('button',{name:'重试创建'})).toBeVisible()
})
