-- T138 底座包单次前向迁移（V18）：
-- 1) 按实测 EXPLAIN 补建 D-M1 高频缺失索引（6 项）；
-- 2) 仅删除实测确认与 UNIQUE 索引列定义 100% 完全相同的 2 项冗余索引（未确认的左前缀索引均保留）；
-- 3) 按写路径权威列 slice1_display_name 校平 food_market 名称双列漂移（16 条非 NULL + 2 条 Slice 0 历史 NULL）。

CREATE INDEX ix_todo_source_event_state
    ON todo_item (source_event_key, todo_state_code);

CREATE INDEX ix_onsite_rectification_onsite_state
    ON onsite_rectification (onsite_id, state_code);

CREATE INDEX ix_org_cert_current_status
    ON organizer_certification_current (current_effect_status, process_kind, process_status);

CREATE INDEX ix_activity_app_market_status_created
    ON activity_application (market_id, status_code, created_at);

CREATE INDEX ix_onsite_participation_market_attendance
    ON onsite_participation (market_id, attendance_status);

CREATE INDEX ix_participation_publication_state_period
    ON participation_publication (state_code, period_code);

-- 与 uq_subject_material_version(subject_certification_id, material_code, material_version) 100% 完全相同
DROP INDEX ix_merchant_material_subject ON merchant_certification_material;

-- 与 uq_qualification_material_version(qualification_certification_id, material_code, material_version) 100% 完全相同
DROP INDEX ix_merchant_material_qualification ON merchant_certification_material;

-- 16 条非 NULL 漂移：Slice 1 更新路径权威列为 slice1_display_name，同步回派生列 display_name
UPDATE food_market
SET display_name = slice1_display_name
WHERE slice1_display_name IS NOT NULL
  AND display_name <> slice1_display_name;

-- 2 条 Slice 0 历史种子（slice1_display_name IS NULL）：按 display_name 回填 slice1_display_name，不改变 slice1_lifecycle_status
UPDATE food_market
SET slice1_display_name = display_name
WHERE slice1_display_name IS NULL
  AND display_name IS NOT NULL;
