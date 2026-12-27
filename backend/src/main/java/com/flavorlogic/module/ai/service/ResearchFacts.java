package com.flavorlogic.module.ai.service;

import com.flavorlogic.common.service.Services;
import com.flavorlogic.common.util.*;
import com.flavorlogic.module.ai.model.*;
import com.flavorlogic.module.analysis.model.*;
import com.flavorlogic.module.analysis.service.IterationService;
import com.flavorlogic.module.knowledge.model.*;
import com.flavorlogic.module.recipe.model.RecipeSnapshot;
import com.flavorlogic.module.reference.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/** Data minimization: no account details, complete recipes, process notes or free-form trial comments. */
final class ResearchFacts {
    final List<ResearchFact> items=new ArrayList<>();
    private final String q;
    private int length;
    String next="请选择一项已完成的分析，或输入食材名和希望了解的营养指标。";

    ResearchFacts(String question) { q=question; }
    private boolean about(String regex) { return java.util.regex.Pattern.compile(regex).matcher(q).find(); }
    private static String fmt(BigDecimal n) { return n==null ? "未知" : n.stripTrailingZeros().toPlainString(); }

    private void add(String id,String title,String text,String url) {
        if (TextUtil.isBlank(text) || items.size()>=12 || length>=2350) return;
        ResearchFact fact=new ResearchFact(id,title,text,url);
        items.add(fact);
        length+=fact.title.length()+fact.text.length();
    }

    void task(Long userId,long taskId) {
        AnalysisTask t=Services.analysis().detail(userId,taskId);
        AnalysisResult result=t.getResult();
        if (result==null || t.getTargetSnapshot()==null || t.getBaselineSnapshot()==null) {
            throw BizException.conflict("这项分析还没有完整结果，请选择另一项已完成的分析");
        }
        String prefix="T"+taskId+"-";
        RecipeSnapshot base=t.getBaselineSnapshot(), target=t.getTargetSnapshot();
        List<FlavorDelta> deltas=new ArrayList<>(result.getDeltas());
        deltas.sort(Comparator.<FlavorDelta>comparingInt(d->q.contains(d.getDimensionLabel())?0:1)
                .thenComparing(d->d.getDiff().abs(),Comparator.reverseOrder()));
        String focus=deltas.isEmpty() ? "主要风味" : deltas.get(0).getDimensionLabel();
        boolean cost=about("成本|单价|预算|价格|花费|多少钱|贵|便宜|超支");
        boolean trial=about("试产|打样|采纳|下一版|下一步|改进|记录|批次|通过");
        boolean nutrition=about("糖|钠|脂肪|热量|营养|蛋白|能量|纤维|碳水|含量");
        boolean method=about("怎么算|依据|覆盖|可信|参考分|置信|原理|计算|公式");
        boolean flavor=about("风味|酸|甜|苦|辣|咸|鲜|口感|麻|香|建议|调整|补偿|改进|主要变化|用量|投料|配比|分析|比较|对比");
        if (!(cost||trial||nutrition||method||flavor||about("差异|变了|变化|为什么|原因|解释|结果|这次|复盘"))) return;
        if (base.metrics==null || target.metrics==null) {
            add(prefix+"LEGACY","旧版任务","旧版任务缺少标准净重、单价或营养快照。请先称重并重新分析。",null);
            next="用实际净重更新基准配方，再重新导入目标方案。";
            return;
        }
        if (cost) cost(prefix,t);
        if (trial) trial(prefix,t);
        if (nutrition) nutrients(prefix,base,target);
        if (flavor || (!trial && !cost && !nutrition) || about("原因|为什么|用量|减少了什么")) {
            add(prefix+"WEIGHT","投料变化","基准 "+fmt(base.getTotalAmount())+" g，目标 "+fmt(target.getTotalAmount())
                    +" g。"+changes(base,target),null);
            int count=0;
            for (FlavorDelta d:deltas) {
                if (count>0 && (d.getDiff().signum()==0 || count==2)) break;
                String text=d.getDimensionLabel()+"从 "+fmt(d.getBaseline())+" 分变为 "+fmt(d.getTarget())
                        +" 分，"+(d.getDiff().signum()==0?"不变":(d.getDiff().signum()>0?"增加 ":"减少 ")+fmt(d.getDiff().abs())+" 分")+"。";
                if (d.getNote()!=null && d.getNote().startsWith("主要来自")) text+=d.getNote()+"。";
                add(prefix+d.getDimension(),"风味计算 · "+d.getDimensionLabel(),text,null);
                count++;
            }
            if (!result.getSuggestions().isEmpty()) {
                Suggestion s=result.getSuggestions().get(0);
                add(prefix+"RULE","规则提示 · "+s.getRuleName(),s.getReason()+"。"+Objects.toString(s.getRisk(),""),null);
            }
        }
        if (method) {
            add(prefix+"BASIS","计算口径","按有风味属性的原料重量占比加权，再应用区域权重。数据覆盖 "
                    +fmt(result.getDataCompleteness())+"%。参考分衡量输入与规则覆盖，不能代表试产成功概率。",null);
        }
        if ((method || flavor) && (!target.metrics.provisionalFlavor.isEmpty() || !base.metrics.provisionalFlavor.isEmpty())) {
            add(prefix+"QUALITY","数据限制","包含预设风味值，方向需打样验证。",null);
        }
        next=t.iteration!=null ? "查看下一版配方，继续对比后续批次。"
                : t.trials!=null && !t.trials.isEmpty() ? "核对最新试产记录，决定采纳或继续改进。"
                : "固定样品总重与工艺，做一组对照试产，重点记录"+focus+"和批号。";
    }

