import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProjectWorkspace from '../src/components/ProjectWorkspace.vue'

afterEach(() => vi.unstubAllGlobals())

it('offers technical and test manager templates without granting them automatically',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({issuer:'sso',subject:'alice',permissions:[],revision:0}));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('成员身份签发方'),'sso');await fireEvent.update(screen.getByLabelText('成员账号标识'),'alice');await fireEvent.click(screen.getByRole('button',{name:'查询成员权限'}));await waitFor(()=>expect(screen.getByLabelText('项目权限模板')).toBeEnabled())
 await fireEvent.update(screen.getByLabelText('项目权限模板'),'technical-manager');await fireEvent.click(screen.getByRole('button',{name:'应用权限模板'}));const group=within(screen.getByRole('group',{name:'权限'}));expect(group.getByLabelText('查看项目工时')).toBeChecked();expect(group.getByLabelText('查看项目基线')).toBeChecked();expect(group.getByLabelText('管理项目成员')).not.toBeChecked();expect(group.getByLabelText('维护测试用例')).not.toBeChecked();expect(mock).toHaveBeenCalledTimes(3)
 const confirmation=vi.spyOn(window,'confirm').mockReturnValue(true);await fireEvent.update(screen.getByLabelText('项目权限模板'),'test-manager');await fireEvent.click(screen.getByRole('button',{name:'应用权限模板'}));expect(group.getByLabelText('维护测试用例')).toBeChecked();expect(group.getByLabelText('执行测试用例')).toBeChecked();expect(group.getByLabelText('复测缺陷')).toBeChecked();expect(group.getByLabelText('查看项目工时')).not.toBeChecked();confirmation.mockRestore()
 await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));await fireEvent.update(screen.getByLabelText('邀请权限模板'),'technical-manager');await fireEvent.click(screen.getByRole('button',{name:'应用邀请权限模板'}));expect(screen.getByLabelText('邀请权限：查看项目基线')).toBeChecked();expect(mock).toHaveBeenCalledTimes(3)
})

it('prepares an editable cross-center permission template without creating an invitation',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT']));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await screen.findByLabelText('搜索组织成员');await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));await fireEvent.update(screen.getByLabelText('邀请权限模板'),'developer');await fireEvent.click(screen.getByRole('button',{name:'应用邀请权限模板'}));expect(screen.getByLabelText('邀请权限：查看项目')).toBeChecked();expect(screen.getByLabelText('邀请权限：更新工作项')).toBeChecked();expect(screen.getByLabelText('邀请权限：管理项目成员')).not.toBeChecked();expect(mock).toHaveBeenCalledTimes(2);await fireEvent.click(screen.getByLabelText('邀请权限：登记工时'));const confirmation=vi.spyOn(window,'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);await fireEvent.update(screen.getByLabelText('邀请权限模板'),'tester');await fireEvent.click(screen.getByRole('button',{name:'应用邀请权限模板'}));expect(screen.getByLabelText('邀请权限：复测缺陷')).not.toBeChecked();await fireEvent.click(screen.getByRole('button',{name:'应用邀请权限模板'}));expect(screen.getByLabelText('邀请权限：复测缺陷')).toBeChecked();confirmation.mockRestore()
})

it('applies an editable developer permission template without saving automatically',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({issuer:'sso',subject:'alice',permissions:[],revision:0}));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('成员身份签发方'),'sso');await fireEvent.update(screen.getByLabelText('成员账号标识'),'alice');await fireEvent.click(screen.getByRole('button',{name:'查询成员权限'}));await waitFor(()=>expect(screen.getByLabelText('项目权限模板')).toBeEnabled());await fireEvent.update(screen.getByLabelText('项目权限模板'),'developer');await fireEvent.click(screen.getByRole('button',{name:'应用权限模板'}));const group=within(screen.getByRole('group',{name:'权限'}));expect(group.getByLabelText('查看项目')).toBeChecked();expect(group.getByLabelText('更新工作项')).toBeChecked();expect(group.getByLabelText('登记工时')).toBeChecked();expect(group.getByLabelText('管理项目成员')).not.toBeChecked();expect(mock).toHaveBeenCalledTimes(3);await fireEvent.click(group.getByLabelText('登记工时'));expect(group.getByLabelText('登记工时')).not.toBeChecked();const confirmation=vi.spyOn(window,'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);await fireEvent.update(screen.getByLabelText('项目权限模板'),'tester');await fireEvent.click(screen.getByRole('button',{name:'应用权限模板'}));expect(group.getByLabelText('复测缺陷')).not.toBeChecked();await fireEvent.click(screen.getByRole('button',{name:'应用权限模板'}));expect(group.getByLabelText('复测缺陷')).toBeChecked();confirmation.mockRestore();const permissions=['VIEW','CREATE_WORK_ITEM','UPDATE_WORK_ITEM','VERIFY_DEFECT','MANAGE_TEST_CASES','EXECUTE_TESTS','LOG_TIME'];mock.mockResolvedValueOnce(ok({issuer:'sso',subject:'alice',permissions,revision:1}));await fireEvent.click(screen.getByRole('button',{name:'保存成员权限'}));await screen.findByText('成员权限已保存');expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({issuer:'sso',subject:'alice',permissions,expectedRevision:0})
})

