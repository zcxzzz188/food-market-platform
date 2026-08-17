package com.zcx.service;

import com.zcx.domain.entity.audit.AuditLog;

/** 基于 MySQL 审计元数据的七日幂等窗口。 */
public interface IdempotencyGuard {

    Decision begin(String scope, String rawKey, String requestFingerprint);

    record Decision(String scope, String keyHash, String requestFingerprint,
                    boolean replayed, AuditLog previous) {
    }
}
