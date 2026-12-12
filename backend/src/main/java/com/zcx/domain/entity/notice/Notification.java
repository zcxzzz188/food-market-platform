package com.zcx.domain.entity.notice;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 系统内通知记录；通知不是业务事实或关键待办替代。 */
@Data
public class Notification {

    /** 数据库内部通知主键。 */
    @TableId("notification_id")
    private Long id;

    /** 对外通知引用。 */
    private String notificationRef;

    /** 接收账户内部主键。 */
    private Long recipientAccountId;

    /** 组织范围；平台通知为空。 */
    private Long organizerId;

    /** 活动范围；非活动通知为空。 */
    private Long marketId;

    /** 提交后事件来源键。 */
    private String sourceEventKey;

    /** 通知类型代码。 */
    private String notificationTypeCode;

    /** 最小标题。 */
    private String title;

    /** 最小摘要。 */
    private String summary;

    /** 系统内可查时间。 */
    private LocalDateTime availableAt;

    /** 本人读取时间。 */
    private LocalDateTime readAt;

    /** 通知可查或失败状态。 */
    private String deliveryStateCode;


    /** 触达四态及失败状态：SENT / DELIVERED / READ / CONFIRMED / FAILED。 */
    private String reachStateCode;

    /** 发出时间。 */
    private LocalDateTime sentAt;

    /** 站内或渠道送达时间。 */
    private LocalDateTime deliveredAt;

    /** 收件人显式确认时间。 */
    private LocalDateTime confirmedAt;

    /** 收件人确认备注。 */
    private String confirmNote;

    /** 移动/网页端直达办理路径。 */
    private String actionPath;

    /** 关联截止时间（如整改时限，用于倒计时提醒）。 */
    private LocalDateTime dueAt;

    /** 失败跟进责任人账户主键。 */
    private Long ownerAccountId;

    /** 失败跟进状态：NONE / PENDING / RESOLVED。 */
    private String followupStatusCode;

    /** 跟进方式：MANUAL_CONTACT / TASK_CARD_FORWARDED / EMAIL_RETRIED。 */
    private String followupChannelCode;

    /** 责任人跟进说明。 */
    private String followupNote;

    /** 跟进处理人账户主键。 */
    private Long followupByAccountId;

    /** 跟进处理时间。 */
    private LocalDateTime followupAt;

    /** 创建来源账户；系统创建时为空。 */
    private Long createdByAccountId;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;

    /** 读取/失败状态版本。 */
    private Long version;
}
