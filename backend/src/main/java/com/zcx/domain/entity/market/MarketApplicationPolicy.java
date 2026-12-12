package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import lombok.Data;

/** 市集申请窗口条件配置；不承载 Slice 2 申请事实。 */
@Data
public class MarketApplicationPolicy {

    @TableId(value = "policy_id", type = IdType.AUTO)
    private Long id;
    private String policyRef;
    private String marketRef;
    private String conditionCodes;
    private String materialCategoryCodes;
    private Long policyVersion;
    private String updatedByAccountRef;
    private LocalDateTime updatedAt;
}
