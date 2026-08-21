package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProfileCorrectionRequestDTO {
    @NotNull
    private Long expectedVersion;

    @NotBlank
    @Size(max = 1000)
    private String correctionReason;

    @Size(max = 500)
    private String identitySummary;
}
