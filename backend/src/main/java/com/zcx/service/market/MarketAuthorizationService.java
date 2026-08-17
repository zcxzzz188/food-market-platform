package com.zcx.service.market;

import com.zcx.domain.dto.market.GrantAuthorizationRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

/** 组织管理员在本组织活动内建立、撤回受控事项授权。 */
public interface MarketAuthorizationService {

    ServiceResult<MarketViews.MarketAuthorization> grant(SecurityPrincipal principal,
                                                         String marketRef,
                                                         GrantAuthorizationRequest request,
                                                         String idempotencyKey);

    ServiceResult<MarketViews.MarketAuthorization> revoke(SecurityPrincipal principal,
                                                           String marketRef,
                                                           String authorizationRef,
                                                           RevokeRequest request,
                                                           String idempotencyKey);
}
