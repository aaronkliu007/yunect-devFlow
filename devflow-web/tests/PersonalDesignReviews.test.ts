import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalDesignReviews from '../src/components/PersonalDesignReviews.vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
it('opens a personal design review, shows the fixed version and submits a conclusion',async()=>{
 const review={id:'r1',artifactId:'d1',artifactVersion:1,title:'登录原型',requirementId:'req',requirementVersion:2,status:'PENDING'}
 const artifact={id:'d1',version:1,title:'登录原型',url:'https://example.com/v1',notes:'旧版'}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},review}],incomplete:false})).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok(artifact)).mockResolvedValueOnce(ok({...review,status:'COMPLETED'})).mockResolvedValueOnce(ok({items:[],incomplete:false}));vi.stubGlobal('fetch',mock)
 render(PersonalDesignReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'处理成果评审 登录原型'}))
 expect(await screen.findByRole('link',{name:'登录原型'})).toHaveAttribute('href','https://example.com/v1');await fireEvent.update(screen.getByLabelText('成果评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('成果评审说明'),'调整授权流程');await fireEvent.click(screen.getByRole('button',{name:'提交成果评审'}))
 await waitFor(()=>expect(mock).toHaveBeenCalledTimes(5));expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({decision:'CHANGES_REQUESTED',notes:'调整授权流程'});expect(await screen.findByText(/成果评审已提交/)).toBeVisible()
})
it('keeps the authors draft while removing project data when review permission is revoked',async()=>{
 const review={id:'r1',artifactId:'d1',artifactVersion:1,title:'保密原型',requirementId:'req',requirementVersion:1,status:'PENDING'}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'保密项目'},review}],incomplete:false})).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok({id:'d1',version:1,title:'保密原型',url:'https://example.com/v1',notes:'保密说明'})).mockResolvedValueOnce({ok:false,status:403,json:async()=>({message:'无权访问'})});vi.stubGlobal('fetch',mock)
 render(PersonalDesignReviews,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'处理成果评审 保密原型'}));await fireEvent.update(await screen.findByLabelText('成果评审结论'),'CHANGES_REQUESTED');await fireEvent.update(screen.getByLabelText('成果评审说明'),'我的修改意见');await fireEvent.click(screen.getByRole('button',{name:'提交成果评审'}))
 expect((await screen.findByLabelText('未保存成果评审草稿') as HTMLTextAreaElement).value).toContain('我的修改意见');expect(screen.queryByText('保密项目')).not.toBeInTheDocument();expect(screen.queryByText('保密说明')).not.toBeInTheDocument()
})
it('filters design reviews and protects filters while a review draft is open',async()=>{
 const review={id:'r',artifactId:'d',artifactVersion:1,title:'登录原型',requirementId:'req',requirementVersion:1,status:'PENDING'};const project={project:{tenantId:{value:'t'},localId:'p'},name:'项目'};vi.stubGlobal('fetch',vi.fn().mockResolvedValueOnce(ok({items:[{project,review}],incomplete:false})).mockResolvedValueOnce(ok(review)).mockResolvedValueOnce(ok({id:'d',version:1,title:'登录原型',url:'https://example.com',notes:''})));render(PersonalDesignReviews,{props:{accessToken:'token',active:true}});await fireEvent.update(await screen.findByLabelText('搜索成果评审'),'登录');await fireEvent.click(screen.getByRole('button',{name:'处理成果评审 登录原型'}));await screen.findByLabelText('成果评审说明');expect(screen.getByLabelText('搜索成果评审')).toBeDisabled();expect(screen.getByLabelText('成果评审项目筛选')).toBeDisabled()
})
