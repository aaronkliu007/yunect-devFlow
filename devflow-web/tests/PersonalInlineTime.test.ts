import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalInlineTime from '../src/components/PersonalInlineTime.vue'

const props={accessToken:'token',project:{tenant:'t',project:'p',name:'项目'},workItemId:'item',registrationDate:'2026-12-10'}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())

it('opens the existing time form after checking current project permission and work item',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):ok({id:{value:'item'},title:'接口联调',type:'TASK'})))
 render(PersonalInlineTime,{props,global:{stubs:{TimeEntryPanel:{props:['title','initialRegistrationDate'],template:'<div>登记 {{title}} {{initialRegistrationDate}}</div>'}}}})
 expect(await screen.findByText('登记 接口联调 2026-12-10')).toBeVisible()
})

it('does not expose the work item when time permission has been revoked',async()=>{
 const fetcher=vi.fn(async()=>ok(['VIEW']));vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalInlineTime,{props});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(fetcher).toHaveBeenCalledTimes(1)
})

it('registers work time and notifies the personal list to refresh',async()=>{
 const fetcher=vi.fn(async(url:string,options?:RequestInit)=>{
  if(url.endsWith('/my-permissions'))return ok(['VIEW','LOG_TIME'])
  if(url.includes('/work-items/'))return ok({id:{value:'item'},title:'接口联调',type:'TASK'})
  if(options?.method==='POST'){const body=JSON.parse(String(options.body));return ok({...body,workItemId:{value:'item'},version:1,voided:false})}
  return ok({items:[],nextCursor:null})
 });vi.stubGlobal('fetch',fetcher)
 const view=render(PersonalInlineTime,{props});await screen.findByRole('heading',{name:'工时 · 接口联调'})
 expect(screen.queryByLabelText('工时开始日期')).toBeNull();expect(screen.queryByRole('button',{name:'导出我的工时'})).toBeNull()
 expect(screen.getByRole('button',{name:'关闭'})).toBeEnabled()
 await fireEvent.update(screen.getByLabelText('登记小时'),'2');await fireEvent.click(screen.getByRole('button',{name:'登记工时'}))
 expect(await screen.findByText('工时已登记。')).toBeVisible();expect(view.emitted('saved')).toHaveLength(1)
})

it('lets the user copy an unfinished draft before logging in again',async()=>{
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):ok({id:{value:'item'},title:'接口联调',type:'TASK'})))
 const view=render(PersonalInlineTime,{props,global:{stubs:{TimeEntryPanel:{template:'<button @click="$emit(\'draft-change\',\'工时草稿\');$emit(\'session-expired\')">模拟过期</button>'}}}})
 await fireEvent.click(await screen.findByRole('button',{name:'模拟过期'}));expect(screen.getByLabelText('未保存的工时')).toHaveValue('工时草稿');expect(view.emitted('access-denied')).toBeUndefined()
 await fireEvent.click(screen.getByRole('button',{name:'重新登录'}));expect(view.emitted('access-denied')?.[0]).toEqual([401])
})

it('preserves an unfinished time entry while the same user refreshes their token',async()=>{
 const makeToken=(suffix:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.${suffix}`
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):ok({id:{value:'item'},title:'接口联调',type:'TASK'})))
 const view=render(PersonalInlineTime,{props:{...props,accessToken:makeToken('a')}})
 await screen.findByLabelText('登记小时');await fireEvent.update(screen.getByLabelText('登记小时'),'2');await fireEvent.update(screen.getByLabelText('工作内容'),'完成接口联调')
 await view.rerender({accessToken:makeToken('b')})
 await waitFor(()=>expect(screen.getByLabelText('登记小时')).toHaveValue(2))
 expect(screen.getByLabelText('工作内容')).toHaveValue('完成接口联调')
})

it('hides an existing draft until refreshed permissions are verified',async()=>{
 const makeToken=(suffix:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.${suffix}`
 let finish!:(value:unknown)=>void;let calls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions')){calls++;return calls===1?ok(['VIEW','LOG_TIME']):await new Promise(resolve=>{finish=resolve})}return ok({id:{value:'item'},title:'接口联调',type:'TASK'})}))
 const view=render(PersonalInlineTime,{props:{...props,accessToken:makeToken('a')}});await screen.findByLabelText('登记小时');await fireEvent.update(screen.getByLabelText('登记小时'),'2')
 await view.rerender({accessToken:makeToken('b')});expect(screen.getByLabelText('登记小时')).not.toBeVisible();expect(screen.getByText('正在核对工作项…')).toBeVisible()
 finish(ok(['VIEW']));await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));await waitFor(()=>expect(screen.queryByLabelText('登记小时')).toBeNull())
})

it('preserves the draft if rechecking temporarily fails and the user retries',async()=>{
 const makeToken=(suffix:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.${suffix}`;let calls=0
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>{if(url.endsWith('/my-permissions')){calls++;return calls===2?{ok:false,status:500}:ok(['VIEW','LOG_TIME'])}return ok({id:{value:'item'},title:'接口联调',type:'TASK'})}))
 const view=render(PersonalInlineTime,{props:{...props,accessToken:makeToken('a')}});await screen.findByLabelText('登记小时');await fireEvent.update(screen.getByLabelText('登记小时'),'2')
 await view.rerender({accessToken:makeToken('b')});await screen.findByText('工作项暂不可用，请重试。');expect(screen.getByLabelText('登记小时')).not.toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'重试'}));await waitFor(()=>expect(screen.getByLabelText('登记小时')).toBeVisible());expect(screen.getByLabelText('登记小时')).toHaveValue(2)
})

it('clears the previous person’s entry when the signed-in identity changes',async()=>{
 const makeToken=(sub:string)=>`x.${btoa(JSON.stringify({iss:'issuer',sub}))}.x`
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.endsWith('/my-permissions')?ok(['VIEW','LOG_TIME']):ok({id:{value:'item'},title:'接口联调',type:'TASK'})))
 const view=render(PersonalInlineTime,{props:{...props,accessToken:makeToken('alice')}});await screen.findByLabelText('登记小时');await fireEvent.update(screen.getByLabelText('登记小时'),'2');await fireEvent.update(screen.getByLabelText('工作内容'),'私人草稿')
 await view.rerender({accessToken:makeToken('bob')});await waitFor(()=>expect(screen.getByLabelText('登记小时')).toHaveValue(null));expect(screen.getByLabelText('工作内容')).toHaveValue('')
})
