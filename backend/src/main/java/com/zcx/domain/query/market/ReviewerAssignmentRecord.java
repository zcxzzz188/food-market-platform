package com.zcx.domain.query.market;

import java.time.LocalDateTime;
import lombok.Data;

/** 活动审核责任查询最小投影。 */
@Data
public class ReviewerAssignmentRecord {

    private Long id;
    private String assignmentRef;
    private Long organizerId;
    private Long marketId;
    private String marketRef;
    private Long organizerMemberId;
    private String memberRef;
    private Long accountId;
    private LocalDateTime assignedAt;
    private LocalDateTime endedAt;
    private boolean current;
    private Long version;
}
