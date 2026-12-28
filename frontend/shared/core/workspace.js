/**
 * Keep the signed-in workspace shell and replace only the active view.
 * Every address remains a normal server-rendered entry for refresh/new tabs.
 * No private responses, form values, or user sessions are prefetched.
 */
(function ($, FL) {
  'use strict';
  // Generated from the HTML entries by scripts/dev/update-routes.py.
  var routes = {
    "/admin/analysis/tasks.html": {"title": "分析任务 · 食之有理 FlavorLogic", "scripts": ["/admin/analysis/admin-tasks-api.js?v=31", "/admin/analysis/tasks.js?v=31"]},
    "/admin/article/articles.html": {"title": "文章管理 · 食之有理 FlavorLogic", "scripts": ["/admin/article/admin-articles-api.js?v=31", "/admin/article/articles.js?v=31"], "template": "#articleModal"},
    "/admin/ingredient/ingredients.html": {"title": "食材与规则 · 食之有理 FlavorLogic", "scripts": ["/admin/ingredient/admin-ingredients-api.js?v=31", "/admin/ingredient/ingredients.js?v=32"], "template": "#ingredientModal"},
    "/admin/knowledge/evidence.html": {"title": "证据与属性 · 食之有理 FlavorLogic", "scripts": ["/admin/knowledge/admin-evidence-api.js?v=31", "/admin/knowledge/evidence.js?v=31"]},
    "/admin/knowledge/knowledge.html": {"title": "来源审核 · 食之有理 FlavorLogic", "scripts": ["/admin/knowledge/admin-knowledge-api.js?v=31", "/admin/knowledge/knowledge.js?v=31"]},
    "/admin/recipe/recipes.html": {"title": "配方管理 · 食之有理 FlavorLogic", "scripts": ["/admin/recipe/recipes.js?v=31"]},
    "/admin/user/users.html": {"title": "用户管理 · 食之有理 FlavorLogic", "scripts": ["/admin/user/admin-users-api.js?v=31", "/admin/user/users.js?v=32"]},
    "/modules/analysis/analysis-history.html": {"title": "分析历史 · 食之有理 FlavorLogic", "scripts": ["/modules/analysis/analysis-api.js?v=31", "/shared/components/fl-chart.js?v=31", "/modules/analysis/analysis-history.js?v=31"]},
    "/modules/analysis/analysis-result.html": {"title": "分析结果 · 食之有理 FlavorLogic", "scripts": ["/modules/analysis/analysis-api.js?v=31", "/shared/components/fl-chart.js?v=31", "/modules/assistant/assistant-api.js?v=31", "/shared/components/fl-assistant.js?v=32", "/shared/components/fl-report.js?v=31", "/modules/analysis/analysis-result.js?v=31"]},
    "/modules/analysis/analysis-run.html": {"title": "发起风味分析 · 食之有理 FlavorLogic", "scripts": ["/modules/analysis/analysis-api.js?v=31", "/shared/components/fl-ingredient-picker.js?v=31", "/shared/components/fl-batch.js?v=31", "/modules/analysis/analysis-run.js?v=31"]},
    "/modules/article/article-detail.html": {"title": "文章详情 · 食之有理 FlavorLogic", "scripts": ["/modules/article/article-api.js?v=31", "/modules/article/article-detail.js?v=31"]},
    "/modules/article/articles.html": {"title": "研发知识库 · 食之有理 FlavorLogic", "scripts": ["/modules/article/article-api.js?v=31", "/modules/article/articles.js?v=31"]},
    "/modules/assistant/assistant.html": {"title": "AI 研发助手 · 食之有理 FlavorLogic", "scripts": ["/modules/analysis/analysis-api.js?v=31", "/modules/assistant/assistant-api.js?v=31", "/shared/components/fl-assistant.js?v=32", "/modules/assistant/assistant.js?v=32"]},
    "/modules/dashboard/dashboard.html": {"title": "研发工作台 · 食之有理 FlavorLogic", "scripts": ["/modules/dashboard/dashboard-api.js?v=31", "/modules/assistant/assistant-api.js?v=31", "/shared/components/fl-assistant.js?v=32", "/modules/dashboard/dashboard.js?v=31"]},
    "/modules/knowledge/knowledge-search.html": {"title": "审核知识 · 食之有理 FlavorLogic", "scripts": ["/modules/knowledge/knowledge-api.js?v=31", "/modules/knowledge/knowledge-search.js?v=31"]},
    "/modules/profile/profile.html": {"title": "个人中心 · 食之有理 FlavorLogic", "scripts": ["/modules/profile/profile-api.js?v=31", "/modules/profile/profile.js?v=31"]},
    "/modules/public/guide.html": {"title": "使用教程 · 食之有理 FlavorLogic", "scripts": ["/shared/components/fl-batch.js?v=31", "/modules/public/guide.js?v=31"], "template": ".rd-guide main"},
    "/modules/recipe/recipe-edit.html": {"title": "配方录入 · 食之有理 FlavorLogic", "scripts": ["/modules/recipe/recipe-api.js?v=31", "/shared/components/fl-ingredient-picker.js?v=31", "/shared/components/fl-batch.js?v=31", "/modules/recipe/recipe-edit.js?v=32"]},
    "/modules/recipe/recipe-generate.html": {"title": "配方生成 · 食之有理 FlavorLogic", "scripts": ["/modules/recipe/recipe-api.js?v=31", "/modules/recipe/recipe-generate.js?v=31"]},
    "/modules/recipe/recipes.html": {"title": "配方库 · 食之有理 FlavorLogic", "scripts": ["/modules/recipe/recipe-api.js?v=31", "/shared/components/fl-chart.js?v=31", "/modules/recipe/recipes.js?v=31"]},
    "/modules/reference/reference.html": {"title": "数据中心 · 食之有理 FlavorLogic", "scripts": ["/modules/assistant/assistant-api.js?v=31", "/shared/components/fl-assistant.js?v=32", "/modules/reference/reference-api.js?v=31", "/modules/reference/collection.js?v=31", "/modules/reference/reference.js?v=31"]}
  };
  var views = new Map(), assets = new Map(), reads = new Set();
  var writes = 0, generation = 0, intent = 0, activePage = location.pathname;
  var activeQuery = location.search;
  var currentPath = function (url) { return url.pathname.slice(FL.ctx.length); };
  var valid = function (url) {
    return FL.user && url.origin === location.origin && url.pathname.startsWith(FL.ctx + '/') &&
      routes[currentPath(url)] && (!currentPath(url).startsWith('/admin/') || FL.user.isAdmin || FL.user.role === 'ADMIN');
  };

  // Only a script in the server-authored manifest can register a page.
  FL.view = function (mount) {
    var script = document.currentScript;
    var path = currentPath(new URL(script.src)).replace(/\.js$/, '.html');
    if (!routes[path]) throw new Error('未注册的工作台页面');
    views.set(path, mount);
    if (!script.hasAttribute('data-lazy')) mount($, FL);
  };

  function scriptOnce(src) {
    if (assets.has(src)) return assets.get(src);
    var promise = new Promise(function (resolve, reject) {
      var url = new URL(FL.ctx + src, location.origin).href;
      if (Array.prototype.some.call(document.scripts, function (s) { return s.src === url; })) {
        resolve();
        return;
      }
      var script = document.createElement('script');
      script.src = url;
      script.async = false; // download in parallel, run in document order
      script.dataset.lazy = '1';
      script.onload = resolve;
      script.onerror = function () {
        script.remove();
        assets.delete(src);
        reject(new Error('页面脚本加载失败'));
      };
      document.head.appendChild(script);
    });
    assets.set(src, promise);
    return promise;
  }

  function warm(url) {
    var route = routes[currentPath(url)];
    return Promise.all(route.scripts.map(scriptOnce));
  }

  // These documents contain a static modal or the public tutorial. Only import
  // the named fragment. Never execute scripts found in a fetched document.
  function fragment(path) {
    var selector = routes[path].template;
    if (!selector) return Promise.resolve(null);
    return fetch(FL.ctx + path, { credentials:'same-origin', cache:'no-store', redirect:'error' })
      .then(function (res) {
        if (!res.ok) throw new Error('页面加载失败');
        return res.text();
      }).then(function (html) {
        var node = new DOMParser().parseFromString(html, 'text/html').querySelector(selector);
        if (!node || node.querySelector('script,iframe,object')) throw new Error('页面版本已更新');
        return document.importNode(node, true);
      });
  }

  function track(method, path, req) {
    var owner = generation;
    var read = method === 'GET' || /^\/api\/(?:ai\/ask|admin\/ai\/extract)$/.test(path);
    if (read) reads.add(req);
    else writes++;
    req.always(function () {
      if (read) reads.delete(req);
      else writes--;
    });
    return function () { return generation === owner; };
  }

  function leave() {
    generation++;
    reads.forEach(function (req) { req.abort(); });
    $(document).off('.flPage');
    $(window).off('.flPage');
    if (FL.ingredientPicker) FL.ingredientPicker.close();
    $('#articleModal,#ingredientModal').each(function () {
      var modal = window.bootstrap.Modal.getInstance(this);
      if (modal) modal.dispose();
      $(this).remove();
    });
    delete window.goPage;
    delete window.knowledgePage;
  }

  function busy() {
    return writes > 0 || document.body.classList.contains('modal-open') || !!document.querySelector('.success-host.is-open');
  }

  function visit(url, pop, link) {
    var path = currentPath(url), token = ++intent;
    $('.is-opening').removeClass('is-opening').removeAttr('aria-busy');
    if (link) $(link).addClass('is-opening').attr('aria-busy', 'true');
    Promise.all([warm(url), fragment(path)]).then(function (ready) {
      if (token !== intent) return;
      if (busy()) {
        if (pop) location.reload();
        else FL.toast('请先完成当前操作');
        return;
      }
      var mount = views.get(path);
      if (!mount) throw new Error('请刷新后重试');
      leave();
      if (!pop && url.href !== location.href) history.pushState(null, '', url.href);
      activePage = url.pathname;
      activeQuery = url.search;
      document.title = routes[path].title;
      var template = ready[1];
      if (template && template.matches('.modal')) {
        document.body.appendChild(template);
        template = null;
      }
      mount($, FL, template);
      var main = document.querySelector('.app-main');
      main.setAttribute('tabindex', '-1');
      main.focus({preventScroll:true});
      var anchor = document.getElementById(url.hash.slice(1));
      if (anchor && !anchor.hidden && !anchor.classList.contains('rd-section')) anchor.scrollIntoView();
      else window.scrollTo({ top:0, behavior:'instant' });
    }).catch(function () {
      // Recover from a stale deployment, redirected session or failed script.
      if (token !== intent) return;
      if (location.href === url.href) location.reload();
      else location.assign(url.href);
    }).finally(function () {
      if (token === intent) $('.is-opening').removeClass('is-opening').removeAttr('aria-busy');
    });
  }

  function ready() {
    var selector = '.app-page a[href]';
    $(document).on('click.workspace', selector, function (e) {
      if (e.isDefaultPrevented() || e.button > 0 || e.metaKey || e.ctrlKey || e.altKey || e.shiftKey ||
          this.hasAttribute('download') || (this.target && this.target !== '_self')) return;
      var url = new URL(this.href, location.href);
      if (!valid(url)) return;
      if (url.pathname === location.pathname && url.search === location.search && url.hash) return;
      e.preventDefault();
      if (busy()) { FL.toast('请先完成当前操作'); return; }
      if (url.href === location.href && this.matches('.side-link.active')) {
        intent++;
        $('.is-opening').removeClass('is-opening').removeAttr('aria-busy');
        $('.app-sidebar').removeClass('mobile-open');
        $('[data-action="menu"]').attr({'aria-expanded':'false','aria-label':'打开菜单'});
        window.scrollTo({ top:0, behavior:'instant' });
        return;
      }
      visit(url, false, this);
    });
    $(document).on('pointerover.workspace focusin.workspace', selector, function () {
      var url = new URL(this.href, location.href);
      if (valid(url)) warm(url).catch(function () {});
    });
    window.addEventListener('popstate', function () {
      var url = new URL(location.href);
      if (url.pathname === activePage && url.search === activeQuery) {
        intent++;
        $('.is-opening').removeClass('is-opening').removeAttr('aria-busy');
        return;
      }
      if (!valid(url)) { location.reload(); return; }
      visit(url, true);
    });
    window.addEventListener('pageshow', function (event) {
      if (event.persisted) location.reload();
    });
    window.addEventListener('storage', function (event) {
      if (event.key === 'fl-session-change') location.reload();
    });
    if (navigator.connection && (navigator.connection.saveData || /2g/.test(navigator.connection.effectiveType))) return;
    var queue = Array.from(document.querySelectorAll('.side-nav a')).map(function (a) {
      return new URL(a.href);
    }).filter(valid);
    function next() {
      if (!queue.length) return;
      warm(queue.shift()).catch(function () {}).then(next);
    }
    function start() { next(); next(); }
    if (window.requestIdleCallback) window.requestIdleCallback(start, {timeout:1600});
    else window.setTimeout(start, 500);
  }

  FL.workspace = { track:track, ready:ready, rememberQuery:function () { activeQuery = location.search; } };
}(window.jQuery, window.FL));
