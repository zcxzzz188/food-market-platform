package com.zcx.controller.market;

import com.zcx.common.api.ApiResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.market.GrantAuthorizationRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.market.MarketAuthorizationService;
import com.zcx.service.ServiceResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 活动授权建立和撤回接口。 */
@RestController
@Validated
@RequestMapping("/api/v1/markets/{marketRef}/authorizations")
public class MarketAuthorizationController {

    private final ObjectProvider<MarketAuthorizationService> marketAuthorizationService;

    public MarketAuthorizationController(ObjectProvider<MarketAuthorizationService> marketAuthorizationService) {
        this.marketAuthorizationService = marketAuthorizationService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MarketViews.MarketAuthorization>> grant(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody GrantAuthorizationRequest request) {
        ServiceResult<MarketViews.MarketAuthorization> result = service().grant(
                SecurityPrincipalSupport.require(principal), marketRef, request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(ApiResponse.of(result.data()));
    }

    @PostMapping("/{authorizationRef}/revoke")
    public ResponseEntity<ApiResponse<MarketViews.MarketAuthorization>> revoke(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @PathVariable @Pattern(regexp = "^authz_[0-9a-f]{32}$") String authorizationRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RevokeRequest request) {
        ServiceResult<MarketViews.MarketAuthorization> result = service().revoke(
                SecurityPrincipalSupport.require(principal), marketRef, authorizationRef, request,
                idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(ApiResponse.of(result.data()));
    }

    private MarketAuthorizationService service() {
        MarketAuthorizationService service = marketAuthorizationService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
