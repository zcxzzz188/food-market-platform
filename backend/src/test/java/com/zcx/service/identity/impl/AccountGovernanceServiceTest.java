package com.zcx.service.identity.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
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
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountGovernanceServiceTest {

    private static final String ADMIN_REF = "acct_11111111111111111111111111111111";
    private static final String USER_REF = "acct_22222222222222222222222222222222";
    private static final String OTHER_REF = "acct_33333333333333333333333333333333";
    private static final String ORG_REF = "org_44444444444444444444444444444444";

    private ScopeGuard scopeGuard;
    private UserAccountMapper userAccountMapper;
    private BusinessRoleMapper businessRoleMapper;
    private AccountRoleMapper accountRoleMapper;
    private AuthRefreshTokenMapper authRefreshTokenMapper;
    private OrganizerMapper organizerMapper;
    private OrganizerMemberMapper organizerMemberMapper;
    private PasswordEncoder passwordEncoder;
    private CookieService cookieService;
    private IdempotencyGuard idempotencyGuard;
    private RequiredAuditService auditService;
    private PostCommitSupportService postCommitSupportService;
    private AccountGovernanceServiceImpl service;

    @BeforeEach
    void setUp() {
        scopeGuard = mock(ScopeGuard.class);
        userAccountMapper = mock(UserAccountMapper.class);
        businessRoleMapper = mock(BusinessRoleMapper.class);
        accountRoleMapper = mock(AccountRoleMapper.class);
        authRefreshTokenMapper = mock(AuthRefreshTokenMapper.class);
        organizerMapper = mock(OrganizerMapper.class);
        organizerMemberMapper = mock(OrganizerMemberMapper.class);
        passwordEncoder = new BCryptPasswordEncoder();
        cookieService = mock(CookieService.class);
        idempotencyGuard = mock(IdempotencyGuard.class);
        auditService = mock(RequiredAuditService.class);
        postCommitSupportService = mock(PostCommitSupportService.class);

        service = new AccountGovernanceServiceImpl(
                scopeGuard, userAccountMapper, businessRoleMapper, accountRoleMapper,
                authRefreshTokenMapper, organizerMapper, organizerMemberMapper,
                passwordEncoder, cookieService, idempotencyGuard, auditService,
                postCommitSupportService, new ExternalRefGenerator());
        org.springframework.test.util.ReflectionTestUtils.setField(service,"revocationCascade",mock(com.zcx.service.identity.RevocationCascadeService.class));
    }

    @Test
    void changeMyPasswordValidatesOldPasswordRevokesAllSessionsAndAuditsWithoutSecret() {
        UserAccount user = activeAccount(20L, USER_REF, "merchant_demo", "OldPass#123", true);
        when(userAccountMapper.selectByAccountRefForUpdate(USER_REF)).thenReturn(user);
        when(scopeGuard.resolveApprovedRole(20L))
                .thenReturn(new ScopeGuard.RoleContext(user, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(userAccountMapper.updatePassword(eq(20L), anyString(), eq(false), any(), any())).thenReturn(1);
        when(authRefreshTokenMapper.revokeAllActiveByAccount(eq(20L), any(), eq("PASSWORD_CHANGED"))).thenReturn(2);

        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        MockHttpServletResponse httpResponse = new MockHttpServletResponse();
        AccountGovernanceViews.PasswordChangedVO result = service.changeMyPassword(
                new SecurityPrincipal(20L, USER_REF, "fam_1"),
                new ChangePasswordRequest(null, "OldPass#123", "NewStrong#456"),
                httpRequest, httpResponse);

        assertEquals(USER_REF, result.accountRef());
        assertTrue(result.sessionsRevoked());
        verify(userAccountMapper).updatePassword(eq(20L), argThat(hash -> passwordEncoder.matches("NewStrong#456", hash)),
                eq(false), any(), any());
        verify(authRefreshTokenMapper).revokeAllActiveByAccount(eq(20L), any(), eq("PASSWORD_CHANGED"));
        verify(cookieService).clear(httpRequest, httpResponse);
        verify(auditService).record(argThat(event -> "ACCOUNT_PASSWORD_CHANGED".equals(event.actionCode())
                && "INITIAL_PASSWORD_CHANGE".equals(event.reasonCode())
                && USER_REF.equals(event.targetRef())
                && event.reasonSummary() == null));
    }

    @Test
    void changeMyPasswordRejectsOtherAccountRefWrongOldPasswordAndWeakNewPassword() {
        UserAccount user = activeAccount(20L, USER_REF, "merchant_demo", "OldPass#123", false);
        when(userAccountMapper.selectByAccountRefForUpdate(USER_REF)).thenReturn(user);
        SecurityPrincipal principal = new SecurityPrincipal(20L, USER_REF, "fam_1");

        BusinessException otherAccount = assertThrows(BusinessException.class,
                () -> service.changeMyPassword(principal,
                        new ChangePasswordRequest(OTHER_REF, "OldPass#123", "NewStrong#456"), null, null));
        assertEquals("FORBIDDEN", otherAccount.getErrorCode().name());

        BusinessException wrongOld = assertThrows(BusinessException.class,
                () -> service.changeMyPassword(principal,
                        new ChangePasswordRequest(null, "WrongOld#123", "NewStrong#456"), null, null));
        assertEquals("AUTHENTICATION_FAILED", wrongOld.getErrorCode().name());

        BusinessException weakNew = assertThrows(BusinessException.class,
                () -> service.changeMyPassword(principal,
                        new ChangePasswordRequest(null, "OldPass#123", "12345678"), null, null));
        assertEquals("VALIDATION_FAILED", weakNew.getErrorCode().name());

        BusinessException sameAsOld = assertThrows(BusinessException.class,
                () -> service.changeMyPassword(principal,
                        new ChangePasswordRequest(null, "OldPass#123", "OldPass#123"), null, null));
        assertEquals("VALIDATION_FAILED", sameAsOld.getErrorCode().name());

        verify(userAccountMapper, never()).updatePassword(any(), any(), anyBoolean(), any(), any());
    }

    @Test
    void createManagedAccountEnforcesPlatformAdminMinimumPrivilegeAndForcedPasswordChange() {
        UserAccount admin = activeAccount(1L, ADMIN_REF, "admin", "Init#12345", false);
        when(scopeGuard.resolveApprovedRole(1L))
                .thenReturn(new ScopeGuard.RoleContext(admin, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(idempotencyGuard.begin(anyString(), eq("idem-acct-1"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("scope", "hash", "fp", false, null));
        BusinessRole staffRole = new BusinessRole();
        staffRole.setId(4L);
        staffRole.setRoleCode(RoleCodes.ORGANIZER_STAFF);
        staffRole.setEffective(true);
        when(businessRoleMapper.selectEffectiveByCode(RoleCodes.ORGANIZER_STAFF)).thenReturn(staffRole);
        when(userAccountMapper.insert(any(UserAccount.class))).thenAnswer(inv -> {
            UserAccount arg = inv.getArgument(0);
            arg.setId(99L);
            return 1;
        });
        when(accountRoleMapper.insert(any(AccountRole.class))).thenReturn(1);

        ServiceResult<AccountGovernanceViews.ManagedAccountVO> created = service.createManagedAccount(
                new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                new CreateManagedAccountRequest("new_staff_01", "InitStaff#2026", RoleCodes.ORGANIZER_STAFF, null),
                "idem-acct-1");

        assertFalse(created.replayed());
        assertEquals("new_staff_01", created.data().loginIdentifier());
        assertEquals(RoleCodes.ORGANIZER_STAFF, created.data().roleCode());
        assertNull(created.data().organizerRef());
        assertTrue(created.data().mustChangePassword());
        verify(auditService).record(argThat(event -> "ACCOUNT_CREATED".equals(event.actionCode())
                && RoleCodes.PLATFORM_ADMIN.equals(event.actorRoleCode())));

        // 禁止授予 PLATFORM_ADMIN
        BusinessException grantAdmin = assertThrows(BusinessException.class,
                () -> service.createManagedAccount(
                        new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                        new CreateManagedAccountRequest("bad_admin", "InitAdmin#2026", RoleCodes.PLATFORM_ADMIN, null),
                        "idem-acct-2"));
        assertEquals("VALIDATION_FAILED", grantAdmin.getErrorCode().name());

        // 非组织角色不能绑定组织
        BusinessException nonOrgWithOrg = assertThrows(BusinessException.class,
                () -> service.createManagedAccount(
                        new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                        new CreateManagedAccountRequest("bad_mer", "InitMer#2026", RoleCodes.FOOD_MERCHANT, ORG_REF),
                        "idem-acct-3"));
        assertEquals("VALIDATION_FAILED", nonOrgWithOrg.getErrorCode().name());

        // 非 PLATFORM_ADMIN 越权开户被拒
        UserAccount nonAdmin = activeAccount(20L, USER_REF, "merchant", "Init#12345", false);
        when(scopeGuard.resolveApprovedRole(20L))
                .thenReturn(new ScopeGuard.RoleContext(nonAdmin, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.createManagedAccount(
                        new SecurityPrincipal(20L, USER_REF, "fam_user"),
                        new CreateManagedAccountRequest("hijack_staff", "InitStaff#2026", RoleCodes.ORGANIZER_STAFF, null),
                        "idem-acct-4"));
        assertEquals("FORBIDDEN", forbidden.getErrorCode().name());
    }

    @Test
    void createOrganizerRequiresPlatformAdminAndUnboundOrganizerAdminAccount() {
        UserAccount admin = activeAccount(1L, ADMIN_REF, "admin", "Init#12345", false);
        UserAccount orgAdmin = activeAccount(30L, USER_REF, "new_org_admin", "Init#12345", true);
        when(scopeGuard.resolveApprovedRole(1L))
                .thenReturn(new ScopeGuard.RoleContext(admin, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(30L))
                .thenReturn(new ScopeGuard.RoleContext(orgAdmin, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()));
        when(userAccountMapper.selectByAccountRefForShare(USER_REF)).thenReturn(orgAdmin);
        var currentRole=new com.zcx.domain.query.identity.CurrentRoleRecord();
        currentRole.setRoleCode(RoleCodes.ORGANIZER_ADMIN);
        when(accountRoleMapper.selectCurrentRolesForUpdate(eq(30L),any())).thenReturn(List.of(currentRole));
        when(organizerMemberMapper.selectCurrentRowsForUpdate(30L)).thenReturn(List.of());
        when(idempotencyGuard.begin(anyString(), eq("idem-org-1"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("scope", "hash", "fp", false, null));
        when(organizerMapper.insert(any(Organizer.class))).thenAnswer(inv -> {
            Organizer org = inv.getArgument(0);
            org.setId(501L);
            return 1;
        });
        when(organizerMemberMapper.insert(any(OrganizerMember.class))).thenReturn(1);

        ServiceResult<AccountGovernanceViews.OrganizerCreatedVO> created = service.createOrganizer(
                new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                new CreateOrganizerRequest("金华美食测试主办方", USER_REF),
                "idem-org-1");

        assertFalse(created.replayed());
        assertNotNull(created.data().organizerRef());
        assertEquals("金华美食测试主办方", created.data().displayName());
        assertEquals(USER_REF, created.data().adminAccountRef());
        assertNotNull(created.data().adminMemberRef());
        verify(auditService, times(2)).record(any());

        // 已有组织的 ORGANIZER_ADMIN 不能重复绑定第二个组织
        OrganizerMemberRecord existingMember = new OrganizerMemberRecord();
        existingMember.setOrganizerId(999L);
        when(organizerMemberMapper.selectCurrentRowsForUpdate(30L)).thenReturn(List.of(existingMember));
        when(idempotencyGuard.begin(anyString(), eq("idem-org-2"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("scope", "hash2", "fp2", false, null));
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.createOrganizer(
                        new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                        new CreateOrganizerRequest("第二组织", USER_REF),
                        "idem-org-2"));
        assertEquals("CONFLICT", conflict.getErrorCode().name());

        // 非 PLATFORM_ADMIN 越权建组织被拒
        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.createOrganizer(
                        new SecurityPrincipal(30L, USER_REF, "fam_org"),
                        new CreateOrganizerRequest("越权组织", USER_REF),
                        "idem-org-3"));
        assertEquals("FORBIDDEN", forbidden.getErrorCode().name());
    }

    @Test
    void passwordByteBoundariesWorkWithRealBcryptWithoutServerError() {
        String ascii72 = "Aa1!" + "k".repeat(68);
        String ascii73 = "Aa1!" + "k".repeat(69);
        String ascii80 = "Aa1!" + "k".repeat(76);
        String multi72 = "Aa1!" + "市".repeat(22) + "9z";
        String multi73 = "Aa1!" + "市".repeat(23);

        UserAccount admin = activeAccount(1L, ADMIN_REF, "admin", "Init#12345", false);
        when(scopeGuard.resolveApprovedRole(1L))
                .thenReturn(new ScopeGuard.RoleContext(admin, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        BusinessRole merchantRole = new BusinessRole();
        merchantRole.setId(5L);
        merchantRole.setRoleCode(RoleCodes.FOOD_MERCHANT);
        merchantRole.setEffective(true);
        when(businessRoleMapper.selectEffectiveByCode(RoleCodes.FOOD_MERCHANT)).thenReturn(merchantRole);
        when(userAccountMapper.insert(any(UserAccount.class))).thenAnswer(inv -> {
            UserAccount arg = inv.getArgument(0);
            arg.setId(188L);
            return 1;
        });
        when(accountRoleMapper.insert(any(AccountRole.class))).thenReturn(1);
        when(idempotencyGuard.begin(anyString(), eq("idem-72b"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("s72", "h72", "f72", false, null));

        // 开户：72 字节通过，73 / 80 / 多字节 73 均 400（不触达 BCrypt 500）
        ServiceResult<AccountGovernanceViews.ManagedAccountVO> created72 = service.createManagedAccount(
                new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                new CreateManagedAccountRequest("acct_72b", ascii72, RoleCodes.FOOD_MERCHANT, null),
                "idem-72b");
        assertEquals("acct_72b", created72.data().loginIdentifier());

        for (String overLimit : List.of(ascii73, ascii80, multi73)) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> service.createManagedAccount(
                            new SecurityPrincipal(1L, ADMIN_REF, "fam_admin"),
                            new CreateManagedAccountRequest("acct_over", overLimit, RoleCodes.FOOD_MERCHANT, null),
                            "idem-over"));
            assertEquals("VALIDATION_FAILED", ex.getErrorCode().name());
            assertTrue(ex.getMessage().contains("72 字节"));
        }

        // 改密：72 字节与多字节 72 字节均通过；73 / 80 / 多字节 73 均 400；超长旧密 401（不 500）
        UserAccount user = activeAccount(20L, USER_REF, "merchant_demo", "OldPass#123", false);
        when(userAccountMapper.selectByAccountRefForUpdate(USER_REF)).thenReturn(user);
        when(scopeGuard.resolveApprovedRole(20L))
                .thenReturn(new ScopeGuard.RoleContext(user, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(userAccountMapper.updatePassword(eq(20L), anyString(), eq(false), any(), any())).thenReturn(1);
        SecurityPrincipal principal = new SecurityPrincipal(20L, USER_REF, "fam_u");

        for (String overLimit : List.of(ascii73, ascii80, multi73)) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> service.changeMyPassword(principal,
                            new ChangePasswordRequest(null, "OldPass#123", overLimit), null, null));
            assertEquals("VALIDATION_FAILED", ex.getErrorCode().name());
            assertTrue(ex.getMessage().contains("72 字节"));
        }

        BusinessException overOld = assertThrows(BusinessException.class,
                () -> service.changeMyPassword(principal,
                        new ChangePasswordRequest(null, ascii80, ascii72), null, null));
        assertEquals("AUTHENTICATION_FAILED", overOld.getErrorCode().name());

        AccountGovernanceViews.PasswordChangedVO ok72 = service.changeMyPassword(principal,
                new ChangePasswordRequest(null, "OldPass#123", ascii72), null, null);
        assertEquals(USER_REF, ok72.accountRef());

        AccountGovernanceViews.PasswordChangedVO okMulti72 = service.changeMyPassword(principal,
                new ChangePasswordRequest(null, "OldPass#123", multi72), null, null);
        assertEquals(USER_REF, okMulti72.accountRef());
    }

    private UserAccount activeAccount(Long id, String ref, String login, String rawPassword, boolean mustChange) {
        UserAccount account = new UserAccount();
        account.setId(id);
        account.setAccountRef(ref);
        account.setLoginIdentifier(login);
        account.setPasswordHash(passwordEncoder.encode(rawPassword));
        account.setAccountStatusCode("ACTIVE");
        account.setMustChangePassword(mustChange);
        return account;
    }
}
