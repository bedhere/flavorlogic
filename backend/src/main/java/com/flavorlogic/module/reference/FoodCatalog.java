package com.flavorlogic.module.reference;

import com.flavorlogic.common.util.BizException;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Offline USDA SR Legacy lookup. All nutrient amounts are per 100 g, never sensory scores. */
public final class FoodCatalog {
    public static final String SOURCE = "USDA FoodData Central · SR Legacy 2018";
    public static final List<String> FIELDS = List.of("kcal","proteinG","fatG","carbsG","sugarsG","fiberG","sodiumMg");
    public static final List<String> LABELS = List.of("能量","蛋白质","脂肪","碳水化合物","总糖","膳食纤维","钠");
    private static final Map<Integer, Food> FOODS = load();
    private FoodCatalog() {}

    public static final class Food {
        public Integer fdcId;
        public String specification;
        public String issuedOn;
        public String name;
        public String alias;
        public String url;
        public String source;
        public Map<String, BigDecimal> per100g = new LinkedHashMap<>();
        private transient String index;
    }

    private static BufferedReader resource(String path) throws IOException {
        InputStream stream = FoodCatalog.class.getResourceAsStream("/food/" + path);
        if (stream == null) throw new IOException("Missing resource " + path);
        return new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
    }

    private static Map<Integer, Food> load() {
        Map<Integer,Food> result = new LinkedHashMap<>();
        try (BufferedReader rows = resource("sr-legacy.tsv"); BufferedReader aliases = resource("aliases.tsv")) {
            String line = rows.readLine();
            if (!("fdcId\tname\t" + String.join("\t",FIELDS)).equals(line)) throw new IOException("Catalog header");
            while ((line = rows.readLine()) != null) {
                String[] parts = line.split("\t",-1);
                Food food = new Food();
                food.fdcId = Integer.parseInt(parts[0]);
                food.name = parts[1];
                food.url = "https://fdc.nal.usda.gov/food-search/?query=" + food.fdcId;
                food.source = SOURCE;
                for (int i=0;i<FIELDS.size();i++) {
                    if (!"-".equals(parts[i+2])) food.per100g.put(FIELDS.get(i),new BigDecimal(parts[i+2]));
                }
                food.index = food.fdcId + " " + food.name.toLowerCase(Locale.ROOT);
                result.put(food.fdcId, food);
            }
            while ((line=aliases.readLine())!=null) {
                String[] parts=line.split("\t",2);
                Food food=result.get(Integer.parseInt(parts[0]));
                if (food==null || food.alias!=null) throw new IOException("Unknown/duplicate reference " + parts[0]);
                food.alias=parts[1];
                food.index+=" "+food.alias;
            }
            return Collections.unmodifiableMap(result);
        } catch (IOException ex) {
            throw new IllegalStateException("无法读取食品成分参考库",ex);
        }
    }

    public static Food find(int id) { return FOODS.get(id); }
    public static int size() { return FOODS.size(); }
    public static Collection<Food> all() { return FOODS.values(); }

    public static List<Food> search(String query, int limit) {
        if (query==null) query="";
        String value=query.trim().toLowerCase(Locale.ROOT);
        if (value.length()>100) throw BizException.badRequest("查询词最多 100 个字");
        String[] terms=value.split("\\s+");
        List<Food> result=new ArrayList<>();
        for (Food food:FOODS.values()) {
            if (value.isEmpty() && food.alias==null) continue;
            boolean matches=true;
            for (String term:terms) if (!food.index.contains(term)) { matches=false; break; }
            if (matches) result.add(food);
        }
        result.sort(Comparator.comparingInt(f -> String.valueOf(f.fdcId).equals(value) || value.equals(f.alias)
                ? 0 : f.alias != null ? 1 : 2));
        return result.subList(0, Math.min(limit, result.size()));
    }
}
