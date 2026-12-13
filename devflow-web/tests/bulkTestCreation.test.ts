import {afterEach,expect,it} from 'vitest'
import {clearCreation,readCreation,saveCreation,type SavedCreation} from '../src/bulkTestCreation'

afterEach(()=>sessionStorage.clear())

it('never replaces a recoverable batch with a record larger than the read limit',()=>{
 const key='batch',batchId=crypto.randomUUID()
 const value:SavedCreation={batchId,rows:[{id:crypto.randomUUID(),title:'用例',steps:'步骤',expected:'结果',requirementId:null,requirementVersion:null,done:false}]}
 expect(saveCreation(key,value)).toBe(true)
 const original=sessionStorage.getItem(key)
 const tooLarge={...value,rows:[{...value.rows[0]!,steps:'a'.repeat(2_000_000)}]}
 expect(saveCreation(key,tooLarge)).toBe(false)
 expect(sessionStorage.getItem(key)).toBe(original)
 expect(readCreation(key)).toEqual(value)
 expect(clearCreation(key,batchId)).toBe(true)
})

it('does not write an unreadable first recovery record',()=>{
 const value:SavedCreation={batchId:crypto.randomUUID(),rows:[{id:crypto.randomUUID(),title:'用例',steps:'a'.repeat(2_000_000),expected:'结果',requirementId:null,requirementVersion:null,done:false}]}
 expect(saveCreation('batch',value)).toBe(false)
 expect(sessionStorage.getItem('batch')).toBeNull()
})
