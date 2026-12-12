package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.ToString;

/** 主办组织成员邀请事实；邀请码仅存 SHA-256 哈希，过期或已接受后不可重用。 */
@Data
public class OrganizerMemberInvitation {

    @TableId("invitation_id")
    private Long id;

    private String invitationRef;

    private Long organizerId;

    private Long invitedByAccountId;

    private Long targetAccountId;

    private String targetLoginIdentifier;

    @ToString.Exclude
    private String inviteCodeHash;

    private String invitationStatusCode;

    private LocalDateTime expiresAt;

    private LocalDateTime acceptedAt;

    private Long acceptedByAccountId;

    private String resultingMemberRef;

    private Long version;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
