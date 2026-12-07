import {afterEach,beforeEach,expect,it,vi} from 'vitest'
import {fireEvent,render,screen} from '@testing-library/vue'
import MsgFlowRecovery from '../src/components/MsgFlowRecovery.vue'
import {readMsgFlowRecovery,saveMsgFlowRecovery,clearMsgFlowRecovery} from '../src/msgFlowRecovery'

const token='a'.repeat(43)
const alice='11111111-1111-4111-8111-111111111111'
const bob='22222222-2222-4222-8222-222222222222'
const record={tenant:'team',project:'project',id:'33333333-3333-4333-8333-333333333333'}
function signIn(subject:string){sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject}))}
beforeEach(()=>{sessionStorage.clear();localStorage.clear();signIn(alice)})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear();localStorage.clear()})

it('recovers the locator after closing the tab and signing in again, without storing the discussion or credentials',()=>{
 expect(saveMsgFlowRecovery(record,token)).toBe(true)
 expect(localStorage.length).toBe(1)
 const saved=localStorage.getItem(localStorage.key(0)!)!
 expect(JSON.parse(saved)).toEqual(record)
 expect(saved).not.toContain(token);expect(saved).not.toContain('secret');expect(saved).not.toContain('discussion')
 sessionStorage.clear();signIn(alice)
 expect(readMsgFlowRecovery(token)).toEqual(record)
})
it('isolates recovery records by signed-in account and removes only the matching record',()=>{
 expect(saveMsgFlowRecovery(record,token)).toBe(true)
 const second={...record,id:'44444444-4444-4444-8444-444444444444'}
 expect(saveMsgFlowRecovery(second,token)).toBe(true)
 signIn(bob);expect(readMsgFlowRecovery(token)).toBeNull();expect(clearMsgFlowRecovery(record,token)).toBe(false)
 signIn(alice);expect(clearMsgFlowRecovery(second,token)).toBe(true);expect(readMsgFlowRecovery(token)).toEqual(record)
 expect(clearMsgFlowRecovery(record,token)).toBe(true);expect(readMsgFlowRecovery(token)).toBeNull()
})
it('does not create durable records if the local identity is not verified for the current token',()=>{
 sessionStorage.removeItem('devflow:local-identity')
 expect(saveMsgFlowRecovery(record,token)).toBe(true)
 expect(localStorage.length).toBe(0)
 sessionStorage.clear();signIn(alice);expect(readMsgFlowRecovery(token)).toBeNull()
})
it('rechecks current project and item permissions when reopening the recovered locator',async()=>{
 expect(saveMsgFlowRecovery(record,token)).toBe(true);sessionStorage.clear();signIn(alice)
 const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
 const fetch=vi.fn(async(path:string)=>path.endsWith('/my-permissions')?ok(['VIEW']):path.endsWith('/summary')?ok({name:'项目'}):ok({id:{value:record.id},project:{tenantId:{value:record.tenant},localId:record.project},title:'恢复的工作项'}))
 vi.stubGlobal('fetch',fetch)
 render(MsgFlowRecovery,{props:{accessToken:token,revision:0}})
 expect(screen.queryByText('恢复的工作项')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'核对工作项'}))
 await screen.findByText('恢复的工作项');expect(fetch).toHaveBeenCalledTimes(4)
})
