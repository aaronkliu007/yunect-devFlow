import {afterEach,expect,it} from 'vitest'
import {recoveryIdentity} from '../src/recoveryIdentity'
import {bulkAssignmentKey} from '../src/bulkTestAssignment'

afterEach(()=>sessionStorage.clear())
it('uses the verified local account only for the matching local session',()=>{
 const token='a'.repeat(43),other='b'.repeat(43)
 sessionStorage.setItem('devflow:local-token',token)
 sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'}))
 expect(recoveryIdentity(token)).toEqual({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'})
 expect(recoveryIdentity(other)).toBeNull()
})
it('scopes test assignment recovery by verified local account and project',()=>{
 const token='a'.repeat(43);sessionStorage.setItem('devflow:local-token',token);sessionStorage.setItem('devflow:local-identity',JSON.stringify({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'}))
 expect(bulkAssignmentKey(token,'t','p')).toBe(`devflow:test-bulk:${JSON.stringify(['https://devflow.local.invalid','123e4567-e89b-42d3-a456-426614174000','t','p'])}`)
})
