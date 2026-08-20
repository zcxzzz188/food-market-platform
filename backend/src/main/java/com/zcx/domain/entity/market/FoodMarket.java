package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 活动租户范围锚点及 Slice 1 市集当前投影。 */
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

    /** Slice 1 市集名称；旧锚点字段保持独立。 */
    private String slice1DisplayName;

    /** Slice 1 食品市集类别代码。 */
    private String slice1CategoryCode;

    /** Slice 1 地域代码。 */
    private String slice1RegionCode;

    /** Slice 1 场地摘要。 */
    private String slice1VenueSummary;

    /** 计划开始时间，不等同于事实开始。 */
    private LocalDateTime slice1PlannedStartAt;

    /** 计划结束时间，不等同于事实结束。 */
    private LocalDateTime slice1PlannedEndAt;

    /** 人工开始命令形成的事实时间。 */
    private LocalDateTime slice1FactStartedAt;

    /** 人工事实结束命令形成的事实时间。 */
    private LocalDateTime slice1FactEndedAt;

    /** Slice 1 现实生命周期轴。 */
    private String slice1LifecycleStatus;

    /** Slice 1 申请窗口轴。 */
    private String slice1ApplicationStatus;

    /** Slice 1 公开投影轴。 */
    private String slice1PublicStatus;

    /** 是否为演示/非真实活动数据。 */
    private Boolean slice1DemoDataFlag;

    /** Slice 1 乐观并发版本。 */
    private Long slice1MarketVersion;

    /** Slice 1 创建者外部引用。 */
    private String slice1CreatedByAccountRef;

    /** Slice 1 业务创建时间。 */
    private LocalDateTime slice1CreatedAt;

    /** Slice 1 业务更新时间。 */
    private LocalDateTime slice1UpdatedAt;
}
