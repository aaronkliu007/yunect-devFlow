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
})
