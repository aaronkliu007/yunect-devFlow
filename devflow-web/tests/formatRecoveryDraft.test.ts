import { expect, it } from 'vitest'
import { formatRecoveryDraft } from '../src/formatRecoveryDraft'

it('presents recoverable time-entry values and request id in readable Chinese', () => {
  const result = formatRecoveryDraft(JSON.stringify({ tenant: '研发', project: 'p', timeEntry: { workItemId: 'i', date: '2026-11-19', hours: '2', description: '接口联调', pending: { id: 'request-1' }, correction: null } }))
  expect(result).toContain('组织标识：研发')
  expect(result).toContain('工作内容：接口联调')
  expect(result).toContain('记录编号：request-1')
  expect(result).not.toContain('null')
  expect(result).not.toContain('"timeEntry"')
})
