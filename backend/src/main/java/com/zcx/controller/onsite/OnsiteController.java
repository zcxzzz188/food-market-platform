package com.zcx.controller.onsite;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.onsite.OnsiteRequests;
import com.zcx.domain.vo.onsite.OnsiteViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.onsite.OnsiteService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequestMapping("/api/v1")
public class OnsiteController {
    @Resource
    private ObjectProvider<OnsiteService> provider;

    @GetMapping("/onsite/markets")
    public Result<List<OnsiteViews.AccessibleMarket>> accessibleMarkets(@AuthenticationPrincipal SecurityPrincipal p) {
        return Result.success(service().accessibleMarkets(SecurityPrincipalSupport.require(p)));
    }

    @GetMapping("/markets/{marketRef}/onsite-candidates")
    public Result<List<OnsiteViews.AllocationCandidate>> allocationCandidates(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef) {
        return Result.success(service().allocationCandidates(SecurityPrincipalSupport.require(p), marketRef));
    }

    @GetMapping("/markets/{marketRef}/onsite-lookup")
    public Result<OnsiteViews.LookupResult> lookup(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef,
            @Valid OnsiteRequests.LookupQuery query) {
        return Result.success(service().lookup(SecurityPrincipalSupport.require(p), marketRef, query.code()));
    }

    @GetMapping("/onsite-participations")
    public Result<OnsiteViews.Page<OnsiteViews.Participation>> mine(@AuthenticationPrincipal SecurityPrincipal p, @Valid OnsiteRequests.Query query) {
        return Result.success(service().mine(SecurityPrincipalSupport.require(p), query));
    }

    @GetMapping("/markets/{marketRef}/onsite-deadline-policy")
    public Result<OnsiteViews.Policy> policy(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef) {
        return Result.success(service().policy(SecurityPrincipalSupport.require(p), marketRef));
    }

    @PostMapping("/markets/{marketRef}/onsite-deadline-policy")
    public ResponseEntity<Result<OnsiteViews.Policy>> setPolicy(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.DeadlinePolicy request) {
        return write(200, service().setPolicy(SecurityPrincipalSupport.require(p), marketRef, request, key));
    }

    @GetMapping("/markets/{marketRef}/booths")
    public Result<OnsiteViews.Page<OnsiteViews.Booth>> booths(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef, @Valid OnsiteRequests.Query request) {
        return Result.success(service().booths(SecurityPrincipalSupport.require(p), marketRef, request));
    }

    @PostMapping("/markets/{marketRef}/booths")
    public ResponseEntity<Result<OnsiteViews.Booth>> createBooth(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Booth request) {
        return write(201, service().createBooth(SecurityPrincipalSupport.require(p), marketRef, request, key));
    }

