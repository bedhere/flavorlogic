(function ($, FL) {
  'use strict';
  var E = FL.escape;
  function external(url) {
    try {
      var u = new URL(url);
      return /^https?:$/.test(u.protocol) && !u.username && !u.password ? u.href : '';
    } catch (_) { return ''; }
  }
  function source(item) {
    var url = external(item.url);
    return '<div class="rd-source"><b>' + E(item.title) + '</b>' +
      '<span>' + E(item.id) + '</span><p>' + E(item.text) + '</p>' +
      (url ? '<a target="_blank" rel="noopener noreferrer" href="' + E(url) + '">打开资料来源 ↗</a>' : '') + '</div>';
  }
  function result(r) {
    var mode = r.mode === 'OUT_OF_SCOPE' ? '超出研发范围' : r.mode === 'SPECIALIST' ? '需要专业复核' : r.mode === 'MODEL' ? '本机 AI' : r.mode === 'LOCAL' ? '本地资料' : '依据不足';
    var sources = r.sources || [];
    return '<div class="rd-answer"><div class="rd-byline"><b>' + mode + '</b>' +
      '<span>' + E(r.notice) + '</span><span>' + (r.elapsedMs / 1000).toFixed(1) + ' 秒</span></div>' +
      '<p class="rd-body">' + E(r.answer) + '</p>' +
      (r.suggestions && r.suggestions.length ? '<div class="rd-prompts">'+r.suggestions.map(function (q) {
        return '<button type="button" class="rd-preset">'+E(q)+'</button>';
      }).join('')+'</div>' : '') +
      (sources.length ? '<details' + (r.mode === 'MODEL' ? ' open' : '') + '><summary>查看依据 · ' + sources.length +
        '</summary>' + sources.map(source).join('') + '</details>' : '') +
      (r.nextStep ? '<p class="rd-next"><b>下一步</b>' + E(r.nextStep) + '</p>' : '') + '</div>';
  }
  function mount(target, options) {
    var opts = options || {}, $el = $(target);
    var questions = opts.taskId ? ['这次风味为什么变了？','原料成本在预算内吗？','每 100 克总糖变了多少？','下一步怎么试产？'] :
      opts.fdcId ? ['每 100 克的营养数据有哪些？','每 100 克有多少糖？','能量和蛋白质是多少？'] :
      ['我的配方有哪些？','减糖后怎么保持口感？','八维风味分别是什么？','试产通过后怎么做？'];
    var query = FL.qs({taskId:opts.taskId,fdcId:opts.fdcId});
    var full = FL.ctx + '/modules/assistant/assistant.html' + query;
    $el.html('<section class="panel rd-assistant' + (opts.compact ? ' compact' : '') + '">' +
      '<div class="panel-head"><h3><span class="ai-glyph" aria-hidden="true">✦</span>' + (opts.taskId ? '询问这次分析' : opts.fdcId ? '询问这项食品' : '研发助手') +
      '</h3>' + (opts.compact ? '<a class="link-btn" href="' + E(full) + '">打开问答 →</a>' :
        '<button type="button" class="link-btn clear-thread">清空对话</button>') + '</div>' +
      '<div class="panel-body"><div class="rd-byline"><span class="ai-status">正在确认本机模型…</span>' +
      '<span>' + (opts.taskId ? '分析 #' + E(opts.taskId) : opts.fdcId ? 'FDC ' + E(opts.fdcId) : '配方试算、原料与试产复盘') + '</span></div>' +
      '<div class="rd-transcript" role="log" aria-live="polite"></div>' +
      '<div class="rd-prompts">' + questions.slice(0, opts.narrow ? 2 : 4).map(function (q) {
        return '<button type="button" class="rd-preset">' + E(q) + '</button>';
      }).join('') + '</div><form class="rd-composer"><textarea rows="2" maxlength="400" required ' +
      'aria-label="向研发助手提问" placeholder="' + (opts.taskId ? '问这批配方的变化、成本或试产情况' : '输入问题，按回车发送') + '"></textarea>' +
      '<button type="submit" class="primary-btn">提问 ↑</button></form>' +
      '<span class="rd-footnote">访问范围限当前账号。回答仅供研发复核，采纳与审核均由人确认。</span></div></section>');
    FL.researchApi.status().then(function (status) {
      $el.find('.ai-status').toggleClass('online',!!status.available).text(status.available ? '本机 Qwen3 可用' :
        status.configured ? '模型暂不可用，可查本地资料' : '本地资料模式');
      if (opts.onStatus) opts.onStatus(status);
    })['catch'](function () { $el.find('.ai-status').text('暂未获取模型状态'); });
    var $form = $el.find('form'), $input = $form.find('textarea'), $thread = $el.find('.rd-transcript');
    var previous = null, busy = false;
    function lock(flag) {
      busy=flag;
      $el.find('button').prop('disabled',flag);
      $input.prop('readOnly',flag);
      $form.find('button').text(flag ? '查询中…' : '提问 ↑');
      if (opts.onBusy) opts.onBusy(flag);
    }
    function view(node) {
      var r=node.getBoundingClientRect();
      if (r.bottom > window.innerHeight || r.top < 80) node.scrollIntoView({block:'start'});
    }
    function ask() {
      var question = $input.val().trim();
      if (busy || !question) { $input.focus(); return; }
      lock(true);
      $input.val('');
      var $turn = $('<article class="rd-turn"><div class="rd-question"></div><div class="rd-pending">正在核对资料与计算结果…</div></article>');
      $turn.find('.rd-question').text(question);
      $thread.append($turn);
      if (opts.compact) $thread.children().slice(0,-2).remove();
      view($turn[0]);
      var timer = setTimeout(function () { $turn.find('.rd-pending').text('服务器本机模型正在整理依据，请稍候…'); },1800);
      var payload = {question:question,previousQuestion:previous,taskId:opts.taskId || null,fdcId:opts.fdcId || null};
      FL.researchApi.ask(payload).then(function (r) {
        previous = r.suggestions && r.suggestions.length ? null : question;
        $turn.find('.rd-pending').replaceWith(result(r));
        view($turn[0]);
      })['catch'](function (err) {
        $turn.find('.rd-pending').attr('class','rd-warn').text(err.message || '提问失败，请重试。');
        $input.val(question);
      }).then(function () { clearTimeout(timer); lock(false); });
    }
    $form.on('submit',function (e) {e.preventDefault(); ask();});
    $input.on('keydown',function(e) {
      if (e.key === 'Enter' && !e.shiftKey && !e.originalEvent.isComposing && e.which !== 229) {e.preventDefault(); ask();}
    });
    $el.on('click','.rd-preset',function () { $input.val($(this).text()); ask(); });
    $el.find('.clear-thread').on('click',function () { previous=null; $thread.empty(); $input.val('').focus(); });
  }
  FL.assistant = {mount:mount,result:result,source:source,external:external};
}(window.jQuery, window.FL));
