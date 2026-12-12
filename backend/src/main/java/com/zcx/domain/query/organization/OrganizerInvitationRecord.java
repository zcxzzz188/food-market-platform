package com.zcx.domain.query.organization;

import java.time.LocalDateTime;
import lombok.Data;

/** 组织成员邀请投影记录（关联组织显示名与目标账户外部引用）。 */
@Data
public class OrganizerInvitationRecord {

    private Long id;
    private String invitationRef;
    private Long organizerId;
    private String organizerRef;
    private String organizerDisplayName;
    private Long targetAccountId;
    private String targetAccountRef;
    private String targetLoginIdentifier;
    private String invitationStatusCode;
    private LocalDateTime expiresAt;
    private LocalDateTime acceptedAt;
    private String resultingMemberRef;
    private LocalDateTime createdAt;
}
