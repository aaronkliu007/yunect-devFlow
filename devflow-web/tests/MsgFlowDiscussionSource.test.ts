import { render,screen,waitFor } from '@testing-library/vue'
import { afterEach,expect,it,vi } from 'vitest'
import MsgFlowDiscussionSource from '../src/components/MsgFlowDiscussionSource.vue'

afterEach(()=>vi.unstubAllGlobals())
it('opens the authorized source using the runtime public address without a build-time address',async()=>{
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({conversationId:'room',messageIds:['one'],publicOrigin:'https://chat.example.test'})}))
  render(MsgFlowDiscussionSource,{props:{origin:'',accessToken:'token',tenant:'dev',project:'project',workItemId:'11111111-1111-4111-8111-111111111111'}})
  const link=await screen.findByRole('link',{name:'查看关联讨论'}) as HTMLAnchorElement
  expect(link.href).toContain('https://chat.example.test/#/conversation-source?')
})
it('rejects an invalid runtime address even when a build-time address exists',async()=>{
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({conversationId:'room',messageIds:['one'],publicOrigin:'https://evil.test/path'})}))
  render(MsgFlowDiscussionSource,{props:{origin:'https://msgflow.test',accessToken:'token',tenant:'dev',project:'project',workItemId:'11111111-1111-4111-8111-111111111111'}})
  await screen.findByText('关联讨论暂不可用。');expect(screen.queryByRole('link',{name:'查看关联讨论'})).toBeNull()
})
it('shows a source link only after the DevFlow user may read the work item',async()=>{
  const fetchMock=vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({conversationId:'room',messageIds:['one','two']})})
  vi.stubGlobal('fetch',fetchMock)
  render(MsgFlowDiscussionSource,{props:{origin:'https://msgflow.test',accessToken:'dev-token',tenant:'dev-tenant',project:'project',workItemId:'11111111-1111-4111-8111-111111111111'}})
  const link=await screen.findByRole('link',{name:'查看关联讨论'}) as HTMLAnchorElement
  expect(link.href).toContain('https://msgflow.test/#/conversation-source?')
  expect(link.href).toContain('conversation=room');expect(link.href).toContain('message=one');expect(link.href).not.toContain('dev-token')
  expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining('/msgflow-discussions/'),expect.objectContaining({headers:expect.objectContaining({Authorization:'Bearer dev-token'})}))
})
it('does not expose a source link when DevFlow denies the work item',async()=>{
  vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}))
  render(MsgFlowDiscussionSource,{props:{origin:'https://msgflow.test',accessToken:'token',tenant:'dev',project:'project',workItemId:'11111111-1111-4111-8111-111111111111'}})
  await waitFor(()=>expect(screen.queryByRole('link',{name:'查看关联讨论'})).toBeNull())
})
