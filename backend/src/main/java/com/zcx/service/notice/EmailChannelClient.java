package com.zcx.service.notice;

import java.time.LocalDateTime;

/** 邮件触达发送边界；区分“已发送至邮件服务器”与“发送失败”，绝不把发出等同于收件人已读或已行动。 */
public interface EmailChannelClient {

    boolean isConfigured();

    EmailDeliveryResult send(EmailMessage message);

    record EmailMessage(String notificationRef,
                        String toEmail,
                        String subject,
                        String body,
                        String actionUrl,
                        LocalDateTime dueAt) {
    }

    record EmailDeliveryResult(String statusCode,
                               String providerResponse,
                               String failureCode,
                               String failureReason,
                               LocalDateTime sentAt,
                               LocalDateTime deliveredAt) {

        public boolean succeeded() {
            return "SENT".equals(statusCode) || "DELIVERED".equals(statusCode);
        }
    }
}
