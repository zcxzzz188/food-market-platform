-- T148 A-4: preflight verifies every non-NULL hash equals SHA2(field_value_summary, 256).
ALTER TABLE merchant_material_structured_field
    DROP CHECK ck_merchant_structured_sha256,
    DROP COLUMN field_value_sha256;
