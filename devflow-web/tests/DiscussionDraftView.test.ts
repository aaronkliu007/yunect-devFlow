import { afterEach, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import DiscussionDraftView from '../src/components/DiscussionDraftView.vue'

const id='48ce90ea-6206-46a6-b00a-a2c7356a9046', work='48ce90ea-6206-46a6-b00a-a2c7356a9047'
const props={accessToken:'employee-token',tenant:'tenant',project:'project',draftId:id}
const draft={id,project:{tenantId:{value:'tenant'},localId:'project'},text:'所选消息整理内容',conversationId:'room',messageIds:['m1'],expiresAt:'2026-12-03T00:00:00Z'}
afterEach(()=>{vi.unstubAllGlobals();vi.unstubAllEnvs()})

it('restores an already created work item after a reload without asking to create it again',async()=>{
  vi.stubEnv('VITE_MSGFLOW_ORIGIN','https://messages.example.test')
  const fetchMock=vi.fn(async(url:string)=>url.endsWith('/completion')
    ? {ok:true,status:200,json:async()=>({workItemId:work,conversationId:'room',messageIds:['m1']})}
    : url.endsWith('/summary') ? {ok:true,status:200,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'tenant'},localId:'project'}}})}
    : {ok:true,status:200,json:async()=>draft})
  vi.stubGlobal('fetch',fetchMock);render(DiscussionDraftView,{props})
  expect(await screen.findByText(/工作项已创建/)).toBeVisible()
  expect(screen.queryByRole('button',{name:'创建工作项'})).not.toBeInTheDocument()
  expect(screen.getByRole('link',{name:'关联并返回讨论'})).toHaveAttribute('href',`https://messages.example.test/#/draft-completion?project=project&id=${id}`)
})

it('restores a committed work item after the original draft expires',async()=>{
  vi.stubEnv('VITE_MSGFLOW_ORIGIN','https://messages.example.test')
  const fetchMock=vi.fn(async(url:string)=>url.endsWith('/completion')
    ? {ok:true,status:200,json:async()=>({workItemId:work,conversationId:'room',messageIds:['m1']})}
    : {ok:false,status:404})
  vi.stubGlobal('fetch',fetchMock);render(DiscussionDraftView,{props})
  expect(await screen.findByText(/工作项已创建/)).toBeVisible()
  expect(screen.getByRole('link',{name:'关联并返回讨论'})).toBeVisible()
  expect(fetchMock.mock.calls.some(([url])=>!url.endsWith('/completion'))).toBe(false)
})

it('fails closed if the creation receipt cannot be checked',async()=>{
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/completion')
    ? {ok:false,status:503}
    : url.endsWith('/summary') ? {ok:true,status:200,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'tenant'},localId:'project'}}})}
    : {ok:true,status:200,json:async()=>draft}))
  render(DiscussionDraftView,{props})
  expect(await screen.findByRole('alert')).toHaveTextContent('无法查看草稿')
  expect(screen.queryByRole('button',{name:'创建工作项'})).not.toBeInTheDocument()
})

it('rejects a malformed receipt with repeated source identifiers',async()=>{
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/completion')
    ? {ok:true,status:200,json:async()=>({workItemId:work,conversationId:'room',messageIds:['m1','m1']})}
    : {ok:true,status:200,json:async()=>draft}))
  render(DiscussionDraftView,{props})
  expect(await screen.findByRole('alert')).toHaveTextContent('无法查看草稿')
  expect(screen.queryByText(/工作项已创建/)).not.toBeInTheDocument()
})

