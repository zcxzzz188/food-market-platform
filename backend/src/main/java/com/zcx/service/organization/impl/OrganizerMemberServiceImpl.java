package com.zcx.service.organization.impl;

import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.common.web.CursorCodec;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.dto.organization.GrantMemberRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.organization.OrganizerMemberService;
import com.zcx.service.PageSupport;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;

/** 成员事实与审计在同一业务事务内；通知只安排在提交后。 */
@Service
@Lazy
public class OrganizerMemberServiceImpl implements OrganizerMemberService {

    private final ScopeGuard scopeGuard;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final UserAccountMapper userAccountMapper;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;
    private final CursorCodec cursorCodec;

    public OrganizerMemberServiceImpl(ScopeGuard scopeGuard,
                                      OrganizerMemberMapper organizerMemberMapper,
                                      UserAccountMapper userAccountMapper,
                                      IdempotencyGuard idempotencyGuard,
                                      RequiredAuditService requiredAuditService,
                                      PostCommitSupportService postCommitSupportService,
                                      ExternalRefGenerator externalRefGenerator,
                                      CursorCodec cursorCodec) {
        this.scopeGuard = scopeGuard;
        this.organizerMemberMapper = organizerMemberMapper;
        this.userAccountMapper = userAccountMapper;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
        this.cursorCodec = cursorCodec;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrganizationViews.OrganizerMember> list(SecurityPrincipal principal,
                                                          String organizerRef,
                                                          String after,
                                                          Integer size) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        int pageSize = PageSupport.size(size);
        Long afterId = PageSupport.after(cursorCodec, after);
        List<OrganizerMemberRecord> rows = organizerMemberMapper.listByOrganizer(
                scope.organizer().getId(), afterId, pageSize);
        String next = PageSupport.nextAfter(cursorCodec, rows, pageSize, OrganizerMemberRecord::getId);
        return PageResponse.of(rows.stream().map(this::toView).toList(), next, rows.size());
    }

    @Override
    @Transactional
    public ServiceResult<OrganizationViews.OrganizerMember> grant(SecurityPrincipal principal,
                                                             String organizerRef,
                                                             GrantMemberRequest request,
                                                             String idempotencyKey) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        validatePeriod(request.effectiveAt(), request.expiresAt());
        String idemScope = "account:" + principal.accountId() + ":organizer:" + organizerRef
                + ":ORGANIZER_MEMBER_GRANTED";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                Sha256.hex("GRANT_MEMBER|" + request.accountRef() + "|"
                        + request.effectiveAt() + "|" + request.expiresAt()));
        if (decision.replayed()) {
            OrganizerMemberRecord replay = organizerMemberMapper.selectByRefAndOrganizer(
                    decision.previous().getResultResourceRef(), scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }

        UserAccount target = userAccountMapper.selectByAccountRef(request.accountRef());
        if (target == null || !"ACTIVE".equals(target.getAccountStatusCode())) {
            throw ApiExceptions.notFound();
        }
        ScopeGuard.RoleContext targetRole = scopeGuard.resolveApprovedRole(target.getId());
        if (!RoleCodes.ORGANIZER_ADMIN.equals(targetRole.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(targetRole.roleCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        List<OrganizerMemberRecord> existing = organizerMemberMapper.selectCurrentRowsByAccount(target.getId());
        if (!existing.isEmpty()) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        LocalDateTime now = LocalDateTime.now();
        OrganizerMember member = new OrganizerMember();
        member.setMemberRef(externalRefGenerator.generate("mem"));
        member.setOrganizerId(scope.organizer().getId());
        member.setAccountId(target.getId());
        member.setEffectiveAt(request.effectiveAt());
        member.setExpiresAt(request.expiresAt());
        member.setCurrent(true);
        member.setVersion(0L);
        member.setGrantedByAccountId(principal.accountId());
        member.setCreatedAt(now);
        member.setUpdatedAt(now);
        if (organizerMemberMapper.insert(member) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        String eventKey = externalRefGenerator.generate("evt");
        requiredAuditService.record(new AuditEvent(eventKey, "HUMAN", principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN, scope.organizer().getId(), null,
                "ORGANIZER_MEMBER_GRANTED", "ORGANIZER_MEMBER", member.getMemberRef(), "SUCCESS", null,
                null, decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "ORGANIZER_MEMBER", member.getMemberRef(), now));
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey, List.of(
                new com.zcx.service.notice.NoticeService.NotificationCommand(target.getId(), scope.organizer().getId(),
                        null, eventKey, "ORGANIZER_MEMBER_GRANTED", "组织成员关系已建立",
                        "你已获得组织成员资格。", principal.accountId())), scope.organizer().getId(), null));
        OrganizerMemberRecord result = organizerMemberMapper.selectByRefAndOrganizer(
                member.getMemberRef(), scope.organizer().getId());
        return new ServiceResult<>(toView(result), false);
    }

    @Override
    @Transactional
    public ServiceResult<OrganizationViews.OrganizerMember> revoke(SecurityPrincipal principal,
                                                              String organizerRef,
                                                              String memberRef,
                                                              RevokeRequest request,
                                                              String idempotencyKey) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        OrganizerMember current = organizerMemberMapper.selectByRefAndOrganizerForUpdate(
                memberRef, scope.organizer().getId());
        if (current == null) {
            throw ApiExceptions.notFound();
        }
        String idemScope = "account:" + principal.accountId() + ":organizer:" + organizerRef
                + ":ORGANIZER_MEMBER_REVOKED:" + memberRef;
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                Sha256.hex("REVOKE_MEMBER|" + memberRef + "|" + request.expectedVersion()
                        + "|" + request.reason()));
        if (decision.replayed()) {
            OrganizerMemberRecord replay = organizerMemberMapper.selectByRefAndOrganizer(
                    memberRef, scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }
        if (!current.isCurrent()) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!request.expectedVersion().equals(current.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        LocalDateTime now = LocalDateTime.now();
        if (organizerMemberMapper.revoke(current.getId(), request.expectedVersion(), principal.accountId(),
                now, request.reason(), now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String eventKey = externalRefGenerator.generate("evt");
        requiredAuditService.record(new AuditEvent(eventKey, "HUMAN", principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN, scope.organizer().getId(), null,
                "ORGANIZER_MEMBER_REVOKED", "ORGANIZER_MEMBER", memberRef, "SUCCESS", null,
                request.reason(), decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "ORGANIZER_MEMBER", memberRef, now));
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(eventKey, List.of(
                new com.zcx.service.notice.NoticeService.NotificationCommand(current.getAccountId(),
                        scope.organizer().getId(), null, eventKey, "ORGANIZER_MEMBER_REVOKED",
                        "组织成员关系已撤回", "你的组织成员资格已撤回。", principal.accountId())),
                scope.organizer().getId(), null));
        OrganizerMemberRecord result = organizerMemberMapper.selectByRefAndOrganizer(
                memberRef, scope.organizer().getId());
        return new ServiceResult<>(toView(result), false);
    }

    private void validatePeriod(LocalDateTime effectiveAt, LocalDateTime expiresAt) {
        if (expiresAt != null && !expiresAt.isAfter(effectiveAt)) {
            throw ApiExceptions.validation("expiresAt 必须晚于 effectiveAt。");
        }
    }

    private OrganizationViews.OrganizerMember toView(OrganizerMemberRecord row) {
        if (row == null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        return new OrganizationViews.OrganizerMember(row.getMemberRef(), row.getAccountRef(), row.getOrganizerRef(),
                row.getEffectiveAt(), row.getExpiresAt(), row.getRevokedAt(), row.isCurrent(), row.getVersion());
    }
}
