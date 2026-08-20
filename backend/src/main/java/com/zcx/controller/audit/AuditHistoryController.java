package com.zcx.controller.audit;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.audit.AuditHistoryQueryDTO;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.audit.AuditHistoryService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 资源限定的成员、活动授权和责任历史查询。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class AuditHistoryController {

    @Resource
    private ObjectProvider<AuditHistoryService> auditHistoryService;

    @GetMapping("/organizers/{organizerRef}/members/{memberRef}/history")
    public Result<AuditViews.HistoryListVO> memberHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @PathVariable @Pattern(regexp = "^mem_[0-9a-f]{32}$") String memberRef,
            @Valid AuditHistoryQueryDTO query) {
        return Result.success(service().memberHistory(SecurityPrincipalSupport.require(principal), organizerRef,
                memberRef, query));
    }

    @GetMapping("/markets/{marketRef}/authorizations/{authorizationRef}/history")
    public Result<AuditViews.HistoryListVO> authorizationHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @PathVariable @Pattern(regexp = "^authz_[0-9a-f]{32}$") String authorizationRef,
            @Valid AuditHistoryQueryDTO query) {
        return Result.success(service().authorizationHistory(SecurityPrincipalSupport.require(principal), marketRef,
                authorizationRef, query));
    }

    @GetMapping("/markets/{marketRef}/reviewer-assignments/{assignmentRef}/history")
    public Result<AuditViews.HistoryListVO> assignmentHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @PathVariable @Pattern(regexp = "^asg_[0-9a-f]{32}$") String assignmentRef,
            @Valid AuditHistoryQueryDTO query) {
        return Result.success(service().assignmentHistory(SecurityPrincipalSupport.require(principal), marketRef,
                assignmentRef, query));
    }

    private AuditHistoryService service() {
        AuditHistoryService service = auditHistoryService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
