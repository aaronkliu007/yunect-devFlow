import {expect,it} from 'vitest'
import {validDueDate,beijingDate} from '../src/planDates'
it('validates calendar dates independently of the local time zone',()=>{
 expect(validDueDate('2011-12-30')).toBe(true)
 expect(validDueDate('2024-02-29')).toBe(true)
 expect(validDueDate('2023-02-29')).toBe(false)
 expect(validDueDate('2026-04-31')).toBe(false)
 expect(validDueDate('0999-12-31')).toBe(false)
})
it('uses Beijing day boundaries for work dates',()=>{
 expect(beijingDate(Date.parse('2026-12-12T15:59:59Z'))).toBe('2026-12-12')
 expect(beijingDate(Date.parse('2026-12-12T16:00:00Z'))).toBe('2026-12-13')
})
