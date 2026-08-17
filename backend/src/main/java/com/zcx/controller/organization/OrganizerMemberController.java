package com.zcx.controller.organization;

import com.zcx.common.api.ApiResponse;
import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.organization.GrantMemberRequest;
import com.zcx.domain.dto.common.RevokeRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.organization.OrganizerMemberService;
import com.zcx.service.ServiceResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Max;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 组织成员列表、建立和撤回接口。 */
@RestController
@Validated
@RequestMapping("/api/v1/organizers/{organizerRef}/members")
public class OrganizerMemberController {

    private static final String REF = "^[a-z][a-z0-9]*_[0-9a-f]{32}$";

    private final ObjectProvider<OrganizerMemberService> organizerMemberService;

    public OrganizerMemberController(ObjectProvider<OrganizerMemberService> organizerMemberService) {
        this.organizerMemberService = organizerMemberService;
    }

    @GetMapping
    public PageResponse<OrganizationViews.OrganizerMember> list(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size) {
        return service().list(SecurityPrincipalSupport.require(principal), organizerRef, after, size);
    }

    @PostMapping
    public ResponseEntity<ApiResponse<OrganizationViews.OrganizerMember>> grant(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody GrantMemberRequest request) {
        ServiceResult<OrganizationViews.OrganizerMember> result = service().grant(
                SecurityPrincipalSupport.require(principal), organizerRef, request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(ApiResponse.of(result.data()));
    }

    @PostMapping("/{memberRef}/revoke")
    public ResponseEntity<ApiResponse<OrganizationViews.OrganizerMember>> revoke(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @PathVariable @Pattern(regexp = "^mem_[0-9a-f]{32}$") String memberRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RevokeRequest request) {
        ServiceResult<OrganizationViews.OrganizerMember> result = service().revoke(
                SecurityPrincipalSupport.require(principal), organizerRef, memberRef, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(ApiResponse.of(result.data()));
    }

    private OrganizerMemberService service() {
        OrganizerMemberService service = organizerMemberService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
