FL.view(function ($, FL, content) {
  'use strict';
  if (content) {
    FL.layout({ active:'guide', title:'使用教程', content:'<div class="rd-guide"></div>' });
    $('#pageBody').siblings('.page-title').remove();
    $('#pageBody .rd-guide').append(Array.from(content.childNodes));
  } else {
    FL.initTheme();
  }
  function draw() {
    var sugar = Number($('#sugarRange').val());
    var mix = FL.batch.demo(sugar);
    $('#sugarValue,#demoSugar').text(sugar + ' g');
    $('#demoWater').text((980 - sugar) + ' g');
    $('#demoPrice').text(mix.price + ' 元');
    $('#demoSweet').text(mix.sweet + ' 分');
    $('#demoNote').text('每批少用 ' + (80 - sugar) + ' g 糖，示例成本少 ' + mix.saving + ' 元。');
    $('#guideStart').attr('href', '../recipe/recipe-edit.html?example=' + sugar);
    $('#lemonSlice').attr('transform','translate(182 127) rotate(' + (sugar - 79) + ')');
  }
  if (FL.batch.example) $('#sugarRange').val(FL.batch.example);
  $('#sugarRange').on('input change', draw);
  draw();
  document.documentElement.classList.remove('loading-example');
});
