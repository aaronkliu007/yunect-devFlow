import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import RequirementLinkExistingCase from '../src/components/RequirementLinkExistingCase.vue'

const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目'},requirement:{id:'r1',version:3}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const item={id:'c1',version:2,title:'验证登录',steps:'输入凭据',expected:'登录成功',requirementId:null,requirementVersion:null}
afterEach(()=>vi.unstubAllGlobals())

it('links an existing unbound case without changing its content',async()=>{
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.includes('/page?'))return ok({items:[item],nextCursor:null})
  if(options?.method==='PUT')return ok({...item,version:3,requirementId:'r1',requirementVersion:3})
  return ok(item)
 });vi.stubGlobal('fetch',fetcher)
 const view=render(RequirementLinkExistingCase,{props})
 await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}))
 expect(await screen.findByText('关联会生成用例新版本，已有测试计划仍使用原版本。')).toBeVisible()
 await fireEvent.click(await screen.findByRole('button',{name:'关联 验证登录'}))
 expect(await screen.findByText('已关联测试用例。')).toBeVisible()
 const request=fetcher.mock.calls.find(([,options])=>options?.method==='PUT')
 expect(JSON.parse(String(request?.[1]?.body))).toEqual({expectedVersion:2,title:item.title,steps:item.steps,expected:item.expected,requirementId:'r1',requirementVersion:3})
 expect(view.emitted('linked')).toHaveLength(1)
})

it('never overwrites an existing requirement when the case changed after search',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/page?')?ok({items:[item],nextCursor:null}):ok({...item,version:3,requirementId:'another',requirementVersion:1}))
 vi.stubGlobal('fetch',fetcher);render(RequirementLinkExistingCase,{props})
 await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}))
 await fireEvent.click(await screen.findByRole('button',{name:'关联 验证登录'}))
 expect(await screen.findByText(/已关联其他需求/)).toBeVisible()
 expect(fetcher.mock.calls).toHaveLength(2)
})

it('shows the public case number in the search results',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({c1:123}):ok({items:[item],nextCursor:null})))
 render(RequirementLinkExistingCase,{props:{...props,publicNumberEnabled:true}});await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}))
 expect(await screen.findByText('CASE-00123')).toBeVisible()
})

it('lets a user inspect case steps and expected result before linking',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[item],nextCursor:null})))
 render(RequirementLinkExistingCase,{props});await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}))
 await fireEvent.click(await screen.findByText('查看用例内容'))
 expect(screen.getByText('输入凭据')).toBeVisible();expect(screen.getByText('登录成功')).toBeVisible()
})

it('requires rechecking a case changed since search',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('/page?')?ok({items:[item],nextCursor:null}):ok({...item,version:3,title:'已修改用例'}))
 vi.stubGlobal('fetch',fetcher);render(RequirementLinkExistingCase,{props})
 await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await fireEvent.click(await screen.findByRole('button',{name:'关联 验证登录'}))
 expect(await screen.findByText('用例已变化，请重新搜索核对。')).toBeVisible();expect(fetcher.mock.calls).toHaveLength(2)
})

it('does not retry a write when its response is lost',async()=>{
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.includes('/page?'))return ok({items:[item],nextCursor:null})
  if(options?.method==='PUT')throw Error('connection lost')
  return ok(item)
 });vi.stubGlobal('fetch',fetcher);render(RequirementLinkExistingCase,{props})
 await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await fireEvent.click(await screen.findByRole('button',{name:'关联 验证登录'}))
 expect(await screen.findByText('关联结果未确认，请重新搜索核对用例。')).toBeVisible()
 expect(screen.queryByRole('button',{name:'关联 验证登录'})).toBeNull()
 expect(fetcher.mock.calls.filter(([,options])=>options?.method==='PUT')).toHaveLength(1)
})

it('clears search results and reports access denial',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/page?')?ok({items:[item],nextCursor:null}):{ok:false,status:403}))
 const view=render(RequirementLinkExistingCase,{props});await fireEvent.click(screen.getByRole('button',{name:'搜索用例'}));await fireEvent.click(await screen.findByRole('button',{name:'关联 验证登录'}))
 expect(view.emitted('access-denied')?.[0]).toEqual([403]);await waitFor(()=>expect(screen.queryByText('验证登录')).toBeNull())
})
