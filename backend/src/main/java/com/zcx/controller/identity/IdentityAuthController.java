package com.zcx.controller.identity;

import com.zcx.common.api.ApiResponse;
import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.service.identity.AuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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

    private final ObjectProvider<AuthenticationService> authenticationService;

    public IdentityAuthController(ObjectProvider<AuthenticationService> authenticationService) {
        this.authenticationService = authenticationService;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<IdentityViews.AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return ResponseEntity.ok(ApiResponse.of(service().login(request, httpRequest, httpResponse)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<IdentityViews.AuthResponse>> refresh(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return ResponseEntity.ok(ApiResponse.of(service().refresh(httpRequest, httpResponse)));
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
