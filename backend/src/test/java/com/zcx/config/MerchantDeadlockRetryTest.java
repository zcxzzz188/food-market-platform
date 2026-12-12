package com.zcx.config;

import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.merchant.impl.MerchantCertificationServiceImpl;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.NameMatchTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerchantDeadlockRetryTest {
    @Test
    void retriesOnlyAfterRollbackAndStartsFreshTransactions() {
        run(false);
    }

    @Test
    void stopsAfterTwoRetries() {
        run(true);
    }

    private void run(boolean exhausted) {
        var manager = new CountingManager();
        var target = mock(MerchantCertificationServiceImpl.class);
        var count = new AtomicInteger();
        when(target.reviewCertification(null, null, null, null)).thenAnswer(call -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            if (count.incrementAndGet() < 3 || exhausted) {
                throw new org.springframework.dao.CannotAcquireLockException("deadlock",
                        new SQLException("test deadlock", "40001", 1213));
            }
            return null;
        });
        var attributes = new NameMatchTransactionAttributeSource();
        attributes.addTransactionalMethod("*", new DefaultTransactionAttribute());
        var proxy = new ProxyFactory(target);
        proxy.addAdvisor(new MerchantDeadlockRetryConfig().merchantDeadlockRetryAdvisor());
        proxy.addAdvisor(new DefaultPointcutAdvisor(new TransactionInterceptor(manager, attributes)));
        var service = (MerchantCertificationService) proxy.getProxy();
        if (exhausted) {
            assertThrows(org.springframework.dao.CannotAcquireLockException.class,
                    () -> service.reviewCertification(null, null, null, null));
        } else {
            assertNull(service.reviewCertification(null, null, null, null));
        }
        assertEquals(3, count.get());
        assertEquals(3, manager.begins);
        assertEquals(exhausted ? 3 : 2, manager.rollbacks);
        assertEquals(exhausted ? 0 : 1, manager.commits);
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
    }

    private static class CountingManager extends AbstractPlatformTransactionManager {
        int begins, commits, rollbacks;
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object tx, TransactionDefinition definition) { begins++; }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