    @PostMapping("/activity-applications/{ref}/booth-allocations")
    public ResponseEntity<Result<OnsiteViews.Participation>> allocate(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "app_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Allocate request) {
        return write(200, service().allocate(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @GetMapping("/onsite-participations/{ref}")
    public Result<OnsiteViews.Participation> get(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref) {
        return Result.success(service().get(SecurityPrincipalSupport.require(p), ref));
    }

    @GetMapping("/markets/{marketRef}/onsite-participations")
    public Result<OnsiteViews.Page<OnsiteViews.Participation>> list(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef, @Valid OnsiteRequests.ParticipationQuery request) {
        return Result.success(service().list(SecurityPrincipalSupport.require(p), marketRef, request));
    }

    @PostMapping("/onsite-participations/{ref}/booth-adjustments")
    public ResponseEntity<Result<OnsiteViews.Participation>> adjust(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Allocate request) {
        return write(200, service().adjust(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/booth-releases")
    public ResponseEntity<Result<OnsiteViews.Participation>> release(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Command request) {
        return write(200, service().release(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/eligibility-checks")
    public ResponseEntity<Result<OnsiteViews.Participation>> check(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Command request) {
        return write(200, service().check(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/attendance")
    public ResponseEntity<Result<OnsiteViews.Participation>> attend(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Attendance request) {
        return write(200, service().attend(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/attendance-confirmations")
    public ResponseEntity<Result<OnsiteViews.Participation>> confirmAttendance(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.AttendanceConfirmation request) {
        return write(200, service().confirmAttendance(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/dispositions")
    public ResponseEntity<Result<OnsiteViews.Participation>> disposition(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Disposition request) {
        return write(200, service().disposition(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/onsite-participations/{ref}/inspections")
    public ResponseEntity<Result<OnsiteViews.Inspection>> inspect(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Inspection request) {
        return write(201, service().inspect(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @GetMapping("/onsite-participations/{ref}/inspections")
    public Result<OnsiteViews.Page<OnsiteViews.Inspection>> inspections(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @Valid OnsiteRequests.Query request) {
        return Result.success(service().inspections(SecurityPrincipalSupport.require(p), ref, request));
    }

    @PostMapping("/inspections/{ref}/rectifications")
    public ResponseEntity<Result<OnsiteViews.Rectification>> rectify(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "insp_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Rectification request) {
        return write(201, service().rectify(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @GetMapping("/rectifications/{ref}")
    public Result<OnsiteViews.Rectification> rectification(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "rect_[0-9a-f]{32}") String ref) {
        return Result.success(service().rectification(SecurityPrincipalSupport.require(p), ref));
    }

    @GetMapping("/onsite-participations/{ref}/rectifications")
    public Result<OnsiteViews.Page<OnsiteViews.Rectification>> rectifications(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @Valid OnsiteRequests.Query request) {
        return Result.success(service().rectifications(SecurityPrincipalSupport.require(p), ref, request));
    }

    @PostMapping("/rectifications/{ref}/submissions")
    public ResponseEntity<Result<OnsiteViews.Rectification>> submit(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "rect_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Submission request) {
        return write(200, service().submit(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/rectifications/{ref}/reviews")
    public ResponseEntity<Result<OnsiteViews.Rectification>> review(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "rect_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Review request) {
        return write(200, service().review(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/rectifications/{ref}/deadline-updates")
    public ResponseEntity<Result<OnsiteViews.Rectification>> deadline(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "rect_[0-9a-f]{32}") String ref, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody OnsiteRequests.Deadline request) {
        return write(200, service().deadline(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @PostMapping("/markets/{marketRef}/entry-reminders")
    public ResponseEntity<Result<OnsiteViews.ReminderBatchResult>> sendEntryReminders(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp = "mkt_[0-9a-f]{32}") String marketRef,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody(required = false) OnsiteRequests.ReminderRequest request) {
        return write(200, service().sendEntryReminders(SecurityPrincipalSupport.require(p), marketRef, request, key));
    }

    @PostMapping("/rectifications/{ref}/due-reminders")
    public ResponseEntity<Result<OnsiteViews.DueReminderResult>> sendDueReminder(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp = "rect_[0-9a-f]{32}") String ref,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody(required = false) OnsiteRequests.ReminderRequest request) {
        return write(200, service().sendDueReminder(SecurityPrincipalSupport.require(p), ref, request, key));
    }

    @GetMapping("/onsite-participations/{ref}/history")
    public Result<OnsiteViews.Page<OnsiteViews.Fact>> history(@AuthenticationPrincipal SecurityPrincipal p, @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref, @Valid OnsiteRequests.Query request) {
        return Result.success(service().history(SecurityPrincipalSupport.require(p), ref, request));
    }

    @GetMapping("/onsite-participations/{ref}/facts/{factRef}/files/{fileRef}")
    public ResponseEntity<byte[]> evidence(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp = "ons_[0-9a-f]{32}") String ref,
            @PathVariable @Pattern(regexp = "hist_[0-9a-f]{32}") String factRef,
            @PathVariable @Pattern(regexp = "obj_[0-9a-f]{32}") String fileRef) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").header("Content-Type", "application/octet-stream")
                .header("Content-Disposition", "attachment; filename=\"" + fileRef + "\"")
                .body(service().evidence(SecurityPrincipalSupport.require(p), ref, factRef, fileRef));
    }

    private OnsiteService service() {
        OnsiteService service = provider.getIfAvailable(); if (service == null) { throw ApiExceptions.dependencyUnavailable(); } return service;
    }
    private <T> ResponseEntity<Result<T>> write(int status, ServiceResult<T> result) {
        return ResponseEntity.status(status).header("Idempotency-Replayed", Boolean.toString(result.replayed())).body(Result.success(result.data()));
    }
}
