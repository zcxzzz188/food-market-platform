package com.zcx.controller.audit;

import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.audit.AuditHistoryService;
import java.time.LocalDateTime;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.constraints.Pattern;

/** 资源限定的成员、活动授权和责任历史查询。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class AuditHistoryController {

    private final ObjectProvider<AuditHistoryService> auditHistoryService;

    public AuditHistoryController(ObjectProvider<AuditHistoryService> auditHistoryService) {
        this.auditHistoryService = auditHistoryService;
    }

    @GetMapping("/organizers/{organizerRef}/members/{memberRef}/history")
    public PageResponse<AuditViews.HistoryEntry> memberHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^org_[0-9a-f]{32}$") String organizerRef,
            @PathVariable @Pattern(regexp = "^mem_[0-9a-f]{32}$") String memberRef,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String action) {
        return service().memberHistory(SecurityPrincipalSupport.require(principal), organizerRef,
                memberRef, after, size, from, to, action);
    }

    @GetMapping("/markets/{marketRef}/authorizations/{authorizationRef}/history")
    public PageResponse<AuditViews.HistoryEntry> authorizationHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @PathVariable @Pattern(regexp = "^authz_[0-9a-f]{32}$") String authorizationRef,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String action) {
        return service().authorizationHistory(SecurityPrincipalSupport.require(principal), marketRef,
                authorizationRef, after, size, from, to, action);
    }

    @GetMapping("/markets/{marketRef}/reviewer-assignments/{assignmentRef}/history")
    public PageResponse<AuditViews.HistoryEntry> assignmentHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @PathVariable @Pattern(regexp = "^asg_[0-9a-f]{32}$") String assignmentRef,
            @RequestParam(name = "page[after]", required = false) String after,
            @RequestParam(name = "page[size]", required = false) Integer size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String action) {
        return service().assignmentHistory(SecurityPrincipalSupport.require(principal), marketRef,
                assignmentRef, after, size, from, to, action);
    }

    private AuditHistoryService service() {
        AuditHistoryService service = auditHistoryService.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
