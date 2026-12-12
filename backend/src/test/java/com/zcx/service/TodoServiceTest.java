package com.zcx.service;

import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.exception.BusinessException;
import com.zcx.domain.dto.notice.TodoQueryDTO;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
        TodoServiceImpl service = new TodoServiceImpl(mapper, scopeGuard, audit, new ExternalRefGenerator());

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
        when(mapper.selectByRefAndAccountForUpdate(any(), any(), any(), anyBoolean(), anyBoolean(), any()))
                .thenReturn(item);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        when(scopeGuard.resolveRole(1L)).thenReturn(new ScopeGuard.RoleContext(null,
                RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        TodoServiceImpl service = new TodoServiceImpl(mapper, scopeGuard, mock(RequiredAuditService.class),
                new ExternalRefGenerator());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.acknowledge(new SecurityPrincipal(1L, "acct_0123456789abcdef0123456789abcdef",
                        "fam_0123456789abcdef0123456789abcdef"), item.getTodoRef(), 1L));
        assertEquals("CONCURRENCY_CONFLICT", exception.getErrorCode().name());
    }

    @Test
    void passesAccurateVisibilityFlagsForPlatformOrganizerAdminStaffAndMerchant() {
        TodoItemMapper mapper = mock(TodoItemMapper.class);
        when(mapper.listMine(any(), any(), anyBoolean(), anyBoolean(), any(), any())).thenReturn(List.of());
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        TodoServiceImpl service = new TodoServiceImpl(mapper, scopeGuard, mock(RequiredAuditService.class),
                new ExternalRefGenerator());

        OrganizerMemberRecord member = new OrganizerMemberRecord();
        member.setOrganizerId(66L);
        when(scopeGuard.resolveRole(10L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(scopeGuard.resolveRole(11L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of(member)));
        when(scopeGuard.resolveRole(12L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_STAFF, List.of(), List.of(member)));
        when(scopeGuard.resolveRole(13L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));

        TodoQueryDTO query = new TodoQueryDTO();
        service.list(new SecurityPrincipal(10L, "acct_admin", "fam_1"), query);
        service.list(new SecurityPrincipal(11L, "acct_org", "fam_2"), query);
        service.list(new SecurityPrincipal(12L, "acct_staff", "fam_3"), query);
        service.list(new SecurityPrincipal(13L, "acct_mer", "fam_4"), query);

        verify(mapper).listMine(eq(10L), isNull(), eq(true), eq(false), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(11L), eq(66L), eq(false), eq(true), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(12L), eq(66L), eq(false), eq(false), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(13L), isNull(), eq(false), eq(false), isNull(), any(LocalDateTime.class));
    }
}
