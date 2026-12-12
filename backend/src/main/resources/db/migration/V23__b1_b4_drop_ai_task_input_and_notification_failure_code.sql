-- T151 B-1/B-4: historical AI input text/hash disposal explicitly approved.
ALTER TABLE ai_task_input DROP CHECK ck_ai_task_input_sha256, DROP COLUMN input_summary, DROP COLUMN input_sha256;
ALTER TABLE notification DROP CHECK ck_notification_failure_state, DROP COLUMN failure_code;
