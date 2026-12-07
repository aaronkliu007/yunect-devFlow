from pathlib import Path

root=Path(__file__).parent
s=(root/'devflow-desktop-v5.html').read_text(encoding='utf-8')
s=s.replace('<nav class="project-nav" id="project-nav" aria-label="项目导航" hidden>','<nav class="project-nav" id="project-nav" aria-label="项目导航" hidden><label class="project-picker"><span class="sr-only">当前项目</span><select id="project-context" aria-label="当前项目"></select></label>')
s=s.replace('</style>','''.project-picker{display:flex;align-items:center;max-width:290px;margin-right:5px;border-right:1px solid #e9edf2;padding-right:18px}.project-picker select{max-width:240px;min-width:0;border:0;background:#fff;color:#263b59;font-weight:600;padding:6px 20px 6px 0;text-overflow:ellipsis;cursor:pointer}.project-picker select:focus-visible{outline:2px solid #8db8ff;outline-offset:2px}.project-mode .main{padding-top:18px}.list-toolbar{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;padding:0 0 14px}.list-toolbar .toolbar{padding:0}.table .text-button{color:#344f74}.table .text-button:hover{color:#2e73f0}.project-nav{gap:21px}.project-nav button{white-space:nowrap}.project-nav{overflow-x:auto}'''+ '</style>',1)
s=s.replace("$('project-nav').hidden=!inProject;", "$('project-nav').hidden=!inProject;if(inProject){$('project-context').innerHTML=projectOptions(projectId,false);$('project-context').value=projectId;$('project-context').title=project(projectId).name;}")
s=s.replace("timeProject='',checkedWidgets", "timeProject='',itemSearch='',checkedWidgets")
s=s.replace("&&(page!=='bugs'||w.type==='缺陷')&&(!statusFilter", "&&(page!=='bugs'||w.type==='缺陷')&&(!itemSearch||(w.title+w.id).toLowerCase().includes(itemSearch.toLowerCase()))&&(!statusFilter")
s=s.replace('<div class="crumb">我的工作 / 工作台</div>','')
s=s.replace('<div class="crumb">项目 / 我的项目</div>','')
s=s.replace('<p>选择项目查看需求、工作项与交付进展</p>','')
s=s.replace('<div class="crumb">项目 / ${h(p.name)} / 概览</div>','')
s=s.replace('<div class="project-title"><div><h1>${h(p.name)}</h1><p class="muted">${h(p.type)} · ${h(p.state)}</p></div>', '<div class="project-title"><div><h1>交付概览</h1><p class="muted">${h(p.type)} · ${h(p.state)}</p></div>')
old_req='''<div class="crumb">项目 / ${h(project(projectId).name)} / 需求</div><div class="page-head"><div><h1>需求</h1></div><button class="btn primary" data-action="create-requirement">＋ 新建需求</button></div><div class="tabs"><button class="active">全部需求</button></div><div class="toolbar"><input class="input" id="req-search" value="${h(reqSearch)}" placeholder="搜索需求名称或编号" aria-label="搜索需求"><select class="select" id="req-status"><option value="">全部状态</option><option ${reqStatus==='研发中'?'selected':''}>研发中</option><option ${reqStatus==='待澄清'?'selected':''}>待澄清</option></select><button class="btn" data-action="clear-req">清除</button></div>'''
new_req='''<h1 class="sr-only">需求</h1><div class="list-toolbar"><div class="toolbar"><input class="input" id="req-search" value="${h(reqSearch)}" placeholder="搜索需求名称或编号" aria-label="搜索需求"><select class="select" id="req-status" aria-label="筛选需求状态"><option value="">全部状态</option><option ${reqStatus==='研发中'?'selected':''}>研发中</option><option ${reqStatus==='待澄清'?'selected':''}>待澄清</option></select><button class="btn" data-action="clear-req">清除</button></div><button class="btn primary" data-action="create-requirement">＋ 新建需求</button></div>'''
assert old_req in s
s=s.replace(old_req,new_req)
old_items='''<div class="crumb">项目 / ${h(project(projectId).name)} / ${page==='bugs'?'缺陷':'工作项'}</div><div class="page-head"><div><h1>${page==='bugs'?'缺陷':'工作项'}</h1></div><button class="btn primary" data-action="create-work">＋ 新建工作项</button></div><div class="tabs"><button class="active">全部${page==='bugs'?'缺陷':'工作项'}</button></div><div class="toolbar"><select class="select" id="status-filter"><option value="">全部状态</option>${['待处理','进行中','已阻塞','待验证','已完成'].map(s=>`<option ${statusFilter===s?'selected':''}>${s}</option>`).join('')}</select><button class="btn" data-action="clear-status">清除</button></div>'''
new_items='''<h1 class="sr-only">${page==='bugs'?'缺陷':'工作项'}</h1><div class="list-toolbar"><div class="toolbar"><input class="input" id="item-search" value="${h(itemSearch)}" placeholder="搜索标题或编号" aria-label="搜索工作项"><select class="select" id="status-filter" aria-label="筛选状态"><option value="">全部状态</option>${['待处理','进行中','已阻塞','待验证','已完成'].map(s=>`<option ${statusFilter===s?'selected':''}>${s}</option>`).join('')}</select><button class="btn" data-action="clear-status">清除</button></div><button class="btn primary" data-action="create-work">＋ 新建${page==='bugs'?'缺陷':'工作项'}</button></div>'''
assert old_items in s
s=s.replace(old_items,new_items)
s=s.replace('<div class="crumb">项目 / ${h(project(r.project).name)} / <button class="link" data-page="requirements">需求</button> / ${h(r.id)}</div>', '<p><button class="link" data-page="requirements">← 返回需求</button></p>')
s=s.replace('<div class="section-head"><h2>需求树与工作项</h2><button class="btn" data-action="split">＋ 分解工作项</button></div>', '<div class="list-toolbar" style="justify-content:flex-end;padding-top:16px"><button class="btn" data-action="split">＋ 分解工作项</button></div>')
s=s.replace('<div class="detail-content"><h3>变更历史</h3><p>', '<div class="detail-content"><p>')
s=s.replace('<div class="detail-content"><h3>测试与验收</h3><div class="empty">', '<div class="detail-content"><div class="empty">')
s=s.replace('<div class="crumb">我的工作 / 我的工时</div>', '')
s=s.replace('<div class="crumb">交付管理 / 概览</div>', '')
s=s.replace('<div class="crumb">${personal?\'我的工作\':\'项目 / \'+h(project(projectId).name)} / 统计</div>', '')
s=s.replace("if(id==='role-select'){", "if(id==='project-context'){projectId=e.target.value;statusFilter='';itemSearch='';reqSearch='';reqStatus='';if(page==='requirement')setPage('requirements');else setPage(page)}else if(id==='role-select'){")
s=s.replace("else if(action==='clear-status'){statusFilter='';render()}", "else if(action==='clear-status'){statusFilter='';itemSearch='';render()}")
s=s.replace("if(id==='home-search'||id==='req-search'){", "if(id==='home-search'||id==='req-search'||id==='item-search'){")
s=s.replace("if(id==='home-search')homeSearch=e.target.value;else reqSearch=e.target.value;", "if(id==='home-search')homeSearch=e.target.value;else if(id==='req-search')reqSearch=e.target.value;else itemSearch=e.target.value;")
s=s.replace('<span>共 ${list.length} 条</span><span>1 / 1 页</span>', '<span>共 ${list.length} 条</span>')
# The title itself opens detail, so avoid a second per-row link with the same action.
s=s.replace('''<td><button class="link" data-work="${h(w.id)}">查看</button></td></tr>`).join('')}''','''</tr>`).join('')}''',1)
s=s.replace('''<th>计划完成</th><th></th></tr></thead><tbody>${workRows(list,withProject)}''','''<th>计划完成</th></tr></thead><tbody>${workRows(list,withProject)}''',1)
s=s.replace('''<td><button class="link" data-req="${h(r.id)}">查看</button></td></tr>`).join('')}''','''</tr>`).join('')}''',1)
s=s.replace('''<th>计划完成</th><th></th></tr></thead><tbody>${list.map(r=>''','''<th>计划完成</th></tr></thead><tbody>${list.map(r=>''',1)
s=s.replace("else if(action==='create-work')createWorkDialog();", "else if(action==='create-work'){createWorkDialog();if(page==='bugs')$('new-type').value='缺陷'}")
(root/'devflow-desktop-v6.html').write_text(s,encoding='utf-8')
