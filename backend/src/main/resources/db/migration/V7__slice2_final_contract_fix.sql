-- Slice 2 前向修复：保留认证补正前的原始处理语义。
ALTER TABLE merchant_subject_certification
    ADD COLUMN origin_process_kind_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL
        AFTER process_kind_code,
    ADD CONSTRAINT ck_subject_cert_origin_process_kind CHECK (
        origin_process_kind_code IS NULL
            OR origin_process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED;

ALTER TABLE merchant_qualification_certification
    ADD COLUMN origin_process_kind_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL
        AFTER process_kind_code,
    ADD CONSTRAINT ck_qualification_cert_origin_process_kind CHECK (
        origin_process_kind_code IS NULL
            OR origin_process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED;
