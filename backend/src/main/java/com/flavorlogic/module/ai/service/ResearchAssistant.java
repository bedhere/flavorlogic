package com.flavorlogic.module.ai.service;

import com.flavorlogic.common.persistence.JdbcHelper;
import com.flavorlogic.common.service.BaseService;
import com.flavorlogic.common.service.Services;
import com.flavorlogic.common.util.*;
import com.flavorlogic.module.ai.model.*;
import java.util.*;
import java.util.stream.Collectors;

public final class ResearchAssistant extends BaseService {
    private final LocalModel model=new LocalModel();

    public Map<String,Object> status(boolean admin) {
        Map<String,Object> info=new LinkedHashMap<>();
        info.put("configured",model.configured());
        info.put("available",model.healthy());
        info.put("model",model.configured()?model.name:null);
        if (admin) {
            info.put("crawlEnabled","true".equalsIgnoreCase(System.getenv("FLAVORLOGIC_CRAWL_ENABLED")));
            info.put("usage",read(c->JdbcHelper.queryOne(c,"SELECT COUNT(*),SUM(fallback_used=0 AND success=1),"
                    +"ROUND(AVG(IF(fallback_used=0,elapsed_ms,NULL))) FROM ai_call_log "
                    +"WHERE created_at>=NOW()-INTERVAL 24 HOUR",rs->Map.of("requests",rs.getLong(1),
                    "generated",rs.getLong(2),"meanMs",rs.getLong(3)))));
        }
        return info;
    }

    public ResearchAnswer respond(long uid,ResearchQuestion input,boolean extract) {
        long start=System.nanoTime();
        if (input==null) throw BizException.badRequest("请输入问题");
        String question=extract && TextUtil.isBlank(input.question)
                ? "找出最有用的原料、测量值、单位和适用条件" : ValidationUtil.requireText(input.question,"问题",400);
        if (extract && input.documentId==null) throw BizException.badRequest("请选择来源文档");
        if ((extract && input.taskId!=null) || (!extract && input.documentId!=null)) throw BizException.badRequest("资料范围无效");
        String previous=ValidationUtil.optionalText(input.previousQuestion,400,"前一个问题");
        boolean follow = !extract && !TextUtil.isBlank(previous) && !ResearchScope.blocked(previous)
                && question.matches("^(那|它|这个|这份|再|还有|换成|成本呢|热量呢|蛋白质呢|含糖量呢|钠呢|多少钱|为什么呢).*");
        String prompt=follow?"上次的问题是「"+previous+"」。本次问题是「"+question+"」。以本次为准。":question;
        String scene=extract?"DRAFT_PARSE":input.taskId!=null?"RESULT_EXPLAIN":"KNOWLEDGE_QA";
        long count=read(c->JdbcHelper.queryLong(c,"SELECT COUNT(*) FROM ai_call_log WHERE user_id=? "
                +"AND created_at>=NOW()-INTERVAL 60 SECOND",uid));
        if (count>=15) throw new BizException(429,"提问较频繁，请稍等一分钟再试");
        ResearchFacts data=new ResearchFacts(question);
        boolean scoped=input.taskId!=null || input.fdcId!=null;
        boolean specialist=!extract && data.needsSpecialist();
        boolean excluded=!extract && ResearchScope.blocked(question);
        boolean localRecipe=false;
        if (extract) {
            data.extract(Services.sourceDocument().detail(input.documentId));
        } else if (!excluded && !specialist) {
            boolean domain=ResearchScope.accepts(question,scoped || follow);
            if (!scoped && data.recipe(uid,follow?previous:null)) {
                localRecipe=true;
            } else if (!domain && scoped) {
                excluded=true;
            } else if (input.taskId!=null) {
                data.task(uid,input.taskId);
                if (data.items.isEmpty()) data.help();
            } else {
                if (input.fdcId==null && domain && data.personal() && question.matches(".*(进度|待办|多少份|几份|多少次|待试产|待决策|统计|工作台|最近|还没|几次).*")) data.workspace(uid);
                if (input.fdcId==null && data.items.isEmpty() && question.matches(".*(风味|味道|什么作用|做什么用|用途|区别|搭配|是什么原料|属性|口味).*"))
                    data.ingredients();
                if (input.fdcId==null && domain && data.items.isEmpty() &&
                        question.matches(".*(减糖|控糖|低糖|太甜|太咸|减钠|八维|配方生成|试产|生成.*配方).*")) data.help();
                if (data.items.isEmpty()) data.catalog(input.fdcId);
                if (data.items.isEmpty() && follow && domain) {
                    ResearchFacts contextual=new ResearchFacts(previous+" "+question);
                    contextual.catalog(null);
                    if (!contextual.items.isEmpty()) data=contextual;
                }
                if (domain && data.items.isEmpty()) data.help();
                if (data.items.isEmpty() && !question.matches(".*(多少糖|含量|营养|蛋白质|热量|能量|每百克|100克).*")) data.ingredients();
                if (domain && data.items.isEmpty()) data.documents();
                if (!domain && data.items.isEmpty()) excluded=true;
            }
        }
        ResearchAnswer result=new ResearchAnswer();
        result.taskId=(specialist || excluded)?null:input.taskId;
        result.nextStep=data.next;
        result.mode="LOCAL";
        if (!extract && (excluded || specialist || data.items.isEmpty())) {
            result.mode=excluded?"OUT_OF_SCOPE":specialist?"SPECIALIST":"NO_EVIDENCE";
            result.answer=excluded?"我只回答食之有理的食品配方、原料、风味分析和试产问题，无法处理这个话题。":
                    specialist?"我不能判断医疗、食用安全、保质期或上市合规问题，请由相应专业人员核实。":
                    "当前资料不足，无法给出可靠结论。请补充配方全名、具体原料或选中一份分析报告。";
            result.notice="未调用模型";
            result.nextStep=null;
            result.suggestions=ResearchScope.ideas(input.taskId!=null,input.fdcId!=null);
        } else if (data.items.isEmpty()) {
            result.mode="NO_EVIDENCE";
            result.answer="没有可提取的正文片段。请检查来源文件。";
            result.notice="未调用模型。";
        } else {
            result.sources=new ArrayList<>(data.items.subList(0,Math.min(3,data.items.size())));
            result.answer=extract?"候选原文如下，请人工确认。":result.sources.stream()
                    .map(i->i.text).collect(Collectors.joining("\n"));
            if (localRecipe) {
                result.notice="依据当前账号配方计算，未改动原始数据。";
            } else if (!extract && data.items.stream().allMatch(i->Set.of("GUIDE","METHOD","TRIAL","REVIEW").contains(i.id) || i.id.endsWith("-LEGACY"))) {
                result.notice="来自使用教程和系统规则。";
            } else {
                model.answer(result,prompt,data.items,extract);
            }
        }
        result.elapsedMs=(int)((System.nanoTime()-start)/1_000_000);
        boolean generated="MODEL".equals(result.mode);
        String references=result.sources.stream().map(i->i.id).collect(Collectors.joining(","));
        writeVoid(conn->JdbcHelper.update(conn,"INSERT INTO ai_call_log(user_id,task_id,scene,model_name,prompt_digest,"
                +"reference_codes,prompt_tokens,completion_tokens,elapsed_ms,success,fallback_used,error_message) "
                +"VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",uid,result.taskId,scene,result.model,TextUtil.sha256Hex(prompt),
                references,result.promptTokens,result.completionTokens,result.elapsedMs,generated?1:0,generated?0:1,
                generated?null:result.notice));
        return result;
    }
}
