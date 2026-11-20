import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProductShell from '../src/components/ProductShell.vue'
afterEach(() => { vi.unstubAllGlobals(); history.replaceState(null, '', location.pathname) })
it('checks time permission and opens the selected entry for correction', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', version: 3, voided: false }
  const item = { id: { value: 'i' }, title: '工时对应任务', status: 'TODO', type: 'TASK', version: 1 }
  const mock = vi.fn(async (path: string, init?: RequestInit) => {
    if (path === '/api/v1/my/time-entries') return ok({ items: [{ project, entry }], incomplete: false })
    if (path === '/api/v1/my/work-items') return ok({ items: [], incomplete: false })
    if (path.endsWith('/my-permissions')) return ok(['VIEW', 'LOG_TIME'])
    if (path.endsWith('/work-items/i')) return ok(item)
    if (path.endsWith('/work-items/i/details')) return ok({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })
    if (path.endsWith('/time-entries/e') && init?.method === 'PUT') return ok({ ...entry, hours: 3, version: 4 })
    throw new Error(`unexpected ${path}`)
  })
  vi.stubGlobal('fetch', mock)
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio', 'personal-portfolio-server', 'personal-time-portfolio', 'time-entry-api'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(screen.getByRole('link', { name: '我的工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '更正工时 e' }))
  expect(await screen.findByLabelText('更正后小时')).toHaveValue(2)
  await fireEvent.update(screen.getByLabelText('更正后小时'), '3')
  await fireEvent.update(screen.getByLabelText('更正原因'), '补记')
  await fireEvent.click(screen.getByRole('button', { name: '保存更正' }))
  expect(await screen.findByText('工时已更正。')).toBeVisible()
  const mutation = mock.mock.calls.find(call => call[0].endsWith('/time-entries/e'))
  expect(JSON.parse(String(mutation?.[1]?.body))).toMatchObject({ expectedVersion: 3, hours: 3, reason: '补记' })
})
it('does not open an editor if the time permission has been revoked', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const entry = { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '', version: 3, voided: false }
  const mock = vi.fn(async (path: string) => {
    if (path === '/api/v1/my/time-entries') return ok({ items: [{ project, entry }], incomplete: false })
    if (path === '/api/v1/my/work-items') return ok({ items: [], incomplete: false })
    if (path.endsWith('/my-permissions')) return ok(['VIEW'])
    throw new Error(`unexpected ${path}`)
  })
  vi.stubGlobal('fetch', mock)
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio', 'personal-portfolio-server', 'personal-time-portfolio', 'time-entry-api'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(screen.getByRole('link', { name: '我的工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '作废工时 e' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('没有更正或作废工时的权限')
  expect(location.hash).toBe('#/my-time')
  expect(mock.mock.calls.some(call => call[0].includes('/work-items/i'))).toBe(false)
})
it('opens a work item from personal time after checking project permission', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }
  const item = { id: { value: 'i' }, title: '工时对应任务', status: 'TODO', type: 'TASK', version: 1 }
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/time-entries') return ok({ items: [{ project, entry: { id: 'e', workItemId: { value: 'i' }, workDate: '2026-11-19', hours: 2, activity: '研发', description: '接口', voided: false } }], incomplete: false })
    if (path === '/api/v1/my/work-items') return ok({ items: [], incomplete: false })
    if (path.endsWith('/my-permissions')) return ok(['VIEW'])
    if (path.endsWith('/work-items/i')) return ok(item)
    if (path.endsWith('/work-items/i/details')) return ok({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })
    throw new Error(`unexpected ${path}`)
  }))
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio', 'personal-portfolio-server', 'personal-time-portfolio'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(screen.getByRole('link', { name: '我的工时' }))
  await fireEvent.click(await screen.findByRole('button', { name: '查看工作项 i' }))
  expect(await screen.findByRole('dialog', { name: '工时对应任务' })).toBeVisible()
  expect(location.hash).toBe('#/work-items')
})
it('does not restore revoked work from a portfolio request that finished later', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i' }, title: '撤权中的任务', status: 'TODO', type: 'TASK', version: 1 }
  const portfolio = { items: [{ project: { project: { tenantId: { value: 't' }, localId: 'p' }, name: '项目' }, item }], incomplete: false }
  let deny!: (value: unknown) => void; let finish!: (value: unknown) => void
  const permission = new Promise(resolve => { deny = resolve }); const refresh = new Promise(resolve => { finish = resolve })
  let calls = 0
  vi.stubGlobal('fetch', vi.fn((path: string) => {
    if (path === '/api/v1/my/work-items') return ++calls === 1 ? Promise.resolve(ok(portfolio)) : refresh
    if (path.endsWith('/my-permissions')) return permission
    throw new Error(`unexpected ${path}`)
  }))
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio', 'personal-portfolio-server'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 撤权中的任务' }))
  await fireEvent.click(screen.getByRole('button', { name: '刷新' }))
  deny({ ok: false, status: 403 })
  await screen.findByRole('alert')
  finish(ok(portfolio))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.queryByText('撤权中的任务')).not.toBeInTheDocument()
  expect(screen.getByText(/当前结果可能不完整/)).toBeVisible()
})
it('opens a cross-project item only after checking current project permissions', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const item = { id: { value: 'i' }, title: '跨项目任务', status: 'TODO', type: 'TASK', version: 1 }
  const fetchMock = vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '交付项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/work-items/mine')) return ok({ items: [item], nextCursor: null })
    if (path.endsWith('/my-permissions')) return ok(['VIEW', 'UPDATE_WORK_ITEM'])
    if (path.endsWith('/work-items/i')) return ok(item)
    if (path.endsWith('/work-items/i/details')) return ok({ version: 1, details: { description: '工作内容', reproduction: '', expected: '', actual: '' } })
    throw new Error(`unexpected ${path}`)
  })
  vi.stubGlobal('fetch', fetchMock)
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 跨项目任务' }))
  await waitFor(() => expect(location.hash).toBe('#/work-items'))
  expect(await screen.findByDisplayValue('工作内容')).toBeVisible()
  expect(fetchMock.mock.calls.some(call => call[0].endsWith('/my-permissions'))).toBe(true)
})

