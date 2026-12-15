import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'
import ProductShell from '../src/components/ProductShell.vue'
async function clickReady(name:string):Promise<void>{await new Promise(resolve=>setTimeout(resolve,0));if(name==='查看关联需求' && screen.queryByRole('button',{name:'刷新关联需求'}))return;const button=await screen.findByRole('button',{name});await waitFor(()=>expect(button).toBeEnabled());await fireEvent.click(button)}
const orgs = {items:[{id:{value:'t'},name:'研发中心'}],incomplete:false}
const base = { productVersion:'test', modules:['project','work-item','requirement'], capabilities:['project-directory','work-item-api','requirement-api','requirement-work-item-link'], projectName:'示例项目', projectIdentifier:'p', accessToken:'token' }
beforeEach(() => { history.replaceState(null,'',location.pathname) })
afterEach(() => { vi.unstubAllGlobals(); history.replaceState(null,'',location.pathname) })
function stubFetch(mock: (...args: any[]) => any): void {
  vi.stubGlobal('fetch', vi.fn((...args: any[]) => {
    if (String(args[0]).endsWith('/my-permissions')) return Promise.resolve({ ok: true, json: async () => ({ success: true, result: ['VIEW', 'MANAGE_PROJECT', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM', 'EDIT_REQUIREMENT', 'LOG_TIME'] }) })
    const result = mock(...args)
    if (!String(args[0]).includes('/projects/page?')) return result
    return Promise.resolve(result).then(async (response: any) => {
      if (!response?.ok) return response
      const payload = await response.json()
      return { ...response, json: async () => Array.isArray(payload.result) ? { ...payload, result: { items: payload.result, nextCursor: null } } : payload }
    })
  }))
}
describe('personal-first navigation', () => {
 it('does not change time filters when a workbench draft blocks a metrics jump',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/workbench/preferences'?ok({revision:1,preset:'default',order:['work-items','personal-metrics'],hidden:[]}):ok({items:[],incomplete:false})))
  let blocked=true;const setRange=vi.fn()
  const portfolio=defineComponent({setup(_,context){context.expose({canSwitchProject:()=>!blocked});return()=>h('div','工作项草稿')}})
  const time=defineComponent({setup(_,context){context.expose({canSwitchProject:()=>true,setRange});return()=>h('div','工时')}})
  const metrics=defineComponent({props:{compact:Boolean},emits:['open-time'],setup(props,{emit}){return()=>props.compact?h('button',{onClick:()=>emit('open-time',{from:'2026-12-01',to:'2026-12-07'})},'统计工时入口'):null}})
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-time-portfolio','personal-workbench-settings','personal-workbench-metrics-widget']},global:{stubs:{PersonalPortfolio:portfolio,PersonalTime:time,PersonalMetrics:metrics}}})
  const link=await screen.findByRole('button',{name:'统计工时入口'});await fireEvent.click(link);expect(screen.getByRole('alert')).toHaveTextContent('当前内容尚未保存');expect(location.hash).not.toBe('#/my-time');expect(setRange).not.toHaveBeenCalled()
  blocked=false;await fireEvent.click(link);expect(location.hash).toBe('#/my-time');expect(setRange).toHaveBeenCalledWith('2026-12-01','2026-12-07',undefined,undefined,undefined)
 })
 it('opens the matching project defect list from the severity summary',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const calls:string[]=[]
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{calls.push(url);if(url==='/api/v1/my/recent-projects'&&options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary/defect-severity'))return ok([{severity:'CRITICAL',open:2,done:0,unknownStatus:0}]);if(url.endsWith('/summary/status'))return ok([]);if(url.includes('/work-items/planned-page'))return ok({items:[],nextCursor:null});if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);return ok([])}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','work-item-status-summary','work-item-planned-list','defect-severity','defect-severity-summary']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看未完成致命缺陷'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await waitFor(()=>expect(calls.some(url=>url.includes('/planned-page')&&url.includes('severity=CRITICAL')&&url.includes('unfinished=true')&&url.includes('type=DEFECT'))).toBe(true))
 })
 it('keeps personal time open while an approval request is unconfirmed',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},entry={id:'e',workItemId:{value:'i'},workDate:'2026-11-19',hours:1,activity:'研发',description:'联调',version:1,voided:false};vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/time-entries')return ok({items:[{project,entry}],incomplete:false});if(url.endsWith('/approval') && options?.method==='POST')throw new Error('offline');if(url.endsWith('/approval'))return ok({status:'DRAFT',revision:0,entryVersion:1});return ok({items:[],incomplete:false})}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-time-portfolio','time-entry-approval']}});await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await fireEvent.click(await screen.findByRole('button',{name:'审批工时 e'}));await screen.findByRole('button',{name:'刷新审批状态'});await fireEvent.click(await screen.findByRole('button',{name:'提交审批'}));await screen.findByText('结果尚未确认，请重试原请求。');await fireEvent.click(screen.getByRole('link',{name:'我的工作'}));expect(location.hash).toBe('#/my-time');expect(screen.getByRole('button',{name:'重试审批操作'})).toBeVisible()
 })
 it('returns from a test-linked defect to the authorized execution and refreshes links',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),testCase={id:'c1',version:1,title:'登录验证',steps:'登录',expected:'成功'},run={id:'e1',caseVersion:1,result:'FAIL',notes:'失败',actorSubject:'tester',executedAt:'2026-11-20'},defect={id:{value:'d1'},title:'登录缺陷',type:'DEFECT',status:'TODO',version:1};let permissions=0,links=0,revoked=false,failReturn=false
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions')){permissions++;if(failReturn){failReturn=false;throw new Error('offline')}return ok(revoked?[]:['VIEW'])}if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/work-items/d1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/d1'))return ok(defect);if(url.endsWith('/test-cases/c1/executions/e1/defects')){links++;return ok({items:[{requestId:'l',defectId:'d1'}],nextCursor:null})}if(url.endsWith('/test-cases/c1/executions/e1'))return ok(run);if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase);if(url.includes('/test-cases/c1/executions/page'))return ok({items:[run],nextCursor:null});if(url.endsWith('/test-cases'))return ok([testCase]);if(url.endsWith('/work-items'))return ok([]);throw new Error(url)}))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-recent-projects','test-management-api','test-execution-defect-links']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'测试'}));await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录验证'}));await fireEvent.click(await screen.findByRole('button',{name:'查看执行 e1 的关联缺陷'}));await fireEvent.click(await screen.findByRole('button',{name:'登录缺陷'}));expect(await screen.findByRole('dialog',{name:'登录缺陷'})).toBeVisible();expect(screen.queryByRole('button',{name:'返回测试记录'})).not.toBeInTheDocument();failReturn=true;await clickReady('关闭详情');expect(await screen.findByText('测试记录暂时无法打开，请重试。')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'返回测试记录'}));await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect(await screen.findByText('登录验证 · 执行记录')).toBeVisible();expect(await screen.findByRole('button',{name:'登录缺陷'})).toBeVisible();expect(permissions).toBeGreaterThanOrEqual(2);expect(links).toBe(2);await fireEvent.click(screen.getByRole('button',{name:'登录缺陷'}));expect(await screen.findByRole('dialog',{name:'登录缺陷'})).toBeVisible();revoked=true;await clickReady('关闭详情');await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(screen.queryByText('登录验证 · 执行记录')).not.toBeInTheDocument()
 },15000)
 it('shows authorized project hierarchy and rechecks access when entering a child',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:url.includes('/child/')?'子项目':'项目'});if(url.includes('/p/hierarchy/children'))return ok({items:[{project:{tenantId:{value:'t'},localId:'child'},name:'子项目'}],nextCursor:null,incomplete:false});if(url.endsWith('/p/hierarchy'))return ok({parent:null,revision:0});if(url.includes('/child/hierarchy/children'))return ok({items:[],nextCursor:null,incomplete:false});if(url.endsWith('/child/hierarchy'))return ok({parent:{tenantId:{value:'t'},localId:'p'},revision:1});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)});vi.stubGlobal('fetch',fetcher)
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','project-hierarchy']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'进入子项目 子项目'}));expect(await screen.findByRole('button',{name:'切换项目：子项目'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.endsWith('/projects/child/my-permissions'))).toBe(true)
 })
 it('registers time for a searched work item and returns to the personal time page',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'i'},title:'接口联调',type:'TASK',status:'TODO',version:1};let records=0
  const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url.startsWith('/api/v1/my/time-entries')){records++;return ok({items:[],incomplete:false})}if(url.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口联调',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME']);if(url.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/i'))return ok(item);if(url.endsWith('/time-entries')&&options?.method==='POST'){const body=JSON.parse(String(options.body));return ok({...body,workItemId:{value:body.workItemId},version:1,voided:false})};if(url.endsWith('/work-items'))return ok([]);throw new Error(url)});vi.stubGlobal('fetch',fetcher)
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-time-portfolio','time-entry-api','personal-search','personal-search-kind-filter']}});await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口联调'}));expect(await screen.findByLabelText('工作日期')).toBeVisible();await fireEvent.update(screen.getByLabelText('工作日期'),'2026-11-22');await fireEvent.update(screen.getByLabelText('登记小时'),'2');const inline=screen.getByRole('region',{name:'快速登记工时'});await fireEvent.click(within(inline).getByRole('button',{name:'登记工时'}));expect(await within(inline).findByText('工时已登记。')).toBeVisible();await fireEvent.click(within(inline).getByRole('button',{name:'关闭'}));await waitFor(()=>expect(location.hash).toBe('#/my-time'));expect(records).toBeGreaterThanOrEqual(2);expect(fetcher.mock.calls.some(([url,options])=>url.endsWith('/time-entries')&&options?.method==='POST')).toBe(true)
 })
 it('does not open searched time registration if logging permission has been revoked',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const fetcher=vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/time-entries'))return ok({items:[],incomplete:false});if(url.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'权限变化任务',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);throw new Error(url)});vi.stubGlobal('fetch',fetcher)
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-time-portfolio','time-entry-api','personal-search','personal-search-kind-filter']}});await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await fireEvent.click(await screen.findByRole('button',{name:'登记工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'任务');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 权限变化任务'}));expect(await screen.findByText('项目或工时权限已变化，请重新选择。')).toBeVisible();expect(location.hash).toBe('#/my-time');expect(fetcher.mock.calls.some(([url])=>url.endsWith('/work-items/i'))).toBe(false)
 })
 it.each(['REQUIREMENT','TEST_CASE'])('does not navigate to a delayed %s search result after leaving the workbench',async(kind)=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let finish!:(value:unknown)=>void,requested=false;const delayed=new Promise(resolve=>{finish=resolve})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind,items:[{id:'x1',title:'搜索事项',type:kind,status:null,version:1}],nextCursor:null}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/requirements/x1/versions/1') || url.endsWith('/test-cases/x1/versions/1')){requested=true;return delayed}if(url.endsWith('/requirements')||url.endsWith('/test-cases'))return ok([]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)}))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-search','test-management-api']}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'搜索');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 搜索事项'}));await waitFor(()=>expect(requested).toBe(true))
  location.hash='#/my-time';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok({id:'x1',version:1,title:'搜索事项',description:'内容',steps:'步骤',expected:'通过'}));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/my-time');screen.queryAllByText('步骤').forEach(node=>expect(node).not.toBeVisible())
 })
 it('returns from a searched requirement and refreshes its search results',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement={id:'x1',version:1,title:'搜索事项',description:'内容'};let searches=0
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/search?')){searches++;return ok({groups:[{project,kind:'REQUIREMENT',items:[{id:'x1',title:'搜索事项',type:'REQUIREMENT',status:null,version:1}],nextCursor:null}],incomplete:false})}if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/requirements/x1/versions/1'))return ok(requirement);if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-search']}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'搜索');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 搜索事项'}));const dialog=await screen.findByRole('dialog',{name:'搜索事项'});await fireEvent.click(within(dialog).getByRole('button',{name:'关闭需求详情'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(await screen.findByRole('button',{name:'查看 搜索事项'})).toBeVisible();expect(searches).toBe(2);expect(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')).toHaveValue('搜索')
 })
 it('returns from a searched test case to refreshed search results',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:'x1',version:1,title:'登录用例',steps:'输入账号',expected:'登录成功'};let searches=0
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/search?')){searches++;return ok({groups:[{project,kind:'TEST_CASE',items:[{id:'x1',title:'登录用例',type:'TEST_CASE',status:null,version:1}],nextCursor:null}],incomplete:false})}if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/test-cases/x1/versions/1'))return ok(item);if(url.endsWith('/test-cases'))return ok([item]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)}))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-search','test-management-api']}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 登录用例'}));expect(await screen.findByText('输入账号')).toBeVisible();await fireEvent.click(within(screen.getByLabelText('用例详情')).getByRole('button',{name:'关闭详情'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(await screen.findByRole('button',{name:'查看 登录用例'})).toBeVisible();expect(searches).toBe(2);expect(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果')).toHaveValue('登录')
 })
 it('abandons a search result if the user leaves while project permission is checked',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let finish!:(value:unknown)=>void,requested=false;const delayed=new Promise(resolve=>{finish=resolve})
  const fetcher=vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'REQUIREMENT',items:[{id:'x1',title:'搜索事项',type:'REQUIREMENT',status:null,version:1}],nextCursor:null}],incomplete:false});if(url.endsWith('/my-permissions')){requested=true;return delayed}if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)});vi.stubGlobal('fetch',fetcher)
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-search']}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'搜索');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 搜索事项'}));await waitFor(()=>expect(requested).toBe(true));location.hash='#/my-time';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok(['VIEW']));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/my-time');expect(fetcher.mock.calls.some(([url])=>url.endsWith('/summary'))).toBe(false)
 })
 it('does not offer time registration when typed search is unavailable',async()=>{
  const ok={ok:true,json:async()=>({success:true,result:{items:[],incomplete:false}})};vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-time-portfolio','time-entry-api','personal-search']}});await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await screen.findByText('当前筛选条件下没有工时记录。');expect(screen.queryByRole('button',{name:'登记工时'})).not.toBeInTheDocument()
 })
 it('exposes authorized status repair in delivery metrics and prevents switching projects while editing',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT','UPDATE_WORK_ITEM']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.includes('/summary/status-v2/unknown?'))return ok({items:[{id:'i1',title:'异常任务',rawStatus:'bad',version:1}],nextCursor:null});if(url.includes('/summary/status-v2'))return ok([{type:'TASK',status:'UNKNOWN',count:1}]);if(url.includes('/work-items'))return ok([]);return ok([])}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','work-item-status-summary','work-item-status-summary-v2','work-item-unknown-status-details','work-item-unknown-status-repair']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看状态异常任务'}));await fireEvent.click(await screen.findByRole('button',{name:'更正状态'}));expect(screen.getByRole('button',{name:'确认更正'})).toBeVisible();await fireEvent.update(screen.getByLabelText('更正原因'),'保留草稿');await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));expect(await screen.findByLabelText('更正原因')).toHaveValue('保留草稿')
 })
 it('returns to the filtered personal workbench after closing an assigned item',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:'d1'},title:'验证缺陷',type:'DEFECT',status:'TODO',version:1},project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let reads=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/work-items'){reads++;return ok({items:[{project,item}],incomplete:false})}if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/work-items/d1'))return ok(item);if(url.endsWith('/work-items/d1/details'))return ok({version:1,details:{description:'待处理说明',reproduction:'',expected:'',actual:''}});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server']}});await screen.findByRole('button',{name:'处理 验证缺陷'});await fireEvent.update(screen.getByLabelText('工作项类型筛选'),'DEFECT');await fireEvent.click(screen.getByRole('button',{name:'处理 验证缺陷'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await clickReady('关闭详情');await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(await screen.findByLabelText('工作项类型筛选')).toHaveValue('DEFECT');expect(await screen.findByRole('button',{name:'处理 验证缺陷'})).toBeVisible();expect(reads).toBeGreaterThanOrEqual(2)
 })
 it('does not navigate to a work item after leaving while its permission check is pending',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:'d1'},title:'延迟任务',type:'TASK',status:'TODO',version:1},project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let resolve!:(value:unknown)=>void;const pending=new Promise(done=>{resolve=done});const fetcher=vi.fn(async(url:string)=>{if(url==='/api/v1/my/work-items')return ok({items:[{project,item}],incomplete:false});if(url.endsWith('/my-permissions'))return pending;if(url==='/api/v1/my/tenants')return ok(orgs);throw new Error(`unexpected ${url}`)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server']}});await fireEvent.click(await screen.findByRole('button',{name:'处理 延迟任务'}));await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(location.hash).toBe('#/projects'));resolve(ok(['VIEW']));await new Promise(done=>setTimeout(done,0));expect(location.hash).toBe('#/projects');expect(fetcher.mock.calls.some(([url])=>url.endsWith('/work-items/d1'))).toBe(false)
 })
 it.each(['item','details'])('does not retain a late personal work %s response after leaving',async stage=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:'d1'},title:'我的延迟任务',type:'TASK',status:'TODO',version:1},project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};let finish!:(value:unknown)=>void,requested=false;const pending=new Promise(resolve=>{finish=resolve})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/work-items')return ok({items:[{project,item}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/work-items/d1/details')){if(stage==='details'){requested=true;return pending}return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})}if(url.endsWith('/work-items/d1')){if(stage==='item'){requested=true;return pending}return ok(item)}if(url.endsWith('/work-items'))return ok([]);throw Error(url)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server']}});await fireEvent.click(await screen.findByRole('button',{name:'处理 我的延迟任务'}));await waitFor(()=>expect(requested).toBe(true));location.hash='#/projects';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok(stage==='item'?item:{version:1,details:{description:'',reproduction:'',expected:'',actual:''}}));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/projects');expect(screen.queryByRole('dialog',{name:'我的延迟任务'})).not.toBeInTheDocument();await fireEvent.click(await screen.findByRole('link',{name:'工作项'}));expect(screen.queryByRole('dialog',{name:'我的延迟任务'})).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'我的延迟任务'})).not.toBeInTheDocument()
 })
 it('returns from a linked test execution to a freshly authorized defect',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'d1'},title:'登录缺陷',type:'DEFECT',status:'TODO',version:1};const testCase={id:'c1',version:1,title:'登录验证',steps:'登录步骤',expected:'成功'};let reads=0;let revoked=false
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.includes('/work-items/page?'))return ok({items:[item],nextCursor:null});if(url.endsWith('/work-items'))return ok([item]);if(url.endsWith('/work-items/d1')){reads++;return revoked?{ok:false,status:403}:ok(item)}if(url.endsWith('/work-items/d1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/d1/test-executions'))return ok({items:[{linkId:'l',caseId:'c1',executionId:'e1',caseVersion:1,caseTitle:'登录验证',result:'FAIL',actorSubject:'tester',executedAt:'2026-11-20'}],nextCursor:null});if(url.endsWith('/test-cases/c1/executions/e1'))return ok({id:'e1',caseId:'c1',caseVersion:1,result:'FAIL',notes:'失败',actorSubject:'tester',executedAt:'2026-11-20'});if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase);if(url.endsWith('/test-cases'))return ok([testCase]);throw new Error(`unexpected ${url}`)}));
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','test-execution-defect-links']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 登录缺陷'}));await clickReady('查看关联测试');await clickReady('登录验证');await waitFor(()=>expect(location.hash).toBe('#/test-cases'));await screen.findByRole('button',{name:'查看用例 登录验证'});await waitFor(()=>expect(screen.getByRole('button',{name:'返回缺陷'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'返回缺陷'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));expect(reads).toBe(1);expect(await screen.findByLabelText('工作说明')).toBeVisible();await clickReady('查看关联测试');await clickReady('登录验证');await waitFor(()=>expect(location.hash).toBe('#/test-cases'));await waitFor(()=>expect(screen.getByRole('button',{name:'返回缺陷'})).toBeEnabled());revoked=true;await fireEvent.click(screen.getByRole('button',{name:'返回缺陷'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(screen.queryByLabelText('工作说明')).not.toBeInTheDocument()
 })
 it('keeps project overview available when only requirement activity is enabled',async()=>{
  history.replaceState(null,'','#/project-overview')
  render(ProductShell,{props:{...base,modules:['project','requirement'],capabilities:['project-directory','requirement-api','requirement-status-activity']}})
  expect(screen.getByRole('link',{name:'概览'})).toBeVisible()
  expect(screen.getByText('先选择一个项目')).toBeVisible()
 })
 it('keeps project overview available when only testing activity is enabled',async()=>{
  history.replaceState(null,'','#/project-overview')
  render(ProductShell,{props:{...base,modules:['project','test-management'],capabilities:['project-directory','test-management-api','test-execution-project-page']}})
  expect(screen.getByRole('link',{name:'概览'})).toBeVisible()
  expect(screen.getByText('先选择一个项目')).toBeVisible()
 })
 it('keeps project directory usable when no project business module is available',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
   if(url==='/api/v1/my/tenants')return ok(orgs)
   if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,modules:['project'],capabilities:['project-directory']}})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}))
  expect(location.hash).toBe('#/projects')
  expect(await screen.findByText('项目',{selector:'.selected-project strong'})).toBeVisible()
 })
 it('opens iterations when only project management is enabled',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
   if(url==='/api/v1/my/tenants')return ok(orgs)
   if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.endsWith('/iterations'))return ok({items:[],nextCursor:null})
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,modules:['project'],capabilities:['project-directory','project-iterations']}})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}))
  await waitFor(()=>expect(location.hash).toBe('#/iterations'))
  expect(await screen.findByText('暂无迭代。')).toBeVisible()
 })
 it('opens assigned work from the project overview',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  const item={id:{value:'i1'},title:'项目中的任务',status:'TODO',type:'TASK',version:1}
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.endsWith('/summary'))return ok({name:'项目'})
   if(url.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null})
   if(url.endsWith('/work-items/i1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})
   if(url.endsWith('/work-items/i1'))return ok(item)
   if(url.endsWith('/work-items'))return ok([])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}))
  await fireEvent.click(await screen.findByRole('link',{name:'概览'}))
  await fireEvent.click(await screen.findByRole('button',{name:'处理 项目中的任务'}))
  expect(await screen.findByRole('dialog',{name:'项目中的任务'})).toBeVisible()
  expect(location.hash).toBe('#/work-items')
 })
 it('opens an activity from project time statistics with scoped details',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),calls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{calls.push(url);if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','VIEW_PROJECT_TIME']);if(url.includes('/time-entries/summary'))return ok({entryCount:1,hours:2,people:[],workItems:[],activities:[{activity:'研发',entryCount:1,hours:2}]});if(url.includes('/time-entries/project-page'))return ok({items:[],nextCursor:null});if(url.includes('/work-items'))return ok([]);return ok([])}));
  render(ProductShell,{props:{...base,modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-recent-projects','time-entry-api','project-time-activity-filter']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看研发工时明细'}));expect(await screen.findByLabelText('项目工时类型筛选')).toHaveValue('研发');expect(screen.getByLabelText('仅有效工时')).toBeChecked();await waitFor(()=>expect(calls.some(url=>url.includes('/time-entries/project-page') && new URL(url,'http://localhost').searchParams.get('activity')==='研发' && new URL(url,'http://localhost').searchParams.get('activeOnly')==='true')).toBe(true));
 })
 it('keeps the simple personal workbench open when the work item cannot be loaded',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:'i1'},title:'暂不可用任务',status:'TODO',type:'TASK',version:1}
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(url.endsWith('/work-items/i1'))throw Error('offline');if(url.endsWith('/work-items'))return ok([]);throw Error(url)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(within(screen.getByRole('navigation',{name:'全局导航'})).getByRole('link',{name:'我的工作'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'));await fireEvent.click(await screen.findByRole('button',{name:'处理 暂不可用任务'}));expect(await screen.findByText('工作项未能打开，请检查项目权限后重试。')).toBeVisible();expect(location.hash).toBe('#/my-work');expect(screen.getByRole('button',{name:'处理 暂不可用任务'})).toBeVisible()
 })
 it('returns from a work item to the selected project date metric',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const task={id:{value:'w'},title:'逾期任务',type:'TASK',status:'TODO',version:1};let detailReads=0;
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{const u=new URL(url,'http://local');if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(u.pathname.endsWith('/summary/planned-date/items')){detailReads++;return ok({items:[task],nextCursor:null})}if(u.pathname.endsWith('/summary/planned-date'))return ok({asOf:u.searchParams.get('asOf'),items:[{type:'TASK',overdue:1,unscheduled:0,unknownStatus:0}]});if(u.pathname.endsWith('/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);if(u.pathname.endsWith('/w/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(u.pathname.endsWith('/w'))return ok(task);if(url.includes('/work-items'))return ok([]);return ok([])}));
  render(ProductShell,{props:{...base,modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-recent-projects','work-item-status-summary','work-item-planned-date-summary','work-item-planned-date-details']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看逾期任务'}));await fireEvent.click(await screen.findByRole('button',{name:'逾期任务'}));expect(await screen.findByRole('dialog',{name:'逾期任务'})).toBeVisible();await clickReady('关闭详情');await waitFor(()=>expect(location.hash).toBe('#/project-metrics'));expect(await screen.findByRole('button',{name:'逾期任务'})).toBeVisible();expect(detailReads).toBe(2)
 })
 it('opens a requirement from the overview status history',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  const requirement={id:'r1',version:2,title:'客户登记',description:'说明'}
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.includes('/requirements/activity/status'))return ok([{id:'r1',version:2,title:'客户登记',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T07:00:00Z'}])
   if(url.endsWith('/summary'))return ok({name:'项目'})
   if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/requirements/r1/versions/2'))return ok(requirement)
   if(url.endsWith('/requirements'))return ok([requirement])
   if(url.endsWith('/work-items'))return ok([])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','requirement-status-activity']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}))
  await fireEvent.click(await screen.findByRole('link',{name:'概览'}))
  await fireEvent.click(await screen.findByRole('button',{name:'查看需求 客户登记'}))
  expect(await screen.findByRole('dialog',{name:'客户登记'})).toBeVisible();expect(location.hash).toBe('#/requirements')
 })
 it('opens the exact test execution from project activity',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  const run={id:'e1',caseId:'c1',caseVersion:2,result:'PASS',executedAt:'2026-11-20T08:00:00'}
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.includes('/test-cases/executions/project-page'))return ok({items:[{...run,caseTitle:'登录测试'}],nextCursor:null})
   if(url.endsWith('/test-cases/c1/executions/e1'))return ok(run)
   if(url.endsWith('/test-cases/c1/versions/2'))return ok({id:'c1',version:2,title:'登录测试',steps:'步骤',expected:'结果'})
   if(url.endsWith('/summary'))return ok({name:'项目'})
   if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/work-items'))return ok([])
   if(url.endsWith('/test-cases'))return ok([])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-recent-projects','test-management-api','test-execution-project-page']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}))
  await fireEvent.click(await screen.findByRole('link',{name:'概览'}))
  await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 登录测试'}))
  await waitFor(()=>expect(location.hash).toBe('#/test-cases'))
  expect(await screen.findByText('登录测试 · 执行记录')).toBeVisible()
 })
 it.each(['work','requirement','test'] as const)('clears project activity when %s detail access is revoked',async(kind)=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  const work={itemId:{value:'i1'},title:'受限任务',type:'TASK',version:2,from:'TODO',to:'IN_PROGRESS',actorSubject:'开发',occurredAt:'2026-11-20T07:00:00Z'}
  const req={id:'r1',version:2,title:'受限需求',revision:1,from:'PLANNED',to:'IN_PROGRESS',actorSubject:'产品',occurredAt:'2026-11-20T07:00:00Z'}
  const run={id:'e1',caseId:'c1',caseVersion:2,caseTitle:'受限测试',result:'PASS',executedAt:'2026-11-20T07:00:00'}
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.includes('/work-items/activity/status'))return ok([work])
   if(url.includes('/requirements/activity/status'))return ok([req])
   if(url.includes('/test-cases/executions/project-page'))return ok({items:[run],nextCursor:null})
   if(url.endsWith('/work-items/i1') || url.endsWith('/requirements/r1/versions/2') || url.endsWith('/test-cases/c1/executions/e1'))return {ok:false,status:403}
   if(url.endsWith('/summary'))return ok({name:'项目'})
   if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/work-items') || url.endsWith('/requirements') || url.endsWith('/test-cases'))return ok([])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-recent-projects','project-status-activity','requirement-status-activity','test-management-api','test-execution-project-page']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'概览'}))
  await fireEvent.click(await screen.findByRole('button',{name:kind==='work'?'查看工作项 受限任务':kind==='requirement'?'查看需求 受限需求':'查看测试执行 受限测试'}))
  await waitFor(()=>expect(location.hash).toBe('#/my-work'))
  expect(screen.queryByText('受限任务')).not.toBeInTheDocument();expect(screen.queryByText('受限需求')).not.toBeInTheDocument();expect(screen.queryByText('受限测试')).not.toBeInTheDocument()
  expect(screen.getByRole('alert')).toHaveTextContent('项目访问权限已变化')
 })
 it('opens the filtered project list from an overview status card',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW'])
   if(url.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'BLOCKED',count:3}])
   if(url.endsWith('/summary'))return ok({name:'项目'})
   if(url.endsWith('/work-items/mine') || url.includes('/work-items/page?'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/work-items'))return ok([])
   throw new Error(`unexpected ${url}`)
  })
  vi.stubGlobal('fetch',fetcher)
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','work-item-status-summary']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}))
  await fireEvent.click(await screen.findByRole('link',{name:'概览'}))
  await fireEvent.click(await screen.findByRole('button',{name:'已阻塞任务 3'}))
  await waitFor(()=>expect(location.hash).toBe('#/work-items'))
  await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>String(url).includes('type=TASK') && String(url).includes('status=BLOCKED'))).toBe(true))
 })
 it('revalidates a recent project before opening it',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'旧名称'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'当前名称'});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${url}`)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 旧名称'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));expect(screen.getAllByText('当前名称').length).toBeGreaterThan(0);expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/projects/p/my-permissions',expect.anything())})
 it('does not open a recently revoked project',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>url==='/api/v1/my/recent-projects'?ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'旧项目'}],incomplete:false}):{ok:false,status:403}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 旧项目'}));expect(await screen.findByRole('alert')).toHaveTextContent('项目访问权限已变化');expect(location.hash).not.toBe('#/project-overview')})
 it('opens the project even if recording its visit fails',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return {ok:false,status:500};if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(within(screen.getByRole('navigation',{name:'全局导航'})).getByRole('link',{name:'我的工作'}));expect(await screen.findByText('最近一次访问未能记录，不影响项目使用。')).toBeVisible()})
 it('protects unsaved work when opening a recent project',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:['p1','p2'].map(id=>({project:{tenantId:{value:'t'},localId:id},name:id})),incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM']);if(url.endsWith('/summary'))return ok({name:'p1'});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 p1'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}));await fireEvent.update(screen.getByLabelText('工作项标题'),'未保存任务');await fireEvent.click(within(screen.getByRole('navigation',{name:'全局导航'})).getByRole('link',{name:'我的工作'}));await fireEvent.click(await screen.findByRole('button',{name:'进入项目 p2'}));expect(screen.getByRole('alert')).toHaveTextContent('当前内容尚未保存');await fireEvent.click(screen.getByRole('link',{name:'工作项'}));expect(screen.getByLabelText('工作项标题')).toHaveValue('未保存任务')})
 it('carries the applied statistics range into personal time details',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/work-items') || url.startsWith('/api/v1/my/time-entries'))return ok({items:[],incomplete:false});throw new Error(`unexpected ${url}`)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server','personal-time-portfolio']}});await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await screen.findByTestId('metric-time-total');const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value;const to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.update(screen.getByLabelText('统计开始日期'),'2020-01-01');await fireEvent.click(screen.getByRole('button',{name:'查看工时明细'}));await waitFor(()=>expect(location.hash).toBe('#/my-time'));await waitFor(()=>expect(fetcher).toHaveBeenCalledWith(`/api/v1/my/time-entries?from=${from}&to=${to}`,expect.anything()));expect(document.querySelector('input[aria-label="开始日期"]')).toHaveValue(from);expect(document.querySelector('input[aria-label="结束日期"]')).toHaveValue(to);expect(screen.getByText('统计不计作废工时，当前明细可能包含作废记录。')).toBeVisible()})
 it('drills from personal project hours into scoped active time even with an incomplete project directory',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const day=new Date(),today=`${day.getFullYear()}-${String(day.getMonth()+1).padStart(2,'0')}-${String(day.getDate()).padStart(2,'0')}`;const project={project:{tenantId:{value:'org-a'},localId:'p'},name:'项目甲'};const row={project,entry:{id:'e',workItemId:{value:'w'},workDate:today,hours:2,activity:'开发',description:'工作',voided:false}};const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);if(url.endsWith('/my/time-entries/projects'))return ok({items:[],incomplete:true});if(url.startsWith('/api/v1/my/work-items'))return ok({items:[],incomplete:false});if(url.startsWith('/api/v1/my/time-entries'))return ok({items:[row],incomplete:false});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server','personal-time-portfolio','personal-time-status-filter','personal-time-project-filter','personal-time-project-choices','project-hierarchy']}});await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));const button=await screen.findByRole('button',{name:'查看 项目甲 工时明细'});const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.click(button);await waitFor(()=>expect(urls.some(url=>url===`/api/v1/my/time-entries?from=${from}&to=${to}&status=active&projectTenant=org-a&projectId=p`)).toBe(true));expect(screen.getByLabelText('工时项目筛选')).toHaveValue('["org-a","p"]');expect(screen.getByLabelText('工时包含子项目')).not.toBeChecked();expect(await screen.findByText('项目列表可能不完整。')).toBeVisible()})
 it('drills from personal activity totals into the same active time range',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const day=new Date(),today=`${day.getFullYear()}-${String(day.getMonth()+1).padStart(2,'0')}-${String(day.getDate()).padStart(2,'0')}`;const project={project:{tenantId:{value:'org-a'},localId:'p'},name:'项目甲'};const row={project,entry:{id:'e',workItemId:{value:'w'},workDate:today,hours:2,activity:'研发',description:'工作',voided:false}};const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);if(url.startsWith('/api/v1/my/work-items'))return ok({items:[],incomplete:false});if(url.startsWith('/api/v1/my/time-entries'))return ok({items:[row],incomplete:false});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server','personal-time-portfolio','personal-time-status-filter','personal-time-activity-filter']}});await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));const button=await screen.findByRole('button',{name:'查看 研发 类型工时明细'});const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.click(button);await waitFor(()=>expect(urls.some(url=>{const q=new URL(url,'http://localhost').searchParams;return q.get('from')===from&&q.get('to')===to&&q.get('status')==='active'&&q.get('activity')==='研发'})).toBe(true));expect(screen.getByLabelText('工时类型筛选')).toHaveValue('研发')})
 it('opens personal metrics independently from project navigation',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/work-items') || url.startsWith('/api/v1/my/time-entries'))return ok({items:[],incomplete:false});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server','personal-time-portfolio']}});await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));expect(await screen.findByRole('heading',{name:'个人统计'})).toBeVisible();expect(await screen.findByText('该期间暂无有效工时。')).toBeVisible();expect(location.hash).toBe('#/my-metrics');expect(screen.getByRole('link',{name:'我的工作'})).toHaveAttribute('aria-current','page')})
 it('opens project versions from the selected project navigation',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/versions'))return ok({items:[{id:'v1',name:'V1.0',status:'PLANNED',revision:1}],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-versions']}})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(await screen.findByRole('link',{name:'版本'}));expect(await screen.findByText('V1.0')).toBeVisible();expect(location.hash).toBe('#/versions')
 })
 it('opens iterations and protects an unfinished iteration when switching projects',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
  vi.stubGlobal('fetch',vi.fn(async(url:string,options?:RequestInit)=>{
   if(url==='/api/v1/my/recent-projects' && options?.method==='POST')return ok(true)
   if(url==='/api/v1/my/recent-projects')return ok({items:['p1','p2'].map(id=>({project:{tenantId:{value:'t'},localId:id},name:id})),incomplete:false})
   if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT'])
   if(url.endsWith('/summary'))return ok({name:'p1'})
   if(url.endsWith('/iterations'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
   if(url.endsWith('/work-items'))return ok([])
   throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-recent-projects','project-iterations']}})
  await fireEvent.click(await screen.findByRole('button',{name:'进入项目 p1'}));await fireEvent.click(await screen.findByRole('link',{name:'迭代'}))
  await waitFor(()=>expect(screen.getByRole('button',{name:'新建迭代'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'新建迭代'}));await fireEvent.update(screen.getByLabelText('迭代名称'),'未保存迭代')
  await fireEvent.click(within(screen.getByRole('navigation',{name:'全局导航'})).getByRole('link',{name:'我的工作'}));await fireEvent.click(await screen.findByRole('button',{name:'进入项目 p2'}))
  expect(screen.getByRole('alert')).toHaveTextContent('当前内容尚未保存');await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(screen.getByRole('link',{name:'迭代'}));expect(screen.getByLabelText('迭代名称')).toHaveValue('未保存迭代')
 })
 it('opens a version-linked requirement in its detail view',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const requirement={id:'r1',title:'用户登录',version:2,description:'登录说明'}
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/requirements/r1/versions/2'))return ok(requirement);if(url.endsWith('/requirements/by-target-version/v1'))return ok({items:[requirement],nextCursor:null});if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/versions'))return ok({items:[{id:'v1',name:'V1',status:'PLANNED',revision:1}],nextCursor:null});throw new Error(`unexpected ${url}`)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-versions','requirement-version-references']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'用户登录'}));expect(await screen.findByRole('dialog',{name:'用户登录'})).toBeVisible();expect(location.hash).toBe('#/requirements')
 })
 it('ignores a delayed requirement opened from a version after leaving the page',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),requirement={id:'r1',title:'用户登录',version:2,description:'登录说明'};let finish!:(value:unknown)=>void,requested=false;const delayed=new Promise(resolve=>{finish=resolve})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/requirements/r1/versions/2')){requested=true;return delayed}if(url.endsWith('/requirements/by-target-version/v1'))return ok({items:[requirement],nextCursor:null});if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/versions'))return ok({items:[{id:'v1',name:'V1',status:'PLANNED',revision:1}],nextCursor:null});throw new Error(url)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-versions','requirement-version-references']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联需求 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'用户登录'}));await waitFor(()=>expect(requested).toBe(true));location.hash='#/my-work';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok(requirement));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/my-work');expect(screen.queryByRole('dialog',{name:'用户登录'})).not.toBeInTheDocument()
 })
 it.each(['item','details'])('ignores a delayed version work item %s response after leaving',async stage=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id:{value:'i1'},title:'迟到任务',status:'TODO',type:'TASK',version:1};let finish!:(value:unknown)=>void,requested=false;const delayed=new Promise(resolve=>{finish=resolve})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items/by-target-version/v1'))return ok({items:[{id:'i1',title:'迟到任务',type:'TASK',status:'TODO'}],nextCursor:null});if(url.endsWith('/work-items/i1/details')){if(stage==='details'){requested=true;return delayed}return ok({version:1,details:{description:'说明',reproduction:'',expected:'',actual:''}})}if(url.endsWith('/work-items/i1')){if(stage==='item'){requested=true;return delayed}return ok(item)}if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/versions'))return ok({items:[{id:'v1',name:'V1',status:'PLANNED',revision:1}],nextCursor:null});throw Error(url)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-versions','work-item-version-references']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(await screen.findByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'迟到任务'}));await waitFor(()=>expect(requested).toBe(true));location.hash='#/my-work';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok(stage==='item'?item:{version:1,details:{description:'说明',reproduction:'',expected:'',actual:''}}));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/my-work');expect(screen.queryByRole('dialog',{name:'迟到任务'})).not.toBeInTheDocument();await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await fireEvent.click(await screen.findByRole('link',{name:'工作项'}));expect(screen.queryByRole('dialog',{name:'迟到任务'})).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'迟到任务'})).not.toBeInTheDocument()
 })
 it('opens a version-linked work item in its detail view',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i1'},title:'接口开发',status:'TODO',type:'TASK',version:1}
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items/by-target-version/v1'))return ok({items:[{id:'i1',title:'接口开发',type:'TASK',status:'TODO'}],nextCursor:null});if(url.endsWith('/work-items/i1/details'))return ok({version:1,details:{description:'接口说明',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/i1'))return ok(item);if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/versions'))return ok({items:[{id:'v1',name:'V1',status:'PLANNED',revision:1}],nextCursor:null});throw new Error(`unexpected ${url}`)}))
  render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-versions','work-item-version-references']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'工作项'}));await fireEvent.click(await screen.findByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'查看关联工作项 V1'}));await fireEvent.click(await screen.findByRole('button',{name:'接口开发'}));expect(await screen.findByRole('dialog',{name:'接口开发'})).toBeVisible();expect(location.hash).toBe('#/work-items')
 })
 it('rechecks and opens a personal requirement acceptance',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const req={id:'r1',version:2,title:'身份核验',description:'说明'};let loads=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/requirement-acceptances'){loads++;return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement:{id:'r1',version:1,title:'身份核验'}}],incomplete:false})}if(url.endsWith('/my-permissions'))return ok(['VIEW','EDIT_REQUIREMENT']);if(url.endsWith('/requirements/r1/acceptance-owner/mine'))return ok({id:'r1',version:2,title:'身份核验'});if(url.endsWith('/requirements/r1/versions/2'))return ok(req);if(url.endsWith('/requirements'))return ok([req]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-requirement-acceptance']}});await fireEvent.click(await screen.findByRole('button',{name:'验收 身份核验'}));expect(await screen.findByRole('dialog',{name:'身份核验'})).toBeVisible();expect(screen.getByText('需求 · 第 2 版')).toBeVisible();expect(screen.getByText('需求已从待办中的第 1 版更新至第 2 版，请按当前版本核对验收。')).toBeVisible();expect(location.hash).toBe('#/requirements');await clickReady('关闭需求详情');await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(screen.queryByText('需求已从待办中的第 1 版更新至第 2 版，请按当前版本核对验收。')).not.toBeInTheDocument();expect(await screen.findByRole('button',{name:'验收 身份核验'})).toBeVisible();expect(loads).toBeGreaterThanOrEqual(2)
 })
 it('does not open a personal acceptance that has been reassigned',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/requirement-acceptances')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement:{id:'r1',version:1,title:'受限需求'}}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','EDIT_REQUIREMENT']);if(url.endsWith('/acceptance-owner/mine'))return {ok:false,status:403};throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-requirement-acceptance']}});await fireEvent.click(await screen.findByRole('button',{name:'验收 受限需求'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'验收 受限需求'})).not.toBeInTheDocument());expect(location.hash).not.toBe('#/requirements')
 })
 it('drops a late personal acceptance detail after the user leaves',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),req={id:'r1',version:2,title:'延迟验收',description:'不应保留'};let finish!:(value:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn(async(url:string)=>{if(url==='/api/v1/my/requirement-acceptances')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement:req}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','EDIT_REQUIREMENT']);if(url.endsWith('/acceptance-owner/mine'))return ok(req);if(url.endsWith('/requirements/r1/versions/2'))return pending;if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/requirements'))return ok([req]);throw new Error(url)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-requirement-acceptance']}});await fireEvent.click(await screen.findByRole('button',{name:'验收 延迟验收'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/versions/2'))).toBe(true));await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(location.hash).toBe('#/projects'));finish(ok(req));await new Promise(done=>setTimeout(done,0));expect(location.hash).toBe('#/projects');expect(screen.queryByRole('dialog',{name:'延迟验收',hidden:true})).not.toBeInTheDocument()
 })
 it('keeps personal acceptance available after a transient detail error',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const requirement={id:'r1',version:1,title:'验收事项',description:'需求内容'};let attempts=0;vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/requirement-acceptances')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','EDIT_REQUIREMENT']);if(url.endsWith('/acceptance-owner/mine'))return ok(requirement);if(url.endsWith('/requirements/r1/versions/1'))return ++attempts===1?{ok:false,status:503}:ok(requirement);if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(url)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-requirement-acceptance']}});await fireEvent.click(await screen.findByRole('button',{name:'验收 验收事项'}));expect(await screen.findByRole('alert')).toHaveTextContent('暂时无法打开');expect(screen.getByRole('button',{name:'验收 验收事项'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'验收 验收事项'}));expect(await screen.findByRole('dialog',{name:'验收事项'})).toBeVisible()
 })
 it('keeps quick creation and customization together while preserving the editing lock',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/workbench/preferences')return ok({revision:1,preset:'default',order:['work-items'],hidden:[]});return ok({items:[],incomplete:false})}));const view=render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-workbench-settings','personal-search-project-filter']}});const customize=await screen.findByRole('button',{name:'定制工作台'});await waitFor(()=>expect(customize).toBeEnabled());const toolbar=customize.closest('.workbench-actions');expect(toolbar).not.toBeNull();expect(within(toolbar as HTMLElement).getByRole('button',{name:'新建'})).toBeVisible();await fireEvent.click(customize);expect(screen.getByRole('button',{name:'保存布局'})).toBeVisible();expect(view.container.querySelector('.personal-widgets')).toHaveAttribute('inert');await fireEvent.click(screen.getByRole('button',{name:'取消'}));await waitFor(()=>expect(view.container.querySelector('.personal-widgets')).not.toHaveAttribute('inert'))})
 it('applies saved personal layout without enabling unavailable widgets',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/workbench/preferences')return ok({revision:1,preset:'product',order:['requirement-acceptance','work-items','test-reviews','design-reviews','test-assignments'],hidden:['work-items']});if(url==='/api/v1/my/requirement-acceptances')return ok({items:[],incomplete:false});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-workbench-settings','personal-requirement-acceptance']}});expect(await screen.findByText('暂无待验收需求。')).toBeVisible();await waitFor(()=>expect(screen.queryByLabelText('分配给我的工作项')).not.toBeInTheDocument());expect(screen.queryByLabelText('我的测试评审')).not.toBeInTheDocument()})
 it('applies search widget visibility only when the service supports it',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/workbench/preferences')return ok({revision:1,preset:'default',order:['personal-search','work-items'],hidden:['personal-search']});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-workbench-settings','personal-workbench-search-widget','personal-search']}});await waitFor(()=>expect(screen.queryByLabelText('跨项目搜索')).not.toBeInTheDocument())})
 it('orders workbench widgets in the saved keyboard and reading order',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/workbench/preferences')return ok({revision:1,preset:'product',order:['requirement-acceptance','work-items'],hidden:[]});if(url==='/api/v1/my/requirement-acceptances')return ok({items:[],incomplete:false});throw new Error(`unexpected ${url}`)}));const view=render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-workbench-settings','personal-requirement-acceptance']}});await screen.findByText('暂无待验收需求。');await waitFor(()=>expect(view.container.querySelector('.personal-widgets')?.firstElementChild?.firstElementChild?.getAttribute('aria-label')).toBe('我的需求验收'));expect(view.container.querySelector('.personal-widgets')?.lastElementChild?.firstElementChild?.getAttribute('aria-label')).toBe('我的工作')})
 it('opens a linked work item from requirement details', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i1' }, title: '实现核验接口', status: 'TODO', type: 'TASK', version: 1 }
  const requirement = { id: 'r1', version: 2, title: '身份核验', description: '需求说明' }
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url === '/api/v1/my/tenants') return ok(orgs)
    if (url.endsWith('/my-permissions')) return ok(['VIEW', 'UPDATE_WORK_ITEM'])
    if (url.includes('/projects/page?')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (url.endsWith('/work-items/mine')) return ok({ items: [], nextCursor: null })
    if (url.endsWith('/requirements/r1/versions/2')) return ok(requirement)
    if (url.includes('/requirements/r1/work-items/summary')) return ok({total:1,todo:item.status==='TODO'?1:0,inProgress:item.status==='IN_PROGRESS'?1:0,blocked:0,readyForTest:0,done:0,unknown:0,older:1,current:0,newer:0,unknownVersion:0})
    if (url.includes('/requirements/r1/work-items')) {const status=new URL(url,'http://localhost').searchParams.get('status');return ok({ items: !status || status===item.status ? [{ item, requirementVersion: 1 }] : [], nextCursor: null })}
    if (url.endsWith('/requirements')) return ok([requirement])
    if (url.endsWith('/work-items/i1/details')) return ok({ version: 1, details: { description: '接口实现', reproduction: '', expected: '', actual: '' } })
    if (url.endsWith('/work-items/i1')) return ok(item)
    throw new Error(`unexpected ${url}`)
  }))
  render(ProductShell, { props: {...base,capabilities:[...base.capabilities,'requirement-work-item-summary','requirement-work-item-status-filter']} })
  await fireEvent.click(within(screen.getByRole('navigation', { name: '工作空间导航' })).getByRole('link', { name: '项目' }))
  await waitFor(() => expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目' }))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(screen.getByRole('link', { name: '需求' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 身份核验' }))
  await fireEvent.click(await screen.findByRole('button', { name: '待处理 1' }))
  await fireEvent.click(await screen.findByRole('button', { name: '打开工作项 实现核验接口' }))
  expect(await screen.findByRole('dialog', { name: '实现核验接口' })).toBeVisible()
  expect(location.hash).toBe('#/work-items')
  item.status='IN_PROGRESS'
  await waitFor(()=>expect(screen.getByRole('button',{name:'返回需求'})).toBeEnabled())
  await fireEvent.click(screen.getByRole('button',{name:'返回需求'}));await waitFor(()=>expect(location.hash).toBe('#/requirements'))
  expect(await screen.findByRole('dialog',{name:'身份核验'})).toBeVisible();expect(await screen.findByText('该状态下暂无关联工作项。')).toBeVisible();expect(screen.getByText('当前筛选：待处理')).toBeVisible()
 })
 it('opens the linked test case from the requirement without changing acceptance state',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),requirement={id:'r1',version:2,title:'身份核验',description:'需求说明'},testCase={id:'c1',version:1,title:'登录验证',steps:'测试步骤',expected:'预期结果',requirementId:'r1',requirementVersion:1};vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/requirements/r1/versions/2'))return ok(requirement);if(url.endsWith('/requirements/r1/versions/1'))return ok({...requirement,version:1,title:'身份核验旧版'});if(url.endsWith('/requirements/r1/test-cases'))return ok({items:[{id:'c1',version:1,title:'登录验证',requirementVersion:1}],nextCursor:null});if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase);if(url.endsWith('/test-cases'))return ok([testCase]);throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','requirement-test-cases']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await clickReady('查看关联测试用例');await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 登录验证'}));await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect((await screen.findAllByText('测试步骤')).length).toBeGreaterThan(0);await screen.findByRole('button',{name:'查看用例 登录验证'});await waitFor(()=>expect(screen.getByRole('button',{name:'查看关联需求 r1 第 1 版'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'查看关联需求 r1 第 1 版'}));await waitFor(()=>expect(location.hash).toBe('#/requirements'));expect(await screen.findByText('身份核验旧版')).toBeVisible()
 })
 it('returns from a linked test case to the original requirement and refreshes links',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),requirement={id:'r1',version:2,title:'身份核验',description:'需求说明'},testCase={id:'c1',version:1,title:'登录验证',steps:'测试步骤',expected:'预期结果',requirementId:'r1',requirementVersion:2};let links=0
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/requirements/r1/versions/2'))return ok(requirement);if(url.endsWith('/requirements/r1/test-cases')){links++;return ok({items:[{id:'c1',version:1,title:'登录验证',requirementVersion:2}],nextCursor:null})}if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase);if(url.endsWith('/test-cases'))return ok([testCase]);throw new Error(url)}))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','requirement-test-cases']}})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await clickReady('查看关联测试用例');await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 登录验证'}))
  const back=await screen.findByRole('button',{name:'返回需求'});await waitFor(()=>expect(back).toBeEnabled());await fireEvent.click(back);await waitFor(()=>expect(location.hash).toBe('#/requirements'));expect(await screen.findByText('需求说明')).toBeVisible();await waitFor(()=>expect(links).toBeGreaterThan(1))
 })
 it('does not reopen a linked test case after browser navigation leaves the requirement',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),requirement={id:'r1',version:2,title:'身份核验',description:'需求说明'},testCase={id:'c1',version:1,title:'登录验证',steps:'测试步骤',expected:'预期结果'}
  let finish!:(value:unknown)=>void,requested=false;const delayed=new Promise(resolve=>{finish=resolve})
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/requirements/r1/versions/2'))return ok(requirement);if(url.endsWith('/requirements/r1/test-cases'))return ok({items:[{id:'c1',version:1,title:'登录验证',requirementVersion:2}],nextCursor:null});if(url.endsWith('/requirements'))return ok([requirement]);if(url.endsWith('/test-cases/c1/versions/1')){requested=true;return delayed}if(url.endsWith('/test-cases'))return ok([testCase]);throw new Error(url)}))
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','requirement-test-cases']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看详情 身份核验'}));await clickReady('查看关联测试用例');await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 登录验证'}));await waitFor(()=>expect(requested).toBe(true))
  location.hash='#/my-work';window.dispatchEvent(new HashChangeEvent('hashchange'));finish(ok(testCase));await waitFor(()=>expect(location.hash).toBe('#/my-work'));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/my-work');screen.queryAllByText('测试步骤').forEach(node=>expect(node).not.toBeVisible())
 })
 it('passes a reauthentication request from a work-item draft to the application', async () => {
  const item = { id: { value: 'i1' }, title: '接口任务', status: 'TODO', type: 'TASK', version: 1 }
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  stubFetch(vi.fn().mockResolvedValueOnce(ok(orgs)).mockResolvedValueOnce(ok([{ project: { localId: 'p' }, name: '项目' }]))
    .mockResolvedValueOnce(ok({ items: [], nextCursor: null })).mockResolvedValueOnce(ok([item]))
    .mockResolvedValueOnce(ok({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })).mockResolvedValueOnce({ ok: false, status: 401 }))
  const view = render(ProductShell, { props: base })
  await fireEvent.click(within(screen.getByRole('navigation', { name: '工作空间导航' })).getByRole('link', { name: '项目' }))
  await waitFor(() => expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目' }))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(screen.getByRole('link', { name: '工作项' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看详情 接口任务' }))
  await fireEvent.update(await screen.findByLabelText('工作说明'), '需要保存的内容')
  await fireEvent.click(screen.getByRole('button', { name: '保存详情' }))
  await fireEvent.click(await screen.findByRole('button', { name: '重新登录' }))
  expect(view.emitted('login-requested')).toHaveLength(1)
 })
 it('hides editing actions when a project is selected with read-only permission', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok(orgs)
    if (path.endsWith('/my-permissions')) return ok(['VIEW'])
    if (path.includes('/projects/page?')) return ok({ items: [{ project: { localId: 'p' }, name: '只读项目' }], nextCursor: null })
    if (path.endsWith('/work-items/mine')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/work-items')) return ok([])
    throw new Error(`unexpected ${path}`)
  }))
  render(ProductShell, { props: base })
  await fireEvent.click(within(screen.getByRole('navigation', { name: '工作空间导航' })).getByRole('link', { name: '项目' }))
  await waitFor(() => expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 只读项目' }))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(screen.getByRole('link', { name: '工作项' }))
  expect(await screen.findByRole('heading', { name: '工作项' })).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '新建工作项' })).not.toBeInTheDocument()
 })
 it('clears the selected project and its contents when a different session starts', async () => {
  const respond = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  stubFetch(vi.fn().mockResolvedValueOnce(respond(orgs)).mockResolvedValueOnce(respond([{ project: { localId: 'p' }, name: '旧账号项目' }])).mockResolvedValueOnce(respond({ items: [], nextCursor: null })))
  const view = render(ProductShell, { props: base })
  await fireEvent.click(within(screen.getByRole('navigation', { name: '工作空间导航' })).getByRole('link', { name: '项目' }))
  await waitFor(() => expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 旧账号项目' }))
  await screen.findByText('当前项目没有分配给你的工作项。')
  await view.rerender({ accessToken: 'new-token' })
  await waitFor(() => expect(screen.queryByText('旧账号项目')).not.toBeInTheDocument())
  expect(screen.getByRole('heading', { name: '先选择一个项目' })).toBeVisible()
 })
 it('uses a project navigation bar with the current project and no repeated project heading', async () => {
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  stubFetch(vi.fn().mockResolvedValueOnce(respond(orgs)).mockResolvedValueOnce(respond([{project:{localId:'p'},name:'交付项目'}])).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
  render(ProductShell,{props:base})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 交付项目'}))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(screen.getByRole('link',{name:'工作项'}))
  const bar=screen.getByRole('navigation',{name:'项目导航'})
  expect(within(bar).getByRole('button',{name:'切换项目：交付项目'})).toBeVisible()
  expect(within(bar).getByRole('link',{name:'工作项'})).toHaveAttribute('aria-current','page')
  expect(screen.getByRole('heading',{name:'工作项'})).toHaveClass('sr-only')
  expect(screen.getByRole('button',{name:'新建工作项'})).toBeVisible()
  expect(screen.getByLabelText('工作项标题')).not.toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}))
  expect(screen.getByRole('textbox',{name:'工作项标题'})).toBeVisible()
  await fireEvent.click(within(bar).getByRole('button',{name:'切换项目：交付项目'}))
  expect(location.hash).toBe('#/projects')
 })
 it('opens my work without exposing implementation details or fake controls', () => {
  render(ProductShell,{props:base})
  expect(screen.getByRole('heading',{name:'工作台'})).toBeVisible()
  expect(screen.getByRole('heading',{name:'工作台'})).toHaveClass('sr-only')
  expect(screen.getByRole('button',{name:'选择项目'})).toBeVisible()
  expect(screen.queryByText(/装配|G1 本地候选/)).not.toBeInTheDocument()
  expect(screen.queryByPlaceholderText('搜索项目或工作项')).not.toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'帮助'})).not.toBeInTheDocument()
 })
 it('uses addressable navigation and retains unfinished edits when switching pages', async () => {
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  stubFetch(vi.fn().mockResolvedValueOnce(respond(orgs)).mockResolvedValueOnce(respond([{project:{localId:'p'},name:'交付项目'}])).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
  render(ProductShell,{props:base})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  expect(location.hash).toBe('#/projects')
  expect(screen.getByRole('heading',{name:'项目'})).toBeInTheDocument()
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 交付项目'}))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(screen.getByRole('link',{name:'需求'}))
  expect(location.hash).toBe('#/requirements')
  expect(screen.getByLabelText('需求管理标题')).not.toBeVisible()
  await fireEvent.click(screen.getByRole('button',{name:'新建需求'}))
  await fireEvent.update(screen.getByLabelText('需求管理标题'),'保留的需求草稿')
  await fireEvent.click(screen.getByRole('link',{name:'工作项'}))
  expect(screen.getByRole('heading',{name:'工作项'})).toBeVisible()
  await fireEvent.click(screen.getByRole('link',{name:'需求'}))
  expect(screen.getByLabelText('需求管理标题')).toHaveValue('保留的需求草稿')
 })
 it('supports an addressable project page without inventing a selected project', async () => {
  history.replaceState(null,'',`${location.pathname}#/work-items`)
  render(ProductShell,{props:base})
  await waitFor(()=>expect(screen.getByRole('heading',{name:'先选择一个项目'})).toBeVisible())
  expect(screen.queryByText('示例项目')).not.toBeInTheDocument()
 })
 it('responds to browser history changes and keeps keyboard skip navigation in the current view', async () => {
  render(ProductShell,{props:base})
  history.replaceState(null,'',`${location.pathname}#/requirements`); window.dispatchEvent(new HashChangeEvent('hashchange'))
  await waitFor(()=>expect(screen.getByRole('heading',{name:'先选择一个项目'})).toBeVisible())
  await fireEvent.click(screen.getByRole('link',{name:'跳到主要内容'}))
  expect(location.hash).toBe('#/requirements')
  expect(document.activeElement?.id).toBe('main-content')
  history.replaceState(null,'',`${location.pathname}#/my-work`); window.dispatchEvent(new HashChangeEvent('hashchange'))
  await waitFor(()=>expect(screen.getByRole('heading',{name:'工作台'})).toBeVisible())
 })
 it('hides work-item navigation when the capability is unavailable', () => {
  render(ProductShell,{props:{...base,modules:['project'],capabilities:['project-directory']}})
  expect(screen.queryByRole('link',{name:'工作项'})).not.toBeInTheDocument()
  expect(screen.getByText('工作项暂不可用')).toBeVisible()
 })
 it('shows AI navigation only when both the module and its capability are enabled', async () => {
  const view = render(ProductShell,{props:{...base,modules:[...base.modules,'ai-runtime']}})
  expect(screen.queryByRole('link',{name:'AI 协作'})).not.toBeInTheDocument()
  await view.rerender({capabilities:[...base.capabilities,'ai-workflow']})
  expect(screen.getByRole('link',{name:'AI 协作'})).toBeVisible()
 })
 it('clears the project context and sensitive data when project access is revoked', async () => {
  const mock = vi.fn().mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:orgs})}).mockResolvedValueOnce({ok:true,json:async()=>({success:true,result:[{project:{localId:'p'},name:'受限项目'}]})}).mockResolvedValueOnce({ok:false,status:403})
  stubFetch(mock)
  render(ProductShell,{props:base})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 受限项目'}))
  expect(await screen.findByRole('alert')).toHaveTextContent('项目访问权限')
  expect(screen.queryByText('受限项目')).not.toBeInTheDocument()
 })
 it('opens an assigned item from personal work through the authorized item endpoint', async () => {
  const item = {id:{value:'i1'},title:'接口开发',status:'TODO',version:1,type:'TASK'}
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  const mock = vi.fn().mockResolvedValueOnce(respond(orgs)).mockResolvedValueOnce(respond([{project:{localId:'p'},name:'交付项目'}])).mockResolvedValueOnce(respond({items:[item],nextCursor:null})).mockResolvedValueOnce(respond(item)).mockResolvedValueOnce(respond({version:1,details:{description:'业务说明',reproduction:'',expected:'',actual:''}}))
  stubFetch(mock)
  render(ProductShell,{props:base})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 交付项目'}))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await fireEvent.click(await screen.findByRole('button',{name:'处理 接口开发'}))
  await waitFor(()=>expect(location.hash).toBe('#/work-items'))
  expect(screen.getByDisplayValue('业务说明')).toBeVisible()
  expect(mock.mock.calls[3]![0]).toContain('/work-items/i1')
 })
 it('prevents switching project while a work item draft is unsaved', async () => {
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  stubFetch(vi.fn().mockResolvedValueOnce(respond(orgs)).mockResolvedValueOnce(respond([{project:{localId:'p1'},name:'第一项目'},{project:{localId:'p2'},name:'第二项目'}])).mockResolvedValueOnce(respond({items:[],nextCursor:null})))
  render(ProductShell,{props:base})
  await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
  await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 第一项目'}))
  await waitFor(() => expect(location.hash).toBe('#/project-overview'))
  await screen.findByText('当前项目没有分配给你的工作项。')
  await fireEvent.click(screen.getByRole('link',{name:'工作项'}))
  await fireEvent.click(screen.getByRole('button',{name:'新建工作项'}))
  await fireEvent.update(screen.getByLabelText('工作项标题'),'未保存标题')
  await fireEvent.click(within(screen.getByRole('navigation',{name:'项目导航'})).getByRole('button',{name:'切换项目：第一项目'}))
  await fireEvent.click(await screen.findByRole('button',{name:'选择 第二项目'}))
  expect(screen.getByRole('alert')).toHaveTextContent('尚有未保存内容')
  await fireEvent.click(screen.getByRole('link',{name:'工作项'}))
  expect(screen.getByLabelText('工作项标题')).toHaveValue('未保存标题')
 })
})

