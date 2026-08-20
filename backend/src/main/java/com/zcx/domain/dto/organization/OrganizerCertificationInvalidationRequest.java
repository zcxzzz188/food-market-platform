package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

/** 平台管理员记录组织认证失效事实。 */
@Data
public class OrganizerCertificationInvalidationRequest {

    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @NotNull
    @Pattern(regexp = "EXPIRED|INVALIDATED|WITHDRAWN|REVOKED|SUBSTANTIVE_CHANGE")
    private String reasonCode;

    @NotBlank
    @Size(max = 2000)
    private String reason;

    private LocalDateTime occurredAt;
}