it('removes project work from the portfolio when access is revoked before opening', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/work-items/mine')) return ok({ items: [{ id: { value: 'i' }, title: '已撤权任务', status: 'TODO' }], nextCursor: null })
    return { ok: false, status: 403 }
  }))
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 已撤权任务' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无权')
  expect(screen.queryByText('已撤权任务')).not.toBeInTheDocument()
  expect(location.hash).not.toBe('#/work-items')
})

it('removes project work if access is revoked after the permissions check', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/work-items/mine')) return ok({ items: [{ id: { value: 'i' }, title: '刚撤权的任务', status: 'TODO' }], nextCursor: null })
    if (path.endsWith('/my-permissions')) return ok(['VIEW'])
    return { ok: false, status: 403 }
  }))
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 刚撤权的任务' }))
  expect(await screen.findByRole('alert')).toBeVisible()
  expect(screen.queryByText('刚撤权的任务')).not.toBeInTheDocument()
})

it('keeps an unfinished work-item draft when opening work in a different project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const first = { id: { value: 'i1' }, title: '任务一', status: 'TODO', type: 'TASK', version: 1 }
  const second = { id: { value: 'i2' }, title: '任务二', status: 'TODO', type: 'TASK', version: 1 }
  vi.stubGlobal('fetch', vi.fn(async (path: string) => {
    if (path === '/api/v1/my/tenants') return ok({ items: [{ id: { value: 't' } }], incomplete: false })
    if (path.includes('/projects/page')) return ok({ items: [{ project: { localId: 'p1' }, name: '项目一' }, { project: { localId: 'p2' }, name: '项目二' }], nextCursor: null })
    if (path.includes('/invitations/page')) return ok({ items: [], nextCursor: null })
    if (path.endsWith('/p1/work-items/mine')) return ok({ items: [first], nextCursor: null })
    if (path.endsWith('/p2/work-items/mine')) return ok({ items: [second], nextCursor: null })
    if (path.endsWith('/my-permissions')) return ok(['VIEW', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM'])
    if (path.endsWith('/work-items/i1')) return ok(first)
    if (path.endsWith('/work-items/i1/details')) return ok({ version: 1, details: { description: '', reproduction: '', expected: '', actual: '' } })
    throw new Error(`unexpected ${path}`)
  }))
  render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api', 'personal-portfolio'], projectName: '', projectIdentifier: '', accessToken: 'token' } })
  await fireEvent.click(await screen.findByRole('button', { name: '处理 任务一' }))
  const details = await screen.findByRole('dialog', { name: '任务一' })
  await fireEvent.update(screen.getByLabelText('工作说明'), '尚未保存')
  await fireEvent.click(screen.getByRole('link', { name: '我的工作' }))
  await fireEvent.click(await screen.findByRole('button', { name: '处理 任务二' }))
  expect(screen.getByRole('alert')).toHaveTextContent('尚未保存')
  await fireEvent.click(screen.getByRole('link', { name: '工作项' }))
  expect(details).toBeVisible()
  expect(screen.getByLabelText('工作说明')).toHaveValue('尚未保存')
})
it('opens a work item from search only after checking current project permission',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const item={id:{value:'i'},title:'检索到的任务',status:'TODO',type:'TASK',version:1};const mock=vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:item.title,type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server','personal-search'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'检索');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 检索到的任务'}));expect(await screen.findByRole('dialog',{name:'检索到的任务'})).toBeVisible();expect(mock.mock.calls.some(call=>call[0].endsWith('/my-permissions'))).toBe(true);expect(location.hash).toBe('#/work-items')})
it('does not open search results after project permission is revoked',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const mock=vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'WORK_ITEM',items:[{id:'i',title:'撤权任务',type:'TASK',status:'TODO',version:1}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return {ok:false,status:403};throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server','personal-search'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'撤权');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 撤权任务'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看 撤权任务'})).not.toBeInTheDocument());expect(mock.mock.calls.some(call=>call[0].endsWith('/work-items/i'))).toBe(false)})
it('opens a searched requirement using its project permission and version',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const mock=vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'REQUIREMENT',items:[{id:'r',title:'搜索需求',type:'REQUIREMENT',status:null,version:2}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/summary'))return ok({name:'项目'});if(path.endsWith('/requirements/r/versions/2'))return ok({id:'r',title:'搜索需求',version:2,description:'需求详情'});if(path.includes('/requirements/page'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement'],capabilities:['project-directory','work-item-api','requirement-api','personal-portfolio','personal-portfolio-server','personal-search'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'搜索');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 搜索需求'}));await waitFor(()=>expect(screen.getByText('需求详情')).toBeVisible());expect(mock.mock.calls.some(call=>call[0].endsWith('/requirements/r/versions/2'))).toBe(true);expect(location.hash).toBe('#/requirements')})
it('opens a searched test case at its recorded version after checking project permission',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const mock=vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'TEST_CASE',items:[{id:'c',title:'登录测试用例',type:'TEST_CASE',status:null,version:3}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/summary'))return ok({name:'项目'});if(path.endsWith('/test-cases/c/versions/3'))return ok({id:'c',title:'登录测试用例',version:3,steps:'输入账号',expected:'登录成功',requirementId:null,requirementVersion:null});if(path.endsWith('/test-cases'))return ok([]);throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);render(ProductShell,{props:{productVersion:'test',modules:['project','test-management'],capabilities:['project-directory','personal-search','test-management-api'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'登录');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 登录测试用例'}));await waitFor(()=>expect(screen.getByText('输入账号')).toBeVisible());expect(mock.mock.calls.some(call=>call[0].endsWith('/test-cases/c/versions/3'))).toBe(true);expect(location.hash).toBe('#/test-cases')})
it('clears searched test results when access is revoked during detail retrieval',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'TEST_CASE',items:[{id:'c',title:'已撤权用例',type:'TEST_CASE',status:null,version:1}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/summary'))return ok({name:'项目'});if(path.endsWith('/test-cases/c/versions/1'))return {ok:false,status:403};if(path.endsWith('/test-cases'))return ok([]);throw new Error(`unexpected ${path}`)}));render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','test-management'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server','personal-search','test-management-api'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'撤权');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 已撤权用例'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看 已撤权用例'})).not.toBeInTheDocument());expect(screen.queryByText('当前项目')).not.toBeInTheDocument();expect(location.hash).not.toBe('#/test-cases')})
it('opens a searched design reference and follows its associated requirement',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const fetcher=vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'DESIGN_ARTIFACT',items:[{id:'a',title:'交互原型',type:'DESIGN_ARTIFACT',status:null,version:2,parentId:'r',parentVersion:3}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/summary'))return ok({name:'项目'});if(path.endsWith('/design-artifacts/a/versions/2'))return ok({id:'a',version:2,requirementId:'r',requirementVersion:3,title:'交互原型',url:'https://example.com/proto',notes:'流程说明'});if(path.endsWith('/requirements/r/versions/3'))return ok({id:'r',title:'关联需求',version:3,description:'业务需求内容'});if(path.includes('/requirements/page'))return ok({items:[],nextCursor:null});if(path.includes('/design-artifacts?'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',fetcher);render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement','design-artifact'],capabilities:['project-directory','work-item-api','requirement-api','personal-portfolio','personal-portfolio-server','personal-search','design-artifact-api'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'原型');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 交互原型'}));expect(await screen.findByRole('dialog',{name:'交互原型'})).toBeVisible();expect(screen.getByRole('link',{name:'打开外部成果'})).toHaveAttribute('href','https://example.com/proto');await fireEvent.click(screen.getByRole('button',{name:'查看关联需求'}));await waitFor(()=>expect(screen.getByText('业务需求内容')).toBeVisible());expect(location.hash).toBe('#/requirements')})
it('clears a searched design reference when access is revoked before preview',async()=>{const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path.startsWith('/api/v1/my/search?'))return ok({groups:[{project,kind:'DESIGN_ARTIFACT',items:[{id:'a',title:'保密原型',type:'DESIGN_ARTIFACT',status:null,version:1,parentId:'r',parentVersion:1}],nextCursor:null}],incomplete:false});if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path.endsWith('/my-permissions'))return {ok:false,status:403};throw new Error(`unexpected ${path}`)}));render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement','design-artifact'],capabilities:['project-directory','work-item-api','requirement-api','personal-portfolio','personal-portfolio-server','personal-search','design-artifact-api'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.update(screen.getByLabelText('搜索需求、工作项、测试用例和设计成果'),'原型');await fireEvent.click(screen.getByRole('button',{name:'搜索'}));await fireEvent.click(await screen.findByRole('button',{name:'查看 保密原型'}));await waitFor(()=>expect(screen.queryByRole('button',{name:'查看 保密原型'})).not.toBeInTheDocument());expect(screen.queryByRole('dialog',{name:'保密原型'})).not.toBeInTheDocument()})

it('drills from a personal metric to the matching fresh portfolio list',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const item=(id:string,status:string)=>({project,item:{id:{value:id},title:id,status,type:'TASK',version:1}});vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/work-items')return ok({items:[item('待办任务','TODO'),item('已完成任务','DONE')],incomplete:false});throw new Error(`unexpected ${path}`)}));
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server'],projectName:'',projectIdentifier:'',accessToken:'token'}});
 await screen.findByText('待办任务');await fireEvent.update(screen.getByLabelText('搜索工作项标题'),'待办');await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看已完成工作项'}));await waitFor(()=>expect(screen.getByLabelText('搜索工作项标题')).toHaveValue(''));await waitFor(()=>expect(screen.getByRole('button',{name:'已完成',pressed:true})).toHaveFocus());expect(await screen.findByText('已完成任务')).toBeVisible();expect(screen.queryByText('待办任务')).not.toBeInTheDocument();expect(location.hash).toBe('#/my-work');
})

