import {describe,expect,it} from 'vitest'
import {matchesPersonalKeyword} from '../src/personalListFilters'

describe('personal keyword matching',()=>{
 it('supports both short typed identifiers and fuzzy number fragments',()=>{
  expect(matchesPersonalKeyword('需求 REQ-00001','req-001')).toBe(true)
  expect(matchesPersonalKeyword('任务 TASK-00001','TASK-1')).toBe(true)
  expect(matchesPersonalKeyword('缺陷 BUG-00123','bug-001')).toBe(true)
  expect(matchesPersonalKeyword('用例 CASE-00123','123')).toBe(true)
  expect(matchesPersonalKeyword('用例 CASE-00123','REQ-123')).toBe(false)
  expect(matchesPersonalKeyword('登录问题 BUG-00001','登录')).toBe(true)
 })
 it('matches equivalent identifiers regardless of leading zero width and respects type',()=>{
  expect(matchesPersonalKeyword('需求 REQ-00001','REQ-000001')).toBe(true)
  expect(matchesPersonalKeyword('任务 TASK-000123','task-00123')).toBe(true)
  expect(matchesPersonalKeyword('缺陷 BUG-00123','bug-000123')).toBe(true)
  expect(matchesPersonalKeyword('用例 CASE-00123','case-000123')).toBe(true)
  expect(matchesPersonalKeyword('任务 TASK-000123','BUG-000123')).toBe(false)
  expect(matchesPersonalKeyword('任务 TASK-000124','TASK-000123')).toBe(false)
 })
 it('matches numeric fragments after removing redundant leading zeros',()=>{
  expect(matchesPersonalKeyword('需求 REQ-00123','000123')).toBe(true)
  expect(matchesPersonalKeyword('任务 TASK-123456','000123')).toBe(true)
  expect(matchesPersonalKeyword('用例 CASE-00456','000123')).toBe(false)
 })
 it('matches typed numeric fragments while keeping the object type',()=>{
  expect(matchesPersonalKeyword('缺陷 BUG-00123','BUG-23')).toBe(true)
  expect(matchesPersonalKeyword('需求 REQ-123456','req-00345')).toBe(true)
  expect(matchesPersonalKeyword('用例 CASE-00123','CASE-00023')).toBe(true)
  expect(matchesPersonalKeyword('任务 TASK-00123','BUG-23')).toBe(false)
  expect(matchesPersonalKeyword('缺陷 BUG-00123','BUG-456')).toBe(false)
 })
})
