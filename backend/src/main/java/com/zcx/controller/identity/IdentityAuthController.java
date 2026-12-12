package com.zcx.controller.identity;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.security.LoginRateLimiter;
import com.zcx.service.identity.AuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Slice 0 登录、Refresh 和 Logout HTTP 边界。 */
@RestController
@RequestMapping("/api/v1/auth")
public class IdentityAuthController {

    @Resource
    private ObjectProvider<AuthenticationService> authenticationService;

    @Resource
    private LoginRateLimiter loginRateLimiter;

    @PostMapping("/login")
    public ResponseEntity<Result<IdentityViews.AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        LoginRateLimiter limiter = loginRateLimiter;
        if (limiter != null) {
            LoginRateLimiter.Decision decision = limiter.checkBeforeLogin(httpRequest, request.loginIdentifier());
            if (!decision.allowed()) {
                httpResponse.setHeader("Retry-After", Long.toString(decision.retryAfterSeconds()));
                throw ApiExceptions.tooManyRequests("登录尝试过于频繁，请稍后再试。");
            }
        }
        try {
            IdentityViews.AuthResponse response = service().login(request, httpRequest, httpResponse);
            if (limiter != null) {
                limiter.clearFailures(request.loginIdentifier());
            }
            return ResponseEntity.ok(Result.success(response));
        } catch (BusinessException exception) {
            if (limiter != null && exception.getErrorCode() == ErrorCode.AUTHENTICATION_FAILED) {
                limiter.recordFailure(request.loginIdentifier());
            }
            throw exception;
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<Result<IdentityViews.AuthResponse>> refresh(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return ResponseEntity.ok(Result.success(service().refresh(httpRequest, httpResponse)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        boolean replayed = service().logout(httpRequest, httpResponse, idempotencyKey);
        return ResponseEntity.noContent()
                .header("Idempotency-Replayed", Boolean.toString(replayed))
                .build();
    }

    private AuthenticationService service() {
        AuthenticationService service = authenticationService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
