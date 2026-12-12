package com.zcx.service.notice.impl;

import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.audit.RequiredAuditService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 业务事实提交后独立创建通知；失败不向原业务事务抛出回滚异常。 */
@Service
@Lazy
public class PostCommitSupportServiceImpl implements PostCommitSupportService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PostCommitSupportServiceImpl.class);

    private final NoticeService noticeService;
    private final RequiredAuditService requiredAuditService;
    private final ExternalRefGenerator externalRefGenerator;

    public PostCommitSupportServiceImpl(NoticeService noticeService,
                                        RequiredAuditService requiredAuditService,
                                        ExternalRefGenerator externalRefGenerator) {
        this.noticeService = noticeService;
        this.requiredAuditService = requiredAuditService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    public void schedule(CommittedEvent event) {
        Runnable task = () -> event.notifications().forEach(this::deliver);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private void deliver(NoticeService.NotificationCommand command) {
        try {
            noticeService.createPostCommitNotification(command);
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "SYSTEM", null, null,
                    command.organizerId(), command.marketId(), "NOTICE_CREATED", "NOTIFICATION", null,
                    "SUCCESS", null, null, null, null, null, null, null, LocalDateTime.now(ZoneOffset.UTC)));
        } catch (RuntimeException exception) {
            LOGGER.warn("提交后通知创建失败，sourceEventKey={}", command.sourceEventKey());
            try {
                requiredAuditService.record(new AuditEvent(
                        externalRefGenerator.generate("evt"), "SYSTEM", null, null,
                        command.organizerId(), command.marketId(), "NOTICE_DELIVERY_FAILED", "NOTIFICATION", null,
                        "FAILURE", "DEPENDENCY_UNAVAILABLE", "通知记录未能写入，未影响业务事实。", null, null,
                        null, null, null, LocalDateTime.now(ZoneOffset.UTC)));
            } catch (RuntimeException auditException) {
                LOGGER.warn("通知失败审计也不可用，sourceEventKey={}", command.sourceEventKey());
            }
        }
    }
}
