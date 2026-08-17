package com.zcx.service.notice;

import com.zcx.common.api.PageResponse;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;

/** 系统内通知查询和提交后通知记录创建。 */
public interface NoticeService {

    PageResponse<NoticeViews.Notification> list(SecurityPrincipal principal,
                                                String after,
                                                Integer size,
                                                Boolean unread);

    void createPostCommitNotification(NotificationCommand command);

    record NotificationCommand(Long recipientAccountId,
                               Long organizerId,
                               Long marketId,
                               String sourceEventKey,
                               String notificationTypeCode,
                               String title,
                               String summary,
                               Long createdByAccountId) {
    }
}