    private void cost(String prefix,AnalysisTask t) {
        BatchMetrics m=t.getTargetSnapshot().metrics;
        if (m==null) { add(prefix+"COST","历史数据","旧版分析没有保存单价和成本，请重新分析。",null); return; }
        BigDecimal limit=t.getConstraints()==null?null:t.getConstraints().getCostLimit();
        String line=m.batchCost==null
                ? "单价覆盖 "+fmt(m.priceCoverage)+"%。缺少"+String.join("、",m.missingPrice)+"的单价，整批成本未知。"
                : "目标原料成本 "+fmt(m.batchCost)+" 元/批，每千克 "+fmt(m.costPerKg)+" 元。";
        if (limit!=null) line+="预算 "+fmt(limit)+" 元/批。"+(m.batchCost==null?"无法判断是否达标。":
                (m.batchCost.compareTo(limit)>0?"超预算。":"在预算内。"));
        else line+="未设置预算。";
        BatchMetrics old=t.getBaselineSnapshot().metrics;
        if (old!=null && old.batchCost!=null && m.batchCost!=null) {
            BigDecimal delta=m.batchCost.subtract(old.batchCost);
            line+="基准 "+fmt(old.batchCost)+" 元/批，"+(delta.signum()==0?"持平。":
                    (delta.signum()<0?"减少 ":"增加 ")+fmt(delta.abs())+" 元。");
        }
        add(prefix+"COST","原料成本核算",line,null);
    }

    private void nutrients(String prefix,RecipeSnapshot base,RecipeSnapshot target) {
        if (target.metrics==null || base.metrics==null) return;
        List<String> pairs=new ArrayList<>();
        for (int i=0;i<FoodCatalog.FIELDS.size();i++) {
            String key=FoodCatalog.FIELDS.get(i);
            String label=FoodCatalog.LABELS.get(i);
            if (!mentions(label)) continue;
            BigDecimal before=base.metrics.per100g.get(key),after=target.metrics.per100g.get(key);
            if (before!=null && after!=null) pairs.add(label+" "+fmt(before)+" → "+fmt(after)+" "+unit(key));
            else pairs.add(label+"资料不全");
        }
        String note=target.metrics.missingReference.isEmpty()?"":"。缺少映射 "+String.join("、",target.metrics.missingReference);
        add(prefix+"NUTRIENTS","每 100 克投料 · 任务创建时的原料参考值","基准 → 目标。"+String.join("，",pairs)
                +note+"。未计加工损耗，不能据此作营养声称。",null);
    }

    private boolean mentions(String label) {
        if (about("营养|所有|各项") || !about("热量|能量|糖|脂|钠|碳水|纤维|蛋白")) return true;
        switch (label) {
            case "能量": return about("热量|能量");
            case "总糖": return q.contains("糖");
            case "脂肪": return q.contains("脂");
            case "钠": return q.contains("钠");
            case "碳水化合物": return q.contains("碳水");
            case "膳食纤维": return q.contains("纤维");
            case "蛋白质": return q.contains("蛋白");
            default: return true;
        }
    }

