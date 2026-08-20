package com.zcx.domain.query.organization;

import java.time.LocalDateTime;
import lombok.Data;

/** 平台治理列表按组织范围返回的最小认证投影。 */
@Data
public class OrganizerCertificationGovernanceRecord {

    private Long organizerId;
    private String organizerRef;
    private String displayName;
    private String currentEffectStatus;
    private String currentCertificationRef;
    private String currentCaseRef;
    private LocalDateTime currentValidFrom;
    private LocalDateTime currentValidUntil;
    private String processKind;
    private String processStatus;
    private Long version;
}
