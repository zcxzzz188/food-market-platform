package com.zcx.service.audit.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;

/** MySQL audit_log 是 Slice 0 关键事件唯一事实源。 */
@Service
@Lazy
public class RequiredAuditServiceImpl implements RequiredAuditService {

    private final AuditLogMapper auditLogMapper;
    private final ExternalRefGenerator externalRefGenerator;
    private final com.zcx.mapper.audit.IdempotencyRecordMapper idempotencyRecordMapper;

    public RequiredAuditServiceImpl(AuditLogMapper auditLogMapper,
                                    ExternalRefGenerator externalRefGenerator,
                                    com.zcx.mapper.audit.IdempotencyRecordMapper idempotencyRecordMapper) {
        this.auditLogMapper = auditLogMapper;
        this.externalRefGenerator = externalRefGenerator;
        this.idempotencyRecordMapper = idempotencyRecordMapper;
    }

    @Override
    public void record(AuditEvent event) {
        AuditLog audit = new AuditLog();
        audit.setAuditRef(externalRefGenerator.generate("aud"));
        audit.setEventKey(event.eventKey());
        audit.setActorKindCode(event.actorKindCode());
        audit.setActorAccountId(event.actorAccountId());
        audit.setActorRoleCode(event.actorRoleCode());
        audit.setOrganizerId(event.organizerId());
        audit.setMarketId(event.marketId());
        audit.setActionCode(event.actionCode());
        audit.setTargetTypeCode(event.targetTypeCode());
        audit.setTargetRef(event.targetRef());
        audit.setResultCode(event.resultCode());
        audit.setReasonCode(event.reasonCode());
        audit.setReasonSummary(event.reasonSummary());
        audit.setRequestId(com.zcx.common.web.RequestIdContext.current());
        audit.setIdempotencyScope(event.idempotencyScope());
        audit.setIdempotencyKeyHash(event.idempotencyKeyHash());
        audit.setRequestFingerprint(event.requestFingerprint());
        audit.setResultResourceType(event.resultResourceType());
        audit.setResultResourceRef(event.resultResourceRef());
        LocalDateTime occurredAt = event.occurredAt() == null ? LocalDateTime.now(ZoneOffset.UTC) : event.occurredAt();
        audit.setOccurredAt(occurredAt);
        audit.setCreatedAt(occurredAt);
        if (auditLogMapper.insert(audit) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        if (audit.getIdempotencyScope() != null && idempotencyRecordMapper.complete(audit) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }
}
