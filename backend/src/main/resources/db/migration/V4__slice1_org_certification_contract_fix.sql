-- Slice 1 forward migration: preserve V3 and align certification decision storage
-- with the approved three-value review contract.

ALTER TABLE organizer_certification_case
    DROP CHECK chk_org_cert_decision,
    MODIFY COLUMN decision_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD CONSTRAINT chk_org_cert_decision CHECK (
        decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')
    ) ENFORCED;
