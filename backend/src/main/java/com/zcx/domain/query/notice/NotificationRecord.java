package com.zcx.domain.query.notice;

import java.time.LocalDateTime;
import lombok.Data;

/** 通知列表查询投影。 */
@Data
public class NotificationRecord {

    private Long id;
    private String notificationRef;
    private String notificationTypeCode;
    private String title;
    private String summary;
    private LocalDateTime availableAt;
    private LocalDateTime readAt;
    private String deliveryStateCode;
    private String reachStateCode;
    private LocalDateTime sentAt;
    private LocalDateTime deliveredAt;
    private LocalDateTime confirmedAt;
    private String confirmNote;
    private String actionPath;
    private LocalDateTime dueAt;
    private Long organizerId;
    private Long marketId;
    private String marketRef;
    private String sourceEventKey;
    private Long ownerAccountId;
    private String ownerAccountRef;
    private String recipientAccountRef;
    private String recipientLoginIdentifier;
    private String followupStatusCode;
    private String followupChannelCode;
    private String followupNote;
    private LocalDateTime followupAt;
}
