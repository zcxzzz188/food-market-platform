package com.zcx.domain.query.organization;

import java.time.LocalDateTime;
import lombok.Data;

/** 成员查询最小投影，避免 Controller 直接暴露持久化实体。 */
@Data
public class OrganizerMemberRecord {

    private Long id;
    private String memberRef;
    private Long organizerId;
    private String organizerRef;
    private Long accountId;
    private String accountRef;
    private LocalDateTime effectiveAt;
    private LocalDateTime expiresAt;
    private LocalDateTime revokedAt;
    private boolean current;
    private Long version;
}
