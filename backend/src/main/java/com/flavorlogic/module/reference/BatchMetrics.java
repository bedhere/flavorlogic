package com.flavorlogic.module.reference;

import com.flavorlogic.module.recipe.model.RecipeSnapshot.SnapshotItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Raw ingredient basis. A partial sum must not masquerade as a batch total. */
public final class BatchMetrics {
    public BigDecimal batchCost;
    public BigDecimal costPerKg;
    public BigDecimal knownCost;
    public BigDecimal priceCoverage;
    public Map<String,BigDecimal> per100g=new LinkedHashMap<>();
    public Map<String,BigDecimal> coverage=new LinkedHashMap<>();
    public List<String> missingPrice=new ArrayList<>();
    public List<String> missingReference=new ArrayList<>();
    public List<String> provisionalFlavor=new ArrayList<>();

    public static BatchMetrics of(List<SnapshotItem> items) {
        BatchMetrics result=new BatchMetrics();
        BigDecimal grams=BigDecimal.ZERO, quoted=BigDecimal.ZERO, cost=BigDecimal.ZERO;
        for (SnapshotItem item:items) {
            grams=grams.add(item.getAmount());
            if (item.getCostPerUnit()!=null) {
                quoted=quoted.add(item.getAmount());
                cost=cost.add(item.getCostPerUnit().multiply(item.getAmount()));
            } else {
                result.missingPrice.add(item.getIngredientName());
            }
            if (item.reference==null) result.missingReference.add(item.getIngredientName());
            String source=item.getDataSource();
            if (source==null || source.isBlank() || source.contains("演示") || source.contains("假设")
                    || source.contains("示例")) result.provisionalFlavor.add(item.getIngredientName());
        }
        if (grams.signum()<=0) return result;
        result.knownCost=cost.setScale(4,RoundingMode.HALF_UP);
        result.priceCoverage=percent(quoted,grams);
        if (result.missingPrice.isEmpty()) {
            result.batchCost=cost.setScale(4,RoundingMode.HALF_UP);
            result.costPerKg=cost.movePointRight(3).divide(grams,4,RoundingMode.HALF_UP);
        }
        for (String key:FoodCatalog.FIELDS) {
            BigDecimal covered=BigDecimal.ZERO, sum=BigDecimal.ZERO;
            for (SnapshotItem item:items) {
                BigDecimal value=item.reference==null ? null : item.reference.per100g.get(key);
                if (value!=null) {
                    covered=covered.add(item.getAmount());
                    sum=sum.add(value.multiply(item.getAmount()));
                }
            }
            result.coverage.put(key,percent(covered,grams));
            if (covered.compareTo(grams)==0) result.per100g.put(key,sum.divide(grams,4,RoundingMode.HALF_UP));
        }
        return result;
    }

    private static BigDecimal percent(BigDecimal part,BigDecimal total) {
        return part.movePointRight(2).divide(total,2,RoundingMode.DOWN);
    }
}