it('temporarily reveals a hidden work widget for metric drilldown without changing saved layout',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};const item={project,item:{id:{value:'i'},title:'已完成任务',status:'DONE',type:'TASK',version:1}};const mock=vi.fn(async(path:string,init?:RequestInit)=>{if(path==='/api/v1/my/work-items')return ok({items:[item],incomplete:false});if(path==='/api/v1/my/workbench/preferences' && !init?.method)return ok({revision:1,preset:'default',order:['work-items'],hidden:['work-items']});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server','personal-workbench-settings'],projectName:'',projectIdentifier:'',accessToken:'token'}});await screen.findByRole('button',{name:'定制工作台'});await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看已完成工作项'}));expect(await screen.findByText('已完成任务')).toBeVisible();expect(screen.getByRole('button',{name:'已完成',pressed:true})).toBeVisible();expect(mock.mock.calls.some(([path,init])=>path==='/api/v1/my/workbench/preferences' && init?.method==='PUT')).toBe(false);await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await fireEvent.click(screen.getByRole('link',{name:'工作台'}));expect(screen.queryByText('已完成任务')).not.toBeInTheDocument();
})

it('keeps unsaved workspace customization when a metric is opened',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/work-items')return ok({items:[],incomplete:false});if(path==='/api/v1/my/workbench/preferences')return ok({revision:1,preset:'default',order:['work-items'],hidden:[]});throw new Error(`unexpected ${path}`)}));
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','personal-portfolio-server','personal-workbench-settings'],projectName:'',projectIdentifier:'',accessToken:'token'}});await waitFor(()=>expect(screen.getByRole('button',{name:'定制工作台'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'定制工作台'}));await fireEvent.click(screen.getByRole('link',{name:'个人统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看全部工作项'}));expect(location.hash).toBe('#/my-metrics');expect(screen.getByRole('alert')).toHaveTextContent('当前内容尚未保存');await fireEvent.click(screen.getByRole('link',{name:'工作台'}));expect(screen.getByRole('button',{name:'保存布局'})).toBeVisible();
})

