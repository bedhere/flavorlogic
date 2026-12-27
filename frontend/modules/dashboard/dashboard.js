/* ============================================================
   研发工作台：汇总配方、分析任务、知识推荐与（管理员）平台统计
   ============================================================ */
FL.view(function ($, FL) {
  'use strict';

  FL.start({}, function (user) {
    FL.layout({
      active: 'dashboard',
      title: '研发工作台',
      subtitle: '跟进试产、比较配方，记录每一批的调整依据。',
      crumb: '研发工作区 / <strong>工作台</strong>',
      actions: '<a class="secondary-btn" href="' + FL.ctx + '/modules/analysis/analysis-history.html">分析历史</a>' +
        '<a class="primary-btn" href="' + FL.ctx + '/modules/recipe/recipe-edit.html">＋ 新建配方</a>',
      content: FL.loading('正在加载工作台数据…')
    });
    load();
  });

  function load() {
    FL.dashboardApi.getDashboard('').then(render)['catch'](function (err) {
      $('#pageBody').html(FL.empty('工作台数据加载失败', err.message));
    });
  }

  function render(data) {
    var s=data.workflow || {}, pending=(s.untried||0)+(s.undecided||0);
    var progress=[['待试产',s.untried],['待决策',s.undecided],['已转下一版',s.iterated],['其中已采纳',s.adopted]];
    var html='<div class="work-grid"><div class="work-main">';
    if (!data.recipeCount) {
      html+='<section class="first-recipe"><div><span>第一次使用</span><h2>从一杯柠檬饮开始</h2>'+
        '<p>拖动糖量，看成本和甜度一起变化。确认后可以把这份示例存进自己的配方库。</p>'+
        '<a class="primary-btn" href="../public/guide.html">跟着做一次 →</a></div></section>';
    } else {
      html+='<section class="work-progress"><div class="work-strip"><h2>研发进度</h2><span>'+FL.escape(data.recipeCount)+' 份配方 · '+FL.escape(s.completed||0)+' 次完成分析</span></div>'+
        '<div class="work-counts">'+progress.map(function (entry) {
          return '<div><small>'+entry[0]+'</small><strong>'+FL.escape(entry[1]||0)+'</strong></div>';
        }).join('')+'</div></section>';
    }
    if (pending || data.recipeCount) html+=queuePanel(s,pending);
    if (data.recipeCount) html+=recentRecipes(data);
    html+='</div><div class="work-side"><div id="dashAssistant"></div>'+
      panel('食品数据','<a href="../reference/reference.html" class="link-btn">进入数据中心 →</a>',
        '<div class="work-catalog"><b>'+Number(data.foodCount||0).toLocaleString('zh-CN')+' 条</b><span>USDA 食品参考</span></div>'+
        '<form id="dashSearch" action="../reference/reference.html" class="rd-search">'+
        '<input type="search" name="q" aria-label="查找食品数据" placeholder="示例：柠檬汁" maxlength="100" required />'+
        '<button class="secondary-btn">查询</button></form>'+
        '<a href="../reference/reference.html#links" class="link-btn">查看原料匹配</a>')+
      ((data.latestArticles||[]).length ? latestArticles(data) : '')+'</div></div>';
    if (data.isAdmin && data.platform) {
      html+='<details class="rd-detail work-admin"><summary>团队与管理记录</summary>'+
        '<div class="app-grid">'+platformPanel(data.platform)+operationLogs(data.operationLogs)+'</div></details>';
    }
    html+='<p class="rd-footnote">风味属性含预设值，营养按原料净重估算。请结合实际来料和试产验证。</p>';
    $('#pageBody').html(html);
    FL.assistant.mount('#dashAssistant',{compact:true,narrow:true});
  }

  function queuePanel(s,pending) {
    var list=(s.queue||[]).map(function (t) {
      var untried=t.trialResult==='NOT_TRIED';
      var status={PASSED:'通过，待采纳',PARTIAL:'部分达成',FAILED:'未通过，待调整',NOT_TRIED:'待试产'}[t.trialResult]||'待处理';
      return '<a class="queue-line" href="../analysis/analysis-result.html?taskId='+encodeURIComponent(t.id)+(untried?'':'#feedbackPanel')+'">'+
        '<div><strong>'+FL.escape(t.taskName)+'</strong><span>#'+FL.escape(t.id)+' · '+FL.escape(FL.goalText(t.goalType))+' · '+FL.escape(FL.fmtDate(t.date))+'</span></div>'+
        '<span class="queue-state">'+status+'</span><b>→</b></a>';
    }).join('');
    return panel('待处理 · '+pending,'<a href="../analysis/analysis-history.html" class="link-btn">全部分析 →</a>',
      list || '<div class="panel-body"><p class="rd-muted">当前没有待跟进的试产记录。</p><a class="link-btn" href="../analysis/analysis-run.html">选择配方，发起对比 →</a></div>',true);
  }

  function recentRecipes(data) {
    var rows = (data.recentRecipes || []).map(function (recipe) {
      return '<tr>' +
        '<td><strong>' + FL.escape(recipe.name) + '</strong><br /><span style="color:var(--muted)">' +
        FL.escape(recipe.productType || '未填写产品类型') + '</span></td>' +
        '<td>' + FL.escape(recipe.itemCount === null || recipe.itemCount === undefined ? '—' : recipe.itemCount + ' 项配料') + '</td>' +
        '<td>' + FL.escape(FL.fmtDate(recipe.updatedAt)) + '</td>' +
        '<td class="row-actions">' +
        '<a class="link-btn" href="' + FL.ctx + '/modules/recipe/recipe-edit.html?id=' + recipe.id + '">编辑配料</a>' +
        '<a class="link-btn" href="' + FL.ctx + '/modules/analysis/analysis-run.html?recipeId=' + recipe.id + '">发起分析</a>' +
        '</td></tr>';
    }).join('');
    var body = rows
      ? '<div class="table-wrap"><table><thead><tr><th>配方名称</th><th>配料</th><th>最近修改</th><th>操作</th></tr></thead><tbody>' + rows + '</tbody></table></div>'
      : FL.empty('还没有配方', '先录入一份基准配方，系统才能计算风味偏移。');
    return panel('最近配方', '<a class="link-btn" href="' + FL.ctx + '/modules/recipe/recipes.html">配方库 →</a>', body, true);
  }

  function latestArticles(data) {
    var items = (data.latestArticles || []).map(function (article) {
      return '<a class="side-link" href="' + FL.ctx + '/modules/article/article-detail.html?id=' + article.id + '" style="flex-direction:column;align-items:flex-start;gap:3px;padding:11px;min-height:auto">' +
        '<strong style="font-size:12.5px">' + FL.escape(article.title) + '</strong>' +
        '<span style="color:var(--muted);font-size:11px">' + FL.escape(article.categoryName || '未分类') + ' · ' + FL.escape(FL.fmtDate(article.publishedAt || article.createdAt)) + '</span></a>';
    }).join('');
    return panel('最新研发知识', '<a class="link-btn" href="' + FL.ctx + '/modules/article/articles.html">知识库 →</a>',
      items || FL.empty('暂无文章', '管理员可在后台发布研发知识文章。'));
  }

  function platformPanel(platform) {
    return panel('平台概览（管理员）', '', '<div class="panel-body">' +
      '<div class="stat-row" style="grid-template-columns:repeat(2,minmax(0,1fr))">' +
      miniStat('注册用户', platform.userCount) +
      miniStat('全部分析任务', platform.taskCountAll) +
      miniStat('食材数据', platform.ingredientCountAll) +
      miniStat('知识文章', platform.articleCountAll) +
      '</div>' +
      '<div class="form-actions" style="justify-content:flex-start;margin-top:16px">' +
      '<a class="secondary-btn" href="' + FL.ctx + '/admin/user/users.html">用户管理</a>' +
      '<a class="secondary-btn" href="' + FL.ctx + '/admin/ingredient/ingredients.html">食材与规则</a>' +
      '<a class="secondary-btn" href="' + FL.ctx + '/admin/article/articles.html">文章管理</a>' +
      '<a class="secondary-btn" href="' + FL.ctx + '/admin/analysis/tasks.html">分析任务</a>' +
      '</div></div>');
  }

  function miniStat(label, value) {
    return '<div class="stat-card" style="padding:14px 16px"><span class="label">' + FL.escape(label) + '</span>' +
      '<span class="value" style="font-size:24px;margin:8px 0 0">' + FL.escape(value === null || value === undefined ? 0 : value) + '</span></div>';
  }

  function operationLogs(logs) {
    var list = (logs || []).map(function (line) {
      return '<li style="display:block;padding:7px 0;border-bottom:1px dashed var(--line);color:var(--muted);font-size:11.5px">' + FL.escape(line) + '</li>';
    }).join('');
    return panel('最近操作日志', '', '<div class="panel-body">' +
      (list ? '<ul class="snapshot-list">' + list + '</ul>' : FL.empty('暂无操作记录', '管理员的食材、文章、用户改动会记录在这里。')) +
      '</div>');
  }

  function panel(title, extra, body, flush) {
    return '<section class="panel">' +
      '<div class="panel-head"><h3>' + FL.escape(title) + '</h3><div>' + (extra || '') + '</div></div>' +
      (flush ? body : '<div class="panel-body">' + body + '</div>') +
      '</section>';
  }
});
