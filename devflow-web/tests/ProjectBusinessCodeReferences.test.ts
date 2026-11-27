import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectBusinessCodeReferences from '../src/components/ProjectBusinessCodeReferences.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
const selection={tenant:'t',project:'p',name:'项目'}
const row=(id:string,type:string,number:number)=>({type,objectId:id,number,title:`标题${id}`,version:2,parentId:type==='DESIGN'?'req':null,parentVersion:type==='DESIGN'?1:null,link:{id:'link-'+id,revision:'a'.repeat(40),commitUrl:'https://git.example/a/-/commit/'+ 'a'.repeat(40),repositoryUrl:'https://git.example/a',createdAt:'2026-11-22T10:00:00'}})
it('lists authorized requirements, cases and design commit links with pagination',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({items:[row('r','REQ',123),row('c','CASE',5)],nextCursor:'next',incomplete:false})).mockResolvedValueOnce(ok({items:[row('d','DESIGN',123456)],nextCursor:null,incomplete:false}));vi.stubGlobal('fetch',fetcher);render(ProjectBusinessCodeReferences,{props:{accessToken:'token',selection,active:true}});await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));expect(await screen.findByText('REQ-00123')).toBeVisible();expect(screen.getByText('CASE-00005')).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'加载更多业务代码关联'}));expect(await screen.findByText('DESIGN-123456')).toBeVisible();expect(String(fetcher.mock.calls[1]![0])).toContain('after=next')
})
it('clears entries if authorization is revoked on pagination',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[row('r','REQ',123)],nextCursor:'next',incomplete:false})).mockResolvedValueOnce({ok:false,status:403}));const view=render(ProjectBusinessCodeReferences,{props:{accessToken:'token',selection,active:true}});await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));await screen.findByText('REQ-00123');await fireEvent.click(screen.getByRole('button',{name:'加载更多业务代码关联'}));await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());expect(screen.queryByText('REQ-00123')).not.toBeInTheDocument()
})

it('opens the authorized business object and preserves its type and version',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[row('d','DESIGN',123)],nextCursor:null,incomplete:false})));const view=render(ProjectBusinessCodeReferences,{props:{accessToken:'token',selection,active:true}});await fireEvent.click(screen.getByRole('button',{name:'查看需求、测试与设计代码关联'}));await fireEvent.click(await screen.findByRole('button',{name:'打开设计成果 标题d'}));expect(view.emitted('open')?.[0]).toEqual([expect.objectContaining({objectId:'d',type:'DESIGN',title:'标题d',version:2,parentId:'req',parentVersion:1})])
})