it('opens project delivery statistics within the currently authorized project',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'交付项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));expect(await screen.findByTestId('project-task-total')).toHaveTextContent('1');expect(mock.mock.calls.some(([path])=>path.endsWith('/tenants/t/projects/p/work-items/summary/status'))).toBe(true)
})

it('drills delivery statistics into a freshly filtered project work list',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};const defect={id:{value:'d'},title:'阻塞缺陷',status:'BLOCKED',type:'DEFECT',version:1};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/work-items/summary/status'))return ok([{type:'DEFECT',status:'BLOCKED',count:1}]);if(path.includes('/work-items/page?'))return ok({items:[defect],nextCursor:null});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看已阻塞缺陷'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));expect(await screen.findByText('阻塞缺陷')).toBeVisible();expect(screen.getByLabelText('筛选工作项类型')).toHaveValue('DEFECT');expect(screen.getByRole('combobox',{name:'工作项状态筛选'})).toHaveValue('BLOCKED');expect(mock.mock.calls.some(([url])=>url.includes('type=DEFECT') && url.includes('status=BLOCKED'))).toBe(true)
})

it('keeps an unsaved work-item draft when a delivery metric is selected',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW','UPDATE_WORK_ITEM']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);throw new Error(`unexpected ${path}`)}));
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await fireEvent.update(await screen.findByLabelText('工作说明'),'未保存草稿');await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看待处理任务'}));expect(location.hash).toBe('#/project-metrics');expect(screen.getByRole('alert')).toHaveTextContent('尚未保存');await fireEvent.click(screen.getByRole('link',{name:'工作项'}));expect(screen.getByLabelText('工作说明')).toHaveValue('未保存草稿')
})

