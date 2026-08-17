package com.zcx.service.notice;

import java.util.List;

/** 提交后通知安排；不负责创建关键待办。 */
public interface PostCommitSupportService {

    void schedule(CommittedEvent event);

    record CommittedEvent(String eventKey, List<NoticeService.NotificationCommand> notifications,
                          Long organizerId, Long marketId) {
    }
}
