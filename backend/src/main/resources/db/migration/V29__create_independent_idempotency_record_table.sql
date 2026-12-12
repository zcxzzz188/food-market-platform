CREATE TABLE idempotency_record (
    idempotency_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    idempotency_scope VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status_code VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'IN_PROGRESS',
    result_resource_type VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    result_resource_ref VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    audit_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    completed_at DATETIME(6) NULL,
    UNIQUE KEY uq_idempotency_scope_key (idempotency_scope,idempotency_key_hash),
    KEY ix_idempotency_expires (expires_at),
    CONSTRAINT ck_idempotency_key_hash CHECK (REGEXP_LIKE(idempotency_key_hash,'^[0-9a-f]{64}$')),
    CONSTRAINT ck_idempotency_fingerprint CHECK (REGEXP_LIKE(request_fingerprint,'^[0-9a-f]{64}$')),
    CONSTRAINT ck_idempotency_status CHECK (status_code IN ('IN_PROGRESS','COMPLETED')),
    CONSTRAINT ck_idempotency_window CHECK (created_at < expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Preserve every historical key and its original window; expired keys can be reused in place.
INSERT INTO idempotency_record (idempotency_scope,idempotency_key_hash,request_fingerprint,status_code,
    result_resource_type,result_resource_ref,audit_ref,created_at,expires_at,completed_at)
SELECT idempotency_scope,idempotency_key_hash,request_fingerprint,'COMPLETED',
    result_resource_type,result_resource_ref,audit_ref,created_at,DATE_ADD(created_at,INTERVAL 7 DAY),created_at
FROM audit_log WHERE idempotency_scope IS NOT NULL AND idempotency_key_hash IS NOT NULL;

ALTER TABLE audit_log DROP INDEX uq_audit_idempotency,
    ADD INDEX ix_audit_idempotency (idempotency_scope,idempotency_key_hash);
