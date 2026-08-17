package com.zcx.service.organization;

import com.zcx.common.api.PageResponse;
import com.zcx.domain.dto.organization.GrantMemberRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** 组织管理员在当前组织内建立、撤回和查询成员关系。 */
public interface OrganizerMemberService {

    PageResponse<OrganizationViews.OrganizerMember> list(SecurityPrincipal principal,
                                                   String organizerRef,
                                                   String after,
                                                   Integer size);

    ServiceResult<OrganizationViews.OrganizerMember> grant(SecurityPrincipal principal,
                                                      String organizerRef,
                                                      GrantMemberRequest request,
                                                      String idempotencyKey);

    ServiceResult<OrganizationViews.OrganizerMember> revoke(SecurityPrincipal principal,
                                                       String organizerRef,
                                                       String memberRef,
                                                       RevokeRequest request,
                                                       String idempotencyKey);
}
