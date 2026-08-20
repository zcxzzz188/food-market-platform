package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 平台组织认证治理查询参数。 */
@Data
public class OrganizerCertificationQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;

    private String certificationStatus;
    private String processKind;
    private String processStatus;
}
