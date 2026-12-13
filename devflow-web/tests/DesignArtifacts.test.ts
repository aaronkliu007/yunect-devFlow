import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import DesignArtifacts from '../src/components/DesignArtifacts.vue'
afterEach(()=>vi.unstubAllGlobals())
const ok=(result:unknown)=>({ok:true,status:200,json:async()=>({success:true,result})})
const props={accessToken:'token',selection:{tenant:'t',project:'p',name:'项目',permissions:['VIEW','EDIT_REQUIREMENT']},requirement:{id:'req',version:2,title:'登录'}}
it('opens code links for a design artifact',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com/design',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026-11-20'}
 const fetcher=vi.fn(async(url:string)=>url.includes('/code-links/')?ok({items:[],nextCursor:null}):url.includes('/public-number')?ok(23):ok({items:[entry],nextCursor:null}))
 vi.stubGlobal('fetch',fetcher);render(DesignArtifacts,{props:{...props,businessCodeEnabled:true}})
 await fireEvent.click(await screen.findByRole('button',{name:'代码提交 登录原型'}))
 await fireEvent.click(await screen.findByRole('button',{name:'查看提交'}))
 expect(await screen.findByDisplayValue('DESIGN-00023')).toBeVisible()
 expect(fetcher.mock.calls.some(([url])=>url.includes('/code-links/DESIGN/d1'))).toBe(true)
})
it('shows the design number returned for the current project',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com/design',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026-11-20'}
 vi.stubGlobal('fetch',vi.fn(async(url:string)=>url.includes('/public-numbers')?ok({d1:123}):ok({items:[entry],nextCursor:null})))
 render(DesignArtifacts,{props:{...props,publicNumberEnabled:true}})
 expect(await screen.findByText('DESIGN-00123')).toBeVisible()
})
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
it('cancels a pending review with an auditable reason',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026'}
 const review={id:'r1',artifactId:'d1',artifactVersion:1,reviewerIssuer:'iss',reviewerSubject:'reviewer',status:'PENDING',decision:null,notes:null}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[entry],nextCursor:null})).mockResolvedValueOnce(ok({items:[review],nextCursor:null})).mockResolvedValueOnce(ok({...review,status:'CANCELLED'})).mockResolvedValueOnce(ok({items:[{...review,status:'CANCELLED'}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(DesignArtifacts,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'评审成果 登录原型'}));await fireEvent.click(await screen.findByRole('button',{name:'取消评审 reviewer'}));await fireEvent.update(screen.getByLabelText('评审变更原因'),'计划调整');await fireEvent.click(screen.getByRole('button',{name:'确认取消评审'}));expect(await screen.findByText('已取消')).toBeVisible();expect(JSON.parse(mock.mock.calls[2]![1].body as string)).toMatchObject({reason:'计划调整'})
})
it('transfers a pending review to an eligible project member',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026'}
 const review={id:'r1',artifactId:'d1',artifactVersion:1,reviewerIssuer:'iss',reviewerSubject:'reviewer',status:'PENDING',decision:null,notes:null}
 const mock=vi.fn().mockResolvedValueOnce(ok({items:[entry],nextCursor:null})).mockResolvedValueOnce(ok({items:[review],nextCursor:null})).mockResolvedValueOnce(ok({members:[{issuer:'iss',subject:'new-reviewer'}],incomplete:false})).mockResolvedValueOnce(ok({...review,reviewerSubject:'new-reviewer'})).mockResolvedValueOnce(ok({items:[{...review,reviewerSubject:'new-reviewer'}],nextCursor:null}));vi.stubGlobal('fetch',mock);render(DesignArtifacts,{props})
 await fireEvent.click(await screen.findByRole('button',{name:'评审成果 登录原型'}));await fireEvent.click(await screen.findByRole('button',{name:'交接评审 reviewer'}));await fireEvent.click(screen.getByRole('button',{name:'搜索成果评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成果评审人 new-reviewer（iss）'}));await fireEvent.update(screen.getByLabelText('评审变更原因'),'人员变动');await fireEvent.click(screen.getByRole('button',{name:'确认交接评审'}));expect(await screen.findByText('评审已交接。')).toBeVisible();expect(JSON.parse(mock.mock.calls[3]![1].body as string)).toMatchObject({reviewerSubject:'new-reviewer',reason:'人员变动'})
})

it('finds a later local reviewer for a design review',async()=>{
 const entry={id:'d1',version:1,requirementId:'req',requirementVersion:2,title:'登录原型',url:'https://example.com/design',notes:'',actorSubject:'designer',actorIssuer:'iss',createdAt:'2026-11-20'},first={issuer:'iss',subject:'one',displayName:'小王'},later={issuer:'iss',subject:'two',displayName:'小李'}
 const mock=vi.fn(async(url:string)=>url.includes('/members/local-choices')?ok({members:[first,later],nextCursor:null}):url.includes('/members/choices')?ok({members:[first],incomplete:true}):url.endsWith('/reviews')?ok({items:[],nextCursor:null}):ok({items:[entry],nextCursor:null}));vi.stubGlobal('fetch',mock)
 render(DesignArtifacts,{props});await fireEvent.click(await screen.findByRole('button',{name:'评审成果 登录原型'}));await fireEvent.click(await screen.findByRole('button',{name:'发起成果评审'}));await fireEvent.click(screen.getByRole('button',{name:'搜索成果评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'查找更多本地评审人'}));await fireEvent.click(await screen.findByRole('button',{name:'选择成果评审人 小李（iss）'}));expect(screen.getByText('评审人：小李')).toBeVisible()
})
