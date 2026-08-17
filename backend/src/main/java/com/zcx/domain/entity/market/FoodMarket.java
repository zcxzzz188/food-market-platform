package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 活动租户范围锚点；本 Slice 不承载市集生命周期。 */
@Data
public class FoodMarket {

    /** 数据库内部活动主键。 */
    @TableId("market_id")
    private Long id;

    /** 对外活动引用。 */
    private String marketRef;

    /** 所属组织内部主键。 */
    private Long organizerId;

    /** 最小显示名称。 */
    private String displayName;

    /** 受控初始化来源账户；系统初始化时可为空。 */
    private Long createdByAccountId;

    /** 锚点元数据版本。 */
    private Long version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
