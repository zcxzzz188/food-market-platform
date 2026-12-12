package com.zcx.domain.vo.organization;

import java.time.LocalDateTime;
import java.util.List;

/** R-04 主办组织成员邀请发现与接受对外视图。 */
public final class OrganizerInvitationViews {

    private OrganizerInvitationViews() {
    }

    public record InvitationVO(String invitationRef,
                               String organizerRef,
                               String organizerDisplayName,
                               String targetAccountRef,
                               String targetLoginIdentifier,
                               String status,
                               LocalDateTime expiresAt,
                               LocalDateTime acceptedAt,
                               String memberRef,
                               LocalDateTime createdAt) {
    }

    /** 仅创建当次返回一次性邀请码，幂等重放与列表查询不回显明文邀请码。 */
    public record InvitationCreatedVO(String invitationRef,
                                      String organizerRef,
                                      String organizerDisplayName,
                                      String targetAccountRef,
                                      String targetLoginIdentifier,
                                      String status,
                                      LocalDateTime expiresAt,
                                      LocalDateTime createdAt,
                                      String inviteCode) {
    }

    public record InvitationListVO(List<InvitationVO> records,
                                   long total,
                                   int pageNum,
                                   int pageSize,
                                   int pages) {
    }
}
