package com.zcx.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.RequestFingerprintService;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.entity.audit.IdempotencyRecord;
import com.zcx.mapper.audit.IdempotencyRecordMapper;
import com.zcx.service.impl.IdempotencyGuardImpl;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdempotencyGuardTest {
    @org.junit.jupiter.api.BeforeEach
    void transaction() { org.springframework.transaction.support.TransactionSynchronizationManager.setActualTransactionActive(true); }
    @org.junit.jupiter.api.AfterEach
    void clearTransaction() { org.springframework.transaction.support.TransactionSynchronizationManager.clear(); }


    @Test
    void returnsNewDecisionThenReplaysSameFingerprint() {
        IdempotencyRecordMapper mapper = mock(IdempotencyRecordMapper.class);
        RequestFingerprintService fingerprints = fingerprints();
        when(mapper.insertClaim(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(1);
        IdempotencyGuard guard = new IdempotencyGuardImpl(mapper, fingerprints);
        String rawRequest = "{\"kind\":\"DECIDE\",\"request\":{\"caseRef\":\"case_0123456789abcdef0123456789abcdef\"}}";
        when(mapper.find(org.mockito.ArgumentMatchers.eq("scope"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(null);
        IdempotencyGuard.Decision decision = guard.begin("scope", "key", rawRequest);
        assertFalse(decision.replayed());
        assertEquals(Sha256.hex("key"), decision.keyHash());
        assertEquals(fingerprints.fingerprint(rawRequest), decision.requestFingerprint());
        assertEquals(64, decision.requestFingerprint().length());
        assertTrue(decision.requestFingerprint().matches("[0-9a-f]{64}"));
        assertNotEquals(Sha256.hex("request-a"), Sha256.hex("request-b"));
    }

    @Test
    void replaysWhenRawRequestProducesTheSameNormalizedFingerprint() {
        IdempotencyRecordMapper mapper = mock(IdempotencyRecordMapper.class);
        String rawRequest = "{\"kind\":\"DECIDE\",\"request\":{\"caseRef\":\"case_0123456789abcdef0123456789abcdef\"}}";
        IdempotencyRecord previous = new IdempotencyRecord();
        previous.setStatusCode("COMPLETED");
        previous.setExpiresAt(LocalDateTime.now(java.time.ZoneOffset.UTC).plusDays(1));
        RequestFingerprintService fingerprints = fingerprints();
        previous.setRequestFingerprint(fingerprints.fingerprint(rawRequest));
        when(mapper.find(org.mockito.ArgumentMatchers.eq("scope"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(previous);

        IdempotencyGuard.Decision decision = new IdempotencyGuardImpl(mapper, fingerprints)
                .begin("scope", "key", rawRequest);

        assertTrue(decision.replayed());
        assertEquals(fingerprints.fingerprint(rawRequest), decision.requestFingerprint());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).insertClaim(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).lock(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void rejectsSameKeyWithDifferentRequestFingerprint() {
        IdempotencyRecordMapper mapper = mock(IdempotencyRecordMapper.class);
        IdempotencyRecord previous = new IdempotencyRecord();
        previous.setStatusCode("COMPLETED");
        previous.setExpiresAt(LocalDateTime.now(java.time.ZoneOffset.UTC).plusDays(1));
        previous.setRequestFingerprint(Sha256.hex("old"));
        when(mapper.find(org.mockito.ArgumentMatchers.eq("scope"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(previous);
        IdempotencyGuard guard = new IdempotencyGuardImpl(mapper, fingerprints());
        assertThrows(BusinessException.class,
                () -> guard.begin("scope", "key", "new"));
    }

    @Test
    void duplicateThatExpiresWhileWaitingReturnsConflictWithoutLockUpgrade() {
        IdempotencyRecordMapper mapper = mock(IdempotencyRecordMapper.class);
        IdempotencyRecord expired = new IdempotencyRecord();
        expired.setStatusCode("COMPLETED");
        expired.setExpiresAt(LocalDateTime.now(java.time.ZoneOffset.UTC).minusSeconds(1));
        when(mapper.share(org.mockito.ArgumentMatchers.eq("scope"), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(expired);
        BusinessException failure = assertThrows(BusinessException.class,
                () -> new IdempotencyGuardImpl(mapper, fingerprints()).begin("scope", "key", "request"));
        assertEquals("CONCURRENCY_CONFLICT", failure.getErrorCode().name());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).lock(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        org.mockito.Mockito.verify(mapper, org.mockito.Mockito.never()).refresh(
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void canonicalizesMapOrderAndNullWhileDifferentSemanticsProduceDifferentFingerprint() {
        RequestFingerprintService service = fingerprints();
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("optional", null);
        first.put("action", "CREATE");
        Map<String, Object> reordered = new LinkedHashMap<>();
        reordered.put("action", "CREATE");
        reordered.put("optional", null);

        assertEquals(service.fingerprint(first), service.fingerprint(reordered));
        assertNotEquals(service.fingerprint(first), service.fingerprint(Map.of("action", "UPDATE")));
    }

    private RequestFingerprintService fingerprints() {
        return new RequestFingerprintService(new ObjectMapper().findAndRegisterModules());
    }
}
