package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class CertificationRectificationRequestDTO {
    @NotNull
    private Long expectedVersion;

    @NotBlank
    @Size(max = 1000)
    private String reasonSummary;

    @NotBlank
    @Size(max = 1000)
    private String correctionScope;

    @NotNull
    private LocalDateTime rectificationDueAt;
}
