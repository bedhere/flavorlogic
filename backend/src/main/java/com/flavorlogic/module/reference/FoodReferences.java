package com.flavorlogic.module.reference;

import com.flavorlogic.common.persistence.JdbcHelper;
import com.flavorlogic.common.service.BaseService;
import com.flavorlogic.common.util.BizException;
import com.flavorlogic.common.util.JsonUtil;
import com.flavorlogic.common.util.ValidationUtil;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Current enterprise material references plus an append-only history. */
public final class FoodReferences extends BaseService {
    public static class Link {
        public Long ingredientId;
        public String name;
        public Integer fdcId;
        public String note;
        public Long reviewerId;
        public Long revision;
        public String type;
        public String updatedAt;
        public FoodCatalog.Food food;
    }

    /** Only the fields below can change a mapping. Source and reviewer are assigned server-side. */
    public static class Change {
        public Long ingredientId, revision;
        public Integer fdcId;
        public String note, type, product, specification, issuedOn;
        public Map<String,BigDecimal> per100g;
    }

    private static final String COLUMNS="SELECT i.id,i.name,h.id AS revision,h.source_type,h.fdc_id,h.spec_json,"
            +"h.mapping_note,h.reviewer_id,h.created_at FROM ingredient i ";

    private static Link row(ResultSet rs) throws SQLException {
        Link link=new Link();
        link.ingredientId=rs.getLong("id");
        link.name=rs.getString("name");
        link.revision=rs.getLong("revision");
        link.type=Objects.toString(rs.getString("source_type"),"NONE");
        link.fdcId=JdbcHelper.getInteger(rs,"fdc_id");
        String json=rs.getString("spec_json");
        link.food=json!=null?JsonUtil.gson().fromJson(json,FoodCatalog.Food.class)
                :link.fdcId!=null?FoodCatalog.find(link.fdcId):null;
        link.note=rs.getString("mapping_note");
        link.reviewerId=JdbcHelper.getLong(rs,"reviewer_id");
        link.updatedAt=rs.getString("created_at");
        return link;
    }

    public static List<Link> links(Connection conn, Collection<Long> ids) {
        if (ids!=null && ids.isEmpty()) return Collections.emptyList();
        String where=ids==null ? "" : " AND i.id IN ("+String.join(",", Collections.nCopies(ids.size(),"?"))+")";
        return JdbcHelper.queryList(conn,COLUMNS+"LEFT JOIN material_reference_event h ON h.id=("
                +"SELECT MAX(e.id) FROM material_reference_event e WHERE e.ingredient_id=i.id) "
                +"WHERE i.status=1"+where+" ORDER BY i.id",FoodReferences::row,ids==null?new Object[0]:ids.toArray());
    }

    /** Only current, enabled material specifications can be cited in a new question. */
    public List<Link> suppliersFor(String question) {
        return read(conn->JdbcHelper.queryList(conn,COLUMNS+"JOIN material_reference_event h ON h.id=("
                +"SELECT MAX(e.id) FROM material_reference_event e WHERE e.ingredient_id=i.id) "
                +"WHERE i.status=1 AND h.source_type='SUPPLIER' AND LOCATE(i.name,?)>0 "
                +"AND (CHAR_LENGTH(i.name)>1 OR LEFT(?,CHAR_LENGTH(i.name))=i.name) "
                +"ORDER BY CHAR_LENGTH(i.name) DESC,i.id LIMIT 3",FoodReferences::row,question,question));
    }

    public List<Link> history(long id) {
        return read(conn->JdbcHelper.queryList(conn,COLUMNS+"JOIN material_reference_event h ON h.ingredient_id=i.id "
                +"WHERE i.id=? ORDER BY h.id DESC LIMIT 50",FoodReferences::row,id));
    }

    public Object view(String q, boolean includeLinks) {
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("source",FoodCatalog.SOURCE);
        result.put("total",FoodCatalog.size());
        result.put("fields",FoodCatalog.FIELDS);
        result.put("labels",FoodCatalog.LABELS);
        result.put("foods",FoodCatalog.search(q,50));
        if (includeLinks) result.put("links",read(conn->links(conn,null)));
        return result;
    }

