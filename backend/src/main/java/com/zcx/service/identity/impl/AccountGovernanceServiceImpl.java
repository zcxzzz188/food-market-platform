package com.zcx.service.identity.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.identity.ChangePasswordRequest;
import com.zcx.domain.dto.identity.CreateManagedAccountRequest;
import com.zcx.domain.dto.organization.CreateOrganizerRequest;
import com.zcx.domain.entity.identity.AccountRole;
import com.zcx.domain.entity.identity.BusinessRole;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerMember;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.vo.identity.AccountGovernanceViews;
import com.zcx.mapper.identity.AccountRoleMapper;
import com.zcx.mapper.identity.AuthRefreshTokenMapper;
import com.zcx.mapper.identity.BusinessRoleMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.mapper.organization.OrganizerMemberMapper;
import com.zcx.security.CookieService;
import com.zcx.security.PasswordPolicy;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.AccountGovernanceService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * R-01 账号与组织生命周期最小闭环实现：
 * 1) 本人改密：严禁代改他人密码，校验旧密与口令策略，撤销该账号全部活跃会话并写审计；
 * 2) 受控开户：仅 PLATFORM_ADMIN 可建号，默认最小权限禁授 PLATFORM_ADMIN，初始密码强制满足口令策略且首次登录必改密；
 * 3) 建组织：仅 PLATFORM_ADMIN 可建组织并绑定有效 ORGANIZER_ADMIN 成员（严守单组织约束），同事务落审计。
 */
@Service
@Lazy
public class AccountGovernanceServiceImpl implements AccountGovernanceService {

