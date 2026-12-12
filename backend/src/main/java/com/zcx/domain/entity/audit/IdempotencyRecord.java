package com.zcx.domain.entity.audit;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class IdempotencyRecord {
    private String requestFingerprint;
    private String statusCode;
    private String resultResourceType;
    private String resultResourceRef;
    private String auditRef;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;

    public AuditLog previousAudit() {
        AuditLog audit = new AuditLog();
        audit.setRequestFingerprint(requestFingerprint);
        audit.setResultResourceType(resultResourceType);
        audit.setResultResourceRef(resultResourceRef);
        audit.setAuditRef(auditRef);
        audit.setCreatedAt(createdAt);
        return audit;
    }
}
