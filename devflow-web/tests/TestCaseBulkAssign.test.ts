import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import TestCaseBulkAssign from '../src/components/TestCaseBulkAssign.vue'
import {bulkAssignmentKey} from '../src/bulkTestAssignment'
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
afterEach(()=>{vi.unstubAllGlobals();sessionStorage.clear()})
it('assigns selected case versions to selected test members',async()=>{
 const fetcher=vi.fn().mockResolvedValueOnce(ok({members:[{issuer:'corp',subject:'alice'}],incomplete:false})).mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',fetcher)
 render(TestCaseBulkAssign,{props:{accessToken:'token',tenant:'t',project:'p',items:[{id:'a',title:'用例一',version:2},{id:'b',title:'用例二',version:3}]}});await fireEvent.click(screen.getByRole('button',{name:'查询人员'}));await fireEvent.click(await screen.findByRole('button',{name:'选择测试人员 alice'}));await fireEvent.click(screen.getByRole('button',{name:'分派已选 2 个用例'}));expect(await screen.findByText('用例二：已分派')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[1]![1].body as string)).toMatchObject({caseVersion:2,assignees:[{issuer:'corp',subject:'alice'}]});expect(JSON.parse(fetcher.mock.calls[2]![1].body as string)).toMatchObject({caseVersion:3})
})
it('recovers an unconfirmed request and retries with its original identifier',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`,caseId='12345678-1234-4234-8234-123456789abc',requestId='abcdefab-1234-4234-8234-123456789abc',request={requestId,caseVersion:2,assignees:[{issuer:'corp',subject:'bob'}],dueDate:null};sessionStorage.setItem(bulkAssignmentKey(token,'t','p')!,JSON.stringify({caseId,request}));const fetcher=vi.fn().mockResolvedValueOnce(ok(['VIEW','MANAGE_TEST_CASES'])).mockResolvedValueOnce(ok({id:caseId,version:2,title:'用例一'})).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',fetcher)
 render(TestCaseBulkAssign,{props:{accessToken:token,tenant:'t',project:'p',items:[]}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认分派'}));await fireEvent.click(await screen.findByRole('button',{name:'重试当前分派'}));expect(await screen.findByText('用例一：已分派')).toBeVisible();expect(JSON.parse(fetcher.mock.calls[2]![1].body as string).requestId).toBe(requestId);expect(sessionStorage.getItem(bulkAssignmentKey(token,'t','p')!)).toBeNull()
})

it('continues remaining selected cases after recovering a pending assignment',async()=>{
 const token=`x.${btoa(JSON.stringify({iss:'issuer',sub:'alice'}))}.s`,caseId='12345678-1234-4234-8234-123456789abc',nextId='12345678-1234-4234-8234-123456789abd',requestId='abcdefab-1234-4234-8234-123456789abc',request={requestId,caseVersion:2,assignees:[{issuer:'corp',subject:'bob'}],dueDate:null};sessionStorage.setItem(bulkAssignmentKey(token,'t','p')!,JSON.stringify({caseId,request,remaining:[{id:nextId,version:3}]}));const fetcher=vi.fn().mockResolvedValueOnce(ok(['VIEW','MANAGE_TEST_CASES'])).mockResolvedValueOnce(ok({id:caseId,version:2,title:'用例一'})).mockResolvedValueOnce(ok({id:nextId,version:3,title:'用例二'})).mockResolvedValueOnce(ok([])).mockResolvedValueOnce(ok([]));vi.stubGlobal('fetch',fetcher)
 render(TestCaseBulkAssign,{props:{accessToken:token,tenant:'t',project:'p',items:[]}});await fireEvent.click(screen.getByRole('button',{name:'恢复未确认分派'}));await fireEvent.click(await screen.findByRole('button',{name:'重试当前分派'}));expect(await screen.findByText('用例二：已分派')).toBeVisible();expect(fetcher).toHaveBeenCalledTimes(5)
})
