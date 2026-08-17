package com.zcx.domain.dto.market;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDateTime;

/** 建立活动授权请求。 */
public record GrantAuthorizationRequest(
        @NotBlank @Pattern(regexp = "^mem_[0-9a-f]{32}$") String memberRef,
        @NotBlank @Pattern(regexp = "^(APPLICATION_REVIEW_ASSIST|ONSITE_OPERATION_ASSIST)$")
        String authorizationScopeCode,
        @NotNull LocalDateTime effectiveAt,
        LocalDateTime expiresAt) {
}
