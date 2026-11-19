import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import DesignArtifacts from '../src/components/DesignArtifacts.vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'req',version:2,title:'登录'}}
it('creates a design reference pinned to the displayed requirement version',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com/design',notes:'评审稿',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026-11-20'}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok(entry)).mockResolvedValueOnce(ok({items:[entry],nextCursor:null}));vi.stubGlobal('fetch',mock);render(DesignArtifacts,{props})
 await waitFor(()=>expect(screen.getByRole('button',{name:'添加设计成果'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'添加设计成果'}));await fireEvent.update(screen.getByLabelText('成果名称'),'登录原型');await fireEvent.update(screen.getByLabelText('成果链接'),'https://example.com/design');await fireEvent.update(screen.getByLabelText('成果说明'),'评审稿');await fireEvent.click(screen.getByRole('button',{name:'保存成果'}))
 expect(await screen.findByRole('link',{name:'登录原型'})).toHaveAttribute('rel','noopener noreferrer');expect(JSON.parse(mock.mock.calls[1]![1].body as string)).toMatchObject({requirementId:'req',requirementVersion:2})
})
it('does not render unsafe stored URLs as links',async()=>{
 const mock=vi.fn().mockResolvedValue(ok({items:[{id:'bad',version:1,requirementId:'req',requirementVersion:2,title:'非法链接',url:'javascript:alert(1)',notes:'',actorSubject:'x',actorIssuer:'i',createdAt:'2026'}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(DesignArtifacts,{props});expect(await screen.findByText('非法链接')).toBeVisible();expect(screen.queryByRole('link',{name:'非法链接'})).not.toBeInTheDocument()
})

it('preserves the user draft and clears project results on access denial',async()=>{
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce({ok:false,status:403});vi.stubGlobal('fetch',mock);const view=render(DesignArtifacts,{props})
 await waitFor(()=>expect(screen.getByRole('button',{name:'添加设计成果'})).toBeEnabled());await fireEvent.click(screen.getByRole('button',{name:'添加设计成果'}));await fireEvent.update(screen.getByLabelText('成果名称'),'我的草稿');await fireEvent.update(screen.getByLabelText('成果链接'),'https://example.com');await fireEvent.click(screen.getByRole('button',{name:'保存成果'}))
 await waitFor(()=>expect(view.emitted('access-denied')).toHaveLength(1));expect(JSON.stringify(view.emitted('access-denied'))).toContain('我的草稿');expect(screen.queryByLabelText('成果名称')).not.toBeInTheDocument()
})

it('requests a review for a pinned design version',async()=>{
 const entry={id:'d1',version:3,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026'}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[entry],nextCursor:null})).mockResolvedValueOnce(ok({items:[],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'reviewer'}],incomplete:false})).mockResolvedValueOnce(ok({id:'r',status:'PENDING'})).mockResolvedValueOnce(ok({items:[],nextCursor:null}));vi.stubGlobal('fetch',mock);render(DesignArtifacts,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'评审成果 登录原型'}));await fireEvent.click(await screen.findByRole('button',{name:'发起成果评审'}));await fireEvent.update(screen.getByLabelText('搜索成果评审人'),'reviewer');await fireEvent.click(screen.getByRole('button',{name:'搜索成果评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成果评审人 reviewer（iss）'}));await fireEvent.click(screen.getByRole('button',{name:'确认发起成果评审'}))
 expect(await screen.findByText(/成果评审已发起/)).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({artifactVersion:3,reviewerSubject:'reviewer'})
})
