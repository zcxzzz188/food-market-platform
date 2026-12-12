-- T148 A-2: retain all eleven business facts and equivalent constraints.
ALTER TABLE food_market
    DROP CHECK chk_food_market_slice1_time_order,
    DROP CHECK chk_food_market_slice1_row_presence,
    DROP CHECK chk_food_market_slice1_public,
    DROP CHECK chk_food_market_slice1_lifecycle,
    DROP CHECK chk_food_market_slice1_fact_order,
    DROP CHECK chk_food_market_slice1_application;

ALTER TABLE food_market
    RENAME COLUMN slice1_category_code TO category_code,
    RENAME COLUMN slice1_region_code TO region_code,
    RENAME COLUMN slice1_venue_summary TO venue_summary,
    RENAME COLUMN slice1_planned_start_at TO planned_start_at,
    RENAME COLUMN slice1_planned_end_at TO planned_end_at,
    RENAME COLUMN slice1_fact_started_at TO fact_started_at,
    RENAME COLUMN slice1_fact_ended_at TO fact_ended_at,
    RENAME COLUMN slice1_lifecycle_status TO lifecycle_status,
    RENAME COLUMN slice1_application_status TO application_status,
    RENAME COLUMN slice1_public_status TO public_status,
    RENAME COLUMN slice1_demo_data_flag TO demo_data_flag;

ALTER TABLE food_market
    ADD CONSTRAINT chk_food_market_slice1_time_order CHECK ((`planned_start_at` is null) or (`planned_end_at` is null) or (`planned_start_at` < `planned_end_at`)) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_row_presence CHECK (lifecycle_status IS NULL OR (category_code IS NOT NULL AND region_code IS NOT NULL AND planned_start_at IS NOT NULL AND planned_end_at IS NOT NULL AND application_status IS NOT NULL AND public_status IS NOT NULL AND demo_data_flag IS NOT NULL)) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_public CHECK ((`public_status` is null) or (`public_status` in (_ascii'UNPUBLISHED',_ascii'PUBLISHED',_ascii'WITHDRAWN'))) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_lifecycle CHECK ((`lifecycle_status` is null) or (`lifecycle_status` in (_ascii'CREATED_NOT_OPEN',_ascii'WAITING_TO_START',_ascii'STARTED',_ascii'FACT_ENDED',_ascii'CANCELED',_ascii'TERMINATED'))) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_fact_order CHECK ((`fact_started_at` is null) or (`fact_ended_at` is null) or (`fact_started_at` <= `fact_ended_at`)) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_application CHECK ((`application_status` is null) or (`application_status` in (_ascii'NOT_OPEN',_ascii'OPEN',_ascii'STOPPED'))) ENFORCED;
