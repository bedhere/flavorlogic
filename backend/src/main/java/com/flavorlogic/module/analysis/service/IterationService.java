package com.flavorlogic.module.analysis.service;

import com.flavorlogic.common.service.BaseService;
import com.flavorlogic.common.persistence.JdbcHelper;
import com.flavorlogic.common.util.*;
import com.flavorlogic.module.analysis.dao.TrialLedger;
import com.flavorlogic.module.analysis.dao.impl.AnalysisFeedbackDaoImpl;
import com.flavorlogic.module.analysis.dao.impl.AnalysisTaskDaoImpl;
import com.flavorlogic.module.analysis.model.*;
import com.flavorlogic.module.ingredient.dao.impl.IngredientDaoImpl;
import com.flavorlogic.module.recipe.dao.impl.RecipeDaoImpl;
import com.flavorlogic.module.recipe.dao.impl.RecipeItemDaoImpl;
import com.flavorlogic.module.recipe.engine.RecipeInputs;
import com.flavorlogic.module.recipe.model.*;
import java.util.*;

public class IterationService extends BaseService {
    public static class Request {
        public String name;
        public String decision;
    }

    public Map<String,Object> summary(Long userId) {
        return read(conn->TrialLedger.summary(conn,userId));
    }

    /** A confirmed trial branches into a new recipe. The source and its snapshots are never overwritten. */
    public Map<String,Object> create(Long userId, Long taskId, Request request) {
        String decision=ValidationUtil.requireOneOf(request.decision,"试产决策","ADOPT","REVISE");
        String name=ValidationUtil.requireText(request.name,"下一版名称",100);
        return write(conn->{
            TrialLedger.lock(conn,taskId,userId);
            Map<String,Object> existing=TrialLedger.iteration(conn,taskId);
            if (existing!=null) {
                if (!decision.equals(existing.get("decision"))) throw BizException.conflict("该任务已有其他试产决策，请刷新");
                return existing;
            }
            AnalysisTask task=new AnalysisTaskDaoImpl().findDetailById(conn,taskId);
            AnalysisFeedback feedback=new AnalysisFeedbackDaoImpl().findByTaskAndUser(conn,taskId,userId);
            if (!AnalysisTask.STATUS_COMPLETED.equals(task.getStatus()) || feedback==null
                    || !TrialLedger.hasTrials(conn,taskId)) throw BizException.conflict("请先记录实际试产结果");
            if ("ADOPT".equals(decision) && !AnalysisFeedback.TRIAL_PASSED.equals(feedback.getTrialResult())) {
                throw BizException.conflict("最近一批试产未通过，可另存为待改进配方");
            }
            RecipeSnapshot target=JsonUtil.gson().fromJson(task.getTargetSnapshotJson(),RecipeSnapshot.class);
            RecipeSnapshot base=JsonUtil.gson().fromJson(task.getBaselineSnapshotJson(),RecipeSnapshot.class);
            if (target==null || base==null || target.getItems()==null) throw BizException.conflict("快照不完整，请重新分析");
            if ("ADOPT".equals(decision)) {
                AnalysisConstraints limits=JsonUtil.gson().fromJson(task.getConstraintJson(),AnalysisConstraints.class);
                if (limits!=null && limits.getCostLimit()!=null && (target.metrics==null || target.metrics.batchCost==null
                        || target.metrics.batchCost.compareTo(limits.getCostLimit())>0)) {
                    throw BizException.conflict("成本超出上限或单价不全，请另存为待改进配方并重新核算");
                }
                if (target.getItems().stream().anyMatch(i->!Boolean.TRUE.equals(i.getAttributeAvailable()))) {
                    throw BizException.conflict("存在无风味属性的原料，请先补充后重新分析");
                }
            }
            Recipe recipe=new Recipe();
            recipe.setName(name);
            recipe.setUserId(userId);
            recipe.setProcessNote(base.getProcessNote());
            recipe.setProductType(base.getProductType());
            recipe.setRemark(("ADOPT".equals(decision)?"采纳试产方案":"待改进方案")+" · 来源分析 #"+taskId);
            recipe.setStatus(Recipe.STATUS_ACTIVE);
            recipe.setVersionNo(1);
            for (RecipeSnapshot.SnapshotItem s:target.getItems()) {
                RecipeItem item=new RecipeItem(s.getIngredientId(),s.getIngredientName(),s.getAmount(),s.getUnit());
                item.setCostPerUnit(s.getCostPerUnit());
                recipe.getItems().add(item);
            }
            RecipeInputs.normalize(recipe.getItems(),new IngredientDaoImpl().listEnabled(conn));
            long id=new RecipeDaoImpl().insert(conn,recipe);
            RecipeItemDaoImpl itemDao=new RecipeItemDaoImpl();
            for (RecipeItem item:recipe.getItems()) {
                item.setRecipeId(id);
                itemDao.insert(conn,item);
            }
            JdbcHelper.update(conn,"INSERT INTO rd_iteration(task_id,next_recipe_id,user_id,decision) VALUES (?,?,?,?)",
                    taskId,id,userId,decision);
            return TrialLedger.iteration(conn,taskId);
        });
    }
}
