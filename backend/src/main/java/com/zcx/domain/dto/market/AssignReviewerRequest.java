package com.zcx.domain.dto.market;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 指定或变更活动审核责任人请求。 */
public record AssignReviewerRequest(
        @NotBlank @Pattern(regexp = "^mem_[0-9a-f]{32}$") String memberRef,
        @NotNull LocalDateTime assignedAt,
        @NotBlank @Size(max = 500) String changeReason,
        @PositiveOrZero Long expectedVersion) {
}
