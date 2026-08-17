package com.zcx.domain.vo.organization;

import java.time.LocalDateTime;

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
}
