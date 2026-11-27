import {expect,it} from 'vitest'
import {parseTestCaseCsv} from '../src/testCaseCsv'

it('imports a UTF-8 CSV header, quoted commas, quotes and multiline cells',()=>{
 expect(parseTestCaseCsv('\ufeff标题,测试步骤,预期结果\r\n登录,"输入账号,密码\n点击登录","显示""欢迎"""\r\n'))
  .toEqual([['登录','输入账号,密码\n点击登录','显示"欢迎"']])
})
it('rejects malformed or incomplete rows instead of silently changing data',()=>{
 expect(()=>parseTestCaseCsv('登录,"未闭合,成功')).toThrow()
 expect(()=>parseTestCaseCsv('登录,输入账号')).toThrow()
})
it('accepts the system export as new case content without reusing identifiers or associations',()=>{
 expect(parseTestCaseCsv('\ufeff编号,标题,版本,测试步骤,预期结果,关联需求编号,需求版本\r\nabc,登录,2,填写账号,成功,req,4\r\n')).toEqual([['登录','填写账号','成功']])
 expect(()=>parseTestCaseCsv('编号,标题,版本,测试步骤,预期结果,关联需求编号,需求版本\na,b,c,d,e,f')).toThrow()
})
