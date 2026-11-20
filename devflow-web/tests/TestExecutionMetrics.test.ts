import {render,screen,waitFor} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import TestExecutionMetrics from '../src/components/TestExecutionMetrics.vue'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const props={accessToken:'token',active:true,selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW']}}
afterEach(()=>vi.unstubAllGlobals())
it('counts execution records and exposes the repeat-execution scope',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PASS:2,FAIL:3})));render(TestExecutionMetrics,{props});expect(await screen.findByTestId('test-execution-total')).toHaveTextContent('5');expect(screen.getByTestId('test-execution-fail')).toHaveTextContent('3');expect(screen.getByText(/包含重复执行/)).toBeVisible()})
it('does not report invalid results as zero',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(ok({PASS:-1})));render(TestExecutionMetrics,{props});expect(await screen.findByRole('alert')).toHaveTextContent('不完整');expect(screen.queryByTestId('test-execution-total')).not.toBeInTheDocument()})
it('clears results if project permission is revoked',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:false,status:403}));const view=render(TestExecutionMetrics,{props});await waitFor(()=>expect(view.emitted()['scope-denied']).toBeTruthy());expect(screen.queryByTestId('test-execution-total')).not.toBeInTheDocument()})
it('ignores previous project results that arrive late',async()=>{let finish!:(v:unknown)=>void;const pending=new Promise(resolve=>{finish=resolve});vi.stubGlobal('fetch',vi.fn().mockReturnValueOnce(pending).mockResolvedValueOnce(ok({})));const view=render(TestExecutionMetrics,{props});await view.rerender({selection:{...props.selection,project:'other'}});finish(ok({PASS:7}));await waitFor(()=>expect(screen.getByTestId('test-execution-total')).toHaveTextContent('0'))})
