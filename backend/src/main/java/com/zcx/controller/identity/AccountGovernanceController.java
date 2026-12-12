package com.zcx.controller.identity;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.identity.ChangePasswordRequest;
import com.zcx.domain.dto.identity.CreateManagedAccountRequest;
import com.zcx.domain.dto.organization.CreateOrganizerRequest;
import com.zcx.domain.vo.identity.AccountGovernanceViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.identity.AccountGovernanceService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** R-01 本人改密、受控开户与创建组织最小闭环 HTTP 边界。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class AccountGovernanceController {

    @Resource
    private ObjectProvider<AccountGovernanceService> accountGovernanceService;

    @PostMapping("/me/password")
    public Result<AccountGovernanceViews.PasswordChangedVO> changeMyPassword(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return Result.success(service().changeMyPassword(
                SecurityPrincipalSupport.require(principal), request, httpRequest, httpResponse));
    }

    @PostMapping("/admin/accounts")
    public ResponseEntity<Result<AccountGovernanceViews.ManagedAccountVO>> createManagedAccount(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateManagedAccountRequest request) {
        ServiceResult<AccountGovernanceViews.ManagedAccountVO> result = service().createManagedAccount(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @PostMapping("/organizers")
    public ResponseEntity<Result<AccountGovernanceViews.OrganizerCreatedVO>> createOrganizer(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateOrganizerRequest request) {
        ServiceResult<AccountGovernanceViews.OrganizerCreatedVO> result = service().createOrganizer(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private AccountGovernanceService service() {
        AccountGovernanceService service = accountGovernanceService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
