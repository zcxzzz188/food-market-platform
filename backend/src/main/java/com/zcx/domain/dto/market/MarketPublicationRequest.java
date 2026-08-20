package com.zcx.domain.dto.market;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 市集明确发布或撤回命令。 */
@Data
public class MarketPublicationRequest {

    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @NotNull
    @Pattern(regexp = "PUBLISH|WITHDRAW")
    private String action;

    @Size(max = 2000)
    private String reason;
}
