package com.zcx.service.notice;

import com.zcx.domain.dto.notice.NoticeRequests;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.security.SecurityPrincipal;
import java.time.LocalDateTime;

/** 系统内通知、邮件渠道触达、四态确认与责任人失败跟进服务。 */
public interface NoticeService {

    NoticeViews.NotificationListVO list(SecurityPrincipal principal, NotificationQueryDTO query);

    NoticeViews.Notification markRead(SecurityPrincipal principal, String notificationRef);

    NoticeViews.Notification confirm(SecurityPrincipal principal, String notificationRef, NoticeRequests.Confirm request);

    NoticeViews.NotificationListVO listFollowups(SecurityPrincipal principal, NotificationQueryDTO query);

    NoticeViews.Notification retryEmail(SecurityPrincipal principal, String notificationRef);

    NoticeViews.Notification recordFollowup(SecurityPrincipal principal, String notificationRef, NoticeRequests.Followup request);

    NoticeViews.ContactSettings getContactSettings(SecurityPrincipal principal);

    NoticeViews.ContactSettings updateContactSettings(SecurityPrincipal principal, NoticeRequests.ContactSettings request);

    void createPostCommitNotification(NotificationCommand command);

    /** 撤权事务内仅交接跟进责任，不修改原收件人或触达事实。 */
    void transferFollowupForRevocation(com.zcx.domain.entity.notice.Notification item, Long nextAccountId, LocalDateTime now);

    record NotificationCommand(Long recipientAccountId,
                               Long organizerId,
                               Long marketId,
                               String sourceEventKey,
                               String notificationTypeCode,
                               String title,
                               String summary,
                               Long createdByAccountId,
                               String actionPath,
                               LocalDateTime dueAt,
                               Long ownerAccountId) {

        public NotificationCommand(Long recipientAccountId,
                                   Long organizerId,
                                   Long marketId,
                                   String sourceEventKey,
                                   String notificationTypeCode,
                                   String title,
                                   String summary,
                                   Long createdByAccountId) {
            this(recipientAccountId, organizerId, marketId, sourceEventKey, notificationTypeCode,
                    title, summary, createdByAccountId, null, null, createdByAccountId);
        }
    }
}
