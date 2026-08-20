package com.zcx.domain.vo.notice;

import com.zcx.domain.vo.identity.IdentityViews;
import java.time.LocalDateTime;
import java.util.List;

/** 通知和待办资源视图。 */
public final class NoticeViews {

    private NoticeViews() {
    }

    public record Notification(String notificationRef,
                               String typeCode,
                               String title,
                               String summary,
                               IdentityViews.ResourceRef target,
                               LocalDateTime availableAt,
                               LocalDateTime readAt) {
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
