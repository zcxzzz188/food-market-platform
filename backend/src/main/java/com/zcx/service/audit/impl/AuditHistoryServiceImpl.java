package com.zcx.service.audit.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.audit.AuditHistoryQueryDTO;
import com.zcx.domain.query.audit.AuditHistoryRecord;
import com.zcx.domain.query.market.MarketAuthorizationRecord;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditHistoryService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;

/** 先定位并裁决资源范围，再查询 audit_log，避免跨组织侧信道。 */
@Service
@Lazy
public class AuditHistoryServiceImpl implements AuditHistoryService {

    private final ScopeGuard scopeGuard;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final MarketAuthorizationMapper marketAuthorizationMapper;
    private final ActivityReviewerAssignmentMapper assignmentMapper;
    private final AuditLogMapper auditLogMapper;

    public AuditHistoryServiceImpl(ScopeGuard scopeGuard,
                                   OrganizerMemberMapper organizerMemberMapper,
                                   MarketAuthorizationMapper marketAuthorizationMapper,
                                   ActivityReviewerAssignmentMapper assignmentMapper,
                                   AuditLogMapper auditLogMapper) {
        this.scopeGuard = scopeGuard;
        this.organizerMemberMapper = organizerMemberMapper;
        this.marketAuthorizationMapper = marketAuthorizationMapper;
        this.assignmentMapper = assignmentMapper;
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public AuditViews.HistoryListVO memberHistory(SecurityPrincipal principal,
                                                                String organizerRef,
                                                                String memberRef,
                                                                AuditHistoryQueryDTO query) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        if (organizerMemberMapper.selectByRefAndOrganizer(memberRef, scope.organizer().getId()) == null) {
            throw ApiExceptions.notFound();
        }
        return query("ORGANIZER_MEMBER", memberRef, scope.organizer().getId(), null,
                query);
    }

    @Override
    @Transactional(readOnly = true)
    public AuditViews.HistoryListVO authorizationHistory(SecurityPrincipal principal,
                                                                       String marketRef,
                                                                       String authorizationRef,
                                                                       AuditHistoryQueryDTO query) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAccess(principal, marketRef, null);
        MarketAuthorizationRecord authorization = marketAuthorizationMapper.selectByRefAndMarket(
                authorizationRef, scope.market().getId(), scope.organizer().getId());
        if (authorization == null) {
            throw ApiExceptions.notFound();
        }
        if (RoleCodes.ORGANIZER_STAFF.equals(scope.roleContext().roleCode())
                && !marketAuthorizationMapper.existsCurrentAuthorizationForAccountAndScope(
                scope.market().getId(), principal.accountId(), authorization.getAuthorizationScopeCode(),
                LocalDateTime.now(ZoneOffset.UTC))) {
            throw ApiExceptions.notFound();
        }
        return query("MARKET_AUTHORIZATION", authorizationRef, scope.organizer().getId(), scope.market().getId(),
                query);
    }

    @Override
    @Transactional(readOnly = true)
    public AuditViews.HistoryListVO assignmentHistory(SecurityPrincipal principal,
                                                                    String marketRef,
                                                                    String assignmentRef,
                                                                    AuditHistoryQueryDTO query) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAccess(principal, marketRef,
                RoleCodes.ORGANIZER_STAFF.equals(scopeGuard.resolveRole(principal.accountId()).roleCode())
                        ? "APPLICATION_REVIEW_ASSIST" : null);
        ReviewerAssignmentRecord assignment = assignmentMapper.selectByRefAndMarket(
                assignmentRef, scope.market().getId(), scope.organizer().getId());
        if (assignment == null) {
            throw ApiExceptions.notFound();
        }
        return query("ACTIVITY_REVIEWER_ASSIGNMENT", assignmentRef, scope.organizer().getId(),
                scope.market().getId(), query);
    }

    private AuditViews.HistoryListVO query(String targetType,
                                                          String targetRef,
                                                          Long organizerId,
                                                          Long marketId,
                                                          AuditHistoryQueryDTO query) {
        LocalDateTime from = query.getFrom();
        LocalDateTime to = query.getTo();
        String action = query.getAction();
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiExceptions.invalidQuery("from 不能晚于 to。");
        }
        if (action != null && !action.matches("^[A-Z][A-Z0-9_]{0,63}$")) {
            throw ApiExceptions.invalidQuery("action 无效。");
        }
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<AuditHistoryRecord> rows = auditLogMapper.listHistory(targetType, targetRef, organizerId, marketId,
                from, to, action);
        PageInfo<AuditHistoryRecord> page = new PageInfo<>(rows);
        return new AuditViews.HistoryListVO(rows.stream().map(row -> new AuditViews.HistoryEntry(row.getAuditRef(),
                row.getActionCode(), row.getResultCode(), row.getActorRoleCode(), row.getReasonCode(),
                row.getOccurredAt(), null)).toList(), page.getTotal(), page.getPageNum(), page.getPageSize(),
                page.getPages());
    }
}
