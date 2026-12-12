package com.zcx.service.identity.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.entity.identity.AuthRefreshToken;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.mapper.identity.AuthRefreshTokenMapper;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.security.CookieService;
import com.zcx.security.CsrfTokenService;
import com.zcx.security.JwtService;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.CurrentContextService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthenticationServiceTest {
    private final AuthRefreshTokenMapper tokens = mock(AuthRefreshTokenMapper.class);
    private final RequiredAuditService audit = mock(RequiredAuditService.class);
    private final JwtService jwt = mock(JwtService.class);
    private final CookieService cookieService = mock(CookieService.class);
    private final IdempotencyGuard idempotencyGuard = mock(IdempotencyGuard.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final AuthRefreshToken current = new AuthRefreshToken();
    private AuthenticationServiceImpl service;
    private TimeZone originalZone;

    @BeforeEach
    void setUp() {
        originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        UserAccountMapper accounts = mock(UserAccountMapper.class);
        UserAccount account = new UserAccount();
        account.setId(7L);
        account.setAccountRef("acct_test");
        account.setAccountStatusCode("ACTIVE");
        when(accounts.selectById(7L)).thenReturn(account);
        when(accounts.selectByAccountRef("acct_test")).thenReturn(account);
        when(accounts.selectByAccountRefForUpdate("acct_test")).thenReturn(account);
        CurrentContextService contexts = mock(CurrentContextService.class);
        when(contexts.resolve(7L, "acct_test")).thenReturn(
                new IdentityViews.CurrentContext("acct_test", "MERCHANT", null, null, null, true));
        CsrfTokenService csrf = mock(CsrfTokenService.class);
        when(csrf.matches("csrf", "csrf", "fam_test")).thenReturn(true);
        when(jwt.validateRefresh(eq("old-refresh"), any())).thenReturn(
                new JwtService.RefreshClaims("acct_test", "fam_test", "jti_old", Instant.now().plusSeconds(7200)));
        when(jwt.issueAccess(eq("acct_test"), eq("fam_test"), any())).thenReturn(
                new JwtService.IssuedToken("access", "jti_access", Instant.now().plusSeconds(900)));
        when(jwt.issueRefresh(eq("acct_test"), eq("fam_test"), any(), any())).thenReturn(
                new JwtService.IssuedToken("new-refresh", "jti_new", Instant.now().plusSeconds(7200)));
        current.setId(9L);
        current.setVersion(0L);
        current.setAccountId(7L);
        current.setTokenHash(Sha256.hex("old-refresh"));
        current.setTokenFamilyRef("fam_test");
        current.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(2));
        when(tokens.selectByJtiForUpdate("jti_old")).thenReturn(current);
        when(tokens.revokeToken(eq(9L), eq(0L), any(), eq("ROTATED"), eq("jti_new"))).thenReturn(1);
        when(tokens.insert(any(AuthRefreshToken.class))).thenReturn(1);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new AuthenticationServiceImpl(accounts, tokens, mock(PasswordEncoder.class), jwt, csrf,
                cookieService, contexts, new ExternalRefGenerator(), idempotencyGuard,
                audit, transactions);
        request.setCookies(new Cookie("refresh_token", "old-refresh"), new Cookie("csrf_token", "csrf"));
        request.addHeader("X-CSRF-Token", "csrf");
    }

    @AfterEach
    void restoreZone() {
        TimeZone.setDefault(originalZone);
    }

    @Test
    void rotatesUsingUtcAndAuditsSuccessWithoutExtendingAbsoluteExpiry() {
        assertEquals("access", service.refresh(request, new MockHttpServletResponse()).accessToken());
        verify(tokens).revokeToken(eq(9L), eq(0L), argThat(time ->
                Math.abs(java.time.Duration.between(time, LocalDateTime.now(ZoneOffset.UTC)).toSeconds()) < 10),
                eq("ROTATED"), eq("jti_new"));
        verify(jwt).issueRefresh(eq("acct_test"), eq("fam_test"), any(),
                eq(current.getExpiresAt().toInstant(ZoneOffset.UTC)));
        verify(audit).record(argThat(event -> "AUTH_REFRESH_SUCCESS".equals(event.actionCode())
                && "SUCCESS".equals(event.resultCode()) && "acct_test".equals(event.targetRef())));
    }

    @Test
    void replayRevocationAndAuditSurviveOriginalTransactionRollback() {
        current.setRevokedAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThrows(BusinessException.class, () -> service.refresh(request, new MockHttpServletResponse()));
            verifyNoInteractions(audit);
            verify(tokens, never()).revokeFamily(anyString(), any(), anyString());
            for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            verify(tokens).revokeFamily(eq("fam_test"), any(), eq("REFRESH_REUSE_DETECTED"));
            verify(audit).record(argThat(event -> "AUTH_REFRESH_REVOKED".equals(event.actionCode())
                    && "REFRESH_REUSE_DETECTED".equals(event.reasonCode())
                    && "acct_test".equals(event.targetRef())));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void expiredRefreshIsRejectedAndRevocationIsAudited() {
        current.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThrows(BusinessException.class, () -> service.refresh(request, response));
        verify(cookieService).clear(request, response);
        verify(tokens).revokeFamily(eq("fam_test"), any(), eq("REFRESH_EXPIRED"));
        verify(audit).record(argThat(event -> "REFRESH_EXPIRED".equals(event.reasonCode())));
        verify(tokens, never()).insert(any(AuthRefreshToken.class));
    }

    @Test
    void logoutRevokesFamilyAndClearsCookiesUsingRefreshAndCsrfOnly() {
        when(idempotencyGuard.begin(eq("account:acct_test:AUTH_LOGOUT"), eq("idem-logout"), eq("AUTH_LOGOUT|fam_test")))
                .thenReturn(new IdempotencyGuard.Decision("account:acct_test:AUTH_LOGOUT", "hash", "fp", false, null));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean replayed = service.logout(request, response, "idem-logout");

        assertEquals(false, replayed);
        verify(tokens).revokeFamily(eq("fam_test"), any(), eq("LOGOUT"));
        verify(cookieService).clear(request, response);
        verify(audit).record(argThat(event -> "AUTH_LOGOUT".equals(event.actionCode())
                && "SUCCESS".equals(event.resultCode())));
    }

    @Test
    void logoutWithExpiredOrInvalidRefreshClearsStaleCookies() {
        when(jwt.validateRefresh(eq("old-refresh"), any()))
                .thenThrow(new JwtService.JwtValidationException("expired"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.logout(request, response, "idem-logout-expired"));

        assertEquals("REFRESH_REJECTED", exception.getErrorCode().name());
        verify(cookieService).clear(request, response);
        verify(tokens, never()).revokeFamily(anyString(), any(), anyString());
    }

    @Test
    void logoutWithInvalidCsrfDoesNotClearActiveCookies() {
        MockHttpServletRequest badCsrfRequest = new MockHttpServletRequest();
        badCsrfRequest.setCookies(new Cookie("refresh_token", "old-refresh"), new Cookie("csrf_token", "csrf"));
        badCsrfRequest.addHeader("X-CSRF-Token", "wrong-csrf");
        MockHttpServletResponse response = new MockHttpServletResponse();

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.logout(badCsrfRequest, response, "idem-logout-bad-csrf"));

        assertEquals("CSRF_REJECTED", exception.getErrorCode().name());
        verify(cookieService, never()).clear(any(), any());
        verify(tokens, never()).revokeFamily(anyString(), any(), anyString());
    }

    @Test
    void logoutWithRotatedOldRefreshRevokesEntireFamilyAndInvalidatesRotatedToken() {
        AuthRefreshToken rotatedR1 = new AuthRefreshToken();
        rotatedR1.setId(10L);
        rotatedR1.setVersion(0L);
        rotatedR1.setAccountId(7L);
        rotatedR1.setTokenJti("jti_new");
        rotatedR1.setTokenHash(Sha256.hex("new-refresh"));
        rotatedR1.setTokenFamilyRef("fam_test");
        rotatedR1.setExpiresAt(current.getExpiresAt());

        when(jwt.validateRefresh(eq("new-refresh"), any())).thenReturn(
                new JwtService.RefreshClaims("acct_test", "fam_test", "jti_new", Instant.now().plusSeconds(7200)));
        when(tokens.selectByJtiForUpdate("jti_new")).thenReturn(rotatedR1);
        when(tokens.revokeToken(eq(9L), eq(0L), any(), eq("ROTATED"), eq("jti_new"))).thenAnswer(invocation -> {
            current.setRevokedAt(invocation.getArgument(2));
            current.setRevokeReasonCode("ROTATED");
            current.setReplacedByTokenJti("jti_new");
            return 1;
        });
        doAnswer(invocation -> {
            LocalDateTime revokedAt = invocation.getArgument(1);
            if (rotatedR1.getRevokedAt() == null) {
                rotatedR1.setRevokedAt(revokedAt);
                rotatedR1.setRevokeReasonCode(invocation.getArgument(2));
            }
            return 1;
        }).when(tokens).revokeFamily(eq("fam_test"), any(), anyString());
        when(tokens.existsActiveFamily(eq("fam_test"), any())).thenAnswer(invocation -> rotatedR1.getRevokedAt() == null);
        when(idempotencyGuard.begin(eq("account:acct_test:AUTH_LOGOUT"), eq("idem-logout-r0"), eq("AUTH_LOGOUT|fam_test")))
                .thenReturn(new IdempotencyGuard.Decision("account:acct_test:AUTH_LOGOUT", "hash", "fp", false, null));

        // 1. R0 轮换为 R1
        IdentityViews.AuthResponse rotated = service.refresh(request, new MockHttpServletResponse());
        assertEquals("access", rotated.accessToken());
        assertNotNull(current.getRevokedAt());

        // 2. 使用已轮换的旧 R0 退出：必须撤销整个 family（含活跃 R1）
        MockHttpServletResponse logoutResponse = new MockHttpServletResponse();
        boolean replayed = service.logout(request, logoutResponse, "idem-logout-r0");
        assertFalse(replayed);
        verify(tokens).revokeFamily(eq("fam_test"), any(), eq("LOGOUT"));
        verify(cookieService).clear(request, logoutResponse);
        assertNotNull(rotatedR1.getRevokedAt());
        assertFalse(tokens.existsActiveFamily("fam_test", LocalDateTime.now(ZoneOffset.UTC)));

        // 3. 随后用 R1 刷新必须被拒绝
        MockHttpServletRequest r1Request = new MockHttpServletRequest();
        r1Request.setCookies(new Cookie("refresh_token", "new-refresh"), new Cookie("csrf_token", "csrf"));
        r1Request.addHeader("X-CSRF-Token", "csrf");
        BusinessException r1RefreshRejected = assertThrows(BusinessException.class,
                () -> service.refresh(r1Request, new MockHttpServletResponse()));
        assertEquals("REFRESH_REJECTED", r1RefreshRejected.getErrorCode().name());
    }
}
