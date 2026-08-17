package com.zcx.service;

import com.zcx.common.ref.Sha256;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.service.impl.IdempotencyGuardImpl;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdempotencyGuardTest {

    @Test
    void returnsNewDecisionThenReplaysSameFingerprint() {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        IdempotencyGuard guard = new IdempotencyGuardImpl(mapper);
        when(mapper.selectRecentIdempotency(org.mockito.ArgumentMatchers.eq("scope"),
                org.mockito.ArgumentMatchers.eq(Sha256.hex("key")), org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(null);
        IdempotencyGuard.Decision decision = guard.begin("scope", "key", "fingerprint");
        assertFalse(decision.replayed());
        assertEquals(Sha256.hex("key"), decision.keyHash());
    }

    @Test
    void rejectsSameKeyWithDifferentRequestFingerprint() {
        AuditLogMapper mapper = mock(AuditLogMapper.class);
        AuditLog previous = new AuditLog();
        previous.setRequestFingerprint("old");
        when(mapper.selectRecentIdempotency(org.mockito.ArgumentMatchers.eq("scope"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(previous);
        IdempotencyGuard guard = new IdempotencyGuardImpl(mapper);
        assertThrows(com.zcx.common.exception.ApiException.class,
                () -> guard.begin("scope", "key", "new"));
    }
}
