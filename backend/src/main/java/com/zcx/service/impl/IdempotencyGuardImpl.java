package com.zcx.service.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.Sha256;
import com.zcx.common.ref.RequestFingerprintService;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.service.IdempotencyGuard;
import java.time.LocalDateTime;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;

/** 原始 Idempotency-Key 不落库，MySQL 只保存 SHA-256 和请求语义指纹。 */
@Service
@Lazy
public class IdempotencyGuardImpl implements IdempotencyGuard {

    private final AuditLogMapper auditLogMapper;
    private final RequestFingerprintService requestFingerprintService;

    public IdempotencyGuardImpl(AuditLogMapper auditLogMapper,
                                RequestFingerprintService requestFingerprintService) {
        this.auditLogMapper = auditLogMapper;
        this.requestFingerprintService = requestFingerprintService;
    }

    @Override
    public Decision begin(String scope, String rawKey, Object requestSemantics) {
        if (rawKey == null || rawKey.isBlank() || rawKey.length() > 128) {
            throw ApiExceptions.validation("Idempotency-Key 无效。");
        }
        String keyHash = Sha256.hex(rawKey);
        String normalizedFingerprint = requestFingerprintService.fingerprint(requestSemantics);
        AuditLog previous = auditLogMapper.selectRecentIdempotency(scope, keyHash,
                LocalDateTime.now().minusDays(7));
        if (previous == null) {
            return new Decision(scope, keyHash, normalizedFingerprint, false, null);
        }
        if (!Objects.equals(normalizedFingerprint, previous.getRequestFingerprint())) {
            throw ApiExceptions.conflict("IDEMPOTENCY_KEY_CONFLICT");
        }
        return new Decision(scope, keyHash, normalizedFingerprint, true, previous);
    }

}
