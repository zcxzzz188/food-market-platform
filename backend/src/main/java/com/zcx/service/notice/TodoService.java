package com.zcx.service.notice;

import com.zcx.common.api.PageResponse;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;

/** 关键责任待办查询、同事务创建和处理标记。 */
public interface TodoService {

    PageResponse<NoticeViews.TodoItem> list(SecurityPrincipal principal,
                                            String after,
                                            Integer size,
                                            String state);

    NoticeViews.TodoItem acknowledge(SecurityPrincipal principal,
                                     String todoRef,
                                     Long expectedVersion);

    String createRequired(TodoCommand command);

    record TodoCommand(Long assigneeAccountId,
                       Long organizerId,
                       Long marketId,
                       String sourceEventKey,
                       String todoTypeCode,
                       String title,
                       String summary,
                       java.time.LocalDateTime dueAt) {
    }
}
