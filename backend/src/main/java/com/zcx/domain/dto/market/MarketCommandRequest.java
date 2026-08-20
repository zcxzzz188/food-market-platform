package com.zcx.domain.dto.market;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Data;

/** 市集人工命令共用请求。 */
@Data
public class MarketCommandRequest {

    @NotNull
    @PositiveOrZero
    private Long expectedVersion;

    @NotBlank
    @Size(max = 2000)
    private String reason;

    private LocalDateTime occurredAt;
}
