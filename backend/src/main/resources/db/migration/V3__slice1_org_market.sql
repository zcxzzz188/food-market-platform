CREATE TABLE organizer_certification_current (
    organizer_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    current_effect_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    current_certification_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    current_case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    current_valid_from DATETIME(6) NULL,
    current_valid_until DATETIME(6) NULL,
    process_kind VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    process_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (organizer_ref),
    CONSTRAINT chk_org_cert_current_effect_status CHECK (
        current_effect_status IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_process_kind CHECK (
        process_kind IS NULL OR process_kind IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_process_status CHECK (
        process_status IS NULL OR process_status IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_process_pair CHECK (
        (process_kind IS NULL AND process_status IS NULL)
        OR (process_kind IS NOT NULL AND process_status IS NOT NULL)
    ) ENFORCED,
    CONSTRAINT chk_org_cert_current_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT fk_org_cert_current_organizer
        FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_case (
    case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    case_kind VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    case_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    is_current_process TINYINT(1) NOT NULL DEFAULT 1,
    current_process_marker TINYINT(1)
        GENERATED ALWAYS AS (CASE WHEN is_current_process = 1 THEN 1 ELSE NULL END) STORED,
    submitted_by_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    decided_by_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    decision_code VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    decision_reason VARCHAR(2000) CHARACTER SET utf8mb4 NULL,
    decided_at DATETIME(6) NULL,
    source_case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (case_ref),
    UNIQUE KEY uq_org_cert_current_case (organizer_ref, current_process_marker),
    KEY idx_org_cert_case_org_time (organizer_ref, submitted_at DESC),
    CONSTRAINT chk_org_cert_case_kind CHECK (
        case_kind IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_case_status CHECK (
        case_status IN ('SUBMITTED', 'UNDER_REVIEW', 'CORRECTION_REQUIRED', 'APPROVED', 'REJECTED', 'CLOSED')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_decision CHECK (
        decision_code IS NULL OR decision_code IN ('APPROVED', 'REJECTED')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_case_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT fk_org_cert_case_organizer
        FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref),
    CONSTRAINT fk_org_cert_case_submitter
        FOREIGN KEY (submitted_by_account_ref) REFERENCES user_account (account_ref),
    CONSTRAINT fk_org_cert_case_decider
        FOREIGN KEY (decided_by_account_ref) REFERENCES user_account (account_ref),
    CONSTRAINT fk_org_cert_case_source
        FOREIGN KEY (source_case_ref) REFERENCES organizer_certification_case (case_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_material (
    material_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    material_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    material_version BIGINT UNSIGNED NOT NULL,
    object_ref VARCHAR(256) CHARACTER SET ascii COLLATE ascii_bin NULL,
    object_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    object_mime VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    object_size_bytes BIGINT UNSIGNED NULL,
    structured_facts JSON NULL,
    submission_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    visibility_class VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ORGANIZER_OWN',
    submitted_by_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    PRIMARY KEY (material_ref),
    UNIQUE KEY uq_org_cert_material_version (case_ref, material_code, material_version),
    KEY idx_org_cert_material_case (case_ref, material_code),
    CONSTRAINT chk_org_cert_material_code CHECK (
        material_code IN ('MAT-ORG-001', 'MAT-ORG-002', 'MAT-ORG-003')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_json CHECK (
        structured_facts IS NULL OR JSON_VALID(structured_facts)
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_object_metadata CHECK (
        (object_ref IS NULL AND object_sha256 IS NULL AND object_mime IS NULL AND object_size_bytes IS NULL)
        OR (object_ref IS NOT NULL AND object_sha256 IS NOT NULL
            AND object_mime IN ('application/pdf', 'image/jpeg', 'image/png')
            AND object_size_bytes BETWEEN 1 AND 10485760)
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_object_ref CHECK (
        object_ref IS NULL OR object_ref NOT LIKE '%://%'
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_sha256 CHECK (
        object_sha256 IS NULL OR object_sha256 REGEXP '^[0-9a-fA-F]{64}$'
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_visibility CHECK (
        visibility_class IN ('PLATFORM_GOVERNANCE', 'ORGANIZER_OWN')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_status CHECK (
        submission_status IN ('SUBMITTED', 'CORRECTION_REQUIRED', 'ACCEPTED', 'REJECTED')
    ) ENFORCED,
    CONSTRAINT chk_org_cert_material_version CHECK (material_version > 0) ENFORCED,
    CONSTRAINT fk_org_cert_material_case
        FOREIGN KEY (case_ref) REFERENCES organizer_certification_case (case_ref),
    CONSTRAINT fk_org_cert_material_submitter
        FOREIGN KEY (submitted_by_account_ref) REFERENCES user_account (account_ref)
) ENGINE=InnoDB;

CREATE TABLE organizer_certification_history (
    history_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    from_effect_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_effect_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_text VARCHAR(2000) CHARACTER SET utf8mb4 NULL,
    actor_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    version BIGINT UNSIGNED NOT NULL,
    audit_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_org_cert_history_org_time (organizer_ref, occurred_at DESC),
    CONSTRAINT chk_org_cert_history_to_status CHECK (
        to_effect_status IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')
    ) ENFORCED,
    CONSTRAINT fk_org_cert_history_organizer
        FOREIGN KEY (organizer_ref) REFERENCES organizer (organizer_ref),
    CONSTRAINT fk_org_cert_history_case
        FOREIGN KEY (case_ref) REFERENCES organizer_certification_case (case_ref),
    CONSTRAINT fk_org_cert_history_actor
        FOREIGN KEY (actor_account_ref) REFERENCES user_account (account_ref),
    CONSTRAINT fk_org_cert_history_audit
        FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;

ALTER TABLE food_market
    ADD COLUMN slice1_display_name VARCHAR(200) NULL,
    ADD COLUMN slice1_category_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_region_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_venue_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN slice1_planned_start_at DATETIME(6) NULL,
    ADD COLUMN slice1_planned_end_at DATETIME(6) NULL,
    ADD COLUMN slice1_fact_started_at DATETIME(6) NULL,
    ADD COLUMN slice1_fact_ended_at DATETIME(6) NULL,
    ADD COLUMN slice1_lifecycle_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_application_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_public_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_demo_data_flag TINYINT(1) NULL,
    ADD COLUMN slice1_market_version BIGINT UNSIGNED NULL,
    ADD COLUMN slice1_created_by_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN slice1_created_at DATETIME(6) NULL,
    ADD COLUMN slice1_updated_at DATETIME(6) NULL,
    ADD KEY idx_food_market_slice1_organizer (organizer_id, slice1_lifecycle_status, market_id),
    ADD KEY idx_food_market_slice1_public (slice1_public_status, market_id),
    ADD CONSTRAINT chk_food_market_slice1_lifecycle CHECK (
        slice1_lifecycle_status IS NULL OR slice1_lifecycle_status IN
        ('CREATED_NOT_OPEN', 'WAITING_TO_START', 'STARTED', 'FACT_ENDED', 'CANCELED', 'TERMINATED')
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_application CHECK (
        slice1_application_status IS NULL OR slice1_application_status IN ('NOT_OPEN', 'OPEN', 'STOPPED')
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_public CHECK (
        slice1_public_status IS NULL OR slice1_public_status IN ('UNPUBLISHED', 'PUBLISHED', 'WITHDRAWN')
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_time_order CHECK (
        slice1_planned_start_at IS NULL OR slice1_planned_end_at IS NULL
        OR slice1_planned_start_at < slice1_planned_end_at
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_fact_order CHECK (
        slice1_fact_started_at IS NULL OR slice1_fact_ended_at IS NULL
        OR slice1_fact_started_at <= slice1_fact_ended_at
    ) ENFORCED,
    ADD CONSTRAINT chk_food_market_slice1_row_presence CHECK (
        slice1_lifecycle_status IS NULL
        OR (slice1_display_name IS NOT NULL
            AND slice1_category_code IS NOT NULL
            AND slice1_region_code IS NOT NULL
            AND slice1_planned_start_at IS NOT NULL
            AND slice1_planned_end_at IS NOT NULL
            AND slice1_application_status IS NOT NULL
            AND slice1_public_status IS NOT NULL
            AND slice1_demo_data_flag IS NOT NULL
            AND slice1_market_version IS NOT NULL
            AND slice1_created_by_account_ref IS NOT NULL
            AND slice1_created_at IS NOT NULL
            AND slice1_updated_at IS NOT NULL)
    ) ENFORCED,
    ADD CONSTRAINT fk_food_market_slice1_creator
        FOREIGN KEY (slice1_created_by_account_ref) REFERENCES user_account (account_ref);

CREATE TABLE food_market_application_policy (
    policy_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    condition_codes JSON NOT NULL,
    material_category_codes JSON NOT NULL,
    policy_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_by_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (policy_ref),
    UNIQUE KEY uq_market_application_policy_market (market_ref),
    CONSTRAINT chk_market_policy_condition_json CHECK (JSON_VALID(condition_codes)) ENFORCED,
    CONSTRAINT chk_market_policy_material_json CHECK (JSON_VALID(material_category_codes)) ENFORCED,
    CONSTRAINT chk_market_policy_version CHECK (policy_version >= 0) ENFORCED,
    CONSTRAINT fk_market_policy_market
        FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_policy_actor
        FOREIGN KEY (updated_by_account_ref) REFERENCES user_account (account_ref)
) ENGINE=InnoDB;

CREATE TABLE food_market_lifecycle_history (
    history_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    transition_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    from_lifecycle_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_lifecycle_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    from_application_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_application_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    reason_text VARCHAR(2000) CHARACTER SET utf8mb4 NULL,
    actor_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    version BIGINT UNSIGNED NOT NULL,
    audit_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_market_lifecycle_history_market_time (market_ref, occurred_at DESC),
    CONSTRAINT fk_market_lifecycle_history_market
        FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_lifecycle_history_actor
        FOREIGN KEY (actor_account_ref) REFERENCES user_account (account_ref),
    CONSTRAINT fk_market_lifecycle_history_audit
        FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;

CREATE TABLE food_market_publication_history (
    history_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    from_public_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_public_status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    reason_text VARCHAR(2000) CHARACTER SET utf8mb4 NULL,
    actor_account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    audit_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (history_ref),
    KEY idx_market_public_history_market_time (market_ref, occurred_at DESC),
    CONSTRAINT chk_market_publication_action CHECK (action_code IN ('PUBLISH', 'WITHDRAW')) ENFORCED,
    CONSTRAINT chk_market_publication_status CHECK (to_public_status IN ('UNPUBLISHED', 'PUBLISHED', 'WITHDRAWN')) ENFORCED,
    CONSTRAINT fk_market_public_history_market
        FOREIGN KEY (market_ref) REFERENCES food_market (market_ref),
    CONSTRAINT fk_market_public_history_actor
        FOREIGN KEY (actor_account_ref) REFERENCES user_account (account_ref),
    CONSTRAINT fk_market_public_history_audit
        FOREIGN KEY (audit_ref) REFERENCES audit_log (audit_ref)
) ENGINE=InnoDB;
