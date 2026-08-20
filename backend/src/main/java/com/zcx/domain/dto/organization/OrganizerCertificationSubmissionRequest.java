package com.zcx.domain.dto.organization;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/** 首次、补正、正常更新和重新认证共用的材料提交请求。 */
@Data
public class OrganizerCertificationSubmissionRequest {

    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @NotEmpty
    @Size(max = 3)
    @Valid
    private List<CertificationMaterialRequest> materials;

    @Size(max = 2000)
    private String correctionNote;

    @Pattern(regexp = "case_[0-9a-f]{32}")
    private String sourceCaseRef;
}
