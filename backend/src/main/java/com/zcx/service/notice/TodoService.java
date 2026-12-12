package com.zcx.service.notice;

import com.zcx.domain.dto.notice.TodoQueryDTO;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.security.SecurityPrincipal;

/** 关键责任待办查询、同事务创建和处理标记。 */
public interface TodoService {

    NoticeViews.TodoListVO list(SecurityPrincipal principal, TodoQueryDTO query);

    NoticeViews.TodoItem acknowledge(SecurityPrincipal principal,
                                     String todoRef,
                                     Long expectedVersion);

    String createRequired(TodoCommand command);

    /** 撤权事务内交接已锁定待办；旧行保留 TRANSFERRED，返回承接待办引用。 */
    String transferForRevocation(com.zcx.domain.entity.notice.TodoItem item, Long nextAccountId, java.time.LocalDateTime now);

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
