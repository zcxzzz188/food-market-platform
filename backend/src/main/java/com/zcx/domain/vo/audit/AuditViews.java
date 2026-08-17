package com.zcx.domain.vo.audit;

import java.time.LocalDateTime;

/** 资源限定审计历史视图。 */
public final class AuditViews {

    private AuditViews() {
    }

    public record HistoryEntry(String auditRef,
                               String actionCode,
                               String resultCode,
                               String actorRole,
                               String reasonCode,
                               LocalDateTime occurredAt,
                               Long version) {
    }
}
