package com.flavorlogic.module.analysis.dao;

import com.flavorlogic.common.persistence.JdbcHelper;
import com.flavorlogic.common.util.BizException;
import com.flavorlogic.module.analysis.model.AnalysisFeedback;
import com.flavorlogic.module.analysis.model.AnalysisTask;
import java.sql.Connection;
import java.util.*;

public final class TrialLedger {
    private TrialLedger() {}

    /** Serialize edits, adoption and deletion of the same task. */
    public static void lock(Connection conn, Long taskId, Long userId) {
        Long owner = JdbcHelper.queryOne(conn,"SELECT user_id FROM analysis_task WHERE id=? FOR UPDATE",
                rs -> rs.getLong(1), taskId);
        if (owner == null) throw BizException.notFound("分析任务不存在");
        if (!owner.equals(userId)) throw BizException.forbidden("只能处理自己的分析任务");
    }

    public static void lockEditable(Connection conn, Long taskId, Long userId) {
        lock(conn,taskId,userId);
        if (iteration(conn,taskId)!=null) throw BizException.conflict("该任务已生成下一版，原试产记录已归档");
    }

    public static boolean hasTrials(Connection conn, Long taskId) {
        return JdbcHelper.queryLong(conn,"SELECT COUNT(*) FROM rd_trial_event WHERE task_id=?", taskId)>0;
    }

    public static Map<String,Object> iteration(Connection conn, Long taskId) {
        return JdbcHelper.queryOne(conn,"SELECT l.next_recipe_id,l.decision,l.created_at,r.name,r.status "
                +"FROM rd_iteration l JOIN recipe r ON r.id=l.next_recipe_id WHERE l.task_id=? FOR UPDATE",
                rs->Map.of("recipeId",rs.getLong(1),"decision",rs.getString(2),"createdAt",rs.getString(3),
                        "recipeName",rs.getString(4),"active",rs.getInt(5)==1),taskId);
    }

    public static void attach(Connection conn, AnalysisTask task) {
        task.iteration = iteration(conn,task.getId());
        task.parentTaskId = JdbcHelper.queryOne(conn,"SELECT task_id FROM rd_iteration WHERE next_recipe_id=? AND user_id=?",
                rs->rs.getLong(1),task.getRecipeId(),task.getUserId());
        task.trials = JdbcHelper.queryList(conn, "SELECT id,batch_code,trial_result,rating,trial_note,created_at "
                +"FROM rd_trial_event WHERE task_id=? AND user_id=? ORDER BY id DESC",rs->{
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("id",rs.getLong(1));
            row.put("batchCode",rs.getString(2));
            row.put("trialResult",rs.getString(3));
            row.put("rating",JdbcHelper.getInteger(rs,"rating"));
            row.put("comment",rs.getString(5));
            row.put("createdAt",rs.getString(6));
            return row;
        },task.getId(),task.getUserId());
    }

    public static void record(Connection conn, AnalysisFeedback f) {
        if (f.getTrialResult()==null || AnalysisFeedback.TRIAL_NOT_TRIED.equals(f.getTrialResult())) {
            if (hasTrials(conn,f.getTaskId())) throw BizException.conflict("已有试产记录，请选择本次试产结果");
            return;
        }
        if (f.batchCode!=null && !f.batchCode.isBlank() && JdbcHelper.queryLong(conn,
                "SELECT COUNT(*) FROM rd_trial_event WHERE task_id=? AND batch_code=?",f.getTaskId(),f.batchCode)>0) {
            throw BizException.conflict("该批号已登记，请核对批号或查看已保存的记录");
        }
        JdbcHelper.update(conn, "INSERT INTO rd_trial_event(task_id,user_id,batch_code,trial_result,rating,trial_note) "
                +"VALUES (?,?,?,?,?,?)",f.getTaskId(),f.getUserId(),f.batchCode,f.getTrialResult(),f.getRating(),f.getComment());
    }

    private static final String WORKFLOW = " FROM analysis_task t LEFT JOIN analysis_feedback f ON f.task_id=t.id "
            +"AND f.user_id=t.user_id LEFT JOIN rd_iteration i ON i.task_id=t.id WHERE t.user_id=? AND t.status='COMPLETED' ";

    public static Map<String,Object> summary(Connection conn, Long userId) {
        Map<String,Object> data = JdbcHelper.queryOne(conn,"SELECT COUNT(*),"
                +"SUM(COALESCE(f.trial_result,'NOT_TRIED')='NOT_TRIED'),SUM(f.trial_result='PASSED'),"
                +"SUM(f.trial_result IN ('PARTIAL','FAILED')),COUNT(i.task_id),"
                +"SUM(i.decision='ADOPT'),SUM(i.task_id IS NULL AND f.trial_result IN ('PASSED','PARTIAL','FAILED'))"
                + WORKFLOW,rs->{
            Map<String,Object> row=new LinkedHashMap<>();
            String[] keys={"completed","untried","passed","needsWork","iterated","adopted","undecided"};
            for (int k=0;k<keys.length;k++) row.put(keys[k],rs.getLong(k+1));
            return row;
        },userId);
        data.put("queue",JdbcHelper.queryList(conn,"SELECT t.id,t.task_name,t.goal_type,t.finished_at,"
                +"COALESCE(f.trial_result,'NOT_TRIED') AS trial"+WORKFLOW
                +"AND i.task_id IS NULL ORDER BY t.finished_at DESC,t.id DESC LIMIT 8",rs->Map.of(
                        "id",rs.getLong(1),"taskName",rs.getString(2),"goalType",rs.getString(3),
                        "date",Objects.toString(rs.getString(4),""),"trialResult",rs.getString(5)),userId));
        return data;
    }
}
