package com.zcx.service.organization.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.organization.OrganizerMemberQueryDTO;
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
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;

/** 成员事实与审计在同一业务事务内；通知只安排在提交后。 */
@Service
@Lazy
public class OrganizerMemberServiceImpl implements OrganizerMemberService {

    @jakarta.annotation.Resource
    private com.zcx.service.identity.RevocationCascadeService revocationCascade;
    @jakarta.annotation.Resource
    private com.zcx.mapper.identity.AccountRoleMapper accountRoles;

    private final ScopeGuard scopeGuard;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final UserAccountMapper userAccountMapper;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;

    public OrganizerMemberServiceImpl(ScopeGuard scopeGuard,
                                      OrganizerMemberMapper organizerMemberMapper,
                                      UserAccountMapper userAccountMapper,
                                      IdempotencyGuard idempotencyGuard,
                                      RequiredAuditService requiredAuditService,
                                      PostCommitSupportService postCommitSupportService,
                                      ExternalRefGenerator externalRefGenerator) {
        this.scopeGuard = scopeGuard;
        this.organizerMemberMapper = organizerMemberMapper;
        this.userAccountMapper = userAccountMapper;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizationViews.OrganizerMemberListVO list(SecurityPrincipal principal,
                                                          String organizerRef,
                                                          OrganizerMemberQueryDTO query) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<OrganizerMemberRecord> rows = organizerMemberMapper.listByOrganizer(scope.organizer().getId());
        PageInfo<OrganizerMemberRecord> page = new PageInfo<>(rows);
        return new OrganizationViews.OrganizerMemberListVO(rows.stream().map(this::toView).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional
    public ServiceResult<OrganizationViews.OrganizerMember> grant(SecurityPrincipal principal,
                                                             String organizerRef,
                                                             GrantMemberRequest request,
                                                             String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        revocationCascade.lockOrganizationParents(scope.organizer().getId());
        validatePeriod(request.effectiveAt(), request.expiresAt());
        String idemScope = "account:" + principal.accountId() + ":organizer:" + organizerRef
                + ":ORGANIZER_MEMBER_GRANTED";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                "GRANT_MEMBER|" + request.accountRef() + "|"
                        + request.effectiveAt() + "|" + request.expiresAt());
        if (decision.replayed()) {
            OrganizerMemberRecord replay = organizerMemberMapper.selectByRefAndOrganizer(
                    decision.previous().getResultResourceRef(), scope.organizer().getId());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay), true);
        }

        UserAccount target = userAccountMapper.selectByAccountRefForShare(request.accountRef());
        if (target == null || !"ACTIVE".equals(target.getAccountStatusCode())) {
            throw ApiExceptions.notFound();
        }
        var targetRoles=accountRoles.selectCurrentRolesForUpdate(target.getId(),LocalDateTime.now(ZoneOffset.UTC));
        if (targetRoles.size()!=1 || (!RoleCodes.ORGANIZER_ADMIN.equals(targetRoles.get(0).getRoleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(targetRoles.get(0).getRoleCode()))) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        List<OrganizerMemberRecord> existing = organizerMemberMapper.selectCurrentRowsForUpdate(target.getId());
        if (!existing.isEmpty()) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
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
        revocationCascade.serializeAccessChanges();
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        var parents=revocationCascade.lockOrganizationParents(scope.organizer().getId());
        OrganizerMemberRecord target = organizerMemberMapper.selectByRefAndOrganizer(memberRef, scope.organizer().getId());
        if (target == null) { throw ApiExceptions.notFound(); }
        userAccountMapper.selectByAccountRefForShare(target.getAccountRef());
        OrganizerMember current = organizerMemberMapper.selectByRefAndOrganizerForUpdate(
                memberRef, scope.organizer().getId());
        if (current == null) {
            throw ApiExceptions.notFound();
        }
        String idemScope = "account:" + principal.accountId() + ":organizer:" + organizerRef
                + ":ORGANIZER_MEMBER_REVOKED:" + memberRef;
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey,
                "REVOKE_MEMBER|" + memberRef + "|" + request.expectedVersion()
                        + "|" + request.reason());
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
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (organizerMemberMapper.revoke(current.getId(), request.expectedVersion(), principal.accountId(),
                now, request.reason(), now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        revocationCascade.memberRevoked(principal,current,RoleCodes.ORGANIZER_ADMIN,parents);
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
