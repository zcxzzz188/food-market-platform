package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class AiTaskCreateRequestDTO {
    @NotBlank
    @Pattern(regexp = "OCR_EXTRACTION|STRUCTURED_EXTRACTION|RULE_ASSISTANCE|NON_OFFICIAL_SIMULATION")
    private String taskTypeCode;
}
