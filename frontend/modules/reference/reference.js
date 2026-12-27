FL.view(function ($, FL) {
  'use strict';
  var E=FL.escape, api=FL.referenceApi, refs=[], selected=null, links=[], seq=0, isAdmin=false;
  var units=['kcal','g','g','g','g','g','mg'];
  FL.start({},function (user) {
    isAdmin=user.isAdmin||user.role==='ADMIN';
    FL.layout({
      active:'reference', title:'数据中心', crumb:'研发工作区 / <strong>数据中心</strong>',
      subtitle:'查原料的营养参考值，核对来源、规格和缺失项。变更只用于后续分析。',
      actions:isAdmin ? '<a class="secondary-btn" href="../../admin/knowledge/knowledge.html">来源审核</a>' : '',
      content:'<div class="rd-tabs"><a href="#lookup">食品参考</a><a href="#links">原料匹配</a>'+
        (isAdmin?'<a href="#collection">采集与提取</a>':'')+'</div>'+
        '<section id="lookup" class="rd-section"><form class="rd-search" id="referenceSearch">'+
        '<input type="search" maxlength="100" id="referenceTerm" aria-label="搜索食品" placeholder="搜索常用中文名、英文关键词或 FDC 编号" />'+
        '<button class="primary-btn">搜索</button></form>'+
        '<div id="lookupNote" class="rd-muted"></div><div class="rd-reference-grid"><div id="foodList" class="panel food-list"></div>'+
        '<div id="foodDetail" aria-live="polite"></div></div></section>'+
        '<section id="links" class="rd-section" hidden><div class="panel"><div class="panel-head"><h3>已启用的配方原料</h3><span id="linkCount"></span></div>'+
        '<div class="panel-body"><div class="rd-search"><input id="linkFilter" type="search" aria-label="筛选配方原料" placeholder="输入原料名或编号" />'+
        '<label class="check"><input type="checkbox" id="onlyMissing">只看未匹配</label></div>'+
        '<p class="rd-muted">营养参考和八维风味评分分别维护。通用参考需要复核品种、产地和加工状态，不能替代供应商的规格书。</p></div><div id="specPanel" hidden></div><div id="matchList"></div></div></section>'+
        (isAdmin?'<section id="collection" class="rd-section" hidden></section>':'')
    });
    $('#referenceTerm').val(FL.query('q') || '');
    $('#referenceSearch').on('submit',function (e) { e.preventDefault(); search(false); });
    $('#foodList').on('click','[data-food]',function () {choose(Number(this.dataset.food));});
    $('#linkFilter,#onlyMissing').on('input change',renderLinks);
    $('#matchList').on('click','[data-spec]',function () { openSpecs(Number(this.dataset.spec)); });
    $('#specPanel').on('click','#closeSpec',function () { closeSpecs(); });
    $('#specPanel').on('submit','#specForm',saveSpec);
    $('#specPanel').on('click','#unlinkSpec',function () { submitSpec(true); });
    $('#foodDetail').on('change','#ingredientLink',showCurrent);
    $('#foodDetail').on('click','#applyMapping',function () { saveMapping(false); });
    $('#foodDetail').on('click','#removeMapping',function () { saveMapping(true); });
    $('#foodDetail').on('click','#fetchFood',function () {
      if (!selected) return;
      location.hash='collection';
      FL.collection.prepare(selected);
    });
    if (isAdmin) FL.collection.mount(Number(FL.query('documentId')));
    $(window).on('hashchange.flPage',tab);
    tab();
    search(true);
  });
  function tab() {
    var name=location.hash==='#links'?'links':isAdmin && location.hash==='#collection'?'collection':'lookup';
    $('.rd-section').prop('hidden',true);
    $('#'+name).prop('hidden',false);
    $('.rd-tabs a').removeAttr('aria-current').filter('[href="#'+name+'"]').attr('aria-current','page');
    if (name==='collection') FL.collection.open();
    window.scrollTo(0,0);
  }
  function search(initial) {
    var q=$('#referenceTerm').val().trim(), token=++seq;
    $('#foodList').html(FL.loading('查找食品…'));
    $('#foodDetail').empty();
    api.foods(q,initial || !links.length).then(function (d) {
      if (token!==seq) return;
      fields=d.fields; labels=d.labels;
      refs=d.foods||[];
      if (d.links) links=d.links;
      renderLinks();
      $('#lookupNote').text(d.source+' · '+Number(d.total).toLocaleString('zh-CN')+' 条。'+(q?'显示前 50 个匹配项。':'默认显示带中文别名的常用食品。')+' 英文可组合搜索，如 lemon juice。');
      $('#foodList').html(refs.map(function (food) {
        return '<button type="button" class="rd-choice" data-food="'+E(food.fdcId)+'">'+E(food.alias || food.name)+
          '<small>FDC '+E(food.fdcId)+(food.alias?' · '+E(food.name):'')+'</small></button>';
      }).join('') || FL.empty('没有找到匹配食品','试试英文名称或数字编号。'));
      if (refs.length) choose(refs[0].fdcId);
      else selected=null;
      if (!initial) {
        history.replaceState(null,'',location.pathname+FL.qs({q:q})+'#lookup');
        if (FL.workspace) FL.workspace.rememberQuery();
      }
    })['catch'](function (err) {
      if(token!==seq) return;
      $('#foodList,#matchList').text(err.message);
    });
  }
  var fields=[],labels=[];
  function choose(id) {
    selected=refs.find(function (item) {return item.fdcId===id;});
    if (!selected) return;
    var food=selected, url=FL.assistant.external(food.url);
    var values=per100(food);
    var matched=links.filter(function (n) { return n.fdcId===id; });
    var selectedIngredient=Number(FL.query('ingredientId')) || Number($('#ingredientLink').val()) || (matched[0]||{}).ingredientId;
    $('#foodList .rd-choice').removeClass('selected').attr('aria-pressed','false').filter('[data-food="'+id+'"]').addClass('selected').attr('aria-pressed','true');
    $('#foodDetail').html('<section class="panel"><div class="panel-body">'+
      '<div class="rd-byline">USDA · FDC '+E(id)+' · 每 100 g</div><h2>'+E(food.alias||food.name)+'</h2>'+
      (food.alias?'<p class="rd-muted">'+E(food.name)+'</p>':'')+'<dl class="food-values">'+values+'</dl>'+
      '<p class="rd-muted">未收录的指标保留为空。此条对应 '+E(matched.map(function (x) {return x.name;}).join('、')||'尚未关联的参考食品')+'。</p>'+
      '<div class="rd-links"><a class="secondary-btn" href="../assistant/assistant.html?fdcId='+id+'">询问 AI</a>'+
      (url?'<a target="_blank" rel="noopener noreferrer" href="'+E(url)+'">USDA 原始检索 ↗</a>':'')+
      (isAdmin?'<button class="link-btn" type="button" id="fetchFood">采集在线数据 →</button>':'')+'</div></div></section>'+
      (isAdmin?'<section class="panel mapping-panel"><div class="panel-head"><h3>关联配方原料</h3></div>'+
        '<div class="panel-body"><div class="field"><label for="ingredientLink">选择实际原料</label>'+
        '<select id="ingredientLink"><option value="">请选择</option>'+links.map(function (l) {
          return '<option value="'+E(l.ingredientId)+'">'+E(l.name)+' · '+E(sourceName(l))+'</option>';
        }).join('')+'</select></div><div id="currentLink" class="rd-muted"></div>'+
        '<div class="field"><label for="mapNote">原料规格与匹配依据</label><input id="mapNote" maxlength="250" placeholder="核对品种、加工状态与来料规格，记录依据" /></div>'+
        '<div class="rd-links"><button type="button" class="primary-btn" id="applyMapping">确认关联</button>'+
        '<button type="button" class="link-btn danger" id="removeMapping">解除原有关联</button></div></div></section>':''));
    if (selectedIngredient) $('#ingredientLink').val(String(selectedIngredient));
    showCurrent();
  }
  function showCurrent() {
    var link=links.find(function (l) {return l.ingredientId===Number($('#ingredientLink').val());});
    $('#currentLink').text(link ? (link.food?'已关联 '+link.food.name:'尚未匹配')+' · '+(link.note||'未填写依据'):'');
    $('#mapNote').val('');
    $('#removeMapping').prop('disabled', !link || !link.food);
    $('#applyMapping').prop('disabled',!link);
  }
  function saveMapping(remove) {
    var id=Number($('#ingredientLink').val()),note=$('#mapNote').val().trim(),food=selected;
    if (!id || !note) { FL.toast('请选择原料并填写本次操作依据','warn'); return; }
    var link=lookup(id), name=link.name;
    FL.confirm((remove?'解除「'+name+'」的关联':'将「'+name+'」关联到 '+food.name+'（FDC '+food.fdcId+'）')+'？本次变更将用于团队今后的分析。',{title:'确认原料规格',okText:'确认变更'})
      .then(function (ok) {
        if (!ok) return;
        $('#removeMapping,#applyMapping').prop('disabled',true);
        api.link({ingredientId:id,revision:link.revision||0,type:remove?'NONE':'USDA',fdcId:remove?null:food.fdcId,note:note}).then(function (saved) {
          links=links.map(function (l) {return l.ingredientId===id?saved:l;});
          closeSpecs();
          renderLinks();
          if (selected) choose(selected.fdcId);
          FL.toast('原料匹配已更新','success');
        })['catch'](function (e) { FL.toast(e.message,'error'); showCurrent(); $('#mapNote').val(note); });
      });
  }
  function renderLinks() {
    var filter=$('#linkFilter').val().trim().toLowerCase();
    var rows=links.filter(function (l) {
      return (!$('#onlyMissing').prop('checked')||!l.food) && (l.name+' '+(l.fdcId||'')+' '+(l.food?l.food.name+' '+(l.food.specification||''):'')).toLowerCase().includes(filter);
    });
    $('#linkCount').text(links.filter(function (l) {return l.food;}).length+' / '+links.length+' 已匹配');
    $('#matchList').html(rows.length?'<div class="table-wrap"><table><thead><tr><th>原料</th><th>营养参考</th><th>依据</th><th>复核</th><th>操作</th></tr></thead><tbody>'+
      rows.map(function (l) {return '<tr><td>'+E(l.name)+'</td><td>'+(l.food?E(sourceName(l))+'<br>'+E(l.food.name):'未匹配')+'</td>'+
        '<td>'+E(l.note||'—')+'</td><td>'+E(l.reviewerId?'人工复核 · '+FL.fmtDate(l.updatedAt):l.fdcId?'通用匹配':'待复核')+'</td>'+
        '<td><div class="rd-links"><button class="link-btn" type="button" data-spec="'+E(l.ingredientId)+'">规格与记录</button>'+
        '<a class="link-btn" href="reference.html'+E(FL.qs({ingredientId:l.ingredientId,q:l.fdcId || ''}))+'">'+(l.fdcId?'核对通用值':'查参考库')+'</a></div></td></tr>';}).join('')+
      '</tbody></table></div>':FL.empty('没有匹配原料','可清空筛选条件。'));
  }

var editing=null, eventToken=0;
  function lookup(id) {
    return links.find(function (l) { return l.ingredientId===id; });
  }
  function sourceName(link) {
    if (link.type==='SUPPLIER' && link.food) return '企业规格 '+link.food.specification;
    return link.fdcId ? 'FDC '+link.fdcId : '未匹配';
  }
  function per100(food) {
    return fields.map(function (k,i) {
      var value=food.per100g[k];
      return '<div><dt>'+E(labels[i])+'</dt><dd>'+(value==null?'未收录':E(value)+' <small>'+units[i]+'</small>')+'</dd></div>';
    }).join('');
  }
  function closeSpecs() {
    eventToken++;
    var last=editing;
    editing=null;
    $('#specPanel').empty().prop('hidden',true);
    if (last) $('#matchList [data-spec="'+last.ingredientId+'"]').trigger('focus');
  }
  function sourceDetails(l) {
    return (l.food?'<p><b>'+E(l.food.name)+'</b> · '+E(l.food.source || 'USDA SR Legacy 2018')+'</p>'+
      '<dl class="food-values">'+per100(l.food)+'</dl>':'<p>暂无营养参考。</p>')+
      '<div class="rd-muted">'+E(l.note||'未填写依据')+'</div>';
  }
  function specForm(l) {
    var v=l.type==='SUPPLIER'?l.food:null;
    function input(label,key,max) {
      return '<div class="field"><label for="'+key+'">'+label+'</label><input required maxlength="'+max+'" id="'+key+
        '" value="'+E(v && v[key==='product'?'name':key] || '')+'" /></div>';
    }
    return '<details class="spec-edit"'+(!l.food?' open':'')+'><summary>'+(v?'更新企业规格':'录入供应商规格')+'</summary>'+
      '<p class="rd-muted">请核对同一份规格书，将各项换算为每 100 克。未提供的项目留空，仅在明确为零时填 0。保存后只影响新分析。</p>'+
      '<form id="specForm"><div class="spec-fields">'+input('供应商和品名','product',120)+input('规格书编号与版本','specification',100)+
      '<div class="field"><label for="issuedOn">规格日期</label><input required type="date" id="issuedOn" value="'+E(v?v.issuedOn:'')+'" /></div></div>'+
      '<div class="spec-values">'+fields.map(function (key,i) {
        var value=v?v.per100g[key]:null, max=key==='sodiumMg'?100000:key==='kcal'?1000:100;
        return '<div class="field"><label for="spec-'+key+'">'+E(labels[i])+' ('+units[i]+')</label>'+
          '<input type="number" inputmode="decimal" step="0.00001" max="'+max+'" min="0" id="spec-'+key+'" placeholder="未提供" value="'+E(value)+'" /></div>';
      }).join('')+'</div>'+
      '<div class="field"><label for="specNote">变更依据</label><input id="specNote" maxlength="250" required placeholder="例如来料批号、规格书页码或解除的原因" /></div>'+
      '<div class="rd-links"><button class="primary-btn" type="submit">核对并保存规格</button>'+
      (l.food?'<button class="link-btn danger" type="button" id="unlinkSpec">解除当前来源</button>':'')+'</div></form></details>';
  }
  function openSpecs(id) {
    var link=lookup(id);
    if (!link) return;
    editing=link;
    var token=++eventToken;
    var $panel=$('#specPanel').prop('hidden',false).html(
      '<div class="panel-head"><h3 tabindex="-1" id="specTitle">'+E(link.name)+' · 每 100 g</h3>'+
      '<button type="button" class="link-btn" id="closeSpec">收起</button></div><div class="panel-body">'+
      sourceDetails(link)+(isAdmin?specForm(link):'')+
      '<details class="spec-log"><summary>来源变更记录（最近 50 条）</summary><div id="specEvents">'+FL.loading('读取记录…')+'</div></details></div>');
    $panel.find('#specTitle')[0].focus({preventScroll:true});
    $panel[0].scrollIntoView({block:'start', behavior:'instant'});
    api.history(id).then(function (events) {
      if (eventToken!==token) return;
      $('#specEvents').html(events.map(function (l) {
        return '<details><summary>#'+E(l.revision)+' · '+E(FL.fmtDate(l.updatedAt))+' · '+E(sourceName(l))+
          ' · '+E(l.reviewerId?'复核人 #'+l.reviewerId:'系统初始参考')+'</summary>'+sourceDetails(l)+'</details>';
      }).join('')||'<p>暂无历史记录。</p>');
    })['catch'](function (e) { if (eventToken===token) $('#specEvents').text(e.message); });
  }
  function saveSpec(e) { e.preventDefault(); submitSpec(false); }
  function submitSpec(remove) {
    var link=editing;
    if (!link || !isAdmin) return;
    var data={ingredientId:link.ingredientId,revision:link.revision||0,note:$('#specNote').val().trim(),type:remove?'NONE':'SUPPLIER'};
    if (!data.note) { $('#specNote').trigger('focus'); FL.toast('请填写变更依据','warn'); return; }
    if (!remove) {
      data.product=$('#product').val().trim();
      data.specification=$('#specification').val().trim();
      data.issuedOn=$('#issuedOn').val();
      data.per100g={};
      fields.forEach(function (key) {
        var value=$('#spec-'+key).val().trim();
        if (value!=='') data.per100g[key]=Number(value);
      });
      if (!Object.keys(data.per100g).length) { FL.toast('请至少填写一项营养数据','warn'); return; }
    }
    var message=remove?'解除「'+link.name+'」的营养来源？':'将「'+link.name+'」的营养来源改为「'+data.product+' · '+data.specification+'」？';
    FL.confirm(message+' 当前来源会保留在历史记录中。',{title:'确认原料规格',okText:'确认变更'}).then(function (ok) {
      if (!ok || editing!==link) return;
      $('#specForm button').prop('disabled',true);
      api.link(data).then(function (saved) {
        links=links.map(function (l) {return l.ingredientId===link.ingredientId?saved:l;});
        renderLinks();
        if (selected) choose(selected.fdcId);
        if (editing===link) openSpecs(link.ingredientId);
        FL.toast(remove?'已解除原料关联':'规格已保存，新分析将使用此版本','success');
      })['catch'](function (e) {
        if (editing===link) $('#specForm button').prop('disabled',false);
        FL.toast(e.message,'error');
      });
    });
  }
});