it('shows a reusable invitation identity for the selected home organization',async()=>{
 const token='a'.repeat(43),subject='123e4567-e89b-42d3-a456-426614174000';sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject}));
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{id:{value:'home'},name:'研发中心'}],incomplete:false})));
 render(ProjectWorkspace,{props:{accessToken:token,active:true,discoverTenants:true}});await screen.findByRole('option',{name:'研发中心'});await fireEvent.update(screen.getByLabelText('选择所属组织'),'home');await fireEvent.click(screen.getByText('我的邀请信息',{selector:'summary'}));
 expect(JSON.parse((screen.getByLabelText('我的邀请信息') as HTMLTextAreaElement).value)).toEqual({issuer:'https://devflow.local.invalid',subject,homeTenant:'home'});sessionStorage.clear();
})

it('fills an invitation from information shared by the invitee',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])));
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await screen.findByLabelText('搜索组织成员');await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));
 await fireEvent.update(screen.getByLabelText('粘贴受邀人信息'),JSON.stringify({issuer:'sso',subject:'alice',homeTenant:'other'}));await fireEvent.click(screen.getByRole('button',{name:'填充受邀人'}));
 expect(screen.getByLabelText('受邀人身份签发方')).toHaveValue('sso');expect(screen.getByLabelText('受邀人账号标识')).toHaveValue('alice');expect(screen.getByLabelText('受邀人所属租户')).toHaveValue('other')
})

it('shows a local login name and keeps its internal identity for authorization',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[{issuer:'https://devflow.local.invalid',subject:'local-id',displayName:'developer'}],incomplete:false}));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('搜索组织成员'),'developer');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成员 developer'}));expect(screen.getByLabelText('成员账号标识')).toHaveValue('local-id')
})

it('lets a project administrator search tenant members and use a selected account',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[{issuer:'company-sso',subject:'alice'}],incomplete:false})).mockResolvedValueOnce(ok({issuer:'company-sso',subject:'alice',permissions:[],revision:0}));vi.stubGlobal('fetch',mock)
  render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('搜索组织成员'),'ali');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成员 alice（company-sso）'}));expect(screen.getByLabelText('成员账号标识')).toHaveValue('alice');expect(screen.getByLabelText('成员身份签发方')).toHaveValue('company-sso');await fireEvent.click(screen.getByRole('button',{name:'查询成员权限'}));await waitFor(()=>expect(mock.mock.calls[3]?.[0]).toContain('/members/permissions/query'))
})
it('hides member candidates and the management panel when search access is revoked',async()=>{
  const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce({ok:false,status:403}));render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('搜索组织成员'),'ali');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(screen.queryByLabelText('搜索组织成员')).not.toBeInTheDocument()
})
it('shows paged local project grants and reloads a selected member before editing',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[{issuer:'sso',subject:'alice',permissions:['VIEW'],revision:1,active:true}],nextCursor:{issuer:'sso',subject:'alice'}})).mockResolvedValueOnce(ok({items:[{issuer:'sso',subject:'bob',permissions:['VIEW','LOG_TIME'],revision:2,active:false}],nextCursor:null})).mockResolvedValueOnce(ok({issuer:'sso',subject:'bob',permissions:['VIEW','LOG_TIME'],revision:2}));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'查看本组织授权'}));expect(await screen.findByText('alice（sso）')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多授权成员'}));expect(await screen.findByText('bob（sso）')).toBeVisible();expect(screen.getByText('组织成员已停用')).toBeVisible();expect(String(mock.mock.calls[3]?.[0])).toContain('afterSubject=alice');await fireEvent.click(screen.getByRole('button',{name:'管理权限 bob（sso）'}));await waitFor(()=>expect(mock.mock.calls[4]?.[0]).toContain('/members/permissions/query'));expect(screen.getByLabelText('成员账号标识')).toHaveValue('bob')
})
it('removes loaded local grants if access is revoked on a later page',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[{issuer:'sso',subject:'private-member',permissions:['VIEW'],revision:1,active:true}],nextCursor:{issuer:'sso',subject:'private-member'}})).mockResolvedValueOnce({ok:false,status:403}));render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'查看本组织授权'}));await screen.findByText('private-member（sso）');await fireEvent.click(screen.getByRole('button',{name:'加载更多授权成员'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(screen.queryByText('private-member（sso）')).not.toBeInTheDocument()
})
it('paginates sent invitations and clears them if access is revoked',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const invite={id:'i1',project:{tenantId:{value:'t'},localId:'p'},homeTenant:{value:'home'},targetIssuer:'sso',targetSubject:'visitor',permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[invite],nextCursor:{createdAt:'2026-11-22T01:02:03.123456',id:'i1'}})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await screen.findByLabelText('搜索组织成员');await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));await fireEvent.click(screen.getByRole('button',{name:'查看已发邀请'}));expect(await screen.findByText(/visitor（sso）/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多已发邀请'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(screen.queryByText(/visitor（sso）/)).not.toBeInTheDocument();expect(String(mock.mock.calls[3]?.[0])).toContain('beforeId=i1')
})
it('removes sent invitation details if permission is revoked during a revoke operation',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const invite={id:'i1',project:{tenantId:{value:'t'},localId:'p'},homeTenant:{value:'home'},targetIssuer:'sso',targetSubject:'visitor',permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[invite],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}));render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await screen.findByLabelText('搜索组织成员');await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));await fireEvent.click(screen.getByRole('button',{name:'查看已发邀请'}));await screen.findByText(/visitor（sso）/);await fireEvent.click(screen.getByRole('button',{name:'撤销邀请'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(screen.queryByText(/visitor（sso）/)).not.toBeInTheDocument()
})

it('checks current permissions before selecting a project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(ok({ items: [{ project: { localId: 'p' }, name: '只读项目' }], nextCursor: null })).mockResolvedValueOnce(ok(['VIEW']))
  vi.stubGlobal('fetch', fetchMock)
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 只读项目' }))
  await waitFor(() => expect(view.emitted('select')).toEqual([[{ tenant: 't', project: 'p', name: '只读项目', permissions: ['VIEW'] }]]))
  expect(fetchMock.mock.calls[1]?.[0]).toBe('/api/v1/tenants/t/projects/p/my-permissions')
  expect(screen.queryByText('成员权限 · 只读项目')).not.toBeInTheDocument()
})

