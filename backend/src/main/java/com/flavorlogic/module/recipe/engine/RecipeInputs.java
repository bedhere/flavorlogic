package com.flavorlogic.module.recipe.engine;

import com.flavorlogic.common.util.BizException;
import com.flavorlogic.common.util.TextUtil;
import com.flavorlogic.common.util.ValidationUtil;
import com.flavorlogic.module.ingredient.model.Ingredient;
import com.flavorlogic.module.recipe.model.RecipeItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** All calculation and persistence use grams and yuan per gram. Never assume a density. */
public final class RecipeInputs {
    private RecipeInputs() {}

    public static void normalize(List<RecipeItem> items, Collection<Ingredient> enabled) {
        if (items==null || items.isEmpty() || items.size()>50) {
            throw BizException.badRequest("每份配方需包含 1 到 50 项配料");
        }
        Map<Long,Ingredient> byId=new HashMap<>();
        Map<String,Ingredient> byName=new HashMap<>();
        for (Ingredient i:enabled) {
            byId.put(i.getId(),i);
            byName.put(i.getName(),i);
        }
        Set<String> seen=new HashSet<>();
        int order=0;
        for (RecipeItem item:items) {
            if (item==null) throw BizException.badRequest("配料行不能为空");
            String name=ValidationUtil.requireText(item.getIngredientName(),"食材名称",100);
            Ingredient match = item.getIngredientId()==null ? byName.get(name) : byId.get(item.getIngredientId());
            if (item.getIngredientId()!=null && (match==null || !name.equals(match.getName()))) {
                throw BizException.badRequest("「"+name+"」的编号不匹配或食材已停用，请重新选择");
            }
            if (!seen.add(name.toLowerCase(Locale.ROOT))) throw BizException.badRequest("请合并重复食材「"+name+"」");
            item.setIngredientName(name);
            item.setIngredientId(match==null?null:match.getId());
            item.setSortNo(order++);
            normalizeMass(item);
        }
    }

    public static void normalizeMass(RecipeItem item) {
        String unit=TextUtil.defaultIfBlank(item.getUnit(),"g").trim().toLowerCase(Locale.ROOT);
        String label="「"+item.getIngredientName()+"」";
        BigDecimal amount=item.getAmount();
        if (amount==null || amount.signum()<=0 || amount.precision()>18 || Math.abs((long)amount.scale())>12) {
            throw BizException.badRequest(label+"请填写有效的正数用量");
        }
        int shift;
        switch (unit) {
            case "g": case "克": shift=0; break;
            case "kg": case "千克": case "公斤": shift=3; break;
            case "mg": case "毫克": shift=-3; break;
            default: throw BizException.badRequest(label+"需要实际重量。请称重后用 g、kg 或 mg 填写，不能直接用 "+TextUtil.truncate(unit,12)+" 加权");
        }
        BigDecimal grams=amount.scaleByPowerOfTen(shift).stripTrailingZeros();
        if (grams.scale()>3 || grams.compareTo(new BigDecimal("999999.999"))>0) {
            throw BizException.badRequest(label+"折算后须为 0.001–999999.999 克，最多三位小数");
        }
        BigDecimal price=item.getCostPerUnit();
        if (price!=null) {
            if (price.signum()<0 || price.precision()>20 || Math.abs((long)price.scale())>14) {
                throw BizException.badRequest(label+"原料单价无效");
            }
            price=price.scaleByPowerOfTen(-shift).stripTrailingZeros();
            if (price.scale()>8 || price.compareTo(new BigDecimal("10000000"))>0) {
                throw BizException.badRequest(label+"单价超出范围，请检查单位与小数位");
            }
            item.setCostPerUnit(price.setScale(Math.max(0,price.scale()),RoundingMode.UNNECESSARY));
        }
        item.setUnit("g");
        item.setAmount(grams.setScale(Math.max(0,grams.scale()),RoundingMode.UNNECESSARY));
    }

    public static List<String> exclusions(List<String> input) {
        if (input==null) return Collections.emptyList();
        if (input.size()>30) throw BizException.badRequest("禁用原料最多 30 项");
        Set<String> result=new LinkedHashSet<>();
        for (String s:input) if (!TextUtil.isBlank(s)) result.add(ValidationUtil.requireText(s,"禁用原料",50));
        return new ArrayList<>(result);
    }

    public static void checkExclusions(String name,List<String> excluded) {
        if (name==null || excluded==null) return;
        for (String key:excluded) {
            if (name.toLowerCase(Locale.ROOT).contains(key.toLowerCase(Locale.ROOT))) {
                throw BizException.badRequest("目标方案的「"+name+"」命中禁用词「"+key+"」，请先替换或移除，再提交分析");
            }
        }
    }
}
