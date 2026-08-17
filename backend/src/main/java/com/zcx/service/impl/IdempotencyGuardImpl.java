package com.zcx.service.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.service.IdempotencyGuard;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;

/** 原始 Idempotency-Key 不落库，MySQL 只保存 SHA-256 和请求语义指纹。 */
@Service
@Lazy
public class IdempotencyGuardImpl implements IdempotencyGuard {

    private final AuditLogMapper auditLogMapper;

    public IdempotencyGuardImpl(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public Decision begin(String scope, String rawKey, String requestFingerprint) {
        if (rawKey == null || rawKey.isBlank() || rawKey.length() > 128) {
            throw ApiExceptions.validation("Idempotency-Key 无效。");
        }
        String keyHash = Sha256.hex(rawKey);
        AuditLog previous = auditLogMapper.selectRecentIdempotency(scope, keyHash,
                LocalDateTime.now().minusDays(7));
        if (previous == null) {
            return new Decision(scope, keyHash, requestFingerprint, false, null);
        }
        if (!requestFingerprint.equals(previous.getRequestFingerprint())) {
            throw ApiExceptions.conflict("IDEMPOTENCY_KEY_CONFLICT");
        }
        return new Decision(scope, keyHash, requestFingerprint, true, previous);
    }
}
