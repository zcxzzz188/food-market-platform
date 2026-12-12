package com.zcx.domain.dto.market;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDateTime;
import lombok.Data;

/** 商户端“正在招摊的市集”列表查询条件。 */
@Data
public class RecruitmentMarketQueryDTO {

    @Min(1)
    private Integer pageNum = 1;

    @Min(1)
    @Max(100)
    private Integer pageSize = 10;

    @Pattern(regexp = "JINHUA_JINDONG")
    private String regionCode;

    private LocalDateTime startFrom;

    private LocalDateTime startTo;

    @Min(0)
    private Integer minRemainingSlots;

    @Pattern(regexp = "FIXED_FOOD_MERCHANT|FOOD_STALL")
    private String allowedMerchantType;
}
