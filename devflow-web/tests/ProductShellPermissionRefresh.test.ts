import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import ProductShell from '../src/components/ProductShell.vue'

afterEach(()=>{vi.unstubAllGlobals();history.replaceState(null,'',location.pathname)})
it('refreshes the selected project effective permissions after a member change',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
 const fetcher=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW','MANAGE_PROJECT','VIEW_PROJECT_BASELINE','MANAGE_PROJECT_BASELINE']):ok({items:[],incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 const workspace=defineComponent({emits:['select','permissions-changed'],template:`<div><button @click="$emit('select',{tenant:'t',project:'p',name:'项目',permissions:['VIEW','MANAGE_PROJECT']})">选择测试项目</button><button @click="$emit('permissions-changed',{tenant:'t',project:'p'})">权限已更改</button></div>`})
 const baseline=defineComponent({template:'<div>基线权限已生效</div>'})
 render(ProductShell,{props:{productVersion:'test',modules:['project','baseline'],capabilities:['project-directory','project-baseline'],projectName:'',projectIdentifier:'',accessToken:'token'},global:{stubs:{ProjectWorkspace:workspace,ProjectBaseline:baseline}}})
 await fireEvent.click(screen.getAllByRole('link',{name:'项目'})[0]!);await fireEvent.click(screen.getByRole('button',{name:'选择测试项目'}))
 expect(screen.queryByText('基线权限已生效')).not.toBeInTheDocument()
 await fireEvent.click(screen.getAllByRole('link',{name:'项目'})[0]!);await fireEvent.click(screen.getByRole('button',{name:'权限已更改'}))
 await waitFor(()=>expect(fetcher).toHaveBeenCalledWith('/api/v1/tenants/t/projects/p/my-permissions',expect.anything()))
 await waitFor(()=>expect(screen.getByText('基线权限已生效')).toBeInTheDocument())
})
it('ignores a delayed permission refresh after switching to another project',async()=>{
 const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})});let finish!:(value:unknown)=>void
 const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn(async(path:string)=>path.endsWith('/my-permissions')?pending:ok({items:[],incomplete:false})))
 const workspace=defineComponent({emits:['select','permissions-changed'],template:`<div><button @click="$emit('select',{tenant:'t',project:'p',name:'一',permissions:['VIEW','MANAGE_PROJECT']})">选择一</button><button @click="$emit('select',{tenant:'t',project:'q',name:'二',permissions:['VIEW','MANAGE_PROJECT']})">选择二</button><button @click="$emit('permissions-changed',{tenant:'t',project:'p'})">刷新一</button></div>`})
 const baseline=defineComponent({template:'<div>基线权限已生效</div>'})
 render(ProductShell,{props:{productVersion:'test',modules:['project','baseline'],capabilities:['project-directory','project-baseline'],projectName:'',projectIdentifier:'',accessToken:'token'},global:{stubs:{ProjectWorkspace:workspace,ProjectBaseline:baseline}}})
 await fireEvent.click(screen.getAllByRole('link',{name:'项目'})[0]!);await fireEvent.click(screen.getByRole('button',{name:'选择一'}));await fireEvent.click(screen.getAllByRole('link',{name:'项目'})[0]!);await fireEvent.click(screen.getByRole('button',{name:'刷新一'}));await fireEvent.click(screen.getByRole('button',{name:'选择二'}));finish(ok(['VIEW','MANAGE_PROJECT','VIEW_PROJECT_BASELINE']));await new Promise(resolve=>setTimeout(resolve,0));expect(screen.queryByText('基线权限已生效')).not.toBeInTheDocument()
})
