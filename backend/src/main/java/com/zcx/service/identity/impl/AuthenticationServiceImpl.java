package com.zcx.service.identity.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.domain.entity.identity.AuthRefreshToken;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.identity.AuthRefreshTokenMapper;
import com.zcx.security.CookieService;
import com.zcx.security.CsrfTokenService;
import com.zcx.security.JwtService;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.identity.AuthenticationService;
import com.zcx.service.identity.CurrentContextService;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.audit.RequiredAuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.function.Consumer;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Refresh 原文只存在于 HTTP 请求边界；MySQL 只保存哈希和轮换事实。 */
@Service
@ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
public class AuthenticationServiceImpl implements AuthenticationService {

    private final UserAccountMapper userAccountMapper;
    private final AuthRefreshTokenMapper authRefreshTokenMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CsrfTokenService csrfTokenService;
    private final CookieService cookieService;
    private final CurrentContextService currentContextService;
    private final ExternalRefGenerator externalRefGenerator;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final TransactionTemplate requiresNewTransaction;

    public AuthenticationServiceImpl(UserAccountMapper userAccountMapper,
                                     AuthRefreshTokenMapper authRefreshTokenMapper,
                                     PasswordEncoder passwordEncoder,
                                     JwtService jwtService,
                                     CsrfTokenService csrfTokenService,
                                     CookieService cookieService,
                                     CurrentContextService currentContextService,
                                     ExternalRefGenerator externalRefGenerator,
                                     IdempotencyGuard idempotencyGuard,
                                     RequiredAuditService requiredAuditService,
                                     PlatformTransactionManager transactionManager) {
        this.userAccountMapper = userAccountMapper;
        this.authRefreshTokenMapper = authRefreshTokenMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.csrfTokenService = csrfTokenService;
        this.cookieService = cookieService;
        this.currentContextService = currentContextService;
        this.externalRefGenerator = externalRefGenerator;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional
    public IdentityViews.AuthResponse login(LoginRequest request,
                                            HttpServletRequest httpRequest,
                                            HttpServletResponse httpResponse) {
        UserAccount account = userAccountMapper.selectByLoginIdentifierForUpdate(request.loginIdentifier());
        if (account == null || !"ACTIVE".equals(account.getAccountStatusCode())
                || !matchesPassword(request.password(), account.getPasswordHash())) {
            recordLoginFailure(account, "AUTHENTICATION_FAILED");
            throw ApiExceptions.authenticationFailed();
        }

        IdentityViews.CurrentContext context;
        try {
            context = currentContextService.resolve(account.getId(), account.getAccountRef());
        } catch (RuntimeException exception) {
            recordLoginFailure(account, "CONTEXT_UNAVAILABLE");
            throw ApiExceptions.authenticationFailed();
        }

        Instant now = Instant.now();
        String familyRef = externalRefGenerator.generate("fam");
        JwtService.IssuedToken access = jwtService.issueAccess(account.getAccountRef(), familyRef, now);
        JwtService.IssuedToken refresh = jwtService.issueRefresh(account.getAccountRef(), familyRef, now,
                now.plusSeconds(JwtService.REFRESH_FAMILY_TTL_SECONDS));
        insertRefreshFact(account, familyRef, refresh, now);
        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", account.getId(), context.role(),
                null, null, "AUTH_LOGIN_SUCCESS", "ACCOUNT", account.getAccountRef(), "SUCCESS",
                null, null, null, null, null, null, null, LocalDateTime.now(ZoneOffset.UTC)));
        cookieService.write(httpRequest, httpResponse, refresh.value(), csrfTokenService.issue(familyRef));
        return new IdentityViews.AuthResponse(access.value(), "Bearer", JwtService.ACCESS_TTL_SECONDS, context);
    }

    @Override
    @Transactional
    public IdentityViews.AuthResponse refresh(HttpServletRequest httpRequest,
                                              HttpServletResponse httpResponse) {
        String refreshValue = cookie(httpRequest, "refresh_token");
        if (refreshValue == null) {
            throw ApiExceptions.refreshRejected();
        }
        JwtService.RefreshClaims claims;
        try {
            claims = jwtService.validateRefresh(refreshValue, Instant.now());
        } catch (JwtService.JwtValidationException exception) {
            cookieService.clear(httpRequest, httpResponse);
            throw ApiExceptions.refreshRejected();
        }
        String csrfValue = cookie(httpRequest, "csrf_token");
        if (!csrfTokenService.matches(csrfValue, httpRequest.getHeader("X-CSRF-Token"), claims.familyRef())) {
            throw ApiExceptions.csrfRejected();
        }

        // 会话签发、轮换和撤权统一先锁账号，再锁 token；撤权提交后不遗留并发新会话。
        UserAccount account = userAccountMapper.selectByAccountRefForUpdate(claims.accountRef());
        AuthRefreshToken current = authRefreshTokenMapper.selectByJtiForUpdate(claims.jti());
        if (current == null || !constantTimeEquals(current.getTokenHash(), Sha256.hex(refreshValue))
                || !claims.familyRef().equals(current.getTokenFamilyRef())
                || !claims.accountRef().equals(accountRef(current.getAccountId()))) {
            cookieService.clear(httpRequest, httpResponse);
            throw ApiExceptions.refreshRejected();
        }
        if (current.getRevokedAt() != null) {
            cookieService.clear(httpRequest, httpResponse);
            revokeFamilyAfterRollback(current.getAccountId(), claims.accountRef(), claims.familyRef(), "REFRESH_REUSE_DETECTED");
            throw ApiExceptions.refreshRejected();
        }
        if (current.getExpiresAt() == null || !current.getExpiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            cookieService.clear(httpRequest, httpResponse);
            revokeFamilyAfterRollback(current.getAccountId(), claims.accountRef(), claims.familyRef(), "REFRESH_EXPIRED");
            throw ApiExceptions.refreshRejected();
        }

        if (account == null || !"ACTIVE".equals(account.getAccountStatusCode())) {
            cookieService.clear(httpRequest, httpResponse);
            revokeFamilyAfterRollback(current.getAccountId(), claims.accountRef(), claims.familyRef(), "ACCOUNT_UNAVAILABLE");
            throw ApiExceptions.refreshRejected();
        }
        IdentityViews.CurrentContext context;
        try {
            context = currentContextService.resolve(account.getId(), account.getAccountRef());
        } catch (RuntimeException exception) {
            cookieService.clear(httpRequest, httpResponse);
            revokeFamilyAfterRollback(current.getAccountId(), claims.accountRef(), claims.familyRef(), "CONTEXT_UNAVAILABLE");
            throw ApiExceptions.refreshRejected();
        }

        Instant now = Instant.now();
        Instant absoluteExpiry = current.getExpiresAt().toInstant(ZoneOffset.UTC);
        JwtService.IssuedToken access = jwtService.issueAccess(account.getAccountRef(), claims.familyRef(), now);
        JwtService.IssuedToken refresh = jwtService.issueRefresh(account.getAccountRef(), claims.familyRef(), now,
                absoluteExpiry);
        int revoked = authRefreshTokenMapper.revokeToken(current.getId(), current.getVersion(), LocalDateTime.ofInstant(now, ZoneOffset.UTC),
                "ROTATED", refresh.jti());
        if (revoked != 1) {
            throw ApiExceptions.refreshRejected();
        }
        insertRefreshFact(account, claims.familyRef(), refresh, now);
        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", account.getId(), context.role(),
                null, null, "AUTH_REFRESH_SUCCESS", "ACCOUNT", account.getAccountRef(), "SUCCESS",
                null, null, null, null, null, null, null, LocalDateTime.ofInstant(now, ZoneOffset.UTC)));
        cookieService.write(httpRequest, httpResponse, refresh.value(), csrfTokenService.issue(claims.familyRef()));
        return new IdentityViews.AuthResponse(access.value(), "Bearer", JwtService.ACCESS_TTL_SECONDS, context);
    }

    private void revokeFamilyAfterRollback(Long accountId, String accountRef, String familyRef, String reason) {
        Runnable revoke = () -> requiresNewTransaction.executeWithoutResult(status -> {
            userAccountMapper.selectByAccountRefForUpdate(accountRef);
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            authRefreshTokenMapper.revokeFamily(familyRef, now, reason);
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", accountId, null,
                    null, null, "AUTH_REFRESH_REVOKED", "ACCOUNT", accountRef, "FAILURE",
                    reason, null, null, null, null, null, null, now));
        });
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            revoke.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    revoke.run();
                }
            }
        });
    }

    @Override
    @Transactional
    public boolean logout(HttpServletRequest httpRequest,
                          HttpServletResponse httpResponse,
                          String idempotencyKey) {
        String refreshValue = cookie(httpRequest, "refresh_token");
        if (refreshValue == null) {
            cookieService.clear(httpRequest, httpResponse);
            throw ApiExceptions.refreshRejected();
        }
        JwtService.RefreshClaims claims;
        try {
            claims = jwtService.validateRefresh(refreshValue, Instant.now());
        } catch (JwtService.JwtValidationException exception) {
            cookieService.clear(httpRequest, httpResponse);
            throw ApiExceptions.refreshRejected();
        }
        if (!csrfTokenService.matches(cookie(httpRequest, "csrf_token"),
                httpRequest.getHeader("X-CSRF-Token"), claims.familyRef())) {
            throw ApiExceptions.csrfRejected();
        }
        UserAccount lockedAccount = userAccountMapper.selectByAccountRefForUpdate(claims.accountRef());
        AuthRefreshToken current = authRefreshTokenMapper.selectByJtiForUpdate(claims.jti());
        if (current == null || !constantTimeEquals(current.getTokenHash(), Sha256.hex(refreshValue))
                || !claims.familyRef().equals(current.getTokenFamilyRef())
                || !claims.accountRef().equals(accountRef(current.getAccountId()))) {
            cookieService.clear(httpRequest, httpResponse);
            throw ApiExceptions.refreshRejected();
        }
        String scope = "account:" + claims.accountRef() + ":AUTH_LOGOUT";
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(scope, idempotencyKey,
                "AUTH_LOGOUT|" + claims.familyRef());
        if (!decision.replayed()) {
            authRefreshTokenMapper.revokeFamily(claims.familyRef(), LocalDateTime.now(ZoneOffset.UTC), "LOGOUT");
            UserAccount account = userAccountMapper.selectByAccountRef(claims.accountRef());
            String role = null;
            if (account != null) {
                try {
            role = currentContextService.resolve(account.getId(), account.getAccountRef()).role();
                } catch (RuntimeException ignored) {
                    // Logout still revokes the family when the business context has become unavailable.
                }
            }
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", account == null ? null : account.getId(), role,
                    null, null, "AUTH_LOGOUT", "ACCOUNT", claims.accountRef(), "SUCCESS", null, null,
                    decision.scope(), decision.keyHash(), decision.requestFingerprint(), null, null, LocalDateTime.now(ZoneOffset.UTC)));
        }
        cookieService.clear(httpRequest, httpResponse);
        return decision.replayed();
    }

    private void insertRefreshFact(UserAccount account,
                                   String familyRef,
                                   JwtService.IssuedToken refresh,
                                   Instant issuedAt) {
        LocalDateTime now = LocalDateTime.ofInstant(issuedAt, ZoneOffset.UTC);
        AuthRefreshToken fact = new AuthRefreshToken();
        fact.setTokenJti(refresh.jti());
        fact.setTokenFamilyRef(familyRef);
        fact.setTokenHash(Sha256.hex(refresh.value()));
        fact.setAccountId(account.getId());
        fact.setIssuedAt(now);
        fact.setExpiresAt(LocalDateTime.ofInstant(refresh.expiresAt(), ZoneOffset.UTC));
        fact.setVersion(0L);
        fact.setCreatedAt(now);
        fact.setUpdatedAt(now);
        if (authRefreshTokenMapper.insert(fact) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private String accountRef(Long accountId) {
        UserAccount account = userAccountMapper.selectById(accountId);
        return account == null ? null : account.getAccountRef();
    }

    private boolean matchesPassword(String password, String passwordHash) {
        try {
            return passwordHash != null && passwordEncoder.matches(password, passwordHash);
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private void recordLoginFailure(UserAccount account, String reason) {
        Runnable record=()->requiresNewTransaction.executeWithoutResult(status -> requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", account == null ? null : account.getId(), null,
                null, null, "AUTH_LOGIN_FAILURE", "ACCOUNT", account == null ? null : account.getAccountRef(),
                "FAILURE", reason, null, null, null, null, null, null, LocalDateTime.now(ZoneOffset.UTC))));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { record.run(); return; }
        // 先释放登录事务的账号锁；独立审计的账号外键不能等待本事务自己的锁。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status==STATUS_ROLLED_BACK) { record.run(); }
            }
        });
    }

    private static String cookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        return Arrays.stream(cookies)
                .filter(item -> name.equals(item.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII));
    }
}
