package com.zcx.service;

import com.zcx.domain.query.identity.CurrentRoleRecord;
import com.zcx.domain.query.market.MarketAuthorizationRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.security.SecurityPrincipal;
import java.util.List;

/** 服务端范围裁决边界；角色和租户范围不从请求或 JWT 声明读取。 */
public interface ScopeGuard {

    RoleContext resolveRole(Long accountId);

    RoleContext resolveApprovedRole(Long accountId);

    OrganizerScope requireOrganizerAdmin(SecurityPrincipal principal, String organizerRef);

    MarketScope requireMarketAdmin(SecurityPrincipal principal, String marketRef);

    MarketScope requireMarketAccess(SecurityPrincipal principal,
                                    String marketRef,
                                    String authorizationScopeCode);

    record RoleContext(UserAccount account, String roleCode, List<CurrentRoleRecord> roles,
                       List<OrganizerMemberRecord> currentMembers) {
    }

    record OrganizerScope(RoleContext roleContext, Organizer organizer, OrganizerMember member) {
    }

    record MarketScope(RoleContext roleContext, Organizer organizer, FoodMarket market,
                       OrganizerMember operatorMember, MarketAuthorizationRecord operatorAuthorization) {
    }
}
