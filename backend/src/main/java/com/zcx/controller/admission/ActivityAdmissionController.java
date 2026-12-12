package com.zcx.controller.admission;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.admission.AdmissionRequests;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.admission.ActivityAdmissionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ActivityAdmissionController {
    private static final String APP="app_[0-9a-f]{32}";
    private static final String MARKET="mkt_[0-9a-f]{32}";
    private final ObjectProvider<ActivityAdmissionService> provider;

    @PostMapping("/markets/{marketRef}/applications")
    public ResponseEntity<Result<AdmissionViews.Application>> draft(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=MARKET) String marketRef,@RequestHeader("Idempotency-Key") String key) {
        return write(201,service().draft(principal(p),marketRef,key));
    }
    @GetMapping("/activity-applications")
    public Result<AdmissionViews.ApplicationList> mine(@AuthenticationPrincipal SecurityPrincipal p,@Valid AdmissionRequests.Query query) {
        return Result.success(service().list(principal(p),null,query));
    }
    @GetMapping("/markets/{marketRef}/applications")
    public Result<AdmissionViews.ApplicationList> market(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=MARKET) String marketRef,@Valid AdmissionRequests.Query query) {
        return Result.success(service().list(principal(p),marketRef,query));
    }
    @GetMapping("/activity-applications/{ref}")
    public Result<AdmissionViews.Application> get(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp=APP) String ref) {
        return Result.success(service().get(principal(p),ref));
    }
    @GetMapping("/activity-applications/{ref}/history")
    public Result<AdmissionViews.HistoryList> history(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@Valid AdmissionRequests.HistoryQuery query) {
        return Result.success(service().history(principal(p),ref,new AdmissionRequests.Query(query.pageNum(),query.pageSize(),null)));
    }
    @PostMapping("/activity-applications/{ref}/submissions")
    public ResponseEntity<Result<AdmissionViews.Application>> submit(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Submission body) {
        return write(202,service().submit(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/material-updates")
    public ResponseEntity<Result<AdmissionViews.Application>> update(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Submission body) {
        return write(202,service().updateMaterials(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/eligibility-checks")
    public ResponseEntity<Result<AdmissionViews.Application>> check(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Command body) {
        return write(200,service().check(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/continuation-confirmations")
    public ResponseEntity<Result<AdmissionViews.Application>> confirm(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Command body) {
        return write(200,service().confirm(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/withdrawals")
    public ResponseEntity<Result<AdmissionViews.Application>> withdraw(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Command body) {
        return write(200,service().withdraw(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/reviews")
    public ResponseEntity<Result<AdmissionViews.Application>> review(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Review body) {
        return write(200,service().review(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/correction-requests")
    public ResponseEntity<Result<AdmissionViews.Application>> correction(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Correction body) {
        return write(202,service().correction(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/special-confirmations")
    public ResponseEntity<Result<AdmissionViews.Application>> special(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Special body) {
        return write(200,service().special(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/decisions")
    public ResponseEntity<Result<AdmissionViews.Application>> decide(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Decision body) {
        return write(200,service().decide(principal(p),ref,body,key));
    }
    @PostMapping("/activity-applications/{ref}/reassessment-requests")
    public ResponseEntity<Result<AdmissionViews.Application>> reassess(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp=APP) String ref,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody AdmissionRequests.Command body) {
        return write(202,service().reassess(principal(p),ref,body,key));
    }
    @GetMapping("/activity-applications/{ref}/materials/{materialRef}/files/{fileRef}")
    public ResponseEntity<byte[]> file(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp=APP) String ref,
            @PathVariable @Pattern(regexp="mat_[0-9a-f]{32}") String materialRef,@PathVariable @Pattern(regexp="obj_[0-9a-f]{32}") String fileRef) {
        return ResponseEntity.ok().header("Cache-Control","no-store").header("Content-Type","application/octet-stream")
                .header("Content-Disposition","attachment; filename=\""+fileRef+"\"")
                .body(service().file(principal(p),ref,materialRef,fileRef));
    }
    private SecurityPrincipal principal(SecurityPrincipal p) { return SecurityPrincipalSupport.require(p); }
    private ActivityAdmissionService service() {
        ActivityAdmissionService service=provider.getIfAvailable(); if(service==null) { throw ApiExceptions.dependencyUnavailable(); } return service;
    }
    private <T>ResponseEntity<Result<T>> write(int status,ServiceResult<T> result) {
        return ResponseEntity.status(status).header("Idempotency-Replayed",Boolean.toString(result.replayed())).body(Result.success(result.data()));
    }
}
