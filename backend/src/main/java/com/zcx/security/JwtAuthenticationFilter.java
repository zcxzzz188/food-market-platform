package com.zcx.security;

import com.zcx.mapper.identity.UserAccountMapper;
import com.zcx.mapper.identity.AuthRefreshTokenMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 校验 Access JWT，并按 MySQL 会话事实阻断撤销 family。 */
@Component
@ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserAccountMapper userAccountMapper;
    private final AuthRefreshTokenMapper authRefreshTokenMapper;
    private final AuthenticationEntryPoint authenticationEntryPoint;

    public JwtAuthenticationFilter(JwtService jwtService,
                                   UserAccountMapper userAccountMapper,
                                   AuthRefreshTokenMapper authRefreshTokenMapper,
                                   AuthenticationEntryPoint authenticationEntryPoint) {
        this.jwtService = jwtService;
        this.userAccountMapper = userAccountMapper;
        this.authRefreshTokenMapper = authRefreshTokenMapper;
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || header.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!header.startsWith("Bearer ") || header.length() <= 7) {
            authenticationEntryPoint.commence(request, response,
                    new org.springframework.security.core.AuthenticationException("invalid bearer") { });
            return;
        }
        try {
            JwtService.AccessClaims claims = jwtService.validateAccess(header.substring(7), Instant.now());
            var account = userAccountMapper.selectByAccountRef(claims.accountRef());
            if (account == null || !"ACTIVE".equals(account.getAccountStatusCode())
                    || !authRefreshTokenMapper.existsActiveFamily(claims.familyRef(), java.time.LocalDateTime.now(java.time.ZoneOffset.UTC))) {
                throw new JwtService.JwtValidationException("session rejected");
            }
            SecurityPrincipal principal = new SecurityPrincipal(account.getId(), account.getAccountRef(),
                    claims.familyRef());
            UsernamePasswordAuthenticationToken authentication =
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, java.util.List.of());
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(request, response);
        } catch (RuntimeException exception) {
            SecurityContextHolder.clearContext();
            authenticationEntryPoint.commence(request, response,
                    new org.springframework.security.core.AuthenticationException("access rejected") { });
        }
    }
}
