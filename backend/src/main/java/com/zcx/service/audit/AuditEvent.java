package com.zcx.service.audit;

import java.time.LocalDateTime;

/** 追加审计事件的受控最小字段集合。 */
public record AuditEvent(String eventKey,
                         String actorKindCode,
                         Long actorAccountId,
                         String actorRoleCode,
                         Long organizerId,
                         Long marketId,
                         String actionCode,
                         String targetTypeCode,
                         String targetRef,
                         String resultCode,
                         String reasonCode,
                         String reasonSummary,
                         String idempotencyScope,
                         String idempotencyKeyHash,
                         String requestFingerprint,
                         String resultResourceType,
                         String resultResourceRef,
                         LocalDateTime occurredAt) {
}
