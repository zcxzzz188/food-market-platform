-- T151 B-3: move existing object metadata to the common file registry.
INSERT INTO file_metadata(owner_account_id,object_ref,object_key,object_mime,object_size_bytes,object_sha256,lifecycle_status_code,created_at,updated_at,version)
SELECT u.account_id,m.object_ref,m.object_ref,m.object_mime,m.object_size_bytes,LOWER(m.object_sha256),'BOUND',m.submitted_at,m.submitted_at,0
FROM organizer_certification_material m JOIN user_account u ON u.account_ref=m.submitted_by_account_ref
LEFT JOIN file_metadata f ON f.object_ref=m.object_ref WHERE m.object_ref IS NOT NULL AND f.file_metadata_id IS NULL;
ALTER TABLE organizer_certification_material ADD COLUMN file_metadata_id BIGINT NULL AFTER material_version;
UPDATE organizer_certification_material m JOIN file_metadata f ON f.object_ref=m.object_ref SET m.file_metadata_id=f.file_metadata_id WHERE m.object_ref IS NOT NULL;
ALTER TABLE organizer_certification_material
    DROP CHECK chk_org_cert_material_object_metadata,
    DROP CHECK chk_org_cert_material_object_ref,
    DROP CHECK chk_org_cert_material_sha256,
    DROP COLUMN object_ref, DROP COLUMN object_sha256, DROP COLUMN object_mime, DROP COLUMN object_size_bytes,
    ADD KEY idx_org_cert_material_file(file_metadata_id),
    ADD CONSTRAINT fk_org_cert_material_file_metadata FOREIGN KEY(file_metadata_id) REFERENCES file_metadata(file_metadata_id);
