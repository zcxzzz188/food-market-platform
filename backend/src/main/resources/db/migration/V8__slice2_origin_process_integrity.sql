ALTER TABLE merchant_subject_certification
    DROP CHECK ck_subject_cert_origin_process_kind,
    ADD CONSTRAINT ck_subject_cert_origin_process_kind CHECK (
        origin_process_kind_code IS NULL
            OR origin_process_kind_code IN ('FIRST', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED;

ALTER TABLE merchant_qualification_certification
    DROP CHECK ck_qualification_cert_origin_process_kind,
    ADD CONSTRAINT ck_qualification_cert_origin_process_kind CHECK (
        origin_process_kind_code IS NULL
            OR origin_process_kind_code IN ('FIRST', 'NORMAL_UPDATE', 'REAUTHENTICATION')
    ) ENFORCED;
