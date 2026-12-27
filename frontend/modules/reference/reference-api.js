(function (FL) {
  'use strict';
  var admin='/api/admin/knowledge/';
  FL.referenceApi={
    foods:function (q,links) {return FL.get('/api/food-reference'+FL.qs({q:q,links:links?1:null}));},
    history:function (id) {return FL.get('/api/food-reference'+FL.qs({eventsFor:id}));},
    link:function (data) {return FL.put('/api/admin/food-reference',data);},
    sites:function () {return FL.get(admin+'sites');},
    jobs:function () {return FL.get(admin+'jobs');},
    createJob:function (data) {return FL.post(admin+'jobs',data);},
    run:function (id) {return FL.put(admin+'jobs/'+encodeURIComponent(id)+'/run',{});},
    document:function (id) {return FL.get(admin+'documents/'+encodeURIComponent(id));},
    review:function (id,data) {return FL.put(admin+'documents/'+encodeURIComponent(id),data);},
    claim:function (data) {return FL.post(admin+'claims',data);}
  };
}(window.FL));