it('offers testing only when the testing module and its API are enabled', async () => {
  location.hash = '#/test-cases'
  const view = render(ProductShell, { props: { ...base, modules: [...base.modules, 'test-management'], capabilities: [...base.capabilities, 'test-management-api'] } })
  expect(screen.getByRole('link', { name: '测试' })).toBeVisible()
  expect(screen.getByRole('heading', { name: '先选择一个项目' })).toBeVisible()
  await view.rerender({ modules: base.modules, capabilities: base.capabilities })
  expect(screen.queryByRole('link', { name: '测试' })).not.toBeInTheDocument()
  expect(screen.getByRole('heading', { name: '当前页面不可用' })).toBeVisible()
})
it('opens a personal test assignment after rechecking project access and pinned version', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const assignment = { id:'a1',caseId:'c1',caseVersion:1,title:'登录验证',status:'PENDING',dueDate:null }
  const caseVersion = { id:'c1',version:1,title:'登录验证',steps:'旧版步骤',expected:'正确提示',requirementId:null,requirementVersion:null }
  const mock=vi.fn(async (path:string) => {
    if (path==='/api/v1/my/test-assignments') return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment}],incomplete:false})
    if (path.endsWith('/my-permissions')) return ok(['VIEW','EXECUTE_TESTS'])
    if (path.endsWith('/test-cases/assignments/mine/a1')) return ok(assignment)
    if (path.endsWith('/test-cases/c1/versions/1')) return ok(caseVersion)
    if (path.endsWith('/test-cases')) return ok([caseVersion])
    if (path.endsWith('/work-items/mine')) return ok({items:[],nextCursor:null})
    throw new Error(`unexpected ${path}`)
  })
  vi.stubGlobal('fetch',mock)
  render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments']}})
  await fireEvent.click(await screen.findByRole('button',{name:'处理测试 登录验证'}))
  expect(await screen.findByText(/旧版步骤/)).toBeVisible()
  expect(location.hash).toBe('#/test-cases')
  expect(mock.mock.calls.some(call=>String(call[0]).endsWith('/my-permissions'))).toBe(true)
  expect(screen.getByRole('button',{name:'返回工作台'})).toBeDisabled()
  await fireEvent.click(screen.getByRole('button',{name:'取消'}))
  await waitFor(()=>expect(screen.getByRole('button',{name:'返回工作台'})).toBeEnabled())
  await fireEvent.click(screen.getByRole('button',{name:'返回工作台'}))
  await waitFor(()=>expect(location.hash).toBe('#/my-work'))
  expect(await screen.findByRole('button',{name:'处理测试 登录验证'})).toBeVisible()
})
it('opens personal execution history after rechecking project access',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},run={id:'e1',caseId:'c1',caseVersion:1,caseTitle:'登录验证',result:'FAIL',notes:'历史失败',actorSubject:'alice',executedAt:'2026-11-20T10:00:00'},caseVersion={id:'c1',version:1,title:'登录验证',steps:'旧版步骤',expected:'预期',requirementId:null,requirementVersion:null};const fetcher=vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[],incomplete:false});if(path==='/api/v1/my/test-executions')return ok({items:[{project,execution:run,caseNumber:1}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/test-cases/c1/executions/e1'))return ok(run);if(path.endsWith('/test-cases/c1/versions/1'))return ok(caseVersion);if(path.endsWith('/test-cases'))return ok([caseVersion]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(path)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments','personal-test-executions']}});await fireEvent.click(await screen.findByRole('button',{name:'查看我的测试记录'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试记录 登录验证'}));expect(await screen.findByText('历史失败')).toBeVisible();expect(location.hash).toBe('#/test-cases');expect(fetcher.mock.calls.some(call=>String(call[0]).endsWith('/my-permissions'))).toBe(true);await waitFor(()=>expect(screen.getByRole('button',{name:'返回工作台'})).toBeEnabled())})
it('opens the related defects directly from a failed personal execution',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},run={id:'e1',caseId:'c1',caseVersion:1,caseTitle:'登录验证',result:'FAIL',notes:'历史失败',actorSubject:'alice',executedAt:'2026-11-20T10:00:00'},item={id:'c1',version:1,title:'登录验证',steps:'步骤',expected:'预期',requirementId:null,requirementVersion:null};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[],incomplete:false});if(path==='/api/v1/my/test-executions')return ok({items:[{project,execution:run}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/test-cases/c1/executions/e1/defects'))return ok({items:[],nextCursor:null});if(path.endsWith('/test-cases/c1/executions/e1'))return ok(run);if(path.endsWith('/test-cases/c1/versions/1'))return ok(item);if(path.endsWith('/test-cases'))return ok([item]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments','personal-test-executions','test-execution-defect-links']}});await fireEvent.click(await screen.findByRole('button',{name:'查看我的测试记录'}));await fireEvent.click(await screen.findByRole('button',{name:'处理失败缺陷 登录验证'}));expect(await screen.findByRole('region',{name:'执行记录关联缺陷'})).toBeVisible();expect(location.hash).toBe('#/test-cases')})
it('clears personal execution rows if project access was revoked before opening',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},run={id:'e1',caseId:'c1',caseVersion:1,caseTitle:'敏感测试',result:'PASS',executedAt:'2026-11-20T10:00:00'};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[],incomplete:false});if(path==='/api/v1/my/test-executions')return ok({items:[{project,execution:run}],incomplete:false});if(path.endsWith('/my-permissions'))return {ok:false,status:403};throw new Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments','personal-test-executions']}});await fireEvent.click(await screen.findByRole('button',{name:'查看我的测试记录'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试记录 敏感测试'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看测试记录 敏感测试'})).not.toBeInTheDocument());expect(location.hash).not.toBe('#/test-cases')})

