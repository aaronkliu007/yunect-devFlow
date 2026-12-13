import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import PortfolioProjectLookup from '../src/components/PortfolioProjectLookup.vue'

afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,json:async()=>({success:true,result})})
const project={project:{tenantId:{value:'team'},localId:'p'},name:'目标项目'}

it('continues looking when an empty batch has a next page',async()=>{
 const fetcher=vi.fn(async(url:string)=>url.includes('cursor=next')?ok({items:[project],nextCursor:null,incomplete:false}):ok({items:[],nextCursor:'next',incomplete:false}))
 vi.stubGlobal('fetch',fetcher)
 render(PortfolioProjectLookup,{props:{accessToken:'token',active:true,disabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'按项目查询'}))
 expect(await screen.findByText('当前批次没有匹配项目，可继续加载。')).toBeVisible()
 expect(screen.queryByText('没有匹配的项目。')).toBeNull()
 await fireEvent.click(screen.getByRole('button',{name:'加载更多项目'}))
 expect(await screen.findByRole('button',{name:/目标项目/})).toBeVisible()
})

it('refreshes project access when reopened and does not retain a revoked project',async()=>{
 let calls=0
 vi.stubGlobal('fetch',vi.fn(async()=>ok(++calls===1?{items:[project],nextCursor:null,incomplete:false}:{items:[],nextCursor:null,incomplete:false})))
 render(PortfolioProjectLookup,{props:{accessToken:'token',active:true,disabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'按项目查询'}))
 expect(await screen.findByRole('button',{name:/目标项目/})).toBeVisible()
 await fireEvent.click(screen.getByRole('button',{name:'收起项目查询'}))
 await fireEvent.click(screen.getByRole('button',{name:'按项目查询'}))
 expect(await screen.findByText('没有匹配的项目。')).toBeVisible()
 expect(screen.queryByRole('button',{name:/目标项目/})).toBeNull()
 expect(calls).toBe(2)
})

it('does not report an authoritative empty result when lookup is incomplete',async()=>{
 vi.stubGlobal('fetch',vi.fn(async()=>ok({items:[],nextCursor:null,incomplete:true})))
 render(PortfolioProjectLookup,{props:{accessToken:'token',active:true,disabled:false}})
 await fireEvent.click(screen.getByRole('button',{name:'按项目查询'}))
 expect(await screen.findByText('部分项目暂不可用，请重试。')).toBeVisible()
 expect(screen.queryByText('没有匹配的项目。')).toBeNull()
})
