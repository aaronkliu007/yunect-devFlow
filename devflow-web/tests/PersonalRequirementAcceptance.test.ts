import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PersonalRequirementAcceptance from '../src/components/PersonalRequirementAcceptance.vue'
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('lists and opens personal requirement acceptances',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[{project:{project:{tenantId:{value:'t'},localId:'p'},name:'项目'},requirement:{id:'r1',version:2,title:'身份核验'}}],incomplete:false})));const view=render(PersonalRequirementAcceptance,{props:{accessToken:'token',active:true}});await fireEvent.click(await screen.findByRole('button',{name:'验收 身份核验'}));expect(view.emitted('open')?.[0]).toEqual([{project:{tenant:'t',project:'p',name:'项目'},requirement:{id:'r1',version:2,title:'身份核验'}}])})
it('flags incomplete cross-project results',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({items:[],incomplete:true})));render(PersonalRequirementAcceptance,{props:{accessToken:'token',active:true}});expect(await screen.findByText(/结果可能不完整/)).toBeVisible()})
