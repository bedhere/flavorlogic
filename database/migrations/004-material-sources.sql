-- 请在 003、食品关联种子之后执行。事件只追加，原料编号和最新事件共同确定当前来源。
SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS material_reference_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ingredient_id BIGINT UNSIGNED NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    fdc_id INT UNSIGNED NULL,
    spec_json JSON NULL COMMENT '供应商规格，数值均按每100克',
    mapping_note VARCHAR(250) NOT NULL,
    reviewer_id BIGINT UNSIGNED NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_material_event (ingredient_id,id),
    FOREIGN KEY (ingredient_id) REFERENCES ingredient(id) ON DELETE RESTRICT,
    FOREIGN KEY (reviewer_id) REFERENCES sys_user(id) ON DELETE SET NULL,
    CHECK ((source_type='SUPPLIER' AND spec_json IS NOT NULL AND fdc_id IS NULL)
        OR (source_type='USDA' AND fdc_id IS NOT NULL AND spec_json IS NULL)
        OR (source_type='NONE' AND fdc_id IS NULL AND spec_json IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO material_reference_event (ingredient_id,source_type,fdc_id,mapping_note,reviewer_id,created_at)
SELECT l.ingredient_id, IF(l.fdc_id IS NULL,'NONE','USDA'), l.fdc_id, l.mapping_note,l.reviewer_id,l.updated_at
FROM food_reference_link l
WHERE NOT EXISTS (SELECT 1 FROM material_reference_event a WHERE a.ingredient_id=l.ingredient_id);
