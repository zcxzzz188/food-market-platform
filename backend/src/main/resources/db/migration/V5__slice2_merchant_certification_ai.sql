CREATE TABLE merchant (
    merchant_id BIGINT NOT NULL AUTO_INCREMENT,
    merchant_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    account_id BIGINT NOT NULL,
    merchant_type_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    registration_identity_summary VARCHAR(500) CHARACTER SET utf8mb4 NOT NULL,
    registration_identity_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    registration_status_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    registration_completed_at DATETIME(6) NULL,
    dispute_reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (merchant_id),
    UNIQUE KEY uq_merchant_ref (merchant_ref),
    UNIQUE KEY uq_merchant_account (account_id),
    KEY ix_merchant_type_status (merchant_type_code, registration_status_code, merchant_id),
    CONSTRAINT fk_merchant_account FOREIGN KEY (account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_ref_format CHECK (merchant_ref REGEXP '^mer_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_merchant_type_code CHECK (merchant_type_code IN ('FIXED_FOOD_MERCHANT', 'FOOD_STALL')) ENFORCED,
    CONSTRAINT ck_merchant_registration_status CHECK (registration_status_code IN (
        'IN_PROGRESS', 'CORRECTION_REQUIRED', 'REGISTRATION_COMPLETED',
        'IDENTITY_OWNERSHIP_DISPUTED', 'MERCHANT_TYPE_REVIEW_REQUIRED', 'NOT_ESTABLISHED'
    )) ENFORCED,
    CONSTRAINT ck_merchant_identity_fingerprint CHECK (registration_identity_fingerprint REGEXP '^[0-9a-f]{64}$') ENFORCED,
    CONSTRAINT ck_merchant_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT ck_merchant_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_registration_history (
    history_id BIGINT NOT NULL AUTO_INCREMENT,
    merchant_id BIGINT NOT NULL,
    from_status_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_status_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    actor_account_id BIGINT NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    request_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (history_id),
    KEY ix_merchant_registration_history (merchant_id, history_id),
    CONSTRAINT fk_merchant_registration_history_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (merchant_id),
    CONSTRAINT fk_merchant_registration_history_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_registration_history_fingerprint CHECK (
        request_fingerprint IS NULL OR request_fingerprint REGEXP '^[0-9a-f]{64}$'
    ) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_subject_certification (
    subject_certification_id BIGINT NOT NULL AUTO_INCREMENT,
    subject_cert_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    merchant_id BIGINT NOT NULL,
    certification_version BIGINT NOT NULL,
    current_marker TINYINT(1) NOT NULL DEFAULT 1,
    current_effect_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    process_kind_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    process_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    decision_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    decision_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    decided_by_account_id BIGINT NULL,
    decided_at DATETIME(6) NULL,
    invalidation_reason_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    effective_at DATETIME(6) NULL,
    expires_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    current_unique_key BIGINT GENERATED ALWAYS AS (CASE WHEN current_marker = 1 THEN merchant_id ELSE NULL END) STORED,
    PRIMARY KEY (subject_certification_id),
    UNIQUE KEY uq_subject_cert_ref (subject_cert_ref),
    UNIQUE KEY uq_subject_cert_version (merchant_id, certification_version),
    UNIQUE KEY uq_subject_cert_current (current_unique_key),
    KEY ix_subject_cert_status (current_effect_status_code, process_status_code, updated_at),
    CONSTRAINT fk_subject_cert_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (merchant_id),
    CONSTRAINT fk_subject_cert_decider FOREIGN KEY (decided_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_subject_cert_ref_format CHECK (subject_cert_ref REGEXP '^scert_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_subject_cert_current_marker CHECK (current_marker IN (0, 1)) ENFORCED,
    CONSTRAINT ck_subject_cert_effect CHECK (current_effect_status_code IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')) ENFORCED,
    CONSTRAINT ck_subject_cert_process_kind CHECK (process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')) ENFORCED,
    CONSTRAINT ck_subject_cert_process_status CHECK (process_status_code IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')) ENFORCED,
    CONSTRAINT ck_subject_cert_decision CHECK (decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')) ENFORCED,
    CONSTRAINT ck_subject_cert_invalidation CHECK (invalidation_reason_code IS NULL OR invalidation_reason_code IN ('EXPIRED', 'REVOKED', 'SUBSTANTIVE_CHANGE')) ENFORCED,
    CONSTRAINT ck_subject_cert_time_order CHECK (expires_at IS NULL OR effective_at IS NULL OR effective_at <= expires_at) ENFORCED,
    CONSTRAINT ck_subject_cert_version CHECK (certification_version > 0 AND version >= 0) ENFORCED,
    CONSTRAINT ck_subject_cert_row_time CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_qualification_certification (
    qualification_certification_id BIGINT NOT NULL AUTO_INCREMENT,
    qualification_cert_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    merchant_id BIGINT NOT NULL,
    certification_version BIGINT NOT NULL,
    current_marker TINYINT(1) NOT NULL DEFAULT 1,
    current_effect_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    process_kind_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    process_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    decision_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    decision_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    decided_by_account_id BIGINT NULL,
    decided_at DATETIME(6) NULL,
    invalidation_reason_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    effective_at DATETIME(6) NULL,
    expires_at DATETIME(6) NULL,
    subject_applicability_gate_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'CLEAR',
    subject_gate_changed_at DATETIME(6) NULL,
    subject_gate_reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    subject_gate_subject_certification_version BIGINT NULL,
    subject_gate_last_reviewed_at DATETIME(6) NULL,
    subject_gate_last_reviewed_by_account_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    current_unique_key BIGINT GENERATED ALWAYS AS (CASE WHEN current_marker = 1 THEN merchant_id ELSE NULL END) STORED,
    PRIMARY KEY (qualification_certification_id),
    UNIQUE KEY uq_qualification_cert_ref (qualification_cert_ref),
    UNIQUE KEY uq_qualification_cert_version (merchant_id, certification_version),
    UNIQUE KEY uq_qualification_cert_current (current_unique_key),
    KEY ix_qualification_cert_status (current_effect_status_code, process_status_code, updated_at),
    KEY ix_qualification_gate (subject_applicability_gate_code, subject_gate_changed_at),
    CONSTRAINT fk_qualification_cert_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (merchant_id),
    CONSTRAINT fk_qualification_cert_decider FOREIGN KEY (decided_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_qualification_gate_reviewer FOREIGN KEY (subject_gate_last_reviewed_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_qualification_cert_ref_format CHECK (qualification_cert_ref REGEXP '^qcert_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_qualification_cert_current_marker CHECK (current_marker IN (0, 1)) ENFORCED,
    CONSTRAINT ck_qualification_cert_effect CHECK (current_effect_status_code IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')) ENFORCED,
    CONSTRAINT ck_qualification_cert_process_kind CHECK (process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')) ENFORCED,
    CONSTRAINT ck_qualification_cert_process_status CHECK (process_status_code IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')) ENFORCED,
    CONSTRAINT ck_qualification_cert_decision CHECK (decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')) ENFORCED,
    CONSTRAINT ck_qualification_cert_invalidation CHECK (invalidation_reason_code IS NULL OR invalidation_reason_code IN ('EXPIRED', 'REVOKED', 'SUBSTANTIVE_CHANGE')) ENFORCED,
    CONSTRAINT ck_qualification_cert_gate CHECK (subject_applicability_gate_code IN ('CLEAR', 'SUBJECT_INVALID_SUSPENDED', 'SUBJECT_RECHECK_REQUIRED')) ENFORCED,
    CONSTRAINT ck_qualification_cert_gate_details CHECK (
        (subject_applicability_gate_code = 'CLEAR'
            AND subject_gate_changed_at IS NULL
            AND subject_gate_reason_code IS NULL
            AND subject_gate_subject_certification_version IS NULL)
        OR (subject_applicability_gate_code <> 'CLEAR'
            AND subject_gate_changed_at IS NOT NULL
            AND subject_gate_reason_code IN ('SUBJECT_CERT_INVALIDATED', 'SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED', 'MANUAL_RECHECK')
            AND subject_gate_subject_certification_version IS NOT NULL)
    ) ENFORCED,
    CONSTRAINT ck_qualification_cert_gate_review CHECK (
        (subject_gate_last_reviewed_at IS NULL AND subject_gate_last_reviewed_by_account_id IS NULL)
        OR (subject_gate_last_reviewed_at IS NOT NULL AND subject_gate_last_reviewed_by_account_id IS NOT NULL)
    ) ENFORCED,
    CONSTRAINT ck_qualification_cert_time_order CHECK (expires_at IS NULL OR effective_at IS NULL OR effective_at <= expires_at) ENFORCED,
    CONSTRAINT ck_qualification_cert_version CHECK (certification_version > 0 AND version >= 0) ENFORCED,
    CONSTRAINT ck_qualification_cert_row_time CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_subject_certification_state_transition (
    transition_id BIGINT NOT NULL AUTO_INCREMENT,
    subject_certification_id BIGINT NOT NULL,
    state_dimension_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    from_state_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_state_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id BIGINT NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (transition_id),
    KEY ix_subject_transition (subject_certification_id, transition_id),
    CONSTRAINT fk_subject_transition_cert FOREIGN KEY (subject_certification_id) REFERENCES merchant_subject_certification (subject_certification_id),
    CONSTRAINT fk_subject_transition_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_subject_transition_dimension CHECK (state_dimension_code IN ('EFFECTIVENESS', 'PROCESSING_PROGRESS')) ENFORCED,
    CONSTRAINT ck_subject_transition_change CHECK (from_state_code IS NULL OR from_state_code <> to_state_code) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_qualification_certification_state_transition (
    transition_id BIGINT NOT NULL AUTO_INCREMENT,
    qualification_certification_id BIGINT NOT NULL,
    state_dimension_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    from_state_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_state_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id BIGINT NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at DATETIME(6) NOT NULL,
    PRIMARY KEY (transition_id),
    KEY ix_qualification_transition (qualification_certification_id, transition_id),
    CONSTRAINT fk_qualification_transition_cert FOREIGN KEY (qualification_certification_id) REFERENCES merchant_qualification_certification (qualification_certification_id),
    CONSTRAINT fk_qualification_transition_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_qualification_transition_dimension CHECK (state_dimension_code IN ('EFFECTIVENESS', 'PROCESSING_PROGRESS')) ENFORCED,
    CONSTRAINT ck_qualification_transition_change CHECK (from_state_code IS NULL OR from_state_code <> to_state_code) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_certification_material (
    merchant_material_id BIGINT NOT NULL AUTO_INCREMENT,
    material_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject_certification_id BIGINT NULL,
    qualification_certification_id BIGINT NULL,
    material_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    material_version BIGINT NOT NULL,
    applicability_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    material_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'SUBMITTED',
    submitted_by_account_id BIGINT NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    manually_confirmed_at DATETIME(6) NULL,
    manually_confirmed_by_account_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (merchant_material_id),
    UNIQUE KEY uq_merchant_material_ref (material_ref),
    UNIQUE KEY uq_subject_material_version (subject_certification_id, material_code, material_version),
    UNIQUE KEY uq_qualification_material_version (qualification_certification_id, material_code, material_version),
    KEY ix_merchant_material_subject (subject_certification_id, material_code, material_version),
    KEY ix_merchant_material_qualification (qualification_certification_id, material_code, material_version),
    CONSTRAINT fk_merchant_material_subject FOREIGN KEY (subject_certification_id) REFERENCES merchant_subject_certification (subject_certification_id),
    CONSTRAINT fk_merchant_material_qualification FOREIGN KEY (qualification_certification_id) REFERENCES merchant_qualification_certification (qualification_certification_id),
    CONSTRAINT fk_merchant_material_submitter FOREIGN KEY (submitted_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_merchant_material_confirmer FOREIGN KEY (manually_confirmed_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_material_ref_format CHECK (material_ref REGEXP '^mat_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_merchant_material_owner CHECK ((subject_certification_id IS NOT NULL) XOR (qualification_certification_id IS NOT NULL)) ENFORCED,
    CONSTRAINT ck_merchant_material_code CHECK (material_code IN ('MAT-FS-001', 'MAT-FS-002', 'MAT-FS-003', 'MAT-FS-004', 'MAT-FQ-001', 'MAT-FQ-002', 'MAT-FQ-003', 'MAT-FQ-004', 'MAT-VS-001', 'MAT-VS-002', 'MAT-VS-003', 'MAT-VQ-001', 'MAT-VQ-002', 'MAT-VQ-003')) ENFORCED,
    CONSTRAINT ck_merchant_material_applicability CHECK (applicability_code IN ('REQUIRED', 'CONDITIONAL_REQUIRED', 'NOT_APPLICABLE')) ENFORCED,
    CONSTRAINT ck_merchant_material_status CHECK (material_status_code IN ('SUBMITTED', 'CORRECTION_REQUIRED', 'ACCEPTED', 'REJECTED')) ENFORCED,
    CONSTRAINT ck_merchant_material_version CHECK (material_version > 0 AND version >= 0) ENFORCED,
    CONSTRAINT ck_merchant_material_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_material_structured_field (
    structured_field_id BIGINT NOT NULL AUTO_INCREMENT,
    merchant_material_id BIGINT NOT NULL,
    field_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    field_value_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    field_value_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ai_original_value_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    manually_confirmed TINYINT(1) NOT NULL DEFAULT 0,
    corrected_by_account_id BIGINT NULL,
    corrected_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (structured_field_id),
    UNIQUE KEY uq_merchant_structured_field (merchant_material_id, field_code),
    CONSTRAINT fk_merchant_structured_material FOREIGN KEY (merchant_material_id) REFERENCES merchant_certification_material (merchant_material_id),
    CONSTRAINT fk_merchant_structured_corrector FOREIGN KEY (corrected_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_structured_field_code CHECK (field_code REGEXP '^(FS|VS|FQ|VQ)_[A-Z0-9_]+$') ENFORCED,
    CONSTRAINT ck_merchant_structured_sha256 CHECK (field_value_sha256 IS NULL OR field_value_sha256 REGEXP '^[0-9a-f]{64}$') ENFORCED,
    CONSTRAINT ck_merchant_structured_confirmed CHECK (
        (manually_confirmed = 0 AND corrected_by_account_id IS NULL AND corrected_at IS NULL)
        OR (manually_confirmed = 1 AND corrected_by_account_id IS NOT NULL AND corrected_at IS NOT NULL)
    ) ENFORCED,
    CONSTRAINT ck_merchant_structured_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_certification_review (
    certification_review_id BIGINT NOT NULL AUTO_INCREMENT,
    review_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject_certification_id BIGINT NULL,
    qualification_certification_id BIGINT NULL,
    certification_version BIGINT NOT NULL,
    conclusion_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_summary VARCHAR(1000) CHARACTER SET utf8mb4 NOT NULL,
    correction_scope VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    rectification_due_at DATETIME(6) NULL,
    rectification_closed_at DATETIME(6) NULL,
    reviewer_account_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (certification_review_id),
    UNIQUE KEY uq_merchant_review_ref (review_ref),
    KEY ix_merchant_review_subject (subject_certification_id, created_at),
    KEY ix_merchant_review_qualification (qualification_certification_id, created_at),
    CONSTRAINT fk_merchant_review_subject FOREIGN KEY (subject_certification_id) REFERENCES merchant_subject_certification (subject_certification_id),
    CONSTRAINT fk_merchant_review_qualification FOREIGN KEY (qualification_certification_id) REFERENCES merchant_qualification_certification (qualification_certification_id),
    CONSTRAINT fk_merchant_review_reviewer FOREIGN KEY (reviewer_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_review_ref_format CHECK (review_ref REGEXP '^review_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_merchant_review_owner CHECK ((subject_certification_id IS NOT NULL) XOR (qualification_certification_id IS NOT NULL)) ENFORCED,
    CONSTRAINT ck_merchant_review_conclusion CHECK (conclusion_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')) ENFORCED,
    CONSTRAINT ck_merchant_review_due CHECK (
        (conclusion_code = 'CORRECTION_REQUIRED' AND rectification_due_at IS NOT NULL)
        OR (conclusion_code <> 'CORRECTION_REQUIRED' AND rectification_due_at IS NULL)
    ) ENFORCED,
    CONSTRAINT ck_merchant_review_due_close CHECK (rectification_closed_at IS NULL OR rectification_due_at IS NOT NULL) ENFORCED,
    CONSTRAINT ck_merchant_review_version CHECK (certification_version > 0 AND version >= 0) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_qualification_subject_gate_history (
    history_id BIGINT NOT NULL AUTO_INCREMENT,
    qualification_certification_id BIGINT NOT NULL,
    subject_certification_id BIGINT NOT NULL,
    subject_certification_version BIGINT NOT NULL,
    gate_before_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    gate_after_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    trigger_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id BIGINT NULL,
    source_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    certification_review_id BIGINT NULL,
    PRIMARY KEY (history_id),
    KEY ix_qualification_gate_history (qualification_certification_id, history_id),
    KEY ix_subject_gate_history (subject_certification_id, subject_certification_version, history_id),
    CONSTRAINT fk_qualification_gate_history_qualification FOREIGN KEY (qualification_certification_id) REFERENCES merchant_qualification_certification (qualification_certification_id),
    CONSTRAINT fk_qualification_gate_history_subject FOREIGN KEY (subject_certification_id) REFERENCES merchant_subject_certification (subject_certification_id),
    CONSTRAINT fk_qualification_gate_history_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_qualification_gate_history_review FOREIGN KEY (certification_review_id) REFERENCES merchant_certification_review (certification_review_id),
    CONSTRAINT ck_qualification_gate_history_before CHECK (gate_before_code IN ('CLEAR', 'SUBJECT_INVALID_SUSPENDED', 'SUBJECT_RECHECK_REQUIRED')) ENFORCED,
    CONSTRAINT ck_qualification_gate_history_after CHECK (gate_after_code IN ('CLEAR', 'SUBJECT_INVALID_SUSPENDED', 'SUBJECT_RECHECK_REQUIRED')) ENFORCED,
    CONSTRAINT ck_qualification_gate_history_change CHECK (gate_before_code <> gate_after_code) ENFORCED,
    CONSTRAINT ck_qualification_gate_history_source CHECK (source_code IN ('SYSTEM', 'PLATFORM_CERT_REVIEWER')) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE file_metadata (
    file_metadata_id BIGINT NOT NULL AUTO_INCREMENT,
    object_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    object_key VARCHAR(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    object_mime VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    object_size_bytes BIGINT NOT NULL,
    object_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    lifecycle_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'UNBOUND',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (file_metadata_id),
    UNIQUE KEY uq_file_metadata_ref (object_ref),
    UNIQUE KEY uq_file_metadata_sha256 (object_sha256),
    CONSTRAINT ck_file_metadata_ref_format CHECK (object_ref REGEXP '^obj_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_file_metadata_mime CHECK (object_mime IN ('application/pdf', 'image/jpeg', 'image/png')) ENFORCED,
    CONSTRAINT ck_file_metadata_size CHECK (object_size_bytes BETWEEN 1 AND 10485760) ENFORCED,
    CONSTRAINT ck_file_metadata_sha256 CHECK (object_sha256 REGEXP '^[0-9a-f]{64}$') ENFORCED,
    CONSTRAINT ck_file_metadata_lifecycle CHECK (lifecycle_status_code IN ('UNBOUND', 'BOUND', 'ACCESSIBLE', 'DISPOSED')) ENFORCED,
    CONSTRAINT ck_file_metadata_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT ck_file_metadata_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE merchant_certification_material_file_link (
    merchant_material_file_link_id BIGINT NOT NULL AUTO_INCREMENT,
    merchant_material_id BIGINT NOT NULL,
    file_metadata_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (merchant_material_file_link_id),
    UNIQUE KEY uq_merchant_material_file_link (merchant_material_id, file_metadata_id),
    KEY ix_merchant_file_link_file (file_metadata_id),
    CONSTRAINT fk_merchant_file_link_material FOREIGN KEY (merchant_material_id) REFERENCES merchant_certification_material (merchant_material_id),
    CONSTRAINT fk_merchant_file_link_metadata FOREIGN KEY (file_metadata_id) REFERENCES file_metadata (file_metadata_id),
    CONSTRAINT ck_merchant_file_link_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_processing_task (
    ai_processing_task_id BIGINT NOT NULL AUTO_INCREMENT,
    task_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject_certification_id BIGINT NULL,
    qualification_certification_id BIGINT NULL,
    certification_version BIGINT NOT NULL,
    task_type_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    task_status_code VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'NOT_EXECUTED',
    created_by_account_id BIGINT NOT NULL,
    started_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    failure_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (ai_processing_task_id),
    UNIQUE KEY uq_ai_task_ref (task_ref),
    KEY ix_ai_task_subject (subject_certification_id, task_status_code, created_at),
    KEY ix_ai_task_qualification (qualification_certification_id, task_status_code, created_at),
    CONSTRAINT fk_ai_task_subject FOREIGN KEY (subject_certification_id) REFERENCES merchant_subject_certification (subject_certification_id),
    CONSTRAINT fk_ai_task_qualification FOREIGN KEY (qualification_certification_id) REFERENCES merchant_qualification_certification (qualification_certification_id),
    CONSTRAINT fk_ai_task_creator FOREIGN KEY (created_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_ai_task_ref_format CHECK (task_ref REGEXP '^ai_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_ai_task_owner CHECK ((subject_certification_id IS NOT NULL) XOR (qualification_certification_id IS NOT NULL)) ENFORCED,
    CONSTRAINT ck_ai_task_type CHECK (task_type_code IN ('OCR_EXTRACTION', 'STRUCTURED_EXTRACTION', 'RULE_ASSISTANCE', 'NON_OFFICIAL_SIMULATION')) ENFORCED,
    CONSTRAINT ck_ai_task_status CHECK (task_status_code IN ('NOT_EXECUTED', 'RUNNING', 'EXTRACTION_SUCCEEDED', 'LOW_CONFIDENCE', 'FAILED', 'UNRECOGNIZED', 'CONFLICT', 'PENDING_MANUAL', 'CORRECTED', 'TRANSFERRED_TO_HUMAN')) ENFORCED,
    CONSTRAINT ck_ai_task_version CHECK (certification_version > 0 AND version >= 0) ENFORCED,
    CONSTRAINT ck_ai_task_time_order CHECK (completed_at IS NULL OR started_at IS NULL OR started_at <= completed_at) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_task_input (
    ai_task_input_id BIGINT NOT NULL AUTO_INCREMENT,
    ai_processing_task_id BIGINT NOT NULL,
    merchant_material_id BIGINT NOT NULL,
    input_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    input_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (ai_task_input_id),
    UNIQUE KEY uq_ai_task_input_material (ai_processing_task_id, merchant_material_id),
    CONSTRAINT fk_ai_task_input_task FOREIGN KEY (ai_processing_task_id) REFERENCES ai_processing_task (ai_processing_task_id),
    CONSTRAINT fk_ai_task_input_material FOREIGN KEY (merchant_material_id) REFERENCES merchant_certification_material (merchant_material_id),
    CONSTRAINT ck_ai_task_input_sha256 CHECK (input_sha256 REGEXP '^[0-9a-f]{64}$') ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_assistance_result (
    ai_assistance_result_id BIGINT NOT NULL AUTO_INCREMENT,
    ai_processing_task_id BIGINT NOT NULL,
    provider_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    candidate_result_json JSON NULL,
    confidence DECIMAL(5,4) NULL,
    uncertainty_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    conflict_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    risk_summary VARCHAR(1000) CHARACTER SET utf8mb4 NULL,
    failure_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    is_unverified TINYINT(1) NOT NULL DEFAULT 1,
    is_unofficial_simulation TINYINT(1) NOT NULL DEFAULT 0,
    generated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (ai_assistance_result_id),
    UNIQUE KEY uq_ai_assistance_result_task (ai_processing_task_id),
    CONSTRAINT fk_ai_assistance_result_task FOREIGN KEY (ai_processing_task_id) REFERENCES ai_processing_task (ai_processing_task_id),
    CONSTRAINT ck_ai_assistance_confidence CHECK (confidence IS NULL OR (confidence >= 0 AND confidence <= 1)) ENFORCED,
    CONSTRAINT ck_ai_assistance_unverified CHECK (is_unverified = 1 OR is_unofficial_simulation = 0) ENFORCED,
    CONSTRAINT ck_ai_assistance_json CHECK (candidate_result_json IS NULL OR JSON_VALID(candidate_result_json)) ENFORCED
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
