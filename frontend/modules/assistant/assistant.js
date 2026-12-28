FL.view(function ($, FL) {
  'use strict';
  var E=FL.escape, scope={taskId:Number(FL.query('taskId'))||null,fdcId:Number(FL.query('fdcId'))||null}, request=0;
  FL.start({},function () {
    FL.layout({
      active:'assistant',title:'AI 研发助手',crumb:'研发工作区 / <strong>AI 研发助手</strong>',
      subtitle:'输入配方全名，查询投料、成本或试算减糖比例。也可以选一份报告，复盘风味和试产。',
      actions:'<a class="secondary-btn" href="../reference/reference.html">查食品数据</a>',
      content:'<div class="rd-chat-grid"><div id="aiWorkspace"></div><aside class="panel rd-context"><div class="panel-head"><h3>提问范围</h3></div>' +
        '<div class="panel-body"><div id="currentScope"></div><button class="rd-choice" type="button" id="generalScope">个人进度与资料</button>' +
        '<form id="scopeSearch" class="field"><label for="scopeTerm">选择已完成的分析</label><input id="scopeTerm" type="search" maxlength="100" placeholder="搜索报告并回车" /></form>' +
        '<div id="scopeList"></div><div id="scopePage" class="rd-links"></div>' +
        '<p class="rd-footnote">切换范围会清空当前对话。本页只在本次打开期间保留对话，追问可参考上一个问题。</p>' +
        '<div id="aiUsage" class="rd-footnote"></div></div></aside></div>'
    });
    $('#generalScope').on('click',function () { select(null); });
    $('#scopeSearch').on('submit',function (e) { e.preventDefault(); search(1); });
    $('#scopeList').on('click','[data-task]',function () { select(Number(this.dataset.task)); });
    $('#scopePage').on('click','button',function () { search(Number(this.dataset.page)); });
    mount();
    if (FL.query('draft') === '1' && !scope.taskId && !scope.fdcId) {
      try {
        var draft=JSON.parse(sessionStorage.getItem('fl-question-draft') || 'null');
        sessionStorage.removeItem('fl-question-draft');
        if (draft && draft.expires>Date.now() && typeof draft.text==='string') {
          $('#aiWorkspace textarea').val(draft.text.slice(0,400)).focus();
        }
      } catch (ignore) { /* Storage may be disabled. The composer still works. */ }
      history.replaceState(null,'',location.pathname);
      if (FL.workspace) FL.workspace.rememberQuery();
    }
    search(1);
  });
  function select(id) {
    if (scope.taskId === id && !scope.fdcId) return;
    scope={taskId:id};
    history.replaceState(null,'',location.pathname+FL.qs(scope));
    if (FL.workspace) FL.workspace.rememberQuery();
    mount();
  }
  function mount() {
    var task=scope.taskId, food=scope.fdcId;
    $('#currentScope').html(task ? '<a class="rd-current" href="../analysis/analysis-result.html?taskId='+E(task)+'">当前报告 #'+E(task)+' ↗</a>' :
      food ? '<a class="rd-current" href="../reference/reference.html?q='+E(food)+'">食品 FDC '+E(food)+' ↗</a>' : '');
    $('#generalScope').toggleClass('selected',!task&&!food);
    $('[data-task]').removeClass('selected').filter('[data-task="'+task+'"]').addClass('selected');
    FL.assistant.mount('#aiWorkspace',{
      taskId:task,fdcId:food,onBusy:function (busy) { $('.rd-context button,.rd-context input').prop('disabled',busy); },
      onStatus:function (s) {
        if (s.usage) $('#aiUsage').text('近 24 小时共 '+s.usage.requests+' 次请求，模型生成 '+s.usage.generated+' 次。');
      }
    });
  }
  function search(page) {
    var token=++request;
    $('#scopeList').html(FL.loading('加载中…'));
    $('#scopePage').empty();
    FL.analysisApi.getAnalysisHistory(FL.qs({page:page,pageSize:6,keyword:$('#scopeTerm').val().trim(),status:'COMPLETED'}))
      .then(function (r) {
        if (token !== request) return;
        $('#scopeList').html((r.list||[]).map(function (t) {
          return '<button type="button" class="rd-choice'+(scope.taskId===t.id?' selected':'')+'" data-task="'+E(t.id)+'">'+
            E(t.taskName)+'<small>#'+E(t.id)+' · '+E(FL.fmtDate(t.createdAt))+'</small></button>';
        }).join('') || '<p class="rd-muted">没有匹配的报告。<a href="../analysis/analysis-run.html">发起分析 →</a></p>');
        $('#scopePage').html((page>1 ? '<button class="link-btn" data-page="'+(page-1)+'">上一页</button>' : '')+
          (page*6 < r.total ? '<button class="link-btn" data-page="'+(page+1)+'">下一页</button>' : ''));
        if ($('#aiWorkspace form button').prop('disabled')) $('.rd-context button').prop('disabled',true);
      })['catch'](function(e) { if (token===request) $('#scopeList').text(e.message); });
  }
});
