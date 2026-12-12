package com.zcx.controller.closeout;

import com.zcx.common.api.Result;
import com.zcx.domain.dto.closeout.CloseoutRequests;
import com.zcx.domain.vo.closeout.CloseoutViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.closeout.MarketCloseoutService;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@Validated
@RequestMapping("/api/v1")
public class MarketCloseoutController {
    @Resource private ObjectProvider<MarketCloseoutService> provider;
    @GetMapping("/markets/{marketRef}/completion")
    public Result<CloseoutViews.Completion> get(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef) {
        return Result.success(service().completion(principal(p),marketRef));
    }
    @PostMapping("/markets/{marketRef}/end-checks")
    public ResponseEntity<Result<CloseoutViews.Completion>> check(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.Command r) {
        return write(service().check(principal(p),marketRef,r,key));
    }
    @PostMapping("/markets/{marketRef}/normal-completions")
    public ResponseEntity<Result<CloseoutViews.Completion>> complete(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.Command r) {
        return write(service().finish(principal(p),marketRef,r,key,false));
    }
    @PostMapping("/markets/{marketRef}/minimal-archives")
    public ResponseEntity<Result<CloseoutViews.Completion>> archive(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.Command r) {
        return write(service().finish(principal(p),marketRef,r,key,true));
    }
    @GetMapping("/markets/{marketRef}/end-checks")
    public Result<CloseoutViews.Page<CloseoutViews.Check>> history(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,@Valid CloseoutRequests.Query q) {
        return Result.success(service().history(principal(p),marketRef,q));
    }
    @GetMapping("/onsite-participations/{onsiteRef}/publication")
    public Result<CloseoutViews.Publication> publication(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="ons_[0-9a-f]{32}") String onsiteRef) {
        return Result.success(service().publication(principal(p),onsiteRef));
    }
    @PostMapping("/onsite-participations/{onsiteRef}/publication-proposals")
    public ResponseEntity<Result<CloseoutViews.Publication>> propose(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="ons_[0-9a-f]{32}") String onsiteRef,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.Publication r) {
        return write(service().propose(principal(p),onsiteRef,r,key));
    }
    @PostMapping("/participation-publications/{ref}/merchant-confirmations")
    public ResponseEntity<Result<CloseoutViews.Publication>> confirm(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="pub_[0-9a-f]{32}") String ref,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.Command r) {
        return write(service().confirm(principal(p),ref,r,key));
    }
    @PostMapping("/participation-publications/{ref}/decisions")
    public ResponseEntity<Result<CloseoutViews.Publication>> decide(@AuthenticationPrincipal SecurityPrincipal p,@PathVariable @Pattern(regexp="pub_[0-9a-f]{32}") String ref,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CloseoutRequests.PublicationDecision r) {
        return write(service().decide(principal(p),ref,r,key));
    }
    @GetMapping("/participation-publications/{ref}/history")
    public Result<CloseoutViews.Page<CloseoutViews.PublicationHistory>> publicationHistory(@AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp="pub_[0-9a-f]{32}") String ref,@Valid CloseoutRequests.Query q) {
        return Result.success(service().publicationHistory(principal(p),ref,q));
    }
    @GetMapping("/public/markets/{marketRef}/participations")
    public ResponseEntity<Result<CloseoutViews.Page<CloseoutViews.PublicParticipation>>> publicList(@PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,@Valid CloseoutRequests.Query q) {
        return ResponseEntity.ok().header("Cache-Control","no-store").body(Result.success(service().publicList(marketRef,q)));
    }
    @GetMapping("/markets/{marketRef}/publications/batch-preview")
    public ResponseEntity<Result<CloseoutViews.BatchPreview>> batchPreview(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef) {
        return ResponseEntity.ok().header("Cache-Control","no-store")
                .body(Result.success(service().batchPreview(principal(p),marketRef)));
    }
    @PostMapping("/markets/{marketRef}/publications/batch-publish")
    public ResponseEntity<Result<CloseoutViews.BatchPublishResult>> batchPublish(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp="mkt_[0-9a-f]{32}") String marketRef,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody CloseoutRequests.BatchPublish r) {
        return write(service().batchPublish(principal(p),marketRef,r,key));
    }
    @PostMapping("/participation-publications/{ref}/merchant-withdrawals")
    public ResponseEntity<Result<CloseoutViews.Publication>> merchantWithdraw(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp="pub_[0-9a-f]{32}") String ref,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody CloseoutRequests.Command r) {
        return write(service().merchantWithdraw(principal(p),ref,r,key));
    }
    @PostMapping("/applications/{applicationRef}/publication-consent/withdraw")
    public ResponseEntity<Result<CloseoutViews.ConsentWithdrawResult>> merchantWithdrawConsent(
            @AuthenticationPrincipal SecurityPrincipal p,
            @PathVariable @Pattern(regexp="app_[0-9a-f]{32}") String applicationRef,
            @RequestHeader("Idempotency-Key") String key,
            @Valid @RequestBody CloseoutRequests.ConsentWithdraw r) {
        return write(service().merchantWithdrawConsent(principal(p),applicationRef,r,key));
    }
    private SecurityPrincipal principal(SecurityPrincipal p) { return SecurityPrincipalSupport.require(p); }
    private MarketCloseoutService service() {
        MarketCloseoutService service=provider.getIfAvailable();
        if(service==null) { throw com.zcx.common.exception.ApiExceptions.dependencyUnavailable(); }
        return service;
    }
    private <T> ResponseEntity<Result<T>> write(ServiceResult<T> result) {
        return ResponseEntity.ok().header("Idempotency-Replayed",Boolean.toString(result.replayed())).body(Result.success(result.data()));
    }
}
