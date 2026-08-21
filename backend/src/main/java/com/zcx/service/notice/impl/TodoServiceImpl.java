package com.zcx.service.notice.impl;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.notice.TodoQueryDTO;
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
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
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

    public TodoServiceImpl(TodoItemMapper todoItemMapper,
                           ScopeGuard scopeGuard,
                           RequiredAuditService requiredAuditService,
                           ExternalRefGenerator externalRefGenerator) {
        this.todoItemMapper = todoItemMapper;
        this.scopeGuard = scopeGuard;
        this.requiredAuditService = requiredAuditService;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional(readOnly = true)
    public NoticeViews.TodoListVO list(SecurityPrincipal principal, TodoQueryDTO query) {
        String state = query.getState();
        if (state != null && !List.of("PENDING", "COMPLETED", "TRANSFERRED").contains(state)) {
            throw ApiExceptions.invalidQuery("todo state 无效。");
        }
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        boolean platformOnly = !RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
        Long organizerId = platformOnly ? null : role.currentMembers().get(0).getOrganizerId();
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<TodoRecord> rows = todoItemMapper.listMine(principal.accountId(), organizerId,
                platformOnly, state, LocalDateTime.now());
        PageInfo<TodoRecord> page = new PageInfo<>(rows);
        return new NoticeViews.TodoListVO(rows.stream().map(this::toView).toList(), page.getTotal(),
                page.getPageNum(), page.getPageSize(), page.getPages());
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
        String existingTodoRef = todoItemMapper.selectTodoRefByRequiredEvent(
                command.assigneeAccountId(), command.todoTypeCode(), command.sourceEventKey());
        if (existingTodoRef != null) {
            return existingTodoRef;
        }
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
        } catch (BusinessException exception) {
            throw exception;
        } catch (DuplicateKeyException exception) {
            String concurrentTodoRef = todoItemMapper.selectTodoRefByRequiredEvent(
                    command.assigneeAccountId(), command.todoTypeCode(), command.sourceEventKey());
            if (concurrentTodoRef != null) {
                return concurrentTodoRef;
            }
            throw ApiExceptions.requiredTodoUnavailable();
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