it('shows requirement delivery status separately when the capability is available',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/requirements/lifecycle/summary'))return ok({PLANNED:2,STALE:1});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);throw new Error(`unexpected ${path}`)}));
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary','requirement-api','requirement-status-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));expect(await screen.findByTestId('requirement-metric-total')).toHaveTextContent('3');expect(screen.getByTestId('requirement-metric-stale')).toHaveTextContent('1');expect(screen.getByTestId('project-task-total')).toHaveTextContent('1')
})

it('opens outdated requirement statistics in the matching project filter',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};const requirement={id:'r1',title:'变更需求',description:'',version:2};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/requirements/lifecycle/summary'))return ok({STALE:1,UNKNOWN:1});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);if(path.includes('/requirements/lifecycle/page?status=STALE') || path.includes('/requirements/lifecycle/page?status=UNKNOWN'))return ok({items:[requirement],nextCursor:null});if(path.includes('/requirements/lifecycle/batch?'))return ok({r1:{requirementVersion:2,lifecycle:{status:'ACCEPTED',acceptanceOutdated:true}}});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary','requirement-api','requirement-lifecycle','requirement-status-summary','requirement-unknown-filter'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看验收后变更需求'}));await waitFor(()=>expect(location.hash).toBe('#/requirements'));expect(await screen.findByText('变更需求')).toBeVisible();expect(screen.getByRole('combobox',{name:'需求状态筛选'})).toHaveValue('STALE');expect(mock.mock.calls.some(([path])=>path.includes('/requirements/lifecycle/page?status=STALE'))).toBe(true);await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看状态异常需求'}));await waitFor(()=>expect(screen.getByRole('combobox',{name:'需求状态筛选'})).toHaveValue('UNKNOWN'));expect(mock.mock.calls.some(([path])=>path.includes('/requirements/lifecycle/page?status=UNKNOWN'))).toBe(true)
})