    static FoodCatalog.Food supplier(Change change) {
        FoodCatalog.Food item=new FoodCatalog.Food();
        item.name=ValidationUtil.requireText(change.product,"供应商与原料规格名称",120);
        item.specification=ValidationUtil.requireText(change.specification,"规格书编号与版本",100);
        item.issuedOn=ValidationUtil.requireText(change.issuedOn,"规格日期",10);
        try {
            LocalDate date=LocalDate.parse(item.issuedOn);
            if (date.isAfter(LocalDate.now()) || date.getYear()<1) throw BizException.badRequest("请核对规格日期");
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("请填写有效的规格日期");
        }
        item.source="企业规格 · "+item.specification+" · "+item.issuedOn;
        if (change.per100g==null || !FoodCatalog.FIELDS.containsAll(change.per100g.keySet())) {
            throw BizException.badRequest("请核对营养指标字段");
        }
        for (String field:FoodCatalog.FIELDS) {
            BigDecimal value=change.per100g.get(field);
            if (value==null) continue;
            int max="sodiumMg".equals(field)?100000:"kcal".equals(field)?1000:100;
            if (value.signum()<0 || value.precision()>12 || value.scale()>5 || value.scale() < -6
                    || value.compareTo(BigDecimal.valueOf(max))>0) {
                int index=FoodCatalog.FIELDS.indexOf(field);
                throw BizException.badRequest(FoodCatalog.LABELS.get(index)+"超出每 100 g 的有效范围，请确认单位和精度");
            }
            item.per100g.put(field,value);
        }
        if (item.per100g.isEmpty()) throw BizException.badRequest("请至少填写一项每 100 g 营养数据");
        BigDecimal carbs=item.per100g.get("carbsG");
        if (carbs!=null && item.per100g.getOrDefault("sugarsG",BigDecimal.ZERO).compareTo(carbs)>0) {
            throw BizException.badRequest("总糖超过总碳水化合物，请核对原始规格");
        }
        return item;
    }

    public Link update(long operatorId, Change change) {
        if (change==null || change.ingredientId==null || change.revision==null) {
            throw BizException.badRequest("请加载原料的当前版本后再提交");
        }
        String type=ValidationUtil.requireOneOf(change.type,"资料来源","USDA","SUPPLIER","NONE");
        if ("USDA".equals(type) ? (change.fdcId==null || FoodCatalog.find(change.fdcId)==null) : change.fdcId!=null) {
            throw BizException.badRequest("食品参考编号与来源类型不匹配");
        }
        String note=ValidationUtil.requireText(change.note,"原料规格与匹配依据",250);
        String spec="SUPPLIER".equals(type)?JsonUtil.toJson(supplier(change)):null;
        return write(conn->{
            Long id=JdbcHelper.queryOne(conn,"SELECT id FROM ingredient WHERE id=? AND status=1 FOR UPDATE",
                    r->r.getLong(1),change.ingredientId);
            if (id==null) throw BizException.notFound("找不到启用的食材");
            Long version=JdbcHelper.queryOne(conn,"SELECT id FROM material_reference_event WHERE ingredient_id=? "
                    +"ORDER BY id DESC LIMIT 1 FOR UPDATE",r->r.getLong(1),id);
            if (!change.revision.equals(version==null?Long.valueOf(0):version)) {
                throw BizException.conflict("原料匹配已变更，请刷新后核对最新规格");
            }
            JdbcHelper.update(conn,"INSERT INTO material_reference_event(ingredient_id,source_type,fdc_id,spec_json,"
                    +"mapping_note,reviewer_id) VALUES (?,?,?,?,?,?)",id,type,change.fdcId,spec,note,operatorId);
            // Keep the simple FDC lookup usable for installations upgrading from 003.
            JdbcHelper.update(conn, "INSERT INTO food_reference_link(ingredient_id,fdc_id,mapping_note,reviewer_id) "
                    +"VALUES (?,?,?,?) ON DUPLICATE KEY UPDATE fdc_id=?,mapping_note=?,reviewer_id=?",
                    id,change.fdcId,note,operatorId,change.fdcId,note,operatorId);
            return links(conn,List.of(id)).get(0);
        });
    }
}