it('preserves the personal workbench return after viewing a linked defect', async () => {
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const assignment={id:'a1',caseId:'c1',caseVersion:1,title:'登录验证',status:'PENDING',dueDate:null}
 const testCase={id:'c1',version:1,title:'登录验证',steps:'登录',expected:'成功'}
 const run={id:'e1',caseVersion:1,result:'FAIL',notes:'失败',actorSubject:'tester',executedAt:'2026-11-20'}
 const defect={id:{value:'d1'},title:'登录缺陷',type:'DEFECT',status:'TODO',version:1}
 vi.stubGlobal('fetch',vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/test-assignments')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment}],incomplete:false})
  if(path.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS'])
  if(path.endsWith('/test-cases/assignments/mine/a1'))return ok(assignment)
  if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  if(path.endsWith('/work-items/d1/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}})
  if(path.endsWith('/work-items/d1'))return ok(defect)
  if(path.endsWith('/test-cases/c1/executions/e1/defects'))return ok({items:[{requestId:'l',defectId:'d1'}],nextCursor:null})
  if(path.endsWith('/test-cases/c1/executions/e1'))return ok(run)
  if(path.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(path.includes('/test-cases/c1/executions/page'))return ok({items:[run],nextCursor:null})
  if(path.endsWith('/test-cases'))return ok([testCase])
  if(path.endsWith('/work-items'))return ok([])
  throw new Error(path)
 }))
 render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments','test-execution-defect-links']}})
 await fireEvent.click(await screen.findByRole('button',{name:'处理测试 登录验证'}))
 await fireEvent.click(await screen.findByRole('button',{name:'取消'}))
 await fireEvent.click(screen.getByRole('button',{name:'刷新列表'}))
 await fireEvent.click(await screen.findByRole('button',{name:'执行记录 登录验证'}))
 await fireEvent.click(await screen.findByRole('button',{name:'查看执行 e1 的关联缺陷'}))
 await fireEvent.click(await screen.findByRole('button',{name:'登录缺陷'}))
 expect(await screen.findByRole('dialog',{name:'登录缺陷'})).toBeVisible()
 await clickReady('关闭详情')
 await waitFor(()=>expect(location.hash).toBe('#/test-cases'))
 await waitFor(()=>expect(screen.getByRole('button',{name:'返回工作台'})).toBeEnabled())
 await fireEvent.click(screen.getByRole('button',{name:'返回工作台'}))
 expect(await screen.findByRole('button',{name:'处理测试 登录验证'})).toBeVisible()
}, 15000)

it('keeps test assignments visible when opening one fails temporarily',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const assignment={id:'a1',caseId:'c1',caseVersion:1,title:'登录验证',status:'PENDING',dueDate:null};let attempts=0;vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[{project,assignment}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(path.endsWith('/assignments/mine/a1'))return ++attempts===1?{ok:false,status:503}:ok(assignment);if(path.endsWith('/c1/versions/1'))return ok({id:'c1',version:1,title:'登录验证',steps:'可执行步骤',expected:'预期',requirementId:null,requirementVersion:null});if(path.endsWith('/test-cases'))return ok([]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments']}});await fireEvent.click(await screen.findByRole('button',{name:'处理测试 登录验证'}));expect(await screen.findByRole('alert')).toHaveTextContent('暂时无法打开');expect(screen.getByRole('button',{name:'处理测试 登录验证'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'处理测试 登录验证'}));expect(await screen.findByText(/可执行步骤/)).toBeVisible()
})
it('discards a delayed personal test opening when the user leaves the workbench',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},assignment={id:'a1',caseId:'c1',caseVersion:1,title:'延迟测试',status:'PENDING',dueDate:null};let finish!:(v:unknown)=>void;const wait=new Promise(resolve=>{finish=resolve});const fetcher=vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[{project,assignment}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(path.endsWith('/assignments/mine/a1'))return wait;if(path==='/api/v1/my/tenants')return ok(orgs);if(path.endsWith('/test-cases'))return ok([]);throw new Error(path)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments']}});await fireEvent.click(await screen.findByRole('button',{name:'处理测试 延迟测试'}));await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/assignments/mine/a1'))).toBe(true));await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(location.hash).toBe('#/projects'));finish(ok(assignment));await new Promise(resolve=>setTimeout(resolve,0));expect(location.hash).toBe('#/projects');expect(fetcher.mock.calls.some(([url])=>url.endsWith('/c1/versions/1'))).toBe(false)
})
it('clears a project from personal test assignments when access is denied while opening',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const assignment={id:'a1',caseId:'c1',caseVersion:1,title:'失权测试',status:'PENDING',dueDate:null};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-assignments')return ok({items:[{project,assignment}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW','EXECUTE_TESTS']);if(path.endsWith('/assignments/mine/a1'))return {ok:false,status:403};if(path.endsWith('/test-cases'))return ok([]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-assignments']}});await fireEvent.click(await screen.findByRole('button',{name:'处理测试 失权测试'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'处理测试 失权测试'})).not.toBeInTheDocument());expect(screen.getByRole('alert')).toHaveTextContent('权限已变化')
})

