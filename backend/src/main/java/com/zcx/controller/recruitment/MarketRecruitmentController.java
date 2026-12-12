package com.zcx.controller.recruitment;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.market.RecruitmentMarketQueryDTO;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.market.MarketRecruitmentService;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** P-03 招商招摊报名衔接接口：商户端在招市集大厅、定向受邀报名落地页与邀请链接生成。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class MarketRecruitmentController {

    @Resource
    private ObjectProvider<MarketRecruitmentService> serviceProvider;

    @GetMapping("/recruitment/markets")
    public ResponseEntity<Result<MarketViews.RecruitmentMarketListVO>> listRecruitingMarkets(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid RecruitmentMarketQueryDTO query) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Result.success(service().listRecruitingMarkets(
                        SecurityPrincipalSupport.require(principal), query)));
    }

    @GetMapping("/public/recruitment/invites/{inviteToken}")
    public ResponseEntity<Result<MarketViews.RecruitmentMarket>> getInviteLanding(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^minv_[0-9a-f]{32}$") String inviteToken) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Result.success(service().getByInviteToken(principal, inviteToken)));
    }

    @PostMapping("/markets/{marketRef}/invite-link/regenerate")
    public ResponseEntity<Result<MarketViews.Market>> regenerateInviteLink(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = "^mkt_[0-9a-f]{32}$") String marketRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        ServiceResult<MarketViews.Market> result = service().regenerateInviteLink(
                SecurityPrincipalSupport.require(principal), marketRef, idempotencyKey);
        return ResponseEntity.ok()
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private MarketRecruitmentService service() {
        MarketRecruitmentService service = serviceProvider.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }
}
