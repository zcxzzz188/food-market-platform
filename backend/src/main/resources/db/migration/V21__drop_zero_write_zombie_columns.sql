-- T148 A-3: execute only after all five candidate columns are verified entirely NULL.
ALTER TABLE merchant_certification_review
    DROP CHECK ck_merchant_review_due_close,
    DROP COLUMN rectification_closed_at;
ALTER TABLE merchant_material_structured_field DROP COLUMN ai_original_value_summary;
ALTER TABLE ai_assistance_result
    DROP COLUMN uncertainty_summary,
    DROP COLUMN conflict_summary,
    DROP COLUMN risk_summary;