it('opens a personal test review after checking access and its fixed version', async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const review={id:'r1',caseId:'c1',caseVersion:1,title:'登录评审',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'bob'}
 const testCase={id:'c1',version:1,title:'登录评审',steps:'评审旧版步骤',expected:'正确提示',requirementId:null,requirementVersion:null}
 const mock=vi.fn(async(path:string)=>{
  if(path==='/api/v1/my/test-reviews')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false})
  if(path.endsWith('/my-permissions'))return ok(['VIEW'])
  if(path.endsWith('/test-cases/reviews/mine/r1'))return ok(review)
  if(path.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(path.endsWith('/test-cases'))return ok([testCase])
  if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  throw new Error(`unexpected ${path}`)
 })
 vi.stubGlobal('fetch',mock);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-reviews']}})
 await fireEvent.click(await screen.findByRole('button',{name:'处理评审 登录评审'}))
 expect(await screen.findByText(/评审旧版步骤/)).toBeVisible();expect(location.hash).toBe('#/test-cases')
 expect(screen.getByRole('button',{name:'返回工作台'})).toBeDisabled();await fireEvent.click(screen.getByRole('button',{name:'取消'}));await waitFor(()=>expect(screen.getByRole('button',{name:'返回工作台'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'返回工作台'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'));expect(await screen.findByRole('button',{name:'处理评审 登录评审'})).toBeVisible()
})
it('keeps a personal test review available after a temporary error',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const review={id:'r1',caseId:'c1',caseVersion:1,title:'用例评审',status:'PENDING'};let attempts=0;vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-reviews')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/reviews/mine/r1'))return ++attempts===1?{ok:false,status:503}:ok(review);if(path.endsWith('/c1/versions/1'))return ok({id:'c1',version:1,title:'用例评审',steps:'评审步骤',expected:'预期'});if(path.endsWith('/test-cases'))return ok([]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-reviews']}});await fireEvent.click(await screen.findByRole('button',{name:'处理评审 用例评审'}));expect(await screen.findByRole('alert')).toHaveTextContent('暂时无法打开');expect(screen.getByRole('button',{name:'处理评审 用例评审'})).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'处理评审 用例评审'}));expect(await screen.findByText(/评审步骤/)).toBeVisible()
})
it('removes a personal test review after access is denied',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const review={id:'r1',caseId:'c1',caseVersion:1,title:'失权评审',status:'PENDING'};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-reviews')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/reviews/mine/r1'))return {ok:false,status:403};if(path.endsWith('/test-cases'))return ok([]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(path)}));render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-reviews']}});await fireEvent.click(await screen.findByRole('button',{name:'处理评审 失权评审'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'处理评审 失权评审'})).not.toBeInTheDocument());expect(screen.getByRole('alert')).toHaveTextContent('权限已变化')
})

