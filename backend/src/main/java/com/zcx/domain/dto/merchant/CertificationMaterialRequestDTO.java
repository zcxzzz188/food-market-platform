package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
public class CertificationMaterialRequestDTO {
    @NotBlank
    private String materialCode;

    @Positive
    private Long materialVersion;

    @Size(max = 10)
    private List<@NotBlank String> fileRefs;

    private Map<String, String> structuredFields;
}
