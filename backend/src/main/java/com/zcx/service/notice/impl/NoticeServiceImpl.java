package com.zcx.service.notice.impl;

import com.zcx.common.api.PageResponse;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.web.CursorCodec;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.vo.identity.IdentityViews;
import com.zcx.domain.vo.audit.AuditViews;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.domain.vo.notice.NoticeViews;
import com.zcx.domain.vo.organization.OrganizationViews;
import com.zcx.mapper.notice.NotificationMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.PageSupport;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.ScopeGuard;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 通知不是业务事实或关键待办的替代；它只在提交后独立创建。 */
@Service
@Lazy
public class NoticeServiceImpl implements NoticeService {

    private final NotificationMapper notificationMapper;
    private final ScopeGuard scopeGuard;
    private final CursorCodec cursorCodec;
    private final ExternalRefGenerator externalRefGenerator;

    public NoticeServiceImpl(NotificationMapper notificationMapper,
                             ScopeGuard scopeGuard,
                             CursorCodec cursorCodec,
                             ExternalRefGenerator externalRefGenerator) {
        this.notificationMapper = notificationMapper;
        this.scopeGuard = scopeGuard;
        this.cursorCodec = cursorCodec;
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<NoticeViews.Notification> list(SecurityPrincipal principal,
                                                       String after,
                                                       Integer size,
                                                       Boolean unread) {
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        int pageSize = PageSupport.size(size);
        Long afterId = PageSupport.after(cursorCodec, after);
        boolean platformOnly = !RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode())
                && !RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
        Long organizerId = platformOnly ? null : role.currentMembers().get(0).getOrganizerId();
        List<NotificationRecord> rows = notificationMapper.listMine(principal.accountId(), organizerId,
                platformOnly, unread, afterId, LocalDateTime.now(), pageSize);
        String next = PageSupport.nextAfter(cursorCodec, rows, pageSize, NotificationRecord::getId);
        return PageResponse.of(rows.stream().map(this::toView).toList(), next, rows.size());
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createPostCommitNotification(NotificationCommand command) {
        Notification notification = new Notification();
        notification.setNotificationRef(externalRefGenerator.generate("notif"));
        notification.setRecipientAccountId(command.recipientAccountId());
        notification.setOrganizerId(command.organizerId());
        notification.setMarketId(command.marketId());
        notification.setSourceEventKey(command.sourceEventKey());
        notification.setNotificationTypeCode(command.notificationTypeCode());
        notification.setTitle(command.title());
        notification.setSummary(command.summary());
        notification.setAvailableAt(LocalDateTime.now());
        notification.setDeliveryStateCode("AVAILABLE");
        notification.setCreatedByAccountId(command.createdByAccountId());
        notification.setCreatedAt(LocalDateTime.now());
        notification.setUpdatedAt(notification.getCreatedAt());
        notification.setVersion(0L);
        if (notificationMapper.insert(notification) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private NoticeViews.Notification toView(NotificationRecord row) {
        IdentityViews.ResourceRef target = row.getMarketRef() == null
                ? null : new IdentityViews.ResourceRef("market", row.getMarketRef());
        return new NoticeViews.Notification(row.getNotificationRef(), row.getNotificationTypeCode(),
                row.getTitle(), row.getSummary(), target, row.getAvailableAt(), row.getReadAt());
    }
}
