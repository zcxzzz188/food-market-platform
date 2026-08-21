-- SHA-256 verifies object content; object_ref remains the unique object identity.
DROP INDEX uq_file_metadata_sha256 ON file_metadata;
CREATE INDEX idx_file_metadata_sha256 ON file_metadata (object_sha256);