it('does not enter a project when access is revoked after listing', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })).mockResolvedValueOnce({ ok: false, status: 403 }))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('无权')
  expect(view.emitted('select')).toBeUndefined()
  expect(screen.queryByRole('button', { name: '选择 项目' })).not.toBeInTheDocument()
})

it('ignores a delayed project permission response from a previous identity', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  let finish!: (value: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ items: [{ project: { localId: 'p' }, name: '旧项目' }], nextCursor: null })).mockReturnValueOnce(pending))
  const view = render(ProjectWorkspace, { props: { accessToken: 'old' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 旧项目' }))
  await view.rerender({ accessToken: 'new' })
  expect(screen.getByLabelText('项目目录租户标识')).toBeEnabled()
  finish(ok(['VIEW', 'MANAGE_PROJECT']))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(view.emitted('select')).toBeUndefined()
  expect(screen.queryByText('旧项目')).not.toBeInTheDocument()
})

it('checks for a new unsaved draft again before committing a delayed project switch', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  let finish!: (value: unknown) => void
  let canSwitch = true
  const pending = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ items: [{ project: { localId: 'p' }, name: '项目' }], nextCursor: null })).mockReturnValueOnce(pending))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token', allowSelection: () => canSwitch } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目' }))
  canSwitch = false
  finish(ok(['VIEW']))
  expect(await screen.findByRole('alert')).toHaveTextContent('尚有未保存内容')
  expect(view.emitted('select')).toBeUndefined()
})

it('checks permissions before entering a newly created project', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const project = { project: { localId: 'new' }, name: '新项目' }
  const mock = vi.fn().mockResolvedValueOnce(ok(project)).mockResolvedValueOnce(ok(['VIEW', 'MANAGE_PROJECT'])).mockResolvedValueOnce(ok({ items: [project], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByText('创建项目', { selector: 'summary' }))
  await fireEvent.update(screen.getByLabelText('新项目标识'), 'new')
  await fireEvent.update(screen.getByLabelText('新项目名称'), '新项目')
  await fireEvent.click(screen.getByRole('button', { name: '创建项目' }))
  await waitFor(() => expect(view.emitted('select')).toEqual([[{ tenant: 't', project: 'new', name: '新项目', permissions: ['VIEW', 'MANAGE_PROJECT'] }]]))
  expect(mock.mock.calls[1]?.[0]).toContain('/projects/new/my-permissions')
})

it('loads more authorized projects without losing previous pages', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const mock = vi.fn().mockResolvedValueOnce(ok({ items: [{ project: { localId: 'a' }, name: '项目一' }], nextCursor: 'a' }))
    .mockResolvedValueOnce(ok({ items: [{ project: { localId: 'b' }, name: '项目二' }], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 't')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  expect(await screen.findByText('项目一')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '加载更多项目' }))
  expect(await screen.findByText('项目二')).toBeVisible()
  expect(screen.getByText('项目一')).toBeVisible()
  expect(mock.mock.calls[1]?.[0]).toContain('/projects/page?limit=100&after=a')
  expect(screen.queryByRole('button', { name: '加载更多项目' })).not.toBeInTheDocument()
})

it('loads additional received invitations using the full project cursor', async () => {
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  const invitation = (owner: string, project: string) => ({ id: 'same-id', project: { tenantId: { value: owner }, localId: project }, homeTenant: { value: 'home' }, permissions: ['VIEW'], status: 'PENDING', expiresAt: '2099-01-01T00:00:00Z' })
  const mock = vi.fn().mockResolvedValueOnce(ok({ items: [invitation('owner', 'p1')], nextCursor: { ownerTenant: 'owner', projectId: 'p1', id: 'same-id' } }))
    .mockResolvedValueOnce(ok({ items: [invitation('owner', 'p2')], nextCursor: null }))
  vi.stubGlobal('fetch', mock)
  render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'home')
  await fireEvent.click(screen.getByRole('button', { name: '查看收到的邀请' }))
  expect(await screen.findByText('p1')).toBeVisible()
  await fireEvent.click(screen.getByRole('button', { name: '加载更多邀请' }))
  expect(await screen.findByText('p2')).toBeVisible()
  expect(screen.getByText('p1')).toBeVisible()
  expect(mock.mock.calls[1]?.[0]).toContain('afterTenant=owner&afterProject=p1&afterId=same-id')
})

