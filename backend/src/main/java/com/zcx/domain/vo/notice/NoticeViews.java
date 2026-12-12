package com.zcx.domain.vo.notice;

import com.zcx.domain.vo.identity.IdentityViews;
import java.time.LocalDateTime;
import java.util.List;

/** 通知和待办资源视图。 */
public final class NoticeViews {

    private NoticeViews() {
    }

    public record ChannelDelivery(String deliveryRef,
                                  String channelCode,
                                  String statusCode,
                                  String recipientAddress,
                                  int attemptCount,
                                  String providerResponse,
                                  String failureCode,
                                  String failureReason,
                                  LocalDateTime sentAt,
                                  LocalDateTime deliveredAt) {
    }

    public record ContactSettings(String accountRef,
                                  String contactEmail,
                                  boolean emailNotificationEnabled,
                                  boolean smtpConfigured,
                                  String smsWechatStatusNotice) {
    }

    public record Notification(String notificationRef,
                               String typeCode,
                               String title,
                               String summary,
                               IdentityViews.ResourceRef target,
                               LocalDateTime availableAt,
                               LocalDateTime readAt,
                               String reachStateCode,
                               LocalDateTime sentAt,
                               LocalDateTime deliveredAt,
                               LocalDateTime confirmedAt,
                               String confirmNote,
                               String actionPath,
                               LocalDateTime dueAt,
                               boolean dueSoon,
                               boolean overdue,
                               String followupStatusCode,
                               String followupChannelCode,
                               String followupNote,
                               LocalDateTime followupAt,
                               String recipientAccountRef,
                               String recipientLoginIdentifier,
                               String taskCardText,
                               List<ChannelDelivery> channels) {
    }

    public record TodoItem(String todoRef,
                           String typeCode,
                           String state,
                           String title,
                           String summary,
                           IdentityViews.ResourceRef target,
                           LocalDateTime dueAt,
                           LocalDateTime acknowledgedAt,
                           long version) {
    }

    public record NotificationListVO(List<Notification> records,
                                     Long total,
                                     Integer pageNum,
                                     Integer pageSize,
                                     Integer pages) {
    }

    public record TodoListVO(List<TodoItem> records,
                             Long total,
                             Integer pageNum,
                             Integer pageSize,
                             Integer pages) {
    }
}
