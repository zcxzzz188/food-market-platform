-- T151 B-7A: physical unification only; preserve separate kind/ref/version and one-way gates.
CREATE TABLE merchant_certification (
    certification_id                         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '内部认证主键',
    certification_ref                        VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '对外认证引用（scert_* / qcert_*）',
    merchant_id                              BIGINT       NOT NULL COMMENT '所属商户主键',
    cert_kind_code                           VARCHAR(16)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '认证轨类型：SUBJECT / QUALIFICATION',
    certification_version                    BIGINT       NOT NULL COMMENT '轨内单调版本号（主体/资质各自独立递增）',
    current_marker                           TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '当前轨有效版本标记：1当前/0历史',
    current_slot                             TINYINT(1)   GENERATED ALWAYS AS (CASE WHEN current_marker = 1 THEN 1 ELSE NULL END) STORED COMMENT '当前轨唯一槽位（配合merchant_id+cert_kind_code保证双轨独立唯一当前行）',
    current_effect_status_code               VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '当前效力态：NOT_SUBMITTED/APPROVED_VALID/REJECTED/INVALIDATED',
    process_kind_code                        VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '当前办理类型：FIRST/CORRECTION/NORMAL_UPDATE/REAUTHENTICATION',
    origin_process_kind_code                 VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '原始发起类型',
    process_status_code                      VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '办理进度：IN_REVIEW/CORRECTION_REQUIRED/CLOSED',
    decision_code                            VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '结论码：CORRECTION_REQUIRED/APPROVED/REJECTED',
    decision_reason                          VARCHAR(500) NULL COMMENT '审核结论说明',
    decided_by_account_id                    BIGINT       NULL COMMENT '审核决定账户主键',
    decided_at                               DATETIME(6)  NULL COMMENT '审核决定时间',
    invalidation_reason_code                 VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '失效原因：EXPIRED/REVOKED/SUBSTANTIVE_CHANGE',
    effective_at                             DATETIME(6)  NULL COMMENT '效力生效时间',
    expires_at                               DATETIME(6)  NULL COMMENT '效力到期时间',
    subject_applicability_gate_code          VARCHAR(40)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'CLEAR' COMMENT '仅QUALIFICATION轨使用：主体失效单向联动门禁态',
    subject_gate_changed_at                  DATETIME(6)  NULL COMMENT '仅QUALIFICATION轨使用：门禁最近变更时间',
    subject_gate_reason_code                 VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL COMMENT '仅QUALIFICATION轨使用：门禁变更原因码',
    subject_gate_subject_certification_version BIGINT     NULL COMMENT '仅QUALIFICATION轨使用：触发门禁的主体认证版本号',
    subject_gate_last_reviewed_at            DATETIME(6)  NULL COMMENT '仅QUALIFICATION轨使用：人工复核清除门禁时间',
    subject_gate_last_reviewed_by_account_id BIGINT       NULL COMMENT '仅QUALIFICATION轨使用：人工复核清除门禁审核员',
    created_at                               DATETIME(6)  NOT NULL COMMENT '创建时间',
    updated_at                               DATETIME(6)  NOT NULL COMMENT '更新时间',
    version                                  BIGINT       NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    PRIMARY KEY (certification_id),
    UNIQUE KEY uq_merchant_cert_ref (certification_ref),
    UNIQUE KEY uq_merchant_cert_current (merchant_id, cert_kind_code, current_slot),
    UNIQUE KEY uq_merchant_cert_version (merchant_id, cert_kind_code, certification_version),
    KEY ix_merchant_cert_kind_status (cert_kind_code, current_effect_status_code, process_status_code, updated_at),
    KEY ix_merchant_cert_gate (cert_kind_code, subject_applicability_gate_code, subject_gate_changed_at),
    KEY fk_merchant_cert_decider (decided_by_account_id),
    KEY fk_merchant_cert_gate_reviewer (subject_gate_last_reviewed_by_account_id),
    CONSTRAINT fk_merchant_cert_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (merchant_id),
    CONSTRAINT fk_merchant_cert_decider FOREIGN KEY (decided_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT fk_merchant_cert_gate_reviewer FOREIGN KEY (subject_gate_last_reviewed_by_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_cert_kind CHECK (cert_kind_code IN ('SUBJECT', 'QUALIFICATION')),
    CONSTRAINT ck_merchant_cert_ref_format CHECK (
        (cert_kind_code = 'SUBJECT' AND REGEXP_LIKE(certification_ref, '^scert_[0-9a-f]{32}$'))
        OR (cert_kind_code = 'QUALIFICATION' AND REGEXP_LIKE(certification_ref, '^qcert_[0-9a-f]{32}$'))
    ),
    CONSTRAINT ck_merchant_cert_current_marker CHECK (current_marker IN (0, 1)),
    CONSTRAINT ck_merchant_cert_effect CHECK (current_effect_status_code IN ('NOT_SUBMITTED', 'APPROVED_VALID', 'REJECTED', 'INVALIDATED')),
    CONSTRAINT ck_merchant_cert_process_kind CHECK (process_kind_code IN ('FIRST', 'CORRECTION', 'NORMAL_UPDATE', 'REAUTHENTICATION')),
    CONSTRAINT ck_merchant_cert_origin_process_kind CHECK (origin_process_kind_code IS NULL OR origin_process_kind_code IN ('FIRST', 'NORMAL_UPDATE', 'REAUTHENTICATION')),
    CONSTRAINT ck_merchant_cert_process_status CHECK (process_status_code IN ('IN_REVIEW', 'CORRECTION_REQUIRED', 'CLOSED')),
    CONSTRAINT ck_merchant_cert_decision CHECK (decision_code IS NULL OR decision_code IN ('CORRECTION_REQUIRED', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_merchant_cert_invalidation CHECK (invalidation_reason_code IS NULL OR invalidation_reason_code IN ('EXPIRED', 'REVOKED', 'SUBSTANTIVE_CHANGE')),
    CONSTRAINT ck_merchant_cert_gate CHECK (subject_applicability_gate_code IN ('CLEAR', 'SUBJECT_INVALID_SUSPENDED', 'SUBJECT_RECHECK_REQUIRED')),
    CONSTRAINT ck_merchant_cert_subject_gate_scope CHECK (
        cert_kind_code = 'QUALIFICATION'
        OR (
            subject_applicability_gate_code = 'CLEAR'
            AND subject_gate_changed_at IS NULL
            AND subject_gate_reason_code IS NULL
            AND subject_gate_subject_certification_version IS NULL
            AND subject_gate_last_reviewed_at IS NULL
            AND subject_gate_last_reviewed_by_account_id IS NULL
        )
    ),
    CONSTRAINT ck_merchant_cert_gate_details CHECK (
        (subject_applicability_gate_code = 'CLEAR'
            AND subject_gate_changed_at IS NULL
            AND subject_gate_reason_code IS NULL
            AND subject_gate_subject_certification_version IS NULL)
        OR (subject_applicability_gate_code <> 'CLEAR'
            AND subject_gate_changed_at IS NOT NULL
            AND subject_gate_reason_code IN ('SUBJECT_CERT_INVALIDATED', 'SUBJECT_CERT_RECOVERED_RECHECK_REQUIRED', 'MANUAL_RECHECK')
            AND subject_gate_subject_certification_version IS NOT NULL)
    ),
    CONSTRAINT ck_merchant_cert_gate_review CHECK (
        (subject_gate_last_reviewed_at IS NULL AND subject_gate_last_reviewed_by_account_id IS NULL)
        OR (subject_gate_last_reviewed_at IS NOT NULL AND subject_gate_last_reviewed_by_account_id IS NOT NULL)
    ),
    CONSTRAINT ck_merchant_cert_time_order CHECK (expires_at IS NULL OR effective_at IS NULL OR effective_at <= expires_at),
    CONSTRAINT ck_merchant_cert_row_time CHECK (created_at <= updated_at),
    CONSTRAINT ck_merchant_cert_version CHECK (certification_version > 0 AND version >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商户统一认证表（以cert_kind_code严格区分主体/资质双轨）';

CREATE TABLE merchant_certification_state_transition (
    transition_id        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '变迁主键（同时充当准入重检单调游标）',
    certification_id     BIGINT       NOT NULL COMMENT '关联商户认证主键',
    state_dimension_code VARCHAR(32)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'EFFECTIVENESS / PROCESSING_PROGRESS',
    from_state_code      VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_state_code        VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason_code          VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_account_id     BIGINT       NULL,
    request_id           VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
    occurred_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (transition_id),
    KEY ix_merchant_cert_transition (certification_id, transition_id),
    KEY fk_merchant_cert_transition_actor (actor_account_id),
    CONSTRAINT fk_merchant_cert_transition_cert FOREIGN KEY (certification_id) REFERENCES merchant_certification (certification_id),
    CONSTRAINT fk_merchant_cert_transition_actor FOREIGN KEY (actor_account_id) REFERENCES user_account (account_id),
    CONSTRAINT ck_merchant_cert_transition_dimension CHECK (state_dimension_code IN ('EFFECTIVENESS', 'PROCESSING_PROGRESS')),
    CONSTRAINT ck_merchant_cert_transition_change CHECK (from_state_code IS NULL OR from_state_code <> to_state_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='商户统一认证状态变迁记录';

INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decision_reason,decided_by_account_id,decided_at,invalidation_reason_code,effective_at,expires_at,created_at,updated_at,version,cert_kind_code) SELECT `subject_cert_ref`,`merchant_id`,`certification_version`,`current_marker`,`current_effect_status_code`,`process_kind_code`,`origin_process_kind_code`,`process_status_code`,`decision_code`,`decision_reason`,`decided_by_account_id`,`decided_at`,`invalidation_reason_code`,`effective_at`,`expires_at`,`created_at`,`updated_at`,`version`,'SUBJECT' FROM merchant_subject_certification ORDER BY subject_certification_id;
INSERT INTO merchant_certification(certification_ref,merchant_id,certification_version,current_marker,current_effect_status_code,process_kind_code,origin_process_kind_code,process_status_code,decision_code,decision_reason,decided_by_account_id,decided_at,invalidation_reason_code,effective_at,expires_at,subject_applicability_gate_code,subject_gate_changed_at,subject_gate_reason_code,subject_gate_subject_certification_version,subject_gate_last_reviewed_at,subject_gate_last_reviewed_by_account_id,created_at,updated_at,version,cert_kind_code) SELECT `qualification_cert_ref`,`merchant_id`,`certification_version`,`current_marker`,`current_effect_status_code`,`process_kind_code`,`origin_process_kind_code`,`process_status_code`,`decision_code`,`decision_reason`,`decided_by_account_id`,`decided_at`,`invalidation_reason_code`,`effective_at`,`expires_at`,`subject_applicability_gate_code`,`subject_gate_changed_at`,`subject_gate_reason_code`,`subject_gate_subject_certification_version`,`subject_gate_last_reviewed_at`,`subject_gate_last_reviewed_by_account_id`,`created_at`,`updated_at`,`version`,'QUALIFICATION' FROM merchant_qualification_certification ORDER BY qualification_certification_id;

SET @qual_offset = COALESCE((SELECT MAX(transition_id) FROM merchant_subject_certification_state_transition),0);
INSERT INTO merchant_certification_state_transition(transition_id,certification_id,state_dimension_code,from_state_code,to_state_code,reason_code,actor_account_id,request_id,occurred_at) SELECT t.transition_id,c.certification_id,t.state_dimension_code,t.from_state_code,t.to_state_code,t.reason_code,t.actor_account_id,t.request_id,t.occurred_at FROM merchant_subject_certification_state_transition t JOIN merchant_subject_certification p ON p.subject_certification_id=t.subject_certification_id JOIN merchant_certification c ON c.certification_ref=p.subject_cert_ref;
INSERT INTO merchant_certification_state_transition(transition_id,certification_id,state_dimension_code,from_state_code,to_state_code,reason_code,actor_account_id,request_id,occurred_at) SELECT t.transition_id+@qual_offset,c.certification_id,t.state_dimension_code,t.from_state_code,t.to_state_code,t.reason_code,t.actor_account_id,t.request_id,t.occurred_at FROM merchant_qualification_certification_state_transition t JOIN merchant_qualification_certification p ON p.qualification_certification_id=t.qualification_certification_id JOIN merchant_certification c ON c.certification_ref=p.qualification_cert_ref;
UPDATE activity_application SET qualification_cursor=qualification_cursor+@qual_offset WHERE qualification_cursor>0;
ALTER TABLE merchant_certification_material ADD COLUMN certification_id BIGINT NULL;
UPDATE merchant_certification_material t LEFT JOIN merchant_subject_certification s ON s.subject_certification_id=t.subject_certification_id LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id=t.qualification_certification_id JOIN merchant_certification c ON c.certification_ref=COALESCE(s.subject_cert_ref,q.qualification_cert_ref) SET t.certification_id=c.certification_id;
ALTER TABLE merchant_certification_material MODIFY COLUMN certification_id BIGINT NOT NULL, DROP CHECK ck_merchant_material_owner,DROP FOREIGN KEY fk_merchant_material_subject,DROP FOREIGN KEY fk_merchant_material_qualification,DROP INDEX uq_subject_material_version,DROP INDEX uq_qualification_material_version, DROP COLUMN subject_certification_id,DROP COLUMN qualification_certification_id,ADD UNIQUE KEY uq_merchant_material_version(certification_id,material_code,material_version),ADD CONSTRAINT fk_merchant_material_cert FOREIGN KEY(certification_id) REFERENCES merchant_certification(certification_id);
ALTER TABLE merchant_certification_review ADD COLUMN certification_id BIGINT NULL;
UPDATE merchant_certification_review t LEFT JOIN merchant_subject_certification s ON s.subject_certification_id=t.subject_certification_id LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id=t.qualification_certification_id JOIN merchant_certification c ON c.certification_ref=COALESCE(s.subject_cert_ref,q.qualification_cert_ref) SET t.certification_id=c.certification_id;
ALTER TABLE merchant_certification_review MODIFY COLUMN certification_id BIGINT NOT NULL, DROP CHECK ck_merchant_review_owner,DROP FOREIGN KEY fk_merchant_review_subject,DROP FOREIGN KEY fk_merchant_review_qualification,DROP INDEX ix_merchant_review_subject,DROP INDEX ix_merchant_review_qualification, DROP COLUMN subject_certification_id,DROP COLUMN qualification_certification_id,ADD KEY ix_merchant_review_cert(certification_id,created_at),ADD CONSTRAINT fk_merchant_review_cert FOREIGN KEY(certification_id) REFERENCES merchant_certification(certification_id);
ALTER TABLE ai_processing_task ADD COLUMN certification_id BIGINT NULL;
UPDATE ai_processing_task t LEFT JOIN merchant_subject_certification s ON s.subject_certification_id=t.subject_certification_id LEFT JOIN merchant_qualification_certification q ON q.qualification_certification_id=t.qualification_certification_id JOIN merchant_certification c ON c.certification_ref=COALESCE(s.subject_cert_ref,q.qualification_cert_ref) SET t.certification_id=c.certification_id;
ALTER TABLE ai_processing_task MODIFY COLUMN certification_id BIGINT NOT NULL, DROP CHECK ck_ai_task_owner,DROP FOREIGN KEY fk_ai_task_subject,DROP FOREIGN KEY fk_ai_task_qualification,DROP INDEX ix_ai_task_subject,DROP INDEX ix_ai_task_qualification, DROP COLUMN subject_certification_id,DROP COLUMN qualification_certification_id,ADD KEY ix_ai_task_cert(certification_id,task_status_code,created_at),ADD CONSTRAINT fk_ai_task_cert FOREIGN KEY(certification_id) REFERENCES merchant_certification(certification_id);
DROP TABLE merchant_subject_certification_state_transition;
DROP TABLE merchant_qualification_certification_state_transition;
DROP TABLE merchant_subject_certification;
DROP TABLE merchant_qualification_certification;
