package com.zcx.service.market;

import com.zcx.domain.dto.market.AssignReviewerRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** 组织管理员逐活动指定或变更审核责任人。 */
public interface ReviewerAssignmentService {

    /** 撤权编排的内部命令，调用方须已锁定指派行并处于撤权事务。 */
    void endForRevocation(com.zcx.domain.entity.market.ActivityReviewerAssignment assignment, java.time.LocalDateTime endedAt);

    ServiceResult<MarketViews.ReviewerAssignment> assign(SecurityPrincipal principal,
                                                         String marketRef,
                                                         AssignReviewerRequest request,
                                                         String idempotencyKey);
}
