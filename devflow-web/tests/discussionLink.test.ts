import { describe, expect, it } from 'vitest'
import { discussionLink, draftCompletionLink } from '../src/discussionLink'

describe('关联讨论入口', () => {
  it('only puts project and work item identifiers in the fragment', () => {
    expect(discussionLink('https://messages.example.test', '研发项目', '48ce90ea-6206-46a6-b00a-a2c7356a9046')).toBe(
      'https://messages.example.test/#/discussion?project=%E7%A0%94%E5%8F%91%E9%A1%B9%E7%9B%AE&id=48ce90ea-6206-46a6-b00a-a2c7356a9046')
  })
  it('rejects unsafe origins, invalid identifiers and nonlocal HTTP', () => {
    for (const value of ['javascript:alert(1)', 'https://user:pass@messages.example.test', 'https://messages.example.test/other', 'https://messages.example.test/?x=y', 'http://messages.example.test'])
      expect(() => discussionLink(value, 'p', '48ce90ea-6206-46a6-b00a-a2c7356a9046')).toThrow()
    expect(() => discussionLink('https://messages.example.test', '../admin', '48ce90ea-6206-46a6-b00a-a2c7356a9046')).toThrow()
    expect(() => discussionLink('https://messages.example.test', 'p', 'not-a-uuid')).toThrow()
    expect(discussionLink('http://127.0.0.1:8080', 'p', '48ce90ea-6206-46a6-b00a-a2c7356a9046')).toContain('http://127.0.0.1:8080/')
  })
  it('builds a result link containing only the project and draft identifiers',()=>{
    const id='48ce90ea-6206-46a6-b00a-a2c7356a9046'
    expect(draftCompletionLink('https://messages.example.test','p',id)).toBe(`https://messages.example.test/#/draft-completion?project=p&id=${id}`)
    expect(()=>draftCompletionLink('https://user@messages.example.test','p',id)).toThrow()
  })
})
