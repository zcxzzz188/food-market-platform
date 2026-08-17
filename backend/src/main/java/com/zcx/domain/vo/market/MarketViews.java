package com.zcx.domain.vo.market;

import java.time.LocalDateTime;

/** 市场授权和审核责任人资源视图。 */
public final class MarketViews {

    private MarketViews() {
    }

    public record MarketAuthorization(String authorizationRef,
                                      String marketRef,
                                      String memberRef,
                                      String scopeCode,
                                      LocalDateTime effectiveAt,
                                      LocalDateTime expiresAt,
                                      LocalDateTime revokedAt,
                                      boolean current,
                                      long version) {
    }

    public record ReviewerAssignment(String assignmentRef,
                                     String marketRef,
                                     String memberRef,
                                     LocalDateTime assignedAt,
                                     LocalDateTime endedAt,
                                     boolean current,
                                     long version) {
    }
}
