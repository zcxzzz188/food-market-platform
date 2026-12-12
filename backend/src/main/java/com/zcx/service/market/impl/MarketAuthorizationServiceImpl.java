package com.zcx.service.market.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.query.market.MarketAuthorizationRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.domain.dto.market.GrantAuthorizationRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.entity.market.MarketAuthorization;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.market.MarketAuthorizationService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;

/** 活动授权与必要责任待办、审计共享同一事务。 */
@Service
@Lazy
public class MarketAuthorizationServiceImpl implements MarketAuthorizationService {

    @jakarta.annotation.Resource
    private com.zcx.service.identity.RevocationCascadeService revocationCascade;

    private final ScopeGuard scopeGuard;
    private final MarketAuthorizationMapper marketAuthorizationMapper;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final ActivityReviewerAssignmentMapper assignmentMapper;
    private final TodoService todoService;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;

    public MarketAuthorizationServiceImpl(ScopeGuard scopeGuard,
                                          MarketAuthorizationMapper marketAuthorizationMapper,
                                          OrganizerMemberMapper organizerMemberMapper,
                                          ActivityReviewerAssignmentMapper assignmentMapper,
                                          TodoService todoService,
                                          IdempotencyGuard idempotencyGuard,
                                          RequiredAuditService requiredAuditService,
                                          PostCommitSupportService postCommitSupportService,
                                          ExternalRefGenerator externalRefGenerator) {
        this.scopeGuard = scopeGuard;
        this.marketAuthorizationMapper = marketAuthorizationMapper;
        this.organizerMemberMapper = organizerMemberMapper;
        this.assignmentMapper = assignmentMapper;
        this.todoService = todoService;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.MarketAuthorization> grant(SecurityPrincipal principal,
                                                                String marketRef,
                                                                GrantAuthorizationRequest request,
                                                                String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        revocationCascade.lockMarketParents(scope.organizer().getId(),scope.market().getId());
        validateScope(request.authorizationScopeCode());
        String idemScope = "account:" + principal.accountId() + ":market:" + marketRef
                + ":MARKET_AUTHORIZATION_GRANTED";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                "GRANT_AUTH|" + request.memberRef() + "|" + request.authorizationScopeCode()
                        + "|" + request.effectiveAt() + "|" + request.expiresAt());
        if (decision.replayed()) {
            MarketAuthorizationRecord replay = marketAuthorizationMapper.selectByRefAndMarket(
                    decision.previous().getResultResourceRef(), scope.market().getId(), scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }

        OrganizerMemberRecord member = revocationCascade.lockMember(
                request.memberRef(), scope.organizer().getId());
        validateCurrentMember(member);
        validatePeriod(request.effectiveAt(), request.expiresAt(), member);
        if (marketAuthorizationMapper.existsCurrentByMarketMemberScope(scope.market().getId(), member.getId(),
                request.authorizationScopeCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        MarketAuthorization authorization = new MarketAuthorization();
        authorization.setAuthorizationRef(externalRefGenerator.generate("authz"));
        authorization.setOrganizerId(scope.organizer().getId());
        authorization.setMarketId(scope.market().getId());
        authorization.setOrganizerMemberId(member.getId());
        authorization.setAuthorizationScopeCode(request.authorizationScopeCode());
        authorization.setEffectiveAt(request.effectiveAt());
        authorization.setExpiresAt(request.expiresAt());
        authorization.setCurrent(true);
        authorization.setVersion(0L);
        authorization.setGrantedByAccountId(principal.accountId());
        authorization.setCreatedAt(now);
        authorization.setUpdatedAt(now);
        if (marketAuthorizationMapper.insert(authorization) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        ReviewerAssignmentRecord reviewer = assignmentMapper.selectCurrentByMarket(
                scope.market().getId(), scope.organizer().getId());
        String eventKey = externalRefGenerator.generate("evt");
        if ("APPLICATION_REVIEW_ASSIST".equals(request.authorizationScopeCode())
                && reviewer != null && reviewer.getAccountId() != null) {
            todoService.createRequired(new TodoService.TodoCommand(
                    reviewer.getAccountId(), scope.organizer().getId(), scope.market().getId(), eventKey,
                    "MARKET_AUTHORIZATION_REVIEW", "新增活动审核协助授权",
                    "请处理该活动新增的审核协助授权。", null));
        }
        requiredAuditService.record(new AuditEvent(eventKey, "HUMAN", principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN, scope.organizer().getId(), scope.market().getId(),
                "MARKET_AUTHORIZATION_GRANTED", "MARKET_AUTHORIZATION", authorization.getAuthorizationRef(),
                "SUCCESS", null, null, decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "MARKET_AUTHORIZATION", authorization.getAuthorizationRef(), now));

        List<NoticeService.NotificationCommand> notifications = new ArrayList<>();
        notifications.add(new NoticeService.NotificationCommand(member.getAccountId(), scope.organizer().getId(),
                scope.market().getId(), eventKey, "MARKET_AUTHORIZATION_GRANTED", "活动事项授权已建立",
                "你已获得该活动的受控事项授权。", principal.accountId()));
        if (reviewer != null && reviewer.getAccountId() != null
                && !Objects.equals(reviewer.getAccountId(), member.getAccountId())) {
            notifications.add(new NoticeService.NotificationCommand(reviewer.getAccountId(),
                    scope.organizer().getId(), scope.market().getId(), eventKey,
                    "MARKET_AUTHORIZATION_GRANTED", "活动审核协助授权已更新",
                    "该活动的审核协助授权已发生变化。", principal.accountId()));
        }
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey, notifications,
                scope.organizer().getId(), scope.market().getId()));
        MarketAuthorizationRecord result = marketAuthorizationMapper.selectByRefAndMarket(
                authorization.getAuthorizationRef(), scope.market().getId(), scope.organizer().getId());
        return new ServiceResult<>(toView(result), false);
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.MarketAuthorization> revoke(SecurityPrincipal principal,
                                                                  String marketRef,
                                                                  String authorizationRef,
                                                                  RevokeRequest request,
                                                                  String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        var parents=revocationCascade.lockMarketParents(scope.organizer().getId(),scope.market().getId());
        MarketAuthorizationRecord observed = marketAuthorizationMapper.selectByRefAndMarket(
                authorizationRef,scope.market().getId(),scope.organizer().getId());
        if (observed==null) { throw ApiExceptions.notFound(); }
        String idemScope = "account:" + principal.accountId() + ":market:" + marketRef
                + ":MARKET_AUTHORIZATION_REVOKED:" + authorizationRef;
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                "REVOKE_AUTH|" + authorizationRef + "|" + request.expectedVersion()
                        + "|" + request.reason());
        if (decision.replayed()) {
            MarketAuthorizationRecord replay = marketAuthorizationMapper.selectByRefAndMarket(
                    authorizationRef, scope.market().getId(), scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }
        revocationCascade.lockMember(observed.getMemberRef(),scope.organizer().getId());
        MarketAuthorization current = marketAuthorizationMapper.selectByRefAndMarketForUpdate(
                authorizationRef, scope.market().getId(), scope.organizer().getId());
        if (current == null) {
            throw ApiExceptions.notFound();
        }
        if (!current.isCurrent()) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!request.expectedVersion().equals(current.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (marketAuthorizationMapper.revoke(current.getId(), request.expectedVersion(), principal.accountId(),
                now, request.reason(), now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        OrganizerMember member = organizerMemberMapper.selectByIdAndOrganizer(current.getOrganizerMemberId(),
                scope.organizer().getId());
        if (member != null) {
            revocationCascade.authorizationRevoked(principal,member,current,
                    RoleCodes.ORGANIZER_STAFF.equals(scopeGuard.resolveApprovedRole(member.getAccountId()).roleCode()),parents);
        }
        String eventKey = externalRefGenerator.generate("evt");
        requiredAuditService.record(new AuditEvent(eventKey, "HUMAN", principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN, scope.organizer().getId(), scope.market().getId(),
                "MARKET_AUTHORIZATION_REVOKED", "MARKET_AUTHORIZATION", authorizationRef, "SUCCESS", null,
                request.reason(), decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "MARKET_AUTHORIZATION", authorizationRef, now));
        if (member != null) {
            postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey, List.of(
                    new NoticeService.NotificationCommand(member.getAccountId(), scope.organizer().getId(),
                            scope.market().getId(), eventKey, "MARKET_AUTHORIZATION_REVOKED",
                            "活动事项授权已撤回", "你在该活动的受控事项授权已撤回。", principal.accountId())),
                    scope.organizer().getId(), scope.market().getId()));
        }
        MarketAuthorizationRecord result = marketAuthorizationMapper.selectByRefAndMarket(
                authorizationRef, scope.market().getId(), scope.organizer().getId());
        return new ServiceResult<>(toView(result), false);
    }

    private void validateScope(String scopeCode) {
        if (!"APPLICATION_REVIEW_ASSIST".equals(scopeCode)
                && !"ONSITE_OPERATION_ASSIST".equals(scopeCode)) {
            throw ApiExceptions.validation("authorizationScopeCode 无效。");
        }
    }

    private void validateCurrentMember(OrganizerMemberRecord member) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (member == null || !member.isCurrent() || member.getRevokedAt() != null
                || member.getEffectiveAt().isAfter(now)
                || (member.getExpiresAt() != null && !member.getExpiresAt().isAfter(now))) {
            throw ApiExceptions.notFound();
        }
    }

    private void validatePeriod(LocalDateTime effectiveAt,
                                LocalDateTime expiresAt,
                                OrganizerMemberRecord member) {
        if (expiresAt != null && !expiresAt.isAfter(effectiveAt)) {
            throw ApiExceptions.validation("expiresAt 必须晚于 effectiveAt。");
        }
        if (effectiveAt.isBefore(member.getEffectiveAt())
                || (member.getExpiresAt() != null
                && (expiresAt == null || expiresAt.isAfter(member.getExpiresAt())))) {
            throw ApiExceptions.validation("授权有效期必须位于成员有效期内。");
        }
    }

    private MarketViews.MarketAuthorization toView(MarketAuthorizationRecord row) {
        if (row == null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        return new MarketViews.MarketAuthorization(row.getAuthorizationRef(), row.getMarketRef(),
                row.getMemberRef(), row.getAuthorizationScopeCode(), row.getEffectiveAt(), row.getExpiresAt(),
                row.getRevokedAt(), row.isCurrent(), row.getVersion());
    }
}
