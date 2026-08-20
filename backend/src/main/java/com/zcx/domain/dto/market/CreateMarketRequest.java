package com.zcx.domain.dto.market;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

/** 创建 Slice 1 市集的请求。 */
@Data
public class CreateMarketRequest {

    @NotBlank
    @Size(max = 200)
    private String displayName;

    @NotNull
    @Pattern(regexp = "FOOD_MARKET")
    private String categoryCode;

    @NotNull
    @Pattern(regexp = "JINHUA_JINDONG")
    private String regionCode;

    @Size(max = 500)
    private String venueSummary;

    @NotNull
    private LocalDateTime plannedStartAt;

    @NotNull
    private LocalDateTime plannedEndAt;

    @NotNull
    @Valid
    private MarketApplicationPolicyRequest applicationPolicy;
}
