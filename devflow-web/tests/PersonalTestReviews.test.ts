import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import PersonalTestReviews from '../src/components/PersonalTestReviews.vue'
afterEach(()=>vi.unstubAllGlobals())
it('lists pending reviews across projects and opens the chosen review',async()=>{
 const review={id:'r',caseId:'c',caseVersion:2,title:'登录验证',status:'PENDING'}
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,status:200,json:async()=>({success:true,result:{items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false}})}))
 const view=render(PersonalTestReviews,{props:{accessToken:'token',active:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'处理评审 登录验证'}))
 expect(view.emitted('open')).toEqual([[expect.objectContaining({project:expect.objectContaining({tenant:'t',project:'p'}),review})]])
})
it('filters test reviews by project identity and title while keeping incompleteness visible',async()=>{
 const rows=['a','b'].map((tenant,i)=>({project:{project:{tenantId:{value:tenant},localId:'p'},name:'同名项目'},review:{id:`r${i}`,caseId:`c${i}`,caseVersion:1,title:i?'接口验证':'登录验证',status:'PENDING'}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items:rows,incomplete:true}})}));render(PersonalTestReviews,{props:{accessToken:'token',active:true}});await screen.findByText('登录验证');await fireEvent.update(screen.getByLabelText('测试评审项目筛选'),JSON.stringify(['b','p']));expect(screen.queryByText('登录验证')).not.toBeInTheDocument();expect(screen.getByText('接口验证')).toBeVisible();await fireEvent.update(screen.getByLabelText('搜索测试评审'),'不存在');expect(screen.getByText('没有符合条件的测试评审。')).toBeVisible();expect(screen.getByText(/结果可能不完整/)).toBeVisible();await fireEvent.click(screen.getByRole('button',{name:'清除测试评审筛选'}));expect(screen.getByText('登录验证')).toBeVisible()
})
it('clears filters when the signed-in user changes',async()=>{
 const response=(tenant:string,title:string)=>({ok:true,json:async()=>({success:true,result:{items:[{project:{project:{tenantId:{value:tenant},localId:'p'},name:'项目'},review:{id:'r',caseId:'c',caseVersion:1,title,status:'PENDING'}}],incomplete:false}})});vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(response('a','旧评审')).mockResolvedValueOnce(response('b','新评审')));const view=render(PersonalTestReviews,{props:{accessToken:'old',active:true}});await screen.findByText('旧评审');await fireEvent.update(screen.getByLabelText('搜索测试评审'),'旧');await view.rerender({accessToken:'new'});expect(await screen.findByText('新评审')).toBeVisible();expect(screen.getByLabelText('搜索测试评审')).toHaveValue('')
})
it('filters the full loaded set and pages only matching reviews',async()=>{
 const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'},items=Array.from({length:105},(_,i)=>({project,review:{id:`r${i}`,caseId:`c${i}`,caseVersion:1,title:i<53?`接口评审${i}`:`其他评审${i}`,status:'PENDING'}}));vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{items,incomplete:false}})}));render(PersonalTestReviews,{props:{accessToken:'token',active:true}});await screen.findByText('接口评审0');await fireEvent.update(screen.getByLabelText('搜索测试评审'),'接口');expect(screen.queryByText('其他评审53')).not.toBeInTheDocument();expect(screen.queryByText('接口评审52')).not.toBeInTheDocument();await fireEvent.click(screen.getByRole('button',{name:'显示更多'}));expect(screen.getByText('接口评审52')).toBeVisible()
})
