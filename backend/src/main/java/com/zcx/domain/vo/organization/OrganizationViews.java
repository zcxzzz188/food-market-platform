package com.zcx.domain.vo.organization;

import java.time.LocalDateTime;
import java.util.List;

/** 组织成员资源视图。 */
public final class OrganizationViews {

    private OrganizationViews() {
    }

    public record OrganizerMember(String memberRef,
                                  String accountRef,
                                  String organizerRef,
                                  LocalDateTime effectiveAt,
                                  LocalDateTime expiresAt,
                                  LocalDateTime revokedAt,
                                  boolean current,
                                  long version) {
    }

    public record OrganizerMemberListVO(List<OrganizerMember> records,
                                        Long total,
                                        Integer pageNum,
                                        Integer pageSize,
                                        Integer pages) {
    }
}