    @jakarta.annotation.Resource
    private com.zcx.mapper.identity.RevocationCascadeMapper revocationMapper;
    @jakarta.annotation.Resource
    private com.zcx.service.identity.RevocationCascadeService revocationCascade;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<String> revokeRole(SecurityPrincipal principal, String accountRef, String roleCode, String reason, String key) {
        if (roleCode==null) { throw ApiExceptions.validation("撤销角色须显式指定 roleCode。"); }
        return changeAccess(principal,accountRef,roleCode,reason,key);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<String> disableAccount(SecurityPrincipal principal, String accountRef, String reason, String key) {
        return changeAccess(principal,accountRef,null,reason,key);
    }

    private ServiceResult<String> changeAccess(SecurityPrincipal principal,String accountRef,String roleCode,String reason,String key) {
        revocationCascade.serializeAccessChanges();
        requirePlatformAdmin(principal);
        if (reason==null || reason.isBlank() || reason.length()>500 || (roleCode!=null && !RoleCodes.isApproved(roleCode))) {
            throw ApiExceptions.validation("撤权须提供合法角色与处理原因。");
        }
        UserAccount observed=userAccountMapper.selectByAccountRef(accountRef);
        if(observed==null) { throw ApiExceptions.notFound(); }
        var parents=revocationCascade.lockAccountParents(observed.getId());
        // 共享锁阻止登录/刷新签发，同时允许已在途业务写入账号外键，先完成责任交接。
        UserAccount account=userAccountMapper.selectByAccountRefForShare(accountRef);
        if (account==null) { throw ApiExceptions.notFound(); }
        String action=roleCode==null?"ACCOUNT_DISABLED":"ACCOUNT_ROLE_REVOKED";
        var idem=idempotencyGuard.begin(action+":"+principal.accountId()+":"+accountRef,key,
                action+"|"+roleCode+"|"+reason);
        if (idem.replayed()) { return new ServiceResult<>(accountRef,true); }
        LocalDateTime now=LocalDateTime.now(ZoneOffset.UTC);
        int changed=roleCode==null?("ACTIVE".equals(account.getAccountStatusCode())?1:0):accountRoleMapper.revoke(account.getId(),roleCode,now);
        if (changed>0) {
            for (OrganizerMember member:revocationMapper.membersForUpdate(account.getId())) {
                revocationCascade.requireParents(parents,member.getOrganizerId(),null);
                if (organizerMemberMapper.revoke(member.getId(),member.getVersion(),principal.accountId(),now,"ACCOUNT_ACCESS_REVOKED",now)!=1) {
                    throw ApiExceptions.concurrencyConflict();
                }
                revocationCascade.memberRevoked(principal,member,RoleCodes.PLATFORM_ADMIN,parents);
            }
            revocationCascade.accountResponsibilities(principal,account.getId(),parents);
            authRefreshTokenMapper.revokeAllActiveByAccount(account.getId(),now,action);
            if (roleCode==null) {
                // 交接后才升级账号锁；不得持待办/会话锁反向等待在途业务的账号共享锁。
                try {
                    userAccountMapper.selectByAccountRefForUpdateNowait(accountRef);
                } catch (org.springframework.dao.PessimisticLockingFailureException conflict) {
                    throw ApiExceptions.concurrencyConflict();
                }
                if (userAccountMapper.disable(account.getId(),now)!=1) { throw ApiExceptions.concurrencyConflict(); }
            }
        }
        requiredAuditService.record(new AuditEvent(externalRefGenerator.generate("evt"),"HUMAN",principal.accountId(),
                RoleCodes.PLATFORM_ADMIN,null,null,action,"USER_ACCOUNT",accountRef,"SUCCESS",roleCode,reason,
                idem.scope(),idem.keyHash(),idem.requestFingerprint(),"USER_ACCOUNT",accountRef,now));
        return new ServiceResult<>(accountRef,false);
    }

    private final ScopeGuard scopeGuard;
    private final UserAccountMapper userAccountMapper;
    private final BusinessRoleMapper businessRoleMapper;
    private final AccountRoleMapper accountRoleMapper;
    private final AuthRefreshTokenMapper authRefreshTokenMapper;
    private final OrganizerMapper organizerMapper;
    private final OrganizerMemberMapper organizerMemberMapper;
    private final PasswordEncoder passwordEncoder;
    private final CookieService cookieService;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;

    public AccountGovernanceServiceImpl(ScopeGuard scopeGuard,
                                        UserAccountMapper userAccountMapper,
                                        BusinessRoleMapper businessRoleMapper,
                                        AccountRoleMapper accountRoleMapper,
                                        AuthRefreshTokenMapper authRefreshTokenMapper,
                                        OrganizerMapper organizerMapper,
                                        OrganizerMemberMapper organizerMemberMapper,
                                        PasswordEncoder passwordEncoder,
                                        CookieService cookieService,
                                        IdempotencyGuard idempotencyGuard,
                                        RequiredAuditService requiredAuditService,
                                        PostCommitSupportService postCommitSupportService,
                                        ExternalRefGenerator externalRefGenerator) {
        this.scopeGuard = scopeGuard;
        this.userAccountMapper = userAccountMapper;
        this.businessRoleMapper = businessRoleMapper;
        this.accountRoleMapper = accountRoleMapper;
        this.authRefreshTokenMapper = authRefreshTokenMapper;
        this.organizerMapper = organizerMapper;
        this.organizerMemberMapper = organizerMemberMapper;
        this.passwordEncoder = passwordEncoder;
        this.cookieService = cookieService;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional
    public AccountGovernanceViews.PasswordChangedVO changeMyPassword(SecurityPrincipal principal,
                                                                     ChangePasswordRequest request,
                                                                     HttpServletRequest httpRequest,
                                                                     HttpServletResponse httpResponse) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        if (request.accountRef() != null && !request.accountRef().equals(principal.accountRef())) {
            throw ApiExceptions.forbidden();
        }
        UserAccount account = userAccountMapper.selectByAccountRefForUpdate(principal.accountRef());
        if (account == null || !"ACTIVE".equals(account.getAccountStatusCode())) {
            throw ApiExceptions.unauthenticated();
        }
        if (PasswordPolicy.exceedsMaxBytes(request.currentPassword())
                || !passwordEncoder.matches(request.currentPassword(), account.getPasswordHash())) {
            throw ApiExceptions.authenticationFailed();
        }
        PasswordPolicy.validateNewPassword(request.newPassword(), account.getLoginIdentifier());
        if (passwordEncoder.matches(request.newPassword(), account.getPasswordHash())) {
            throw ApiExceptions.validation("新密码不能与当前密码相同。");
        }

        ScopeGuard.RoleContext roleContext = scopeGuard.resolveApprovedRole(account.getId());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        boolean wasForced = account.isMustChangePassword();
        String newHash = passwordEncoder.encode(request.newPassword());
        if (userAccountMapper.updatePassword(account.getId(), newHash, false, now, now) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        authRefreshTokenMapper.revokeAllActiveByAccount(account.getId(), now, "PASSWORD_CHANGED");

        Long organizerId = roleContext.currentMembers() != null && roleContext.currentMembers().size() == 1
                ? roleContext.currentMembers().get(0).getOrganizerId() : null;
        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"),
                "HUMAN",
                account.getId(),
                roleContext.roleCode(),
                organizerId,
                null,
                "ACCOUNT_PASSWORD_CHANGED",
                "USER_ACCOUNT",
                account.getAccountRef(),
                "SUCCESS",
                wasForced ? "INITIAL_PASSWORD_CHANGE" : "SELF_CHANGE",
                null,
                null,
                null,
                null,
                "USER_ACCOUNT",
                account.getAccountRef(),
                now));

        if (httpRequest != null && httpResponse != null) {
            cookieService.clear(httpRequest, httpResponse);
        }
        return new AccountGovernanceViews.PasswordChangedVO(account.getAccountRef(), now, true);
    }

