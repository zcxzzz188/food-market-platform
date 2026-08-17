package com.zcx.controller.market;

import com.zcx.common.api.ApiResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.market.AssignReviewerRequest;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.market.ReviewerAssignmentService;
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

/** 活动审核责任人指定/变更接口。 */
@RestController
@Validated
@RequestMapping("/api/v1/markets/{marketRef}/reviewer-assignments")
public class ReviewerAssignmentController {

    private final ObjectProvider<ReviewerAssignmentService> reviewerAssignmentService;

    public ReviewerAssignmentController(ObjectProvider<ReviewerAssignmentService> reviewerAssignmentService) {
        this.reviewerAssignmentService = reviewerAssignmentService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MarketViews.ReviewerAssignment>> assign(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AssignReviewerRequest request) {
        ServiceResult<MarketViews.ReviewerAssignment> result = service().assign(
                SecurityPrincipalSupport.require(principal), marketRef, request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(ApiResponse.of(result.data()));
    }

    private ReviewerAssignmentService service() {
        ReviewerAssignmentService service = reviewerAssignmentService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
