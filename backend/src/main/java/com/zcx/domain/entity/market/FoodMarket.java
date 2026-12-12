package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 活动租户范围锚点及 市集当前投影。 */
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

    /** 市集乐观并发版本。 */
    private Long version;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 食品市集类别代码。 */
    private String categoryCode;

    /** 地域代码。 */
    private String regionCode;

    /** 场地摘要。 */
    private String venueSummary;

    /** 计划开始时间，不等同于事实开始。 */
    private LocalDateTime plannedStartAt;

    /** 计划结束时间，不等同于事实结束。 */
    private LocalDateTime plannedEndAt;

    /** 人工开始命令形成的事实时间。 */
    private LocalDateTime factStartedAt;

    /** 人工事实结束命令形成的事实时间。 */
    private LocalDateTime factEndedAt;

    /** 现实生命周期轴。 */
    private String lifecycleStatus;

    /** 申请窗口轴。 */
    private String applicationStatus;

    /** 公开投影轴。 */
    private String publicStatus;

    /** 是否为演示/非真实活动数据。 */
    private Boolean demoDataFlag;

    /** P-03 招商：费用说明（仅告知，不涉支付结算）。 */
    private String recruitmentFeeSummary;

    /** P-03 招商：可经营条件说明。 */
    private String recruitmentOperatingConditions;

    /** P-03 招商：计划报名开始时间。 */
    private LocalDateTime recruitmentApplicationOpenAt;

    /** P-03 招商：报名截止时间。 */
    private LocalDateTime recruitmentApplicationDeadlineAt;

    /** P-03 招商：预计何时有审核结果说明。 */
    private String recruitmentResultExpectedSummary;

    /** P-03 招商：摊位参考总数。 */
    private Integer recruitmentTotalBoothSlots;

    /** P-03 招商：品类参考配额 JSON。 */
    private String recruitmentCategoryQuotasJson;

    /** P-03 招商：允许商户类型 JSON。 */
    private String recruitmentAllowedMerchantTypesJson;

    /** P-03 招商：招募方式（PUBLIC_AND_INVITE / INVITE_ONLY）。 */
    private String recruitmentMode;

    /** P-03 招商：可分享定向报名邀请令牌。 */
    private String recruitmentInviteToken;
}
