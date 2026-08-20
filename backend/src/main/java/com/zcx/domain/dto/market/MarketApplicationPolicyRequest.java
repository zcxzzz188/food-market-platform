package com.zcx.domain.dto.market;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/** 市集申请窗口条件配置，不创建商户申请事实。 */
@Data
public class MarketApplicationPolicyRequest {

    @NotNull
    @Size(max = 50)
    private List<String> conditionCodes;

    @NotNull
    @Size(max = 50)
    private List<String> materialCategoryCodes;
}
