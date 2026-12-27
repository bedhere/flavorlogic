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
        String prompt=TextUtil.isBlank(previous)?question:"上次的问题是「"+previous+"」。本次问题是「"+question+"」。以本次为准。";
        String scene=extract?"DRAFT_PARSE":input.taskId!=null?"RESULT_EXPLAIN":"KNOWLEDGE_QA";
        long count=read(c->JdbcHelper.queryLong(c,"SELECT COUNT(*) FROM ai_call_log WHERE user_id=? "
                +"AND created_at>=NOW()-INTERVAL 60 SECOND",uid));
        if (count>=15) throw new BizException(429,"提问较频繁，请稍等一分钟再试");
        ResearchFacts data=new ResearchFacts(question);
        if (extract) {
            data.extract(Services.sourceDocument().detail(input.documentId));
        } else if (input.taskId!=null) {
            data.task(uid,input.taskId);
        } else {
            if (data.personal()) data.workspace(uid);
            data.catalog(input.fdcId);
            data.help();
            data.documents();
            if (data.items.isEmpty() && !TextUtil.isBlank(previous) && question.length()<24) {
                ResearchFacts prior=new ResearchFacts(previous);
                prior.catalog(null);
                if (prior.personal()) prior.workspace(uid);
                if (!prior.items.isEmpty()) data=prior;
            }
        }
        if (!extract && data.needsSpecialist()) {
            data.items.clear();
            data.next="请交由具备资质的专业人员审查，系统仅支持原料数据核对、研发复盘和试产记录。";
        }
        ResearchAnswer result=new ResearchAnswer();
        result.taskId=input.taskId;
        result.nextStep=data.next;
        result.mode="LOCAL";
        if (data.items.isEmpty()) {
            result.mode="NO_EVIDENCE";
            result.answer=extract?"没有可提取的正文片段。请检查来源文件。":"没有找到足够依据，暂时无法回答。请选一项分析、输入准确食材名或让管理员补充资料。";
            result.notice="未调用模型。";
        } else {
            result.sources=new ArrayList<>(data.items.subList(0,Math.min(3,data.items.size())));
            result.answer=extract?"候选原文如下，请人工确认。":result.sources.stream()
                    .map(i->i.text).collect(Collectors.joining("\n"));
            if (!extract && data.items.stream().allMatch(i->Set.of("GUIDE","METHOD","TRIAL","REVIEW").contains(i.id) || i.id.endsWith("-LEGACY"))) {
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
                +"VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",uid,input.taskId,scene,result.model,TextUtil.sha256Hex(prompt),
                references,result.promptTokens,result.completionTokens,result.elapsedMs,generated?1:0,generated?0:1,
                generated?null:result.notice));
        return result;
    }
}