it('preserves an unsaved requirement when drilling into requirement metrics',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};vi.stubGlobal('fetch',vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW','EDIT_REQUIREMENT']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/requirements/lifecycle/summary'))return ok({PLANNED:1});if(path.endsWith('/work-items/summary/status'))return ok([]);if(path.endsWith('/requirements'))return ok([]);throw new Error(`unexpected ${path}`)}));
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','requirement'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary','requirement-api','requirement-lifecycle','requirement-status-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'需求'}));await fireEvent.click(await screen.findByRole('button',{name:'新建需求'}));await fireEvent.update(screen.getByLabelText('需求管理标题'),'未保存需求');await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));await fireEvent.click(await screen.findByRole('button',{name:'查看规划中需求'}));expect(location.hash).toBe('#/project-metrics');expect(screen.getByRole('alert')).toHaveTextContent('尚未保存');await fireEvent.click(screen.getByRole('link',{name:'需求'}));expect(screen.getByLabelText('需求管理标题')).toHaveValue('未保存需求')
})

it('shows project time statistics only with project time permission',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW','VIEW_PROJECT_TIME']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);if(path.includes('/time-entries/summary?'))return ok({entryCount:1,hours:2,people:[],workItems:[],activities:[{activity:'研发',entryCount:1,hours:2}]});if(path.includes('/time-entries/project-page?'))return ok({items:[],nextCursor:null});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary','time-entry-api'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));expect(await screen.findByTestId('project-time-hours')).toHaveTextContent('2 小时');expect(mock.mock.calls.some(([path])=>path.includes('/tenants/t/projects/p/time-entries/summary?'))).toBe(true);const from=(screen.getByLabelText('项目工时开始日期') as HTMLInputElement).value,to=(screen.getByLabelText('项目工时结束日期') as HTMLInputElement).value;await fireEvent.click(screen.getByRole('button',{name:'查看项目工时明细'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));expect(await screen.findByLabelText('工时开始日期')).toHaveValue(from);expect(screen.getByLabelText('工时结束日期')).toHaveValue(to);await waitFor(()=>expect(mock.mock.calls.some(([path])=>path.includes('/time-entries/project-page?') && path.includes(`from=${from}`) && path.includes(`to=${to}`))).toBe(true))
})

it('shows test execution counts only when the test capability is available',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const item={id:{value:'i'},title:'项目任务',status:'TODO',type:'TASK',version:1};const mock=vi.fn(async(path:string)=>{if(path==='/api/v1/my/tenants')return ok({items:[{id:{value:'t'}}],incomplete:false});if(path.includes('/projects/page'))return ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null});if(path.includes('/invitations/page'))return ok({items:[],nextCursor:null});if(path.endsWith('/work-items/mine'))return ok({items:[item],nextCursor:null});if(path.endsWith('/my-permissions'))return ok(['VIEW']);if(path.endsWith('/work-items/i'))return ok(item);if(path.endsWith('/work-items/i/details'))return ok({version:1,details:{description:'',reproduction:'',expected:'',actual:''}});if(path.endsWith('/work-items/summary/status'))return ok([{type:'TASK',status:'TODO',count:1}]);if(path.endsWith('/test-cases/executions/summary'))return ok({PASS:1,FAIL:2});throw new Error(`unexpected ${path}`)});vi.stubGlobal('fetch',mock);
 render(ProductShell,{props:{productVersion:'test',modules:['project','work-item','test-management'],capabilities:['project-directory','work-item-api','personal-portfolio','work-item-status-summary','test-management-api','test-execution-summary'],projectName:'',projectIdentifier:'',accessToken:'token'}});await fireEvent.click(await screen.findByRole('button',{name:'处理 项目任务'}));await waitFor(()=>expect(location.hash).toBe('#/work-items'));await fireEvent.click(screen.getByRole('link',{name:'交付统计'}));expect(await screen.findByTestId('test-execution-total')).toHaveTextContent('3');expect(screen.getByTestId('test-execution-fail')).toHaveTextContent('2')
})
