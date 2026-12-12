package com.zcx.domain.dto.organization;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 组织成员邀请列表分页查询参数。 */
@Data
public class OrganizerInvitationQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;
}
