package com.zcx.service.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.Sha256;
import com.zcx.common.ref.RequestFingerprintService;
import com.zcx.domain.entity.audit.IdempotencyRecord;
import com.zcx.mapper.audit.IdempotencyRecordMapper;
import com.zcx.service.IdempotencyGuard;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;

/** 原始 Idempotency-Key 不落库，MySQL 只保存 SHA-256 和请求语义指纹。 */
@Service
@Lazy
public class IdempotencyGuardImpl implements IdempotencyGuard {

    private final IdempotencyRecordMapper recordMapper;
    private final RequestFingerprintService requestFingerprintService;

    public IdempotencyGuardImpl(IdempotencyRecordMapper recordMapper,
                                RequestFingerprintService requestFingerprintService) {
        this.recordMapper = recordMapper;
        this.requestFingerprintService = requestFingerprintService;
    }

    @Override
    public Decision begin(String scope, String rawKey, Object requestSemantics) {
        if (rawKey == null || rawKey.isBlank() || rawKey.length() > 128) {
            throw ApiExceptions.validation("Idempotency-Key 无效。");
        }
        String keyHash = Sha256.hex(rawKey);
        String normalizedFingerprint = requestFingerprintService.fingerprint(requestSemantics);
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Idempotency claim requires the business transaction");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        IdempotencyRecord previous = recordMapper.find(scope, keyHash);
        if (previous != null) {
            if (!previous.getExpiresAt().isAfter(now)) {
                // Acquire X directly; never upgrade the S lock taken by a duplicate INSERT IGNORE.
                previous = recordMapper.lock(scope, keyHash);
                now = LocalDateTime.now(ZoneOffset.UTC);
                if (previous != null && !previous.getExpiresAt().isAfter(now)) {
                    if (recordMapper.refresh(scope, keyHash, normalizedFingerprint, now) != 1) {
                        throw ApiExceptions.concurrencyConflict();
                    }
                    return claim(scope, keyHash, normalizedFingerprint);
                }
                return replay(scope, keyHash, normalizedFingerprint, previous);
            }
            if ("COMPLETED".equals(previous.getStatusCode())) {
                return replay(scope, keyHash, normalizedFingerprint, previous);
            }
        }
        if (recordMapper.insertClaim(scope, keyHash, normalizedFingerprint, now) == 1) {
            return claim(scope, keyHash, normalizedFingerprint);
        }
        return replay(scope, keyHash, normalizedFingerprint, recordMapper.share(scope, keyHash));
    }

    private Decision replay(String scope, String keyHash, String fingerprint, IdempotencyRecord previous) {
        if (previous == null || !previous.getExpiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))
                || !"COMPLETED".equals(previous.getStatusCode())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (!Objects.equals(fingerprint, previous.getRequestFingerprint())) {
            throw ApiExceptions.conflict("IDEMPOTENCY_KEY_CONFLICT");
        }
        return new Decision(scope, keyHash, fingerprint, true, previous.previousAudit());
    }

    private Decision claim(String scope, String keyHash, String fingerprint) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void beforeCommit(boolean readOnly) {
                            // Rejections that intentionally commit reconciliation facts have no completed request.
                            recordMapper.discardIncomplete(scope, keyHash);
                        }
                    });
        }
        return new Decision(scope, keyHash, fingerprint, false, null);
    }

}
