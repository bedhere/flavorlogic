FL.view(function ($, FL) {
  'use strict';
  var edit = FL.ctx + '/modules/recipe/recipe-edit.html?admin=1';
  var base = '/api/admin/recipes', keyword = '', page = 1, revision = 0;
  var E = FL.escape;
  FL.start({}, function () {
    FL.layout({active:'admin-recipes', title:'配方管理', adminPage:true,
      crumb:'管理后台 / <strong>配方管理</strong>',
      subtitle:'管理全体成员的配方。新建配方归当前账号，编辑保留原作者。删除后历史分析仍可查看。',
      actions:'<a class="primary-btn" href="'+edit+'">新增配方</a>',
      content:'<form class="toolbar" id="recipeFilter"><label class="search"><input type="search" aria-label="配方或作者" placeholder="搜索配方名、用户名或昵称"></label>' +
        '<button class="primary-btn">查询</button><button type="reset" class="secondary-btn">重置</button></form><section class="panel" id="recipeAdmin"></section>'});
    $('#recipeFilter').on('submit reset',function (e) {
      if (e.type === 'submit') e.preventDefault();
      keyword = e.type === 'reset' ? '' : $(this).find('input').val().trim();
      page = 1;
      load();
    });
    $('#recipeAdmin').on('click','[data-delete]',function () {
      var btn = $(this);
      FL.confirm('删除「'+btn.closest('tr').find('strong').text()+'」？作者也将无法在配方库中使用它。',
        {title:'删除配方',danger:true,okText:'确认删除'}).then(function (ok) {
        if (!ok) return;
        btn.prop('disabled',true);
        return FL.del(base+'/'+btn.attr('data-delete')).then(function () { FL.toast('配方已删除'); load(); });
      }).catch(function (err) { btn.prop('disabled',false); FL.toast(err.message,'error'); });
    });
    load();
  });
  window.adminRecipePage = function (n) { page = n; load(); };
  function load() {
    var token = ++revision, region = $('#recipeAdmin');
    region.html(FL.loading('读取配方…'));
    FL.get(base+FL.qs({keyword:keyword,page:page})).then(function (data) {
      if (token !== revision) return;
      if (!data.list.length && page > 1) { page--; load(); return; }
      var rows = data.list.map(function (r) {
        return '<tr><td><strong>'+E(r.name)+'</strong></td><td>'+E(r.ownerName)+'</td><td>'+E(r.productType || '—')+
          '</td><td>'+r.itemCount+' 项</td><td>V'+r.versionNo+'</td><td>'+E(FL.fmtDate(r.updatedAt))+
          '</td><td><div class="row-actions"><a class="link-btn" href="'+edit+'&amp;id='+r.id+'">查看 / 编辑</a>'+
          '<button class="link-btn danger" data-delete="'+r.id+'">删除</button></div></td></tr>';
      }).join('');
      region.html('<div class="panel-head"><h3>全部配方</h3><span class="tag">共 '+data.total+' 份</span></div>'+
        (rows ? '<div class="table-wrap"><table><thead><tr><th>配方名称</th><th>作者</th><th>类型</th><th>配料</th><th>版本</th><th>更新时间</th><th>操作</th></tr></thead><tbody>'+
        rows+'</tbody></table></div>'+FL.pager(data,'adminRecipePage') : FL.empty('没有匹配的配方','试试其他名称或作者。')));
    }).catch(function (err) { if (token===revision) region.html(FL.empty('读取失败',err.message)); });
  }
});
