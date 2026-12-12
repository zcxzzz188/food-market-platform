package com.zcx.domain.entity.notice;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 渠道投递明细：按渠道独立记录站内或邮件的真实投递结果，绝不把发出等同于对方已读或行动。 */
@Data
public class NotificationChannelDelivery {

    @TableId("channel_delivery_id")
    private Long id;

    private String deliveryRef;

    private Long notificationId;

    private String channelCode;

    private String recipientAddress;

    private String statusCode;

    private Integer attemptCount;

    private String providerResponse;

    private String failureCode;

    private String failureReason;

    private LocalDateTime sentAt;

    private LocalDateTime deliveredAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
