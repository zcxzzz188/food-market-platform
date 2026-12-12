package com.zcx.domain.dto.market;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 轻量品类参考配额项（非重型配额管理，不保证录用）。 */
@Data
public class CategoryQuotaRequest {

    @NotBlank
    @Size(max = 64)
    private String categoryName;

    @NotNull
    @Min(1)
    @Max(10000)
    private Integer quotaCount;
}
