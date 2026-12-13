import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import WorkItemWorkspace from '../src/components/WorkItemWorkspace.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
it('shows severity and sends it to the server for filtering',async()=>{
 const defect={id:{value:'i'},title:'登录失败',status:'TODO',version:1,type:'DEFECT'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/planned-page')?ok({items:[{item:defect,priority:'NORMAL',startDate:null,dueDate:null,severity:'MAJOR'}],nextCursor:null}):ok([]))
 vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']},compact:true,active:true,plannedListEnabled:true,severityEnabled:true}})
 expect(await screen.findByText('严重程度：严重')).toBeVisible()
 await fireEvent.update(screen.getByLabelText('缺陷严重程度筛选'),'MAJOR')
 await fireEvent.click(screen.getByRole('button',{name:'应用筛选'}))
 await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>String(url).includes('/planned-page') && String(url).includes('severity=MAJOR'))).toBe(true))
})
it.each([false,true])('creates a defect with initial severity, planned=%s',async(planned)=>{
 const calls:{url:string;body:Record<string,unknown>}[]=[]
 const fetcher=vi.fn(async(url:string,init?:RequestInit)=>{if(init?.method==='POST'){const body=JSON.parse(String(init.body));calls.push({url,body});return ok({id:{value:body.id},title:body.title,status:'TODO',version:1,type:'DEFECT'})}return ok([])})
 vi.stubGlobal('fetch',fetcher)
 render(WorkItemWorkspace,{props:{accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']},compact:true,active:true,initialSeverityEnabled:true,standaloneInitialPlanEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项类型'),'DEFECT');await fireEvent.update(screen.getByLabelText('工作项标题'),'缺陷');await fireEvent.update(screen.getByLabelText('新工作项严重程度'),'CRITICAL')
 if(planned)await fireEvent.update(screen.getByLabelText('新工作项计划完成'),'2026-12-20')
 await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await waitFor(()=>expect(calls).toHaveLength(1));expect(calls[0]!.url).toContain(planned?'/with-initial-plan':'/with-details');expect(calls[0]!.body).toMatchObject({title:'缺陷',severity:'CRITICAL'})
})
it('restores the original severity when the creation response is lost',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`;let offline=true;const bodies:string[]=[]
 vi.stubGlobal('fetch',vi.fn(async(url:string,init?:RequestInit)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW','CREATE_WORK_ITEM']);if(init?.method==='POST'){bodies.push(String(init.body));if(offline)throw Error('offline');const body=JSON.parse(String(init.body));return ok({id:{value:body.id},title:body.title,status:'TODO',version:1,type:'DEFECT'})}return ok([])}))
 const props={accessToken:token,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','CREATE_WORK_ITEM']},compact:true,active:true,initialSeverityEnabled:true}
 const first=render(WorkItemWorkspace,{props});await fireEvent.click(await screen.findByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项类型'),'DEFECT');await fireEvent.update(screen.getByLabelText('工作项标题'),'未确认缺陷');await fireEvent.update(screen.getByLabelText('新工作项严重程度'),'MINOR');await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}));await screen.findByRole('button',{name:'重试创建'});first.unmount();offline=false
 render(WorkItemWorkspace,{props});await waitFor(()=>expect(screen.getByLabelText('新工作项严重程度')).toHaveValue('MINOR'));await fireEvent.click(screen.getByRole('button',{name:'重试创建'}));await waitFor(()=>expect(bodies).toHaveLength(2));expect(bodies[0]).toBe(bodies[1])
})
