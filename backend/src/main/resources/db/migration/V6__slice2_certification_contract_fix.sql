-- Slice 2 前向修复：保留 AI 原始结果并追加人工修正历史；补齐文件所有权事实。
ALTER TABLE ai_assistance_result
    DROP INDEX uq_ai_assistance_result_task,
    ADD KEY ix_ai_assistance_result_task_history
        (ai_processing_task_id, generated_at, ai_assistance_result_id);

ALTER TABLE file_metadata
    ADD COLUMN owner_account_id BIGINT NULL AFTER file_metadata_id,
    ADD KEY ix_file_metadata_owner (owner_account_id, lifecycle_status_code, file_metadata_id),
    ADD CONSTRAINT fk_file_metadata_owner
        FOREIGN KEY (owner_account_id) REFERENCES user_account (account_id);
