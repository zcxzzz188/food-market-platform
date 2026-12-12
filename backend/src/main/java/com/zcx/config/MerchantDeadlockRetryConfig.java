package com.zcx.config;

import com.zcx.service.merchant.impl.MerchantCertificationServiceImpl;
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.Pointcut;
import org.springframework.aop.ProxyMethodInvocation;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Configuration(proxyBeanMethods = false)
public class MerchantDeadlockRetryConfig {
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public DefaultPointcutAdvisor merchantDeadlockRetryAdvisor() {
        Pointcut pointcut = new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> type) {
                return MerchantCertificationServiceImpl.class.isAssignableFrom(type)
                        && (method.getName().equals("reviewCertification")
                        || method.getName().equals("decideWorkbench") || method.getName().startsWith("submit"));
            }
        };
        MethodInterceptor retry = invocation -> {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                return invocation.proceed();
            }
            for (int attempt = 0; ; attempt++) {
                try {
                    // Clone the chain so each retry re-enters the transaction interceptor.
                    return ((ProxyMethodInvocation) invocation).invocableClone().proceed();
                } catch (RuntimeException failure) {
                    if (attempt == 2 || !isDeadlock(failure)) {
                        throw failure;
                    }
                    try {
                        Thread.sleep((attempt == 0 ? 50 : 150) + ThreadLocalRandom.current().nextInt(26));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw failure;
                    }
                }
            }
        };
        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(pointcut, retry);
        advisor.setOrder(0);
        return advisor;
    }

    static boolean isDeadlock(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getErrorCode() == 1213) {
                return true;
            }
        }
        return false;
    }
}