it('ignores a late invitation acceptance after the identity changes', async () => {
  const invitation = { id: 'invite', project: { tenantId: { value: 'owner' }, localId: 'p' }, homeTenant: { value: 'home' }, permissions: ['VIEW'], status: 'PENDING', expiresAt: '2099-01-01T00:00:00Z' }
  const ok = (result: unknown) => ({ ok: true, json: async () => ({ success: true, result }) })
  let finish!: (value: unknown) => void
  const pending = new Promise(resolve => { finish = resolve })
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(ok({ items: [invitation], nextCursor: null })).mockReturnValueOnce(pending))
  const view = render(ProjectWorkspace, { props: { accessToken: 'old' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'home')
  await fireEvent.click(screen.getByRole('button', { name: '查看收到的邀请' }))
  await fireEvent.click(await screen.findByRole('button', { name: '接受邀请' }))
  await view.rerender({ accessToken: 'new' })
  expect(screen.getByLabelText('项目目录租户标识')).toBeEnabled()
  finish(ok({ ...invitation, status: 'ACCEPTED' }))
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(screen.queryByText('邀请已接受，可以进入项目。')).not.toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '进入受邀项目' })).not.toBeInTheDocument()
})

function stubFetch(mock: (...args: any[]) => any, guest = false): void {
  vi.stubGlobal('fetch', vi.fn((...args: any[]) => {
    if (String(args[0]).endsWith('/my-permissions')) return Promise.resolve({ ok: true, json: async () => ({ success: true, result: guest ? ['VIEW'] : ['VIEW', 'MANAGE_PROJECT', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM', 'EDIT_REQUIREMENT', 'LOG_TIME'] }) })
    const result = mock(...args)
    if (!String(args[0]).includes('/projects/page?') && !String(args[0]).includes('/invitations/page?') && !String(args[0]).includes('/invitations/managed-page?')) return result
    return Promise.resolve(result).then(async (response: any) => {
      if (!response?.ok) return response
      const payload = await response.json()
      return { ...response, json: async () => Array.isArray(payload.result) ? { ...payload, result: { items: payload.result, nextCursor: null } } : payload }
    })
  }))
}

it('loads organizations from the verified user context and lists projects without asking for tenant ids', async () => {
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  const mock = vi.fn().mockResolvedValueOnce(respond({items:[{id:{value:'rd'},name:'研发中心'}],incomplete:false})).mockResolvedValueOnce(respond([{project:{localId:'p'},name:'交付项目'}]))
  stubFetch(mock)
  render(ProjectWorkspace,{props:{accessToken:'token',discoverTenants:true}})
  await fireEvent.click(screen.getByRole('button',{name:'加载所属组织'}))
  expect(await screen.findByText('研发中心')).toBeVisible()
  expect(screen.queryByLabelText('项目目录租户标识')).not.toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  expect(await screen.findByText('交付项目')).toBeVisible()
  expect(mock.mock.calls[1]![0]).toContain('/tenants/rd/projects')
})
it('ignores a delayed organization response after the login identity changes', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve })
  stubFetch(vi.fn().mockReturnValueOnce(delayed))
  const view = render(ProjectWorkspace,{props:{accessToken:'old',discoverTenants:true}})
  await fireEvent.click(screen.getByRole('button',{name:'加载所属组织'}))
  await view.rerender({accessToken:'new'})
  finish({ok:true,json:async()=>({success:true,result:{items:[{id:{value:'old'},name:'旧账号组织'}],incomplete:false}})})
  await new Promise(resolve => setTimeout(resolve,0))
  expect(screen.queryByText('旧账号组织')).not.toBeInTheDocument()
  expect(screen.getByRole('button',{name:'加载所属组织'})).toBeEnabled()
})
it('does not show a previous users delayed project list after the login changes', async () => {
  let finish!: (value: unknown) => void
  const delayed = new Promise(resolve => { finish = resolve }); stubFetch(vi.fn().mockReturnValueOnce(delayed))
  const view = render(ProjectWorkspace,{props:{accessToken:'old'}})
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t')
  await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}))
  await view.rerender({accessToken:'new'})
  expect(screen.getByLabelText('项目目录租户标识')).toBeEnabled()
  finish({ok:true,json:async()=>({success:true,result:[{project:{localId:'secret'},name:'旧账号项目'}]})})
  await new Promise(resolve => setTimeout(resolve,0))
  expect(screen.queryByText('旧账号项目')).not.toBeInTheDocument()
})
it('distinguishes organizations that have the same display name', async () => {
  stubFetch(vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:[{id:{value:'a'},name:'研发中心'},{id:{value:'b'},name:'研发中心'}],incomplete:false}})}))
  render(ProjectWorkspace,{props:{accessToken:'token',discoverTenants:true}})
  await fireEvent.click(screen.getByRole('button',{name:'加载所属组织'}))
  expect(await screen.findByRole('option',{name:'研发中心（a）'})).toBeInTheDocument()
  expect(screen.getByRole('option',{name:'研发中心（b）'})).toBeInTheDocument()
})