it('lets a personal design reviewer conclude work directly from the workbench',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const review={id:'r1',artifactId:'d1',artifactVersion:1,title:'登录原型',requirementId:'req',requirementVersion:1,status:'PENDING'};const artifact={id:'d1',version:1,title:'登录原型',url:'https://example.com/v1',notes:'评审稿'}
 const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/design-reviews')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false});if(path.endsWith('/design-artifacts/reviews/mine/r1'))return ok(review);if(path.endsWith('/design-artifacts/d1/versions/1'))return ok(artifact);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${path}`)})
 vi.stubGlobal('fetch',mock);render(ProductShell,{props:{...base,modules:[...base.modules,'design-artifact'],capabilities:[...base.capabilities,'design-artifact-api','personal-design-reviews']}})
 await fireEvent.click(await screen.findByRole('button',{name:'处理成果评审 登录原型'}));expect(await screen.findByLabelText('成果评审结论')).toBeVisible();expect(['', '#/my-work']).toContain(location.hash)
})

it('drills an iteration status count into the filtered work item list',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items/by-iteration/i1/summary'))return ok({items:[{type:'TASK',status:'IN_PROGRESS',count:1}]});if(url.endsWith('/work-items/by-iteration/i1'))return ok({items:[{id:'w1',title:'接口开发',type:'TASK',status:'IN_PROGRESS'}],nextCursor:null});if(url.includes('/work-items/page?'))return ok({items:[{id:{value:'w1'},title:'接口开发',type:'TASK',status:'IN_PROGRESS',version:1}],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/iterations'))return ok({items:[{id:'i1',name:'迭代一',status:'ACTIVE',revision:1,startDate:'2026-12-01',endDate:'2026-12-14'}],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-iterations','work-item-iteration']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'迭代'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联工作项'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一进行中任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await waitFor(()=>expect(urls.some(url=>url.includes('/work-items/page?')&&url.includes('type=TASK')&&url.includes('status=IN_PROGRESS')&&url.includes('iterationId=i1'))).toBe(true));expect(screen.getByLabelText('迭代筛选')).toHaveValue('i1')
})

