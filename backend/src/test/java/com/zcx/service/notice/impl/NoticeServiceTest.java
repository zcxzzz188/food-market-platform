package com.zcx.service.notice.impl;

import com.zcx.common.exception.BusinessException;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.notice.NotificationQueryDTO;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.domain.query.organization.OrganizerMemberRecord;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.mapper.notice.NotificationMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ScopeGuard;
import com.zcx.service.identity.RoleCodes;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NoticeServiceTest {

    private static final String NOTIF_REF = "notif_0123456789abcdef0123456789abcdef";

    @Test
    void passesRoleAwareVisibilityFlagsWhenListingNotifications() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        when(mapper.listMine(any(), any(), anyBoolean(), anyBoolean(), any(), any())).thenReturn(List.of());
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        OrganizerMemberRecord member = new OrganizerMemberRecord();
        member.setOrganizerId(77L);
        when(scopeGuard.resolveRole(1L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));
        when(scopeGuard.resolveRole(2L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_ADMIN, List.of(), List.of(member)));
        when(scopeGuard.resolveRole(3L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.ORGANIZER_STAFF, List.of(), List.of(member)));
        when(scopeGuard.resolveRole(4L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));

        NoticeServiceImpl service = new NoticeServiceImpl(mapper, scopeGuard, new ExternalRefGenerator());
        NotificationQueryDTO query = new NotificationQueryDTO();

        service.list(new SecurityPrincipal(1L, "acct_1", "fam_1"), query);
        service.list(new SecurityPrincipal(2L, "acct_2", "fam_2"), query);
        service.list(new SecurityPrincipal(3L, "acct_3", "fam_3"), query);
        service.list(new SecurityPrincipal(4L, "acct_4", "fam_4"), query);

        verify(mapper).listMine(eq(1L), isNull(), eq(true), eq(false), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(2L), eq(77L), eq(false), eq(true), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(3L), eq(77L), eq(false), eq(false), isNull(), any(LocalDateTime.class));
        verify(mapper).listMine(eq(4L), isNull(), eq(false), eq(false), isNull(), any(LocalDateTime.class));
    }

    @Test
    void marksUnreadNotificationAsReadAndIsIdempotentWhenAlreadyRead() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        when(scopeGuard.resolveRole(1L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.PLATFORM_ADMIN, List.of(), List.of()));

        Notification unread = new Notification();
        unread.setId(5L);
        unread.setNotificationRef(NOTIF_REF);
        unread.setRecipientAccountId(1L);
        unread.setVersion(0L);
        unread.setReadAt(null);

        LocalDateTime readTime = LocalDateTime.of(2026, 12, 7, 16, 30);
        NotificationRecord viewRecord = new NotificationRecord();
        viewRecord.setId(5L);
        viewRecord.setNotificationRef(NOTIF_REF);
        viewRecord.setNotificationTypeCode("CERTIFICATION_STATUS_CHANGED");
        viewRecord.setTitle("组织资质待审核");
        viewRecord.setAvailableAt(readTime.minusMinutes(5));
        viewRecord.setReadAt(readTime);

        when(mapper.selectByRefAndAccountForUpdate(eq(NOTIF_REF), eq(1L), isNull(), eq(true), eq(false), any()))
                .thenReturn(unread);
        when(mapper.markRead(eq(5L), eq(1L), eq(0L), any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(1);
        when(mapper.selectViewByRefAndAccount(eq(NOTIF_REF), eq(1L), isNull(), eq(true), eq(false), any()))
                .thenReturn(viewRecord);

        NoticeServiceImpl service = new NoticeServiceImpl(mapper, scopeGuard, new ExternalRefGenerator());
        SecurityPrincipal principal = new SecurityPrincipal(1L, "acct_1", "fam_1");

        NoticeViews.Notification result = service.markRead(principal, NOTIF_REF);
        assertEquals(NOTIF_REF, result.notificationRef());
        assertNotNull(result.readAt());
        verify(mapper).markRead(eq(5L), eq(1L), eq(0L), any(LocalDateTime.class), any(LocalDateTime.class));

        unread.setReadAt(readTime);
        unread.setVersion(1L);
        NoticeViews.Notification replay = service.markRead(principal, NOTIF_REF);
        assertEquals(readTime, replay.readAt());
        verify(mapper, never()).markRead(eq(5L), eq(1L), eq(1L), any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    void returnsNeutralNotFoundWhenNotificationIsOutsideScopeOrMissing() {
        NotificationMapper mapper = mock(NotificationMapper.class);
        ScopeGuard scopeGuard = mock(ScopeGuard.class);
        when(scopeGuard.resolveRole(4L)).thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(mapper.selectByRefAndAccountForUpdate(any(), any(), any(), anyBoolean(), anyBoolean(), any()))
                .thenReturn(null);

        NoticeServiceImpl service = new NoticeServiceImpl(mapper, scopeGuard, new ExternalRefGenerator());
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.markRead(new SecurityPrincipal(4L, "acct_4", "fam_4"), NOTIF_REF));
        assertEquals("FORBIDDEN_OR_NOT_FOUND", exception.getErrorCode().name());
    }
}
