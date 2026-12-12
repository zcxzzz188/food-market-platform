package com.zcx.domain.dto.merchant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

/** 审核员一页并行核验并一次性出结果请求。 */
@Data
public class WorkbenchReviewDecisionRequestDTO {

    @Valid
    private StageDecisionDTO subjectDecision;

    @Valid
    private StageDecisionDTO qualificationDecision;

    @Data
    public static class StageDecisionDTO {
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

        /** 固定商户经人工核实依法无需 MAT-FQ-001/002/003 时显式勾选，替代手填编码串。 */
        private Boolean exemptFixedLicenses;
    }
}
