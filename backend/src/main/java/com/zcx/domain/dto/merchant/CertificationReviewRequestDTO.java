package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class CertificationReviewRequestDTO {
    @NotNull
    private Long expectedVersion;

    @NotBlank
    @Pattern(regexp = "CORRECTION_REQUIRED|APPROVED|REJECTED")
    private String conclusionCode;

    @NotBlank
    @Size(max = 1000)
    private String reasonSummary;

    @Size(max = 1000)
    private String correctionScope;

    private LocalDateTime rectificationDueAt;

    private Boolean existingBasisStillValid;

    @Pattern(regexp = "EXPIRED|REVOKED|SUBSTANTIVE_CHANGE")
    private String invalidationReasonCode;
}
