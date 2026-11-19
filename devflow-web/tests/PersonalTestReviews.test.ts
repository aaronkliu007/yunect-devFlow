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
