package com.zcx.service.organization.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.organization.AcceptOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.CreateOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.OrganizerInvitationQueryDTO;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.domain.entity.organization.OrganizerMemberInvitation;
import com.zcx.domain.query.organization.OrganizerInvitationRecord;
import com.zcx.domain.vo.organization.OrganizerInvitationViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.organization.OrganizerMemberInvitationMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.organization.OrganizerInvitationService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * R-04 邀请发现最小闭环实现：
 * 严守单组织约束，邀请码仅存 SHA-256 哈希，接受时行锁校验归属、时效与一次性使用。
 */
@Service
@Lazy
public class OrganizerInvitationServiceImpl implements OrganizerInvitationService {

    @jakarta.annotation.Resource
    private com.zcx.service.identity.RevocationCascadeService revocationCascade;

    private static final long DEFAULT_EXPIRES_IN_SECONDS = 86_400L;

    private final ScopeGuard scopeGuard;
    private final UserAccountMapper userAccountMapper;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final OrganizerMemberInvitationMapper invitationMapper;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;

    public OrganizerInvitationServiceImpl(ScopeGuard scopeGuard,
                                          UserAccountMapper userAccountMapper,
                                          OrganizerMemberMapper organizerMemberMapper,
                                          OrganizerMemberInvitationMapper invitationMapper,
                                          IdempotencyGuard idempotencyGuard,
                                          RequiredAuditService requiredAuditService,
                                          PostCommitSupportService postCommitSupportService,
                                          ExternalRefGenerator externalRefGenerator) {
        this.scopeGuard = scopeGuard;
        this.userAccountMapper = userAccountMapper;
        this.organizerMemberMapper = organizerMemberMapper;
        this.invitationMapper = invitationMapper;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional
    public ServiceResult<OrganizerInvitationViews.InvitationCreatedVO> create(
            SecurityPrincipal principal,
            String organizerRef,
            CreateOrganizerInvitationRequest request,
            String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        revocationCascade.lockOrganizationParents(scope.organizer().getId());
        String targetLogin = request.targetLoginIdentifier().trim();
        if (targetLogin.isEmpty()) {
            throw ApiExceptions.validation("目标登录标识不能为空。");
        }
        long ttlSeconds = request.expiresInSeconds() == null
                ? DEFAULT_EXPIRES_IN_SECONDS : request.expiresInSeconds();

        String idemScope = "account:" + principal.accountId() + ":organizer:" + organizerRef
                + ":ORGANIZER_INVITATION_CREATED";
        String fingerprint = "CREATE_INVITATION|" + targetLogin + "|" + ttlSeconds;
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey, fingerprint);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (decision.replayed()) {
            OrganizerInvitationRecord replay = invitationMapper.selectViewByRef(
                    decision.previous().getResultResourceRef());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(new OrganizerInvitationViews.InvitationCreatedVO(
                    replay.getInvitationRef(),
                    replay.getOrganizerRef(),
                    replay.getOrganizerDisplayName(),
                    replay.getTargetAccountRef(),
                    replay.getTargetLoginIdentifier(),
                    effectiveStatus(replay, now),
                    replay.getExpiresAt(),
                    replay.getCreatedAt(),
                    null), true);
        }

        UserAccount target = userAccountMapper.selectByLoginIdentifier(targetLogin);
        if (target == null || !"ACTIVE".equals(target.getAccountStatusCode())) {
            throw ApiExceptions.notFound();
        }
        ScopeGuard.RoleContext targetRole = scopeGuard.resolveApprovedRole(target.getId());
        if (!RoleCodes.ORGANIZER_STAFF.equals(targetRole.roleCode())
                && !RoleCodes.ORGANIZER_ADMIN.equals(targetRole.roleCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!organizerMemberMapper.selectCurrentRowsByAccount(target.getId()).isEmpty()) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (invitationMapper.existsActivePending(scope.organizer().getId(), target.getId(), now)) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        String inviteCode = externalRefGenerator.generate("invc");
        OrganizerMemberInvitation invitation = new OrganizerMemberInvitation();
        invitation.setInvitationRef(externalRefGenerator.generate("inv"));
        invitation.setOrganizerId(scope.organizer().getId());
        invitation.setInvitedByAccountId(principal.accountId());
        invitation.setTargetAccountId(target.getId());
        invitation.setTargetLoginIdentifier(target.getLoginIdentifier());
        invitation.setInviteCodeHash(Sha256.hex(inviteCode));
        invitation.setInvitationStatusCode("PENDING");
        invitation.setExpiresAt(now.plusSeconds(ttlSeconds));
        invitation.setVersion(0L);
        invitation.setCreatedAt(now);
        invitation.setUpdatedAt(now);
        if (invitationMapper.insert(invitation) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"),
                "HUMAN",
                principal.accountId(),
                RoleCodes.ORGANIZER_ADMIN,
                scope.organizer().getId(),
                null,
                "ORGANIZER_INVITATION_CREATED",
                "ORGANIZER_INVITATION",
                invitation.getInvitationRef(),
                "SUCCESS",
                null,
                null,
                decision.scope(),
                decision.keyHash(),
                decision.requestFingerprint(),
                "ORGANIZER_INVITATION",
                invitation.getInvitationRef(),
                now));

        return new ServiceResult<>(new OrganizerInvitationViews.InvitationCreatedVO(
                invitation.getInvitationRef(),
                scope.organizer().getOrganizerRef(),
                scope.organizer().getDisplayName(),
                target.getAccountRef(),
                target.getLoginIdentifier(),
                "PENDING",
                invitation.getExpiresAt(),
                now,
                inviteCode), false);
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerInvitationViews.InvitationListVO listByOrganizer(SecurityPrincipal principal,
                                                                     String organizerRef,
                                                                     OrganizerInvitationQueryDTO query) {
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<OrganizerInvitationRecord> rows = invitationMapper.listByOrganizer(scope.organizer().getId());
        PageInfo<OrganizerInvitationRecord> page = new PageInfo<>(rows);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return new OrganizerInvitationViews.InvitationListVO(
                rows.stream().map(row -> toView(row, now)).toList(),
                page.getTotal(),
                page.getPageNum(),
                page.getPageSize(),
                page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerInvitationViews.InvitationListVO listMine(SecurityPrincipal principal,
                                                              OrganizerInvitationQueryDTO query) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        scopeGuard.resolveApprovedRole(principal.accountId());
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<OrganizerInvitationRecord> rows = invitationMapper.listByTargetAccount(principal.accountId());
        PageInfo<OrganizerInvitationRecord> page = new PageInfo<>(rows);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return new OrganizerInvitationViews.InvitationListVO(
                rows.stream().map(row -> toView(row, now)).toList(),
                page.getTotal(),
                page.getPageNum(),
                page.getPageSize(),
                page.getPages());
    }

    @Override
    @Transactional
    public ServiceResult<OrganizerInvitationViews.InvitationVO> accept(SecurityPrincipal principal,
                                                                       AcceptOrganizerInvitationRequest request,
                                                                       String idempotencyKey) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        revocationCascade.serializeAccessChanges();
        OrganizerMemberInvitation observed=invitationMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<OrganizerMemberInvitation>()
                .eq("invite_code_hash",Sha256.hex(request.inviteCode())));
        if(observed==null || !principal.accountId().equals(observed.getTargetAccountId())) { throw ApiExceptions.notFound(); }
        revocationCascade.lockOrganizationParents(observed.getOrganizerId());
        userAccountMapper.selectByAccountRefForShare(principal.accountRef());
        ScopeGuard.RoleContext actor = scopeGuard.resolveApprovedRole(principal.accountId());
        String codeHash = Sha256.hex(request.inviteCode());
        String idemScope = "account:" + principal.accountId() + ":ORGANIZER_INVITATION_ACCEPTED";
        String fingerprint = "ACCEPT_INVITATION|" + codeHash + "|" + Objects.toString(request.invitationRef(), "");
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey, fingerprint);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (decision.replayed()) {
            OrganizerInvitationRecord replay = invitationMapper.selectViewByRef(
                    decision.previous().getResultResourceRef());
            if (replay == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            return new ServiceResult<>(toView(replay, now), true);
        }

        OrganizerMemberInvitation invitation = invitationMapper.selectByCodeHashForUpdate(codeHash);
        if (invitation == null
                || !principal.accountId().equals(invitation.getTargetAccountId())
                || (request.invitationRef() != null && !request.invitationRef().equals(invitation.getInvitationRef()))) {
            throw ApiExceptions.notFound();
        }
        if ("ACCEPTED".equals(invitation.getInvitationStatusCode())) {
            throw ApiExceptions.businessPrecondition("INVITATION_ALREADY_USED");
        }
        if ("EXPIRED".equals(invitation.getInvitationStatusCode()) || !invitation.getExpiresAt().isAfter(now)) {
            throw ApiExceptions.businessPrecondition("INVITATION_EXPIRED");
        }
        if (!"PENDING".equals(invitation.getInvitationStatusCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!RoleCodes.ORGANIZER_STAFF.equals(actor.roleCode())
                && !RoleCodes.ORGANIZER_ADMIN.equals(actor.roleCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!organizerMemberMapper.selectCurrentRowsByAccount(principal.accountId()).isEmpty()) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        OrganizerMember member = new OrganizerMember();
        member.setMemberRef(externalRefGenerator.generate("mem"));
        member.setOrganizerId(invitation.getOrganizerId());
        member.setAccountId(principal.accountId());
        member.setEffectiveAt(now);
        member.setExpiresAt(null);
        member.setCurrent(true);
        member.setVersion(0L);
        member.setGrantedByAccountId(invitation.getInvitedByAccountId());
        member.setCreatedAt(now);
        member.setUpdatedAt(now);
        if (organizerMemberMapper.insert(member) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        if (invitationMapper.markAccepted(invitation.getId(), invitation.getVersion(), now,
                principal.accountId(), member.getMemberRef(), now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }

        String eventKey = externalRefGenerator.generate("evt");
        requiredAuditService.record(new AuditEvent(
                eventKey,
                "HUMAN",
                principal.accountId(),
                actor.roleCode(),
                invitation.getOrganizerId(),
                null,
                "ORGANIZER_INVITATION_ACCEPTED",
                "ORGANIZER_INVITATION",
                invitation.getInvitationRef(),
                "SUCCESS",
                null,
                null,
                decision.scope(),
                decision.keyHash(),
                decision.requestFingerprint(),
                "ORGANIZER_INVITATION",
                invitation.getInvitationRef(),
                now));

        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"),
                "HUMAN",
                principal.accountId(),
                actor.roleCode(),
                invitation.getOrganizerId(),
                null,
                "ORGANIZER_MEMBER_GRANTED",
                "ORGANIZER_MEMBER",
                member.getMemberRef(),
                "SUCCESS",
                "INVITATION_ACCEPTED",
                null,
                null,
                null,
                null,
                "ORGANIZER_MEMBER",
                member.getMemberRef(),
                now));

        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(
                eventKey,
                List.of(new NoticeService.NotificationCommand(
                        invitation.getInvitedByAccountId(),
                        invitation.getOrganizerId(),
                        null,
                        eventKey,
                        "ORGANIZER_INVITATION_ACCEPTED",
                        "组织成员邀请已被接受",
                        "受邀账号 " + invitation.getTargetLoginIdentifier() + " 已接受邀请并加入本组织。",
                        principal.accountId())),
                invitation.getOrganizerId(),
                null));

        OrganizerInvitationRecord accepted = invitationMapper.selectViewByRef(invitation.getInvitationRef());
        if (accepted == null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        return new ServiceResult<>(toView(accepted, now), false);
    }

    private OrganizerInvitationViews.InvitationVO toView(OrganizerInvitationRecord row, LocalDateTime now) {
        return new OrganizerInvitationViews.InvitationVO(
                row.getInvitationRef(),
                row.getOrganizerRef(),
                row.getOrganizerDisplayName(),
                row.getTargetAccountRef(),
                row.getTargetLoginIdentifier(),
                effectiveStatus(row, now),
                row.getExpiresAt(),
                row.getAcceptedAt(),
                row.getResultingMemberRef(),
                row.getCreatedAt());
    }

    private String effectiveStatus(OrganizerInvitationRecord row, LocalDateTime now) {
        if ("PENDING".equals(row.getInvitationStatusCode())
                && row.getExpiresAt() != null
                && !row.getExpiresAt().isAfter(now)) {
            return "EXPIRED";
        }
        return row.getInvitationStatusCode();
    }
}
