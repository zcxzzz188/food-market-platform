-- T151 B-7B: preserve independent organizer certification state/version on organizer.
INSERT INTO audit_log(audit_ref,event_key,actor_kind_code,action_code,target_type_code,target_ref,result_code,reason_summary,occurred_at,created_at)
SELECT CONCAT('aud_',MD5(CONCAT('t151_orphan_occ_',c.organizer_ref))),CONCAT('evt_t151_orphan_occ_',c.organizer_ref),'SYSTEM','HISTORICAL_ORPHAN_ARCHIVED','ORGANIZER_CERTIFICATION_CURRENT',c.organizer_ref,c.current_effect_status,CAST(JSON_ARRAY(c.`organizer_ref`,c.`current_effect_status`,c.`current_certification_ref`,c.`current_case_ref`,c.`current_valid_from`,c.`current_valid_until`,c.`process_kind`,c.`process_status`,c.`version`,c.`updated_at`) AS CHAR),c.updated_at,GREATEST(c.updated_at,UTC_TIMESTAMP(6))
FROM organizer_certification_current c WHERE NOT EXISTS(SELECT 1 FROM organizer o WHERE o.organizer_ref=c.organizer_ref);
ALTER TABLE organizer
    ADD COLUMN cert_effect_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'NOT_SUBMITTED',
    ADD COLUMN current_certification_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN current_case_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN cert_valid_from DATETIME(6) NULL,
    ADD COLUMN cert_valid_until DATETIME(6) NULL,
    ADD COLUMN cert_process_kind VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN cert_process_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN cert_version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    ADD COLUMN cert_updated_at DATETIME(6) NULL,
    ADD KEY ix_organizer_cert_status(cert_effect_status,cert_process_kind,cert_process_status),
    ADD CONSTRAINT chk_organizer_cert_effect_status CHECK(cert_effect_status IN ('NOT_SUBMITTED','APPROVED_VALID','REJECTED','INVALIDATED')),
    ADD CONSTRAINT chk_organizer_cert_version CHECK(cert_version>=0),
    ADD CONSTRAINT chk_organizer_cert_process_kind CHECK(cert_process_kind IS NULL OR cert_process_kind IN ('FIRST','CORRECTION','NORMAL_UPDATE','REAUTHENTICATION')),
    ADD CONSTRAINT chk_organizer_cert_process_status CHECK(cert_process_status IS NULL OR cert_process_status IN ('IN_REVIEW','CORRECTION_REQUIRED','CLOSED')),
    ADD CONSTRAINT chk_organizer_cert_process_pair CHECK((cert_process_kind IS NULL AND cert_process_status IS NULL) OR (cert_process_kind IS NOT NULL AND cert_process_status IS NOT NULL));
UPDATE organizer o JOIN organizer_certification_current c ON c.organizer_ref=o.organizer_ref SET o.cert_effect_status=c.current_effect_status,o.current_certification_ref=c.current_certification_ref,o.current_case_ref=c.current_case_ref,o.cert_valid_from=c.current_valid_from,o.cert_valid_until=c.current_valid_until,o.cert_process_kind=c.process_kind,o.cert_process_status=c.process_status,o.cert_version=c.version,o.cert_updated_at=c.updated_at;
DROP TABLE organizer_certification_current;
