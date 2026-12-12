package com.zcx.service;

import com.zcx.common.exception.BusinessException;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.impl.IdempotencyCleanupJob;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("it")
class IdempotencyRecordIT extends com.zcx.support.IsolatedTestDatabaseGuard {
    @Autowired IdempotencyGuard guard;
    @Autowired RequiredAuditService audit;
    @Autowired PlatformTransactionManager manager;
    @Autowired JdbcTemplate db;
    @Autowired IdempotencyCleanupJob cleanup;

    private boolean execute(String scope, String value) {
        return new TransactionTemplate(manager).execute(status -> {
            var decision = guard.begin(scope, "same-key", Map.of("value", value));
            if (!decision.replayed()) {
                audit.record(new AuditEvent("evt_" + UUID.randomUUID().toString().replace("-", ""),
                        "SYSTEM", null, null, null, null, "T157_IDEMPOTENCY", "ACCOUNT", null,
                        "SUCCESS", null, null, decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                        "MERCHANT", "mer_" + "a".repeat(32), LocalDateTime.now(ZoneOffset.UTC)));
            }
            return decision.replayed();
        });
    }

    @Test
    void concurrentDuplicateExecutesOnceAndConflictingPayloadIsRejected() throws Exception {
        String scope = "t157:" + UUID.randomUUID();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> call = () -> { start.await(); return execute(scope, "first"); };
            var a = pool.submit(call); var b = pool.submit(call); start.countDown();
            assertNotEquals(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
            assertTrue(execute(scope, "first"));
            var failure = assertThrows(BusinessException.class, () -> execute(scope, "different"));
            assertEquals("IDEMPOTENCY_KEY_CONFLICT", failure.getErrorCode().name());
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE idempotency_scope=?", Integer.class, scope));
            for (int round = 0; round < 10; round++) {
                String freshScope = "t158:new:" + UUID.randomUUID();
                assertEquals(1, concurrent(freshScope, "first", 3).stream().filter(replayed -> !replayed).count());
                assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE idempotency_scope=?", Integer.class, freshScope));
            }
        } finally { pool.shutdownNow(); }
    }

    @Test
    void simultaneousReplaysOfCompletedKeyDoNotDeadlock() throws Exception {
        String scope = "t157:" + UUID.randomUUID();
        assertFalse(execute(scope, "first"));
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 20; round++) {
                var start = new CountDownLatch(1);
                Callable<Boolean> replay = () -> {
                    start.await();
                    return execute(scope, "first");
                };
                var first = pool.submit(replay);
                var second = pool.submit(replay);
                start.countDown();
                assertTrue(first.get(30, TimeUnit.SECONDS));
                assertTrue(second.get(30, TimeUnit.SECONDS));
            }
            assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE idempotency_scope=?", Integer.class, scope));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void expiredKeyAcceptsDifferentAndSamePayloadWithoutAuditCollision() throws Exception {
        String scope = "t157:" + UUID.randomUUID();
        assertFalse(execute(scope, "first"));
        for (String value : List.of("changed", "changed")) {
            db.update("UPDATE idempotency_record SET created_at=UTC_TIMESTAMP(6)-INTERVAL 8 DAY,expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 HOUR WHERE idempotency_scope=?", scope);
            assertFalse(execute(scope, value));
            assertTrue(execute(scope, value));
        }
        for (int round = 0; round < 10; round++) {
            db.update("UPDATE idempotency_record SET created_at=UTC_TIMESTAMP(6)-INTERVAL 8 DAY,expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 HOUR WHERE idempotency_scope=?", scope);
            assertEquals(1, concurrent(scope, "expired-" + round, 2).stream().filter(replayed -> !replayed).count());
        }
        assertEquals(13, db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE idempotency_scope=?", Integer.class, scope));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_scope=?", Integer.class, scope));
    }

    private List<Boolean> concurrent(String scope, String value, int threads) throws Exception {
        var pool = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        try {
            var futures = new java.util.ArrayList<Future<Boolean>>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> { start.await(); return execute(scope, value); }));
            }
            start.countDown();
            var results = new java.util.ArrayList<Boolean>();
            for (var future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rollbackAndCommittedRejectionLeaveNoIncompleteClaimAndCleanupKeepsAudit() {
        String scope = "t157:" + UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(manager).execute(status -> {
            guard.begin(scope, "same-key", "rollback"); throw new IllegalStateException("rollback");
        }));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_scope=?", Integer.class, scope));
        new TransactionTemplate(manager).executeWithoutResult(status -> guard.begin(scope, "same-key", "committed-rejection"));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_scope=?", Integer.class, scope));
        execute(scope, "complete");
        db.update("UPDATE idempotency_record SET created_at=UTC_TIMESTAMP(6)-INTERVAL 10 DAY,expires_at=UTC_TIMESTAMP(6)-INTERVAL 2 DAY WHERE idempotency_scope=?", scope);
        cleanup.clean();
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM idempotency_record WHERE idempotency_scope=?", Integer.class, scope));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM audit_log WHERE idempotency_scope=?", Integer.class, scope));
    }
}
