package com.zcx.service.impl;

import com.zcx.mapper.audit.IdempotencyRecordMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class IdempotencyCleanupJob {
    private final ObjectProvider<IdempotencyRecordMapper> records;

    public IdempotencyCleanupJob(ObjectProvider<IdempotencyRecordMapper> records) {
        this.records = records;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "UTC")
    public void clean() {
        IdempotencyRecordMapper mapper = records.getIfAvailable();
        if (mapper != null) {
            while (mapper.deleteExpired() == 2000) {
                // Drain indexed batches; a refreshed key no longer matches the expiry predicate.
            }
        }
    }
}
