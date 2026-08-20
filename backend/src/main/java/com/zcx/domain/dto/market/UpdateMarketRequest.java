package com.zcx.domain.dto.market;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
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
}
