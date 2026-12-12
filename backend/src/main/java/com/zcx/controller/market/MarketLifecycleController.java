package com.zcx.controller.market;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.market.CreateMarketRequest;
import com.zcx.domain.dto.market.MarketCommandRequest;
import com.zcx.domain.dto.market.MarketQueryDTO;
import com.zcx.domain.dto.market.MarketHistoryQueryDTO;
import com.zcx.domain.dto.market.MarketPublicationRequest;
import com.zcx.domain.dto.market.PublicMarketQueryDTO;
import com.zcx.domain.dto.market.UpdateMarketRequest;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.market.MarketLifecycleService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Slice 1 市集配置、三轴人工命令和公开投影接口。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class MarketLifecycleController {

    @Resource
    private ObjectProvider<MarketLifecycleService> serviceProvider;

    @GetMapping("/markets")
    public Result<MarketViews.MarketListVO> list(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid MarketQueryDTO query) {
        return Result.success(service().list(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/markets")
    public ResponseEntity<Result<MarketViews.Market>> create(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateMarketRequest request) {
        ServiceResult<MarketViews.Market> result = service().create(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return ResponseEntity.status(201)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @GetMapping("/markets/{marketRef}")
    public Result<MarketViews.Market> get(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef) {
        return Result.success(service().get(SecurityPrincipalSupport.require(principal), marketRef));
    }

    @GetMapping("/markets/{marketRef}/lifecycle-history")
    public Result<MarketViews.LifecycleHistoryListVO> lifecycleHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @Valid MarketHistoryQueryDTO query) {
        return Result.success(service().lifecycleHistory(
                SecurityPrincipalSupport.require(principal), marketRef, query));
    }

    @GetMapping("/markets/{marketRef}/publication-history")
    public Result<MarketViews.PublicationHistoryListVO> publicationHistory(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @Valid MarketHistoryQueryDTO query) {
        return Result.success(service().publicationHistory(
                SecurityPrincipalSupport.require(principal), marketRef, query));
    }

    @PatchMapping("/markets/{marketRef}")
    public ResponseEntity<Result<MarketViews.Market>> update(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody UpdateMarketRequest request) {
        ServiceResult<MarketViews.Market> result = service().update(
                SecurityPrincipalSupport.require(principal), marketRef, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @PostMapping("/markets/{marketRef}/application-open")
    public ResponseEntity<Result<MarketViews.Market>> openApplication(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "APPLICATION_OPEN", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/application-stop")
    public ResponseEntity<Result<MarketViews.Market>> stopApplication(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "APPLICATION_STOP", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/ready-to-start")
    public ResponseEntity<Result<MarketViews.Market>> readyToStart(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "READY_TO_START", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/start")
    public ResponseEntity<Result<MarketViews.Market>> start(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "START", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/fact-end")
    public ResponseEntity<Result<MarketViews.Market>> factEnd(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "FACT_END", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/cancel")
    public ResponseEntity<Result<MarketViews.Market>> cancel(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "CANCEL", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/terminate")
    public ResponseEntity<Result<MarketViews.Market>> terminate(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketCommandRequest request) {
        return command(principal, marketRef, "TERMINATE", request, idempotencyKey);
    }

    @PostMapping("/markets/{marketRef}/publication")
    public ResponseEntity<Result<MarketViews.Market>> publication(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MarketPublicationRequest request) {
        ServiceResult<MarketViews.Market> result = service().publication(
                SecurityPrincipalSupport.require(principal), marketRef, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    @GetMapping("/public/markets")
    public ResponseEntity<Result<MarketViews.PublicMarketListVO>> publicList(@Valid PublicMarketQueryDTO query) {
        return ResponseEntity.ok().header("Cache-Control","no-store").body(Result.success(service().publicList(query)));
    }

    @GetMapping("/public/markets/{marketRef}")
    public ResponseEntity<Result<MarketViews.PublicMarket>> publicGet(
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef) {
        return ResponseEntity.ok().header("Cache-Control","no-store").body(Result.success(service().publicGet(marketRef)));
    }

    private ResponseEntity<Result<MarketViews.Market>> command(
            SecurityPrincipal principal,
            String marketRef,
            String command,
            MarketCommandRequest request,
            String idempotencyKey) {
        ServiceResult<MarketViews.Market> result = service().command(
                SecurityPrincipalSupport.require(principal), marketRef, command, request, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private MarketLifecycleService service() {
        MarketLifecycleService service = serviceProvider.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
