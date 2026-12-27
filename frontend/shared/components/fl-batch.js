(function ($, FL) {
  'use strict';
  function mass(unit) { return {g: 1, kg: 1000, mg: 0.001}[unit]; }
  FL.batch = {
    get example() {
      var example = Number(FL.query('example'));
      return example >= 20 && example <= 75 && example % 5 === 0 ? example : null;
    },
    demo: function (sugar) {
      // Prices are integer thousandths of a yuan. Preserve half-cent increments.
      var cost = 980 - sugar + 6 * sugar + 25 * 20;
      function money(value) { return (value / 1000).toFixed(value % 10 ? 3 : 2); }
      return {water:980-sugar, price:money(cost), saving:money(1880-cost), sweet:((sugar*100+20*8)/1000).toFixed(2)};
    },
    ingredients: function (list) {
      return [['饮用水', 900, 1], ['白砂糖', 80, 6], ['柠檬汁', 20, 25]].map(function (row) {
        var match = list.find(function (i) { return i.name === row[0]; });
        return {ingredientId: match && match.id, ingredientName: row[0], amount: row[1], unit: 'g', costPerUnit: row[2] / 1000};
      });
    },
    priceCell: '<td><input type="number" aria-label="采购单价（元/千克）" class="table-inline-input price-input" min="0" step="0.01" placeholder="选填" /></td>',
    setPrice: function ($row, item) {
      if (item.costPerUnit != null && mass(item.unit)) {
        $row.find('.price-input').val(Number((item.costPerUnit * 1000 / mass(item.unit)).toFixed(5)));
      }
    },
    collect: function ($row) {
      var u = $row.find('.unit-select').val();
      var raw = $row.find('.price-input').val();
      var grams = Number($row.find('.amount-input').val()) * mass(u);
      if (!mass(u)) { return {error: '请称重后改用 g、kg 或 mg'}; }
      if (!Number.isFinite(grams) || grams < 0.001 || grams > 999999.999 || Math.abs(Math.round(grams * 1000) - grams * 1000) > 0.000001) {
        return {error: '净重需为 0.001 到 999999.999 克，精确到毫克'};
      }
      if (raw !== '' && (!Number.isFinite(Number(raw)) || Number(raw) < 0 || Number(raw) > 1e10 || !/^\d+(\.\d{1,5})?$/.test(raw))) {
        return {error: '单价需为非负数，最多五位小数'};
      }
      if ($row.find('.price-input')[0].validity.badInput) return {error:'请核对采购单价'};
      return {amount: Number(grams.toFixed(3)), unit: 'g', costPerUnit: raw === '' ? null : Number((Number(raw) / 1000).toFixed(8))};
    },
    describe: function ($tbody, map) {
      var count = 0, total = 0, missing = 0, cost = 0, error = '';
      $tbody.find('.item-row').each(function () {
        var $row = $(this);
        var id = $row.find('.ingredient-select').val();
        if (!id) return;
        count++;
        if (!map[id]) error = '有食材已停用，请重新选择';
        var value = FL.batch.collect($row);
        if (value.error) { error = value.error; return; }
        total += value.amount;
        if (value.costPerUnit == null) missing++;
        else cost += value.amount * value.costPerUnit;
      });
      if (error) return error;
      return count + ' 项 · ' + Number(total.toFixed(3)) + ' g · ' + (!count ? '请先选择食材' :
        missing ? missing + ' 项缺单价' : '本批原料 ' + cost.toFixed(2) + ' 元');
    }
  };
}(window.jQuery, window.FL));
