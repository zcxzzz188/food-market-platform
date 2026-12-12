package com.zcx.domain.dto.merchant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

@Data
public class CertificationSubmissionRequestDTO {
    @PositiveOrZero
    private Long expectedVersion;

    @NotNull
    @Pattern(regexp = "FIRST|CORRECTION|NORMAL_UPDATE|REAUTHENTICATION")
    private String processKindCode;

    /** 主体认证须明确经办授权是否触发；人工审核仍须核对本人/代理关系。 */
    private Boolean agencyProofRequired;

    @NotEmpty
    @Size(max = 20)
    private List<@Valid CertificationMaterialRequestDTO> materials;

    @Size(max = 1000)
    private String correctionNote;
}
