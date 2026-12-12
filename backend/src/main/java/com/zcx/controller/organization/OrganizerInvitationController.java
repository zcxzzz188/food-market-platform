package com.zcx.controller.organization;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.organization.AcceptOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.CreateOrganizerInvitationRequest;
import com.zcx.domain.dto.organization.OrganizerInvitationQueryDTO;
import com.zcx.domain.vo.organization.OrganizerInvitationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.organization.OrganizerInvitationService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** R-04 主办组织成员邀请发出、查看与被邀请方发现接受 HTTP 边界。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class OrganizerInvitationController {

    @Resource
    private ObjectProvider<OrganizerInvitationService> organizerInvitationService;

    @PostMapping("/organizers/{organizerRef}/invitations")
    public ResponseEntity<Result<OrganizerInvitationViews.InvitationCreatedVO>> create(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateOrganizerInvitationRequest request) {
        ServiceResult<OrganizerInvitationViews.InvitationCreatedVO> result = service().create(
                SecurityPrincipalSupport.require(principal), organizerRef, request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @GetMapping("/organizers/{organizerRef}/invitations")
    public Result<OrganizerInvitationViews.InvitationListVO> listByOrganizer(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @Valid OrganizerInvitationQueryDTO query) {
        return Result.success(service().listByOrganizer(
                SecurityPrincipalSupport.require(principal), organizerRef, query));
    }

    @GetMapping("/me/invitations")
    public Result<OrganizerInvitationViews.InvitationListVO> listMine(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid OrganizerInvitationQueryDTO query) {
        return Result.success(service().listMine(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/me/invitations/accept")
    public ResponseEntity<Result<OrganizerInvitationViews.InvitationVO>> accept(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AcceptOrganizerInvitationRequest request) {
        ServiceResult<OrganizerInvitationViews.InvitationVO> result = service().accept(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private OrganizerInvitationService service() {
        OrganizerInvitationService service = organizerInvitationService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
