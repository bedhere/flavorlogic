(function ($, FL) {
  'use strict';
  var E = FL.escape;
  var fields = [
    ['kcal','能量','kcal'], ['proteinG','蛋白质','g'], ['fatG','脂肪','g'], ['carbsG','碳水化合物','g'],
    ['sugarsG','总糖','g'], ['fiberG','膳食纤维','g'], ['sodiumMg','钠','mg']
  ];
  function n(v, digits) { return v == null ? '—' : String(Number(Number(v).toFixed(digits == null ? 4 : digits))); }
  function cost(v) { return v == null ? '缺价' : (Math.abs(v % 0.01) > 0.000001 && Math.abs(v % 0.01) < 0.009999 ? Number(v).toFixed(4) : Number(v).toFixed(2)) + ' 元'; }
  function diff(a, b, unit) { return a == null || b == null ? '—' : (b > a ? '+' : '') + n(b-a) + (unit || ''); }
  function table(headers, rows) {
    return '<div class="table-wrap"><table><thead><tr>' + headers.map(function (h) {
      return '<th scope="col">' + E(h) + '</th>';
    }).join('') + '</tr></thead><tbody>' + rows.map(function (row) {
      return '<tr>' + row.map(function (cell) { return '<td>' + cell + '</td>'; }).join('') + '</tr>';
    }).join('') + '</tbody></table></div>';
  }
  function inputs(data) {
    var base = data.baselineSnapshot.items || [], target = data.targetSnapshot.items || [];
    var names = Array.from(new Set(base.concat(target).map(function (i) {return i.ingredientName;})));
    return names.map(function (name) {
      var a = base.find(function (i) {return i.ingredientName === name;});
      var b = target.find(function (i) {return i.ingredientName === name;});
      var ref = (b || a).reference;
      var revision = (b || a).referenceRevision;
      var reference = '未匹配';
      if (ref) {
        reference = (ref.fdcId ? '<a class="link-btn" href="../reference/reference.html?q=' + encodeURIComponent(ref.fdcId) +
          '">FDC ' + E(ref.fdcId) + '</a>' : '<strong>'+E(ref.source)+'</strong>') +
          '<small>' + E(ref.alias || ref.name) + (revision?' · 版本 #'+E(revision):'') + '</small>'+
          '<details class="rd-source-values"><summary>当时的每 100 g 数值</summary>' +
          fields.map(function (f) {
            var v=(ref.per100g||{})[f[0]];
            return '<small>'+E(f[1])+' '+(v==null?'未收录':n(v,5)+' '+f[2])+'</small>';
          }).join('')+'</details>';
      }
      var desc = (b || a).referenceNote;
      var qtyA = a ? a.amount : 0, qtyB = b ? b.amount : 0;
      return ['<strong>' + E(name) + '</strong>',n(qtyA),n(qtyB),diff(qtyA,qtyB),
        n(a && a.costPerUnit != null ? a.costPerUnit * 1000 : null,5) + ' → ' +
          n(b && b.costPerUnit != null ? b.costPerUnit * 1000 : null,5),
        n(b && b.costPerUnit != null ? b.costPerUnit * qtyB : null,5),
        reference + (desc ? '<small>' + E(desc) + '</small>' : '')];
    });
  }
  function metrics(data) {
    if (data.status !== 'COMPLETED') return '';
    var a = data.baselineSnapshot || {}, b = data.targetSnapshot || {}, x = a.metrics, y = b.metrics;
    if (!x || !y) return '<p class="rd-callout">这份历史报告未保存原料成本或营养来源。重新核对净重与单价后可发起新的分析。</p>';
    var limit = (data.constraints || {}).costLimit, over = limit != null && y.batchCost != null && y.batchCost > limit;
    var budget = limit == null ? '未设成本上限' : y.batchCost == null ? '缺价，暂不能判断预算' :
      over ? '超出预算 ' + cost(y.batchCost - limit) : '预算内，余 ' + cost(limit - y.batchCost);
    var gaps = [];
    [[x,'基准'],[y,'目标']].forEach(function (pair) {
      ['missingPrice','missingReference','provisionalFlavor'].forEach(function (key, index) {
        var list = pair[0][key];
        if (list && list.length) gaps.push(pair[1] + ['缺单价','缺营养映射','含预设风味值'][index] + ' · ' + list.join('、'));
      });
    });
    var rows = fields.map(function (field) {
      var k = field[0], before = x.per100g[k], after = y.per100g[k];
      return [field[1] + ' (' + field[2] + ')', n(before), n(after), diff(before,after),
        n(x.coverage[k],2) + '% → ' + n(y.coverage[k],2) + '%'];
    });
    var nutrient = ({LOW_SUGAR:4,LOW_SODIUM:6,LOW_FAT:2})[(data.constraints || {}).healthGoal];
    var focus = fields[nutrient == null ? 4 : nutrient];
    var total = y.per100g[focus[0]];
    return '<section class="panel rd-summary"><div class="panel-head"><h3>投料与成本复核</h3>' +
      '<span>基准 V' + E(a.versionNo || 1) + ' → 目标方案</span></div><div class="panel-body">' +
      '<div class="rd-totals"><div><small>单批原料成本</small><strong>' + cost(y.batchCost) + '</strong>' +
      '<small>原 ' + cost(x.batchCost) + ' · 已计 ' + n(y.priceCoverage,2) + '% 重量</small></div>' +
      '<div><small>成本上限 ' + (limit != null ? cost(limit) : '') + '</small><strong class="' + (over ? 'rd-warn' : '') + '">' +
      budget + '</strong><small>目标每千克 ' + cost(y.costPerKg) + '</small></div>' +
      '<div><small>净投料</small><strong>' + n(b.totalAmount) + ' g</strong><small>比原配方 ' + diff(a.totalAmount,b.totalAmount,' g') + '</small></div>' +
      '<div><small>每 100 g 估算' + focus[1] + '</small><strong>' + (total == null ? '数据不全' : n(total) + ' ' + focus[2]) +
      '</strong><small>变化 ' + diff(x.per100g[focus[0]],total,' ' + focus[2]) + '</small></div></div>' +
      (gaps.length ? '<div class="rd-gaps">' + gaps.map(function (l) { return '<div>' + E(l) + '</div>'; }).join('') + '</div>' : '') +
      '<details open><summary>查看投料变化与营养来源</summary>' +
      table(['原料','原重 g','目标 g','差额 g','单价 元/kg','目标成本 元','参考条目'],inputs(data)) +
      '<p>用每项净重（千克）乘采购单价，再相加。缺价时仅列出已知部分，不计损耗、加工、包装和税费。</p></details>' +
      '<details class="nutrition-table"><summary>每 100 g 营养估算与覆盖率</summary>' +
      table(['指标','原配方','目标','变化','已匹配重量占比'],rows) +
      '<p>按各原料净重占比加权，使用任务创建时保存的食品通用参考或企业规格。某个指标缺失就显示「—」。未计烹饪与水分损失，不能直接用作营养标签。</p></details>' +
      '<div class="rd-links no-print"><a href="#taskAssistant">询问研发助手 ↓</a><a href="#feedbackPanel">查看试产与下一版 ↓</a>' +
      '<button id="saveCsv" class="link-btn" type="button">导出核算表 CSV</button></div></div></section>';
  }
  function trialText(value) {
    var match = FL.TRIAL_RESULTS.find(function (it) {return it.value === value;});
    return match ? match.text : '尚未试产';
  }
  function ledger(data) {
    var list = data.trials || [], next = data.iteration, last = list[0];
    var heading = '<p class="rd-muted">每个实际批次单独保留。最新批次通过且预算与风味数据满足条件后，可采纳为新配方。原配方保留。</p>';
    if (!last) return heading;
    var history = table(['批号','日期','结果','评分','记录'],list.map(function (t) {
      return [E(t.batchCode || '记录 #' + t.id), E(FL.fmtDate(t.createdAt)), E(trialText(t.trialResult)),n(t.rating),E(t.comment || '—')];
    }));
    if (next) return '<div class="rd-callout">已归档 · ' + (next.decision === 'ADOPT' ? '已采纳' : '已转入改进') +
      ' <a href="../recipe/recipe-edit.html?id=' + encodeURIComponent(next.recipeId) + '">' + E(next.recipeName) + ' →</a></div>' + history;
    var target = data.targetSnapshot || {}, m = target.metrics, limit = (data.constraints || {}).costLimit;
    var reason = last.trialResult !== 'PASSED' ? '最近一批未通过' :
      limit != null && (!m || m.batchCost == null || m.batchCost > limit) ? '成本超限或单价待补充' :
      (target.items || []).some(function (item) {return !item.attributeAvailable;}) ? '有原料缺风味属性' : '';
    var name = ((data.baselineSnapshot || {}).recipeName || data.taskName || '实验配方').slice(0,78) + ' · 小试 #' + data.id;
    return heading + history + '<div class="next-version no-print"><div class="field"><label for="nextName">下一版配方名称</label>' +
      '<input id="nextName" maxlength="100" value="' + E(name) + '" /></div><div class="rd-links">' +
      (reason ? '<span>' + E(reason) + '</span>' : '<button type="button" class="primary-btn" data-decision="ADOPT">采纳为下一版</button>') +
      '<button type="button" class="secondary-btn" data-decision="REVISE">另存一版继续改</button></div></div>';
  }
  function download(data) {
    var rows = [['任务编号',data.id],['任务名称',data.taskName],['创建时间',FL.fmtDate(data.createdAt)],
      ['成本上限（元/批）',(data.constraints || {}).costLimit],['基准 / 目标','净重 g','成本 元/批','已知小计 元','成本 元/kg','计价重量 %']];
    [data.baselineSnapshot,data.targetSnapshot].forEach(function (s,i) {
      var m = s.metrics;
      rows.push([i ? '目标' : '基准',s.totalAmount,m.batchCost,m.knownCost,m.costPerKg,m.priceCoverage]);
    });
    rows.push([],['方案','原料','重量 g','单价 元/kg','小计 元','FDC ID','匹配说明','风味来源','营养来源','来源品名','来源版本']
      .concat(fields.map(function (f) {return f[1]+' '+f[2]+'/100 g';})));
    [data.baselineSnapshot,data.targetSnapshot].forEach(function (s,i) {
      s.items.forEach(function (line) {
        var ref = line.reference || {};
        rows.push([i ? '目标' : '基准',line.ingredientName,line.amount,line.costPerUnit == null ? null : n(line.costPerUnit*1000,5),
          line.costPerUnit == null ? null : n(line.amount*line.costPerUnit,8),ref.fdcId,line.referenceNote,line.dataSource,
          ref.source,ref.name,line.referenceRevision].concat(fields.map(function (f) {return (ref.per100g || {})[f[0]];})));
      });
    });
    rows.push([],['每100g营养估算（按原料净重，未计加工损失）','基准','目标','基准覆盖率 %','目标覆盖率 %']);
    fields.forEach(function (v) {
      var a=data.baselineSnapshot.metrics,b=data.targetSnapshot.metrics;
      rows.push([v[1]+' '+v[2],a.per100g[v[0]],b.per100g[v[0]],a.coverage[v[0]],b.coverage[v[0]]]);
    });
    rows.push([],['试产批号','结果','评分','备注']);
    (data.trials || []).forEach(function (t) {rows.push([t.batchCode,trialText(t.trialResult),t.rating,t.comment]);});
    if (data.iteration) rows.push(['下一版',data.iteration.recipeName,data.iteration.decision]);
    var csv = rows.map(function (row) {
      return row.map(function (v) {
        var value = v == null ? '' : String(v);
        if (typeof v === 'string' && /^[\s\u0000-\u001F\uFEFF]*[=+\-@＝＋－＠]/.test(value)) value = "'" + value;
        return '"' + value.replace(/"/g,'""') + '"';
      }).join(',');
    }).join('\r\n');
    var a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob(['\ufeff',csv],{type:'text/csv;charset=utf-8'}));
    a.download='FlavorLogic-'+data.id+'.csv';
    a.click();
    setTimeout(function () { URL.revokeObjectURL(a.href); },5000);
  }
  FL.report = {metrics:metrics, ledger:ledger, trialText:trialText, download:download};
}(window.jQuery, window.FL));