it('allows editing and confirms a work item without placing its content in a URL',async()=>{
  vi.stubEnv('VITE_MSGFLOW_ORIGIN','https://messages.example.test')
  const fetchMock=vi.fn(async(_url:string,init?:RequestInit)=>init?.method==='POST'
    ? {ok:true,status:200,json:async()=>({workItemId:work})}
    : _url.endsWith('/completion') ? {ok:false,status:404} : _url.endsWith('/summary') ? {ok:true,status:200,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'tenant'},localId:'project'}}})} : {ok:true,status:200,json:async()=>draft})
  vi.stubGlobal('fetch',fetchMock)
  render(DiscussionDraftView,{props})
  expect(await screen.findByLabelText('工作说明')).toHaveValue('所选消息整理内容')
  expect(screen.getByText('研发项目')).toBeVisible()
  await fireEvent.update(screen.getByLabelText('工作项标题'),'确认接口')
  await fireEvent.update(screen.getByLabelText('工作说明'),'整理后的说明')
  await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
  expect(await screen.findByText(/工作项已创建/)).toBeVisible()
  const call=fetchMock.mock.calls.find(([,init])=>init?.method==='POST')!
  expect(String(call[0])).not.toContain('整理后的说明')
  expect(JSON.parse(String(call[1]?.body))).toEqual({title:'确认接口',type:'TASK',description:'整理后的说明'})
  expect(screen.getByRole('link',{name:'查看工作项'}).getAttribute('href')).toContain(work)
  expect(screen.getByRole('link',{name:'关联并返回讨论'})).toHaveAttribute('href',`https://messages.example.test/#/draft-completion?project=project&id=${id}`)
})

it('retries the exact uncertain confirmation and keeps the fields locked',async()=>{
  const requests: string[]=[]
  const fetchMock=vi.fn(async(_url:string,init?:RequestInit)=>{
    if(init?.method!=='POST')return _url.endsWith('/completion') ? {ok:false,status:404} : _url.endsWith('/summary') ? {ok:true,status:200,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'tenant'},localId:'project'}}})} : {ok:true,status:200,json:async()=>draft}
    requests.push(String(init.body))
    return requests.length===1?{ok:false,status:503}:{ok:true,status:200,json:async()=>({workItemId:work})}
  })
  vi.stubGlobal('fetch',fetchMock);render(DiscussionDraftView,{props})
  await screen.findByLabelText('工作说明');await fireEvent.update(screen.getByLabelText('工作项标题'),'任务')
  await fireEvent.click(screen.getByRole('button',{name:'创建工作项'}))
  await screen.findByText(/尚未确认/)
  expect(screen.getByLabelText('工作项标题')).toBeDisabled()
  await fireEvent.click(screen.getByRole('button',{name:'重试确认'}))
  await waitFor(()=>expect(requests).toHaveLength(2))
  expect(requests[0]).toEqual(requests[1]);expect(await screen.findByText(/工作项已创建/)).toBeVisible()
})

it('does not display a draft after access is denied',async()=>{
  vi.stubGlobal('fetch',vi.fn(async()=>({ok:false,status:403})))
  render(DiscussionDraftView,{props})
  expect(await screen.findByRole('alert')).toHaveTextContent('无法查看草稿')
  expect(screen.queryByLabelText('工作说明')).not.toBeInTheDocument()
})

it('asks before leaving an edited draft and keeps it when cancelled',async()=>{
  vi.stubGlobal('confirm',vi.fn(()=>false))
  vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/completion') ? {ok:false,status:404} : url.endsWith('/summary')
    ? {ok:true,json:async()=>({success:true,result:{name:'研发项目',project:{tenantId:{value:'tenant'},localId:'project'}}})}
    : {ok:true,json:async()=>draft}))
  const view=render(DiscussionDraftView,{props});await screen.findByLabelText('工作说明')
  await fireEvent.update(screen.getByLabelText('工作项标题'),'编辑的标题')
  await fireEvent.click(screen.getByRole('button',{name:'返回工作空间'}))
  expect(window.confirm).toHaveBeenCalled();expect(view.emitted().close).toBeUndefined();expect(screen.getByLabelText('工作项标题')).toHaveValue('编辑的标题')
})
