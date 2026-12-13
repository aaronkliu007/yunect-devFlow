import {fireEvent,render,screen,waitFor,within} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import ProjectDefectSeverityMetrics from '../src/components/ProjectDefectSeverityMetrics.vue'
const props={accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目'}}
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>vi.unstubAllGlobals())
it('shows severity distribution and emits actionable drilldowns',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{severity:'CRITICAL',open:2,done:1,unknownStatus:0},{severity:'MAJOR',open:1,done:0,unknownStatus:1},{severity:'UNKNOWN',open:1,done:0,unknownStatus:0}])))
 const view=render(ProjectDefectSeverityMetrics,{props})
 const row=(await screen.findByText('致命')).closest('tr')!;expect(within(row).getByRole('button',{name:'查看全部致命缺陷'})).toHaveTextContent('3');await fireEvent.click(within(row).getByRole('button',{name:'查看未完成致命缺陷'}));expect(view.emitted('open')?.[0]).toEqual(['CRITICAL','UNFINISHED'])
 const major=screen.getByText('严重',{selector:'th'}).closest('tr')!;expect(within(major).queryByRole('button',{name:'查看全部严重缺陷'})).toBeNull();expect(screen.getByText(/部分缺陷状态或严重程度不可用/)).toBeVisible()
})
it('clears data and reports revoked project access',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(ProjectDefectSeverityMetrics,{props});await waitFor(()=>expect(view.emitted('access-denied')?.[0]).toEqual([403]));expect(screen.queryByRole('table',{name:'缺陷严重程度分布'})).toBeNull()
})
it('rejects invalid or duplicate aggregate rows',async()=>{
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok([{severity:'MAJOR',open:1,done:0,unknownStatus:0},{severity:'MAJOR',open:1,done:0,unknownStatus:0}])));render(ProjectDefectSeverityMetrics,{props});expect(await screen.findByRole('alert')).toHaveTextContent('统计数据不完整');expect(screen.queryByRole('table',{name:'缺陷严重程度分布'})).toBeNull()
})
