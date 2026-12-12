package com.zcx.security;

import com.zcx.common.exception.BusinessException;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.mapper.identity.UserAccountMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PasswordChangeRequiredInterceptorTest {

    private UserAccountMapper userAccountMapper;
    private PasswordChangeRequiredInterceptor interceptor;
    private UserAccount account;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        userAccountMapper = mock(UserAccountMapper.class);
        ObjectProvider<UserAccountMapper> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(userAccountMapper);
        interceptor = new PasswordChangeRequiredInterceptor(provider);

        account = new UserAccount();
        account.setId(50L);
        account.setAccountRef("acct_0123456789abcdef0123456789abcdef");
        account.setMustChangePassword(true);
        when(userAccountMapper.selectById(50L)).thenReturn(account);

        SecurityPrincipal principal = new SecurityPrincipal(50L, account.getAccountRef(),
                "fam_0123456789abcdef0123456789abcdef");
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, java.util.List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void allowsContextPasswordAuthAndPublicEndpointsWhenPasswordChangeRequired() {
        for (String uri : new String[]{
                "/api/v1/me/context",
                "/api/v1/me/password",
                "/api/v1/auth/logout",
                "/api/v1/auth/refresh",
                "/api/v1/public/markets"
        }) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
            assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
        }
    }

    @Test
    void blocksBusinessEndpointsUntilInitialPasswordIsChanged() {
        MockHttpServletRequest blocked = new MockHttpServletRequest("GET", "/api/v1/me/invitations");
        BusinessException exception = assertThrows(BusinessException.class,
                () -> interceptor.preHandle(blocked, new MockHttpServletResponse(), new Object()));
        assertEquals("PASSWORD_CHANGE_REQUIRED", exception.getErrorCode().name());

        account.setMustChangePassword(false);
        assertTrue(interceptor.preHandle(blocked, new MockHttpServletResponse(), new Object()));
    }
}
