import {describe,expect,it} from 'vitest'
import {parseWorkItemLink,workItemLink,parseObjectLink,objectLink} from '../src/objectLink'
describe('work item links',()=>{
 it('round trips project scope and object ID without credentials',()=>{const url=workItemLink('https://example.test/app/','研发中心','项目 A','123e4567-e89b-42d3-a456-426614174000');expect(url).not.toContain('token');expect(parseWorkItemLink(new URL(url).hash)).toEqual({tenant:'研发中心',project:'项目 A',id:'123e4567-e89b-42d3-a456-426614174000'})})
 it('rejects malformed, duplicate and unrelated parameters',()=>{expect(parseWorkItemLink('#/work-item?tenant=t&project=p&id=bad')).toBeNull();expect(parseWorkItemLink('#/work-item?tenant=t&tenant=x&project=p&id=123e4567-e89b-42d3-a456-426614174000')).toBeNull();expect(parseWorkItemLink('#/my-work')).toBeNull()})
})

it.each(['requirement','test-case','design-artifact'] as const)('round trips %s links',kind=>{const url=objectLink('https://example.test/',kind,'t','p','123e4567-e89b-42d3-a456-426614174000');expect(parseObjectLink(new URL(url).hash)).toEqual({kind,tenant:'t',project:'p',id:'123e4567-e89b-42d3-a456-426614174000'})})
