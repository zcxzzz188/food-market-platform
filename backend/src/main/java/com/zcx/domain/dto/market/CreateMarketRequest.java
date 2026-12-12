package com.zcx.domain.dto.market;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/** 创建 Slice 1 市集的请求（含 P-03 招商招摊可选配置）。 */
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

    @Size(max = 1000)
    private String feeSummary;

    @Size(max = 2000)
    private String operatingConditions;

    private LocalDateTime applicationOpenAt;

    private LocalDateTime applicationDeadlineAt;

    @Size(max = 500)
    private String resultExpectedSummary;

    @Min(1)
    @Max(10000)
    private Integer totalBoothSlots;

    @Size(max = 20)
    private List<@Valid CategoryQuotaRequest> categoryQuotas;

    @Size(max = 2)
    private List<@NotBlank @Pattern(regexp = "FIXED_FOOD_MERCHANT|FOOD_STALL") String> allowedMerchantTypes;

    @Pattern(regexp = "PUBLIC_AND_INVITE|INVITE_ONLY")
    private String recruitmentMode;
}