    @Override
    @Transactional
    public ServiceResult<AccountGovernanceViews.ManagedAccountVO> createManagedAccount(
            SecurityPrincipal principal,
            CreateManagedAccountRequest request,
            String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.RoleContext actor = requirePlatformAdmin(principal);
        String loginIdentifier = request.loginIdentifier().trim();
        String roleCode = request.roleCode();
        if (RoleCodes.PLATFORM_ADMIN.equals(roleCode) || !RoleCodes.isApproved(roleCode)) {
            throw ApiExceptions.validation("受控开户须显式指定合法业务角色，不得授予平台管理员角色。");
        }
        PasswordPolicy.validateNewPassword(request.initialPassword(), loginIdentifier);
        boolean organizerRole = RoleCodes.ORGANIZER_ADMIN.equals(roleCode) || RoleCodes.ORGANIZER_STAFF.equals(roleCode);
        if (!organizerRole && request.organizerRef() != null) {
            throw ApiExceptions.validation("非组织角色不能绑定所属组织。");
        }

        String idemScope = "account:" + principal.accountId() + ":ADMIN_ACCOUNT_CREATED";
        String fingerprint = "CREATE_ACCOUNT|" + loginIdentifier + "|" + roleCode + "|"
                + Objects.toString(request.organizerRef(), "") + "|" + Sha256.hex(request.initialPassword());
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey, fingerprint);
        if (decision.replayed()) {
            UserAccount existing = userAccountMapper.selectByAccountRef(decision.previous().getResultResourceRef());
            if (existing == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            List<OrganizerMemberRecord> members = organizerMemberMapper.selectCurrentRowsByAccount(existing.getId());
            OrganizerMemberRecord member = members.isEmpty() ? null : members.get(0);
            return new ServiceResult<>(new AccountGovernanceViews.ManagedAccountVO(
                    existing.getAccountRef(),
                    existing.getLoginIdentifier(),
                    roleCode,
                    existing.getAccountStatusCode(),
                    member == null ? null : member.getOrganizerRef(),
                    member == null ? null : member.getMemberRef(),
                    existing.isMustChangePassword(),
                    existing.getCreatedAt()), true);
        }

        if (userAccountMapper.selectByLoginIdentifier(loginIdentifier) != null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        BusinessRole role = businessRoleMapper.selectEffectiveByCode(roleCode);
        if (role == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        Organizer organizer = null;
        if (request.organizerRef() != null) {
            organizer = organizerMapper.selectByRef(request.organizerRef());
            if (organizer == null) {
                throw ApiExceptions.notFound();
            }
            revocationCascade.lockOrganizationParents(organizer.getId());
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        UserAccount account = new UserAccount();
        account.setAccountRef(externalRefGenerator.generate("acct"));
        account.setLoginIdentifier(loginIdentifier);
        account.setPasswordHash(passwordEncoder.encode(request.initialPassword()));
        account.setAccountStatusCode("ACTIVE");
        account.setMustChangePassword(true);
        account.setPasswordUpdatedAt(null);
        account.setCreatedAt(now);
        account.setUpdatedAt(now);
        if (userAccountMapper.insert(account) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        AccountRole accountRole = new AccountRole();
        accountRole.setAccountId(account.getId());
        accountRole.setRoleId(role.getId());
        accountRole.setEffectiveAt(now);
        accountRole.setRevokedAt(null);
        accountRole.setCreatedAt(now);
        if (accountRoleMapper.insert(accountRole) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        OrganizerMember member = null;
        if (organizer != null) {
            member = new OrganizerMember();
            member.setMemberRef(externalRefGenerator.generate("mem"));
            member.setOrganizerId(organizer.getId());
            member.setAccountId(account.getId());
            member.setEffectiveAt(now);
            member.setExpiresAt(null);
            member.setCurrent(true);
            member.setVersion(0L);
            member.setGrantedByAccountId(principal.accountId());
            member.setCreatedAt(now);
            member.setUpdatedAt(now);
            if (organizerMemberMapper.insert(member) != 1) {
                throw ApiExceptions.conflict("CONFLICT");
            }
        }

        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"),
                "HUMAN",
                principal.accountId(),
                actor.roleCode(),
                organizer == null ? null : organizer.getId(),
                null,
                "ACCOUNT_CREATED",
                "USER_ACCOUNT",
                account.getAccountRef(),
                "SUCCESS",
                roleCode,
                null,
                decision.scope(),
                decision.keyHash(),
                decision.requestFingerprint(),
                "USER_ACCOUNT",
                account.getAccountRef(),
                now));

        if (member != null) {
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"),
                    "HUMAN",
                    principal.accountId(),
                    actor.roleCode(),
                    organizer.getId(),
                    null,
                    "ORGANIZER_MEMBER_GRANTED",
                    "ORGANIZER_MEMBER",
                    member.getMemberRef(),
                    "SUCCESS",
                    "ACCOUNT_PROVISIONING",
                    null,
                    null,
                    null,
                    null,
                    "ORGANIZER_MEMBER",
                    member.getMemberRef(),
                    now));
        }

        return new ServiceResult<>(new AccountGovernanceViews.ManagedAccountVO(
                account.getAccountRef(),
                account.getLoginIdentifier(),
                roleCode,
                account.getAccountStatusCode(),
                organizer == null ? null : organizer.getOrganizerRef(),
                member == null ? null : member.getMemberRef(),
                account.isMustChangePassword(),
                now), false);
    }

    @Override
    @Transactional
    public ServiceResult<AccountGovernanceViews.OrganizerCreatedVO> createOrganizer(
            SecurityPrincipal principal,
            CreateOrganizerRequest request,
            String idempotencyKey) {
        revocationCascade.serializeAccessChanges();
        ScopeGuard.RoleContext actor = requirePlatformAdmin(principal);
        String displayName = request.displayName().trim();
        if (displayName.isEmpty()) {
            throw ApiExceptions.validation("组织名称不能为空。");
        }

        String idemScope = "account:" + principal.accountId() + ":ORGANIZER_CREATED";
        String fingerprint = "CREATE_ORGANIZER|" + displayName + "|" + request.adminAccountRef();
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(idemScope, idempotencyKey, fingerprint);
        if (decision.replayed()) {
            Organizer existing = organizerMapper.selectByRef(decision.previous().getResultResourceRef());
            if (existing == null) {
                throw ApiExceptions.conflict("CONFLICT");
            }
            UserAccount adminAccount = userAccountMapper.selectByAccountRef(request.adminAccountRef());
            String memberRef = null;
            if (adminAccount != null) {
                OrganizerMember existingMember = organizerMemberMapper.selectCurrentEntityByOrganizerAndAccount(
                        existing.getId(), adminAccount.getId(), LocalDateTime.now(ZoneOffset.UTC));
                if (existingMember != null) {
                    memberRef = existingMember.getMemberRef();
                }
            }
            return new ServiceResult<>(new AccountGovernanceViews.OrganizerCreatedVO(
                    existing.getOrganizerRef(),
                    existing.getDisplayName(),
                    request.adminAccountRef(),
                    memberRef,
                    existing.getCreatedAt()), true);
        }

        UserAccount adminAccount = userAccountMapper.selectByAccountRefForShare(request.adminAccountRef());
        if (adminAccount == null || !"ACTIVE".equals(adminAccount.getAccountStatusCode())) {
            throw ApiExceptions.notFound();
        }
        var adminRoles=accountRoleMapper.selectCurrentRolesForUpdate(adminAccount.getId(),LocalDateTime.now(ZoneOffset.UTC));
        if (adminRoles.size()!=1 || !RoleCodes.ORGANIZER_ADMIN.equals(adminRoles.get(0).getRoleCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        if (!organizerMemberMapper.selectCurrentRowsForUpdate(adminAccount.getId()).isEmpty()) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Organizer organizer = new Organizer();
        organizer.setOrganizerRef(externalRefGenerator.generate("org"));
        organizer.setDisplayName(displayName);
        organizer.setCreatedByAccountId(principal.accountId());
        organizer.setVersion(0L);
        organizer.setCreatedAt(now);
        organizer.setUpdatedAt(now);
        if (organizerMapper.insert(organizer) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        OrganizerMember member = new OrganizerMember();
        member.setMemberRef(externalRefGenerator.generate("mem"));
        member.setOrganizerId(organizer.getId());
        member.setAccountId(adminAccount.getId());
        member.setEffectiveAt(now);
        member.setExpiresAt(null);
        member.setCurrent(true);
        member.setVersion(0L);
        member.setGrantedByAccountId(principal.accountId());
        member.setCreatedAt(now);
        member.setUpdatedAt(now);
        if (organizerMemberMapper.insert(member) != 1) {
            throw ApiExceptions.conflict("CONFLICT");
        }

        String eventKey = externalRefGenerator.generate("evt");
        requiredAuditService.record(new AuditEvent(
                eventKey,
                "HUMAN",
                principal.accountId(),
                actor.roleCode(),
                organizer.getId(),
                null,
                "ORGANIZER_CREATED",
                "ORGANIZER",
                organizer.getOrganizerRef(),
                "SUCCESS",
                null,
                null,
                decision.scope(),
                decision.keyHash(),
                decision.requestFingerprint(),
                "ORGANIZER",
                organizer.getOrganizerRef(),
                now));

        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"),
                "HUMAN",
                principal.accountId(),
                actor.roleCode(),
                organizer.getId(),
                null,
                "ORGANIZER_MEMBER_GRANTED",
                "ORGANIZER_MEMBER",
                member.getMemberRef(),
                "SUCCESS",
                "ORGANIZER_ADMIN_ASSIGNMENT",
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
                        adminAccount.getId(),
                        organizer.getId(),
                        null,
                        eventKey,
                        "ORGANIZER_CREATED",
                        "已为你建立主办组织管理归属",
                        "平台管理员已创建主办组织“" + displayName + "”并指定你为组织管理员。",
                        principal.accountId())),
                organizer.getId(),
                null));

        return new ServiceResult<>(new AccountGovernanceViews.OrganizerCreatedVO(
                organizer.getOrganizerRef(),
                organizer.getDisplayName(),
                adminAccount.getAccountRef(),
                member.getMemberRef(),
                now), false);
    }

    private ScopeGuard.RoleContext requirePlatformAdmin(SecurityPrincipal principal) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        ScopeGuard.RoleContext context = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!RoleCodes.PLATFORM_ADMIN.equals(context.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return context;
    }
}
