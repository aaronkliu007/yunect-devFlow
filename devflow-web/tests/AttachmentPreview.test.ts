import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import AttachmentPreview from '../src/components/AttachmentPreview.vue'

afterEach(()=>{vi.restoreAllMocks();vi.unstubAllGlobals()})
const props={accessToken:'secret-token',url:'/api/attachments/a/download',filename:'说明.txt',length:30}
it('fetches with authorization and renders text as text instead of markup',async()=>{
 const mock=vi.fn().mockResolvedValue({ok:true,status:200,blob:async()=>new Blob(['<b>文字</b>'])});vi.stubGlobal('fetch',mock);render(AttachmentPreview,{props});await fireEvent.click(screen.getByRole('button',{name:'预览附件 说明.txt'}));expect(await screen.findByText('<b>文字</b>')).toBeVisible();expect(screen.queryByText('文字',{selector:'b'})).not.toBeInTheDocument();expect(mock.mock.calls[0]![1].headers.Authorization).toBe('Bearer secret-token')
})
it('hides preview and propagates revoked permission',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(AttachmentPreview,{props});await fireEvent.click(screen.getByRole('button',{name:'预览附件 说明.txt'}));await waitFor(()=>expect(view.emitted('access-denied')).toBeTruthy());expect(view.emitted('access-denied')?.[0]).toEqual([403]);expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})
it('ignores a response after the scope changes',async()=>{
 let resolve!:(x:unknown)=>void;vi.stubGlobal('fetch',vi.fn(()=>new Promise(r=>resolve=r)));const view=render(AttachmentPreview,{props});await fireEvent.click(screen.getByRole('button',{name:'预览附件 说明.txt'}));await view.rerender({url:'/api/other/download'});resolve({ok:true,status:200,blob:async()=>new Blob(['旧项目秘密'])});await new Promise(r=>setTimeout(r,0));expect(screen.queryByText('旧项目秘密')).not.toBeInTheDocument()
})
it('closes a preview and ignores late content when leaving the workspace',async()=>{
 let resolve!:(x:unknown)=>void;vi.stubGlobal('fetch',vi.fn(()=>new Promise(r=>resolve=r)));const view=render(AttachmentPreview,{props:{...props,active:true}});await fireEvent.click(screen.getByRole('button',{name:'预览附件 说明.txt'}));expect(screen.getByRole('dialog')).toBeVisible();await view.rerender({active:false});expect(screen.queryByRole('dialog')).not.toBeInTheDocument();resolve({ok:true,status:200,blob:async()=>new Blob(['旧页面内容'])});await new Promise(r=>setTimeout(r,0));expect(screen.queryByText('旧页面内容')).not.toBeInTheDocument()
})
it('does not offer previews for unsupported types or oversized files',()=>{
 const a=render(AttachmentPreview,{props:{...props,filename:'报告.pdf'}});expect(screen.queryByRole('button',{name:/预览附件/})).not.toBeInTheDocument();a.unmount();render(AttachmentPreview,{props:{...props,length:1024*1024+1}});expect(screen.queryByRole('button',{name:/预览附件/})).not.toBeInTheDocument()
})
it('rejects invalid image bytes before creating an image URL',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,blob:async()=>new Blob(['not png'])}));render(AttachmentPreview,{props:{...props,filename:'图.png'}});await fireEvent.click(screen.getByRole('button',{name:'预览附件 图.png'}));expect(await screen.findByText('文件内容与图片格式不符。')).toBeVisible();expect(screen.queryByRole('img')).not.toBeInTheDocument()
})
it('releases image data when the preview closes',async()=>{
 const create=vi.fn(()=> 'blob:test'),revoke=vi.fn();vi.stubGlobal('URL',Object.assign(URL,{createObjectURL:create,revokeObjectURL:revoke}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,blob:async()=>new Blob([new Uint8Array([137,80,78,71,13,10,26,10])])}));render(AttachmentPreview,{props:{...props,filename:'图.png'}});await fireEvent.click(screen.getByRole('button',{name:'预览附件 图.png'}));expect(await screen.findByRole('img',{name:'图.png'})).toHaveAttribute('src','blob:test');await fireEvent.click(screen.getByRole('button',{name:'关闭预览'}));expect(revoke).toHaveBeenCalledWith('blob:test')
})
