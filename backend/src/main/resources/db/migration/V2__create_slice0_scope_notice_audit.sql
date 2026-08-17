ALTER TABLE user_account
    ADD COLUMN account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL;

UPDATE user_account
SET account_ref = CONCAT('acct_', LOWER(HEX(RANDOM_BYTES(16))))
WHERE account_ref IS NULL;

ALTER TABLE user_account
    MODIFY COLUMN account_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    ADD UNIQUE KEY uq_user_account_account_ref (account_ref),
    ADD CONSTRAINT ck_user_account_account_ref_format
        CHECK (account_ref REGEXP '^acct_[0-9a-f]{32}$') ENFORCED;

ALTER TABLE account_role
    ADD KEY ix_account_role_account_effective (account_id, effective_at, revoked_at, role_id);

CREATE TABLE organizer (
    organizer_id BIGINT NOT NULL AUTO_INCREMENT,
    organizer_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    display_name VARCHAR(200) CHARACTER SET utf8mb4 NOT NULL,
    created_by_account_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (organizer_id),
    UNIQUE KEY uq_organizer_ref (organizer_ref),
    KEY ix_organizer_created_by (created_by_account_id),
    CONSTRAINT fk_organizer_created_by FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_organizer_ref_format
        CHECK (organizer_ref REGEXP '^org_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_organizer_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT ck_organizer_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE food_market (
    market_id BIGINT NOT NULL AUTO_INCREMENT,
    market_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_id BIGINT NOT NULL,
    display_name VARCHAR(200) CHARACTER SET utf8mb4 NOT NULL,
    created_by_account_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (market_id),
    UNIQUE KEY uq_food_market_ref (market_ref),
    UNIQUE KEY uq_food_market_id_organizer (market_id, organizer_id),
    KEY ix_market_organizer (organizer_id),
    KEY ix_market_created_by (created_by_account_id),
    CONSTRAINT fk_food_market_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_food_market_created_by FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_food_market_ref_format
        CHECK (market_ref REGEXP '^mkt_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_food_market_version CHECK (version >= 0) ENFORCED,
    CONSTRAINT ck_food_market_time_order CHECK (created_at <= updated_at) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE auth_refresh_token (
    auth_refresh_token_id BIGINT NOT NULL AUTO_INCREMENT,
    token_jti VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    token_family_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    account_id BIGINT NOT NULL,
    issued_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    replaced_by_token_jti VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    revoke_reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (auth_refresh_token_id),
    UNIQUE KEY uq_auth_refresh_jti (token_jti),
    UNIQUE KEY uq_auth_refresh_hash (token_hash),
    KEY ix_auth_refresh_family (token_family_ref, revoked_at, expires_at),
    KEY ix_auth_refresh_account (account_id, issued_at),
    CONSTRAINT fk_auth_refresh_account FOREIGN KEY (account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_auth_refresh_jti_format
        CHECK (token_jti REGEXP '^jti_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_auth_refresh_family_format
        CHECK (token_family_ref REGEXP '^fam_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_auth_refresh_time_order CHECK (issued_at < expires_at) ENFORCED,
    CONSTRAINT ck_auth_refresh_revoke_order
        CHECK (revoked_at IS NULL OR revoked_at >= issued_at) ENFORCED,
    CONSTRAINT ck_auth_refresh_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE organizer_member (
    organizer_member_id BIGINT NOT NULL AUTO_INCREMENT,
    member_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_id BIGINT NOT NULL,
    account_id BIGINT NOT NULL,
    effective_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    revoked_at DATETIME(6) NULL,
    is_current BOOLEAN NOT NULL DEFAULT TRUE,
    current_unique_marker TINYINT GENERATED ALWAYS AS
        (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED,
    version BIGINT NOT NULL DEFAULT 0,
    granted_by_account_id BIGINT NOT NULL,
    revoked_by_account_id BIGINT NULL,
    revocation_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (organizer_member_id),
    UNIQUE KEY uq_member_ref (member_ref),
    UNIQUE KEY uq_member_current (organizer_id, account_id, current_unique_marker),
    UNIQUE KEY uq_member_identity (organizer_member_id, organizer_id),
    KEY ix_member_organizer_account (organizer_id, account_id, is_current, effective_at),
    KEY ix_member_account (account_id, is_current, effective_at),
    CONSTRAINT fk_member_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_member_account FOREIGN KEY (account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_member_granted_by FOREIGN KEY (granted_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_member_revoked_by FOREIGN KEY (revoked_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_member_ref_format
        CHECK (member_ref REGEXP '^mem_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_member_time_order
        CHECK (expires_at IS NULL OR expires_at > effective_at) ENFORCED,
    CONSTRAINT ck_member_revoke_order
        CHECK (revoked_at IS NULL OR revoked_at >= effective_at) ENFORCED,
    CONSTRAINT ck_member_current_state
        CHECK (is_current = FALSE OR revoked_at IS NULL) ENFORCED,
    CONSTRAINT ck_member_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE market_authorization (
    market_authorization_id BIGINT NOT NULL AUTO_INCREMENT,
    authorization_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_id BIGINT NOT NULL,
    market_id BIGINT NOT NULL,
    organizer_member_id BIGINT NOT NULL,
    authorization_scope_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    effective_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NULL,
    revoked_at DATETIME(6) NULL,
    is_current BOOLEAN NOT NULL DEFAULT TRUE,
    current_unique_marker TINYINT GENERATED ALWAYS AS
        (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED,
    version BIGINT NOT NULL DEFAULT 0,
    granted_by_account_id BIGINT NOT NULL,
    revoked_by_account_id BIGINT NULL,
    revocation_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (market_authorization_id),
    UNIQUE KEY uq_market_authorization_ref (authorization_ref),
    UNIQUE KEY uq_market_auth_current
        (market_id, organizer_member_id, authorization_scope_code, current_unique_marker),
    KEY ix_market_auth_scope (organizer_id, market_id, is_current, effective_at),
    KEY ix_market_auth_member (organizer_member_id, is_current, effective_at),
    CONSTRAINT fk_market_auth_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_market_auth_market FOREIGN KEY (market_id, organizer_id)
        REFERENCES food_market (market_id, organizer_id),
    CONSTRAINT fk_market_auth_member FOREIGN KEY (organizer_member_id, organizer_id)
        REFERENCES organizer_member (organizer_member_id, organizer_id),
    CONSTRAINT fk_market_auth_granted_by FOREIGN KEY (granted_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_market_auth_revoked_by FOREIGN KEY (revoked_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_market_auth_ref_format
        CHECK (authorization_ref REGEXP '^authz_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_market_auth_scope_code CHECK
        (authorization_scope_code IN ('APPLICATION_REVIEW_ASSIST', 'ONSITE_OPERATION_ASSIST')) ENFORCED,
    CONSTRAINT ck_market_auth_time_order
        CHECK (expires_at IS NULL OR expires_at > effective_at) ENFORCED,
    CONSTRAINT ck_market_auth_revoke_order
        CHECK (revoked_at IS NULL OR revoked_at >= effective_at) ENFORCED,
    CONSTRAINT ck_market_auth_current_state
        CHECK (is_current = FALSE OR revoked_at IS NULL) ENFORCED,
    CONSTRAINT ck_market_auth_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE activity_reviewer_assignment (
    assignment_id BIGINT NOT NULL AUTO_INCREMENT,
    assignment_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_id BIGINT NOT NULL,
    market_id BIGINT NOT NULL,
    organizer_member_id BIGINT NOT NULL,
    assigned_at DATETIME(6) NOT NULL,
    ended_at DATETIME(6) NULL,
    is_current BOOLEAN NOT NULL DEFAULT TRUE,
    current_unique_marker TINYINT GENERATED ALWAYS AS
        (CASE WHEN is_current = TRUE THEN 1 ELSE NULL END) STORED,
    version BIGINT NOT NULL DEFAULT 0,
    assigned_by_account_id BIGINT NOT NULL,
    change_reason VARCHAR(500) CHARACTER SET utf8mb4 NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (assignment_id),
    UNIQUE KEY uq_assignment_ref (assignment_ref),
    UNIQUE KEY uq_assignment_current (market_id, current_unique_marker),
    KEY ix_reviewer_assignment_scope (organizer_id, market_id, is_current),
    KEY ix_reviewer_assignment_member (organizer_member_id, assigned_at),
    CONSTRAINT fk_assignment_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_assignment_market FOREIGN KEY (market_id, organizer_id)
        REFERENCES food_market (market_id, organizer_id),
    CONSTRAINT fk_assignment_member FOREIGN KEY (organizer_member_id, organizer_id)
        REFERENCES organizer_member (organizer_member_id, organizer_id),
    CONSTRAINT fk_assignment_assigned_by FOREIGN KEY (assigned_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_assignment_ref_format
        CHECK (assignment_ref REGEXP '^asg_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_assignment_time_order
        CHECK (ended_at IS NULL OR ended_at >= assigned_at) ENFORCED,
    CONSTRAINT ck_assignment_current_state
        CHECK (is_current = FALSE OR ended_at IS NULL) ENFORCED,
    CONSTRAINT ck_assignment_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE notification (
    notification_id BIGINT NOT NULL AUTO_INCREMENT,
    notification_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    recipient_account_id BIGINT NOT NULL,
    organizer_id BIGINT NULL,
    market_id BIGINT NULL,
    source_event_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    notification_type_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(200) CHARACTER SET utf8mb4 NOT NULL,
    summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    available_at DATETIME(6) NOT NULL,
    read_at DATETIME(6) NULL,
    delivery_state_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'AVAILABLE',
    failure_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_by_account_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (notification_id),
    UNIQUE KEY uq_notification_ref (notification_ref),
    UNIQUE KEY uq_notification_event
        (recipient_account_id, notification_type_code, source_event_key),
    KEY ix_notification_recipient_read (recipient_account_id, read_at, available_at),
    KEY ix_notification_scope (organizer_id, market_id, available_at),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_notification_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_notification_market FOREIGN KEY (market_id, organizer_id)
        REFERENCES food_market (market_id, organizer_id),
    CONSTRAINT fk_notification_created_by FOREIGN KEY (created_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_notification_ref_format
        CHECK (notification_ref REGEXP '^notif_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_notification_scope_pair
        CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED,
    CONSTRAINT ck_notification_delivery_state
        CHECK (delivery_state_code IN ('AVAILABLE', 'DELIVERY_FAILED')) ENFORCED,
    CONSTRAINT ck_notification_failure_state CHECK
        ((delivery_state_code = 'AVAILABLE' AND failure_code IS NULL)
            OR (delivery_state_code = 'DELIVERY_FAILED' AND failure_code IS NOT NULL)) ENFORCED,
    CONSTRAINT ck_notification_read_time
        CHECK (read_at IS NULL OR read_at >= available_at) ENFORCED,
    CONSTRAINT ck_notification_time_order CHECK (created_at <= updated_at) ENFORCED,
    CONSTRAINT ck_notification_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE todo_item (
    todo_item_id BIGINT NOT NULL AUTO_INCREMENT,
    todo_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    assignee_account_id BIGINT NOT NULL,
    organizer_id BIGINT NULL,
    market_id BIGINT NULL,
    source_event_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    todo_type_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    todo_state_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PENDING',
    title VARCHAR(200) CHARACTER SET utf8mb4 NOT NULL,
    summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    due_at DATETIME(6) NULL,
    acknowledged_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    completed_by_account_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (todo_item_id),
    UNIQUE KEY uq_todo_ref (todo_ref),
    UNIQUE KEY uq_todo_event (assignee_account_id, todo_type_code, source_event_key),
    KEY ix_todo_assignee_state_due (assignee_account_id, todo_state_code, due_at),
    KEY ix_todo_scope_state (organizer_id, market_id, todo_state_code),
    CONSTRAINT fk_todo_assignee FOREIGN KEY (assignee_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_todo_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_todo_market FOREIGN KEY (market_id, organizer_id)
        REFERENCES food_market (market_id, organizer_id),
    CONSTRAINT fk_todo_completed_by FOREIGN KEY (completed_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_todo_ref_format CHECK (todo_ref REGEXP '^todo_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_todo_scope_pair CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED,
    CONSTRAINT ck_todo_state
        CHECK (todo_state_code IN ('PENDING', 'COMPLETED', 'TRANSFERRED')) ENFORCED,
    CONSTRAINT ck_todo_completion_state CHECK
        ((todo_state_code = 'COMPLETED' AND completed_at IS NOT NULL)
            OR (todo_state_code <> 'COMPLETED' AND completed_at IS NULL)) ENFORCED,
    CONSTRAINT ck_todo_completion_time
        CHECK (completed_at IS NULL OR completed_at >= created_at) ENFORCED,
    CONSTRAINT ck_todo_time_order CHECK (created_at <= updated_at) ENFORCED,
    CONSTRAINT ck_todo_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;

CREATE TABLE audit_log (
    audit_log_id BIGINT NOT NULL AUTO_INCREMENT,
    audit_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_kind_code VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id BIGINT NULL,
    actor_role_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    organizer_id BIGINT NULL,
    market_id BIGINT NULL,
    action_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    target_type_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    target_ref VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    result_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    reason_summary VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    request_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    idempotency_scope VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    idempotency_key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    request_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    result_resource_type VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    result_resource_ref VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (audit_log_id),
    UNIQUE KEY uq_audit_ref (audit_ref),
    UNIQUE KEY uq_audit_event_key (event_key),
    UNIQUE KEY uq_audit_idempotency (idempotency_scope, idempotency_key_hash),
    KEY ix_audit_target_time (target_type_code, target_ref, occurred_at),
    KEY ix_audit_scope_time (organizer_id, market_id, occurred_at),
    KEY ix_audit_actor_time (actor_account_id, occurred_at),
    KEY ix_audit_result_time (result_code, occurred_at),
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_audit_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_audit_market FOREIGN KEY (market_id, organizer_id)
        REFERENCES food_market (market_id, organizer_id),
    CONSTRAINT ck_audit_ref_format CHECK (audit_ref REGEXP '^aud_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_audit_actor_kind
        CHECK (actor_kind_code IN ('HUMAN', 'SYSTEM', 'AI')) ENFORCED,
    CONSTRAINT ck_audit_scope_pair CHECK (market_id IS NULL OR organizer_id IS NOT NULL) ENFORCED,
    CONSTRAINT ck_audit_event_time CHECK (occurred_at <= created_at) ENFORCED,
    CONSTRAINT ck_audit_idempotency_pair CHECK
        ((idempotency_scope IS NULL AND idempotency_key_hash IS NULL)
            OR (idempotency_scope IS NOT NULL AND idempotency_key_hash IS NOT NULL)) ENFORCED
) ENGINE=InnoDB;
