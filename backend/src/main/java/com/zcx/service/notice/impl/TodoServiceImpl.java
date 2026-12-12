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
import java.time.ZoneOffset;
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
        VisibilityScope scope = resolveScope(principal);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<TodoRecord> rows = todoItemMapper.listMine(principal.accountId(), scope.organizerId(),
                scope.platformRole(), scope.organizerAdmin(), state, LocalDateTime.now(ZoneOffset.UTC));
        PageInfo<TodoRecord> page = new PageInfo<>(rows);
        return new NoticeViews.TodoListVO(rows.stream().map(this::toView).toList(), page.getTotal(),
                page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional
    public NoticeViews.TodoItem acknowledge(SecurityPrincipal principal,
                                            String todoRef,
                                            Long expectedVersion) {
        VisibilityScope scope = resolveScope(principal);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TodoItem item = todoItemMapper.selectByRefAndAccountForUpdate(todoRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), now);
        if (item == null) {
            throw ApiExceptions.notFound();
        }
        if (!expectedVersion.equals(item.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (item.getAcknowledgedAt() == null) {
            int updated = todoItemMapper.acknowledge(item.getId(), principal.accountId(), expectedVersion,
                    LocalDateTime.now(ZoneOffset.UTC), LocalDateTime.now(ZoneOffset.UTC));
            if (updated != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(),
                    scope.roleCode(), item.getOrganizerId(), item.getMarketId(), "TODO_ACKNOWLEDGED",
                    "TODO", item.getTodoRef(), "SUCCESS", null, null, null, null, null, "TODO", item.getTodoRef(),
                    LocalDateTime.now(ZoneOffset.UTC)));
            item = todoItemMapper.selectByRefAndAccountForUpdate(todoRef, principal.accountId(),
                    scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), LocalDateTime.now(ZoneOffset.UTC));
        }
        TodoRecord view = todoItemMapper.selectViewByRefAndAccount(todoRef, principal.accountId(),
                scope.organizerId(), scope.platformRole(), scope.organizerAdmin(), LocalDateTime.now(ZoneOffset.UTC));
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
        item.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
        item.setUpdatedAt(item.getCreatedAt());
        item.setVersion(0L);
        try {
            if (todoItemMapper.insert(item) != 1) {
                throw ApiExceptions.requiredTodoUnavailable();
            }
            requiredAuditService.record(new AuditEvent(
                    externalRefGenerator.generate("evt"), "SYSTEM", null, null,
                    command.organizerId(), command.marketId(), "TODO_CREATED", "TODO", item.getTodoRef(),
                    "SUCCESS", null, null, null, null, null, "TODO", item.getTodoRef(), LocalDateTime.now(ZoneOffset.UTC)));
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

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY, rollbackFor = Exception.class)
    public String transferForRevocation(TodoItem old, Long nextAccountId, LocalDateTime now) {
        if (todoItemMapper.markTransferred(old.getId(),old.getVersion(),now)!=1) {
            throw ApiExceptions.concurrencyConflict();
        }
        boolean governance=old.getOrganizerId()==null;
        return createRequired(new TodoCommand(nextAccountId,old.getOrganizerId(),old.getMarketId(),
                "ACCESS_REVOKED:"+old.getTodoRef(),governance?"ACCOUNT_ACCESS_GOVERNANCE":old.getTodoTypeCode(),
                governance?"账号撤权后的责任需要交接":old.getTitle(),
                governance?old.getTitle()+"；原事项 "+old.getTodoRef()+"，须由有权责任人后续处理。":old.getSummary(),old.getDueAt()));
    }

    private VisibilityScope resolveScope(SecurityPrincipal principal) {
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        boolean platformRole = RoleCodes.PLATFORM_ADMIN.equals(role.roleCode())
                || RoleCodes.PLATFORM_CERT_REVIEWER.equals(role.roleCode());
        boolean organizerAdmin = RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode());
        boolean organizerRole = organizerAdmin || RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
        Long organizerId = organizerRole ? role.currentMembers().get(0).getOrganizerId() : null;
        return new VisibilityScope(role.roleCode(), organizerId, platformRole, organizerAdmin);
    }

    private record VisibilityScope(String roleCode, Long organizerId, boolean platformRole, boolean organizerAdmin) {
    }

    private NoticeViews.TodoItem toView(TodoRecord row) {
        IdentityViews.ResourceRef target = row.getMarketRef() == null
                ? null : new IdentityViews.ResourceRef("market", row.getMarketRef());
        return new NoticeViews.TodoItem(row.getTodoRef(), row.getTodoTypeCode(), row.getTodoStateCode(),
                row.getTitle(), row.getSummary(), target, row.getDueAt(), row.getAcknowledgedAt(),
                row.getVersion());
    }

}
