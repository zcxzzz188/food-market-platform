package com.zcx.domain.dto.market;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 单个市集生命周期与发布历史的分页参数。 */
@Data
public class MarketHistoryQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;
}
