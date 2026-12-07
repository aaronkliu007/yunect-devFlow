import {afterEach,expect,it} from 'vitest'
import {readApprovalRecovery,writeApprovalRecovery,clearApprovalRecovery} from '../src/timeApprovalRecovery'
const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.x`,other=`x.${btoa(JSON.stringify({iss:'issuer',sub:'bob'}))}.x`,id='123e4567-e89b-42d3-a456-426614174000',request={entryId:id,requestId:id,entryVersion:1,expectedRevision:1,action:'RETURN' as const,reason:'补充',ownerIssuer:'issuer',ownerSubject:'张三'}
afterEach(()=>sessionStorage.clear())
it('restores a local account approval across sessions without exposing it to another account',()=>{
 const first='a'.repeat(43),second='b'.repeat(43),issuer='https://devflow.local.invalid'
 sessionStorage.setItem('devflow:local-token',first);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject:id}))
 expect(writeApprovalRecovery(first,'t','p',request)).toBe(true)
 sessionStorage.setItem('devflow:local-token',second);expect(readApprovalRecovery(second,'t','p')).toEqual(request)
 sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer,subject:'223e4567-e89b-42d3-a456-426614174000'}));expect(readApprovalRecovery(second,'t','p')).toBeNull()
})
it('isolates recovery by authenticated identity and project and avoids overwrite',()=>{expect(writeApprovalRecovery(token,'t','p',request)).toBe(true);expect(readApprovalRecovery(token,'t','p')).toEqual(request);expect(readApprovalRecovery(other,'t','p')).toBeNull();expect(readApprovalRecovery(token,'t','other')).toBeNull();expect(writeApprovalRecovery(token,'t','p',{...request,requestId:'223e4567-e89b-42d3-a456-426614174000'})).toBe(false);expect(clearApprovalRecovery(token,'t','p',request.requestId)).toBe(true);expect(readApprovalRecovery(token,'t','p')).toBeNull()})