    private void trial(String prefix,AnalysisTask t) {
        String stage=t.getFeedback()==null?"尚未试产":t.getFeedback().trialResultText();
        add(prefix+"TRIAL","试产记录","已登记 "+t.trials.size()+" 批。"+stage+"。"
                +(t.iteration==null?"尚未生成下一版。":"已另存为下一版。"),null);
    }

    private static String changes(RecipeSnapshot a,RecipeSnapshot b) {
        Map<String,BigDecimal> left=new LinkedHashMap<>(),right=new LinkedHashMap<>();
        a.getItems().forEach(i->left.put(i.getIngredientName(),i.getAmount()));
        b.getItems().forEach(i->right.put(i.getIngredientName(),i.getAmount()));
        Set<String> names=new LinkedHashSet<>(left.keySet());
        names.addAll(right.keySet());
        List<String> lines=new ArrayList<>();
        for (String name:names) {
            BigDecimal x=left.getOrDefault(name,BigDecimal.ZERO),y=right.getOrDefault(name,BigDecimal.ZERO);
            if (x.compareTo(y)!=0) lines.add(name+" "+fmt(x)+" → "+fmt(y)+" g");
        }
        if (lines.isEmpty()) return "各原料净重不变。";
        return lines.stream().limit(8).collect(Collectors.joining("，"))+(lines.size()>8?"等，详见快照。":"。");
    }

    private static String unit(String key) { return key.equals("kcal")?"kcal":key.endsWith("Mg")?"mg":"g"; }

    void workspace(Long userId) {
        Map<String,Object> stages=new IterationService().summary(userId);
        long recipes=Services.recipe().countByUser(userId);
        add("WORK","我的研发进度","有 "+recipes+" 份配方，完成 "+stages.get("completed")+" 次分析，"
                +stages.get("untried")+" 项待试产，"+stages.get("undecided")+" 项已试产待决策，"
                +stages.get("iterated")+" 项已转入下一版。按最新试产结果，"+stages.get("passed")
                +" 项通过，"+stages.get("needsWork")+" 项部分达成或未通过。",null);
        next=((Number)stages.get("undecided")).longValue()>0 ? "打开工作台的待办，先处理已有试产结果的任务。"
                : recipes==0?"从新建配方开始，可直接带入教程样例。":"打开工作台，查看最近一次分析的试产进度。";
    }

    void catalog(Integer selected) {
        if (selected!=null) {
            FoodCatalog.Food f=FoodCatalog.find(selected);
            if (f==null) throw BizException.notFound("食品参考不存在");
            food(f);
            return;
        }
        if (!about("USDA|FDC|通用参考|通用值")) {
            List<FoodReferences.Link> specs=new FoodReferences().suppliersFor(q);
            if (!specs.isEmpty()) {
                for (FoodReferences.Link spec:specs) {
                    add("M"+spec.ingredientId+"-"+spec.revision,spec.name+" · "+spec.food.source,
                            spec.food.name+"。规格书每 100 g 数值，"+values(spec.food)+"。",null);
                }
                next="到数据中心的原料匹配页核对当前规格、版本和适用批次。";
                return;
            }
            if (about("企业规格|供应商|规格书")) return;
        }
        FoodCatalog.all().stream().filter(f->(f.alias!=null && q.contains(f.alias)) || q.contains(String.valueOf(f.fdcId)))
                .sorted(Comparator.comparingInt(f->-(f.alias==null?0:f.alias.length()))).limit(3).forEach(this::food);
    }

    private String values(FoodCatalog.Food food) {
        List<String> values=new ArrayList<>();
        for (int i=0;i<FoodCatalog.FIELDS.size();i++) {
            String key=FoodCatalog.FIELDS.get(i);
            if (!mentions(FoodCatalog.LABELS.get(i))) continue;
            BigDecimal n=food.per100g.get(key);
            values.add(FoodCatalog.LABELS.get(i)+(n==null?"未收录":fmt(n)+" "+unit(key)));
        }
        return String.join("，",values);
    }

