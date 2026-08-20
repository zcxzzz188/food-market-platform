package com.zcx.domain.dto.market;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 私有市集列表查询参数。 */
@Data
public class MarketQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;

    private String lifecycleStatus;
    private String applicationStatus;
}
