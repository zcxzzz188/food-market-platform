package com.zcx.service.notice.impl;

import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiException;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.web.CursorCodec;
import com.zcx.domain.query.notice.TodoRecord;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.mapper.notice.TodoItemMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.PageSupport;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Transactional;

/** 关键待办写入和产生它的业务事实共享同一事务。 */
@Service
@Lazy
public class TodoServiceImpl implements TodoService {

    private final TodoItemMapper todoItemMapper;
    private final ScopeGuard scopeGuard;
    private final RequiredAuditService requiredAuditService;
    private final ExternalRefGenerator externalRefGenerator;
    private final CursorCodec cursorCodec;

    public TodoServiceImpl(TodoItemMapper todoItemMapper,
                           ScopeGuard scopeGuard,
                           RequiredAuditService requiredAuditService,
                           ExternalRefGenerator externalRefGenerator,
                           CursorCodec cursorCodec) {
        this.todoItemMapper = todoItemMapper;
        this.scopeGuard = scopeGuard;
        this.requiredAuditService = requiredAuditService;
        this.externalRefGenerator = externalRefGenerator;
        this.cursorCodec = cursorCodec;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<NoticeViews.TodoItem> list(SecurityPrincipal principal,
                                                   String after,
                                                   Integer size,
                                                   String state) {
        if (state != null && !List.of("PENDING", "COMPLETED", "TRANSFERRED").contains(state)) {
            throw ApiExceptions.invalidQuery("todo state 无效。");
        }
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        int pageSize = PageSupport.size(size);
        Long afterId = PageSupport.after(cursorCodec, after);
        boolean platformOnly = !RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
        Long organizerId = platformOnly ? null : role.currentMembers().get(0).getOrganizerId();
        List<TodoRecord> rows = todoItemMapper.listMine(principal.accountId(), organizerId,
                platformOnly, state, afterId, LocalDateTime.now(), pageSize);
        String next = PageSupport.nextAfter(cursorCodec, rows, pageSize, TodoRecord::getId);
        return PageResponse.of(rows.stream().map(this::toView).toList(), next, rows.size());
    }

    @Override
    @Transactional
    public NoticeViews.TodoItem acknowledge(SecurityPrincipal principal,
                                            String todoRef,
                                            Long expectedVersion) {
        scopeGuard.resolveRole(principal.accountId());
        LocalDateTime now = LocalDateTime.now();
        TodoItem item = todoItemMapper.selectByRefAndAccountForUpdate(todoRef, principal.accountId(), now);
        if (item == null) {
            throw ApiExceptions.notFound();
        }
        if (!expectedVersion.equals(item.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (item.getAcknowledgedAt() == null) {
            int updated = todoItemMapper.acknowledge(item.getId(), principal.accountId(), expectedVersion,
                    LocalDateTime.now(), LocalDateTime.now());
            if (updated != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(),
                    roleCode(principal), item.getOrganizerId(), item.getMarketId(), "TODO_ACKNOWLEDGED",
                    "TODO", item.getTodoRef(), "SUCCESS", null, null, null, null, null, "TODO", item.getTodoRef(),
                    LocalDateTime.now()));
            item = todoItemMapper.selectByRefAndAccountForUpdate(todoRef, principal.accountId(), LocalDateTime.now());
        }
        TodoRecord view = todoItemMapper.selectViewByRefAndAccount(todoRef, principal.accountId(), LocalDateTime.now());
        return toView(view);
    }

    @Override
    @Transactional
    public String createRequired(TodoCommand command) {
        TodoItem item = new TodoItem();
        item.setTodoRef(externalRefGenerator.generate("todo"));
        item.setAssigneeAccountId(command.assigneeAccountId());
        item.setOrganizerId(command.organizerId());
        item.setMarketId(command.marketId());
        item.setSourceEventKey(command.sourceEventKey());
        item.setTodoTypeCode(command.todoTypeCode());
        item.setTodoStateCode("PENDING");
        item.setTitle(command.title());
        item.setSummary(command.summary());
        item.setDueAt(command.dueAt());
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(item.getCreatedAt());
        item.setVersion(0L);
        try {
            if (todoItemMapper.insert(item) != 1) {
                throw ApiExceptions.requiredTodoUnavailable();
            }
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "SYSTEM", null, null,
                    command.organizerId(), command.marketId(), "TODO_CREATED", "TODO", item.getTodoRef(),
                    "SUCCESS", null, null, null, null, null, "TODO", item.getTodoRef(), LocalDateTime.now()));
            return item.getTodoRef();
        } catch (ApiException exception) {
            throw exception;
        } catch (DataAccessException exception) {
            throw ApiExceptions.requiredTodoUnavailable();
        } catch (RuntimeException exception) {
            throw ApiExceptions.requiredTodoUnavailable();
        }
    }

    private String roleCode(SecurityPrincipal principal) {
        return scopeGuard.resolveRole(principal.accountId()).roleCode();
    }

    private NoticeViews.TodoItem toView(TodoRecord row) {
        IdentityViews.ResourceRef target = row.getMarketRef() == null
                ? null : new IdentityViews.ResourceRef("market", row.getMarketRef());
        return new NoticeViews.TodoItem(row.getTodoRef(), row.getTodoTypeCode(), row.getTodoStateCode(),
                row.getTitle(), row.getSummary(), target, row.getDueAt(), row.getAcknowledgedAt(),
                row.getVersion());
    }

}
