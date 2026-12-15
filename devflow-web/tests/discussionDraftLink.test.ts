import { expect, it } from 'vitest'
import { parseDiscussionDraftLink } from '../src/discussionDraftLink'

it('accepts only a bounded draft locator and no message content',()=>{
  const id='48ce90ea-6206-46a6-b00a-a2c7356a9046'
  expect(parseDiscussionDraftLink(`#/discussion-draft?tenant=t&project=p&id=${id}`)).toEqual({tenant:'t',project:'p',id})
  for(const hash of [`#/discussion-draft?tenant=t&project=p&id=${id}&text=secret`,`#/discussion-draft?tenant=t&tenant=x&project=p&id=${id}`,
    `#/discussion-draft?tenant=t&project=..&id=${id}`,`#/discussion-draft?tenant=t&project=a%2Fb&id=${id}`,'#/discussion-draft?tenant=t&project=p&id=bad'])
    expect(parseDiscussionDraftLink(hash)).toBeNull()
})
