package com.zcx.domain.query.audit;

import java.time.LocalDateTime;
import lombok.Data;

/** 资源限定历史查询投影。 */
@Data
public class AuditHistoryRecord {

    private Long id;

    private String auditRef;
    private String actionCode;
    private String resultCode;
    private String actorRoleCode;
    private String reasonCode;
    private LocalDateTime occurredAt;
}
