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

    ServiceResult<MarketViews.ReviewerAssignment> assign(SecurityPrincipal principal,
                                                         String marketRef,
                                                         AssignReviewerRequest request,
                                                         String idempotencyKey);
}
