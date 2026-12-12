package com.zcx.service.organization.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.organization.AcceptOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.CreateOrganizerInvitationRequest;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.organization.Organizer;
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
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.PostCommitSupportService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrganizerInvitationServiceTest {

    private static final String ORG_REF = "org_11111111111111111111111111111111";
    private static final String ADMIN_REF = "acct_22222222222222222222222222222222";
    private static final String TARGET_REF = "acct_33333333333333333333333333333333";
    private static final String OTHER_REF = "acct_44444444444444444444444444444444";

    private ScopeGuard scopeGuard;
    private UserAccountMapper userAccountMapper;
    private OrganizerMemberMapper organizerMemberMapper;
    private OrganizerMemberInvitationMapper invitationMapper;
    private IdempotencyGuard idempotencyGuard;
    private RequiredAuditService auditService;
    private PostCommitSupportService postCommitSupportService;
    private OrganizerInvitationServiceImpl service;

    @BeforeEach
    void setUp() {
        scopeGuard = mock(ScopeGuard.class);
        userAccountMapper = mock(UserAccountMapper.class);
        organizerMemberMapper = mock(OrganizerMemberMapper.class);
        invitationMapper = mock(OrganizerMemberInvitationMapper.class);
        idempotencyGuard = mock(IdempotencyGuard.class);
        auditService = mock(RequiredAuditService.class);
        postCommitSupportService = mock(PostCommitSupportService.class);

        service = new OrganizerInvitationServiceImpl(
                scopeGuard, userAccountMapper, organizerMemberMapper, invitationMapper,
                idempotencyGuard, auditService, postCommitSupportService, new ExternalRefGenerator());
        org.springframework.test.util.ReflectionTestUtils.setField(service,"revocationCascade",mock(com.zcx.service.identity.RevocationCascadeService.class));
    }

    @Test
    void createsInvitationStoresHashedCodeAndAcceptsOnceToGrantMembership() {
        Organizer organizer = new Organizer();
        organizer.setId(100L);
        organizer.setOrganizerRef(ORG_REF);
        organizer.setDisplayName("测试市集主办方");

        UserAccount adminAccount = activeAccount(10L, ADMIN_REF, "org_admin");
        UserAccount targetAccount = activeAccount(20L, TARGET_REF, "new_staff");
        OrganizerMember adminMember = new OrganizerMember();
        adminMember.setId(1L);
        adminMember.setOrganizerId(100L);
        adminMember.setAccountId(10L);

        SecurityPrincipal adminPrincipal = new SecurityPrincipal(10L, ADMIN_REF, "fam_admin");
        SecurityPrincipal targetPrincipal = new SecurityPrincipal(20L, TARGET_REF, "fam_target");

        when(scopeGuard.requireOrganizerAdmin(adminPrincipal, ORG_REF)).thenReturn(
                new ScopeGuard.OrganizerScope(
                        new ScopeGuard.RoleContext(adminAccount, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of()),
                        organizer, adminMember));
        when(scopeGuard.resolveApprovedRole(20L)).thenReturn(
                new ScopeGuard.RoleContext(targetAccount, RoleCodes.ORGANIZER_STAFF, List.of(), List.of()));
        when(userAccountMapper.selectByLoginIdentifier("new_staff")).thenReturn(targetAccount);
        when(organizerMemberMapper.selectCurrentRowsByAccount(20L)).thenReturn(List.of());
        when(invitationMapper.existsActivePending(eq(100L), eq(20L), any())).thenReturn(false);
        when(idempotencyGuard.begin(anyString(), eq("idem-inv-create"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("s1", "h1", "f1", false, null));

        final OrganizerMemberInvitation[] stored = new OrganizerMemberInvitation[1];
        when(invitationMapper.insert(any(OrganizerMemberInvitation.class))).thenAnswer(inv -> {
            OrganizerMemberInvitation entity = inv.getArgument(0);
            entity.setId(77L);
            stored[0] = entity;
            return 1;
        });

        ServiceResult<OrganizerInvitationViews.InvitationCreatedVO> created = service.create(
                adminPrincipal, ORG_REF, new CreateOrganizerInvitationRequest("new_staff", 3600L), "idem-inv-create");

        assertFalse(created.replayed());
        assertNotNull(created.data().inviteCode());
        assertTrue(created.data().inviteCode().startsWith("invc_"));
        assertEquals(Sha256.hex(created.data().inviteCode()), stored[0].getInviteCodeHash());
        verify(auditService).record(argThat(event -> "ORGANIZER_INVITATION_CREATED".equals(event.actionCode())));

        // 接受邀请
        when(idempotencyGuard.begin(anyString(), eq("idem-inv-accept"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("s2", "h2", "f2", false, null));
        when(invitationMapper.selectByCodeHashForUpdate(Sha256.hex(created.data().inviteCode())))
                .thenReturn(stored[0]);
        when(invitationMapper.selectOne(any())).thenAnswer(inv -> stored[0]);
        when(organizerMemberMapper.insert(any(OrganizerMember.class))).thenReturn(1);
        when(invitationMapper.markAccepted(eq(77L), eq(0L), any(), eq(20L), anyString(), any())).thenAnswer(inv -> {
            stored[0].setInvitationStatusCode("ACCEPTED");
            stored[0].setAcceptedAt(inv.getArgument(2));
            stored[0].setAcceptedByAccountId(20L);
            stored[0].setResultingMemberRef(inv.getArgument(4));
            stored[0].setVersion(1L);
            return 1;
        });
        OrganizerInvitationRecord viewRecord = new OrganizerInvitationRecord();
        viewRecord.setInvitationRef(stored[0].getInvitationRef());
        viewRecord.setOrganizerRef(ORG_REF);
        viewRecord.setOrganizerDisplayName("测试市集主办方");
        viewRecord.setTargetAccountRef(TARGET_REF);
        viewRecord.setTargetLoginIdentifier("new_staff");
        viewRecord.setInvitationStatusCode("ACCEPTED");
        viewRecord.setExpiresAt(stored[0].getExpiresAt());
        viewRecord.setAcceptedAt(LocalDateTime.now(ZoneOffset.UTC));
        viewRecord.setResultingMemberRef("mem_0123456789abcdef0123456789abcdef");
        viewRecord.setCreatedAt(stored[0].getCreatedAt());
        when(invitationMapper.selectViewByRef(stored[0].getInvitationRef())).thenReturn(viewRecord);

        ServiceResult<OrganizerInvitationViews.InvitationVO> accepted = service.accept(
                targetPrincipal,
                new AcceptOrganizerInvitationRequest(created.data().inviteCode(), stored[0].getInvitationRef()),
                "idem-inv-accept");

        assertFalse(accepted.replayed());
        assertEquals("ACCEPTED", accepted.data().status());
        assertNotNull(accepted.data().memberRef());

        // 二次接受同一一次性邀请码（新幂等键）必须被拒绝
        when(idempotencyGuard.begin(anyString(), eq("idem-inv-accept-2"), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("s3", "h3", "f3", false, null));
        BusinessException reused = assertThrows(BusinessException.class,
                () -> service.accept(targetPrincipal,
                        new AcceptOrganizerInvitationRequest(created.data().inviteCode(), null),
                        "idem-inv-accept-2"));
        assertEquals("INVITATION_ALREADY_USED", reused.getErrorCode().name());
    }

    @Test
    void rejectsExpiredInvitationAndForeignAccountAcceptance() {
        UserAccount targetAccount = activeAccount(20L, TARGET_REF, "new_staff");
        UserAccount otherAccount = activeAccount(30L, OTHER_REF, "other_staff");
        when(scopeGuard.resolveApprovedRole(20L)).thenReturn(
                new ScopeGuard.RoleContext(targetAccount, RoleCodes.ORGANIZER_STAFF, List.of(), List.of()));
        when(scopeGuard.resolveApprovedRole(30L)).thenReturn(
                new ScopeGuard.RoleContext(otherAccount, RoleCodes.ORGANIZER_STAFF, List.of(), List.of()));

        String code = "invc_0123456789abcdef0123456789abcdef";
        OrganizerMemberInvitation expired = new OrganizerMemberInvitation();
        expired.setId(88L);
        expired.setInvitationRef("inv_0123456789abcdef0123456789abcdef");
        expired.setOrganizerId(100L);
        expired.setTargetAccountId(20L);
        expired.setInvitationStatusCode("PENDING");
        expired.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(5));
        expired.setVersion(0L);

        when(invitationMapper.selectByCodeHashForUpdate(Sha256.hex(code))).thenReturn(expired);
        when(invitationMapper.selectOne(any())).thenReturn(expired);
        when(idempotencyGuard.begin(anyString(), anyString(), anyString()))
                .thenReturn(new IdempotencyGuard.Decision("s", "h", "f", false, null));

        // 过期邀请拒绝
        BusinessException expiredEx = assertThrows(BusinessException.class,
                () -> service.accept(new SecurityPrincipal(20L, TARGET_REF, "fam_t"),
                        new AcceptOrganizerInvitationRequest(code, null), "idem-exp"));
        assertEquals("INVITATION_EXPIRED", expiredEx.getErrorCode().name());

        // 非受邀人拿邀请码接受返回中性 404
        BusinessException otherEx = assertThrows(BusinessException.class,
                () -> service.accept(new SecurityPrincipal(30L, OTHER_REF, "fam_o"),
                        new AcceptOrganizerInvitationRequest(code, null), "idem-other"));
        assertEquals("FORBIDDEN_OR_NOT_FOUND", otherEx.getErrorCode().name());

        verify(organizerMemberMapper, never()).insert(any(OrganizerMember.class));
    }

    private UserAccount activeAccount(Long id, String ref, String login) {
        UserAccount account = new UserAccount();
        account.setId(id);
        account.setAccountRef(ref);
        account.setLoginIdentifier(login);
        account.setAccountStatusCode("ACTIVE");
        return account;
    }
}
