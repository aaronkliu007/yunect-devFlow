/* V7 extends the V6 prototype; all state stays in the current browser session. */
const v7Pages = ['tests', 'iterations', 'versions', 'weekly', 'settings'];
let v7Tab = 'cases', v7Delivery = 'work', v7Settings = 'workflow', v7Query = '', v7DialogKind = '';
const v7Cases = [
  {id:'CASE-00126',title:'已授权用户访问数据目录',owner:'王荣',status:'待执行',result:'—'},
  {id:'CASE-00127',title:'未授权用户访问受限数据',owner:'杨凡',status:'待执行',result:'—'},
  {id:'CASE-00128',title:'身份核验异常时显示提示',owner:'王荣',status:'已执行',result:'通过'}
];
const v7Plans = [{name:'11 月交付验收测试',status:'执行中',owner:'杨凡',date:'11 / 27'}, {name:'接口回归测试',status:'草稿',owner:'王荣',date:'12 / 02'}];
const v7Iterations = [{name:'Sprint 12 · 交付联调',status:'进行中',start:'11 / 16',end:'11 / 27'}, {name:'Sprint 13 · 验收准备',status:'规划中',start:'11 / 30',end:'12 / 11'}];
const v7Versions = [{name:'V1.2 交付版本',status:'进行中',date:'11 / 30'}, {name:'V1.3 验收版本',status:'规划中',date:'12 / 18'}];
Object.assign(widgetNames, {'requirement-acceptance':'待验收需求','test-assignments':'待执行测试','test-reviews':'待评审测试','release-reviews':'待评审版本','weekly-reports':'待提交周报','design-reviews':'待评审设计'});
const v7Home = home;
home = function() {
 const widgets = [
  ['requirement-acceptance','待验收需求','客户身份认证与授权管理','REQ-00101','requirements'],
  ['test-assignments','待执行测试','未授权用户访问受限数据','CASE-00127','tests'],
  ['test-reviews','待评审测试','接口回归测试','测试计划','tests'],
  ['release-reviews','待评审版本','V1.2 交付版本','版本评审','versions'],
  ['weekly-reports','待提交周报','数据空间交付项目','11 / 16 - 11 / 22','weekly'],
  ['design-reviews','待评审设计','身份核验页面','设计评审','requirements']
 ];
 const workGroups=[['blocked','阻塞事项',w=>w.status==='已阻塞'],['upcoming','近期到期',w=>w.owner==='林晓'&&!!w.date&&w.status!=='已完成'],['verification','待验证缺陷',w=>w.type==='缺陷'&&w.status==='待验证'],['initiated','我发起的事项',w=>w.author==='林晓']];
 const extraWork=workGroups.filter(g=>checkedWidgets.includes(g[0])).map(([key,label,filter])=>{const list=work.filter(filter).slice(0,4);return `<section class="v7-section"><h2>${label}</h2>${list.length?list.map(w=>`<div class="list-row"><div><button class="text-button" data-work="${h(w.id)}">${h(w.title)}</button><small>${h(w.id)} · ${h(project(w.project)?.name)}</small></div>${badge(w.status)}</div>`).join(''):'<div class="empty">暂无事项</div>'}</section>`}).join('');
 const timeWidget=checkedWidgets.includes('hours')?`<section class="v7-section"><h2>本周工时</h2><div class="list-row"><div><strong>${weeklyHours().reduce((n,x)=>n+x.hours,0)} 小时</strong></div><button class="link" data-page="my-time">查看工时 →</button></div></section>`:'';
 return v7Home()+extraWork+timeWidget+widgets.filter(x=>checkedWidgets.includes(x[0])).map(x=>`<section class="v7-section"><h2>${x[1]}</h2><div class="list-row"><div><button class="text-button" data-page="${x[4]}">${x[2]}</button><small>${x[3]} · 数据空间交付项目</small></div></div></section>`).join('');
};
const nav7 = $('project-nav');
const metricsLink = nav7.querySelector('[data-page="project-metrics"]');
for (const [id, label] of [['tests','测试'],['iterations','迭代'],['versions','版本'],['weekly','周报'],['settings','项目设置']]) {
  const b = document.createElement('button'); b.dataset.page = id; b.textContent = label; nav7.insertBefore(b, metricsLink);
}
document.querySelector('.preview-mark')?.remove();
const v7SearchButton=document.createElement('button');v7SearchButton.type='button';v7SearchButton.className='btn';v7SearchButton.dataset.v7Action='global-search';v7SearchButton.textContent='⌕ 搜索';v7SearchButton.setAttribute('aria-label','搜索需求、任务、缺陷和用例');document.querySelector('.header-right').prepend(v7SearchButton);
const originalRender = render;
const originalSetPage = setPage;
setPage = function(next) {
  if (!v7Pages.includes(next)) { v7Query=''; return originalSetPage(next); }
  page=next; $('workspace').classList.add('project-mode'); nav7.hidden=false;
  $('project-context').innerHTML=projectOptions(projectId,false); $('project-context').value=projectId;
  document.querySelectorAll('.header-nav button').forEach(b=>b.classList.toggle('active', b.dataset.page==='projects'));
  nav7.querySelectorAll('button').forEach(b=>b.classList.toggle('active',b.dataset.page===next));
  render(); window.scrollTo(0,0);
};
render = function() {
  if (page==='tests') main.innerHTML=v7Tests();
  else if (page==='iterations') main.innerHTML=v7List('iterations');
  else if (page==='versions') main.innerHTML=v7List('versions');
  else if (page==='weekly') main.innerHTML=v7Weekly();
  else if (page==='settings') main.innerHTML=v7ProjectSettings();
  else if (page==='delivery') main.innerHTML=v7DeliveryPage();
  else originalRender();
};
function v7Tabs(items, current, attr='tab') { return `<div class="v7-tabs" role="tablist">${items.map(([id,label])=>`<button type="button" role="tab" aria-selected="${current===id}" data-v7-${attr}="${id}">${label}</button>`).join('')}</div>`; }
function v7Tool(placeholder,action,label) { return `<div class="v7-toolbar"><div class="v7-filters"><input class="input v7-search" id="v7-query" value="${h(v7Query)}" placeholder="${placeholder}" aria-label="${placeholder}"><button class="btn" data-v7-action="search">搜索</button><button class="btn" data-v7-action="reset">清除</button></div><div class="v7-actions"><button class="btn primary" data-v7-action="${action}">＋ ${label}</button></div></div>`; }
function v7Table(headers, rows) { return `<div class="table-wrap"><table class="v7-table"><thead><tr>${headers.map(x=>`<th>${x}</th>`).join('')}</tr></thead><tbody>${rows.join('')}</tbody></table></div>${rows.length?'':'<div class="empty">暂无数据</div>'}<div class="table-footer">共 ${rows.length} 条</div>`; }
function v7Tests() {
  let tabs=v7Tabs([['cases','测试用例'],['plans','测试计划']],v7Tab);
  if(v7Tab==='plans') {let rows=v7Plans.filter(x=>x.name.includes(v7Query)).map(x=>`<tr><td><button class="v7-full" data-v7-detail="plan">${h(x.name)}</button></td><td>${badge(x.status)}</td><td>${h(x.owner)}</td><td>${h(x.date)}</td></tr>`);return `<h1 class="sr-only">测试</h1>${tabs}${v7Tool('搜索计划','new-plan','新建测试计划')}${v7Table(['计划','状态','负责人','计划完成'],rows)}`;}
  let rows=v7Cases.filter(x=>(x.id+x.title).toLowerCase().includes(v7Query.toLowerCase())).map(x=>`<tr><td><button class="v7-full" data-v7-detail="${h(x.id)}">${h(x.title)}</button><span class="v7-code">${h(x.id)}</span></td><td>${badge(x.status)}</td><td>${h(x.owner)}</td><td>${h(x.result)}</td></tr>`);
  return `<h1 class="sr-only">测试</h1>${tabs}${v7Tool('搜索用例标题或编号','new-case','新建用例')}${v7Table(['用例','状态','负责人','最近结果'],rows)}`;
}
function v7List(kind) {
  const isIteration=kind==='iterations', list=isIteration?v7Iterations:v7Versions;
  const rows=list.filter(x=>x.name.includes(v7Query)).map(x=>`<tr><td><button class="v7-full" data-v7-detail="${kind}">${h(x.name)}</button></td><td>${badge(x.status)}</td>${isIteration?`<td>${h(x.start)}</td><td>${h(x.end)}</td>`:`<td>${h(x.date)}</td>`}</tr>`);
  return `<h1 class="sr-only">${isIteration?'迭代':'版本'}</h1>${v7Tool(isIteration?'搜索迭代':'搜索版本',isIteration?'new-iteration':'new-version',isIteration?'新建迭代':'新建版本')}${v7Table(isIteration?['迭代','状态','开始日期','结束日期']:['版本','状态','计划日期'],rows)}`;
}
function v7Weekly() {return `<h1 class="sr-only">周报</h1><div class="v7-toolbar"><div class="v7-filters"><select class="select" aria-label="周期"><option>最近周期</option><option>历史周期</option></select><button class="btn" data-v7-action="weekly-filter">查询</button></div><button class="btn primary" data-v7-action="weekly-create">生成周报</button></div><div class="v7-cards"><div class="v7-card"><span>当前周期</span><strong>11 / 16 - 11 / 22</strong></div><div class="v7-card"><span>快照状态</span><strong>已生成</strong></div><div class="v7-card"><span>周报状态</span><strong>待提交</strong></div><div class="v7-card"><span>待处理行动项</span><strong>2</strong></div></div>${v7Table(['周期','负责人','快照','状态'],[`<tr><td><button class="v7-full" data-v7-detail="weekly">2026 / 11 / 16 - 11 / 22</button></td><td>林晓</td><td>已生成</td><td>${badge('待处理')}</td></tr>`])}`;}
function v7ProjectSettings() {
 const groups=[['workflow','工作流'],['repositories','代码仓库'],['time','工时规则'],['baseline','项目基线']];
 let content={workflow:`<h2>状态流转</h2><div class="v7-info"><div><span>任务</span><strong>待处理 → 进行中 → 已完成</strong></div><div><span>缺陷</span><strong>待处理 → 进行中 → 待验证 → 已完成</strong></div></div>`,repositories:`<h2>代码仓库</h2>${v7Table(['仓库','平台','地址'],['<tr><td>数据空间服务</td><td>GitLab</td><td>gitlab / data-space</td></tr>'])}`,time:`<h2>工时规则</h2><div class="v7-info"><div><span>工时登记</span><strong>按工作项登记</strong></div><div><span>周期锁定</span><strong>未锁定</strong></div></div>`,baseline:`<h2>项目基线</h2><div class="v7-info"><div><span>初始基线</span><strong>240 人天</strong></div><div><span>当前基线</span><strong>260 人天</strong></div><div><span>调整台账</span><strong>1 条</strong></div></div>`}[v7Settings];
 return `<h1 class="sr-only">项目设置</h1><div class="v7-settings"><nav class="v7-settings-nav" aria-label="项目设置">${groups.map(([id,label])=>`<button type="button" aria-selected="${v7Settings===id}" data-v7-settings="${id}">${label}</button>`).join('')}</nav><section class="v7-section">${content}<div style="margin-top:20px"><button class="btn" data-v7-detail="settings">查看详情</button></div></section></div>`;
}
function v7DeliveryPage() {
 let tabs=[['work','工作项'],['requirements','需求'],['quality','测试执行'],['time','登记工时'],['weekly','周报'],['actions','行动项'],['snapshots','快照'],['baseline','基线']];
 let labels={work:['工作项','处理中','已阻塞','已完成'],requirements:['需求','规划中','进行中','待验收'],quality:['测试执行','待执行','通过','未通过'],time:['登记工时','本周工时','涉及项目','待审批'],weekly:['周报','应提交','已提交','待提交'],actions:['行动项','待处理','已完成','已逾期'],snapshots:['快照','人员容量','项目容量','周报快照'],baseline:['基线','已建立','关注中','待入账']};
 let l=labels[v7Delivery];return `<h1 class="sr-only">交付管理</h1>${v7Tabs(tabs,v7Delivery,'delivery')}<div class="v7-toolbar"><div class="v7-filters"><select class="select" aria-label="项目范围"><option>全部项目</option><option>数据空间交付项目</option><option>统一平台升级</option></select><select class="select" aria-label="统计周期"><option>本周</option><option>本月</option></select><button class="btn" data-v7-action="delivery-filter">查询</button></div></div><div class="v7-cards">${l.slice(1).map((x,i)=>`<div class="v7-card"><span>${x}</span><strong>${[8,3,1][i]}</strong></div>`).join('')}</div><div class="v7-section"><h2>项目明细</h2>${v7Table(['项目',l[1],l[2],l[3]],projects.map((p,i)=>`<tr><td><button class="v7-full" data-project="${h(p.id)}">${h(p.name)}</button></td><td>${5-i}</td><td>${2-i}</td><td>${i}</td></tr>`))}</div>`;
}
function v7Dialog(kind) {
 const names={'new-case':'新建用例','new-plan':'新建测试计划','new-iteration':'新建迭代','new-version':'新建版本','weekly-create':'生成周报'};
 let name=names[kind];if(!name)return;v7DialogKind=kind;
 if(kind==='weekly-create'){modal(name,'<div class="field"><label>周报周期</label><select class="select"><option>2026 / 11 / 16 - 11 / 22</option></select></div><div class="field"><label>数据来源</label><input class="input" value="已生成的周期快照" readonly></div>');}
 else modal(name,`<div class="field"><label for="v7-name">${name.replace('新建','')}名称</label><input class="input" id="v7-name" maxlength="100"></div><div class="field"><label for="v7-note">说明</label><textarea id="v7-note" rows="4"></textarea></div>`);
 $('modal').dataset.mode='v7';
}
function v7SearchResults(query) {
 const q=query.trim().toLowerCase();if(!q)return '<div class="empty">输入标题或编号搜索</div>';
 const results=[...requirements.map(r=>({type:'需求',id:r.id,title:r.title,project:r.project})),...work.map(w=>({type:w.type,id:w.id,title:w.title,project:w.project})),...v7Cases.map(c=>({type:'测试用例',id:c.id,title:c.title,project:'space'}))].filter(x=>(x.id+x.title).toLowerCase().includes(q));
 return results.length?results.map(x=>`<div class="list-row"><span class="type">${h(x.type)}</span><div><button class="text-button" data-v7-search-result="${h(x.id)}" data-v7-project="${h(x.project)}">${h(x.title)}</button><small>${h(x.id)} · ${h(project(x.project)?.name)}</small></div></div>`).join(''):'<div class="empty">没有找到匹配的结果</div>';
}
document.addEventListener('click',e=>{
 if(e.target.closest('[data-action="modal-submit"]') && $('modal').dataset.mode==='v7') {
   e.stopImmediatePropagation();
   if(v7DialogKind==='weekly-create') { $('modal').close(); showToast('已生成周报草稿'); return; }
   const name=$('v7-name')?.value.trim(); if(!name){$('v7-name')?.focus();return;}
   if(v7DialogKind==='new-case')v7Cases.unshift({id:`CASE-${String(v7Cases.length+129).padStart(5,'0')}`,title:name,owner:'林晓',status:'待执行',result:'—'});
   else if(v7DialogKind==='new-plan')v7Plans.unshift({name,status:'草稿',owner:'林晓',date:'—'});
   else if(v7DialogKind==='new-iteration')v7Iterations.unshift({name,status:'规划中',start:'—',end:'—'});
   else if(v7DialogKind==='new-version')v7Versions.unshift({name,status:'规划中',date:'—'});
   $('modal').close();render();showToast('已创建');return;
 }
 const el=e.target.closest('[data-v7-tab],[data-v7-delivery],[data-v7-settings],[data-v7-action],[data-v7-detail],[data-v7-search-result]');if(!el)return;
 if(el.dataset.v7SearchResult){let id=el.dataset.v7SearchResult;projectId=el.dataset.v7Project;$('modal').close();if(id.startsWith('REQ-')){currentReq=id;reqTab='detail';setPage('requirement')}else if(id.startsWith('CASE-')){v7Tab='cases';v7Query=id;setPage('tests')}else{setPage('items');openDrawer(id)}return;}
 if(el.dataset.v7Tab){v7Tab=el.dataset.v7Tab;v7Query='';render();}
 else if(el.dataset.v7Delivery){v7Delivery=el.dataset.v7Delivery;render();}
 else if(el.dataset.v7Settings){v7Settings=el.dataset.v7Settings;render();}
 else if(el.dataset.v7Detail){
   let item=v7Cases.find(c=>c.id===el.dataset.v7Detail), key=el.dataset.v7Detail, title=el.textContent.trim();
   let content=item?`<div class="v7-detail"><div><h3>测试步骤</h3><p>1. 准备测试账号和授权数据</p><p>2. 按权限访问数据目录</p><h3>预期结果</h3><p>系统展示与权限一致的数据。</p></div><div class="v7-info"><div><span>编号</span><strong>${h(item.id)}</strong></div><div><span>负责人</span><strong>${h(item.owner)}</strong></div><div><span>状态</span><strong>${h(item.status)}</strong></div></div></div>`:
    key==='plan'?'<div class="v7-info"><div><span>负责人</span><strong>杨凡</strong></div><div><span>关联用例</span><strong>3 条</strong></div><div><span>执行结果</span><strong>1 已通过 · 2 待执行</strong></div></div>':
    key==='iterations'?'<div class="v7-info"><div><span>状态</span><strong>进行中</strong></div><div><span>关联需求</span><strong>2 条</strong></div><div><span>工作项</span><strong>5 条</strong></div></div>':
    key==='versions'?'<div class="v7-info"><div><span>状态</span><strong>进行中</strong></div><div><span>计划日期</span><strong>11 / 30</strong></div><div><span>发布评审</span><strong>待发起</strong></div></div>':
    key==='weekly'?'<div class="v7-info"><div><span>周期</span><strong>11 / 16 - 11 / 22</strong></div><div><span>数据快照</span><strong>已生成</strong></div><div><span>本周进展</span><strong>完成身份核验接口联调</strong></div><div><span>风险与行动项</span><strong>2 项待跟进</strong></div></div>':
    '<div class="v7-info"><div><span>配置范围</span><strong>当前项目</strong></div><div><span>权限</span><strong>项目管理员</strong></div></div>';
   modal(item?item.title:title,content,'<button class="btn" data-modal-close>关闭</button>');$('modal').dataset.mode='v7-detail';
 }
 else if(el.dataset.v7Action==='global-search'){modal('搜索',`<input class="input" id="v7-global-query" placeholder="搜索标题或编号" aria-label="搜索标题或编号"><div id="v7-global-results" aria-live="polite">${v7SearchResults('')}</div>`,'<button class="btn" data-modal-close>关闭</button>');$('modal').dataset.mode='v7-search';$('v7-global-query').focus();}
 else if(el.dataset.v7Action==='search'){v7Query=$('v7-query').value.trim();render();}
 else if(el.dataset.v7Action==='reset'){v7Query='';render();}
 else if(['weekly-filter','delivery-filter'].includes(el.dataset.v7Action)){showToast('筛选已应用');}
 else v7Dialog(el.dataset.v7Action);
},true);
document.addEventListener('keydown',e=>{if(e.key==='Enter'&&e.target.id==='v7-query'){e.preventDefault();v7Query=e.target.value.trim();render();}});
document.addEventListener('input',e=>{if(e.target.id==='v7-global-query')$('v7-global-results').innerHTML=v7SearchResults(e.target.value);});
setPage(page);
