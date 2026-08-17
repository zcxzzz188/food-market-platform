package com.zcx.service;

import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.web.CursorCodec;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.mapper.notice.TodoItemMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.TodoService;
import com.zcx.service.notice.impl.TodoServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TodoServiceTest {

    @Test
    void createsRequiredTodoAndRecordsAuditInTheSameServiceBoundary() {
        TodoItemMapper mapper = mock(TodoItemMapper.class);
        when(mapper.insert(any(TodoItem.class))).thenReturn(1);
        RequiredAuditService audit = mock(RequiredAuditService.class);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        TodoServiceImpl service = new TodoServiceImpl(mapper, scopeGuard, audit,
                new ExternalRefGenerator(), new CursorCodec());

        String ref = service.createRequired(new TodoService.TodoCommand(2L, 10L, 20L, "evt_1",
                "ACTIVITY_REVIEWER_ASSIGNED", "标题", "摘要", null));

        assertEquals("todo_", ref.substring(0, 5));
        verify(audit).record(any(AuditEvent.class));
    }

    @Test
    void rejectsStaleAcknowledgeVersionWithoutUpdatingTheTodo() {
        TodoItemMapper mapper = mock(TodoItemMapper.class);
        TodoItem item = new TodoItem();
        item.setId(3L);
        item.setTodoRef("todo_0123456789abcdef0123456789abcdef");
        item.setAssigneeAccountId(1L);
        item.setVersion(2L);
        when(mapper.selectByRefAndAccountForUpdate(any(), any(), any())).thenReturn(item);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        when(scopeGuard.resolveRole(1L)).thenReturn(new ScopeGuard.RoleContext(null,
                RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        TodoServiceImpl service = new TodoServiceImpl(mapper, scopeGuard, mock(RequiredAuditService.class),
                new ExternalRefGenerator(), new CursorCodec());

        var exception = assertThrows(com.zcx.common.exception.ApiException.class,
                () -> service.acknowledge(new SecurityPrincipal(1L, "acct_0123456789abcdef0123456789abcdef",
                        "fam_0123456789abcdef0123456789abcdef"), item.getTodoRef(), 1L));
        assertEquals("CONCURRENCY_CONFLICT", exception.getCode());
    }
}
