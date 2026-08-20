package com.zcx.domain.vo.audit;

import java.time.LocalDateTime;
import java.util.List;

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

    public record HistoryListVO(List<HistoryEntry> records,
                                Long total,
                                Integer pageNum,
                                Integer pageSize,
                                Integer pages) {
    }
}
