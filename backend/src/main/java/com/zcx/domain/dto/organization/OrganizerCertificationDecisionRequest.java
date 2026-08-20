package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

/** 平台管理员人工认证审核结论；CORRECTION_REQUIRED 不形成最终认证效力结论。 */
@Data
public class OrganizerCertificationDecisionRequest {

    @NotNull
    @Pattern(regexp = "case_[0-9a-f]{32}")
    private String caseRef;

    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @NotNull
    @Pattern(regexp = "CORRECTION_REQUIRED|APPROVED|REJECTED")
    private String decisionCode;

    @NotBlank
    @Size(max = 2000)
    private String reason;

    private LocalDateTime validFrom;
    private LocalDateTime validUntil;
}