it('drills an iteration requirement count to the authorized filtered list',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);if(url==='/api/v1/my/tenants')return ok(orgs);if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT']);if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/requirements/by-iteration/i1/summary'))return ok({STALE:1});if(url.endsWith('/requirements/by-iteration/i1'))return ok({items:[{id:'r1',title:'客户需求',version:2}],nextCursor:null});if(url.includes('/requirements/lifecycle/page?'))return ok({items:[{id:'r1',title:'客户需求',description:'说明',version:2}],nextCursor:null});if(url.includes('/requirements/lifecycle/batch'))return ok({});if(url.endsWith('/requirements'))return ok([]);if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/iterations'))return ok({items:[{id:'i1',name:'迭代一',status:'ACTIVE',revision:1,startDate:'2026-12-01',endDate:'2026-12-14'}],nextCursor:null});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'project-iterations','requirement-iteration','requirement-iteration-summary','requirement-lifecycle']}});await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'));await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('link',{name:'迭代'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一关联需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看迭代一需重新验收需求'}));await waitFor(()=>expect(location.hash).toBe('#/requirements'));await waitFor(()=>expect(urls.some(url=>url.includes('/requirements/lifecycle/page?')&&url.includes('status=STALE')&&url.includes('iterationId=i1'))).toBe(true));expect(screen.getByLabelText('需求迭代筛选')).toHaveValue('i1');expect(screen.getByLabelText('需求状态筛选')).toHaveValue('STALE')
})

