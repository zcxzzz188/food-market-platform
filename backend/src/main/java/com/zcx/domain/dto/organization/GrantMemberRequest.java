package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 建立组织成员关系请求。 */
public record GrantMemberRequest(
        @NotBlank @Pattern(regexp = "^acct_[0-9a-f]{32}$") String accountRef,
        @NotNull LocalDateTime effectiveAt,
        LocalDateTime expiresAt) {
}
