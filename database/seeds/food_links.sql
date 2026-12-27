-- USDA SR Legacy 2018 (CC0)，按原料名称关联通用食品参考，保留原始英文名供复核。
-- 只匹配现有示例与水基准。已有人工映射或解除关联记录不会被重置。
SET NAMES utf8mb4;
INSERT IGNORE INTO ingredient (name,category,default_unit,description,data_source)
VALUES ('饮用水','基底','g','计算稀释比例时作为八维零点','模型假设：饮用水为中性基底');
INSERT IGNORE INTO food_reference_link (ingredient_id,fdc_id,mapping_note)
SELECT id, CASE name
    WHEN '柠檬汁' THEN 167747
    WHEN '谷朊粉' THEN 168147
    WHEN '白砂糖' THEN 169655
    WHEN '玉米淀粉' THEN 169698
    WHEN '生姜粉' THEN 170926
    WHEN '辣椒粉' THEN 170932
    WHEN '白胡椒' THEN 170933
    WHEN '鸡胸肉' THEN 171077
    WHEN '乳清粉' THEN 171283
    WHEN '大蒜粉' THEN 171325
    WHEN '洋葱粉' THEN 171327
    WHEN '白醋' THEN 172237
    WHEN '菜籽油' THEN 172336
    WHEN '食盐' THEN 173468
    WHEN '苹果醋' THEN 173469
    WHEN '鸡油' THEN 173564
    WHEN '饮用水' THEN 174158
    WHEN '大豆分离蛋白' THEN 174276
    WHEN '酱油' THEN 174277
END, '通用食品参考，品种、产地和加工工艺需按实际来料复核'
FROM ingredient WHERE name IN ('柠檬汁','谷朊粉','白砂糖','玉米淀粉','生姜粉','辣椒粉','白胡椒','鸡胸肉','乳清粉','大蒜粉','洋葱粉','白醋','菜籽油','食盐','苹果醋','鸡油','饮用水','大豆分离蛋白','酱油')
AND (data_source LIKE '%演示%' OR data_source='模型假设：饮用水为中性基底');
