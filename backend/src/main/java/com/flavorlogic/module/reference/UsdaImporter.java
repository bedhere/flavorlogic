package com.flavorlogic.module.reference;

import com.flavorlogic.common.util.BizException;
import com.flavorlogic.common.util.TextUtil;
import com.flavorlogic.module.knowledge.model.SourceDocument;
import com.google.gson.*;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A constrained connector for a single catalog ID; the API key stays out of URLs, errors and stored text. */
public final class UsdaImporter {
    public static final String ORIGIN="https://api.nal.usda.gov/";
    private static final String PREFIX=ORIGIN+"fdc/v1/food/";
    private static final List<Integer> IDS=List.of(1008,1003,1004,1005,2000,1079,1093);
    private UsdaImporter() {}

    public static int validate(String url) {
        if (url==null || !url.startsWith(PREFIX) || !url.substring(PREFIX.length()).matches("[0-9]{6}")) {
            throw BizException.badRequest("请选择参考库中的 USDA 食品编号");
        }
        int id=Integer.parseInt(url.substring(PREFIX.length()));
        if (FoodCatalog.find(id)==null) throw BizException.badRequest("该编号不在 SR Legacy 参考库内");
        return id;
    }

    public static SourceDocument fetch(String url) throws IOException {
        int id=validate(url);
        HttpURLConnection conn=(HttpURLConnection)new URL(PREFIX+id).openConnection(Proxy.NO_PROXY);
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(18000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept","application/json");
        conn.setRequestProperty("X-Api-Key",TextUtil.defaultIfBlank(System.getenv("FLAVORLOGIC_USDA_KEY"),"DEMO_KEY"));
        try {
            int code=conn.getResponseCode();
            if (code==429) throw new IOException("USDA 请求额度已用完，请稍后重试或配置独立 API 密钥");
            if (code!=200 || !Objects.toString(conn.getContentType(),"").toLowerCase(Locale.ROOT).contains("json")) {
                throw new IOException("USDA 接口响应异常，HTTP "+code);
            }
            try (InputStream in=conn.getInputStream()) {
                byte[] data=in.readNBytes(1_048_577);
                if (data.length>1_048_576) throw new IOException("USDA 响应过大");
                return parse(id,JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject());
            }
        } catch (RuntimeException ex) {
            throw new IOException("USDA 数据字段校验失败，暂未写入");
        } finally { conn.disconnect(); }
    }

    static SourceDocument parse(int id,JsonObject body) throws IOException {
        FoodCatalog.Food food=FoodCatalog.find(id);
        if (food==null || body.get("fdcId").getAsInt()!=id || !"SR Legacy".equals(body.get("dataType").getAsString())) {
            throw new IOException("食品编号或数据集与请求不一致");
        }
        Map<Integer,BigDecimal> values=new HashMap<>();
        for (JsonElement el:body.getAsJsonArray("foodNutrients")) {
            JsonObject row=el.getAsJsonObject();
            if (!row.has("nutrient") || !row.has("amount")) continue;
            JsonObject n=row.getAsJsonObject("nutrient");
            int key=n.get("id").getAsInt();
            if (!IDS.contains(key)) continue;
            String unit=key==1093?"mg":key==1008?"kcal":"g";
            BigDecimal v=row.get("amount").getAsBigDecimal();
            if (!unit.equalsIgnoreCase(n.get("unitName").getAsString()) || v.signum()<0
                    || v.precision()>16 || Math.abs((long)v.scale())>10 || values.put(key,v)!=null) {
                throw new IOException("存在异常单位、数值或重复字段，请人工核查");
            }
        }
        if (values.isEmpty()) throw new IOException("没有可提取的成分记录");
        String label=(food.alias==null?"":food.alias+" · ")+body.get("description").getAsString();
        List<String> differences=new ArrayList<>();
        StringBuilder text=new StringBuilder("USDA FoodData Central，SR Legacy，FDC "+id+"，"+label+"。\n");
        for (int i=0;i<IDS.size();i++) {
            int key=IDS.get(i);
            BigDecimal value=values.get(key);
            BigDecimal local=food.per100g.get(FoodCatalog.FIELDS.get(i));
            if ((value==null)!=(local==null) || (value!=null && value.compareTo(local)!=0)) {
                differences.add(FoodCatalog.LABELS.get(i));
            }
            if (value==null) continue;
            String unit=key==1093?"mg":key==1008?"kcal":"g";
            text.append(food.alias==null?"该食品":food.alias).append("每 100 g 含")
                    .append(FoodCatalog.LABELS.get(i)).append(" ").append(value.stripTrailingZeros().toPlainString())
                    .append(" ").append(unit).append("。\n");
        }
        SourceDocument doc=new SourceDocument();
        doc.setTitle(TextUtil.truncate(label+" · FDC "+id,295));
        doc.setUrl(food.url);
        doc.setContentText(text.toString().trim());
        doc.setSummary("已从 USDA 获取 "+values.size()+" 项成分。"+(differences.isEmpty()
                ?"已取字段与离线数据一致。":"与离线数据有差异，请复核 "+String.join("、",differences)+"。")
                +"按每 100 g 计，仅供原料比较。");
        return doc;
    }
}
