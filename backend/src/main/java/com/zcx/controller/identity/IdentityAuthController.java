package com.zcx.controller.identity;

import com.zcx.common.api.Result;
import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.service.identity.AuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import com.zcx.common.exception.ApiExceptions;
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

    @PostMapping("/login")
    public ResponseEntity<Result<IdentityViews.AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return ResponseEntity.ok(Result.success(service().login(request, httpRequest, httpResponse)));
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
