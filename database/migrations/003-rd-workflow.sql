-- 连接到业务库执行。仅扩展单价精度，不改写历史 JSON。
SET NAMES utf8mb4;

ALTER TABLE recipe_item MODIFY cost_per_unit DECIMAL(18,8) NULL COMMENT '每用量单位成本，新建配方统一存人民币元/g';

CREATE TABLE IF NOT EXISTS food_reference_link (
    ingredient_id BIGINT UNSIGNED PRIMARY KEY,
    fdc_id INT UNSIGNED NULL COMMENT 'NULL 表示管理员解除关联',
    mapping_note VARCHAR(250) NOT NULL,
    reviewer_id BIGINT UNSIGNED NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (ingredient_id) REFERENCES ingredient(id) ON DELETE RESTRICT,
    FOREIGN KEY (reviewer_id) REFERENCES sys_user(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS rd_trial_event (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    batch_code VARCHAR(64) NULL,
    trial_result VARCHAR(20) NOT NULL,
    rating TINYINT UNSIGNED NULL,
    trial_note VARCHAR(1000) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_trial_task(task_id,id),
    FOREIGN KEY (task_id) REFERENCES analysis_task(id) ON DELETE RESTRICT,
    FOREIGN KEY (user_id) REFERENCES sys_user(id) ON DELETE RESTRICT,
    CHECK(trial_result IN ('PASSED','PARTIAL','FAILED','NOT_TRIED')),
    CHECK(rating IS NULL OR rating BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS rd_iteration (
    task_id BIGINT UNSIGNED PRIMARY KEY,
    next_recipe_id BIGINT UNSIGNED NOT NULL UNIQUE,
    user_id BIGINT UNSIGNED NOT NULL,
    decision VARCHAR(16) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (task_id) REFERENCES analysis_task(id) ON DELETE RESTRICT,
    FOREIGN KEY (next_recipe_id) REFERENCES recipe(id) ON DELETE RESTRICT,
    FOREIGN KEY (user_id) REFERENCES sys_user(id) ON DELETE RESTRICT,
    CHECK(decision IN ('ADOPT','REVISE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 已有试产从原表保留一条可追溯事件，重复升级不会回放。
INSERT INTO rd_trial_event (task_id,user_id,trial_result,rating,trial_note,created_at)
SELECT task_id,user_id,trial_result,rating,`comment`,updated_at FROM analysis_feedback f
WHERE trial_result IN ('PASSED','PARTIAL','FAILED')
AND NOT EXISTS (SELECT 1 FROM rd_trial_event e WHERE e.task_id=f.task_id);
