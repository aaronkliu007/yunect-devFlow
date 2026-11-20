import {render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import RequirementMetrics from '../src/components/RequirementMetrics.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const props={accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}
afterEach(()=>vi.unstubAllGlobals())
it('separates accepted current versions from outdated acceptance',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PLANNED:2,ACCEPTED:1,STALE:3})));render(RequirementMetrics,{props});expect(await screen.findByTestId('requirement-metric-total')).toHaveTextContent('6');expect(screen.getByTestId('requirement-metric-accepted')).toHaveTextContent('1');expect(screen.getByTestId('requirement-metric-stale')).toHaveTextContent('3')})
it('refuses malformed values instead of showing misleading totals',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PLANNED:-1})));render(RequirementMetrics,{props});expect(await screen.findByRole('alert')).toHaveTextContent('不完整');expect(screen.queryByTestId('requirement-metric-total')).not.toBeInTheDocument()})
it('clears data and signals loss of project access',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(RequirementMetrics,{props});await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());expect(screen.queryByTestId('requirement-metric-total')).not.toBeInTheDocument()})
it('does not expose old project results after switching scope',async()=>{let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({})));const view=render(RequirementMetrics,{props});await view.rerender({selection:{...props.selection,project:'other'}});finish(ok({PLANNED:7}));await waitFor(()=>expect(screen.getByTestId('requirement-metric-total')).toHaveTextContent('0'))})