    private void food(FoodCatalog.Food food) {
        String name=(food.alias==null?"":food.alias+" / ")+food.name;
        add("F"+food.fdcId,name,"USDA SR Legacy。每 100 g 参考值，"+values(food)+"。",food.url);
        next="先核对英文品名、加工状态和规格，再与实际来料比较。";
    }

    void documents() {
        String key=TextUtil.truncate(q,160);
        for (EvidenceItem doc:Services.sourceDocument().search(key,3)) {
            String excerpt=TextUtil.defaultIfBlank(doc.getExcerpt(),doc.getSummary());
            if (TextUtil.isBlank(excerpt)) continue;
            add("D"+doc.getDocumentId(),"已审核资料 · "+doc.getTitle(),excerpt,doc.getUrl());
        }
    }

    boolean personal() { return about("工作台|进度|我的|多少.*(配方|分析|试产)|待办|统计|几[个次份批]|最近|还没|待试产|待决策"); }

    void help() {
        if (about("怎么用|教程|入门|如何.*配方|新建|开始|操作|使用步骤|你好|你能|你是")) {
            add("GUIDE","快速上手","新建配方，逐项填写原料重量和可选单价。保存后发起风味分析，修改目标投料，"
                    +"查看差异与成本，再记录试产批号和结果。通过后可采纳为下一版，其他结果可另存再改。",null);
            next="打开「使用教程」，可以一键带入柠檬饮示例。";
        }
        if (about("减糖|控糖|控脂|减脂|减钠|总糖|甜味|风味分|怎么算|成本|可信|依据|覆盖|置信")) {
            add("METHOD","计算口径","风味分是按有效投料重量占比加权的相对值。甜味分不能代表总糖含量。"
                    +"营养项按每 100 g 原始投料比较，缺值不估算。成本按投料净重乘原料单价求和，缺单价不判断预算。",null);
        }
        if (about("试产|下一版|采纳|批次")) {
            add("TRIAL","试产决策","在分析结果中记录批次、结果与观察。仅最近一批通过且满足成本和原料条件才可采纳，"
                    +"否则可另存为待改进配方。原始分析和历史批次保留。",null);
        }
        if (about("来源|采集|抓取|资料|证据|审核")) {
            add("REVIEW","资料审核","管理员从数据中心提交许可来源或选择食品编号，采集结果进入待审。"
                    +"资料审核通过才可检索。AI 仅从原文提取候选证据，修改风味属性还需要单独审核和应用。",null);
        }
    }

    private int relevance(String line) {
        int score=line.matches(".*[0-9].*")?1:0;
        for (String label:List.of("糖","钠","蛋白","纤维","热量","能量","碳水","脂肪","风味","来源","单位","用途","条件","含量")) {
            if (q.contains(label) && line.contains(label)) score+=2;
        }
        return -score;
    }

    boolean needsSpecialist() {
        return about("处方|治疗|药物|疗效|癌症|糖尿病|孕妇|婴幼儿|治病|用药|疾病|过敏.*能.*吃|安全吗|合规吗|允许上市|能否上市|保质期");
    }

    void extract(SourceDocument doc) {
        if (SourceDocument.ARCHIVED.equals(doc.getReviewStatus()) || SourceDocument.REJECTED.equals(doc.getReviewStatus())) {
            throw BizException.conflict("已归档或驳回的文档不能提取证据");
        }
        String[] lines=doc.getContentText().split("(?<=[。！？；])|[\\r\\n]+");
        Set<String> unique=new LinkedHashSet<>();
        List<String> candidates=new ArrayList<>();
        for (String line:lines) {
            line=line.trim();
            if (line.length()<6 || !unique.add(line)) continue;
            if (line.length()>330) {
                for (int i=0;i<line.length() && candidates.size()<200;i+=310) {
                    candidates.add(line.substring(i,Math.min(line.length(),i+310)));
                }
            } else candidates.add(line);
            if (candidates.size()>=200) break;
        }
        candidates.sort(Comparator.comparingInt(this::relevance));
        for (String line:candidates) {
            if (items.size()>=8 || length>=1350) break;
            add("D"+doc.getId()+"-"+(items.size()+1),"文档 #"+doc.getId()+" · 原文",line,doc.getUrl());
        }
        next="候选摘录只覆盖已提取的片段。请阅读完整原文，核对适用条件和限制。";
    }
}
