CREATE TABLE user_account (
    account_id BIGINT NOT NULL AUTO_INCREMENT,
    login_identifier VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    account_status_code VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_id),
    UNIQUE KEY uq_user_account_login_identifier (login_identifier),
    KEY ix_user_account_status_code (account_status_code)
) ENGINE=InnoDB;

CREATE TABLE business_role (
    role_id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    role_name VARCHAR(128) NOT NULL,
    is_effective BOOLEAN NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (role_id),
    UNIQUE KEY uq_business_role_role_code (role_code)
) ENGINE=InnoDB;

CREATE TABLE account_role (
    account_role_id BIGINT NOT NULL AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    effective_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (account_role_id),
    CONSTRAINT fk_account_role_account FOREIGN KEY (account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_account_role_role FOREIGN KEY (role_id) REFERENCES business_role (role_id),
    UNIQUE KEY uq_account_role_grant (account_id, role_id, effective_at),
    KEY ix_account_role_account_id (account_id)
) ENGINE=InnoDB;

INSERT INTO business_role (role_code, role_name, is_effective, created_at, updated_at) VALUES
    ('PLATFORM_ADMIN', '平台管理员', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('PLATFORM_CERT_REVIEWER', '平台认证审核员', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('ORGANIZER_ADMIN', '主办方管理员', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('ORGANIZER_STAFF', '主办方工作人员', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    ('FOOD_MERCHANT', '食品商户', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
