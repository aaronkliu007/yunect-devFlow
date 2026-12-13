import {expect,it} from 'vitest'
import {mergeLocalMemberPage} from '../src/localMemberPage'
it('merges identities without mixing issuers and rejects a repeated cursor',()=>{
 const first={issuer:'local',subject:'id',displayName:'旧名称'},external={issuer:'sso',subject:'id'},updated={issuer:'local',subject:'id',displayName:'新名称'}
 expect(mergeLocalMemberPage([first,external],{members:[updated],nextCursor:'next'},null).members).toEqual([updated,external])
 expect(()=>mergeLocalMemberPage([first],{members:[],nextCursor:'next'},'next')).toThrow()
})
