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

/** 市集配置更新请求；状态转换使用命名命令，不使用 newStatus。 */
@Data
public class UpdateMarketRequest {

    @NotNull
    private Long expectedVersion;

    @Size(min = 1, max = 200)
    private String displayName;

    @Size(max = 500)
    private String venueSummary;

    private LocalDateTime plannedStartAt;
    private LocalDateTime plannedEndAt;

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
