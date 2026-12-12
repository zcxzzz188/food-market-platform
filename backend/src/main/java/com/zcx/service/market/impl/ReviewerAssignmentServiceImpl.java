package com.zcx.service.market.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.domain.dto.market.AssignReviewerRequest;
import com.zcx.domain.entity.market.ActivityReviewerAssignment;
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
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.market.ReviewerAssignmentService;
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

/** 当前责任唯一性由行锁、乐观版本和数据库唯一约束共同保证。 */
@Service
@Lazy
public class ReviewerAssignmentServiceImpl implements ReviewerAssignmentService {

    @jakarta.annotation.Resource
    private com.zcx.service.identity.RevocationCascadeService revocationCascade;

    private final ScopeGuard scopeGuard;
    private final ActivityReviewerAssignmentMapper assignmentMapper;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final MarketAuthorizationMapper marketAuthorizationMapper;
    private final TodoService todoService;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;

    public ReviewerAssignmentServiceImpl(ScopeGuard scopeGuard,
                                         ActivityReviewerAssignmentMapper assignmentMapper,
                                         OrganizerMemberMapper organizerMemberMapper,
                                         MarketAuthorizationMapper marketAuthorizationMapper,
                                         TodoService todoService,
                                         IdempotencyGuard idempotencyGuard,
                                         RequiredAuditService requiredAuditService,
                                         PostCommitSupportService postCommitSupportService,
                                         ExternalRefGenerator externalRefGenerator) {
        this.scopeGuard = scopeGuard;
        this.assignmentMapper = assignmentMapper;
        this.organizerMemberMapper = organizerMemberMapper;
        this.marketAuthorizationMapper = marketAuthorizationMapper;
        this.todoService = todoService;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY, rollbackFor = Exception.class)
    public void endForRevocation(ActivityReviewerAssignment assignment, LocalDateTime endedAt) {
        if (assignmentMapper.endCurrent(assignment.getId(),assignment.getVersion(),endedAt,endedAt)!=1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.ReviewerAssignment> assign(SecurityPrincipal principal,
                                                               String marketRef,
                                                               AssignReviewerRequest request,
                                                               String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        revocationCascade.lockMarketParents(scope.organizer().getId(),scope.market().getId());
        String idemScope = "account:" + principal.accountId() + ":market:" + marketRef
                + ":ACTIVITY_REVIEWER_ASSIGNED";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                "ASSIGN_REVIEWER|" + request.memberRef() + "|" + request.assignedAt()
                        + "|" + request.changeReason() + "|" + request.expectedVersion());
        if (decision.replayed()) {
            ReviewerAssignmentRecord replay = assignmentMapper.selectByRefAndMarket(
                    decision.previous().getResultResourceRef(), scope.market().getId(), scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }

        OrganizerMemberRecord member = revocationCascade.lockMember(
                request.memberRef(), scope.organizer().getId());
        validateMember(member, request.assignedAt());
        ScopeGuard.RoleContext memberRole = scopeGuard.resolveApprovedRole(member.getAccountId());
        if (!RoleCodes.ORGANIZER_ADMIN.equals(memberRole.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(memberRole.roleCode())) {
            throw ApiExceptions.reviewerNotAuthorized();
        }
        if (RoleCodes.ORGANIZER_STAFF.equals(memberRole.roleCode())
                && !marketAuthorizationMapper.existsCurrentReviewAuthorization(
                scope.market().getId(), member.getId(), LocalDateTime.now(ZoneOffset.UTC))) {
            throw ApiExceptions.reviewerNotAuthorized();
        }

        ActivityReviewerAssignment current = assignmentMapper.selectCurrentEntityForUpdate(
                scope.market().getId(), scope.organizer().getId());
        if (request.expectedVersion() != null) {
            long currentVersion = current == null ? 0L : current.getVersion();
            if (!request.expectedVersion().equals(currentVersion)) {
                throw ApiExceptions.concurrencyConflict();
            }
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (current != null && assignmentMapper.endCurrent(current.getId(), current.getVersion(),
                request.assignedAt(), now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        ActivityReviewerAssignment assignment = new ActivityReviewerAssignment();
        assignment.setAssignmentRef(externalRefGenerator.generate("asg"));
        assignment.setOrganizerId(scope.organizer().getId());
        assignment.setMarketId(scope.market().getId());
        assignment.setOrganizerMemberId(member.getId());
        assignment.setAssignedAt(request.assignedAt());
        assignment.setCurrent(true);
        assignment.setVersion(0L);
        assignment.setAssignedByAccountId(principal.accountId());
        assignment.setChangeReason(request.changeReason());
        assignment.setCreatedAt(now);
        assignment.setUpdatedAt(now);
        if (assignmentMapper.insert(assignment) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        String eventKey = externalRefGenerator.generate("evt");
        todoService.createRequired(new TodoService.TodoCommand(member.getAccountId(), scope.organizer().getId(),
                scope.market().getId(), eventKey, "ACTIVITY_REVIEWER_ASSIGNED", "活动审核责任待处理",
                "你已被指定为该活动当前审核责任人。", null));
        String action = current == null ? "ACTIVITY_REVIEWER_ASSIGNED" : "ACTIVITY_REVIEWER_CHANGED";
        requiredAuditService.record(new AuditEvent(eventKey, "HUMAN", principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN, scope.organizer().getId(), scope.market().getId(), action,
                "ACTIVITY_REVIEWER_ASSIGNMENT", assignment.getAssignmentRef(), "SUCCESS", null,
                request.changeReason(), decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "ACTIVITY_REVIEWER_ASSIGNMENT", assignment.getAssignmentRef(), now));

        List<NoticeService.NotificationCommand> notifications = new ArrayList<>();
        notifications.add(new NoticeService.NotificationCommand(member.getAccountId(), scope.organizer().getId(),
                scope.market().getId(), eventKey, "ACTIVITY_REVIEWER_ASSIGNED", "活动审核责任已指定",
                "你已成为该活动当前审核责任人。", principal.accountId()));
        if (current != null) {
            OrganizerMember oldMember = organizerMemberMapper.selectByIdAndOrganizer(
                    current.getOrganizerMemberId(), scope.organizer().getId());
            if (oldMember != null && !Objects.equals(oldMember.getAccountId(), member.getAccountId())) {
                notifications.add(new NoticeService.NotificationCommand(oldMember.getAccountId(),
                        scope.organizer().getId(), scope.market().getId(), eventKey,
                        "ACTIVITY_REVIEWER_CHANGED", "活动审核责任已变更",
                        "你已不再是该活动当前审核责任人。", principal.accountId()));
            }
        }
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey, notifications,
                scope.organizer().getId(), scope.market().getId()));
        ReviewerAssignmentRecord result = assignmentMapper.selectByRefAndMarket(
                assignment.getAssignmentRef(), scope.market().getId(), scope.organizer().getId());
        return new ServiceResult<>(toView(result), false);
    }

    private void validateMember(OrganizerMemberRecord member, LocalDateTime assignedAt) {
        if (member == null || !member.isCurrent() || member.getRevokedAt() != null
                || assignedAt.isBefore(member.getEffectiveAt())
                || (member.getExpiresAt() != null && !assignedAt.isBefore(member.getExpiresAt()))) {
            throw ApiExceptions.notFound();
        }
    }

    private MarketViews.ReviewerAssignment toView(ReviewerAssignmentRecord row) {
        if (row == null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        return new MarketViews.ReviewerAssignment(row.getAssignmentRef(), row.getMarketRef(), row.getMemberRef(),
                row.getAssignedAt(), row.getEndedAt(), row.isCurrent(), row.getVersion());
    }
}
