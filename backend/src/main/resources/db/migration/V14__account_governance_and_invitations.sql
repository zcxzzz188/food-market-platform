SET @has_must_change_password := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_account'
      AND COLUMN_NAME = 'must_change_password'
);
SET @sql_add_must_change_password := IF(
    @has_must_change_password = 0,
    'ALTER TABLE user_account ADD COLUMN must_change_password TINYINT(1) NOT NULL DEFAULT 0',
    'SELECT 1'
);
PREPARE stmt_v14_1 FROM @sql_add_must_change_password;
EXECUTE stmt_v14_1;
DEALLOCATE PREPARE stmt_v14_1;

SET @has_password_updated_at := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'user_account'
      AND COLUMN_NAME = 'password_updated_at'
);
SET @sql_add_password_updated_at := IF(
    @has_password_updated_at = 0,
    'ALTER TABLE user_account ADD COLUMN password_updated_at DATETIME(6) NULL',
    'SELECT 1'
);
PREPARE stmt_v14_2 FROM @sql_add_password_updated_at;
EXECUTE stmt_v14_2;
DEALLOCATE PREPARE stmt_v14_2;

CREATE TABLE IF NOT EXISTS organizer_member_invitation (
    invitation_id BIGINT NOT NULL AUTO_INCREMENT,
    invitation_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organizer_id BIGINT NOT NULL,
    invited_by_account_id BIGINT NOT NULL,
    target_account_id BIGINT NOT NULL,
    target_login_identifier VARCHAR(255) CHARACTER SET utf8mb4 NOT NULL,
    invite_code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    invitation_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PENDING',
    expires_at DATETIME(6) NOT NULL,
    accepted_at DATETIME(6) NULL,
    accepted_by_account_id BIGINT NULL,
    resulting_member_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (invitation_id),
    UNIQUE KEY uq_org_invitation_ref (invitation_ref),
    UNIQUE KEY uq_org_invitation_code_hash (invite_code_hash),
    KEY ix_org_invitation_organizer (organizer_id, created_at),
    KEY ix_org_invitation_target (target_account_id, invitation_status_code, expires_at),
    CONSTRAINT fk_org_inv_organizer FOREIGN KEY (organizer_id)
        REFERENCES organizer (organizer_id),
    CONSTRAINT fk_org_inv_invited_by FOREIGN KEY (invited_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_org_inv_target FOREIGN KEY (target_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT fk_org_inv_accepted_by FOREIGN KEY (accepted_by_account_id)
        REFERENCES user_account (account_id),
    CONSTRAINT ck_org_inv_ref_format
        CHECK (invitation_ref REGEXP '^inv_[0-9a-f]{32}$') ENFORCED,
    CONSTRAINT ck_org_inv_status
        CHECK (invitation_status_code IN ('PENDING', 'ACCEPTED', 'EXPIRED')) ENFORCED,
    CONSTRAINT ck_org_inv_time_order CHECK (expires_at > created_at) ENFORCED,
    CONSTRAINT ck_org_inv_accept_state CHECK (
        (invitation_status_code = 'ACCEPTED' AND accepted_at IS NOT NULL AND accepted_by_account_id IS NOT NULL)
        OR (invitation_status_code <> 'ACCEPTED' AND accepted_at IS NULL AND accepted_by_account_id IS NULL)
    ) ENFORCED,
    CONSTRAINT ck_org_inv_version CHECK (version >= 0) ENFORCED
) ENGINE=InnoDB;
