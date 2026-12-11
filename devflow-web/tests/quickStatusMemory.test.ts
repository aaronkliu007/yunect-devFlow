import {afterEach,expect,it} from 'vitest'
import {clearQuickStatuses,deleteQuickStatus,setQuickStatus} from '../src/quickStatusMemory'

afterEach(()=>clearQuickStatuses())

it('warns before leaving until all memory-only requests are resolved',()=>{
 const leaving=()=>{const event=new Event('beforeunload',{cancelable:true});window.dispatchEvent(event);return event.defaultPrevented}
 expect(leaving()).toBe(false)
 setQuickStatus('first','first request');setQuickStatus('second','second request')
 expect(leaving()).toBe(true)
 deleteQuickStatus('first');expect(leaving()).toBe(true)
 deleteQuickStatus('second');expect(leaving()).toBe(false)
})
