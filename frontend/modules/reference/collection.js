(function ($,FL) {
  'use strict';
  var E=FL.escape,api=FL.referenceApi,root='https://api.nal.usda.gov/';
  var activeDoc=null, docToken=0, loading=false, mounted=false, prepared=null, sites=[], documentId=0;
  var statusText={REVIEW_PENDING:'待审核',APPROVED:'已通过',REJECTED:'已拒绝',ARCHIVED:'已归档'};
  var jobText={PENDING:'待执行',RUNNING:'采集中',COMPLETED:'已采集',FAILED:'采集失败',CANCELLED:'已取消'};
  function mount(id) {
    activeDoc=null; docToken++; loading=false; mounted=false; prepared=null;
    sites=[]; enabled=false; initialized=false; documentId=id;
    $('#collection').html('<div class="panel"><div class="panel-head"><h3>受控采集</h3><a class="link-btn" href="../../admin/knowledge/knowledge.html">来源与许可 →</a></div>'+
      '<div class="panel-body"><div id="collectionNotice" class="rd-muted">正在确认来源…</div>'+
      '<form id="collectForm" class="form-grid"><div class="field"><label for="siteId">许可来源</label><select required id="siteId"></select></div>'+
      '<div class="field"><label for="seedUrl">资料网址</label><input type="url" id="seedUrl" maxlength="1500" required placeholder="粘贴已授权的 HTTPS 资料页地址" /></div>'+
      '<div class="rd-links span-2"><button type="submit" disabled class="primary-btn" id="createJob">采集到待审区</button><a href="#lookup">按食品编号选取 USDA 数据</a>'+
      '<button type="button" class="link-btn" id="refreshJobs">刷新任务</button></div></form>'+
      '<div id="collectStatus" role="status" aria-live="polite"></div></div><div id="jobList"></div></div><div id="documentWork"></div>');
    $('#collectForm').on('submit',function (e) {
      e.preventDefault();
      if (loading) return;
      lock(true);
      report('正在建立任务并核对来源…');
      api.createJob({siteId:Number($('#siteId').val()),seedUrl:$('#seedUrl').val().trim()})
        .then(function (job) {return run(job.id);})['catch'](failed);
    });
    $('#siteId').on('change',function () { $('#seedUrl').val(''); });
    $('#refreshJobs').on('click',refresh);
    $('#jobList').on('click','[data-run]',function () { if(!loading) run(Number(this.dataset.run))['catch'](failed); });
    $('#jobList').on('click','[data-doc]',function () { loadDoc(Number(this.dataset.doc)); });
    $('#documentWork').on('submit','#extractForm',extract).on('click','[data-review]',review).on('click','.save-claim',saveClaim);
    mounted=true;
  }
  var enabled=false, initialized=false;
  function open() {
    if (!mounted || initialized) return;
    initialized=true;
    Promise.all([api.sites(),FL.researchApi.status()]).then(function (r) {
      sites=r[0].filter(function (s) {return Number(s.status)===1 && Number(s.crawlAllowed)===1;});
      enabled=!!r[1].crawlEnabled && sites.length>0;
      $('#siteId').html(sites.map(function (s) {return '<option value="'+E(s.id)+'">'+E(s.siteName)+'</option>';}).join(''));
      $('#collectionNotice').text(enabled ? '每次只取一个允许采集的公开页面。核对许可和 URL，勿在网址中写入密钥。采集成功后仍需人工审核。' :
        '服务器尚未开启采集或没有可用的许可来源。可在来源审核页手工导入。');
      lock(false);
      if (prepared) prepare(prepared);
    })['catch'](function(e) { initialized=false; report(e.message,true); });
    refresh();
    if (documentId) loadDoc(documentId);
  }
  function prepare(food) {
    prepared=food;
    if (!sites.length) return;
    var site=sites.find(function (s) {return s.baseUrl===root;});
    if (!site) {report('USDA 采集来源未启用，请检查许可设置。',true); return;}
    $('#siteId').val(String(site.id));
    $('#seedUrl').val(root+'fdc/v1/food/'+food.fdcId);
    report('已选定 '+food.name+' · FDC '+food.fdcId+'。请确认后采集。');
    prepared=null;
  }
  function lock(flag) {
    loading=flag;
    $('#collectForm input,#collectForm select,#createJob,[data-run]').prop('disabled',flag || !enabled);
    $('#createJob').text(flag?'采集中…':'采集到待审区');
  }
  function report(text,error) {
    $('#collectStatus').attr('class',error?'rd-callout rd-warn':'rd-callout').text(text);
  }
  function failed(e) {lock(false); report(e.message||'采集未完成，请刷新任务。',true); refresh();}
  function run(id) {
    lock(true);
    report('正在采集任务 #'+id+'，核对数据并检查重复记录…');
    return api.run(id).then(function (job) {
      lock(false);
      report(job.status==='COMPLETED'?'采集完成。请核对正文和数据来源。':job.errorMessage||'任务未完成，请核对状态。',job.status!=='COMPLETED');
      refresh();
      if (job.documentId) loadDoc(job.documentId);
    });
  }
  function refresh() {
    api.jobs().then(function (jobs) {
      $('#jobList').html(jobs.length?'<div class="table-wrap"><table><thead><tr><th>编号</th><th>来源和地址</th><th>创建时间</th><th>状态</th><th>操作</th></tr></thead><tbody>'+
        jobs.map(function (j) {
          var action=j.documentId?'<button type="button" class="link-btn" data-doc="'+E(j.documentId)+'">核对与提取</button>':
            j.status==='PENDING'?'<button type="button" class="link-btn" data-run="'+E(j.id)+'">执行</button>':'—';
          return '<tr><td>#'+E(j.id)+'</td><td>'+E(j.siteName)+'<small>'+E(j.seedUrl)+'</small></td><td>'+E(FL.fmtDate(j.createdAt))+
            '</td><td>'+E(jobText[j.status]||j.status)+(j.errorMessage?'<small class="rd-warn">'+E(j.errorMessage)+'</small>':'')+'</td><td>'+action+'</td></tr>';
        }).join('')+'</tbody></table></div>':'<p class="rd-muted panel-body">暂时没有任务。可在「食品参考」选择一项原料，再点「采集在线数据」。</p>');
      lock(loading);
    })['catch'](function (e) { $('#jobList').text(e.message); });
  }
  function loadDoc(id) {
    var token=++docToken;
    activeDoc=null;
    $('#documentWork').html(FL.loading('正在读取来源资料…'));
    api.document(id).then(function (doc) {
      if (token!==docToken) return;
      activeDoc=doc;
      var url=FL.assistant.external(doc.url), pending=doc.reviewStatus==='REVIEW_PENDING';
      $('#documentWork').html('<section class="panel"><div class="panel-head"><h3>#'+E(doc.id)+' '+E(doc.title)+'</h3>'+
        '<span class="tag">'+E(statusText[doc.reviewStatus]||doc.reviewStatus)+'</span></div>'+
        '<div class="panel-body"><div class="rd-links">'+(url?'<a href="'+E(url)+'" target="_blank" rel="noopener noreferrer">核对来源 ↗</a>':'')+
        '<span>'+E(doc.licenseType||'许可待确认')+'</span><span>'+E(FL.fmtDate(doc.fetchedAt||doc.createdAt))+'</span></div>'+
        (doc.summary?'<p class="rd-muted">'+E(doc.summary)+'</p>':'')+
        (url && /^https:\/\/fdc\.nal\.usda\.gov\//.test(url)?'<p class="rd-muted">以下正文由 USDA 接口数据按每 100 g 整理。提取结果逐句对应本页正文。</p>':'')+
        '<pre class="raw-doc">'+E(doc.contentText)+'</pre>'+
        (pending?'<div class="field"><label for="reviewMemo">人工审核意见</label><input id="reviewMemo" maxlength="500" placeholder="填写来源、适用范围和审核依据" /></div>'+
          '<div class="rd-links"><button type="button" class="secondary-btn" data-review="APPROVED">审核通过</button>'+
          '<button type="button" class="link-btn danger" data-review="REJECTED">拒绝</button></div>':'')+
        ((pending||doc.reviewStatus==='APPROVED')?'<form class="rd-search" id="extractForm"><input id="extractTerm" aria-label="提取重点" maxlength="400" placeholder="提取重点，如总糖、能量和单位（选填）" />'+
          '<button class="primary-btn">AI 提取文档原句</button></form><div id="candidates" aria-live="polite"></div>':'')+
        '<div class="rd-links"><a href="../../admin/knowledge/evidence.html">审核证据与属性 →</a></div></div></section>');
      $('#documentWork')[0].scrollIntoView({block:'start'});
    })['catch'](function (err) {if(token===docToken) $('#documentWork').text(err.message);});
  }
  function review() {
    var decision=this.dataset.review, doc=activeDoc, memo=$('#reviewMemo').val().trim();
    if (!memo) {$('#reviewMemo').focus(); FL.toast('请记录审核意见','warn'); return;}
    FL.confirm(decision==='APPROVED'?'确认已核对原文与来源许可？通过后团队即可检索。':'拒绝这份来源资料？',
      {title:'审核文档 #'+doc.id,okText:'确认审核'}).then(function (yes) {
        if (!yes || doc!==activeDoc) return;
        $('[data-review]').prop('disabled',true);
        api.review(doc.id,{reviewStatus:decision,reviewNote:memo}).then(function () {
          FL.toast('文档审核已保存','success');
          if (activeDoc===doc) loadDoc(doc.id);
        })['catch'](function (e) { $('[data-review]').prop('disabled',false); FL.toast(e.message,'error'); });
      });
  }
  function extract(e) {
    e.preventDefault();
    var doc=activeDoc;
    $('#extractForm button').prop('disabled',true);
    $('#candidates').html(FL.loading('从当前文档筛选原句…'));
    FL.researchApi.extract({documentId:doc.id,question:$('#extractTerm').val().trim()}).then(function (r) {
      if (doc!==activeDoc) return;
      var sources=(r.sources||[]).filter(function (s) {return doc.contentText.includes(s.text);});
      $('#candidates').html('<p class="rd-callout">'+E(r.notice)+' '+E(r.nextStep)+'</p>'+
        sources.map(function (s) {
          return '<article class="claim-draft"><blockquote>'+E(s.text)+'</blockquote><div class="field"><label>待审结论'+
            '<textarea maxlength="2000" rows="2">'+E(s.text)+'</textarea></label></div>'+
            '<button type="button" class="secondary-btn save-claim">存为待审证据</button></article>';
        }).join('')+(sources.length?'':'<p>未找到可逐字核对的原文，请手动阅读资料。</p>'));
    })['catch'](function (err) {if (doc===activeDoc) $('#candidates').text(err.message);}).then(function () {
      if(doc===activeDoc) $('#extractForm button').prop('disabled',false);
    });
  }
  function saveClaim() {
    var $btn=$(this),$article=$btn.closest('article'),text=$article.find('textarea').val().trim();
    if (!text) { FL.toast('请填写待审结论','warn'); return; }
    $btn.prop('disabled',true);
    api.claim({documentId:activeDoc.id,claimText:text,quoteText:$article.find('blockquote').text(),claimType:'KNOWLEDGE',evidenceLevel:'UNVERIFIED'})
      .then(function (claim) {
        $btn.text('已进入审核队列 #'+claim.id);
        $article.find('textarea').prop('readOnly',true);
      })['catch'](function (err) { FL.toast(err.message,'error'); $btn.prop('disabled',false); });
  }
  FL.collection={mount:mount,open:open,prepare:prepare};
}(window.jQuery,window.FL));
