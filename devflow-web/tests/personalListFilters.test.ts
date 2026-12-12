import {describe,expect,it} from 'vitest'
import {matchesPersonalKeyword} from '../src/personalListFilters'

describe('personal keyword matching',()=>{
 it('does not count display padding as a zero in the actual number',()=>{
  expect(matchesPersonalKeyword('任务','0','TASK-00123')).toBe(false)
  expect(matchesPersonalKeyword('任务','TASK-0','TASK-00123')).toBe(false)
  expect(matchesPersonalKeyword('任务','0','TASK-00120')).toBe(true)
  expect(matchesPersonalKeyword('修复版本0兼容问题','0','TASK-00123')).toBe(true)
  expect(matchesPersonalKeyword('请参考 BUG-00001','BUG-00001','TASK-00123')).toBe(true)
 })
 it('supports both short typed identifiers and fuzzy number fragments',()=>{
  expect(matchesPersonalKeyword('需求','req-001','REQ-00001')).toBe(true)
  expect(matchesPersonalKeyword('任务','TASK-1','TASK-00001')).toBe(true)
  expect(matchesPersonalKeyword('缺陷','bug-001','BUG-00123')).toBe(true)
  expect(matchesPersonalKeyword('用例','123','CASE-00123')).toBe(true)
  expect(matchesPersonalKeyword('用例','REQ-123','CASE-00123')).toBe(false)
  expect(matchesPersonalKeyword('登录问题','登录','BUG-00001')).toBe(true)
 })
 it('matches equivalent identifiers regardless of leading zero width and respects type',()=>{
  expect(matchesPersonalKeyword('需求','REQ-000001','REQ-00001')).toBe(true)
  expect(matchesPersonalKeyword('任务','task-00123','TASK-000123')).toBe(true)
  expect(matchesPersonalKeyword('缺陷','bug-000123','BUG-00123')).toBe(true)
  expect(matchesPersonalKeyword('用例','case-000123','CASE-00123')).toBe(true)
  expect(matchesPersonalKeyword('任务','BUG-000123','TASK-000123')).toBe(false)
  expect(matchesPersonalKeyword('任务','TASK-000123','TASK-000124')).toBe(false)
 })
 it('matches numeric fragments after removing redundant leading zeros',()=>{
  expect(matchesPersonalKeyword('需求','000123','REQ-00123')).toBe(true)
  expect(matchesPersonalKeyword('任务','000123','TASK-123456')).toBe(true)
  expect(matchesPersonalKeyword('用例','000123','CASE-00456')).toBe(false)
 })
 it('matches typed numeric fragments while keeping the object type',()=>{
  expect(matchesPersonalKeyword('缺陷','BUG-23','BUG-00123')).toBe(true)
  expect(matchesPersonalKeyword('需求','req-00345','REQ-123456')).toBe(true)
  expect(matchesPersonalKeyword('用例','CASE-00023','CASE-00123')).toBe(true)
  expect(matchesPersonalKeyword('任务','BUG-23','TASK-00123')).toBe(false)
  expect(matchesPersonalKeyword('缺陷','BUG-456','BUG-00123')).toBe(false)
 })
})
