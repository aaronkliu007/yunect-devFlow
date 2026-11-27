/* Shared density, statistics and project milestone design refinements. */
let metricSelection='', milestoneView='timeline', milestoneStatus='all', milestoneQuery='';
const milestones=[
 {id:1,project:'space',name:'需求评审完成',date:'2026-11-06',status:'已完成',version:'V1.2 交付版本',requirements:['REQ-00101'],items:[]},
 {id:2,project:'space',name:'核心功能联调',date:'2026-11-20',status:'计划中',version:'V1.2 交付版本',requirements:['REQ-00101'],items:['TASK-00128','BUG-00126']},
 {id:3,project:'space',name:'测试验收与发布',date:'2026-11-30',status:'计划中',version:'V1.2 交付版本',requirements:['REQ-00101'],items:['TASK-00123']}
];
v7Versions.forEach(v=>{if(!v.project)v.project='space'});
v7Pages.push('milestones');
const milestoneNav=document.createElement('button');milestoneNav.dataset.page='milestones';milestoneNav.textContent='里程碑';nav7.insertBefore(milestoneNav,nav7.querySelector('[data-page="iterations"]'));
const beforeMilestoneRender=render;
render=function(){if(page==='milestones'){main.innerHTML=milestonePage();return}beforeMilestoneRender()};
const beforeMetricProjectChange=setPage;
setPage=function(next){if(next!=='project-metrics'&&next!=='my-metrics')metricSelection='';beforeMetricProjectChange(next)};
metrics=function(personal){
 const all=work.filter(w=>personal?w.owner==='林晓':w.project===projectId);
 const statuses=[['待处理','待处理'],['进行中','进行中'],['阻塞中','已阻塞'],['已完成','已完成']];
 const visible=metricSelection?all.filter(w=>w.status===metricSelection):all;
 return `<h1 class="sr-only">${personal?'我的统计':'项目交付统计'}</h1><div class="compact-stats" aria-label="工作项状态统计">${statuses.map(([label,status])=>`<button class="compact-stat" type="button" data-metric-status="${status}" aria-pressed="${metricSelection===status}" title="筛选${label}工作项"><strong>${all.filter(x=>x.status===status).length}</strong><span>${label}</span></button>`).join('')}</div><div class="compact-list-head"><h2>工作项明细${metricSelection?' · '+h(metricSelection):''}</h2><div class="v7-actions">${metricSelection?'<button class="link" data-metric-clear>清除筛选</button>':''}<button class="link" data-action="metric-info">指标说明</button></div></div>${workTable(visible,personal)}`;
};
const oldProjectList=projectList,oldMyTime=myTime;
projectList=function(){return oldProjectList().replace('<div class="page-head"><div><h1>我的项目</h1></div></div>','<h1 class="sr-only">我的项目</h1>')};
myTime=function(){return oldMyTime().replace('<div class="page-head"><div><h1>我的工时</h1><p>2026 年 11 月 16 日 — 11 月 22 日</p></div><button class="btn primary" data-action="log-time">＋ 登记工时</button></div>','<h1 class="sr-only">我的工时</h1><div class="v7-toolbar"><span class="v8-key">2026 年 11 月 16 日 — 11 月 22 日</span><button class="btn primary" data-action="log-time">＋ 登记工时</button></div>')};
projectHome=function(){const p=project(projectId),items=work.filter(w=>w.project===p.id),open=items.filter(w=>w.status!=='已完成');return `<h1 class="sr-only">项目概览</h1><div class="compact-stats" aria-label="项目概况"><div class="compact-stat"><strong>${open.length}</strong><span>待处理事项</span></div><div class="compact-stat"><strong>${open.filter(w=>w.status==='进行中').length}</strong><span>进行中</span></div><div class="compact-stat"><strong>${open.filter(w=>w.status==='已阻塞').length}</strong><span>阻塞中</span></div><div class="compact-stat"><strong>${h(date(p.date))}</strong><span>计划交付</span></div></div><div class="two-columns"><section class="panel"><div class="compact-list-head"><h2>需要关注</h2><button class="link" data-page="items">查看工作项 →</button></div>${open.slice(0,3).map(w=>`<div class="list-row">${iconType(w.type)}<div><button class="text-button" data-work="${h(w.id)}" title="${h(w.title)}">${h(w.title)}</button><small>${h(w.id)} · ${h(w.owner)} · ${date(w.date)}</small></div>${badge(w.status)}</div>`).join('')||v8Empty('暂无待处理事项')}</section><section class="panel"><h2>项目背景</h2><div class="info-grid"><div><label>项目经理</label>${h(p.owner)}</div><div><label>技术负责人</label>${h(p.lead)}</div><div><label>项目类型</label>${h(p.type)}</div><div><label>项目状态</label>${h(p.state)}</div></div></section></div>`};
const dayMs=86400000;
function timelineDay(value){return Math.floor(Date.parse(value+'T00:00:00Z')/dayMs)}
function timelineDate(day){return new Date(day*dayMs).toISOString().slice(0,10)}
function milestoneRoadmap(list){
 const first=timelineDay(list[0].date),last=timelineDay(list[list.length-1].date),start=first-4,end=last+5,days=Math.max(1,end-start),width=Math.max(960,main.clientWidth-290,days*30),scale=width/days,lanes=[];
 const events=list.map(m=>{const x=(timelineDay(m.date)-start)*scale;let lane=lanes.findIndex(right=>x>=right+14);if(lane<0)lane=lanes.length;lanes[lane]=x+210;return {m,x,lane}});
 let ticks='';const step=days>90?30:7;for(let d=start;d<=end;d+=step){let x=(d-start)*scale;ticks+=`<div class="roadmap-tick" style="left:${x}px"><span>${timelineDate(d)}</span></div>`}
 return `<div class="roadmap-scroll" tabindex="0" role="region" aria-label="里程碑横向时间轴"><div class="roadmap-track" style="width:${width+240}px;height:${110+lanes.length*116}px"><div class="roadmap-axis" style="width:${width}px"></div>${ticks}${events.map(({m,x,lane})=>`<span class="roadmap-dot ${m.status==='已完成'?'is-done':''}" style="left:${x}px" aria-hidden="true"></span><article class="roadmap-card" style="left:${x}px;top:${72+lane*116}px"><time>${h(m.date)}</time><div class="roadmap-title"><button class="text-button" data-milestone-open="${m.id}" title="${h(m.name)}">${h(m.name)}</button>${badge(m.status)}</div>${m.version?`<button class="link roadmap-version" data-milestone-version="${h(m.version)}" title="${h(m.version)}">${h(m.version)}</button>`:'<span class="roadmap-unset">未关联版本</span>'}</article>`).join('')}</div></div>`;
}
function milestonePage(){
 const list=milestones.filter(m=>m.project===projectId&&(milestoneStatus==='all'||m.status===milestoneStatus)&&(!milestoneQuery||m.name.toLowerCase().includes(milestoneQuery.toLowerCase()))).sort((a,b)=>a.date.localeCompare(b.date));
 const toolbar=`<div class="milestone-bar"><div class="milestone-filters"><input class="input" id="milestone-query" value="${h(milestoneQuery)}" placeholder="搜索里程碑" aria-label="搜索里程碑"><select class="select" id="milestone-status" aria-label="里程碑状态"><option value="all">全部状态</option>${['计划中','已完成','已取消'].map(x=>`<option ${milestoneStatus===x?'selected':''}>${x}</option>`).join('')}</select><button class="btn" data-milestone-action="search">搜索</button><button class="btn" data-milestone-action="reset">清除</button></div><div class="v7-actions"><div class="milestone-switch" role="group" aria-label="里程碑视图"><button data-milestone-view="timeline" aria-pressed="${milestoneView==='timeline'}">路线图</button><button data-milestone-view="list" aria-pressed="${milestoneView==='list'}">列表</button></div><button class="btn primary" data-milestone-action="create">＋ 新建里程碑</button></div></div>`;
 if(!list.length)return `<h1 class="sr-only">里程碑</h1>${toolbar}<div class="empty">没有符合条件的里程碑</div>`;
 let body=milestoneView==='list'?v7Table(['里程碑','计划日期','状态','关联版本'],list.map(m=>`<tr><td><button class="v7-full" data-milestone-open="${m.id}" title="${h(m.name)}">${h(m.name)}</button></td><td>${h(m.date)}</td><td>${badge(m.status)}</td><td>${m.version?`<button class="link" data-milestone-version="${h(m.version)}">${h(m.version)}</button>`:'—'}</td></tr>`)):milestoneRoadmap(list);
 return `<h1 class="sr-only">里程碑</h1>${toolbar}${body}`;
}
function milestoneEdit(id){
 let m=milestones.find(x=>x.id===id&&x.project===projectId),versions=v7Versions.filter(x=>x.project===projectId);let fields=`<div class="v8-dialog-fields">${v8Field('里程碑名称','milestone-name',m?.name||'')}${v8Field('计划日期','milestone-date',m?.date||'','date')}<label>关联版本<select id="milestone-version"><option value="">暂不关联</option>${versions.map(v=>`<option value="${h(v.name)}" ${m?.version===v.name?'selected':''}>${h(v.name)}</option>`).join('')}</select></label>${m?v8Select('状态','milestone-edit-status',['计划中','已完成','已取消']):''}</div><p id="milestone-error" class="priority-high" role="alert"></p>`;
 modal(m?'编辑里程碑':'新建里程碑',fields,`<button class="btn" data-modal-close>取消</button><button class="btn primary" data-milestone-save="${m?m.id:'new'}">保存</button>`);$('modal').dataset.mode='milestone';if(m)$('milestone-edit-status').value=m.status;
}
function milestoneDetail(id){
 const m=milestones.find(x=>x.id===id&&x.project===projectId);if(!m)return;
 const req=m.requirements.map(id=>requirements.find(x=>x.id===id&&x.project===projectId)).filter(Boolean),items=m.items.map(id=>work.find(x=>x.id===id&&x.project===projectId)).filter(Boolean);
 modal(m.name,`<div class="v8-info"><div><span>计划日期</span><strong>${h(m.date)}</strong></div><div><span>状态</span><strong>${h(m.status)}</strong></div><div><span>关联版本</span><strong>${m.version?`<button class="link" data-milestone-version="${h(m.version)}">${h(m.version)}</button>`:'未关联'}</strong></div></div><section class="v8-section"><h2>关联需求</h2>${req.length?req.map(r=>`<div class="v8-record"><div><button class="text-button" data-milestone-req="${h(r.id)}">${h(r.title)}</button><small>${h(r.id)}</small></div></div>`).join(''):v8Empty('暂无关联需求')}</section><section class="v8-section"><h2>关联工作项</h2>${items.length?items.map(w=>`<div class="v8-record"><div><button class="text-button" data-milestone-work="${h(w.id)}">${h(w.title)}</button><small>${h(w.id)}</small></div>${badge(w.status)}</div>`).join(''):v8Empty('暂无关联工作项')}</section>`,`<button class="btn" data-modal-close>关闭</button><button class="btn primary" data-milestone-edit="${m.id}">编辑</button>`);$('modal').dataset.mode='milestone-detail';
}
document.addEventListener('click',e=>{
 const el=e.target.closest('[data-metric-status],[data-metric-clear],[data-milestone-view],[data-milestone-action],[data-milestone-open],[data-milestone-edit],[data-milestone-save],[data-milestone-req],[data-milestone-work],[data-milestone-version]');if(!el)return;e.stopImmediatePropagation();
 if(el.dataset.metricStatus!==undefined){metricSelection=metricSelection===el.dataset.metricStatus?'':el.dataset.metricStatus;render()}
 else if(el.hasAttribute('data-metric-clear')){metricSelection='';render()}
 else if(el.dataset.milestoneView){milestoneView=el.dataset.milestoneView;render()}
 else if(el.dataset.milestoneAction==='search'){milestoneQuery=$('milestone-query').value.trim();milestoneStatus=$('milestone-status').value;render()}
 else if(el.dataset.milestoneAction==='reset'){milestoneQuery='';milestoneStatus='all';render()}
 else if(el.dataset.milestoneAction==='create')milestoneEdit(null);
 else if(el.dataset.milestoneOpen)milestoneDetail(Number(el.dataset.milestoneOpen));
 else if(el.dataset.milestoneEdit){$('modal').close();milestoneEdit(Number(el.dataset.milestoneEdit))}
 else if(el.dataset.milestoneSave){let name=$('milestone-name').value.trim(),day=$('milestone-date').value,version=$('milestone-version').value;if(!name||!day){$('milestone-error').textContent='请填写名称和计划日期';return}let m=milestones.find(x=>x.id===Number(el.dataset.milestoneSave)&&x.project===projectId);if(m){m.name=name;m.date=day;m.status=$('milestone-edit-status').value;m.version=version}else milestones.push({id:Math.max(0,...milestones.map(x=>x.id))+1,project:projectId,name,date:day,status:'计划中',version,requirements:[],items:[]});$('modal').close();render();showToast('已保存')}
 else if(el.dataset.milestoneReq){$('modal').close();currentReq=el.dataset.milestoneReq;v8RequirementTab='detail';setPage('requirement')}
 else if(el.dataset.milestoneWork){$('modal').close();setPage('items');openDrawer(el.dataset.milestoneWork)}
 else if(el.dataset.milestoneVersion){if($('modal').open)$('modal').close();setPage('versions');v8ActivateVersion(el.dataset.milestoneVersion);v8VersionTab='scope';render()}
},true);
document.addEventListener('keydown',e=>{if(e.key==='Enter'&&e.target.id==='milestone-query'){e.preventDefault();milestoneQuery=e.target.value.trim();milestoneStatus=$('milestone-status').value;render()}});
let roadmapResizeTimer;window.addEventListener('resize',()=>{clearTimeout(roadmapResizeTimer);roadmapResizeTimer=setTimeout(()=>{if(page==='milestones'&&milestoneView==='timeline'){const left=document.querySelector('.roadmap-scroll')?.scrollLeft||0;render();const scroll=document.querySelector('.roadmap-scroll');if(scroll)scroll.scrollLeft=left}},120)});
render();
