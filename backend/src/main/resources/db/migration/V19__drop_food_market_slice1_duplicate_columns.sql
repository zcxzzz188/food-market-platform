-- T148 A-1: preflight must prove all five duplicate values match their authoritative columns.
-- Keep V2 display_name/version/creator/timestamps; never overwrite a conflicting value.
ALTER TABLE food_market
    DROP FOREIGN KEY fk_food_market_slice1_creator,
    DROP INDEX fk_food_market_slice1_creator,
    DROP CHECK chk_food_market_slice1_row_presence,
    DROP COLUMN slice1_display_name,
    DROP COLUMN slice1_market_version,
    DROP COLUMN slice1_created_by_account_ref,
    DROP COLUMN slice1_created_at,
    DROP COLUMN slice1_updated_at,
    ADD CONSTRAINT chk_food_market_slice1_row_presence CHECK (slice1_lifecycle_status IS NULL OR (slice1_category_code IS NOT NULL AND slice1_region_code IS NOT NULL AND slice1_planned_start_at IS NOT NULL AND slice1_planned_end_at IS NOT NULL AND slice1_application_status IS NOT NULL AND slice1_public_status IS NOT NULL AND slice1_demo_data_flag IS NOT NULL)) ENFORCED;
