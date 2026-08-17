package com.zcx.domain.query.market;

import java.time.LocalDateTime;
import lombok.Data;

/** 活动授权查询最小投影。 */
@Data
public class MarketAuthorizationRecord {

    private Long id;
    private String authorizationRef;
    private Long organizerId;
    private Long marketId;
    private String marketRef;
    private Long organizerMemberId;
    private String memberRef;
    private String authorizationScopeCode;
    private LocalDateTime effectiveAt;
    private LocalDateTime expiresAt;
    private LocalDateTime revokedAt;
    private boolean current;
    private Long version;
}
