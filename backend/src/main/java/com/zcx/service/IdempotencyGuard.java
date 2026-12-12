package com.zcx.service;

import com.zcx.domain.entity.audit.AuditLog;

/** 与业务事务共同提交的独立七日幂等窗口。 */
public interface IdempotencyGuard {

    Decision begin(String scope, String rawKey, Object requestSemantics);

    record Decision(String scope, String keyHash, String requestFingerprint,
                    boolean replayed, AuditLog previous) {
    }
}
