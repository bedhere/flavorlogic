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
import com.flavorlogic.module.recipe.model.Recipe;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    void ingredients() {
        Services.ingredient().listEnabledIngredients().stream()
            .filter(i -> q.contains(i.getName())).limit(3).forEach(i -> {
                String profile = "甜 "+fmt(i.getSweet())+"、咸 "+fmt(i.getSalty())+"、酸 "+fmt(i.getSour())+
                    "、苦 "+fmt(i.getBitter())+"、鲜 "+fmt(i.getUmami())+"、辣 "+fmt(i.getSpicy())+
                    "、麻 "+fmt(i.getNumbing())+"、脂香 "+fmt(i.getFatAroma());
                add("I"+i.getId(),i.getName()+" · "+i.getCategory(),
                    i.getName()+"："+Objects.toString(i.getDescription(),"")+"。库内风味相对分为"+profile+
                    "。数据来源："+Objects.toString(i.getDataSource(),"未注明")+"。",null);
            });
        if (!items.isEmpty()) next="用相同批量做对照试样，核对实际风味。相对分不能换算为营养含量。";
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

    /** Never send a user's recipe contents, name or price to the model. */
    boolean recipe(long uid, String previous) {
        Recipe found=Services.recipe().mentioned(uid,q);
        if (found==null && previous!=null && about("那|它|这个|这份|成本|多少钱|含量|用量|再减|还要|比例|配料呢|怎么调整"))
            found=Services.recipe().mentioned(uid,previous);
        if (found==null) {
            if (!about("哪些配方|配方.*(列表|有哪些|有哪几|清单)|我的配方[？?]?$|列出.*配方|最近.*配方")) return false;
            List<Recipe> rows=Services.recipe().recent(uid,8);
            String names=rows.stream().limit(8).map(Recipe::getName).collect(Collectors.joining("、"));
            add("LIST","我的配方库",rows.isEmpty()?"还没有配方。可在新建配方页带入教程样例。":"最近更新的配方有："+names+"。",null);
            next="输入完整配方名，可查投料、成本或试算减糖比例。";
            return true;
        }
        Recipe full=Services.recipe().detail(uid,found.getId());
        RecipeSnapshot snap=Services.recipe().buildSnapshot(full);
        String key="R"+found.getId(), title=found.getName()+" · V"+found.getVersionNo();
        String prefix=found.getName()+"，每批 "+fmt(snap.getTotalAmount())+" g。";
        next="在配方库打开该配方，发起分析后再改目标用量，保留原始配方。";
        if (about("成本|单价|价格|多少钱|预算|花费|费用")) {
            BatchMetrics b=snap.metrics;
            add(key,title,prefix+(b.batchCost==null?"缺少单价："+String.join("、",b.missingPrice)+"，暂不能算完整成本。":
                "原料成本 "+fmt(b.batchCost)+" 元，折合 "+fmt(b.costPerKg)+" 元/kg，不含加工和包装。"),null);
        } else if (about("减脂|控脂|低脂|调整辣度|降辣|减辣|生成.*方案|生成.*配方|改良|优化配方") && !about("减糖|控糖|降糖")) {
            if (about("排除|过敏|不要|不能用|不含|禁用|避免|无糖|无盐|%|％")) {
                add(key,title,"这次调整包含额外限制。请打开配方生成，手动核对排除原料和目标比例，再检查每项候选用量。",null);
                next="基准配方："+found.getName()+"。";
                return true;
            }
            String goal=about("减脂|控脂|低脂")?"REDUCE_FAT":about("辣")?"ADJUST_STIMULATION":"GENERAL";
            var candidate=Services.recipeCompose().compose(uid,found.getId(),goal,null,List.of());
            String changes=candidate.getItems().stream()
                    .filter(i -> Boolean.TRUE.equals(i.getAdded()) || Boolean.TRUE.equals(i.getChanged()))
                    .map(i -> i.getIngredientName()+"调至 "+fmt(i.getAmount())+" "+i.getUnit()).collect(Collectors.joining("，"));
            add(key,title,prefix+(changes.isEmpty()?"当前规则没有给出可执行的调整。":"配方引擎建议小试："+changes+"。")+
                    String.join("。",candidate.getWarnings()),null);
            next="候选方案未保存。请到配方生成页核对完整投料，比较调整前后的目标指标并试产。";
        } else if (about("营养|热量|总糖|蛋白质|脂肪|碳水|含糖量|含钠")) {
            List<String> lines=new ArrayList<>();
            for (int i=0;i<FoodCatalog.FIELDS.size();i++) {
                String label=FoodCatalog.LABELS.get(i), field=FoodCatalog.FIELDS.get(i);
                if (!mentions(label)) continue;
                BigDecimal value=snap.metrics.per100g.get(field);
                lines.add(label+(value==null?"数据不全，覆盖 "+fmt(snap.metrics.coverage.get(field))+"%":fmt(value)+" "+unit(field)));
            }
            add(key,title,prefix+"按每 100 g 投料估算："+String.join("，",lines)+"。",null);
        } else if (about("减糖|少糖|降糖|控糖|少放糖|糖.*(减|降|少)|减少.*糖")) {
            BigDecimal sugar=mass(snap,"白砂糖"),water=mass(snap,"饮用水");
            Matcher requested=Pattern.compile("([0-9]+(?:[.][0-9]+)?)\\s*[%％]").matcher(q);
            boolean specified=requested.find();
            BigDecimal pct=specified?new BigDecimal(requested.group(1)):new BigDecimal("10");
            if (sugar.signum()==0 || water.signum()==0 || pct.signum()<=0 || pct.compareTo(new BigDecimal("100"))>0
                    || about("减到|降到|减至|降至|减少?\\s*[0-9.]+\\s*(克|g)")) {
                add(key,title,prefix+"等重补水试算要求含白砂糖和饮用水，请指定白砂糖用量减少的百分比（大于 0，最多 100%）。",null);
            } else {
                BigDecimal cut=sugar.multiply(pct).movePointLeft(2);
                add(key,title,prefix+(specified?"按要求":"先以小试为例")+"减少白砂糖 "+fmt(pct)+"%：白砂糖从 "+fmt(sugar)+" g 调到 "+
                    fmt(sugar.subtract(cut))+" g，饮用水从 "+fmt(water)+" g 调到 "+fmt(water.add(cut))+" g。其他用量不变。"
                    +"这是投料试算，不代表总糖或甜味按相同比例下降。",null);
                next="用原配方做对照，同温盲评甜度、酸感和厚度。试算未修改配方。";
            }
        } else {
            String amounts=snap.getItems().stream().map(i->i.getIngredientName()+" "+fmt(i.getAmount())+" g").collect(Collectors.joining("、"));
            add(key,title,prefix+amounts+"。",null);
        }
        return true;
    }

    private static BigDecimal mass(RecipeSnapshot snap,String name) {
        return snap.getItems().stream().filter(i->name.equals(i.getIngredientName()))
            .map(RecipeSnapshot.SnapshotItem::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
    }

    void help() {
        if (about("八维|8维|风味维度|风味.*哪些")) {
            add("METHOD","八维风味","八维包括甜、咸、酸、苦、鲜、辣、麻和脂香。系统按有属性的原料重量占比加权，区域偏好会影响结果。分值用于对照配方，不等于营养含量。",null);
            next="打开风味分析，只改一种原料，查看变化最大的维度。";
        } else if (about("减糖|少糖|低糖|控糖|降糖|代糖|太甜|酸甜|太酸|甜味|sugar")) {
            add("METHOD","甜酸平衡小试","饮料减糖时先固定果汁量，用等重水补足减少的白砂糖。与原样同温盲评，记录酸感、甜度和厚度。若酸感突出，下一轮单独微调酸源；若口感变薄，另做一组调整固形物。甜味分与总糖分开看。",null);
            next="输入配方全名和比例，例如“经典柠檬饮减糖 30% 怎么调？”。";
        } else if (about("减盐|低盐|太咸|减钠|低钠|提鲜|增鲜|鲜味")) {
            add("METHOD","咸鲜平衡","先把食盐、酱油和复合调味料分开核对。做一组只减食盐的对照，再试一组增加香菇粉的样品，比较咸味、鲜味和余味。减盐量不能直接当成减钠量。",null);
            next="到数据中心核对各原料的钠数据，缺值时先补规格。";
        } else if (about("控脂|减脂|低脂|脂香|太辣|降辣|麻味|苦味|辣味|口感|风味补偿")) {
            add("METHOD","风味调整","先保留原样做对照。油脂变化会同时影响厚度和香气释放；辣椒与花椒分别影响辣感与麻感。每轮只调整一个来源，固定批量和工艺，分别记录入口强度与后味。",null);
            next="选择基准配方，在风味分析中对比两个方案。";
        } else if (about("成本|单价|价格|多少钱|预算")) {
            add("METHOD","成本核算","每项用量乘对应单位的原料价格后求和。缺少单价时只显示已知成本，不能判断是否超预算。",null);
            next="输入配方全名加“成本多少”，或在右侧选择一份报告。";
        } else if (about("试产|下一版|采纳|批次|打样")) {
            add("TRIAL","试产决策","打开分析结果，记录批号、试产结果和观察。最近一批通过且满足成本和原料条件才可采纳为下一版，否则可另存为待改进配方。历史批次保留。",null);
            next="先固定配方总重和工艺，准备原样与调整样。";
        } else if (about("来源|采集|抓取|资料|证据|审核")) {
            add("REVIEW","资料审核","管理员从数据中心提交许可来源或选择食品编号，采集结果进入待审。通过审核才可检索，风味属性还需要单独审核和应用。",null);
            next="在数据中心检查资料来源和审核状态。";
        } else if (about("生成配方|配方生成|生成.*配方|设计.*配方|推荐.*配方|做.*配方")) {
            add("GUIDE","配方生成","在配方生成页选基准配方和研发目标，填写需要排除的原料和区域偏好，再生成候选方案。检查用量后导入风味分析，系统不会直接覆盖原配方。",null);
            next="如果还没有基准配方，先从教程导入柠檬饮样例。";
        } else if (about("风味分|可信|依据|覆盖|置信|风味分析|参考分|分析报告|分析结果")) {
            add("METHOD","风味分析","将基准配方导入目标方案，调整投料后提交。系统对比八维风味，按偏差与规则给出建议。参考分反映输入和规则覆盖，不能当作试产成功概率。",null);
            next="从右侧选择报告，追问具体维度的变化、成本和试产。";
        } else if (about("怎么用|如何使用|教程|入门|如何.*配方|新建|开始|操作|使用步骤|你好|你能|你是|食之有理|有什么功能|研发助手|flavorlogic")) {
            add("GUIDE","快速上手","我是食之有理食品研发助手，可以查配方投料、核算成本、试算减糖和解读风味报告。新建配方时录入原料重量与单价，保存后发起分析、修改目标用量，再记录试产结果。",null);
            next="问“我的配方有哪些？”或选择右侧的分析报告。";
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
