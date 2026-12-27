(function (FL) {
  'use strict';
  FL.researchApi = {
    status: function () { return FL.get('/api/ai/status'); },
    ask: function (payload) { return FL.post('/api/ai/ask',payload); },
    extract: function (payload) { return FL.post('/api/admin/ai/extract',payload); }
  };
}(window.FL));