it('accepts an invitation in the home tenant and enters only the invited project', async () => {
  const invitation = { id: 'invite-1', project: { tenantId: { value: 'owner' }, localId: 'p1' }, homeTenant: { value: 'home' }, permissions: ['VIEW'], status: 'PENDING', expiresAt: '2099-01-01T00:00:00Z' }
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([invitation])).mockResolvedValueOnce(respond({ ...invitation, status: 'ACCEPTED' })).mockResolvedValueOnce(respond({project:invitation.project,name:'跨中心交付项目'}))
  stubFetch( fetchMock, true)
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'home')
  await fireEvent.click(screen.getByRole('button', { name: '查看收到的邀请' }))
  await fireEvent.click(await screen.findByRole('button', { name: '接受邀请' }))
  await fireEvent.click(await screen.findByRole('button', { name: '进入受邀项目' }))
  await waitFor(() => expect((view.emitted('select') as unknown as Array<[unknown]>)[0]?.[0]).toEqual({ tenant: 'owner', project: 'p1', name: '跨中心交付项目', permissions: ['VIEW'] }))
  expect(fetchMock.mock.calls[1]?.[0]).toContain('/tenants/home/invitations/owner/p1/invite-1/accept')
  expect(screen.queryByText('成员权限 · p1')).not.toBeInTheDocument()
})
it('does not enter an invited project when access disappears while loading its name',async()=>{
 const invite={id:'i',project:{tenantId:{value:'owner'},localId:'p'},homeTenant:{value:'home'},permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const mock=vi.fn().mockResolvedValueOnce(respond([invite])).mockResolvedValueOnce({ok:false,status:403});stubFetch(mock,true);const view=render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'home');await fireEvent.click(screen.getByRole('button',{name:'查看收到的邀请'}));await fireEvent.click(await screen.findByRole('button',{name:'进入受邀项目'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(view.emitted('select')).toBeUndefined();expect(screen.queryByRole('button',{name:'进入受邀项目'})).not.toBeInTheDocument();expect(String(mock.mock.calls[1]?.[0])).toContain('/projects/p/summary')
})
it('ignores an invited project name returned after the identity changes',async()=>{
 const invite={id:'i',project:{tenantId:{value:'owner'},localId:'p'},homeTenant:{value:'home'},permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(response:unknown)=>void;const mock=vi.fn().mockResolvedValueOnce(respond([invite])).mockReturnValueOnce(new Promise(resolve=>{finish=resolve}));stubFetch(mock,true);const view=render(ProjectWorkspace,{props:{accessToken:'old'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'home');await fireEvent.click(screen.getByRole('button',{name:'查看收到的邀请'}));await fireEvent.click(await screen.findByRole('button',{name:'进入受邀项目'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(2));await view.rerender({accessToken:'new'});finish(respond({project:invite.project,name:'保密项目'}));await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('select')).toBeUndefined();expect(screen.queryByText('保密项目')).not.toBeInTheDocument()
})
it('uses refreshed project permissions when entering an invited project',async()=>{
 const invite={id:'i',project:{tenantId:{value:'owner'},localId:'p'},homeTenant:{value:'home'},permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[invite],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({project:invite.project,name:'协作项目'})).mockResolvedValueOnce(ok(['VIEW']));vi.stubGlobal('fetch',fetcher);const view=render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'home');await fireEvent.click(screen.getByRole('button',{name:'查看收到的邀请'}));await fireEvent.click(await screen.findByRole('button',{name:'进入受邀项目'}));await waitFor(()=>expect(view.emitted('select')).toEqual([[{tenant:'owner',project:'p',name:'协作项目',permissions:['VIEW']}]]));expect(screen.queryByText('成员权限 · 协作项目')).not.toBeInTheDocument()
})

it('creates an invitation with explicit permissions and a fixed request id on retry', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn().mockResolvedValueOnce(respond([{ project: { localId: 'p1' }, name: '项目一' }]))
    .mockRejectedValueOnce(new Error('网络中断')).mockResolvedValueOnce(respond({ id: 'created' })).mockResolvedValueOnce(respond([]))
  stubFetch( fetchMock)
  render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'owner')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目一' }))
  await fireEvent.update(await screen.findByLabelText('受邀人身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('受邀人账号标识'), 'carol')
  await fireEvent.update(screen.getByLabelText('受邀人所属租户'), 'home')
  await fireEvent.update(screen.getByLabelText('邀请有效期至'), '2099-01-01T12:00')
  await fireEvent.click(screen.getByRole('button', { name: '创建邀请' }))
  await screen.findByRole('button', { name: '重试创建邀请' })
  await fireEvent.click(screen.getByRole('button', { name: '重试创建邀请' }))
  await waitFor(() => expect(screen.getByText('邀请已创建，请将项目入口告知受邀人。')).toBeVisible())
  expect(fetchMock.mock.calls[1]?.[1].body).toEqual(fetchMock.mock.calls[2]?.[1].body)
  expect(JSON.parse(fetchMock.mock.calls[1]?.[1].body as string)).toMatchObject({ homeTenant: 'home', subject: 'carol', permissions: ['VIEW'] })
})
it('recovers an uncertain invitation after reload and retries its exact request',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`,respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})}),project={project:{localId:'p'},name:'项目'}
 const mock=vi.fn().mockResolvedValueOnce(respond([project])).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(respond([project])).mockResolvedValueOnce(respond({id:'created'})).mockResolvedValueOnce(respond([]));stubFetch(mock)
 const first=render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('受邀人身份签发方'),'issuer');await fireEvent.update(screen.getByLabelText('受邀人账号标识'),'guest');await fireEvent.update(screen.getByLabelText('受邀人所属租户'),'home');await fireEvent.update(screen.getByLabelText('邀请有效期至'),'2099-01-01T12:00');await fireEvent.click(screen.getByRole('button',{name:'创建邀请'}));await screen.findByRole('button',{name:'重试创建邀请'});const original=mock.mock.calls[1]![1].body;first.unmount()
 render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));expect(await screen.findByRole('button',{name:'重试创建邀请'})).toBeVisible();expect(screen.getByLabelText('受邀人账号标识')).toHaveValue('guest');await fireEvent.click(screen.getByRole('button',{name:'重试创建邀请'}));await waitFor(()=>expect(screen.getByText('邀请已创建，请将项目入口告知受邀人。')).toBeVisible());expect(mock.mock.calls[3]![1].body).toEqual(original);sessionStorage.clear()
})
it('lets the administrator stop an uncertain retry without changing server data',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`,key=`devflow:pending-invite:${JSON.stringify(['issuer','manager','owner','p'])}`,respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});sessionStorage.setItem(key,JSON.stringify({id:'request-1',issuer:'sso',subject:'guest',homeTenant:'home',permissions:['VIEW'],expiresAt:'2099-01-01T00:00:00Z'}));const mock=vi.fn().mockResolvedValueOnce(respond([{project:{localId:'p'},name:'项目'}]));stubFetch(mock);const confirmation=vi.spyOn(window,'confirm').mockReturnValue(true);render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'放弃本地重试'}));expect(confirmation).toHaveBeenCalled();expect(sessionStorage.getItem(key)).toBeNull();expect(screen.getByRole('button',{name:'创建邀请'})).toBeVisible();expect(mock).toHaveBeenCalledTimes(1);confirmation.mockRestore();sessionStorage.clear()
})
it('does not restore an invitation from a different authenticated identity',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'other'}))}.x`,key=`devflow:pending-invite:${JSON.stringify(['issuer','manager','owner','p'])}`,respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});sessionStorage.setItem(key,JSON.stringify({id:'request-1',issuer:'sso',subject:'保密账号',homeTenant:'home',permissions:['VIEW'],expiresAt:'2099-01-01T00:00:00Z'}));stubFetch(vi.fn().mockResolvedValueOnce(respond([{project:{localId:'p'},name:'项目'}])));render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await screen.findByLabelText('受邀人账号标识');expect(screen.getByLabelText('受邀人账号标识')).toHaveValue('');expect(screen.queryByRole('button',{name:'重试创建邀请'})).not.toBeInTheDocument();sessionStorage.clear()
})
it('does not reveal a saved invitation if the manager has lost project access',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`,key=`devflow:pending-invite:${JSON.stringify(['issuer','manager','owner','p'])}`,respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});sessionStorage.setItem(key,JSON.stringify({id:'request-1',issuer:'sso',subject:'保密账号',homeTenant:'home',permissions:['VIEW'],expiresAt:'2099-01-01T00:00:00Z'}));vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(respond({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403}));render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));expect(await screen.findByRole('alert')).toHaveTextContent('无权');expect(screen.queryByDisplayValue('保密账号')).not.toBeInTheDocument();expect(screen.queryByRole('button',{name:'重试创建邀请'})).not.toBeInTheDocument();sessionStorage.clear()
})
it('keeps the retry context if a successful invitation cannot be removed from browser storage',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'manager'}))}.x`,key=`devflow:pending-invite:${JSON.stringify(['issuer','manager','owner','p'])}`,respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});sessionStorage.setItem(key,JSON.stringify({id:'request-1',issuer:'sso',subject:'guest',homeTenant:'home',permissions:['VIEW'],expiresAt:'2099-01-01T00:00:00Z'}));stubFetch(vi.fn().mockResolvedValueOnce(respond([{project:{localId:'p'},name:'项目'}])).mockResolvedValueOnce(respond({id:'request-1'})));const remove=vi.spyOn(Storage.prototype,'removeItem').mockImplementation(()=>{throw new Error('blocked')});render(ProjectWorkspace,{props:{accessToken:token}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'owner');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'重试创建邀请'}));expect(await screen.findByText(/邀请已创建，但本地重试信息无法清除/)).toBeVisible();expect(screen.getByRole('button',{name:'放弃本地重试'})).toBeVisible();remove.mockRestore();sessionStorage.clear()
})

it('lists only returned projects and emits the selected project', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  stubFetch( vi.fn().mockResolvedValue(respond([{ project: { tenantId: { value: 'a' }, localId: 'p1' }, name: '交付项目' }])))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 交付项目' }))
  await waitFor(() => expect(view.emitted('select')).toBeTruthy())
  const selections = view.emitted('select') as unknown as Array<[unknown]> | undefined
  expect(selections?.[0]?.[0]).toEqual({ tenant: 'a', project: 'p1', name: '交付项目', permissions: ['VIEW', 'MANAGE_PROJECT', 'CREATE_WORK_ITEM', 'UPDATE_WORK_ITEM', 'EDIT_REQUIREMENT', 'LOG_TIME'] })
})

it('loads the member version before saving permissions', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  const fetchMock = vi.fn()
    .mockResolvedValueOnce(respond([{ project: { tenantId: { value: 'a' }, localId: 'p1' }, name: '项目一' }]))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW'], revision: 3 }))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW', 'CREATE_WORK_ITEM'], revision: 4 }))
  stubFetch( fetchMock)
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目一' }))
  await fireEvent.update(await screen.findByLabelText('成员身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('成员账号标识'), 'bob')
  expect(screen.getByRole('button', { name: '保存成员权限' })).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '查询成员权限' }))
  await fireEvent.click(await screen.findByRole('checkbox', { name: /^创建工作项$/ }))
  await fireEvent.click(screen.getByRole('button', { name: '保存成员权限' }))
  await waitFor(() => expect(screen.getByText('成员权限已保存')).toBeVisible())
  expect(JSON.parse(fetchMock.mock.calls[2]?.[1].body as string)).toMatchObject({ expectedRevision: 3, issuer: 'issuer', subject: 'bob' })
  expect(view.emitted('permissions-changed')).toEqual([[{ tenant: 'a', project: 'p1' }]])
})
it('distinguishes identity issuers in authorization and invitation history',async()=>{
 const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});const invite={id:'i',project:{tenantId:{value:'a'},localId:'p'},homeTenant:{value:'b'},targetIssuer:'issuer-b',targetSubject:'same',permissions:['VIEW'],status:'ACCEPTED',expiresAt:'2099-01-01T00:00:00Z'};stubFetch(vi.fn().mockResolvedValueOnce(respond([{project:{localId:'p'},name:'项目'}])).mockResolvedValueOnce(respond([{actorIssuer:'issuer-a',actorSubject:'same',targetIssuer:'issuer-b',targetSubject:'same',previousPermissions:[],permissions:['VIEW'],occurredAt:'2026-11-20T00:00:00Z'}])).mockResolvedValueOnce(respond([invite])).mockResolvedValueOnce(respond([{actorIssuer:'issuer-c',actorSubject:'same',type:'CREATED',occurredAt:'2026-11-20T00:00:00Z'}])));render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'a');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.click(await screen.findByRole('button',{name:'查看授权记录'}));expect(await screen.findByText(/issuer-a.*issuer-b/)).toBeVisible();await fireEvent.click(screen.getByText('跨中心邀请',{selector:'summary'}));await fireEvent.click(screen.getByRole('button',{name:'查看已发邀请'}));await fireEvent.click(await screen.findByRole('button',{name:'查看邀请记录'}));expect(await screen.findByText(/issuer-c/)).toBeVisible()
})

it('discards delayed member permissions and releases the new session after an identity switch', async () => {
  const respond = (result: unknown) => ({ok:true,json:async()=>({success:true,result})})
  let finish!: (value:unknown)=>void
  const delayed = new Promise(resolve=>{finish=resolve})
  stubFetch(vi.fn().mockResolvedValueOnce(respond([{project:{localId:'old'},name:'旧项目'}])).mockReturnValueOnce(delayed).mockResolvedValueOnce(respond([{project:{localId:'new'},name:'新项目'}])))
  const view=render(ProjectWorkspace,{props:{accessToken:'old'}})
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'a');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 旧项目'}))
  await fireEvent.update(await screen.findByLabelText('成员身份签发方'),'old-issuer');await fireEvent.update(screen.getByLabelText('成员账号标识'),'old-user');await fireEvent.click(screen.getByRole('button',{name:'查询成员权限'}))
  await view.rerender({accessToken:'new'});expect(screen.getByLabelText('项目目录租户标识')).toBeEnabled()
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'b');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 新项目'}))
  finish(respond({issuer:'old-issuer',subject:'old-user',permissions:['VIEW','MANAGE_PROJECT'],revision:1}));await new Promise(resolve=>setTimeout(resolve,0))
  expect(screen.getByRole('button',{name:'保存成员权限'})).toBeDisabled();expect(screen.getByLabelText('成员身份签发方')).toHaveValue('');expect(screen.getByLabelText('成员账号标识')).toHaveValue('')
})
it('does not enter a project created by the previous identity after its response arrives',async()=>{
 const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const mock=vi.fn().mockReturnValueOnce(delayed);stubFetch(mock);const view=render(ProjectWorkspace,{props:{accessToken:'old'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'a');await fireEvent.click(screen.getByText('创建项目',{selector:'summary'}));await fireEvent.update(screen.getByLabelText('新项目标识'),'old-project');await fireEvent.update(screen.getByLabelText('新项目名称'),'旧项目');await fireEvent.click(screen.getByRole('button',{name:'创建项目'}));await view.rerender({accessToken:'new'});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'b');finish(respond({project:{localId:'old-project'},name:'旧项目'}));await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('select')).toBeUndefined();expect(screen.queryByText('项目已创建')).not.toBeInTheDocument();expect(mock).toHaveBeenCalledTimes(1)
})
it('does not continue a previous identity invitation submission in a new session',async()=>{
 const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const mock=vi.fn().mockResolvedValueOnce(respond([{project:{localId:'p'},name:'项目'}])).mockReturnValueOnce(delayed);stubFetch(mock);const view=render(ProjectWorkspace,{props:{accessToken:'old'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'a');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('受邀人身份签发方'),'issuer');await fireEvent.update(screen.getByLabelText('受邀人账号标识'),'alice');await fireEvent.update(screen.getByLabelText('受邀人所属租户'),'other');await fireEvent.update(screen.getByLabelText('邀请有效期至'),'2099-01-01T12:00');await fireEvent.click(screen.getByRole('button',{name:'创建邀请'}));await view.rerender({accessToken:'new'});finish(respond({id:'invitation'}));await new Promise(resolve=>setTimeout(resolve,0));expect(mock).toHaveBeenCalledTimes(2);expect(screen.queryByText('邀请已创建，请将项目入口告知受邀人。')).not.toBeInTheDocument();expect(screen.getByLabelText('项目目录租户标识')).toBeEnabled()
})
it('does not enter a project after the project selector is unmounted',async()=>{
 const respond=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void;const delayed=new Promise(resolve=>{finish=resolve});const mock=vi.fn().mockReturnValueOnce(delayed);stubFetch(mock);const view=render(ProjectWorkspace,{props:{accessToken:'old'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'a');await fireEvent.click(screen.getByText('创建项目',{selector:'summary'}));await fireEvent.update(screen.getByLabelText('新项目标识'),'p');await fireEvent.update(screen.getByLabelText('新项目名称'),'项目');await fireEvent.click(screen.getByRole('button',{name:'创建项目'}));view.unmount();finish(respond({project:{localId:'p'},name:'项目'}));await new Promise(resolve=>setTimeout(resolve,0));expect(view.emitted('select')).toBeUndefined();expect(mock).toHaveBeenCalledTimes(1)
})

it('does not change the selected project when another form cannot switch safely', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  stubFetch( vi.fn().mockResolvedValue(respond([{ project: { localId: 'p2' }, name: '项目二' }])))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token', allowSelection: () => false } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目二' }))
  expect(view.emitted('select')).toBeUndefined()
  expect(screen.getByRole('alert')).toHaveTextContent('尚有未保存内容')
  expect(screen.queryByText('成员权限 · 项目二')).not.toBeInTheDocument()
})

it('protects unsaved member permission edits from an accidental context change', async () => {
  const respond = (result: unknown) => ({ ok: true, status: 200, json: async () => ({ success: true, result }) })
  stubFetch( vi.fn().mockResolvedValueOnce(respond([{ project: { localId: 'p1' }, name: '项目一' }, { project: { localId: 'p2' }, name: '项目二' }]))
    .mockResolvedValueOnce(respond({ issuer: 'issuer', subject: 'bob', permissions: ['VIEW'], revision: 1 })))
  const view = render(ProjectWorkspace, { props: { accessToken: 'token' } })
  await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
  await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
  await fireEvent.click(await screen.findByRole('button', { name: '选择 项目一' }))
  await fireEvent.update(await screen.findByLabelText('成员身份签发方'), 'issuer')
  await fireEvent.update(screen.getByLabelText('成员账号标识'), 'bob')
  await fireEvent.click(screen.getByRole('button', { name: '查询成员权限' }))
  await fireEvent.click(await screen.findByRole('checkbox', { name: /^创建工作项$/ }))
  expect(screen.getByLabelText('成员账号标识')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button', { name: '选择 项目二' }))
  expect((view.emitted('select') as unknown[]).length).toBe(1)
  expect(screen.getByRole('alert')).toHaveTextContent('权限尚未保存')
  await fireEvent.click(screen.getByRole('button', { name: '撤销未保存的更改' }))
  expect(screen.getByLabelText('成员账号标识')).not.toBeDisabled()
})

it('continues searching local tenant members for project access',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const first={issuer:'local',subject:'a',displayName:'小王'},later={issuer:'local',subject:'b',displayName:'小李'}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{localId:'p'},name:'项目'}],nextCursor:null})).mockResolvedValueOnce(ok(['VIEW','MANAGE_PROJECT'])).mockResolvedValueOnce(ok({items:[first],incomplete:true})).mockResolvedValueOnce(ok({items:[first,later],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(ProjectWorkspace,{props:{accessToken:'token'}});await fireEvent.update(screen.getByLabelText('项目目录租户标识'),'t');await fireEvent.click(screen.getByRole('button',{name:'查看我的项目'}));await fireEvent.click(await screen.findByRole('button',{name:'选择 项目'}));await fireEvent.update(await screen.findByLabelText('搜索组织成员'),'小');await fireEvent.click(screen.getByRole('button',{name:'搜索成员'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地成员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成员 小李'}));expect(screen.getByLabelText('成员账号标识')).toHaveValue('b');expect(String(mock.mock.calls[3]?.[0])).toContain('/member-candidates/local?')
})
