CREATE TABLE onsite_deadline_policy (
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    deadline_limit_at DATETIME(6) NOT NULL,
    updated_by_account_id BIGINT NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_onsite_policy_market FOREIGN KEY (market_ref) REFERENCES food_market(market_ref),
    CONSTRAINT fk_onsite_policy_actor FOREIGN KEY (updated_by_account_id) REFERENCES user_account(account_id),
    CONSTRAINT ck_onsite_policy_version CHECK (version>=0)
) ENGINE=InnoDB;

CREATE TABLE onsite_booth (
    booth_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    booth_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    market_id BIGINT NOT NULL,
    code VARCHAR(64) NOT NULL,
    label VARCHAR(200) NOT NULL,
    created_by_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_onsite_booth_code (market_id,code),
    UNIQUE KEY uq_onsite_booth_scope (booth_id,market_id),
    CONSTRAINT fk_onsite_booth_market FOREIGN KEY (market_id) REFERENCES food_market(market_id),
    CONSTRAINT fk_onsite_booth_actor FOREIGN KEY (created_by_account_id) REFERENCES user_account(account_id)
) ENGINE=InnoDB;

CREATE TABLE onsite_participation (
    onsite_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    onsite_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    application_id BIGINT NOT NULL UNIQUE,
    organizer_id BIGINT NOT NULL,
    market_id BIGINT NOT NULL,
    allocation_status VARCHAR(32) NOT NULL DEFAULT 'UNASSIGNED',
    attendance_status VARCHAR(32) NOT NULL DEFAULT 'NOT_CHECKED',
    operating_disposition VARCHAR(32) NOT NULL DEFAULT 'UNDETERMINED',
    attended BOOLEAN NOT NULL DEFAULT FALSE,
    qualification_blocked BOOLEAN NOT NULL DEFAULT FALSE,
    basis_reason VARCHAR(64) NOT NULL DEFAULT 'CLEAR',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_onsite_participation_scope (onsite_id,market_id),
    CONSTRAINT fk_onsite_application FOREIGN KEY (application_id,organizer_id,market_id) REFERENCES activity_application(application_id,organizer_id,market_id),
    CONSTRAINT ck_onsite_allocation CHECK (allocation_status IN ('UNASSIGNED','ASSIGNED','NEEDS_ADJUSTMENT','PAUSED_QUALIFICATION','RELEASED')),
    CONSTRAINT ck_onsite_attendance CHECK (attendance_status IN ('NOT_CHECKED','CHECKED_IN','MANUAL_PENDING','MANUAL_CONFIRMED','OFFLINE_PENDING','LATE_PENDING','EXCEPTION','NO_SHOW','PAUSED_QUALIFICATION')),
    CONSTRAINT ck_onsite_disposition CHECK (operating_disposition IN ('UNDETERMINED','CONTINUE','PAUSE','CANNOT_CONTINUE')),
    CONSTRAINT ck_onsite_version CHECK (version>=0)
) ENGINE=InnoDB;

CREATE TABLE onsite_allocation (
    allocation_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    allocation_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    onsite_id BIGINT NOT NULL,
    market_id BIGINT NOT NULL,
    booth_id BIGINT NOT NULL,
    decision_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    current_marker BOOLEAN NOT NULL,
    current_slot TINYINT GENERATED ALWAYS AS (CASE WHEN current_marker THEN 1 ELSE NULL END) STORED,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_onsite_one_booth (onsite_id,current_slot),
    UNIQUE KEY uq_onsite_one_merchant (booth_id,current_slot),
    CONSTRAINT fk_onsite_allocation_participation FOREIGN KEY (onsite_id,market_id) REFERENCES onsite_participation(onsite_id,market_id),
    CONSTRAINT fk_onsite_allocation_booth FOREIGN KEY (booth_id,market_id) REFERENCES onsite_booth(booth_id,market_id),
    CONSTRAINT fk_onsite_allocation_decision FOREIGN KEY (decision_ref) REFERENCES participation_decision(decision_ref)
) ENGINE=InnoDB;

CREATE TABLE onsite_inspection (
    inspection_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    inspection_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    onsite_id BIGINT NOT NULL,
    outcome_code VARCHAR(16) NOT NULL,
    facts_summary VARCHAR(2000) NOT NULL,
    fact_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_onsite_inspection_scope (inspection_id,onsite_id),
    CONSTRAINT fk_onsite_inspection_participation FOREIGN KEY (onsite_id) REFERENCES onsite_participation(onsite_id),
    CONSTRAINT ck_onsite_inspection_outcome CHECK (outcome_code IN ('NORMAL','ABNORMAL'))
) ENGINE=InnoDB;

CREATE TABLE onsite_rectification (
    rectification_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    rectification_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    inspection_id BIGINT NOT NULL UNIQUE,
    onsite_id BIGINT NOT NULL,
    state_code VARCHAR(32) NOT NULL DEFAULT 'WAITING_MERCHANT',
    requirement_summary VARCHAR(2000) NOT NULL,
    evidence_required BOOLEAN NOT NULL,
    due_at DATETIME(6) NOT NULL,
    latest_submission_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    latest_review_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    evidence_complete BOOLEAN NOT NULL DEFAULT FALSE,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE KEY uq_onsite_rectification_scope (rectification_id,onsite_id),
    CONSTRAINT fk_onsite_rectification_inspection FOREIGN KEY (inspection_id,onsite_id) REFERENCES onsite_inspection(inspection_id,onsite_id),
    CONSTRAINT ck_onsite_rectification_state CHECK (state_code IN ('WAITING_MERCHANT','WAITING_RECHECK','CONTINUE_RECTIFICATION','CLOSED')),
    CONSTRAINT ck_onsite_rectification_version CHECK (version>=0)
) ENGINE=InnoDB;

CREATE TABLE onsite_fact (
    fact_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    fact_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    onsite_id BIGINT NOT NULL,
    rectification_id BIGINT NULL,
    type_code VARCHAR(48) NOT NULL,
    data_json JSON NOT NULL,
    actor_account_id BIGINT NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    recorded_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_onsite_fact_participation FOREIGN KEY (onsite_id) REFERENCES onsite_participation(onsite_id),
    CONSTRAINT fk_onsite_fact_rectification FOREIGN KEY (rectification_id,onsite_id) REFERENCES onsite_rectification(rectification_id,onsite_id),
    CONSTRAINT fk_onsite_fact_actor FOREIGN KEY (actor_account_id) REFERENCES user_account(account_id),
    KEY ix_onsite_fact_history (onsite_id,fact_id)
) ENGINE=InnoDB;

CREATE TABLE onsite_evidence_link (
    fact_id BIGINT NOT NULL,
    file_metadata_id BIGINT NOT NULL UNIQUE,
    PRIMARY KEY (fact_id,file_metadata_id),
    CONSTRAINT fk_onsite_evidence_fact FOREIGN KEY (fact_id) REFERENCES onsite_fact(fact_id),
    CONSTRAINT fk_onsite_evidence_file FOREIGN KEY (file_metadata_id) REFERENCES file_metadata(file_metadata_id)
) ENGINE=InnoDB;
