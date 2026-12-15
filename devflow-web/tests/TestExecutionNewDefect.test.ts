import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import TestExecutionNewDefect from '../src/components/TestExecutionNewDefect.vue'
import TestExecutionDefects from '../src/components/TestExecutionDefects.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`
const props={accessToken:token,selection:{tenant:'a',project:'p',name:'项目',permissions:['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']},caseId:'c1',executionId:'e1'}
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals();sessionStorage.clear()})
it('sets the chosen completion date while preserving other plan fields',async()=>{
 let defect='',saved:any
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/executions/e1'))return ok({id:'e1'})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/plan/history'))return ok([])
  if(url.endsWith('/plan') && init?.method==='PUT'){saved=body;return ok({id:{value:defect},version:3})}
  if(url.endsWith('/plan'))return ok({version:2,plan:{title:'当前标题',priority:'HIGH',startDate:'2026-12-13',dueDate:null}})
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷计划完成'),'2026-12-18');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'skipped']));expect(saved).toEqual({expectedVersion:2,title:'当前标题',priority:'HIGH',startDate:'2026-12-13',dueDate:'2026-12-18'})
})
it('does not replace a different completion date on an existing defect',async()=>{
 let defect='';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/executions/e1'))return ok({id:'e1'})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/plan'))return ok({version:2,plan:{title:'已有任务',priority:'NORMAL',startDate:null,dueDate:'2026-12-20'}})
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷计划完成'),'2026-12-18');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));expect(await screen.findByRole('alert')).toHaveTextContent('已有其他计划完成日期');expect(view.emitted().created).toBeUndefined();expect(fetcher.mock.calls.some(([url,init])=>url.endsWith('/plan')&&init?.method==='PUT')).toBe(false)
})
it('rechecks a saved completion date after a lost response',async()=>{
 let defect='',saved=false,writes=0
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/executions/e1'))return ok({id:'e1'})
  if(url.endsWith('/work-items') && init?.method==='POST'){if(defect)expect(body.id).toBe(defect);defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/plan/history'))return ok([])
  if(url.endsWith('/plan') && init?.method==='PUT'){writes++;saved=true;throw Error('response lost')}
  if(url.endsWith('/plan'))return ok({version:saved?2:1,plan:{title:'登录失败',priority:'NORMAL',startDate:null,dueDate:saved?'2026-12-18':null}})
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷计划完成'),'2026-12-18');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'skipped']));expect(writes).toBe(1)
})
it('assigns a selected project member while creating a defect',async()=>{
 let defect='',assignment:any
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.includes('/members/choices'))return ok({members:[{issuer:'local',subject:'dev',displayName:'开发人员'}],incomplete:false})
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/executions/e1'))return ok({id:'e1'})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/assignment-history'))return ok([])
  if(url.endsWith('/assignee')){assignment=body;return ok({id:{value:defect},assigneeIssuer:'local',assigneeSubject:'dev'})}
  if(url.endsWith('/work-items/'+defect))return ok({id:{value:defect},version:1,assigneeIssuer:null,assigneeSubject:null})
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'选择负责人（可选）'}));await fireEvent.update(screen.getByLabelText('搜索缺陷负责人'),'开发');await fireEvent.click(screen.getByRole('button',{name:'搜索负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择缺陷负责人 开发人员（local）'}));await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'skipped']));expect(assignment).toEqual({expectedVersion:1,issuer:'local',subject:'dev'})
})
it('keeps another person assigned when the create request is retried',async()=>{
 let defect='';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.includes('/members/choices'))return ok({members:[{issuer:'local',subject:'dev',displayName:'开发人员'}],incomplete:false})
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/executions/e1'))return ok({id:'e1'})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/work-items/'+defect))return ok({id:{value:defect},version:2,assigneeIssuer:'local',assigneeSubject:'other'})
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'选择负责人（可选）'}));await fireEvent.click(screen.getByRole('button',{name:'搜索负责人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择缺陷负责人 开发人员（local）'}));await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));expect(await screen.findByRole('alert')).toHaveTextContent('已分派给其他人');expect(view.emitted().created).toBeUndefined();expect(fetcher.mock.calls.some(([url,init])=>url.endsWith('/assignee')&&init?.method==='PUT')).toBe(false)
})
it('links a new defect to the requirement from the executed case version',async()=>{
 const requirement='123e4567-e89b-42d3-a456-426614174000';let defect='';let linkedBody:any
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/versions/2'))return ok({id:'c1',version:2,requirementId:requirement,requirementVersion:3})
  if(url.endsWith('/executions/e1'))return ok({id:'e1',caseVersion:2})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/requirement-link/history'))return ok([])
  if(url.endsWith('/requirement-link') && init?.method==='PUT'){linkedBody=body;return ok({id:{value:defect},version:2})}
  if(url.endsWith('/requirement-link'))return ok({link:linkedBody?{requirementId:requirement,requirementVersion:3}:null})
  if(url.endsWith('/work-items/'+defect))return ok({id:{value:defect},version:1})
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,requirementEnabled:true,caseVersion:2,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}})
 expect(screen.getByLabelText('同时关联执行版本对应的需求')).toBeChecked();await fireEvent.update(screen.getByLabelText('新缺陷标题'),'执行失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}))
 await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'linked']));expect(linkedBody).toEqual({expectedVersion:1,requirementId:requirement,requirementVersion:3})
})
it('reports when the executed case version has no linked requirement',async()=>{
 let defect='';vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/versions/2'))return ok({id:'c1',version:2,requirementId:null,requirementVersion:null})
  if(url.endsWith('/executions/e1'))return ok({id:'e1',caseVersion:2})
  if(url.endsWith('/work-items')){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/defects'))return ok(body)
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,requirementEnabled:true,caseVersion:2,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'无来源需求');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'none']))
})
it('does not overwrite a different requirement on a previously created defect',async()=>{
 const requirement='123e4567-e89b-42d3-a456-426614174000';let defect='';const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/versions/2'))return ok({id:'c1',version:2,requirementId:requirement,requirementVersion:3})
  if(url.endsWith('/executions/e1'))return ok({id:'e1',caseVersion:2})
  if(url.endsWith('/work-items') && init?.method==='POST'){defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/requirement-link'))return ok({link:{requirementId:'other',requirementVersion:1}})
  throw Error(url)
 });vi.stubGlobal('fetch',fetcher)
 const view=render(TestExecutionNewDefect,{props:{...props,requirementEnabled:true,caseVersion:2,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'执行失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}))
 expect(await screen.findByRole('alert')).toHaveTextContent('已关联其他需求');expect(fetcher.mock.calls.some(([,init])=>init?.method==='PUT')).toBe(false);expect(view.emitted().created).toBeUndefined()
})
it('reconciles a lost requirement-link response using the same defect and source version',async()=>{
 const requirement='123e4567-e89b-42d3-a456-426614174000';let defect='',writes=0,caseReads=0,linked=false
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{
  const body=init?.body?JSON.parse(String(init.body)):null
  if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM'])
  if(url.endsWith('/versions/2')){caseReads++;return ok({id:'c1',version:2,requirementId:requirement,requirementVersion:3})}
  if(url.endsWith('/executions/e1'))return ok({id:'e1',caseVersion:2})
  if(url.endsWith('/work-items') && init?.method==='POST'){if(defect)expect(body.id).toBe(defect);defect=body.id;return ok({id:{value:defect},type:'DEFECT'})}
  if(url.endsWith('/executions/e1/defects'))return ok(body)
  if(url.endsWith('/requirement-link/history'))return ok([])
  if(url.endsWith('/requirement-link') && init?.method==='PUT'){writes++;linked=true;throw Error('response lost')}
  if(url.endsWith('/requirement-link'))return ok({link:linked?{requirementId:requirement,requirementVersion:3}:null})
  if(url.endsWith('/work-items/'+defect))return ok({id:{value:defect},version:1})
  throw Error(url)
 }))
 const view=render(TestExecutionNewDefect,{props:{...props,requirementEnabled:true,caseVersion:2,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'执行失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}))
 await waitFor(()=>expect(view.emitted().created?.[0]).toEqual([defect,'linked']));expect(writes).toBe(1);expect(caseReads).toBe(1)
})
function seedLegacy(title:string,reproduction:string){sessionStorage.setItem(`devflow:test-defect-create:${JSON.stringify(['issuer','alice','a','p','c1','e1'])}`,JSON.stringify({defectId:'a21d2503-4bda-414e-8ab8-e1a008b15a42',requestId:'17892bae-56b8-4c3f-b9a1-f37bb056aebf',title,details:{description:'',reproduction,expected:'',actual:''}}))}
it('restores the initial severity and retries the same creation with create-only permission',async()=>{
 let offline=true;const bodies:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']);if(url.endsWith('/work-items/with-details')){bodies.push(String(init?.body));if(offline)throw new Error('offline');return ok({id:{value:body.id},type:'DEFECT'})}if(url.endsWith('/defects'))return ok(body);return ok({id:'e1'})}))
 const first=render(TestExecutionNewDefect,{props:{...props,initialSeverityEnabled:true}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷严重程度'),'MAJOR');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');first.unmount();offline=false
 const reopened=render(TestExecutionNewDefect,{props:{...props,initialSeverityEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));expect(await screen.findByLabelText('新缺陷严重程度')).toHaveValue('MAJOR');await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(reopened.emitted().created).toBeTruthy());expect(bodies).toHaveLength(2);expect(bodies[0]).toBe(bodies[1]);expect(JSON.parse(bodies[0]!)).toMatchObject({severity:'MAJOR'})
})
it('retries the same atomic creation after a lost link response without editing details',async()=>{
 let links=0;const calls:{url:string;method:string;body:string}[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const method=init?.method||'GET',body=String(init?.body||'');calls.push({url,method,body});if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(url.endsWith('/work-items/with-details'))return ok({id:{value:JSON.parse(body).id},type:'DEFECT'});if(url.endsWith('/defects')){if(++links===1)throw new Error('response lost');return ok(JSON.parse(body))}return ok({id:'e1'})}));const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷复现步骤'),'打开页面');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(view.emitted().created).toBeTruthy());const creates=calls.filter(x=>x.url.endsWith('/work-items/with-details'));expect(creates).toHaveLength(2);expect(creates[0]!.body).toBe(creates[1]!.body);expect(calls.some(x=>x.method==='PUT')).toBe(false)
})

it('creates detailed defects with create permission and retries the same atomic request',async()=>{
 let fail=true;const creates:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']);if(url.endsWith('/work-items/with-details')){creates.push(String(init?.body));if(fail){fail=false;throw new Error('offline')}return ok({id:{value:body.id},type:'DEFECT'})}if(url.endsWith('/defects'))return ok(body);return ok({id:'e1'})}));
 const view=render(TestExecutionNewDefect,{props:{...props,testContext:{version:1,steps:'登录',expected:'进入系统'}}});expect(screen.getByLabelText('新缺陷复现步骤')).toBeVisible();expect(screen.getByLabelText('新缺陷预期结果')).toBeVisible();expect(screen.getByLabelText('新缺陷实际结果')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷实际结果'),'无响应');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');view.unmount();const reopened=render(TestExecutionNewDefect,{props});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(reopened.emitted().created).toBeTruthy());expect(creates).toHaveLength(2);expect(creates[0]).toBe(creates[1]);expect(JSON.parse(creates[0]!)).toMatchObject({reproduction:'登录',expected:'进入系统',actual:'无响应'});
})
it('recovers an uncertain defect for the same local account after a new session',async()=>{
 const local='a'.repeat(43),next='b'.repeat(43),account='123e4567-e89b-42d3-a456-426614174000';let fail=true
 sessionStorage.setItem('devflow:local-token',local);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject:account}))
 const posts:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){posts.push(String(init.body));if(url.endsWith('/work-items'))return ok({id:{value:JSON.parse(String(init.body)).id},type:'DEFECT'});if(fail)throw new Error('offline');return ok(JSON.parse(String(init.body)))}return url.endsWith('/my-permissions')?ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']):ok({id:'e1'})}))
 const first=render(TestExecutionNewDefect,{props:{...props,accessToken:local}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'本地账号缺陷');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');first.unmount()
 sessionStorage.setItem('devflow:local-token',next);fail=false
 sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject:'223e4567-e89b-42d3-a456-426614174000'}))
 const another=render(TestExecutionNewDefect,{props:{...props,accessToken:next}});expect(screen.queryByRole('button',{name:'恢复未确认缺陷'})).not.toBeInTheDocument();another.unmount()
 sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject:account}))
 const reopened=render(TestExecutionNewDefect,{props:{...props,accessToken:next}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await screen.findByDisplayValue('本地账号缺陷');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}))
 await waitFor(()=>expect(reopened.emitted().created).toBeTruthy());expect(posts[0]).toBe(posts[2]);expect(posts[1]).toBe(posts[3])
})
it('fills only empty defect fields from the confirmed test version when requested',async()=>{render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']},testContext:{version:2,steps:'输入错误密码',expected:'显示错误提示',failureNotes:'原失败说明'}}});await fireEvent.update(screen.getByLabelText('新缺陷实际结果'),'无法登录');await fireEvent.update(screen.getByLabelText('新缺陷预期结果'),'保留人工预期');await fireEvent.click(screen.getByRole('button',{name:'带入第 2 版测试记录'}));expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue('输入错误密码');expect(screen.getByLabelText('新缺陷预期结果')).toHaveValue('保留人工预期');expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('无法登录')})
it('loads the execution pinned case version before filling a historical defect',async()=>{const fetcher=vi.fn(async(url:string)=>url.endsWith('/executions/e1')?ok({id:'e1',caseVersion:1}):url.endsWith('/versions/1')?ok({id:'c1',version:1,steps:'历史步骤',expected:'历史预期'}):{ok:false,status:404});vi.stubGlobal('fetch',fetcher);render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']},caseVersion:1}});await fireEvent.update(screen.getByLabelText('新缺陷实际结果'),'实际失败');await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));await waitFor(()=>expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue('历史步骤'));expect(screen.getByLabelText('新缺陷预期结果')).toHaveValue('历史预期');expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('实际失败');expect(fetcher.mock.calls.map(x=>x[0])).toEqual([expect.stringContaining('/executions/e1'),expect.stringContaining('/versions/1')])})
it('refuses changed execution versions and preserves the draft',async()=>{const fetcher=vi.fn().mockResolvedValue(ok({id:'e1',caseVersion:2}));vi.stubGlobal('fetch',fetcher);render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']},caseVersion:1}});await fireEvent.update(screen.getByLabelText('新缺陷实际结果'),'保留输入');await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));expect(await screen.findByRole('alert')).toHaveTextContent('执行版本已变化');expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('保留输入');expect(fetcher).toHaveBeenCalledTimes(1)})
it('reports revoked access before using historical test context',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']},caseVersion:1}});await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));await waitFor(()=>expect((view.emitted('access-denied') as unknown[][] | undefined)?.[0]?.[0]).toBe(403));expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue('')})
it('ignores historical lookup after the editor is closed',async()=>{let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn().mockReturnValue(delayed);vi.stubGlobal('fetch',fetcher);const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']},caseVersion:1}});await fireEvent.click(screen.getByRole('button',{name:'带入第 1 版测试记录'}));view.unmount();finish(ok({id:'e1',caseVersion:1}));await delayed;await new Promise(resolve=>setTimeout(resolve,0));expect(fetcher).toHaveBeenCalledTimes(1);expect(view.emitted('access-denied')).toBeUndefined()})
it('atomically records details for a creator with edit permission before linking',async()=>{
 const calls:{url:string;method:string;body:any}[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const method=init?.method||'GET',body=init?.body?JSON.parse(String(init.body)):null;calls.push({url,method,body});if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(method==='POST' && url.endsWith('/work-items/with-details'))return ok({id:{value:body.id},type:'DEFECT'});if(method==='POST' && url.endsWith('/defects'))return ok(body);return ok({id:'e1'})}));const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.update(screen.getByLabelText('新缺陷复现步骤'),'打开登录页');await fireEvent.update(screen.getByLabelText('新缺陷预期结果'),'进入系统');await fireEvent.update(screen.getByLabelText('新缺陷实际结果'),'显示错误');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await waitFor(()=>expect(view.emitted().created).toBeTruthy());const create=calls.find(x=>x.url.endsWith('/work-items/with-details'));expect(create?.body).toMatchObject({reproduction:'打开登录页',expected:'进入系统',actual:'显示错误'});expect(calls.findIndex(x=>x===create)).toBeLessThan(calls.findIndex(x=>x.url.endsWith('/defects') && x.method==='POST'));expect(calls.some(x=>x.method==='PUT')).toBe(false)
})
it('never overwrites existing defect details when retry encounters a concurrent edit',async()=>{
 let detailWrites=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(init?.method==='POST' && url.endsWith('/work-items'))return ok({id:{value:body.id},type:'DEFECT'});if(url.endsWith('/details')){if(init?.method==='PUT')detailWrites++;return ok({version:3,details:{description:'他人填写',reproduction:'',expected:'',actual:''}})}return ok({id:'e1'})}));seedLegacy('并发缺陷','原始步骤');const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));expect(await screen.findByRole('alert')).toHaveTextContent('详情已发生变化');expect(detailWrites).toBe(0);await fireEvent.click(screen.getByRole('button',{name:'核对已创建缺陷'}));expect(view.emitted().check).toBeTruthy();expect(sessionStorage.length).toBe(1)
})
it('lets the tester explicitly retain concurrent details and link without overwriting them',async()=>{
 let writes=0,links=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(init?.method==='POST' && url.endsWith('/work-items'))return ok({id:{value:body.id},type:'DEFECT'});if(url.endsWith('/details')){if(init?.method==='PUT')writes++;return ok({version:3,details:{description:'他人填写',reproduction:'其他步骤',expected:'',actual:''}})}if(init?.method==='POST' && url.endsWith('/defects')){links++;return ok(body)}return ok({id:'e1'})}));seedLegacy('并发缺陷','我的步骤');const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'保留现有详情并关联'}));expect(screen.getByText(/填写的详情不会写入/)).toBeVisible();expect(screen.getByLabelText('新缺陷复现步骤')).toHaveAttribute('readonly');expect(screen.getByLabelText('新缺陷复现步骤')).toBeEnabled();expect(links).toBe(0);await fireEvent.click(screen.getByRole('button',{name:'确认使用现有详情'}));await waitFor(()=>expect(view.emitted().created).toBeTruthy());expect(writes).toBe(0);expect(links).toBe(1)
})
it('remembers acceptance of existing details if association fails and the page is reopened',async()=>{
 let offline=true,updates=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM',...(offline?['UPDATE_WORK_ITEM']:[])]);if(init?.method==='POST' && url.endsWith('/work-items'))return ok({id:{value:body.id},type:'DEFECT'});if(url.endsWith('/details')){updates++;return ok({version:3,details:{description:'现有说明',reproduction:'',expected:'',actual:''}})}if(init?.method==='POST' && url.endsWith('/defects')){if(offline)throw new Error('offline');return ok(body)}return ok({id:'e1'})}));seedLegacy('并发缺陷','我的步骤');const first=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'保留现有详情并关联'}));await fireEvent.click(screen.getByRole('button',{name:'确认使用现有详情'}));await screen.findByRole('alert');first.unmount();offline=false;const again=render(TestExecutionNewDefect,{props});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await screen.findByDisplayValue('我的步骤');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(again.emitted().created).toBeTruthy());expect(updates).toBe(1);expect(sessionStorage.length).toBe(0)
})
it('recognizes details saved despite a lost response and never overwrites later changes during link retry',async()=>{
 let detail={description:'',reproduction:'',expected:'',actual:''},puts=0,links=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{const body=init?.body?JSON.parse(String(init.body)):null;if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(init?.method==='POST' && url.endsWith('/work-items'))return ok({id:{value:body.id},type:'DEFECT'});if(url.endsWith('/details') && init?.method==='PUT'){puts++;detail={description:body.description,reproduction:body.reproduction,expected:body.expected,actual:body.actual};throw new Error('lost response')}if(url.endsWith('/details'))return ok({version:puts?2:1,details:detail});if(init?.method==='POST' && url.endsWith('/defects')){if(++links===1)throw new Error('offline');return ok(body)}return ok({id:'e1'})}));seedLegacy('异常登录','先登录');const view=render(TestExecutionNewDefect,{props:{...props,selection:{...props.selection,permissions:[...props.selection.permissions,'UPDATE_WORK_ITEM']}}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建并关联'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await screen.findByRole('alert');detail={...detail,reproduction:'开发补充的步骤'};await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(view.emitted().created).toBeTruthy());expect(puts).toBe(1);expect(detail.reproduction).toBe('开发补充的步骤')
})
it('offers a copyable draft before reauthentication when storage is unavailable',async()=>{
 vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('quota')});vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:401})));const view=render(TestExecutionNewDefect,{props});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'需要保留的缺陷');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));expect((await screen.findByLabelText('未确认缺陷草稿') as HTMLTextAreaElement).value).toContain('需要保留的缺陷');expect(view.emitted()['session-expired']).toBeUndefined();expect(screen.getByRole('button',{name:'确认后重新登录'})).toBeEnabled()
})
it('exposes the unfinished title for the enclosing page to preserve on session loss',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>ok({items:[],nextCursor:null})));const view=render(TestExecutionDefects,{props:{...props,editable:true}});await screen.findByText('暂无关联缺陷。');await fireEvent.click(screen.getByRole('button',{name:'新建缺陷'}));await fireEvent.update(screen.getByLabelText('新缺陷标题'),'未提交的标题');await view.rerender({accessToken:''});expect((await screen.findByLabelText('未确认关联') as HTMLTextAreaElement).value).toContain('未提交的标题')
})
it('offers creation inside execution defects and protects an unfinished title from closing',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>ok({items:[],nextCursor:null})));const view=render(TestExecutionDefects,{props:{...props,editable:true}});await screen.findByText('暂无关联缺陷。');await fireEvent.click(screen.getByRole('button',{name:'新建缺陷'}));await fireEvent.update(screen.getByLabelText('新缺陷标题'),'验证边界');expect(screen.getByRole('button',{name:'关闭'})).toBeDisabled();expect((view.container.firstElementChild as HTMLElement).textContent).toContain('创建并关联缺陷')
})
it('creates a defect and safely retries the same link after a network failure',async()=>{
 let links=0;const requests:{url:string;body:string}[]=[];const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){requests.push({url,body:String(init.body)});if(url.endsWith('/work-items'))return ok({id:{value:JSON.parse(String(init.body)).id},type:'DEFECT'});if(++links===1)throw new Error('offline');return ok(JSON.parse(String(init.body)))}if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']);return ok({id:'e1'})});vi.stubGlobal('fetch',mock);const view=render(TestExecutionNewDefect,{props});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'登录失败');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(view.emitted().created).toBeTruthy());const creates=requests.filter(x=>x.url.endsWith('/work-items'));const linksRequests=requests.filter(x=>x.url.endsWith('/defects'));expect(creates).toHaveLength(2);expect(creates[0]!.body).toEqual(creates[1]!.body);expect(linksRequests[0]!.body).toEqual(linksRequests[1]!.body);expect(sessionStorage.length).toBe(0)
})
it('does not expose saved input when permissions change while checking the execution',async()=>{
 let checks=0;vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST')throw new Error('offline');if(url.endsWith('/my-permissions'))return ok(++checks===1?['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']:['VIEW']);return ok({id:'e1'})}));sessionStorage.setItem(`devflow:test-defect-create:${JSON.stringify(['issuer','alice','a','p','c1','e1'])}`,JSON.stringify({defectId:'a21d2503-4bda-414e-8ab8-e1a008b15a42',requestId:'17892bae-56b8-4c3f-b9a1-f37bb056aebf',title:'机密标题'}));render(TestExecutionNewDefect,{props});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await screen.findByRole('alert');expect(screen.queryByDisplayValue('机密标题')).not.toBeInTheDocument()
})
it('retains the retry record if the association response is for a different defect',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST')return url.endsWith('/work-items')?ok({id:{value:JSON.parse(String(init.body)).id},type:'DEFECT'}):ok({requestId:JSON.parse(String(init.body)).requestId,defectId:'different'});return url.endsWith('/my-permissions')?ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']):ok({id:'e1'})}));const view=render(TestExecutionNewDefect,{props});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'异常响应');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');expect(view.emitted().created).toBeUndefined();expect(sessionStorage.length).toBe(1)
})
it('restores the original request after reopening and retries without creating a different defect',async()=>{
 let offline=true;const posts:{url:string;body:string}[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){posts.push({url,body:String(init.body)});if(url.endsWith('/work-items'))return ok({id:{value:JSON.parse(String(init.body)).id},type:'DEFECT'});if(offline)throw new Error('offline');return ok(JSON.parse(String(init.body)))}return url.endsWith('/my-permissions')?ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']):ok({id:'e1'})}));const first=render(TestExecutionNewDefect,{props});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'恢复后重试');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByRole('alert');first.unmount();offline=false;const reopened=render(TestExecutionNewDefect,{props});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await screen.findByDisplayValue('恢复后重试');await fireEvent.click(screen.getByRole('button',{name:'重试创建并关联'}));await waitFor(()=>expect(reopened.emitted().created).toBeTruthy());expect(posts[0]!.body).toBe(posts[2]!.body);expect(posts[1]!.body).toBe(posts[3]!.body);expect(sessionStorage.length).toBe(0)
})
it('keeps the pending request private and refuses recovery after permission revocation',async()=>{
 const mock=vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST')throw new Error('offline');if(url.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS','CREATE_WORK_ITEM']);return ok({id:'e1'})});vi.stubGlobal('fetch',mock);const view=render(TestExecutionNewDefect,{props});await fireEvent.update(screen.getByLabelText('新缺陷标题'),'敏感缺陷');await fireEvent.click(screen.getByRole('button',{name:'创建并关联缺陷'}));await screen.findByText(/缺陷可能已创建/);view.unmount();vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):ok({id:'e1'})));render(TestExecutionNewDefect,{props});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认缺陷'}));await screen.findByRole('alert');expect(screen.queryByDisplayValue('敏感缺陷')).not.toBeInTheDocument();expect(sessionStorage.length).toBe(1)
})

it.each(['PASS', 'BLOCKED'])('keeps the actual defect result empty for a %s execution', async result => {
  vi.stubGlobal('fetch', vi.fn(async (url:string) => url.endsWith('/executions/e1')
    ? ok({id:'e1', caseVersion:1, result, notes:'执行备注'})
    : ok({id:'c1', version:1, steps:'打开回执', expected:'显示回执'})))
  render(TestExecutionNewDefect, {props:{...props, caseVersion:1}})
  await fireEvent.click(screen.getByRole('button', {name:'带入第 1 版测试记录'}))
  await waitFor(() => expect(screen.getByLabelText('新缺陷复现步骤')).toHaveValue('打开回执'))
  expect(screen.getByLabelText('新缺陷实际结果')).toHaveValue('')
})
