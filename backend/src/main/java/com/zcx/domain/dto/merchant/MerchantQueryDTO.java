package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/** 商户主档与认证状态分页查询参数。 */
@Data
public class MerchantQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;

    private String registrationStatusCode;

    private String processStatusCode;

    private String merchantTypeCode;

    private String sortBy;
}
