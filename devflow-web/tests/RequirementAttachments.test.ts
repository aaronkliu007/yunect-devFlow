import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementAttachments from '../src/components/RequirementAttachments.vue'
afterEach(()=>vi.unstubAllGlobals())
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'r',version:1,title:'需求'}}
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('uploads a selected file and refreshes the requirement attachment list',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok('a1')).mockResolvedValueOnce(ok({items:[{id:'a1',filename:'需求.txt',length:5,requirementVersion:1}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(RequirementAttachments,{props})
 const input=await screen.findByLabelText('选择附件');const file=new File(['hello'],'需求.txt',{type:'text/plain'});await waitFor(()=>expect(input).toBeEnabled());await fireEvent.change(input,{target:{files:[file]}});await fireEvent.click(screen.getByRole('button',{name:'上传附件'}))
 expect(await screen.findByText('需求.txt')).toBeVisible();expect(mock.mock.calls[1]![1].body).toBeInstanceOf(FormData);expect((mock.mock.calls[1]![1].body as FormData).get('file')).toBe(file)
})
it('clears project content after access is revoked',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'a1',filename:'保密.txt',length:5,requirementVersion:1}],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(RequirementAttachments,{props});await screen.findByText('保密.txt');await fireEvent.click(screen.getByRole('button',{name:'刷新附件'}));await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(screen.queryByText('保密.txt')).not.toBeInTheDocument()
})
it('retries an uncertain upload with the same request id and file',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce(ok('a1')).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(RequirementAttachments,{props});const input=await screen.findByLabelText('选择附件');await waitFor(()=>expect(input).toBeEnabled());await fireEvent.change(input,{target:{files:[new File(['hello'],'notes.txt',{type:'text/plain'})]}});await fireEvent.click(screen.getByRole('button',{name:'上传附件'}));await fireEvent.click(await screen.findByRole('button',{name:'重试上传'}));await waitFor(()=>expect(mock).toHaveBeenCalledTimes(4));expect((mock.mock.calls[1]![1].body as FormData).get('id')).toBe((mock.mock.calls[2]![1].body as FormData).get('id'))
})
it('confirms removal and refreshes the attachment list',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{id:'a1',filename:'notes.txt',length:5,requirementVersion:1}],nextCursor:null})).mockResolvedValueOnce(ok(true)).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(RequirementAttachments,{props});await fireEvent.click(await screen.findByRole('button',{name:'移除附件 notes.txt'}));await fireEvent.click(screen.getByRole('button',{name:'确认移除附件'}));expect(await screen.findByText('附件已移除。')).toBeVisible();expect(mock.mock.calls[1]![0]).toContain('/a1/delete')
})
