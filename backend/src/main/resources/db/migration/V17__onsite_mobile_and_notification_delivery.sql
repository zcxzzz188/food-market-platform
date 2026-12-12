-- V17: P-05 站内/邮件双通道触达、四态追踪与责任人失败跟进 + 账户联系邮箱设置
-- 不回改 V1–V16，不删除任何历史业务数据。

ALTER TABLE user_account
    ADD COLUMN contact_email VARCHAR(255) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN email_notification_enabled TINYINT(1) NOT NULL DEFAULT 1;

ALTER TABLE notification
    ADD COLUMN reach_state_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'DELIVERED',
    ADD COLUMN sent_at DATETIME(6) NULL,
    ADD COLUMN delivered_at DATETIME(6) NULL,
    ADD COLUMN confirmed_at DATETIME(6) NULL,
    ADD COLUMN confirm_note VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN action_path VARCHAR(255) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN due_at DATETIME(6) NULL,
    ADD COLUMN owner_account_id BIGINT NULL,
    ADD COLUMN followup_status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'NONE',
    ADD COLUMN followup_channel_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN followup_note VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    ADD COLUMN followup_by_account_id BIGINT NULL,
    ADD COLUMN followup_at DATETIME(6) NULL,
    ADD KEY ix_notification_followup (followup_status_code, organizer_id, market_id, created_at),
    ADD KEY ix_notification_owner (owner_account_id, followup_status_code),
    ADD CONSTRAINT fk_notification_owner FOREIGN KEY (owner_account_id)
        REFERENCES user_account (account_id),
    ADD CONSTRAINT fk_notification_followup_by FOREIGN KEY (followup_by_account_id)
        REFERENCES user_account (account_id),
    ADD CONSTRAINT ck_notification_reach_state CHECK (
        reach_state_code IN ('SENT', 'DELIVERED', 'READ', 'CONFIRMED', 'FAILED')
    ) ENFORCED,
    ADD CONSTRAINT ck_notification_followup_state CHECK (
        followup_status_code IN ('NONE', 'PENDING', 'RESOLVED')
    ) ENFORCED,
    ADD CONSTRAINT ck_notification_followup_channel CHECK (
        followup_channel_code IS NULL OR followup_channel_code IN ('MANUAL_CONTACT', 'TASK_CARD_FORWARDED', 'EMAIL_RETRIED')
    ) ENFORCED;

UPDATE notification
SET sent_at = COALESCE(sent_at, created_at),
    delivered_at = CASE
        WHEN delivery_state_code = 'AVAILABLE' THEN COALESCE(delivered_at, available_at)
        ELSE delivered_at
    END,
    reach_state_code = CASE
        WHEN delivery_state_code = 'DELIVERY_FAILED' THEN 'FAILED'
        WHEN read_at IS NOT NULL THEN 'READ'
        ELSE 'DELIVERED'
    END,
    followup_status_code = CASE
        WHEN delivery_state_code = 'DELIVERY_FAILED' THEN 'PENDING'
        ELSE 'NONE'
    END
WHERE sent_at IS NULL;

CREATE TABLE IF NOT EXISTS notification_channel_delivery (
    channel_delivery_id BIGINT NOT NULL AUTO_INCREMENT,
    delivery_ref VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    notification_id BIGINT NOT NULL,
    channel_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    recipient_address VARCHAR(255) CHARACTER SET utf8mb4 NULL,
    status_code VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attempt_count INT NOT NULL DEFAULT 1,
    provider_response VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    failure_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    failure_reason VARCHAR(500) CHARACTER SET utf8mb4 NULL,
    sent_at DATETIME(6) NOT NULL,
    delivered_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (channel_delivery_id),
    UNIQUE KEY uq_notif_channel_ref (delivery_ref),
    UNIQUE KEY uq_notif_channel (notification_id, channel_code),
    KEY ix_notif_channel_status (channel_code, status_code, updated_at),
    CONSTRAINT fk_notif_channel_notification FOREIGN KEY (notification_id)
        REFERENCES notification (notification_id),
    CONSTRAINT ck_notif_channel_ref_format CHECK (
        delivery_ref REGEXP '^ndlv_[0-9a-f]{32}$'
    ) ENFORCED,
    CONSTRAINT ck_notif_channel_code CHECK (
        channel_code IN ('IN_APP', 'EMAIL')
    ) ENFORCED,
    CONSTRAINT ck_notif_channel_status CHECK (
        status_code IN ('SENT', 'DELIVERED', 'FAILED')
    ) ENFORCED,
    CONSTRAINT ck_notif_channel_attempt CHECK (attempt_count >= 1) ENFORCED
) ENGINE=InnoDB;