it('drills from personal metrics into all projects with only active time entries',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const urls:string[]=[];vi.stubGlobal('fetch',vi.fn(async(url:string)=>{urls.push(url);if(url.endsWith('/my/time-entries/projects'))return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.startsWith('/api/v1/my/work-items') || url.startsWith('/api/v1/my/time-entries'))return ok({items:[],incomplete:false});throw new Error(`unexpected ${url}`)}));render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-portfolio','personal-portfolio-server','personal-time-portfolio','personal-time-status-filter','personal-time-project-filter','personal-time-project-choices']}});await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await screen.findByRole('option',{name:'项目'});await fireEvent.update(screen.getByLabelText('工时项目筛选'),'["t","p"]');await fireEvent.update(screen.getByLabelText('工时状态筛选'),'voided');await fireEvent.click(screen.getByRole('button',{name:'查询'}));await waitFor(()=>expect(urls.some(url=>url.includes('status=voided') && url.includes('projectId=p'))).toBe(true));await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await screen.findByTestId('metric-time-total');const from=(screen.getByLabelText('统计开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('统计结束日期') as HTMLInputElement).value;await fireEvent.click(screen.getByRole('button',{name:'查看工时明细'}));await waitFor(()=>expect(urls.some(url=>url===`/api/v1/my/time-entries?from=${from}&to=${to}&status=active`)).toBe(true));expect(screen.getByLabelText('工时项目筛选')).toHaveValue('');expect(screen.getByLabelText('工时状态筛选')).toHaveValue('active')
})
it('opens the pinned requirement in place from a personal test review',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const review={id:'r1',caseId:'c1',caseVersion:1,title:'登录评审',status:'PENDING',reviewerIssuer:'iss',reviewerSubject:'bob'},testCase={id:'c1',version:1,title:'登录评审',steps:'评审步骤',expected:'正确提示',requirementId:'req1',requirementVersion:2};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/test-reviews')return ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/test-cases/reviews/mine/r1'))return ok(review);if(path.endsWith('/test-cases/c1/versions/1'))return ok(testCase);if(path.endsWith('/requirements/req1/versions/2'))return ok({id:'req1',version:2,title:'历史需求',description:'业务约束'});if(path.endsWith('/test-cases'))return ok([testCase]);if(path.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','personal-test-reviews']}});await fireEvent.click(await screen.findByRole('button',{name:'处理评审 登录评审'}));await fireEvent.update(await screen.findByLabelText('评审说明'),'评审草稿');await fireEvent.click(screen.getByRole('button',{name:'查看需求'}));expect(await screen.findByText('业务约束')).toBeVisible();expect(screen.getByLabelText('评审说明')).toHaveValue('评审草稿');expect(location.hash).toBe('#/test-cases')
})
it('opens the registration form with the selected timesheet date',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},item={id:{value:'i'},title:'接口联调',type:'TASK',status:'TODO',version:1}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.startsWith('/api/v1/my/time-entries'))return ok({items:[],incomplete:false});if(url.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'接口联调',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false});if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME']);if(url.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(url.endsWith('/work-items/i'))return ok(item);if(url.endsWith('/work-items'))return ok([]);throw new Error(url)}))
 render(ProductShell,{props:{...base,capabilities:[...base.capabilities,'personal-time-portfolio','time-entry-api','personal-search','personal-search-kind-filter']}})
 await fireEvent.click(screen.getByRole('link',{name:'我的工时'}));await screen.findByText('有效工时 0.00 小时');const page=within(screen.getByRole('heading',{name:'我的工时'}).closest('section')!);await fireEvent.update(page.getByLabelText('开始日期'),'2026-11-19');await fireEvent.update(page.getByLabelText('结束日期'),'2026-11-20');await fireEvent.click(page.getByRole('button',{name:'查询'}));await fireEvent.click(await screen.findByText('按日汇总'));await fireEvent.click(screen.getByRole('button',{name:'登记 2026-11-19 工时'}));await fireEvent.update(screen.getByLabelText('搜索工作项'),'接口');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 接口联调'}));expect(await screen.findByLabelText('工作日期')).toHaveValue('2026-11-19')
})

it('opens a test case from project code references after rechecking authorization',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const tc={id:'c1',version:2,title:'登录验证',steps:'输入账号',expected:'通过',requirementId:null,requirementVersion:null};let permissionReads=0;const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects'&&options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions')){permissionReads++;return ok(['VIEW'])}if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/code-links/project'))return ok({items:[{type:'CASE',objectId:'c1',number:123,title:'登录验证',version:2,parentId:null,parentVersion:null,link:{id:'l1',revision:'a'.repeat(40),commitUrl:'https://git.example/a',repositoryUrl:'https://git.example/a',createdAt:'2026-11-22T00:00:00'}}],nextCursor:null,incomplete:false});if(url.endsWith('/test-cases/c1/versions/2'))return ok(tc);if(url.endsWith('/test-cases'))return ok([tc]);if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items'))return ok([]);if(url.endsWith('/requirements'))return ok([]);if(url==='/api/v1/my/tenants')return ok(orgs);throw new Error(url)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-recent-projects','test-management-api','project-business-code-references']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 登录验证'}));await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect(await screen.findByText('输入账号')).toBeVisible();expect(permissionReads).toBeGreaterThanOrEqual(2)
})

it('removes project code results when authorization is revoked before opening the object',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let permissionReads=0;const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects'&&options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions'))return ++permissionReads===1?ok(['VIEW']):{ok:false,status:403};if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/code-links/project'))return ok({items:[{type:'CASE',objectId:'c1',number:123,title:'敏感测试',version:2,parentId:null,parentVersion:null,link:{id:'l1',revision:'a'.repeat(40),commitUrl:'https://git.example/a',repositoryUrl:'https://git.example/a',createdAt:'2026-11-22T00:00:00'}}],nextCursor:null,incomplete:false});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items')||url.endsWith('/requirements')||url.endsWith('/test-cases'))return ok([]);if(url==='/api/v1/my/tenants')return ok(orgs);throw new Error(url)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'personal-recent-projects','test-management-api','project-business-code-references']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));await fireEvent.click(await screen.findByRole('button',{name:'打开测试用例 敏感测试'}));await waitFor(()=>expect(screen.queryByText('敏感测试')).not.toBeInTheDocument());expect(location.hash).not.toBe('#/test-cases')
})

it.each(['REQ','DESIGN'] as const)('opens %s from project code references with current permission',async(type)=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let permissions=0;const entry={type,objectId:type==='REQ'?'r1':'d1',number:123,title:type==='REQ'?'登录需求':'登录设计',version:2,parentId:type==='DESIGN'?'r1':null,parentVersion:type==='DESIGN'?1:null,link:{id:'l1',revision:'a'.repeat(40),commitUrl:'https://git.example/a',repositoryUrl:'https://git.example/a',createdAt:'2026-11-22T00:00:00'}};const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{if(url==='/api/v1/my/recent-projects'&&options?.method==='POST')return ok(true);if(url==='/api/v1/my/recent-projects')return ok({items:[{project:{tenantId:{value:'t'},localId:'p'},name:'项目'}],incomplete:false});if(url.endsWith('/my-permissions')){permissions++;return ok(['VIEW'])}if(url.endsWith('/summary'))return ok({name:'项目'});if(url.endsWith('/code-links/project'))return ok({items:[entry],nextCursor:null,incomplete:false});if(url.endsWith('/requirements/r1/versions/2'))return ok({id:'r1',version:2,title:'登录需求',description:'需求详情'});if(url.endsWith('/design-artifacts/d1/versions/2'))return ok({id:'d1',version:2,title:'登录设计',requirementId:'r1',requirementVersion:1,url:'https://example.com',notes:'设计详情'});if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null});if(url.endsWith('/work-items')||url.endsWith('/requirements'))return ok([]);if(url==='/api/v1/my/tenants')return ok(orgs);throw new Error(url)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'design-artifact'],capabilities:[...base.capabilities,'personal-recent-projects','design-artifact-api','project-business-code-references']}});await fireEvent.click(await screen.findByRole('button',{name:'进入项目 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'));await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));await fireEvent.click(await screen.findByRole('button',{name:type==='REQ'?'打开需求 登录需求':'打开设计成果 登录设计'}));if(type==='REQ')await waitFor(()=>expect(location.hash).toBe('#/requirements'));expect(await screen.findByText(type==='REQ'?'需求详情':'设计详情')).toBeVisible();expect(permissions).toBeGreaterThanOrEqual(2)
})

it('opens a shared work item only after checking project access',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${id}`)
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/projects/p/summary'))return ok({name:'授权项目'});if(url.endsWith(`/work-items/${id}`))return ok({id:{value:id},title:'共享任务',type:'TASK',status:'TODO',version:1});return ok({items:[],nextCursor:null})})
 vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:base});expect(await screen.findByRole('dialog',{name:'共享任务'})).toBeVisible();await screen.findByRole('navigation',{name:'项目导航'});expect(fetcher.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true);expect(location.hash).toContain('#/work-item?tenant=t');await fireEvent.click(screen.getByRole('button',{name:'复制链接'}));expect((await screen.findByLabelText('工作项链接') as HTMLInputElement).value).toContain('work-item?tenant=t');await clickReady('关闭详情');await waitFor(()=>expect(location.hash).toBe('#/my-work'))
})
it('ignores duplicate events for the same shared work item and returns to the original workspace',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${id}`)
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let resolveSummary!:(value:unknown)=>void;const summary=new Promise(resolve=>{resolveSummary=resolve})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/projects/p/summary'))return summary;if(url.endsWith(`/work-items/${id}`))return ok({id:{value:id},title:'共享任务',type:'TASK',status:'TODO',version:1});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok({items:[],nextCursor:null})});vi.stubGlobal('fetch',fetcher)
 render(ProductShell,{props:base});await waitFor(()=>expect(fetcher.mock.calls.filter(([url])=>url.endsWith('/projects/p/summary'))).toHaveLength(1));window.dispatchEvent(new HashChangeEvent('hashchange'));await new Promise(resolve=>setTimeout(resolve,0));expect(fetcher.mock.calls.filter(([url])=>url.endsWith('/projects/p/summary'))).toHaveLength(1);resolveSummary(ok({name:'授权项目'}));await screen.findByRole('navigation',{name:'项目导航'});await screen.findByRole('dialog',{name:'共享任务'});window.dispatchEvent(new HashChangeEvent('hashchange'));await new Promise(resolve=>setTimeout(resolve,0));expect(fetcher.mock.calls.filter(([url])=>url.endsWith('/projects/p/summary'))).toHaveLength(1);await clickReady('关闭详情');await waitFor(()=>expect(location.hash).toBe('#/my-work'))
},15000)
it('allows a different shared link while an earlier link is pending',async()=>{
 const first='123e4567-e89b-42d3-a456-426614174000',second='123e4567-e89b-42d3-a456-426614174001';history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${first}`)
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void,reads=0;const pending=new Promise(resolve=>{finish=resolve})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/projects/p/summary'))return ++reads===1?pending:ok({name:'授权项目'});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith(`/work-items/${second}`))return ok({id:{value:second},title:'新共享任务',type:'TASK',status:'TODO',version:1});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok({items:[],nextCursor:null})});vi.stubGlobal('fetch',fetcher)
 render(ProductShell,{props:base});await waitFor(()=>expect(reads).toBe(1));history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${second}`);window.dispatchEvent(new HashChangeEvent('hashchange'));expect(await screen.findByRole('dialog',{name:'新共享任务'})).toBeVisible();finish({ok:false,status:403});await pending;await new Promise(resolve=>setTimeout(resolve,0));expect(screen.getByRole('dialog',{name:'新共享任务'})).toBeVisible();expect(screen.queryByText('对象不存在或当前无权访问。')).not.toBeInTheDocument()
},15000)
it('allows retrying the same shared link after navigating away from a pending request',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000',link=`#/work-item?tenant=t&project=p&id=${id}`;history.replaceState(null,'',link)
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})});let reads=0;const pending=new Promise(()=>{})
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/projects/p/summary'))return ++reads===1?pending:ok({name:'授权项目'});if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith(`/work-items/${id}`))return ok({id:{value:id},title:'重试任务',type:'TASK',status:'TODO',version:1});if(url.endsWith('/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});return ok({items:[],nextCursor:null})});vi.stubGlobal('fetch',fetcher)
 render(ProductShell,{props:base});await waitFor(()=>expect(reads).toBe(1));history.replaceState(null,'','#/projects');window.dispatchEvent(new HashChangeEvent('hashchange'));history.replaceState(null,'',link);window.dispatchEvent(new HashChangeEvent('hashchange'));expect(await screen.findByRole('dialog',{name:'重试任务'})).toBeVisible();expect(reads).toBe(2)
},15000)

it('does not open a shared work item after project access is denied',async()=>{
 const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${id}`)
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),fetcher=vi.fn(async(url:string)=>url.endsWith('/projects/p/summary')?ok({name:'授权项目'}):url.endsWith('/my-permissions')?{ok:false,status:403}:ok({items:[],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:base});await waitFor(()=>expect(fetcher.mock.calls.some(([url])=>url.endsWith('/my-permissions'))).toBe(true));expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/work-items/${id}`))).toBe(false);expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})

