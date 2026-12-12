-- V16: P-03 招商招摊报名衔接（市集招商字段与定向邀请令牌）+ P-08 报名期活动期公开展示授权与来源留痕
-- 不回改 V1–V15，不修改任何历史业务数据。

ALTER TABLE food_market
    ADD COLUMN recruitment_fee_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN recruitment_operating_conditions VARCHAR(2000) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN recruitment_application_open_at DATETIME(6) NULL,
    ADD COLUMN recruitment_application_deadline_at DATETIME(6) NULL,
    ADD COLUMN recruitment_result_expected_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN recruitment_total_booth_slots INT NULL,
    ADD COLUMN recruitment_category_quotas_json JSON NULL,
    ADD COLUMN recruitment_allowed_merchant_types_json JSON NULL,
    ADD COLUMN recruitment_mode VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PUBLIC_AND_INVITE',
    ADD COLUMN recruitment_invite_token VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD UNIQUE KEY uq_food_market_invite_token (recruitment_invite_token),
    ADD KEY idx_food_market_recruiting (slice1_lifecycle_status, slice1_application_status, recruitment_mode, slice1_region_code),
    ADD CONSTRAINT chk_food_market_recruitment_slots CHECK (
        recruitment_total_booth_slots IS NULL OR recruitment_total_booth_slots > 0
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_recruitment_time CHECK (
        recruitment_application_open_at IS NULL OR recruitment_application_deadline_at IS NULL
        OR recruitment_application_open_at < recruitment_application_deadline_at
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_recruitment_quotas_json CHECK (
        recruitment_category_quotas_json IS NULL OR JSON_VALID(recruitment_category_quotas_json)
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_recruitment_types_json CHECK (
        recruitment_allowed_merchant_types_json IS NULL OR JSON_VALID(recruitment_allowed_merchant_types_json)
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_recruitment_mode CHECK (
        recruitment_mode IN ('PUBLIC_AND_INVITE', 'INVITE_ONLY')
    ) ENFORCED;

CREATE TABLE IF NOT EXISTS activity_application_publication_consent (
    consent_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    application_id BIGINT NOT NULL,
    consent_granted BOOLEAN NOT NULL DEFAULT FALSE,
    allow_merchant_name BOOLEAN NOT NULL DEFAULT FALSE,
    allow_booth_name BOOLEAN NOT NULL DEFAULT FALSE,
    authorized_merchant_display_name VARCHAR(200) CHARACTER SET utf8mb4 NULL,
    purpose_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    active_period_scope_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    post_event_scope_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    consented_at DATETIME(6) NULL,
    withdrawn_at DATETIME(6) NULL,
    withdraw_reason VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE KEY uq_application_pub_consent_app (application_id),
    CONSTRAINT fk_application_pub_consent_app FOREIGN KEY (application_id) REFERENCES activity_application (application_id),
    CONSTRAINT ck_application_pub_consent_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

ALTER TABLE participation_publication
    ADD COLUMN consent_source_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'MANUAL_CONFIRMATION',
    ADD CONSTRAINT ck_publication_consent_source CHECK (
        consent_source_code IN ('MANUAL_CONFIRMATION', 'APPLICATION_CONSENT')
    ) ENFORCED;
