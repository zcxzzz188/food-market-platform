package com.zcx.service.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.query.market.MarketAuthorizationRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.mapper.identity.AccountRoleMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;

/** MySQL-backed role, organizer and market scope裁决。 */
@Service
@Lazy
public class ScopeGuardImpl implements ScopeGuard {

    private final UserAccountMapper userAccountMapper;
    private final AccountRoleMapper accountRoleMapper;
    private final OrganizerMapper organizerMapper;
    private final FoodMarketMapper foodMarketMapper;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final MarketAuthorizationMapper marketAuthorizationMapper;

    public ScopeGuardImpl(UserAccountMapper userAccountMapper,
                          AccountRoleMapper accountRoleMapper,
                          OrganizerMapper organizerMapper,
                          FoodMarketMapper foodMarketMapper,
                          OrganizerMemberMapper organizerMemberMapper,
                          MarketAuthorizationMapper marketAuthorizationMapper) {
        this.userAccountMapper = userAccountMapper;
        this.accountRoleMapper = accountRoleMapper;
        this.organizerMapper = organizerMapper;
        this.foodMarketMapper = foodMarketMapper;
        this.organizerMemberMapper = organizerMemberMapper;
        this.marketAuthorizationMapper = marketAuthorizationMapper;
    }

    @Override
    public RoleContext resolveRole(Long accountId) {
        RoleContext context = resolveApprovedRole(accountId);
        if ((RoleCodes.ORGANIZER_ADMIN.equals(context.roleCode())
                || RoleCodes.ORGANIZER_STAFF.equals(context.roleCode()))
                && context.currentMembers().size() != 1) {
            throw ApiExceptions.contextUnavailable();
        }
        return context;
    }

    @Override
    public RoleContext resolveApprovedRole(Long accountId) {
        UserAccount account = userAccountMapper.selectById(accountId);
        if (account == null || !"ACTIVE".equals(account.getAccountStatusCode())) {
            throw ApiExceptions.unauthenticated();
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        var roles = accountRoleMapper.selectCurrentRoles(accountId, now);
        if (roles.size() != 1 || !RoleCodes.isApproved(roles.get(0).getRoleCode())) {
            throw ApiExceptions.contextUnavailable();
        }
        List<OrganizerMemberRecord> currentMembers = organizerMemberMapper.selectCurrentByAccount(accountId, now);
        return new RoleContext(account, roles.get(0).getRoleCode(), roles, currentMembers);
    }

    @Override
    public OrganizerScope requireOrganizerAdmin(SecurityPrincipal principal, String organizerRef) {
        RoleContext context = requirePrincipalRole(principal, RoleCodes.ORGANIZER_ADMIN);
        Organizer organizer = organizerMapper.selectByRef(organizerRef);
        if (organizer == null) {
            throw ApiExceptions.notFound();
        }
        OrganizerMember member = organizerMemberMapper.selectCurrentEntityByOrganizerAndAccount(
                organizer.getId(), principal.accountId(), LocalDateTime.now(ZoneOffset.UTC));
        if (member == null) {
            throw ApiExceptions.notFound();
        }
        return new OrganizerScope(context, organizer, member);
    }

    @Override
    public MarketScope requireMarketAdmin(SecurityPrincipal principal, String marketRef) {
        RoleContext context = requirePrincipalRole(principal, RoleCodes.ORGANIZER_ADMIN);
        OrganizerMember currentMember = currentMember(context);
        FoodMarket market = foodMarketMapper.selectByRefAndOrganizer(marketRef, currentMember.getOrganizerId());
        if (market == null) {
            throw ApiExceptions.notFound();
        }
        Organizer organizer = organizerMapper.selectByRef(findOrganizerRef(context, market.getOrganizerId()));
        if (organizer == null) {
            throw ApiExceptions.notFound();
        }
        return new MarketScope(context, organizer, market, currentMember, null);
    }

    @Override
    public MarketScope requireMarketAccess(SecurityPrincipal principal,
                                           String marketRef,
                                           String authorizationScopeCode) {
        RoleContext context = resolveRole(principal.accountId());
        if (!RoleCodes.ORGANIZER_ADMIN.equals(context.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(context.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        OrganizerMember currentMember = currentMember(context);
        FoodMarket market = foodMarketMapper.selectByRefAndOrganizer(marketRef, currentMember.getOrganizerId());
        if (market == null) {
            throw ApiExceptions.notFound();
        }
        Organizer organizer = findOrganizerById(context, market.getOrganizerId());
        MarketAuthorizationRecord authorization = null;
        if (RoleCodes.ORGANIZER_STAFF.equals(context.roleCode())) {
            boolean allowed = authorizationScopeCode == null
                    ? marketAuthorizationMapper.existsCurrentAuthorizationForAccount(
                    market.getId(), principal.accountId(), LocalDateTime.now(ZoneOffset.UTC))
                    : marketAuthorizationMapper.existsCurrentAuthorizationForAccountAndScope(
                    market.getId(), principal.accountId(), authorizationScopeCode, LocalDateTime.now(ZoneOffset.UTC));
            if (!allowed) {
                throw ApiExceptions.notFound();
            }
        }
        return new MarketScope(context, organizer, market, currentMember, authorization);
    }

    private RoleContext requirePrincipalRole(SecurityPrincipal principal, String roleCode) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        RoleContext context = resolveRole(principal.accountId());
        if (!roleCode.equals(context.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return context;
    }

    private OrganizerMember currentMember(RoleContext context) {
        if (context.currentMembers().size() != 1) {
            throw ApiExceptions.contextUnavailable();
        }
        OrganizerMemberRecord member = context.currentMembers().get(0);
        OrganizerMember entity = organizerMemberMapper.selectByIdAndOrganizer(
                member.getId(), member.getOrganizerId());
        if (entity == null || !entity.isCurrent()) {
            throw ApiExceptions.contextUnavailable();
        }
        return entity;
    }

    private String findOrganizerRef(RoleContext context, Long organizerId) {
        return context.currentMembers().stream()
                .filter(member -> organizerId.equals(member.getOrganizerId()))
                .map(OrganizerMemberRecord::getOrganizerRef)
                .findFirst()
                .orElseThrow(ApiExceptions::notFound);
    }

    private Organizer findOrganizerById(RoleContext context, Long organizerId) {
        String organizerRef = findOrganizerRef(context, organizerId);
        Organizer organizer = organizerMapper.selectByRef(organizerRef);
        if (organizer == null) {
            throw ApiExceptions.notFound();
        }
        return organizer;
    }
}