it.each(['requirement','test-case'] as const)('opens a shared %s using the current authorized version',async kind=>{
 const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/${kind}?tenant=t&project=p&id=${id}`);const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),segment=kind==='requirement'?'requirements':'test-cases',item={id,title:kind==='requirement'?'共享需求':'共享用例',version:3,description:'内容',steps:'步骤',expected:'预期'}
 const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions'))return ok(['VIEW']);if(url.endsWith('/projects/p/summary'))return ok({name:'项目'});if(url.endsWith(`/${segment}/${id}`)||url.endsWith(`/${segment}/${id}/versions/3`))return ok(item);return ok([])});vi.stubGlobal('fetch',fetcher)
 render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api']}});await waitFor(()=>expect(screen.getByText(new RegExp(item.title),{selector:'h2, strong'})).toBeVisible());expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/${segment}/${id}/versions/3`))).toBe(true);expect(location.hash).toContain(`#/${kind}?tenant=t`);await fireEvent.click(screen.getByRole('button',{name:kind==='requirement'?'关闭需求详情':'关闭详情'}));await waitFor(()=>expect(location.hash).toBe('#/my-work'))
})

it.each(['requirement','test-case'] as const)('does not fetch a shared %s when access is denied',async kind=>{const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/${kind}?tenant=t&project=p&id=${id}`);const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),segment=kind==='requirement'?'requirements':'test-cases';const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects/p/summary')?ok({name:'项目'}):url.endsWith('/my-permissions')?{ok:false,status:403}:ok([]));vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api']}});await screen.findByText('对象不存在或当前无权访问。');expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/${segment}/${id}`))).toBe(false)})

it('opens a shared design artifact after checking access and its current version',async()=>{const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/design-artifact?tenant=t&project=p&id=${id}`);const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),item={id,version:3,title:'共享原型',requirementId:'r',requirementVersion:2,url:'https://example.test/design',notes:''};const fetcher=vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW']):url.endsWith('/projects/p/summary')?ok({name:'项目'}):url.includes(`/design-artifacts/${id}/`)?ok(item):ok([]));vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'design-artifact'],capabilities:[...base.capabilities,'design-artifact-api']}});expect(await screen.findByRole('dialog',{name:'共享原型'})).toBeVisible();expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/design-artifacts/${id}/current`))).toBe(true);expect(fetcher.mock.calls.some(([url])=>url.endsWith(`/design-artifacts/${id}/versions/3`))).toBe(true)})

it('does not fetch a shared design artifact when project access is denied',async()=>{const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/design-artifact?tenant=t&project=p&id=${id}`);const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn(async(url:string)=>url.endsWith('/projects/p/summary')?ok({name:'项目'}):url.endsWith('/my-permissions')?{ok:false,status:403}:ok([]));vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{...base,modules:[...base.modules,'design-artifact'],capabilities:[...base.capabilities,'design-artifact-api']}});await screen.findByText('对象不存在或当前无权访问。');expect(fetcher.mock.calls.some(([url])=>url.includes(`/design-artifacts/${id}/`))).toBe(false)})

it('reopens a shared work item on refresh and checks project access again',async()=>{const id='123e4567-e89b-42d3-a456-426614174000';history.replaceState(null,'',`#/work-item?tenant=t&project=p&id=${id}`);const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let permissions=0;const fetcher=vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions')){permissions++;return ok(['VIEW'])}if(url.endsWith('/projects/p/summary'))return ok({name:'项目'});if(url.endsWith(`/work-items/${id}`))return ok({id:{value:id},title:'刷新后任务',type:'TASK',status:'TODO',version:1});return ok([])});vi.stubGlobal('fetch',fetcher);const view=render(ProductShell,{props:base});expect(await screen.findByRole('dialog',{name:'刷新后任务'})).toBeVisible();const before=permissions;view.unmount();render(ProductShell,{props:base});expect(await screen.findByRole('dialog',{name:'刷新后任务'})).toBeVisible();expect(permissions).toBeGreaterThan(before)})

it('opens a release test result in the test workspace',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),version={id:'v1',name:'V1',status:'PLANNED',revision:1},testCase={id:'c1',version:1,title:'登录验证',steps:'登录操作',expected:'成功'},run={id:'e1',caseId:'c1',caseVersion:1,result:'FAIL',notes:'失败',executedAt:'2026-11-20'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/tenants')return ok(orgs)
  if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT','MANAGE_TEST_CASES'])
  if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
  if(url.endsWith('/versions/v1/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/plans/plan/assignments/page'))return ok({items:[{id:'a',caseId:'c1',caseVersion:1,title:'登录验证',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'e1'}],nextCursor:null})
  if(url.endsWith('/test-cases/c1/executions/e1'))return ok(run)
  if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  if(url.endsWith('/test-cases')||url.endsWith('/requirements'))return ok([])
  if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  if(url.includes('/my/recent-projects'))return ok({items:[]})
  throw Error(url)
 }))
 render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','project-versions','release-test-plans']}})
 await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
 await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
 await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}))
 await waitFor(()=>expect(location.hash).toBe('#/project-overview'))
 await fireEvent.click(screen.getByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await screen.findByText(/失败 1/);await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试结果 登录验证'}))
 await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect(await screen.findByText('登录验证 · 执行记录')).toBeVisible()
 await waitFor(()=>expect(screen.getByRole('button',{name:'返回发布检查'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'返回发布检查'}));await waitFor(()=>expect(location.hash).toBe('#/versions'))
 expect(await screen.findByText('V1 · 发布检查')).toBeVisible();expect(await screen.findByRole('button',{name:'查看测试结果 登录验证'})).toBeVisible()
},15000)

it('opens the assigned case snapshot from release evidence and returns to its plan',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),version={id:'v1',name:'V1',status:'PLANNED',revision:1},testCase={id:'c1',version:1,title:'登录验证',steps:'登录操作',expected:'成功'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/tenants')return ok(orgs)
  if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT','MANAGE_TEST_CASES'])
  if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
  if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:1,title:'登录需求'}],nextCursor:null})
  if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null})
  if(url.includes('/requirements/r1/test-evidence/assignments'))return ok({items:[{id:'a',planId:'plan',planTitle:'回归',caseId:'c1',caseVersion:1,caseTitle:'登录验证',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'PENDING',executionId:null,result:null}],nextCursor:null})
  if(url.includes('/requirements/r1/test-evidence?'))return ok({plannedCases:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.endsWith('/versions/v1/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/plans/plan/assignments/page'))return ok({items:[{id:'a',caseId:'c1',caseVersion:1,title:'登录验证',assigneeSubject:'tester',status:'PENDING'}],nextCursor:null})
  if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  if(url.endsWith('/test-cases')||url.endsWith('/requirements'))return ok([])
  if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  if(url.includes('/my/recent-projects'))return ok({items:[]})
  throw Error(url)
 }))
 render(ProductShell,{props:{...base,modules:[...base.modules,'test-management','requirement'],capabilities:[...base.capabilities,'test-management-api','project-versions','release-test-plans','release-requirement-test-evidence','requirement-version-references']}})
 await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
 await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'))
 await fireEvent.click(screen.getByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await fireEvent.click(await screen.findByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 登录需求'}));await fireEvent.click(await screen.findByRole('button',{name:'查看用例 登录验证'}))
 await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect(await screen.findByText('登录操作')).toBeVisible();await waitFor(()=>expect(screen.getByRole('button',{name:'返回发布检查'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'返回发布检查'}));await waitFor(()=>expect(location.hash).toBe('#/versions'))
 expect(await screen.findByRole('button',{name:'查看执行明细 回归'})).toBeVisible()
},15000)

it('opens my assigned test from release evidence and returns to its plan',async()=>{
 const testToken=`header.${btoa(JSON.stringify({iss:'issuer',sub:'tester'}))}.signature`
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),version={id:'v1',name:'V1',status:'PLANNED',revision:1},testCase={id:'c1',version:1,title:'登录验证',steps:'登录操作',expected:'成功'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/tenants')return ok(orgs)
  if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT','MANAGE_TEST_CASES','EXECUTE_TESTS'])
  if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
  if(url.includes('/requirements/by-target-version/'))return ok({items:[{id:'r1',version:1,title:'登录需求'}],nextCursor:null})
  if(url.includes('/work-items/by-target-version/'))return ok({items:[],nextCursor:null})
  if(url.includes('/requirements/r1/test-evidence/assignments'))return ok({items:[{id:'a',planId:'plan',planTitle:'回归',caseId:'c1',caseVersion:1,caseTitle:'登录验证',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'PENDING',executionId:null,result:null}],nextCursor:null})
  if(url.includes('/requirements/r1/test-evidence?'))return ok({plannedCases:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.endsWith('/versions/v1/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:1,pending:1,blocked:0,passed:0,failed:0,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/plans/plan/assignments/page'))return ok({items:[{id:'a',caseId:'c1',caseVersion:1,title:'登录验证',assigneeSubject:'tester',status:'PENDING'}],nextCursor:null})
  if(url.endsWith('/test-cases/assignments/mine/a'))return ok({id:'a',caseId:'c1',caseVersion:1,title:'登录验证',assigneeIssuer:'issuer',assigneeSubject:'tester',status:'PENDING',planId:'plan',planTitle:'回归'})
  if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  if(url.endsWith('/test-cases')||url.endsWith('/requirements'))return ok([])
  if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  if(url.includes('/my/recent-projects'))return ok({items:[]})
  throw Error(url)
 }))
 render(ProductShell,{props:{...base,accessToken:testToken,modules:[...base.modules,'test-management','requirement'],capabilities:[...base.capabilities,'test-management-api','project-versions','release-test-plans','release-requirement-test-evidence','requirement-version-references']}})
 await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}));await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
 await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await waitFor(()=>expect(location.hash).toBe('#/project-overview'))
 await fireEvent.click(screen.getByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await fireEvent.click(await screen.findByRole('button',{name:'核对需求测试执行'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试执行 登录需求'}));await fireEvent.click(await screen.findByRole('button',{name:'处理我的测试 登录验证'}))
 await waitFor(()=>expect(location.hash).toBe('#/test-cases'));expect(await screen.findByText('步骤：登录操作')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'取消'}));await waitFor(()=>expect(screen.getByRole('button',{name:'返回发布检查'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'返回发布检查'}));await waitFor(()=>expect(location.hash).toBe('#/versions'))
 expect(await screen.findByRole('button',{name:'查看执行明细 回归'})).toBeVisible()
},15000)


it('does not open a delayed release test result after leaving the page',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),version={id:'v1',name:'V1',status:'PLANNED',revision:1},testCase={id:'c1',version:1,title:'登录验证',steps:'登录操作',expected:'成功'},run={id:'e1',caseId:'c1',caseVersion:1,result:'FAIL',notes:'失败',executedAt:'2026-11-20'}
 let complete!:(value:unknown)=>void;const delayed=new Promise(resolve=>{complete=resolve})
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
  if(url==='/api/v1/my/tenants')return ok(orgs)
  if(url.endsWith('/my-permissions'))return ok(['VIEW','MANAGE_PROJECT','MANAGE_TEST_CASES'])
  if(url.includes('/projects/page?'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})
  if(url.endsWith('/versions/v1/test-plans'))return ok([{id:'plan',title:'回归',status:'ACTIVE',version:1}])
  if(url.endsWith('/plans/plan/execution-summary'))return ok({total:1,pending:0,blocked:0,passed:0,failed:1,skipped:0,cancelled:0,unknown:0})
  if(url.includes('/plans/plan/assignments/page'))return ok({items:[{id:'a',caseId:'c1',caseVersion:1,title:'登录验证',assigneeSubject:'tester',status:'COMPLETED',outcome:'FAIL',executionId:'e1'}],nextCursor:null})
  if(url.endsWith('/test-cases/c1/executions/e1'))return delayed
  if(url.endsWith('/test-cases/c1/versions/1'))return ok(testCase)
  if(url.endsWith('/versions/v1'))return ok(version)
  if(url.endsWith('/versions'))return ok({items:[version],nextCursor:null})
  if(url.endsWith('/test-cases')||url.endsWith('/requirements'))return ok([])
  if(url.endsWith('/work-items/mine'))return ok({items:[],nextCursor:null})
  if(url.includes('/my/recent-projects'))return ok({items:[]})
  throw Error(url)
 }))
 render(ProductShell,{props:{...base,modules:[...base.modules,'test-management'],capabilities:[...base.capabilities,'test-management-api','project-versions','release-test-plans']}})
 await fireEvent.click(within(screen.getByRole('navigation',{name:'工作空间导航'})).getByRole('link',{name:'项目'}))
 await waitFor(()=>expect(screen.getByLabelText('选择所属组织')).toHaveValue('t'))
 await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}))
 await waitFor(()=>expect(location.hash).toBe('#/project-overview'))
 await fireEvent.click(screen.getByRole('link',{name:'版本'}));await fireEvent.click(await screen.findByRole('button',{name:'发布检查 V1'}))
 await screen.findByText(/失败 1/);await fireEvent.click(screen.getByRole('button',{name:'查看执行明细 回归'}));await fireEvent.click(await screen.findByRole('button',{name:'查看测试结果 登录验证'}))
 await fireEvent.click(within(screen.getByRole('navigation',{name:'全局导航'})).getByRole('link',{name:'我的工作'}))
 await waitFor(()=>expect(location.hash).toBe('#/my-work'));complete(ok(run));await new Promise(resolve=>setTimeout(resolve,10));expect(location.hash).toBe('#/my-work');expect(screen.queryByText('登录验证 · 执行记录')).toBeNull()
})
